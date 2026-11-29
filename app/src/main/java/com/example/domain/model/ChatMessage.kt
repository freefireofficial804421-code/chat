package com.example.domain.model

import androidx.annotation.Keep
import com.example.domain.crypto.QuotedReplyInfo
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class ChatMessage(
  @DocumentId val messageId: String = "",
  val chatId: String = "",
  val senderId: String = "",
  val receiverId: String = "",
  val participants: List<String> = emptyList(),
  val messageText: String = "",
  val e2eeVersion: Int = 0,
  val ciphertext: String = "",
  val iv: String = "",
  val ephemeralPublicKey: String = "",
  val wrappedKeys: Map<String, String> = emptyMap(),
  @ServerTimestamp val timestamp: Timestamp? = null,
  val messageType: String = TYPE_TEXT,
  val deliveryStatus: String = STATUS_SENT,
  @ServerTimestamp val deliveredAt: Timestamp? = null,
  @ServerTimestamp val readAt: Timestamp? = null,
  @get:PropertyName("isEdited") @field:PropertyName("isEdited") val isEdited: Boolean = false,
  @ServerTimestamp val editedAt: Timestamp? = null,
  @get:PropertyName("isDeletedForEveryone")
  @field:PropertyName("isDeletedForEveryone")
  val isDeletedForEveryone: Boolean = false,
  @ServerTimestamp val deletedAt: Timestamp? = null,
  val replyToMessageId: String? = null,
  @get:PropertyName("isForwarded") @field:PropertyName("isForwarded") val isForwarded: Boolean = false,
  @get:Exclude val decryptedText: String? = null,
  @get:Exclude val replyInfo: QuotedReplyInfo? = null,
  @get:Exclude val attachment: ChatAttachment? = null,
  @get:Exclude val decryptionFailed: Boolean = false,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  @get:Exclude
  val displayContent: String
    get() =
      when {
        isDeletedForEveryone -> DELETED_MESSAGE_TEXT
        e2eeVersion >= 1 && decryptedText != null ->
          decryptedText.ifBlank { attachment?.summaryPreviewText().orEmpty() }
        e2eeVersion >= 1 && decryptionFailed -> "Unable to decrypt message on this device."
        e2eeVersion >= 1 -> "Encrypted message"
        else -> messageText
      }

  @get:Exclude
  val encrypted: Boolean
    get() = e2eeVersion >= 1

  fun canEdit(currentUserId: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
    if (
      senderId != currentUserId ||
        isDeletedForEveryone ||
        e2eeVersion < 1 ||
        hasPendingWrites ||
        messageType != TYPE_TEXT
    ) {
      return false
    }
    val sentAtMillis = timestamp?.toDate()?.time ?: return false
    return (nowMillis - sentAtMillis) in 0L..EDIT_WINDOW_MILLIS
  }

  fun canDeleteForEveryone(
    currentUserId: String,
    nowMillis: Long = System.currentTimeMillis(),
  ): Boolean {
    if (senderId != currentUserId || isDeletedForEveryone || e2eeVersion < 1 || hasPendingWrites) {
      return false
    }
    val sentAtMillis = timestamp?.toDate()?.time ?: return false
    return (nowMillis - sentAtMillis) in 0L..DELETE_FOR_EVERYONE_WINDOW_MILLIS
  }

  companion object {
    const val TYPE_TEXT = "TEXT"
    const val TYPE_IMAGE = "IMAGE"
    const val TYPE_VIDEO = "VIDEO"
    const val TYPE_DOCUMENT = "DOCUMENT"
    const val TYPE_LOCATION = "LOCATION"
    const val TYPE_LIVE_LOCATION = "LIVE_LOCATION"
    const val STATUS_SENT = "SENT"
    const val STATUS_DELIVERED = "DELIVERED"
    const val STATUS_READ = "READ"
    const val DELETED_MESSAGE_TEXT = "This message was deleted"
    const val EDIT_WINDOW_MILLIS = 15L * 60L * 1000L
    const val DELETE_FOR_EVERYONE_WINDOW_MILLIS = 24L * 60L * 60L * 1000L
  }
}
