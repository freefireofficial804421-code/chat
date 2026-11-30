package com.example.data.firestore

import com.example.data.crypto.IdentityKeyStore
import com.example.domain.crypto.E2eeCryptoEngine
import com.example.domain.model.AuthUser
import com.example.domain.model.PublicProfile
import com.example.domain.model.UserProfile
import com.example.domain.repository.UserRepository
import com.example.domain.util.ValidationUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

class FirestoreUserRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth,
  private val identityKeyStore: IdentityKeyStore,
) : UserRepository {

  private val profileWriteMutex = Mutex()

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in before accessing user profiles.")

  override suspend fun ensureUserProfile(authUser: AuthUser, fallbackName: String?): Result<Unit> {
    val path = "$USERS_COLLECTION/${authUser.uid}"
    return profileWriteMutex.withLock {
      try {
        val uid = requireUserId()
        check(uid == authUser.uid) { "Authenticated user changed; refusing profile sync." }

        val identityKey = identityKeyStore.getOrCreateIdentityKey(uid)
        val userRef = db.collection(USERS_COLLECTION).document(uid)
        val publicRef = db.collection(PUBLIC_PROFILES_COLLECTION).document(uid)
        val existingUserSnap = userRef.get().await()
        val existingPublicSnap = publicRef.get().await()

        val resolvedDefaultName =
          listOfNotNull(
              fallbackName?.trim()?.takeIf { it.isNotEmpty() },
              authUser.displayName.trim().takeIf { it.isNotEmpty() },
              authUser.email.substringBefore("@").takeIf { it.isNotBlank() },
              authUser.phoneNumber.takeIf { it.isNotBlank() }?.let { "User ${it.takeLast(4)}" },
            )
            .firstOrNull()
            ?.take(ValidationUtils.MAX_NAME_LENGTH) ?: "WOWO User"

        val hasExistingUser = existingUserSnap.exists()
        val existingEmailPrefix = authUser.email.substringBefore("@")
        val currentName = existingUserSnap.getString("name").orEmpty()
        val shouldReplaceNameWithFallback =
          !fallbackName.isNullOrBlank() &&
            (currentName.isBlank() ||
              currentName == "WOWO User" ||
              (existingEmailPrefix.isNotBlank() && currentName == existingEmailPrefix) ||
              currentName.startsWith("User "))

        val batch = db.batch()
        val resolvedName: String
        val resolvedPhoto: String
        val resolvedAbout: String
        val resolvedDiscoverable: Boolean

        if (!hasExistingUser) {
          resolvedName = resolvedDefaultName
          resolvedPhoto =
            authUser.photoUrl.takeIf { ValidationUtils.isValidProfileImage(it) }.orEmpty()
          resolvedAbout = UserProfile.DEFAULT_ABOUT
          resolvedDiscoverable = true

          val createPrivatePayload =
            mapOf(
              "uid" to uid,
              "name" to resolvedName,
              "email" to authUser.email.take(120),
              "phoneNumber" to authUser.phoneNumber.take(25),
              "profileImage" to resolvedPhoto,
              "about" to resolvedAbout,
              "publicKey" to identityKey.publicKeyBase64,
              "keyFingerprint" to identityKey.fingerprint,
              "keyVersion" to E2eeCryptoEngine.CURRENT_KEY_VERSION,
              "discoverableByName" to resolvedDiscoverable,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          batch.set(userRef, createPrivatePayload)
        } else {
          resolvedName =
            (if (shouldReplaceNameWithFallback || currentName.isBlank() || currentName == "WOWO User") {
                resolvedDefaultName
              } else {
                currentName
              })
              .take(ValidationUtils.MAX_NAME_LENGTH)
          val hasStoredPhoto = existingUserSnap.contains("profileImage")
          val existingPhoto = existingUserSnap.getString("profileImage").orEmpty()
          resolvedPhoto =
            when {
              hasStoredPhoto && ValidationUtils.isValidProfileImage(existingPhoto) -> existingPhoto
              else -> authUser.photoUrl.takeIf { ValidationUtils.isValidProfileImage(it) }.orEmpty()
            }
          resolvedAbout =
            (existingUserSnap.getString("about")?.takeIf { it.isNotBlank() }
              ?: UserProfile.DEFAULT_ABOUT)
              .take(ValidationUtils.MAX_ABOUT_LENGTH)
          resolvedDiscoverable = existingUserSnap.getBoolean("discoverableByName") ?: true

          val existingEmail = existingUserSnap.getString("email").orEmpty()
          // firestore.rules allows changing email on update ONLY when email_verified == true in token
          val resolvedEmail =
            when {
              authUser.email.isNotBlank() &&
                (existingEmail == authUser.email || authUser.emailVerified) -> authUser.email
              else -> existingEmail
            }.take(120)

          val existingPhone = existingUserSnap.getString("phoneNumber").orEmpty()
          val resolvedPhone =
            (authUser.phoneNumber.takeIf { it.isNotBlank() } ?: existingPhone).take(25)

          val updates =
            mutableMapOf<String, Any>(
              "name" to resolvedName,
              "email" to resolvedEmail,
              "phoneNumber" to resolvedPhone,
              "profileImage" to resolvedPhoto,
              "publicKey" to identityKey.publicKeyBase64,
              "keyFingerprint" to identityKey.fingerprint,
              "keyVersion" to E2eeCryptoEngine.CURRENT_KEY_VERSION,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          if (existingUserSnap.getString("about").isNullOrBlank()) {
            updates["about"] = resolvedAbout
          }
          if (existingUserSnap.getBoolean("discoverableByName") == null) {
            updates["discoverableByName"] = resolvedDiscoverable
          }
          batch.update(userRef, updates)
        }

        val resolvedNameLower =
          resolvedName.lowercase().take(ValidationUtils.MAX_NAME_LENGTH).ifBlank { "wowo user" }
        if (!existingPublicSnap.exists()) {
          // Strictly non-PII public profile (never contains email or phoneNumber)
          val createPublicPayload =
            mapOf(
              "uid" to uid,
              "name" to resolvedName,
              "nameLower" to resolvedNameLower,
              "profileImage" to resolvedPhoto,
              "about" to resolvedAbout,
              "publicKey" to identityKey.publicKeyBase64,
              "keyFingerprint" to identityKey.fingerprint,
              "keyVersion" to E2eeCryptoEngine.CURRENT_KEY_VERSION,
              "discoverableByName" to resolvedDiscoverable,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          batch.set(publicRef, createPublicPayload)
        } else {
          val publicUpdates =
            mapOf(
              "name" to resolvedName,
              "nameLower" to resolvedNameLower,
              "profileImage" to resolvedPhoto,
              "about" to resolvedAbout,
              "publicKey" to identityKey.publicKeyBase64,
              "keyFingerprint" to identityKey.fingerprint,
              "keyVersion" to E2eeCryptoEngine.CURRENT_KEY_VERSION,
              "discoverableByName" to resolvedDiscoverable,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          batch.update(publicRef, publicUpdates)
        }

        batch.commit().await()
        Result.success(Unit)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, path, auth)
        Result.failure(e)
      }
    }
  }

  override fun observeCurrentUser(uid: String): Flow<UserProfile?> {
    val path = "$USERS_COLLECTION/$uid"
    return db
      .collection(USERS_COLLECTION)
      .document(uid)
      .snapshots()
      .map { snapshot ->
        snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
      }
      .catch { error ->
        val firestoreError = generateSequence(error) { it.cause }.firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        if (auth.currentUser?.uid == uid) {
          handleFirestoreError(error, OperationType.GET, path, auth)
        }
        throw error
      }
  }

  override fun observePublicProfile(uid: String): Flow<PublicProfile?> {
    val path = "$PUBLIC_PROFILES_COLLECTION/$uid"
    return db
      .collection(PUBLIC_PROFILES_COLLECTION)
      .document(uid)
      .snapshots()
      .map { snapshot ->
        if (!snapshot.exists()) null
        else {
          snapshot.toObject(
            PublicProfile::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
      }
      .catch { error ->
        val firestoreError = generateSequence(error) { it.cause }.firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        if (auth.currentUser != null) {
          handleFirestoreError(error, OperationType.GET, path, auth)
        }
        throw error
      }
  }

  override suspend fun getUserById(uid: String): Result<UserProfile?> {
    val currentUid = auth.currentUser?.uid
    val isSelf = currentUid == uid
    val path = if (isSelf) "$USERS_COLLECTION/$uid" else "$PUBLIC_PROFILES_COLLECTION/$uid"
    return try {
      requireUserId()
      if (isSelf) {
        val snapshot = db.collection(USERS_COLLECTION).document(uid).get().await()
        Result.success(
          snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        )
      } else {
        val snapshot = db.collection(PUBLIC_PROFILES_COLLECTION).document(uid).get().await()
        val pub =
          snapshot.toObject(
            PublicProfile::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        Result.success(pub?.toUserProfile())
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, path, auth)
      Result.failure(e)
    }
  }

  override suspend fun getPublicProfile(uid: String): Result<PublicProfile?> {
    val path = "$PUBLIC_PROFILES_COLLECTION/$uid"
    return try {
      requireUserId()
      val snapshot = db.collection(PUBLIC_PROFILES_COLLECTION).document(uid).get().await()
      val pub =
        snapshot.toObject(
          PublicProfile::class.java,
          DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
        )
      Result.success(pub)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, path, auth)
      Result.failure(e)
    }
  }

  override fun observeDiscoverableProfiles(currentUserId: String): Flow<List<PublicProfile>> {
    val activeUid = auth.currentUser?.uid
    if (currentUserId.isBlank() || activeUid == null || activeUid != currentUserId) {
      return flowOf(emptyList())
    }
    return db
      .collection(PUBLIC_PROFILES_COLLECTION)
      .whereEqualTo("discoverableByName", true)
      .limit(DISCOVERABLE_USERS_LIMIT)
      .snapshots()
      .map { snapshot ->
        snapshot.documents
          .mapNotNull { doc ->
            val raw =
              doc.toObject(
                PublicProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
              ) ?: return@mapNotNull null
            val resolvedUid = raw.uid.ifBlank { doc.id }
            if (resolvedUid.isBlank() || resolvedUid == currentUserId || !raw.discoverableByName) {
              null
            } else if (raw.uid.isBlank()) {
              raw.copy(uid = resolvedUid)
            } else {
              raw
            }
          }
          .sortedBy { it.nameLower.ifBlank { it.name.lowercase() } }
      }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }.firstOrNull { it is FirebaseFirestoreException }
        if (firestoreError == null && error is CancellationException) throw error
        if (auth.currentUser != null) {
          handleFirestoreError(error, OperationType.LIST, PUBLIC_PROFILES_COLLECTION, auth)
        }
        throw error
      }
  }

  override suspend fun searchDiscoverableProfiles(
    currentUserId: String,
    nameQuery: String,
  ): Result<List<PublicProfile>> {
    val trimmed = nameQuery.trim().lowercase()
    return try {
      val uid = requireUserId()
      check(uid == currentUserId) { "Authenticated user mismatch." }
      // Rule-enforced opt-in query: ONLY discoverableByName == true documents can be listed
      val snapshot =
        db.collection(PUBLIC_PROFILES_COLLECTION)
          .whereEqualTo("discoverableByName", true)
          .limit(DISCOVERABLE_USERS_LIMIT)
          .get()
          .await()

      val results =
        snapshot.documents
          .mapNotNull { doc ->
            val raw =
              doc.toObject(
                PublicProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
              ) ?: return@mapNotNull null
            val resolvedUid = raw.uid.ifBlank { doc.id }
            if (resolvedUid.isBlank() || resolvedUid == currentUserId || !raw.discoverableByName) {
              null
            } else if (raw.uid.isBlank()) {
              raw.copy(uid = resolvedUid)
            } else {
              raw
            }
          }
          .filter { profile ->
            trimmed.isEmpty() ||
              profile.name.lowercase().contains(trimmed) ||
              profile.nameLower.lowercase().contains(trimmed) ||
              profile.about.lowercase().contains(trimmed) ||
              profile.uid.lowercase().startsWith(trimmed)
          }
          .sortedBy { it.nameLower.ifBlank { it.name.lowercase() } }
      Result.success(results)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.LIST, PUBLIC_PROFILES_COLLECTION, auth)
      Result.failure(e)
    }
  }

  override suspend fun updateProfileName(uid: String, newName: String): Result<Unit> {
    val trimmedName = newName.trim()
    if (!ValidationUtils.isValidName(trimmedName)) {
      return Result.failure(
        IllegalArgumentException("Name must be between 1 and ${ValidationUtils.MAX_NAME_LENGTH} characters.")
      )
    }
    val path = "$USERS_COLLECTION/$uid"
    return profileWriteMutex.withLock {
      try {
        val currentUid = requireUserId()
        check(currentUid == uid) { "Refusing cross-user profile update." }
        val userRef = db.collection(USERS_COLLECTION).document(uid)
        val publicRef = db.collection(PUBLIC_PROFILES_COLLECTION).document(uid)
        val publicSnap = publicRef.get().await()

        val publicPhoto =
          if (publicSnap.exists()) publicSnap.getString("profileImage").orEmpty() else ""

        val batch = db.batch()
        batch.update(
          userRef,
          mapOf("name" to trimmedName, "updatedAt" to FieldValue.serverTimestamp()),
        )
        if (publicSnap.exists()) {
          batch.update(
            publicRef,
            mapOf(
              "name" to trimmedName,
              "nameLower" to trimmedName.lowercase().take(ValidationUtils.MAX_NAME_LENGTH),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        batch.commit().await()

        val chatsSnap =
          db.collection(CHATS_COLLECTION).whereArrayContains("participants", uid).get().await()
        if (!chatsSnap.isEmpty) {
          for (chunk in chatsSnap.documents.chunked(400)) {
            val chatBatch = db.batch()
            for (doc in chunk) {
              chatBatch.update(
                doc.reference,
                mapOf(
                  "participantNames.$uid" to trimmedName,
                  "participantPhotos.$uid" to publicPhoto,
                ),
              )
            }
            chatBatch.commit().await()
          }
        }
        Result.success(Unit)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, path, auth)
        Result.failure(e)
      }
    }
  }

  override suspend fun updateProfileAbout(uid: String, newAbout: String): Result<Unit> {
    val trimmedAbout = newAbout.trim()
    if (!ValidationUtils.isValidAbout(trimmedAbout)) {
      return Result.failure(
        IllegalArgumentException("About text must be ${ValidationUtils.MAX_ABOUT_LENGTH} characters or less.")
      )
    }
    val resolvedAbout = trimmedAbout.ifBlank { UserProfile.DEFAULT_ABOUT }
    val path = "$USERS_COLLECTION/$uid"
    return profileWriteMutex.withLock {
      try {
        val currentUid = requireUserId()
        check(currentUid == uid) { "Refusing cross-user profile update." }
        val userRef = db.collection(USERS_COLLECTION).document(uid)
        val publicRef = db.collection(PUBLIC_PROFILES_COLLECTION).document(uid)
        val publicSnap = publicRef.get().await()

        val batch = db.batch()
        batch.update(
          userRef,
          mapOf("about" to resolvedAbout, "updatedAt" to FieldValue.serverTimestamp()),
        )
        if (publicSnap.exists()) {
          batch.update(
            publicRef,
            mapOf("about" to resolvedAbout, "updatedAt" to FieldValue.serverTimestamp()),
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
  }

  override suspend fun updateProfileImage(uid: String, imageDataUri: String): Result<Unit> {
    if (!ValidationUtils.isValidProfileImage(imageDataUri)) {
      return Result.failure(
        IllegalArgumentException("Profile image must be a valid JPEG/PNG/WebP image under 20 KB.")
      )
    }
    val path = "$USERS_COLLECTION/$uid"
    return profileWriteMutex.withLock {
      try {
        val currentUid = requireUserId()
        check(currentUid == uid) { "Refusing cross-user profile photo update." }
        val userRef = db.collection(USERS_COLLECTION).document(uid)
        val publicRef = db.collection(PUBLIC_PROFILES_COLLECTION).document(uid)
        val userSnap = userRef.get().await()
        val publicSnap = publicRef.get().await()

        val resolvedName =
          (publicSnap.getString("name")?.takeIf { it.isNotBlank() }
            ?: userSnap.getString("name")?.takeIf { it.isNotBlank() }
            ?: "WOWO User")
            .take(ValidationUtils.MAX_NAME_LENGTH)

        val batch = db.batch()
        batch.update(
          userRef,
          mapOf("profileImage" to imageDataUri, "updatedAt" to FieldValue.serverTimestamp()),
        )
        if (publicSnap.exists()) {
          batch.update(
            publicRef,
            mapOf("profileImage" to imageDataUri, "updatedAt" to FieldValue.serverTimestamp()),
          )
        } else {
          val identityKey = identityKeyStore.getOrCreateIdentityKey(uid)
          batch.set(
            publicRef,
            mapOf(
              "uid" to uid,
              "name" to resolvedName,
              "nameLower" to resolvedName.lowercase().take(ValidationUtils.MAX_NAME_LENGTH),
              "profileImage" to imageDataUri,
              "about" to (userSnap.getString("about")?.takeIf { it.isNotBlank() }
                ?: UserProfile.DEFAULT_ABOUT),
              "publicKey" to identityKey.publicKeyBase64,
              "keyFingerprint" to identityKey.fingerprint,
              "keyVersion" to E2eeCryptoEngine.CURRENT_KEY_VERSION,
              "discoverableByName" to (userSnap.getBoolean("discoverableByName") ?: true),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        batch.commit().await()

        val chatsSnap =
          db.collection(CHATS_COLLECTION).whereArrayContains("participants", uid).get().await()
        if (!chatsSnap.isEmpty) {
          for (chunk in chatsSnap.documents.chunked(400)) {
            val chatBatch = db.batch()
            for (doc in chunk) {
              chatBatch.update(
                doc.reference,
                mapOf(
                  "participantNames.$uid" to resolvedName,
                  "participantPhotos.$uid" to imageDataUri,
                ),
              )
            }
            chatBatch.commit().await()
          }
        }
        Result.success(Unit)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, path, auth)
        Result.failure(e)
      }
    }
  }

  override suspend fun updateDiscoverableByName(uid: String, discoverable: Boolean): Result<Unit> {
    val path = "$PUBLIC_PROFILES_COLLECTION/$uid"
    return profileWriteMutex.withLock {
      try {
        val currentUid = requireUserId()
        check(currentUid == uid) { "Refusing cross-user privacy setting update." }
        val userRef = db.collection(USERS_COLLECTION).document(uid)
        val publicRef = db.collection(PUBLIC_PROFILES_COLLECTION).document(uid)
        val publicSnap = publicRef.get().await()

        val batch = db.batch()
        batch.update(
          userRef,
          mapOf("discoverableByName" to discoverable, "updatedAt" to FieldValue.serverTimestamp()),
        )
        if (publicSnap.exists()) {
          batch.update(
            publicRef,
            mapOf("discoverableByName" to discoverable, "updatedAt" to FieldValue.serverTimestamp()),
          )
        } else {
          val currentUserSnap = userRef.get().await()
          val identityKey = identityKeyStore.getOrCreateIdentityKey(uid)
          val name =
            (currentUserSnap.getString("name")?.takeIf { it.isNotBlank() } ?: "WOWO User")
              .take(ValidationUtils.MAX_NAME_LENGTH)
          batch.set(
            publicRef,
            mapOf(
              "uid" to uid,
              "name" to name,
              "nameLower" to name.lowercase().take(ValidationUtils.MAX_NAME_LENGTH),
              "profileImage" to currentUserSnap.getString("profileImage").orEmpty(),
              "about" to (currentUserSnap.getString("about")?.takeIf { it.isNotBlank() }
                ?: UserProfile.DEFAULT_ABOUT),
              "publicKey" to identityKey.publicKeyBase64,
              "keyFingerprint" to identityKey.fingerprint,
              "keyVersion" to E2eeCryptoEngine.CURRENT_KEY_VERSION,
              "discoverableByName" to discoverable,
              "updatedAt" to FieldValue.serverTimestamp(),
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
  }

  private companion object {
    const val USERS_COLLECTION = "users"
    const val PUBLIC_PROFILES_COLLECTION = "public_profiles"
    const val CHATS_COLLECTION = "chats"
    const val DISCOVERABLE_USERS_LIMIT = 200L
  }
}
