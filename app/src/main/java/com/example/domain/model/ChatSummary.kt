package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class ChatSummary(
  @DocumentId val docId: String = "",
  val chatId: String = "",
  val participants: List<String> = emptyList(),
  val participantNames: Map<String, String> = emptyMap(),
  val participantPhotos: Map<String, String> = emptyMap(),
  val lastMessage: String = "",
  val lastMessageId: String = "",
  val lastMessageE2eeVersion: Int = 0,
  val lastMessageCiphertext: String = "",
  val lastMessageIv: String = "",
  val lastMessageEphemeralKey: String = "",
  val lastMessageWrappedKeys: Map<String, String> = emptyMap(),
  @ServerTimestamp val lastMessageTime: Timestamp? = null,
  val lastSenderId: String = "",
  val unreadCounts: Map<String, Long> = emptyMap(),
  @ServerTimestamp val createdAt: Timestamp? = null,
  @get:Exclude val decryptedLastMessage: String? = null,
) {
  @get:Exclude
  val displayLastMessage: String
    get() =
      when {
        lastMessageE2eeVersion >= 1 && lastMessageCiphertext.isBlank() && lastMessageId.isNotBlank() ->
          ChatMessage.DELETED_MESSAGE_TEXT
        lastMessageE2eeVersion >= 1 && decryptedLastMessage != null -> decryptedLastMessage
        lastMessageE2eeVersion >= 1 && lastMessageCiphertext.isNotBlank() -> "Encrypted message"
        lastMessage.isNotBlank() -> lastMessage
        else -> ""
      }

  fun otherParticipantId(currentUserId: String): String =
    participants.firstOrNull { it != currentUserId } ?: ""

  fun otherParticipantName(currentUserId: String): String {
    val otherId = otherParticipantId(currentUserId)
    return participantNames[otherId]?.takeIf { it.isNotBlank() } ?: "WOWO User"
  }

  fun otherParticipantPhoto(currentUserId: String): String {
    val otherId = otherParticipantId(currentUserId)
    return participantPhotos[otherId].orEmpty()
  }

  fun unreadCountFor(currentUserId: String): Int =
    (unreadCounts[currentUserId] ?: 0L).toInt().coerceAtLeast(0)
}
