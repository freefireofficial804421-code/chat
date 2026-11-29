package com.example.ui.screens.chat

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.toUserFriendlyFirestoreMessage
import com.example.data.location.LiveLocationManager
import com.example.data.media.MediaFileHelper
import com.example.domain.TypingStateTracker
import com.example.domain.crypto.QuotedReplyInfo
import com.example.domain.model.ChatAttachment
import com.example.domain.model.ChatMessage
import com.example.domain.model.LiveLocationPoint
import com.example.domain.model.LiveLocationState
import com.example.domain.model.OutgoingAttachmentRequest
import com.example.domain.model.PublicProfile
import com.example.domain.model.TransferProgress
import com.example.domain.model.UiState
import com.example.domain.model.UserProfile
import com.example.domain.repository.ChatRepository
import com.example.domain.repository.UserRepository
import com.example.domain.util.ValidationUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatComposerState(
  val draftText: String = "",
  val isSending: Boolean = false,
  val sendError: String? = null,
  val replyingTo: ChatMessage? = null,
  val editingMessage: ChatMessage? = null,
)

class ChatDetailViewModel(
  private val chatRepository: ChatRepository,
  private val userRepository: UserRepository,
  val currentUserId: String,
  val chatId: String,
  val otherUserId: String,
  private val liveLocationManager: LiveLocationManager? = null,
) : ViewModel() {

  private val _otherUser = MutableStateFlow<UserProfile?>(null)
  val otherUser: StateFlow<UserProfile?> = _otherUser.asStateFlow()

  private val _currentUser = MutableStateFlow<UserProfile?>(null)
  val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

  private val _composerState = MutableStateFlow(ChatComposerState())
  val composerState: StateFlow<ChatComposerState> = _composerState.asStateFlow()

  private val _isSearchVisible = MutableStateFlow(false)
  val isSearchVisible: StateFlow<Boolean> = _isSearchVisible.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _olderMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
  private val _isLoadingOlder = MutableStateFlow(false)
  val isLoadingOlder: StateFlow<Boolean> = _isLoadingOlder.asStateFlow()

  private val _hasMoreOlder = MutableStateFlow(true)
  val hasMoreOlder: StateFlow<Boolean> = _hasMoreOlder.asStateFlow()

  private val _forwardTargets = MutableStateFlow<List<PublicProfile>>(emptyList())
  val forwardTargets: StateFlow<List<PublicProfile>> = _forwardTargets.asStateFlow()

  private val _activeUploads = MutableStateFlow<List<TransferProgress>>(emptyList())
  val activeUploads: StateFlow<List<TransferProgress>> = _activeUploads.asStateFlow()

  private val _downloadingStates = MutableStateFlow<Map<String, TransferProgress>>(emptyMap())
  val downloadingStates: StateFlow<Map<String, TransferProgress>> = _downloadingStates.asStateFlow()

  private val _cachedFiles = MutableStateFlow<Map<String, File>>(emptyMap())
  val cachedFiles: StateFlow<Map<String, File>> = _cachedFiles.asStateFlow()

  private val _locationPreviewState = MutableStateFlow<UiState<LiveLocationPoint>?>(null)
  val locationPreviewState: StateFlow<UiState<LiveLocationPoint>?> = _locationPreviewState.asStateFlow()

  private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

  private val typingTracker = TypingStateTracker(viewModelScope)
  val isOtherTyping: StateFlow<Boolean> = typingTracker.isTypingVisible

  private var typingIdleJob: Job? = null
  private var lastTypingSentTrueAt = 0L
  private var isCurrentlyAdvertisingTyping = false
  private var legacyMigrationTriggered = false
  private val acknowledgedReadIds = mutableSetOf<String>()

  val starredMessageIds: StateFlow<Set<String>> =
    chatRepository
      .observeStarredMessageIds(currentUserId = currentUserId, chatId = chatId)
      .catch { emit(emptySet()) }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptySet(),
      )

  val myLiveLocation: StateFlow<LiveLocationState?> =
    combine(
      chatRepository
        .observeLiveLocation(chatId = chatId, targetUserId = currentUserId, currentUserId = currentUserId)
        .catch { emit(null) },
      liveLocationManager?.activeSessions ?: MutableStateFlow(emptyMap()),
    ) { serverState, localSessions ->
      val local = localSessions[chatId]
      when {
        serverState != null -> serverState
        local != null ->
          LiveLocationState(
            uid = currentUserId,
            isActive = local.expiresAtMs > System.currentTimeMillis(),
            expiresAtMs = local.expiresAtMs,
            updatedAtMs = System.currentTimeMillis(),
            point = null,
          )
        else -> null
      }
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null,
      )

  val otherLiveLocation: StateFlow<LiveLocationState?> =
    (if (otherUserId.isBlank()) {
      MutableStateFlow<LiveLocationState?>(null)
    } else {
      chatRepository
        .observeLiveLocation(chatId = chatId, targetUserId = otherUserId, currentUserId = currentUserId)
        .catch { emit(null) }
    })
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null,
      )

  private val liveMessagesState: StateFlow<UiState<List<ChatMessage>>> =
    chatRepository
      .observeMessages(chatId = chatId, currentUserId = currentUserId)
      .map<List<ChatMessage>, UiState<List<ChatMessage>>> { messages ->
        markReadAsync(messages)
        if (messages.size < ChatRepository.DEFAULT_PAGE_SIZE && _olderMessages.value.isEmpty()) {
          _hasMoreOlder.value = false
        }
        UiState.Success(messages)
      }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing messages", rootError)
        emit(
          UiState.Error(
            rootError.toUserFriendlyFirestoreMessage("Unable to load messages for this chat.")
          )
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  val allMessagesState: StateFlow<UiState<List<ChatMessage>>> =
    combine(liveMessagesState, _olderMessages) { liveState, older ->
      when (liveState) {
        is UiState.Loading -> UiState.Loading
        is UiState.Error -> liveState
        is UiState.Success -> {
          if (older.isEmpty()) {
            liveState
          } else {
            val byId = linkedMapOf<String, ChatMessage>()
            for (msg in older) {
              if (msg.messageId.isNotBlank()) byId[msg.messageId] = msg
            }
            for (msg in liveState.data) {
              if (msg.messageId.isNotBlank()) byId[msg.messageId] = msg
            }
            val merged =
              byId.values.sortedWith(
                compareBy(
                  { it.timestamp?.seconds ?: Long.MAX_VALUE },
                  { it.timestamp?.nanoseconds ?: Int.MAX_VALUE },
                  { it.messageId },
                )
              )
            UiState.Success(merged)
          }
        }
      }
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  val messagesState: StateFlow<UiState<List<ChatMessage>>> =
    combine(allMessagesState, _searchQuery) { state, query ->
      val trimmed = query.trim().lowercase()
      if (state is UiState.Success && trimmed.isNotEmpty()) {
        UiState.Success(
          state.data.filter { msg ->
            !msg.isDeletedForEveryone && msg.displayContent.lowercase().contains(trimmed)
          }
        )
      } else {
        state
      }
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  init {
    loadParticipants()
    observeChatSummaryForMigration()
    observeTyping()
    markChatUnreadResetAsync()
  }

  private fun loadParticipants() {
    if (otherUserId.isNotBlank()) {
      viewModelScope.launch {
        userRepository
          .observePublicProfile(otherUserId)
          .catch { err ->
            Log.w(TAG, "Error observing recipient public profile", err)
            userRepository.getUserById(otherUserId).fold(
              onSuccess = { profile -> _otherUser.value = profile },
              onFailure = { fetchErr ->
                _snackbarEvents.tryEmit(
                  fetchErr.toUserFriendlyFirestoreMessage("Could not load recipient profile.")
                )
              },
            )
          }
          .collect { pub ->
            if (pub != null) {
              _otherUser.value = pub.toUserProfile()
            } else {
              userRepository.getUserById(otherUserId).onSuccess { fallback ->
                if (fallback != null) _otherUser.value = fallback
              }
            }
          }
      }
    }
    if (currentUserId.isNotBlank()) {
      viewModelScope.launch {
        userRepository
          .observeCurrentUser(currentUserId)
          .catch { err ->
            Log.w(TAG, "Error observing current user profile", err)
            userRepository.getUserById(currentUserId).onSuccess { profile ->
              _currentUser.value = profile
            }
          }
          .collect { profile ->
            if (profile != null) {
              _currentUser.value = profile
            } else {
              userRepository.getUserById(currentUserId).onSuccess { fallback ->
                if (fallback != null) _currentUser.value = fallback
              }
            }
          }
      }
    }
  }

  private fun observeChatSummaryForMigration() {
    viewModelScope.launch {
      chatRepository
        .observeChatSummary(chatId)
        .catch { /* Handled gracefully; chat may not exist yet */ }
        .collect { summary ->
          if (
            summary != null &&
              summary.lastMessage.isNotEmpty() &&
              summary.lastMessageE2eeVersion >= 1 &&
              !legacyMigrationTriggered
          ) {
            legacyMigrationTriggered = true
            chatRepository.migrateLegacyChatPreviewIfNeeded(chatId)
          }
        }
    }
  }

  private fun observeTyping() {
    if (otherUserId.isBlank()) return
    viewModelScope.launch {
      chatRepository.observeTypingState(chatId = chatId, otherUserId = otherUserId).collect { state ->
        typingTracker.onTypingStateReceived(state)
      }
    }
  }

  private fun markChatUnreadResetAsync() {
    viewModelScope.launch {
      chatRepository.markChatAsRead(chatId = chatId, currentUserId = currentUserId)
    }
  }

  private fun markReadAsync(messages: List<ChatMessage>) {
    val unreadIncoming =
      messages.filter {
        !it.hasPendingWrites &&
          it.timestamp != null &&
          it.messageId.isNotBlank() &&
          it.receiverId == currentUserId &&
          it.deliveryStatus != ChatMessage.STATUS_READ &&
          it.messageId !in acknowledgedReadIds
      }
    if (unreadIncoming.isEmpty()) return
    acknowledgedReadIds.addAll(unreadIncoming.map { it.messageId })
    viewModelScope.launch {
      chatRepository.markChatAsRead(chatId = chatId, currentUserId = currentUserId)
      chatRepository.markMessagesRead(
        chatId = chatId,
        currentUserId = currentUserId,
        messages = unreadIncoming,
      )
    }
  }

  fun onDraftChanged(text: String) {
    _composerState.update { it.copy(draftText = text, sendError = null) }
    val isEditing = _composerState.value.editingMessage != null
    if (!isEditing) {
      updateTypingSignal(text.isNotBlank())
    }
  }

  private fun updateTypingSignal(isTypingNow: Boolean) {
    typingIdleJob?.cancel()
    if (!isTypingNow) {
      if (isCurrentlyAdvertisingTyping) {
        isCurrentlyAdvertisingTyping = false
        viewModelScope.launch {
          chatRepository.setTypingState(chatId = chatId, currentUserId = currentUserId, isTyping = false)
        }
      }
      return
    }

    val now = System.currentTimeMillis()
    if (!isCurrentlyAdvertisingTyping || now - lastTypingSentTrueAt >= TYPING_EMIT_THROTTLE_MILLIS) {
      isCurrentlyAdvertisingTyping = true
      lastTypingSentTrueAt = now
      viewModelScope.launch {
        chatRepository.setTypingState(chatId = chatId, currentUserId = currentUserId, isTyping = true)
      }
    }

    typingIdleJob =
      viewModelScope.launch {
        delay(TYPING_IDLE_TIMEOUT_MILLIS)
        if (isCurrentlyAdvertisingTyping) {
          isCurrentlyAdvertisingTyping = false
          chatRepository.setTypingState(
            chatId = chatId,
            currentUserId = currentUserId,
            isTyping = false,
          )
        }
      }
  }

  fun clearSendError() {
    _composerState.update { it.copy(sendError = null) }
  }

  fun startReply(message: ChatMessage) {
    if (message.isDeletedForEveryone) return
    _composerState.update { it.copy(replyingTo = message, editingMessage = null, sendError = null) }
  }

  fun cancelReply() {
    _composerState.update { it.copy(replyingTo = null) }
  }

  fun startEdit(message: ChatMessage) {
    if (!message.canEdit(currentUserId)) {
      _snackbarEvents.tryEmit("Messages can only be edited within 15 minutes.")
      return
    }
    updateTypingSignal(false)
    _composerState.update {
      it.copy(
        editingMessage = message,
        replyingTo = null,
        draftText = message.displayContent,
        sendError = null,
      )
    }
  }

  fun cancelEdit() {
    _composerState.update { it.copy(editingMessage = null, draftText = "", sendError = null) }
  }

  private fun buildReplyInfo(sender: UserProfile, receiver: UserProfile): QuotedReplyInfo? {
    val replyTarget = _composerState.value.replyingTo ?: return null
    val replySenderName =
      if (replyTarget.senderId == currentUserId) sender.name.ifBlank { "You" }
      else receiver.name.ifBlank { "WOWO User" }
    return QuotedReplyInfo(
      id = replyTarget.messageId,
      senderName = replySenderName,
      snippet = replyTarget.displayContent.take(120),
    )
  }

  fun sendMessage() {
    val state = _composerState.value
    if (state.isSending) return
    val textToSend = ValidationUtils.sanitizeMessageText(state.draftText)
    if (!ValidationUtils.isValidMessageText(textToSend)) return

    val sender = _currentUser.value ?: UserProfile(uid = currentUserId, name = "WOWO User")
    val receiver = _otherUser.value ?: UserProfile(uid = otherUserId, name = "WOWO User")

    val editingTarget = state.editingMessage
    if (editingTarget != null) {
      viewModelScope.launch {
        _composerState.update { it.copy(isSending = true, sendError = null) }
        chatRepository
          .editMessage(
            chatId = chatId,
            currentUserId = currentUserId,
            receiver = receiver,
            message = editingTarget,
            newRawText = textToSend,
          )
          .fold(
            onSuccess = {
              _composerState.update {
                it.copy(draftText = "", isSending = false, editingMessage = null, sendError = null)
              }
            },
            onFailure = { error ->
              _composerState.update {
                it.copy(
                  isSending = false,
                  sendError = error.toUserFriendlyFirestoreMessage("Failed to edit message."),
                )
              }
            },
          )
      }
      return
    }

    val replyInfo = buildReplyInfo(sender, receiver)
    updateTypingSignal(false)

    viewModelScope.launch {
      _composerState.update { it.copy(isSending = true, sendError = null) }
      chatRepository
        .sendMessage(
          sender = sender,
          receiver = receiver,
          rawText = textToSend,
          replyTo = replyInfo,
        )
        .fold(
          onSuccess = {
            _composerState.update {
              it.copy(draftText = "", isSending = false, replyingTo = null, sendError = null)
            }
          },
          onFailure = { error ->
            _composerState.update {
              it.copy(
                isSending = false,
                sendError = error.toUserFriendlyFirestoreMessage("Failed to send message."),
              )
            }
          },
        )
    }
  }

  fun dismissUploadError(uploadId: String) {
    removeUpload(uploadId)
  }

  private fun upsertUpload(item: TransferProgress) {
    _activeUploads.update { list ->
      val idx = list.indexOfFirst { it.id == item.id }
      if (idx >= 0) {
        list.toMutableList().apply { set(idx, item) }
      } else {
        list + item
      }
    }
  }

  private fun removeUpload(uploadId: String) {
    _activeUploads.update { list -> list.filterNot { it.id == uploadId } }
  }

  fun sendGalleryUris(context: Context, uris: List<Uri>, caption: String = "") {
    if (uris.isEmpty()) return
    val appCtx = context.applicationContext
    val selected = uris.take(10)
    viewModelScope.launch {
      val sender = _currentUser.value ?: UserProfile(uid = currentUserId, name = "WOWO User")
      val receiver = _otherUser.value ?: UserProfile(uid = otherUserId, name = "WOWO User")
      var pendingReply = buildReplyInfo(sender, receiver)

      for ((idx, uri) in selected.withIndex()) {
        val uploadId = "up_${UUID.randomUUID()}"
        val isVideo = MediaFileHelper.isVideoUri(appCtx, uri)
        val initialLabel =
          if (selected.size > 1) {
            "${if (isVideo) "Video" else "Photo"} (${idx + 1}/${selected.size})"
          } else {
            if (isVideo) "Preparing video…" else "Preparing photo…"
          }
        upsertUpload(
          TransferProgress(id = uploadId, label = initialLabel, progress = 0.03f, isUpload = true)
        )
        val prepResult =
          if (isVideo) {
            MediaFileHelper.prepareVideo(appCtx, uri, if (idx == 0) caption else "")
          } else {
            MediaFileHelper.prepareImage(appCtx, uri, if (idx == 0) caption else "")
          }
        prepResult.fold(
          onSuccess = { request ->
            val sent =
              sendPreparedAttachment(
                context = appCtx,
                uploadId = uploadId,
                sender = sender,
                receiver = receiver,
                request = request,
                replyInfo = pendingReply,
              )
            if (sent && pendingReply != null) {
              pendingReply = null
              _composerState.update { it.copy(replyingTo = null) }
            }
          },
          onFailure = { err ->
            val msg = err.localizedMessage ?: "Failed to prepare selected media."
            upsertUpload(
              TransferProgress(
                id = uploadId,
                label = initialLabel,
                progress = 0f,
                isUpload = true,
                error = msg,
              )
            )
            _snackbarEvents.tryEmit(msg)
          },
        )
      }
    }
  }

  fun sendCameraPhoto(context: Context, uri: Uri, tempFile: File?, caption: String = "") {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val uploadId = "up_${UUID.randomUUID()}"
      upsertUpload(
        TransferProgress(id = uploadId, label = "Preparing photo…", progress = 0.03f, isUpload = true)
      )
      try {
        val sender = _currentUser.value ?: UserProfile(uid = currentUserId, name = "WOWO User")
        val receiver = _otherUser.value ?: UserProfile(uid = otherUserId, name = "WOWO User")
        val replyInfo = buildReplyInfo(sender, receiver)
        MediaFileHelper.prepareImage(appCtx, uri, caption).fold(
          onSuccess = { request ->
            val sent =
              sendPreparedAttachment(
                context = appCtx,
                uploadId = uploadId,
                sender = sender,
                receiver = receiver,
                request = request,
                replyInfo = replyInfo,
              )
            if (sent && replyInfo != null) {
              _composerState.update { it.copy(replyingTo = null) }
            }
          },
          onFailure = { err ->
            val msg = err.localizedMessage ?: "Could not process captured photo."
            upsertUpload(
              TransferProgress(
                id = uploadId,
                label = "Camera photo",
                progress = 0f,
                isUpload = true,
                error = msg,
              )
            )
            _snackbarEvents.tryEmit(msg)
          },
        )
      } finally {
        tempFile?.delete()
      }
    }
  }

  fun sendDocumentUri(context: Context, uri: Uri, caption: String = "") {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val uploadId = "up_${UUID.randomUUID()}"
      upsertUpload(
        TransferProgress(id = uploadId, label = "Preparing document…", progress = 0.03f, isUpload = true)
      )
      val sender = _currentUser.value ?: UserProfile(uid = currentUserId, name = "WOWO User")
      val receiver = _otherUser.value ?: UserProfile(uid = otherUserId, name = "WOWO User")
      val replyInfo = buildReplyInfo(sender, receiver)
      MediaFileHelper.prepareDocument(appCtx, uri, caption).fold(
        onSuccess = { request ->
          val sent =
            sendPreparedAttachment(
              context = appCtx,
              uploadId = uploadId,
              sender = sender,
              receiver = receiver,
              request = request,
              replyInfo = replyInfo,
            )
          if (sent && replyInfo != null) {
            _composerState.update { it.copy(replyingTo = null) }
          }
        },
        onFailure = { err ->
          val msg = err.localizedMessage ?: "Could not read selected document."
          upsertUpload(
            TransferProgress(
              id = uploadId,
              label = "Document",
              progress = 0f,
              isUpload = true,
              error = msg,
            )
          )
          _snackbarEvents.tryEmit(msg)
        },
      )
    }
  }

  private suspend fun sendPreparedAttachment(
    context: Context,
    uploadId: String,
    sender: UserProfile,
    receiver: UserProfile,
    request: OutgoingAttachmentRequest,
    replyInfo: QuotedReplyInfo? = null,
    isForwarded: Boolean = false,
  ): Boolean {
    val label = request.fileName.ifBlank { "Attachment" }
    upsertUpload(TransferProgress(id = uploadId, label = label, progress = 0.08f, isUpload = true))
    val result =
      chatRepository.sendAttachmentMessage(
        sender = sender,
        receiver = receiver,
        request = request,
        replyTo = replyInfo,
        isForwarded = isForwarded,
        onProgress = { pct ->
          upsertUpload(
            TransferProgress(
              id = uploadId,
              label = label,
              progress = pct.coerceIn(0.05f, 1f),
              isUpload = true,
            )
          )
        },
      )
    return result.fold(
      onSuccess = { messageId ->
        if (request.bytes.isNotEmpty() && messageId.isNotBlank()) {
          runCatching {
            val cached =
              MediaFileHelper.writeCachedMediaFile(
                context = context,
                messageId = messageId,
                attachment =
                  ChatAttachment(
                    type = request.messageType,
                    fileName = request.fileName,
                    mimeType = request.mimeType,
                  ),
                bytes = request.bytes,
              )
            _cachedFiles.update { it + (messageId to cached) }
          }
        }
        removeUpload(uploadId)
        true
      },
      onFailure = { err ->
        val friendly = err.toUserFriendlyFirestoreMessage("Failed to send $label.")
        upsertUpload(
          TransferProgress(
            id = uploadId,
            label = label,
            progress = 0f,
            isUpload = true,
            error = friendly,
          )
        )
        _snackbarEvents.tryEmit(friendly)
        false
      },
    )
  }

  fun loadCurrentLocationPreview() {
    viewModelScope.launch {
      _locationPreviewState.value = UiState.Loading
      val manager = liveLocationManager
      if (manager == null) {
        _locationPreviewState.value = UiState.Error("Location service is not available.")
        return@launch
      }
      manager.fetchCurrentLocation().fold(
        onSuccess = { point -> _locationPreviewState.value = UiState.Success(point) },
        onFailure = { err ->
          _locationPreviewState.value =
            UiState.Error(err.localizedMessage ?: "Unable to fetch current GPS location.")
        },
      )
    }
  }

  fun clearLocationPreview() {
    _locationPreviewState.value = null
  }

  fun sendCurrentLocation(point: LiveLocationPoint) {
    viewModelScope.launch {
      val sender = _currentUser.value ?: UserProfile(uid = currentUserId, name = "WOWO User")
      val receiver = _otherUser.value ?: UserProfile(uid = otherUserId, name = "WOWO User")
      val replyInfo = buildReplyInfo(sender, receiver)
      updateTypingSignal(false)
      chatRepository
        .sendAttachmentMessage(
          sender = sender,
          receiver = receiver,
          request =
            OutgoingAttachmentRequest(
              messageType = ChatMessage.TYPE_LOCATION,
              locationPoint = point,
            ),
          replyTo = replyInfo,
        )
        .fold(
          onSuccess = {
            if (replyInfo != null) _composerState.update { it.copy(replyingTo = null) }
          },
          onFailure = { err ->
            _snackbarEvents.tryEmit(
              err.toUserFriendlyFirestoreMessage("Failed to share current location.")
            )
          },
        )
    }
  }

  fun startLiveLocation(point: LiveLocationPoint, durationMinutes: Int) {
    viewModelScope.launch {
      val sender = _currentUser.value ?: UserProfile(uid = currentUserId, name = "WOWO User")
      val receiver = _otherUser.value ?: UserProfile(uid = otherUserId, name = "WOWO User")
      val replyInfo = buildReplyInfo(sender, receiver)
      val boundedDuration = durationMinutes.coerceIn(5, 480)
      val expiresAtMs =
        liveLocationManager?.startLiveSession(
          chatId = chatId,
          sender = sender,
          receiver = receiver,
          durationMinutes = boundedDuration,
          initialPoint = point,
        ) ?: (System.currentTimeMillis() + boundedDuration * 60_000L)

      updateTypingSignal(false)
      chatRepository
        .sendAttachmentMessage(
          sender = sender,
          receiver = receiver,
          request =
            OutgoingAttachmentRequest(
              messageType = ChatMessage.TYPE_LIVE_LOCATION,
              locationPoint = point,
              liveDurationMinutes = boundedDuration,
              liveExpiresAtMs = expiresAtMs,
            ),
          replyTo = replyInfo,
        )
        .fold(
          onSuccess = {
            if (replyInfo != null) _composerState.update { it.copy(replyingTo = null) }
            _snackbarEvents.tryEmit(
              "Sharing encrypted live location for ${ChatAttachment.formatDurationMinutes(boundedDuration)}"
            )
          },
          onFailure = { err ->
            liveLocationManager?.stopLiveSession(chatId, currentUserId)
            _snackbarEvents.tryEmit(
              err.toUserFriendlyFirestoreMessage("Failed to start live location sharing.")
            )
          },
        )
    }
  }

  fun stopLiveLocation() {
    viewModelScope.launch {
      val result =
        if (liveLocationManager != null) {
          liveLocationManager.stopLiveSession(chatId = chatId, currentUserId = currentUserId)
        } else {
          chatRepository.stopLiveLocation(chatId = chatId, currentUserId = currentUserId)
        }
      result.fold(
        onSuccess = { _snackbarEvents.tryEmit("Live location sharing stopped.") },
        onFailure = { err ->
          _snackbarEvents.tryEmit(
            err.toUserFriendlyFirestoreMessage("Could not stop live location.")
          )
        },
      )
    }
  }

  fun refreshCachedStatus(context: Context, message: ChatMessage) {
    val attachment = message.attachment ?: return
    if (!attachment.isMediaFile || message.messageId.isBlank()) return
    if (_cachedFiles.value.containsKey(message.messageId)) return
    val existing = MediaFileHelper.getCachedMediaFile(context, message.messageId, attachment)
    if (existing != null) {
      _cachedFiles.update { it + (message.messageId to existing) }
    }
  }

  fun downloadMediaToCache(
    context: Context,
    message: ChatMessage,
    onReady: (File) -> Unit = {},
  ) {
    val attachment = message.attachment ?: return
    val msgId = message.messageId.ifBlank { attachment.mediaId }
    val appCtx = context.applicationContext
    val alreadyCached =
      _cachedFiles.value[msgId] ?: MediaFileHelper.getCachedMediaFile(appCtx, msgId, attachment)
    if (alreadyCached != null && alreadyCached.exists()) {
      _cachedFiles.update { it + (msgId to alreadyCached) }
      onReady(alreadyCached)
      return
    }
    if (_downloadingStates.value.containsKey(msgId)) return

    viewModelScope.launch {
      val label = attachment.fileName.ifBlank { attachment.summaryPreviewText() }
      _downloadingStates.update {
        it + (msgId to TransferProgress(id = msgId, label = label, progress = 0.05f, isUpload = false))
      }
      chatRepository
        .downloadAttachmentBytes(chatId = chatId, attachment = attachment) { pct ->
          _downloadingStates.update {
            it +
              (msgId to
                TransferProgress(
                  id = msgId,
                  label = label,
                  progress = pct.coerceIn(0.05f, 1f),
                  isUpload = false,
                ))
          }
        }
        .fold(
          onSuccess = { bytes ->
            val file = MediaFileHelper.writeCachedMediaFile(appCtx, msgId, attachment, bytes)
            _cachedFiles.update { it + (msgId to file) }
            _downloadingStates.update { it - msgId }
            onReady(file)
          },
          onFailure = { err ->
            _downloadingStates.update { it - msgId }
            _snackbarEvents.tryEmit(
              err.toUserFriendlyFirestoreMessage("Unable to download $label.")
            )
          },
        )
    }
  }

  fun saveAttachmentToDownloads(context: Context, message: ChatMessage) {
    val attachment = message.attachment ?: return
    val appCtx = context.applicationContext
    downloadMediaToCache(appCtx, message) { file ->
      viewModelScope.launch {
        val bytes =
          runCatching { file.readBytes() }.getOrElse {
            _snackbarEvents.tryEmit("Failed to read cached file.")
            return@launch
          }
        MediaFileHelper.saveToDeviceStorage(appCtx, attachment, bytes).fold(
          onSuccess = { savedMsg -> _snackbarEvents.tryEmit(savedMsg) },
          onFailure = { err ->
            _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to save file to device.")
          },
        )
      }
    }
  }

  fun openDocumentAttachment(context: Context, message: ChatMessage) {
    val attachment = message.attachment ?: return
    downloadMediaToCache(context, message) { file ->
      MediaFileHelper.openFileExternally(context, file, attachment.mimeType).onFailure {
        _snackbarEvents.tryEmit("No app installed on this device to open ${attachment.fileName}.")
      }
    }
  }

  fun deleteForEveryone(message: ChatMessage) {
    if (!message.canDeleteForEveryone(currentUserId)) {
      _snackbarEvents.tryEmit("Messages can only be deleted for everyone within 24 hours.")
      return
    }
    viewModelScope.launch {
      chatRepository
        .deleteMessageForEveryone(chatId = chatId, currentUserId = currentUserId, message = message)
        .onFailure { err ->
          _snackbarEvents.tryEmit(err.toUserFriendlyFirestoreMessage("Failed to delete message."))
        }
    }
  }

  fun deleteForMe(message: ChatMessage) {
    viewModelScope.launch {
      chatRepository.deleteMessageForMe(
        chatId = chatId,
        currentUserId = currentUserId,
        messageId = message.messageId,
      )
      _olderMessages.update { list -> list.filterNot { it.messageId == message.messageId } }
    }
  }

  fun toggleStar(message: ChatMessage) {
    if (message.messageId.isBlank() || message.isDeletedForEveryone) return
    val currentlyStarred = message.messageId in starredMessageIds.value
    viewModelScope.launch {
      chatRepository
        .toggleStarMessage(
          currentUserId = currentUserId,
          chatId = chatId,
          messageId = message.messageId,
          star = !currentlyStarred,
        )
        .onFailure { err ->
          _snackbarEvents.tryEmit(err.toUserFriendlyFirestoreMessage("Unable to update star."))
        }
    }
  }

  fun loadForwardTargets() {
    viewModelScope.launch {
      val profilesByUid = linkedMapOf<String, PublicProfile>()
      userRepository.searchDiscoverableProfiles(currentUserId, "").onSuccess { discoverable ->
        for (p in discoverable) {
          if (p.uid != currentUserId) profilesByUid[p.uid] = p
        }
      }
      _otherUser.value?.let { other ->
        if (other.uid.isNotBlank() && other.uid != currentUserId && other.uid !in profilesByUid) {
          profilesByUid[other.uid] =
            PublicProfile(
              uid = other.uid,
              name = other.name,
              nameLower = other.name.lowercase(),
              profileImage = other.profileImage,
              about = other.about,
              publicKey = other.publicKey,
            )
        }
      }
      _forwardTargets.value = profilesByUid.values.sortedBy { it.name.lowercase() }
    }
  }

  fun forwardMessage(message: ChatMessage, target: PublicProfile) {
    if (message.isDeletedForEveryone) return
    val sender = _currentUser.value ?: UserProfile(uid = currentUserId, name = "WOWO User")
    val attachment = message.attachment
    viewModelScope.launch {
      if (attachment == null) {
        chatRepository
          .sendMessage(
            sender = sender,
            receiver = target.toUserProfile(),
            rawText = message.displayContent,
            replyTo = null,
            isForwarded = true,
          )
          .fold(
            onSuccess = { _snackbarEvents.tryEmit("Forwarded to ${target.name}") },
            onFailure = { err ->
              _snackbarEvents.tryEmit(err.toUserFriendlyFirestoreMessage("Failed to forward message."))
            },
          )
      } else if (
        attachment.type == ChatMessage.TYPE_LOCATION ||
          attachment.type == ChatMessage.TYPE_LIVE_LOCATION
      ) {
        chatRepository
          .sendAttachmentMessage(
            sender = sender,
            receiver = target.toUserProfile(),
            request =
              OutgoingAttachmentRequest(
                messageType = ChatMessage.TYPE_LOCATION,
                locationPoint =
                  LiveLocationPoint(
                    latitude = attachment.latitude,
                    longitude = attachment.longitude,
                    accuracyMeters = attachment.accuracyMeters,
                    address = attachment.address,
                  ),
              ),
            isForwarded = true,
          )
          .fold(
            onSuccess = { _snackbarEvents.tryEmit("Forwarded location to ${target.name}") },
            onFailure = { err ->
              _snackbarEvents.tryEmit(
                err.toUserFriendlyFirestoreMessage("Failed to forward location.")
              )
            },
          )
      } else {
        val uploadId = "fwd_${UUID.randomUUID()}"
        val label = "Forwarding ${attachment.fileName.ifBlank { "media" }}"
        upsertUpload(TransferProgress(id = uploadId, label = label, progress = 0.05f, isUpload = true))
        val cached = _cachedFiles.value[message.messageId]
        val bytesResult =
          if (cached != null && cached.exists()) {
            runCatching { cached.readBytes() }
          } else {
            chatRepository.downloadAttachmentBytes(chatId = chatId, attachment = attachment)
          }
        bytesResult.fold(
          onSuccess = { bytes ->
            val req =
              OutgoingAttachmentRequest(
                messageType = attachment.type,
                fileName = attachment.fileName,
                mimeType = attachment.mimeType,
                bytes = bytes,
                width = attachment.width,
                height = attachment.height,
                durationMs = attachment.durationMs,
                thumbnailBase64 = attachment.thumbnailBase64,
                caption = message.decryptedText.orEmpty(),
              )
            chatRepository
              .sendAttachmentMessage(
                sender = sender,
                receiver = target.toUserProfile(),
                request = req,
                isForwarded = true,
                onProgress = { pct ->
                  upsertUpload(
                    TransferProgress(id = uploadId, label = label, progress = pct, isUpload = true)
                  )
                },
              )
              .fold(
                onSuccess = {
                  removeUpload(uploadId)
                  _snackbarEvents.tryEmit("Forwarded to ${target.name}")
                },
                onFailure = { err ->
                  removeUpload(uploadId)
                  _snackbarEvents.tryEmit(
                    err.toUserFriendlyFirestoreMessage("Failed to forward attachment.")
                  )
                },
              )
          },
          onFailure = { err ->
            removeUpload(uploadId)
            _snackbarEvents.tryEmit(
              err.toUserFriendlyFirestoreMessage("Could not prepare attachment to forward.")
            )
          },
        )
      }
    }
  }

  fun toggleSearchVisibility() {
    val next = !_isSearchVisible.value
    _isSearchVisible.value = next
    if (!next) {
      _searchQuery.value = ""
    }
  }

  fun onSearchQueryChanged(query: String) {
    _searchQuery.value = query
  }

  fun loadOlderMessages() {
    if (_isLoadingOlder.value || !_hasMoreOlder.value) return
    val currentMessages = (allMessagesState.value as? UiState.Success)?.data.orEmpty()
    val earliestTimestamp = currentMessages.firstOrNull { it.timestamp != null }?.timestamp ?: return

    viewModelScope.launch {
      _isLoadingOlder.value = true
      chatRepository
        .loadOlderMessages(
          chatId = chatId,
          currentUserId = currentUserId,
          beforeTimestamp = earliestTimestamp,
        )
        .fold(
          onSuccess = { loaded ->
            if (loaded.size < ChatRepository.DEFAULT_PAGE_SIZE) {
              _hasMoreOlder.value = false
            }
            if (loaded.isNotEmpty()) {
              _olderMessages.update { existing ->
                val map = linkedMapOf<String, ChatMessage>()
                for (m in loaded) map[m.messageId] = m
                for (m in existing) map[m.messageId] = m
                map.values.toList()
              }
            }
          },
          onFailure = { err ->
            _snackbarEvents.tryEmit(
              err.toUserFriendlyFirestoreMessage("Unable to load earlier messages.")
            )
          },
        )
      _isLoadingOlder.value = false
    }
  }

  fun notifyMessageNotInConversation() {
    _snackbarEvents.tryEmit("Original message is not in this conversation")
  }

  override fun onCleared() {
    super.onCleared()
    typingIdleJob?.cancel()
    typingTracker.clear()
    if (isCurrentlyAdvertisingTyping) {
      isCurrentlyAdvertisingTyping = false
      kotlinx.coroutines.CoroutineScope(NonCancellable).launch {
        withContext(NonCancellable) {
          chatRepository.setTypingState(
            chatId = chatId,
            currentUserId = currentUserId,
            isTyping = false,
          )
        }
      }
    }
  }

  private companion object {
    const val TAG = "ChatDetailVM"
    const val STOP_TIMEOUT_MILLIS = 5000L
    const val TYPING_EMIT_THROTTLE_MILLIS = 3000L
    const val TYPING_IDLE_TIMEOUT_MILLIS = 4000L
  }
}
