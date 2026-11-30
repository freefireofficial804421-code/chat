package com.example.data.firestore

import com.example.data.crypto.IdentityKeyStore
import com.example.data.crypto.StoredIdentityKey
import com.example.data.local.DeletedMessagesStore
import com.example.domain.TypingState
import com.example.domain.crypto.E2eeCryptoEngine
import com.example.domain.crypto.E2eeEnvelope
import com.example.domain.crypto.QuotedReplyInfo
import com.example.domain.model.ChatAttachment
import com.example.domain.model.ChatMessage
import com.example.domain.model.ChatSummary
import com.example.domain.model.LiveLocationPoint
import com.example.domain.model.LiveLocationState
import com.example.domain.model.OutgoingAttachmentRequest
import com.example.domain.model.PublicProfile
import com.example.domain.model.UserProfile
import com.example.domain.repository.ChatRepository
import com.example.domain.util.ChatIdGenerator
import com.example.domain.util.ValidationUtils
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import java.io.ByteArrayOutputStream
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

class FirestoreChatRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth,
  private val identityKeyStore: IdentityKeyStore,
  private val deletedMessagesStore: DeletedMessagesStore,
) : ChatRepository {

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in before accessing chats.")

  private suspend fun findExistingChat(chatId: String, currentUid: String): DocumentSnapshot? {
    return db
      .collection(CHATS_COLLECTION)
      .whereArrayContains("participants", currentUid)
      .get()
      .await()
      .documents
      .firstOrNull { it.id == chatId }
  }

  override fun observeUserChats(currentUserId: String): Flow<List<ChatSummary>> {
    return db
      .collection(CHATS_COLLECTION)
      .whereArrayContains("participants", currentUserId)
      .snapshots()
      .map { snapshot ->
        snapshot
          .toObjects(ChatSummary::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          .map { summary -> decryptSummaryPreview(summary, currentUserId) }
          .sortedByDescending { it.lastMessageTime ?: it.createdAt ?: Timestamp(0, 0) }
      }
      .catch { error ->
        if (auth.currentUser?.uid == currentUserId) {
          handleFirestoreError(error, OperationType.LIST, CHATS_COLLECTION, auth)
        }
        throw error
      }
  }

  override fun observeChatSummary(chatId: String): Flow<ChatSummary?> {
    val uid = auth.currentUser?.uid ?: return flowOf(null)
    val path = "$CHATS_COLLECTION/$chatId"
    return db
      .collection(CHATS_COLLECTION)
      .whereArrayContains("participants", uid)
      .snapshots()
      .map { snapshot ->
        val doc = snapshot.documents.firstOrNull { it.id == chatId } ?: return@map null
        val summary =
          doc.toObject(ChatSummary::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        if (summary != null) decryptSummaryPreview(summary, uid) else null
      }
      .catch { error ->
        if (auth.currentUser != null) {
          handleFirestoreError(error, OperationType.GET, path, auth)
        }
        throw error
      }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeMessages(
    chatId: String,
    currentUserId: String,
    limit: Int,
  ): Flow<List<ChatMessage>> {
    val activeUid = auth.currentUser?.uid
    if (currentUserId.isBlank() || activeUid == null || activeUid != currentUserId) {
      return flowOf(emptyList())
    }
    val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION"
    val messagesStream =
      observeChatSummary(chatId)
        .map { it != null }
        .distinctUntilChanged()
        .flatMapLatest { chatExists ->
          if (!chatExists) {
            flowOf(emptyList())
          } else {
            db.collection(CHATS_COLLECTION)
              .document(chatId)
              .collection(MESSAGES_SUBCOLLECTION)
              .orderBy("timestamp", Query.Direction.DESCENDING)
              .limit(limit.coerceAtLeast(1).toLong())
              .snapshots(MetadataChanges.INCLUDE)
              .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                  doc
                    .toObject(
                      ChatMessage::class.java,
                      DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                    ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
                }
              }
          }
        }

    return combine(
        messagesStream,
        deletedMessagesStore.observeDeletedIds(currentUserId, chatId),
      ) { rawMessages, deletedIds ->
        rawMessages
          .asSequence()
          .filter { it.messageId !in deletedIds }
          .map { message -> decryptChatMessage(message, currentUserId) }
          .sortedWith(
            compareBy(
              { it.timestamp?.seconds ?: Long.MAX_VALUE },
              { it.timestamp?.nanoseconds ?: Int.MAX_VALUE },
              { it.messageId },
            )
          )
          .toList()
      }
      .catch { error ->
        if (auth.currentUser?.uid == currentUserId) {
          handleFirestoreError(error, OperationType.LIST, path, auth)
        }
        throw error
      }
  }

  override suspend fun loadOlderMessages(
    chatId: String,
    currentUserId: String,
    beforeTimestamp: Timestamp,
    limit: Int,
  ): Result<List<ChatMessage>> {
    val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION"
    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      if (findExistingChat(chatId, uid) == null) {
        return Result.success(emptyList())
      }
      val deletedIds = deletedMessagesStore.getDeletedIds(currentUserId, chatId)
      val snapshot =
        db.collection(CHATS_COLLECTION)
          .document(chatId)
          .collection(MESSAGES_SUBCOLLECTION)
          .whereLessThan("timestamp", beforeTimestamp)
          .orderBy("timestamp", Query.Direction.DESCENDING)
          .limit(limit.coerceAtLeast(1).toLong())
          .get()
          .await()

      val messages =
        snapshot.documents
          .mapNotNull { doc ->
            doc
              .toObject(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
          }
          .filter { it.messageId !in deletedIds }
          .map { decryptChatMessage(it, currentUserId) }
          .sortedWith(
            compareBy(
              { it.timestamp?.seconds ?: Long.MAX_VALUE },
              { it.timestamp?.nanoseconds ?: Int.MAX_VALUE },
              { it.messageId },
            )
          )
      Result.success(messages)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.LIST, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun sendMessage(
    sender: UserProfile,
    receiver: UserProfile,
    rawText: String,
    replyTo: QuotedReplyInfo?,
    isForwarded: Boolean,
  ): Result<Unit> {
    val trimmed = ValidationUtils.sanitizeMessageText(rawText)
    if (!ValidationUtils.isValidMessageText(trimmed)) {
      return Result.failure(IllegalArgumentException("Message cannot be empty."))
    }

    val chatId = ChatIdGenerator.generate(sender.uid, receiver.uid)
    val chatPath = "$CHATS_COLLECTION/$chatId"
    return try {
      val currentUid = requireUserId()
      check(currentUid == sender.uid) { "Authenticated user mismatch; refusing send." }

      val senderKey = identityKeyStore.getOrCreateIdentityKey(sender.uid)
      val chatRef = db.collection(CHATS_COLLECTION).document(chatId)
      val existingChat = findExistingChat(chatId, currentUid)

      val freshReceiverPublic =
        db.collection(PUBLIC_PROFILES_COLLECTION)
          .document(receiver.uid)
          .get()
          .await()
          .toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
      if (existingChat == null && freshReceiverPublic == null) {
        val displayName = receiver.name.ifBlank { "This user" }
        return Result.failure(
          IllegalStateException(
            "$displayName hasn't completed WOWO Chat profile setup yet. Ask them to sign in once first."
          )
        )
      }
      val receiverPubKey =
        (freshReceiverPublic?.publicKey?.takeIf { it.isNotBlank() } ?: receiver.publicKey).trim()
      if (receiverPubKey.isBlank()) {
        val displayName =
          freshReceiverPublic?.name?.takeIf { it.isNotBlank() }
            ?: receiver.name.ifBlank { "This user" }
        return Result.failure(
          IllegalStateException(
            "$displayName hasn't initialized end-to-end encryption yet. Ask them to open WOWO Chat to activate their security key."
          )
        )
      }

      val keyMap =
        mapOf(
          sender.uid to senderKey.publicKeyBase64,
          receiver.uid to receiverPubKey,
        )

      val payloadPlaintext = E2eeCryptoEngine.serializePayload(trimmed, replyTo)
      val msgEnvelope =
        E2eeCryptoEngine.encryptMessage(
            chatId = chatId,
            senderId = sender.uid,
            plaintext = payloadPlaintext,
            recipientPublicKeys = keyMap,
          )
          .getOrThrow()

      val participants = ChatIdGenerator.sortedParticipants(sender.uid, receiver.uid)
      val messageId = "msg_${UUID.randomUUID().toString().replace("-", "")}"
      val msgRef = chatRef.collection(MESSAGES_SUBCOLLECTION).document(messageId)

      val batch = db.batch()
      if (existingChat == null) {
        val senderPublicRef = db.collection(PUBLIC_PROFILES_COLLECTION).document(sender.uid)
        var freshSenderPublic =
          senderPublicRef
            .get()
            .await()
            .toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

        if (freshSenderPublic == null) {
          val senderName =
            sender.name.trim().takeIf { it.isNotEmpty() }?.take(ValidationUtils.MAX_NAME_LENGTH)
              ?: "WOWO User"
          val senderPhoto =
            sender.profileImage.takeIf { ValidationUtils.isValidProfileImage(it) }.orEmpty()
          val senderAbout =
            sender.about.trim().takeIf { it.isNotEmpty() }?.take(ValidationUtils.MAX_ABOUT_LENGTH)
              ?: UserProfile.DEFAULT_ABOUT
          senderPublicRef
            .set(
              mapOf(
                "uid" to sender.uid,
                "name" to senderName,
                "nameLower" to senderName.lowercase(),
                "profileImage" to senderPhoto,
                "about" to senderAbout,
                "publicKey" to senderKey.publicKeyBase64,
                "keyFingerprint" to senderKey.fingerprint,
                "keyVersion" to E2eeCryptoEngine.CURRENT_KEY_VERSION,
                "discoverableByName" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            )
            .await()
          freshSenderPublic =
            PublicProfile(
              uid = sender.uid,
              name = senderName,
              nameLower = senderName.lowercase(),
              profileImage = senderPhoto,
              about = senderAbout,
              publicKey = senderKey.publicKeyBase64,
              keyFingerprint = senderKey.fingerprint,
              keyVersion = E2eeCryptoEngine.CURRENT_KEY_VERSION,
              discoverableByName = true,
            )
        }

        val trustedReceiver = freshReceiverPublic!!
        val participantNames =
          mapOf(
            sender.uid to freshSenderPublic.name,
            receiver.uid to trustedReceiver.name,
          )
        val participantPhotos =
          mapOf(
            sender.uid to freshSenderPublic.profileImage,
            receiver.uid to trustedReceiver.profileImage,
          )

        val chatCreatePayload =
          mapOf(
            "chatId" to chatId,
            "participants" to participants,
            "participantNames" to participantNames,
            "participantPhotos" to participantPhotos,
            "lastMessage" to "",
            "lastMessageId" to messageId,
            "lastMessageE2eeVersion" to msgEnvelope.version,
            "lastMessageCiphertext" to msgEnvelope.ciphertext,
            "lastMessageIv" to msgEnvelope.iv,
            "lastMessageEphemeralKey" to msgEnvelope.ephemeralPublicKey,
            "lastMessageWrappedKeys" to msgEnvelope.wrappedKeys,
            "lastMessageTime" to FieldValue.serverTimestamp(),
            "lastSenderId" to sender.uid,
            "unreadCounts" to mapOf(sender.uid to 0L, receiver.uid to 1L),
            "createdAt" to FieldValue.serverTimestamp(),
          )
        batch.set(chatRef, chatCreatePayload)
      } else {
        val chatUpdatePayload =
          mapOf(
            "lastMessage" to "",
            "lastMessageId" to messageId,
            "lastMessageE2eeVersion" to msgEnvelope.version,
            "lastMessageCiphertext" to msgEnvelope.ciphertext,
            "lastMessageIv" to msgEnvelope.iv,
            "lastMessageEphemeralKey" to msgEnvelope.ephemeralPublicKey,
            "lastMessageWrappedKeys" to msgEnvelope.wrappedKeys,
            "lastMessageTime" to FieldValue.serverTimestamp(),
            "lastSenderId" to sender.uid,
            "unreadCounts.${sender.uid}" to 0L,
            "unreadCounts.${receiver.uid}" to FieldValue.increment(1L),
          )
        batch.update(chatRef, chatUpdatePayload)
      }

      val messagePayload =
        buildMap<String, Any> {
          put("chatId", chatId)
          put("senderId", sender.uid)
          put("receiverId", receiver.uid)
          put("participants", participants)
          put("messageText", "")
          put("e2eeVersion", msgEnvelope.version)
          put("ciphertext", msgEnvelope.ciphertext)
          put("iv", msgEnvelope.iv)
          put("ephemeralPublicKey", msgEnvelope.ephemeralPublicKey)
          put("wrappedKeys", msgEnvelope.wrappedKeys)
          put("timestamp", FieldValue.serverTimestamp())
          put("messageType", ChatMessage.TYPE_TEXT)
          put("deliveryStatus", ChatMessage.STATUS_SENT)
          if (replyTo != null && replyTo.id.isNotBlank()) {
            put("replyToMessageId", replyTo.id)
          }
          if (isForwarded) {
            put("isForwarded", true)
          }
        }
      batch.set(msgRef, messagePayload)
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, chatPath, auth)
      Result.failure(e)
    }
  }

  override suspend fun sendAttachmentMessage(
    sender: UserProfile,
    receiver: UserProfile,
    request: OutgoingAttachmentRequest,
    replyTo: QuotedReplyInfo?,
    isForwarded: Boolean,
    onProgress: (Float) -> Unit,
  ): Result<String> {
    val chatId = ChatIdGenerator.generate(sender.uid, receiver.uid)
    val chatPath = "$CHATS_COLLECTION/$chatId"
    return try {
      val currentUid = requireUserId()
      check(currentUid == sender.uid) { "Authenticated user mismatch; refusing send." }

      val senderKey = identityKeyStore.getOrCreateIdentityKey(sender.uid)
      val chatRef = db.collection(CHATS_COLLECTION).document(chatId)
      val existingChat = findExistingChat(chatId, currentUid)

      val freshReceiverPublic =
        db.collection(PUBLIC_PROFILES_COLLECTION)
          .document(receiver.uid)
          .get()
          .await()
          .toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
      if (existingChat == null && freshReceiverPublic == null) {
        val displayName = receiver.name.ifBlank { "This user" }
        return Result.failure(
          IllegalStateException(
            "$displayName hasn't completed WOWO Chat profile setup yet. Ask them to sign in once first."
          )
        )
      }
      val receiverPubKey =
        (freshReceiverPublic?.publicKey?.takeIf { it.isNotBlank() } ?: receiver.publicKey).trim()
      if (receiverPubKey.isBlank()) {
        val displayName =
          freshReceiverPublic?.name?.takeIf { it.isNotBlank() }
            ?: receiver.name.ifBlank { "This user" }
        return Result.failure(
          IllegalStateException(
            "$displayName hasn't initialized end-to-end encryption yet. Ask them to open WOWO Chat to activate their security key."
          )
        )
      }

      val participants = ChatIdGenerator.sortedParticipants(sender.uid, receiver.uid)
      val isBinaryMedia =
        request.messageType == ChatMessage.TYPE_IMAGE ||
          request.messageType == ChatMessage.TYPE_VIDEO ||
          request.messageType == ChatMessage.TYPE_DOCUMENT

      var freshSenderPublic: PublicProfile? = null
      if (existingChat == null) {
        freshSenderPublic = ensureSenderPublicProfile(sender, senderKey)
      }

      onProgress(0.05f)
      val attachment =
        if (isBinaryMedia) {
          require(request.bytes.isNotEmpty()) { "Attachment file is empty." }
          val mediaId = "med_${UUID.randomUUID().toString().replace("-", "").take(24)}"
          val mediaKey = E2eeCryptoEngine.generateMediaKeyBase64()
          val sha256 = E2eeCryptoEngine.sha256BytesHex(request.bytes)
          val totalSize = request.bytes.size
          val chunkCount = ((totalSize + RAW_CHUNK_SIZE_BYTES - 1) / RAW_CHUNK_SIZE_BYTES)
          require(chunkCount in 1..MAX_MEDIA_CHUNKS) {
            "File is too large for encrypted transfer (max 12 MB)."
          }

          val chunksCollection = chatRef.collection(MEDIA_CHUNKS_SUBCOLLECTION)
          for (idx in 0 until chunkCount) {
            val start = idx * RAW_CHUNK_SIZE_BYTES
            val end = minOf(start + RAW_CHUNK_SIZE_BYTES, totalSize)
            val slice = request.bytes.copyOfRange(start, end)
            val encryptedChunk =
              E2eeCryptoEngine.encryptMediaChunk(
                  chatId = chatId,
                  mediaId = mediaId,
                  chunkIndex = idx,
                  plainBytes = slice,
                  mediaKeyBase64 = mediaKey,
                )
                .getOrThrow()
            val chunkDocId = "${mediaId}_$idx"
            chunksCollection
              .document(chunkDocId)
              .set(
                mapOf(
                  "mediaId" to mediaId,
                  "senderId" to sender.uid,
                  "participants" to participants,
                  "chunkIndex" to idx,
                  "ciphertext" to encryptedChunk.ciphertextBase64,
                  "iv" to encryptedChunk.ivBase64,
                  "createdAt" to FieldValue.serverTimestamp(),
                )
              )
              .await()
            onProgress(0.05f + 0.85f * ((idx + 1f) / chunkCount.toFloat()))
          }

          ChatAttachment(
            type = request.messageType,
            mediaId = mediaId,
            fileName = request.fileName,
            mimeType = request.mimeType,
            byteSize = totalSize.toLong(),
            chunkCount = chunkCount,
            mediaKeyBase64 = mediaKey,
            sha256 = sha256,
            width = request.width,
            height = request.height,
            durationMs = request.durationMs,
            thumbnailBase64 = request.thumbnailBase64,
          )
        } else {
          val point =
            request.locationPoint
              ?: return Result.failure(IllegalArgumentException("Location coordinates are required."))
          ChatAttachment(
            type = request.messageType,
            latitude = point.latitude,
            longitude = point.longitude,
            accuracyMeters = point.accuracyMeters,
            address = point.address,
            liveDurationMinutes = request.liveDurationMinutes,
            liveExpiresAtMs = request.liveExpiresAtMs,
          )
        }

      val keyMap =
        mapOf(
          sender.uid to senderKey.publicKeyBase64,
          receiver.uid to receiverPubKey,
        )
      val payloadPlaintext =
        E2eeCryptoEngine.serializePayload(
          text = ValidationUtils.sanitizeMessageText(request.caption),
          reply = replyTo,
          attachment = attachment,
        )
      val msgEnvelope =
        E2eeCryptoEngine.encryptMessage(
            chatId = chatId,
            senderId = sender.uid,
            plaintext = payloadPlaintext,
            recipientPublicKeys = keyMap,
          )
          .getOrThrow()

      val messageId = "msg_${UUID.randomUUID().toString().replace("-", "")}"
      val msgRef = chatRef.collection(MESSAGES_SUBCOLLECTION).document(messageId)
      val batch = db.batch()
      if (existingChat == null) {
        val trustedSender = freshSenderPublic!!
        val trustedReceiver = freshReceiverPublic!!
        val chatCreatePayload =
          mapOf(
            "chatId" to chatId,
            "participants" to participants,
            "participantNames" to
              mapOf(sender.uid to trustedSender.name, receiver.uid to trustedReceiver.name),
            "participantPhotos" to
              mapOf(
                sender.uid to trustedSender.profileImage,
                receiver.uid to trustedReceiver.profileImage,
              ),
            "lastMessage" to "",
            "lastMessageId" to messageId,
            "lastMessageE2eeVersion" to msgEnvelope.version,
            "lastMessageCiphertext" to msgEnvelope.ciphertext,
            "lastMessageIv" to msgEnvelope.iv,
            "lastMessageEphemeralKey" to msgEnvelope.ephemeralPublicKey,
            "lastMessageWrappedKeys" to msgEnvelope.wrappedKeys,
            "lastMessageTime" to FieldValue.serverTimestamp(),
            "lastSenderId" to sender.uid,
            "unreadCounts" to mapOf(sender.uid to 0L, receiver.uid to 1L),
            "createdAt" to FieldValue.serverTimestamp(),
          )
        batch.set(chatRef, chatCreatePayload)
      } else {
        batch.update(
          chatRef,
          mapOf(
            "lastMessage" to "",
            "lastMessageId" to messageId,
            "lastMessageE2eeVersion" to msgEnvelope.version,
            "lastMessageCiphertext" to msgEnvelope.ciphertext,
            "lastMessageIv" to msgEnvelope.iv,
            "lastMessageEphemeralKey" to msgEnvelope.ephemeralPublicKey,
            "lastMessageWrappedKeys" to msgEnvelope.wrappedKeys,
            "lastMessageTime" to FieldValue.serverTimestamp(),
            "lastSenderId" to sender.uid,
            "unreadCounts.${sender.uid}" to 0L,
            "unreadCounts.${receiver.uid}" to FieldValue.increment(1L),
          ),
        )
      }

      val messagePayload =
        buildMap<String, Any> {
          put("chatId", chatId)
          put("senderId", sender.uid)
          put("receiverId", receiver.uid)
          put("participants", participants)
          put("messageText", "")
          put("e2eeVersion", msgEnvelope.version)
          put("ciphertext", msgEnvelope.ciphertext)
          put("iv", msgEnvelope.iv)
          put("ephemeralPublicKey", msgEnvelope.ephemeralPublicKey)
          put("wrappedKeys", msgEnvelope.wrappedKeys)
          put("timestamp", FieldValue.serverTimestamp())
          put("messageType", request.messageType)
          put("deliveryStatus", ChatMessage.STATUS_SENT)
          if (replyTo != null && replyTo.id.isNotBlank()) {
            put("replyToMessageId", replyTo.id)
          }
          if (isForwarded) {
            put("isForwarded", true)
          }
        }
      batch.set(msgRef, messagePayload)
      batch.commit().await()

      if (request.messageType == ChatMessage.TYPE_LIVE_LOCATION && request.locationPoint != null) {
        publishLiveLocation(
          chatId = chatId,
          sender = sender,
          receiver = receiver,
          point = request.locationPoint,
          expiresAtMs = request.liveExpiresAtMs,
        )
      }

      onProgress(1f)
      Result.success(messageId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, chatPath, auth)
      Result.failure(e)
    }
  }

  private suspend fun ensureSenderPublicProfile(
    sender: UserProfile,
    senderKey: StoredIdentityKey,
  ): PublicProfile {
    val senderPublicRef = db.collection(PUBLIC_PROFILES_COLLECTION).document(sender.uid)
    val existing =
      senderPublicRef
        .get()
        .await()
        .toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    if (existing != null) return existing

    val senderName =
      sender.name.trim().takeIf { it.isNotEmpty() }?.take(ValidationUtils.MAX_NAME_LENGTH)
        ?: "WOWO User"
    val senderPhoto = sender.profileImage.takeIf { ValidationUtils.isValidProfileImage(it) }.orEmpty()
    val senderAbout =
      sender.about.trim().takeIf { it.isNotEmpty() }?.take(ValidationUtils.MAX_ABOUT_LENGTH)
        ?: UserProfile.DEFAULT_ABOUT
    senderPublicRef
      .set(
        mapOf(
          "uid" to sender.uid,
          "name" to senderName,
          "nameLower" to senderName.lowercase(),
          "profileImage" to senderPhoto,
          "about" to senderAbout,
          "publicKey" to senderKey.publicKeyBase64,
          "keyFingerprint" to senderKey.fingerprint,
          "keyVersion" to E2eeCryptoEngine.CURRENT_KEY_VERSION,
          "discoverableByName" to true,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      .await()
    return PublicProfile(
      uid = sender.uid,
      name = senderName,
      nameLower = senderName.lowercase(),
      profileImage = senderPhoto,
      about = senderAbout,
      publicKey = senderKey.publicKeyBase64,
      keyFingerprint = senderKey.fingerprint,
      keyVersion = E2eeCryptoEngine.CURRENT_KEY_VERSION,
      discoverableByName = true,
    )
  }

  override suspend fun downloadAttachmentBytes(
    chatId: String,
    attachment: ChatAttachment,
    onProgress: (Float) -> Unit,
  ): Result<ByteArray> {
    val path = "$CHATS_COLLECTION/$chatId/$MEDIA_CHUNKS_SUBCOLLECTION/${attachment.mediaId}"
    return try {
      requireUserId()
      require(attachment.mediaId.isNotBlank() && attachment.chunkCount > 0) {
        "Invalid attachment metadata."
      }
      val chunksCollection =
        db.collection(CHATS_COLLECTION).document(chatId).collection(MEDIA_CHUNKS_SUBCOLLECTION)
      val output = ByteArrayOutputStream()
      for (idx in 0 until attachment.chunkCount) {
        val snap = chunksCollection.document("${attachment.mediaId}_$idx").get().await()
        if (!snap.exists()) {
          throw IllegalStateException("Encrypted media chunk $idx is missing.")
        }
        val ciphertext = snap.getString("ciphertext").orEmpty()
        val iv = snap.getString("iv").orEmpty()
        val plainChunk =
          E2eeCryptoEngine.decryptMediaChunk(
              chatId = chatId,
              mediaId = attachment.mediaId,
              chunkIndex = idx,
              ciphertextBase64 = ciphertext,
              ivBase64 = iv,
              mediaKeyBase64 = attachment.mediaKeyBase64,
            )
            .getOrThrow()
        output.write(plainChunk)
        onProgress((idx + 1f) / attachment.chunkCount.toFloat())
      }
      val fullBytes = output.toByteArray()
      if (attachment.sha256.isNotBlank()) {
        val actualHash = E2eeCryptoEngine.sha256BytesHex(fullBytes)
        if (!actualHash.equals(attachment.sha256, ignoreCase = true)) {
          return Result.failure(
            IllegalStateException("Attachment integrity verification failed.")
          )
        }
      }
      Result.success(fullBytes)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun publishLiveLocation(
    chatId: String,
    sender: UserProfile,
    receiver: UserProfile,
    point: LiveLocationPoint,
    expiresAtMs: Long,
  ): Result<Unit> {
    val path = "$CHATS_COLLECTION/$chatId/$LIVE_LOCATIONS_SUBCOLLECTION/${sender.uid}"
    return try {
      val uid = requireUserId()
      check(uid == sender.uid) { "Authenticated user mismatch." }
      val senderKey = identityKeyStore.getOrCreateIdentityKey(sender.uid)
      val receiverPubKey =
        if (receiver.publicKey.isNotBlank()) receiver.publicKey
        else
          db.collection(PUBLIC_PROFILES_COLLECTION)
            .document(receiver.uid)
            .get()
            .await()
            .toObject(PublicProfile::class.java)
            ?.publicKey
            .orEmpty()
      if (receiverPubKey.isBlank()) {
        return Result.failure(IllegalStateException("Recipient encryption key is unavailable."))
      }

      val payloadJson =
        JSONObject()
          .apply {
            put("lat", point.latitude)
            put("lng", point.longitude)
            put("acc", point.accuracyMeters.toDouble())
            put("addr", point.address)
            put("ts", point.updatedAtMs)
          }
          .toString()

      val envelope =
        E2eeCryptoEngine.encryptMessage(
            chatId = chatId,
            senderId = sender.uid,
            plaintext = payloadJson,
            recipientPublicKeys =
              mapOf(
                sender.uid to senderKey.publicKeyBase64,
                receiver.uid to receiverPubKey.trim(),
              ),
          )
          .getOrThrow()

      val docPayload =
        mapOf(
          "uid" to sender.uid,
          "isActive" to true,
          "expiresAt" to Timestamp(Date(expiresAtMs)),
          "updatedAt" to FieldValue.serverTimestamp(),
          "e2eeVersion" to envelope.version,
          "ciphertext" to envelope.ciphertext,
          "iv" to envelope.iv,
          "ephemeralPublicKey" to envelope.ephemeralPublicKey,
          "wrappedKeys" to envelope.wrappedKeys,
        )
      db.collection(CHATS_COLLECTION)
        .document(chatId)
        .collection(LIVE_LOCATIONS_SUBCOLLECTION)
        .document(sender.uid)
        .set(docPayload)
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun stopLiveLocation(chatId: String, currentUserId: String): Result<Unit> {
    val path = "$CHATS_COLLECTION/$chatId/$LIVE_LOCATIONS_SUBCOLLECTION/$currentUserId"
    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      db.collection(CHATS_COLLECTION)
        .document(chatId)
        .collection(LIVE_LOCATIONS_SUBCOLLECTION)
        .document(currentUserId)
        .set(
          mapOf(
            "uid" to currentUserId,
            "isActive" to false,
            "expiresAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "e2eeVersion" to E2eeEnvelope.CURRENT_VERSION,
            "ciphertext" to "",
            "iv" to "",
            "ephemeralPublicKey" to "",
            "wrappedKeys" to emptyMap<String, String>(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path, auth)
      Result.failure(e)
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeLiveLocation(
    chatId: String,
    targetUserId: String,
    currentUserId: String,
  ): Flow<LiveLocationState?> {
    val activeUid = auth.currentUser?.uid
    if (currentUserId.isBlank() || activeUid == null || activeUid != currentUserId) {
      return flowOf(null)
    }
    val path = "$CHATS_COLLECTION/$chatId/$LIVE_LOCATIONS_SUBCOLLECTION/$targetUserId"
    return observeChatSummary(chatId)
      .map { it != null }
      .distinctUntilChanged()
      .flatMapLatest { chatExists ->
        if (!chatExists) {
          flowOf(null)
        } else {
          db.collection(CHATS_COLLECTION)
            .document(chatId)
            .collection(LIVE_LOCATIONS_SUBCOLLECTION)
            .document(targetUserId)
            .snapshots()
            .map { snap ->
              if (!snap.exists()) return@map null
              val isActive = snap.getBoolean("isActive") ?: false
              val expiresAtMs = snap.getTimestamp("expiresAt")?.toDate()?.time ?: 0L
              val updatedAtMs =
                snap.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
              val ciphertext = snap.getString("ciphertext").orEmpty()
              var point: LiveLocationPoint? = null
              if (ciphertext.isNotBlank()) {
                val identityKey = identityKeyStore.getIdentityKey(currentUserId)
                if (identityKey != null) {
                  @Suppress("UNCHECKED_CAST")
                  val wrapped = (snap.get("wrappedKeys") as? Map<String, String>) ?: emptyMap()
                  val envelope =
                    E2eeEnvelope(
                      version = (snap.getLong("e2eeVersion") ?: 1L).toInt(),
                      ciphertext = ciphertext,
                      iv = snap.getString("iv").orEmpty(),
                      ephemeralPublicKey = snap.getString("ephemeralPublicKey").orEmpty(),
                      wrappedKeys = wrapped,
                    )
                  E2eeCryptoEngine.decryptMessage(
                      chatId = chatId,
                      senderId = targetUserId,
                      recipientUid = currentUserId,
                      recipientPrivateKey = identityKey.privateKey,
                      envelope = envelope,
                    )
                    .onSuccess { json ->
                      runCatching {
                        val obj = JSONObject(json)
                        point =
                          LiveLocationPoint(
                            latitude = obj.getDouble("lat"),
                            longitude = obj.getDouble("lng"),
                            accuracyMeters = obj.optDouble("acc", 0.0).toFloat(),
                            updatedAtMs = obj.optLong("ts", updatedAtMs),
                            address = obj.optString("addr", ""),
                          )
                      }
                    }
                }
              }
              LiveLocationState(
                uid = targetUserId,
                isActive = isActive && System.currentTimeMillis() < expiresAtMs,
                expiresAtMs = expiresAtMs,
                updatedAtMs = updatedAtMs,
                point = point,
              )
            }
        }
      }
      .catch { error ->
        if (auth.currentUser != null) {
          handleFirestoreError(error, OperationType.GET, path, auth)
        }
        emit(null)
      }
  }

  override suspend fun markChatAsRead(chatId: String, currentUserId: String): Result<Unit> {
    val path = "$CHATS_COLLECTION/$chatId"
    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      val snap = findExistingChat(chatId, uid) ?: return Result.success(Unit)
      val unread = snap.getLong("unreadCounts.$currentUserId") ?: 0L
      if (unread > 0L) {
        snap.reference.update("unreadCounts.$currentUserId", 0L).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun migrateLegacyChatPreviewIfNeeded(chatId: String): Result<Unit> {
    val path = "$CHATS_COLLECTION/$chatId"
    return try {
      val uid = requireUserId()
      val snap = findExistingChat(chatId, uid) ?: return Result.success(Unit)
      val legacyLastMessage = snap.getString("lastMessage").orEmpty()
      val e2eeVersion = snap.getLong("lastMessageE2eeVersion") ?: 0L
      val createdAt = snap.getTimestamp("createdAt")?.toDate()
      if (
        legacyLastMessage.isNotEmpty() &&
          e2eeVersion >= 1L &&
          createdAt != null &&
          createdAt.before(LEGACY_CUTOFF_DATE)
      ) {
        snap.reference.update("lastMessage", "").await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun markMessagesDelivered(
    chatId: String,
    currentUserId: String,
    messages: List<ChatMessage>,
  ): Result<Unit> {
    val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION"
    val targets =
      messages.filter {
        !it.hasPendingWrites &&
          it.timestamp != null &&
          it.messageId.isNotBlank() &&
          it.receiverId == currentUserId &&
          it.deliveryStatus == ChatMessage.STATUS_SENT
      }
    if (targets.isEmpty()) return Result.success(Unit)

    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      val msgsCollection =
        db.collection(CHATS_COLLECTION).document(chatId).collection(MESSAGES_SUBCOLLECTION)
      for (chunk in targets.chunked(BATCH_CHUNK_SIZE)) {
        val batch = db.batch()
        for (msg in chunk) {
          batch.update(
            msgsCollection.document(msg.messageId),
            mapOf(
              "deliveryStatus" to ChatMessage.STATUS_DELIVERED,
              "deliveredAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        batch.commit().await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun acknowledgeChatDelivery(chatId: String, currentUserId: String): Result<Unit> {
    val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION"
    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      val recentSnap =
        db.collection(CHATS_COLLECTION)
          .document(chatId)
          .collection(MESSAGES_SUBCOLLECTION)
          .orderBy("timestamp", Query.Direction.DESCENDING)
          .limit(20)
          .get()
          .await()
      val recentMessages =
        recentSnap.documents.mapNotNull { doc ->
          doc
            .toObject(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      markMessagesDelivered(chatId = chatId, currentUserId = currentUserId, messages = recentMessages)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun markMessagesRead(
    chatId: String,
    currentUserId: String,
    messages: List<ChatMessage>,
  ): Result<Unit> {
    val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION"
    val targets =
      messages.filter {
        !it.hasPendingWrites &&
          it.timestamp != null &&
          it.messageId.isNotBlank() &&
          it.receiverId == currentUserId &&
          (it.deliveryStatus == ChatMessage.STATUS_SENT ||
            it.deliveryStatus == ChatMessage.STATUS_DELIVERED)
      }
    if (targets.isEmpty()) return Result.success(Unit)

    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      val msgsCollection =
        db.collection(CHATS_COLLECTION).document(chatId).collection(MESSAGES_SUBCOLLECTION)
      for (chunk in targets.chunked(BATCH_CHUNK_SIZE)) {
        val batch = db.batch()
        for (msg in chunk) {
          val updates =
            if (msg.deliveryStatus == ChatMessage.STATUS_SENT) {
              mapOf(
                "deliveryStatus" to ChatMessage.STATUS_READ,
                "deliveredAt" to FieldValue.serverTimestamp(),
                "readAt" to FieldValue.serverTimestamp(),
              )
            } else {
              mapOf(
                "deliveryStatus" to ChatMessage.STATUS_READ,
                "readAt" to FieldValue.serverTimestamp(),
              )
            }
          batch.update(msgsCollection.document(msg.messageId), updates)
        }
        batch.commit().await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun editMessage(
    chatId: String,
    currentUserId: String,
    receiver: UserProfile,
    message: ChatMessage,
    newRawText: String,
  ): Result<Unit> {
    val trimmed = ValidationUtils.sanitizeMessageText(newRawText)
    if (!ValidationUtils.isValidMessageText(trimmed)) {
      return Result.failure(IllegalArgumentException("Edited message cannot be empty."))
    }
    if (!message.canEdit(currentUserId)) {
      return Result.failure(
        IllegalStateException("Messages can only be edited by the sender within 15 minutes.")
      )
    }

    val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION/${message.messageId}"
    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      val senderKey = identityKeyStore.getOrCreateIdentityKey(currentUserId)
      val freshReceiverPublic =
        if (receiver.publicKey.isNotBlank()) receiver.publicKey
        else
          db.collection(PUBLIC_PROFILES_COLLECTION)
            .document(receiver.uid)
            .get()
            .await()
            .toObject(PublicProfile::class.java)
            ?.publicKey
            .orEmpty()
      if (freshReceiverPublic.isBlank()) {
        return Result.failure(IllegalStateException("Missing recipient public encryption key."))
      }

      val payloadPlaintext = E2eeCryptoEngine.serializePayload(trimmed, message.replyInfo)
      val newEnvelope =
        E2eeCryptoEngine.encryptMessage(
            chatId = chatId,
            senderId = currentUserId,
            plaintext = payloadPlaintext,
            recipientPublicKeys =
              mapOf(
                currentUserId to senderKey.publicKeyBase64,
                receiver.uid to freshReceiverPublic.trim(),
              ),
          )
          .getOrThrow()

      val updates =
        mapOf(
          "ciphertext" to newEnvelope.ciphertext,
          "iv" to newEnvelope.iv,
          "ephemeralPublicKey" to newEnvelope.ephemeralPublicKey,
          "wrappedKeys" to newEnvelope.wrappedKeys,
          "isEdited" to true,
          "editedAt" to FieldValue.serverTimestamp(),
        )
      db.collection(CHATS_COLLECTION)
        .document(chatId)
        .collection(MESSAGES_SUBCOLLECTION)
        .document(message.messageId)
        .update(updates)
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun deleteMessageForEveryone(
    chatId: String,
    currentUserId: String,
    message: ChatMessage,
  ): Result<Unit> {
    if (!message.canDeleteForEveryone(currentUserId)) {
      return Result.failure(
        IllegalStateException("Messages can only be deleted for everyone within 24 hours.")
      )
    }
    val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION/${message.messageId}"
    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      val chatRef = db.collection(CHATS_COLLECTION).document(chatId)
      val msgRef = chatRef.collection(MESSAGES_SUBCOLLECTION).document(message.messageId)
      val chatSnap = chatRef.get().await()

      val batch = db.batch()
      batch.update(
        msgRef,
        mapOf(
          "isDeletedForEveryone" to true,
          "deletedAt" to FieldValue.serverTimestamp(),
          "ciphertext" to "",
          "iv" to "",
          "ephemeralPublicKey" to "",
          "wrappedKeys" to emptyMap<String, String>(),
          "messageText" to "",
        ),
      )

      if (chatSnap.exists() && chatSnap.getString("lastMessageId") == message.messageId) {
        batch.update(
          chatRef,
          mapOf(
            "lastMessage" to "",
            "lastMessageCiphertext" to "",
            "lastMessageIv" to "",
            "lastMessageEphemeralKey" to "",
            "lastMessageWrappedKeys" to emptyMap<String, String>(),
          ),
        )
      }
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun deleteMessageForMe(
    chatId: String,
    currentUserId: String,
    messageId: String,
  ): Result<Unit> {
    deletedMessagesStore.markDeletedForMe(currentUserId, chatId, messageId)
    return Result.success(Unit)
  }

  override suspend fun setTypingState(
    chatId: String,
    currentUserId: String,
    isTyping: Boolean,
  ): Result<Unit> {
    val path = "$CHATS_COLLECTION/$chatId/$TYPING_STATES_SUBCOLLECTION/$currentUserId"
    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      if (findExistingChat(chatId, uid) == null) {
        return Result.success(Unit)
      }
      db.collection(CHATS_COLLECTION)
        .document(chatId)
        .collection(TYPING_STATES_SUBCOLLECTION)
        .document(currentUserId)
        .set(
          mapOf(
            "isTyping" to isTyping,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path, auth)
      Result.failure(e)
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeTypingState(chatId: String, otherUserId: String): Flow<TypingState?> {
    if (auth.currentUser == null) return flowOf(null)
    val path = "$CHATS_COLLECTION/$chatId/$TYPING_STATES_SUBCOLLECTION/$otherUserId"
    return observeChatSummary(chatId)
      .map { it != null }
      .distinctUntilChanged()
      .flatMapLatest { chatExists ->
        if (!chatExists) {
          flowOf(null)
        } else {
          db.collection(CHATS_COLLECTION)
            .document(chatId)
            .collection(TYPING_STATES_SUBCOLLECTION)
            .document(otherUserId)
            .snapshots()
            .map { snapshot ->
              if (!snapshot.exists()) null
              else
                snapshot.toObject(
                  TypingState::class.java,
                  DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }
        }
      }
      .catch { error ->
        if (auth.currentUser != null) {
          handleFirestoreError(error, OperationType.GET, path, auth)
        }
        emit(null)
      }
  }

  override suspend fun toggleStarMessage(
    currentUserId: String,
    chatId: String,
    messageId: String,
    star: Boolean,
  ): Result<Unit> {
    val path = "$USERS_COLLECTION/$currentUserId/$STARRED_MESSAGES_SUBCOLLECTION/$messageId"
    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      val docRef =
        db.collection(USERS_COLLECTION)
          .document(currentUserId)
          .collection(STARRED_MESSAGES_SUBCOLLECTION)
          .document(messageId)
      if (star) {
        docRef
          .set(
            mapOf(
              "messageId" to messageId,
              "chatId" to chatId,
              "starredAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      } else {
        docRef.delete().await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path, auth)
      Result.failure(e)
    }
  }

  override fun observeStarredMessageIds(currentUserId: String, chatId: String): Flow<Set<String>> {
    val path = "$USERS_COLLECTION/$currentUserId/$STARRED_MESSAGES_SUBCOLLECTION"
    return db
      .collection(USERS_COLLECTION)
      .document(currentUserId)
      .collection(STARRED_MESSAGES_SUBCOLLECTION)
      .whereEqualTo("chatId", chatId)
      .snapshots()
      .map { snapshot -> snapshot.documents.map { it.id }.toSet() }
      .catch { error ->
        if (auth.currentUser?.uid == currentUserId) {
          handleFirestoreError(error, OperationType.LIST, path, auth)
        }
        emit(emptySet())
      }
  }

  private fun decryptChatMessage(message: ChatMessage, currentUserId: String): ChatMessage {
    if (message.isDeletedForEveryone || message.e2eeVersion < 1) return message
    val identityKey = identityKeyStore.getIdentityKey(currentUserId)
      ?: return message.copy(decryptedText = null, decryptionFailed = true)
    val decrypted =
      E2eeCryptoEngine.decryptMessage(
        chatId = message.chatId,
        senderId = message.senderId,
        recipientUid = currentUserId,
        recipientPrivateKey = identityKey.privateKey,
        envelope =
          E2eeEnvelope(
            version = message.e2eeVersion,
            ciphertext = message.ciphertext,
            iv = message.iv,
            ephemeralPublicKey = message.ephemeralPublicKey,
            wrappedKeys = message.wrappedKeys,
          ),
      )
    return decrypted.fold(
      onSuccess = { plain ->
        val parsed = E2eeCryptoEngine.parseDecryptedPayload(plain)
        message.copy(
          decryptedText = parsed.text,
          replyInfo = parsed.reply,
          attachment = parsed.attachment,
          decryptionFailed = false,
        )
      },
      onFailure = { message.copy(decryptedText = null, decryptionFailed = true) },
    )
  }

  private fun decryptSummaryPreview(summary: ChatSummary, currentUserId: String): ChatSummary {
    if (summary.lastMessageE2eeVersion < 1 || summary.lastMessageCiphertext.isBlank()) {
      return summary
    }
    val identityKey = identityKeyStore.getIdentityKey(currentUserId) ?: return summary
    val senderId = summary.lastSenderId.ifBlank { currentUserId }
    val decrypted =
      E2eeCryptoEngine.decryptMessage(
        chatId = summary.chatId,
        senderId = senderId,
        recipientUid = currentUserId,
        recipientPrivateKey = identityKey.privateKey,
        envelope =
          E2eeEnvelope(
            version = summary.lastMessageE2eeVersion,
            ciphertext = summary.lastMessageCiphertext,
            iv = summary.lastMessageIv,
            ephemeralPublicKey = summary.lastMessageEphemeralKey,
            wrappedKeys = summary.lastMessageWrappedKeys,
          ),
      )
    return decrypted.fold(
      onSuccess = { plain ->
        val parsed = E2eeCryptoEngine.parseDecryptedPayload(plain)
        val preview =
          parsed.text.ifBlank { parsed.attachment?.summaryPreviewText().orEmpty() }.take(120)
        summary.copy(decryptedLastMessage = preview)
      },
      onFailure = { summary },
    )
  }

  private companion object {
    const val USERS_COLLECTION = "users"
    const val PUBLIC_PROFILES_COLLECTION = "public_profiles"
    const val CHATS_COLLECTION = "chats"
    const val MESSAGES_SUBCOLLECTION = "messages"
    const val MEDIA_CHUNKS_SUBCOLLECTION = "media_chunks"
    const val LIVE_LOCATIONS_SUBCOLLECTION = "live_locations"
    const val TYPING_STATES_SUBCOLLECTION = "typing_states"
    const val STARRED_MESSAGES_SUBCOLLECTION = "starred_messages"
    const val BATCH_CHUNK_SIZE = 400
    const val RAW_CHUNK_SIZE_BYTES = 450_000
    const val MAX_MEDIA_CHUNKS = 32
    // Legacy cutoff matching Branch 5 in firestore.rules: timestamp.date(2026, 11, 23) UTC
    val LEGACY_CUTOFF_DATE = Date(1795392000000L)
  }
}
