package com.example.domain

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Keep
@IgnoreExtraProperties
data class TypingState(
  @get:PropertyName("isTyping") @field:PropertyName("isTyping") val isTyping: Boolean = false,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

class TypingStateTracker(
  private val scope: CoroutineScope,
  private val clock: () -> Long = { System.currentTimeMillis() },
) {
  private val _isTypingVisible = MutableStateFlow(false)
  val isTypingVisible: StateFlow<Boolean> = _isTypingVisible.asStateFlow()

  private var timerJob: Job? = null

  fun onTypingStateReceived(state: TypingState?) {
    timerJob?.cancel()
    val updatedAt = state?.updatedAt
    if (state == null || !state.isTyping || updatedAt == null) {
      _isTypingVisible.value = false
      return
    }

    val ageMillis = clock() - updatedAt.toDate().time
    // Exact condition: ageMillis >= 0L && ageMillis < TYPING_TTL_MILLIS
    if (ageMillis in 0L until TYPING_TTL_MILLIS) {
      _isTypingVisible.value = true
      val remainingMillis = TYPING_TTL_MILLIS - ageMillis
      timerJob =
        scope.launch {
          delay(remainingMillis)
          _isTypingVisible.value = false
        }
    } else {
      _isTypingVisible.value = false
    }
  }

  fun clear() {
    timerJob?.cancel()
    _isTypingVisible.value = false
  }

  companion object {
    const val TYPING_TTL_MILLIS = 6000L
  }
}
