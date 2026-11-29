package com.example.domain

import com.google.firebase.Timestamp
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TypingIndicatorExpiryTest {

  @Test
  fun `typing visibility matches exact age boundary conditions`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    var currentTime = 1_000_000L
    val tracker =
      TypingStateTracker(
        scope = CoroutineScope(dispatcher),
        clock = { currentTime },
      )

    // 1. Inactive state -> false
    tracker.onTypingStateReceived(
      TypingState(isTyping = false, updatedAt = Timestamp(Date(currentTime)))
    )
    runCurrent()
    assertFalse("Inactive state must not be visible", tracker.isTypingVisible.value)

    // 2. Null state -> false
    tracker.onTypingStateReceived(null)
    runCurrent()
    assertFalse("Null state must not be visible", tracker.isTypingVisible.value)

    // 3. Future timestamp (clock skew, age < 0) -> false
    tracker.onTypingStateReceived(
      TypingState(isTyping = true, updatedAt = Timestamp(Date(currentTime + 5_000L)))
    )
    runCurrent()
    assertFalse("Future timestamp must not be visible", tracker.isTypingVisible.value)

    // 4. Exact 0 ms boundary -> true
    tracker.onTypingStateReceived(
      TypingState(isTyping = true, updatedAt = Timestamp(Date(currentTime)))
    )
    runCurrent()
    assertTrue("At 0 ms, typing must be visible", tracker.isTypingVisible.value)

    // 5. Exact 5999 ms boundary -> true
    currentTime += 5_999L
    tracker.onTypingStateReceived(
      TypingState(isTyping = true, updatedAt = Timestamp(Date(currentTime - 5_999L)))
    )
    runCurrent()
    assertTrue("At 5999 ms, typing must be visible", tracker.isTypingVisible.value)

    // 6. Exact 6000 ms boundary -> false
    currentTime += 1L
    tracker.onTypingStateReceived(
      TypingState(isTyping = true, updatedAt = Timestamp(Date(currentTime - 6_000L)))
    )
    runCurrent()
    assertFalse(
      "At exactly 6000 ms, typing must be considered expired",
      tracker.isTypingVisible.value,
    )

    // 7. Stale 6001 ms boundary -> false
    currentTime += 1L
    tracker.onTypingStateReceived(
      TypingState(isTyping = true, updatedAt = Timestamp(Date(currentTime - 6_001L)))
    )
    runCurrent()
    assertFalse("At 6001 ms, typing must be expired", tracker.isTypingVisible.value)
    tracker.clear()
  }

  @Test
  fun `typing state automatically expires after 6000ms without new snapshot`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val currentTime = 1_000_000L
    val tracker =
      TypingStateTracker(
        scope = CoroutineScope(dispatcher),
        clock = { currentTime },
      )

    tracker.onTypingStateReceived(
      TypingState(isTyping = true, updatedAt = Timestamp(Date(currentTime)))
    )
    runCurrent()
    assertTrue("Typing is visible on receipt", tracker.isTypingVisible.value)

    advanceTimeBy(5_999L)
    runCurrent()
    assertTrue("Typing is still visible at 5999 ms", tracker.isTypingVisible.value)

    advanceTimeBy(1L)
    runCurrent()
    assertFalse(
      "Observable UI state automatically transitions to false after 6000 ms without new snapshot",
      tracker.isTypingVisible.value,
    )
  }

  @Test
  fun `new typing snapshot cancels and reschedules previous timer`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    var currentTime = 1_000_000L
    val tracker =
      TypingStateTracker(
        scope = CoroutineScope(dispatcher),
        clock = { currentTime },
      )

    tracker.onTypingStateReceived(
      TypingState(isTyping = true, updatedAt = Timestamp(Date(currentTime)))
    )
    runCurrent()
    assertTrue(tracker.isTypingVisible.value)

    currentTime += 4_000L
    advanceTimeBy(4_000L)
    runCurrent()
    assertTrue("Still typing at 4000ms", tracker.isTypingVisible.value)

    tracker.onTypingStateReceived(
      TypingState(isTyping = true, updatedAt = Timestamp(Date(currentTime)))
    )
    runCurrent()

    currentTime += 3_000L
    advanceTimeBy(3_000L)
    runCurrent()
    assertTrue(
      "Still typing at 7000ms because new snapshot rescheduled timer",
      tracker.isTypingVisible.value,
    )

    currentTime += 3_000L
    advanceTimeBy(3_000L)
    runCurrent()
    assertFalse("Typing expires at rescheduled 10000ms mark", tracker.isTypingVisible.value)
  }

  @Test
  fun `clear cancels running timer and immediately hides indicator`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val currentTime = 1_000_000L
    val tracker =
      TypingStateTracker(
        scope = CoroutineScope(dispatcher),
        clock = { currentTime },
      )

    tracker.onTypingStateReceived(
      TypingState(isTyping = true, updatedAt = Timestamp(Date(currentTime)))
    )
    runCurrent()
    assertTrue(tracker.isTypingVisible.value)

    tracker.clear()
    runCurrent()
    assertFalse("Typing indicator hidden immediately on clear", tracker.isTypingVisible.value)

    advanceTimeBy(10_000L)
    runCurrent()
    assertFalse(tracker.isTypingVisible.value)
  }
}
