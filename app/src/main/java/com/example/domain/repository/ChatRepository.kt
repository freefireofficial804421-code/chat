package com.example.domain.repository

import com.example.domain.TypingState
import com.example.domain.crypto.QuotedReplyInfo
import com.example.domain.model.ChatAttachment
import com.example.domain.model.ChatMessage
import com.example.domain.model.ChatSummary
import com.example.domain.model.LiveLocationPoint
import com.example.domain.model.LiveLocationState
import com.example.domain.model.OutgoingAttachmentRequest
import com.example.domain.model.UserProfile
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow

interface ChatRepository {
  fun observeUserChats(currentUserId: String): Flow<List<ChatSummary>>

  fun observeChatSummary(chatId: String): Flow<ChatSummary?>

  fun observeMessages(
    chatId: String,
    currentUserId: String,
    limit: Int = DEFAULT_PAGE_SIZE,
  ): Flow<List<ChatMessage>>

  suspend fun loadOlderMessages(
    chatId: String,
    currentUserId: String,
    beforeTimestamp: Timestamp,
    limit: Int = DEFAULT_PAGE_SIZE,
  ): Result<List<ChatMessage>>

  suspend fun sendMessage(
    sender: UserProfile,
    receiver: UserProfile,
    rawText: String,
    replyTo: QuotedReplyInfo? = null,
    isForwarded: Boolean = false,
  ): Result<Unit>

  suspend fun sendAttachmentMessage(
    sender: UserProfile,
    receiver: UserProfile,
    request: OutgoingAttachmentRequest,
    replyTo: QuotedReplyInfo? = null,
    isForwarded: Boolean = false,
    onProgress: (Float) -> Unit = {},
  ): Result<String>

  suspend fun downloadAttachmentBytes(
    chatId: String,
    attachment: ChatAttachment,
    onProgress: (Float) -> Unit = {},
  ): Result<ByteArray>

  suspend fun publishLiveLocation(
    chatId: String,
    sender: UserProfile,
    receiver: UserProfile,
    point: LiveLocationPoint,
    expiresAtMs: Long,
  ): Result<Unit>

  suspend fun stopLiveLocation(chatId: String, currentUserId: String): Result<Unit>

  fun observeLiveLocation(
    chatId: String,
    targetUserId: String,
    currentUserId: String,
  ): Flow<LiveLocationState?>

  suspend fun markChatAsRead(chatId: String, currentUserId: String): Result<Unit>

  suspend fun migrateLegacyChatPreviewIfNeeded(chatId: String): Result<Unit>

  suspend fun markMessagesDelivered(
    chatId: String,
    currentUserId: String,
    messages: List<ChatMessage>,
  ): Result<Unit>

  suspend fun acknowledgeChatDelivery(chatId: String, currentUserId: String): Result<Unit>

  suspend fun markMessagesRead(
    chatId: String,
    currentUserId: String,
    messages: List<ChatMessage>,
  ): Result<Unit>

  suspend fun editMessage(
    chatId: String,
    currentUserId: String,
    receiver: UserProfile,
    message: ChatMessage,
    newRawText: String,
  ): Result<Unit>

  suspend fun deleteMessageForEveryone(
    chatId: String,
    currentUserId: String,
    message: ChatMessage,
  ): Result<Unit>

  suspend fun deleteMessageForMe(
    chatId: String,
    currentUserId: String,
    messageId: String,
  ): Result<Unit>

  suspend fun setTypingState(
    chatId: String,
    currentUserId: String,
    isTyping: Boolean,
  ): Result<Unit>

  fun observeTypingState(chatId: String, otherUserId: String): Flow<TypingState?>

  suspend fun toggleStarMessage(
    currentUserId: String,
    chatId: String,
    messageId: String,
    star: Boolean,
  ): Result<Unit>

  fun observeStarredMessageIds(currentUserId: String, chatId: String): Flow<Set<String>>

  companion object {
    const val DEFAULT_PAGE_SIZE = 50
  }
}
