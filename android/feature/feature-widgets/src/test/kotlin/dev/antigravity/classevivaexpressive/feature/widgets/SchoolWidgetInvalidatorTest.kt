package dev.antigravity.classevivaexpressive.feature.widgets

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SchoolWidgetInvalidatorTest {
  @Test
  fun aBurstRedrawsOnceAndLaterEditsSurviveASuspendedThenBrokenGlance() = runTest {
    var draws = 0
    val release = CompletableDeferred<Unit>()
    val widget = SchoolWidgetInvalidator(backgroundScope) {
      if (++draws == 1) {
        release.await()
        error("Glance non disponibile")
      }
    }

    repeat(100) {
      widget.invalidateDashboard()
      advanceTimeBy(10)
    }
    assertEquals(0, draws)
    advanceTimeBy(300)
    assertEquals(1, draws)
    repeat(6) { widget.invalidateDashboard() }
    release.complete(Unit)
    advanceTimeBy(300)
    assertEquals(2, draws)
  }

  @Test
  fun aCancelledGlanceCallCannotStopFollowingEdits() = runTest {
    var draws = 0
    var retries = 0
    val widget = SchoolWidgetInvalidator(backgroundScope, retry = { retries++ }) {
      if (++draws == 1) throw kotlinx.coroutines.CancellationException("Glance")
    }
    repeat(2) {
      widget.invalidateDashboard()
      advanceTimeBy(300)
    }
    assertEquals(2, draws)
    assertEquals(1, retries)
  }

  @Test
  fun failedLogoutRedrawDoesNotInterruptCleanupOrTheNextUpdate() = runTest {
    var draws = 0
    var retries = 0
    val widget = SchoolWidgetInvalidator(backgroundScope, retry = { retries++ }) {
      if (++draws < 3) error("Glance non disponibile")
    }
    widget.clearDashboard()
    assertEquals(1, retries)
    repeat(2) {
      widget.invalidateDashboard()
      advanceTimeBy(300)
    }
    assertEquals(3, draws)
    assertEquals(2, retries)
  }

  @Test
  fun logoutDrawsImmediatelyAndDropsPendingAndInFlightWork() = runTest {
    var draws = 0
    var cancelled = false
    val widget = SchoolWidgetInvalidator(backgroundScope) {
      if (++draws == 1) {
        try {
          awaitCancellation()
        } finally {
          cancelled = true
        }
      }
    }
    widget.invalidateDashboard()
    advanceTimeBy(300)
    widget.invalidateDashboard()
    widget.clearDashboard()
    assertEquals(2, draws)
    runCurrent()
    assertTrue(cancelled)
    advanceTimeBy(300)
    assertEquals(2, draws)
    widget.invalidateDashboard()
    advanceTimeBy(300)
    assertEquals(3, draws)
  }
}
