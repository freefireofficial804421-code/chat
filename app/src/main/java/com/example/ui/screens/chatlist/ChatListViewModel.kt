package com.example.ui.screens.chatlist

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.toUserFriendlyFirestoreMessage
import com.example.domain.model.ChatSummary
import com.example.domain.model.UiState
import com.example.domain.model.UserProfile
import com.example.domain.repository.ChatRepository
import com.example.domain.repository.UserRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatListViewModel(
  private val chatRepository: ChatRepository,
  private val userRepository: UserRepository,
  val currentUserId: String,
) : ViewModel() {

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()
  private val acknowledgedDeliveryMessageIds = mutableSetOf<String>()

  val currentUserProfile: StateFlow<UserProfile?> =
    userRepository
      .observeCurrentUser(currentUserId)
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, "Error observing current user profile", firestoreError ?: error)
        emit(null)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null,
      )

  val chatsState: StateFlow<UiState<List<ChatSummary>>> =
    combine(
        chatRepository
          .observeUserChats(currentUserId)
          .map<List<ChatSummary>, UiState<List<ChatSummary>>> { chats ->
            acknowledgeIncomingDeliveriesAsync(chats)
            UiState.Success(chats)
          }
          .catch { error ->
            val firestoreError =
              generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing chats", rootError)
            emit(UiState.Error(rootError.toUserFriendlyFirestoreMessage("Unable to load chats.")))
          },
        _searchQuery,
      ) { state, query ->
        val trimmed = query.trim().lowercase()
        if (state is UiState.Success && trimmed.isNotEmpty()) {
          UiState.Success(
            state.data.filter { chat ->
              chat.otherParticipantName(currentUserId).lowercase().contains(trimmed) ||
                chat.displayLastMessage.lowercase().contains(trimmed)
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

  private fun acknowledgeIncomingDeliveriesAsync(chats: List<ChatSummary>) {
    val pending =
      chats.filter { chat ->
        chat.lastMessageId.isNotBlank() &&
          chat.lastSenderId.isNotBlank() &&
          chat.lastSenderId != currentUserId &&
          chat.unreadCountFor(currentUserId) > 0 &&
          acknowledgedDeliveryMessageIds.add(chat.lastMessageId)
      }
    if (pending.isEmpty()) return
    viewModelScope.launch {
      for (chat in pending) {
        chatRepository.acknowledgeChatDelivery(chatId = chat.chatId, currentUserId = currentUserId)
      }
    }
  }

  fun onSearchQueryChange(query: String) {
    _searchQuery.value = query
  }

  private companion object {
    const val TAG = "ChatListVM"
    const val STOP_TIMEOUT_MILLIS = 5000L
  }
}
