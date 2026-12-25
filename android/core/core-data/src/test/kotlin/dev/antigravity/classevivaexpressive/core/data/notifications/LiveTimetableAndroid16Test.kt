package dev.antigravity.classevivaexpressive.core.data.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.drawable.IconCompat
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** L'orario dal vivo c'e' solo da Android 16. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], manifest = Config.NONE)
class LiveTimetableAndroid16Test {
  private val app = RuntimeEnvironment.getApplication()
  private val manager = app.getSystemService(NotificationManager::class.java)
  private val settings = MutableStateFlow(AppSettings())
  private val lessons = listOf("2026-11-17", "2026-11-18").flatMap { date ->
    listOf(
      Lesson(id = "1-$date", subject = "Matematica", date = date, time = "08:00", durationMinutes = 60, teacher = "Docente A", endTime = "09:00"),
      Lesson(id = "2-$date", subject = "Storia", date = date, time = "09:00", durationMinutes = 60, teacher = "Docente B", endTime = "10:00"),
    )
  }

  @Before fun start() {
    FluidNotifyTesting.reset()
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    // Nelle prove del modulo le risorse valgono 0, e IconCompat lo rifiuta.
    val icon = IconCompat.createWithBitmap(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
    mockkStatic(IconCompat::class)
    every { IconCompat.createWithResource(any(), any()) } returns icon
  }

  @After fun stop() {
    unmockkStatic(IconCompat::class)
    FluidNotifyTesting.reset()
  }

  @Test fun itExpiresWithTheLessonAndTheSystemCountsTheMinutes() {
    refresh("2026-11-17T08:20")
    val running = shown()!!
    assertEquals("Matematica", running.title())
    assertEquals(Duration.ofMinutes(40).toMillis(), running.timeoutAfter)
    assertEquals(millis("2026-11-17T09:00"), running.`when`)
    assertTrue(running.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
    // Con un testo breve la pillola mostrerebbe quello, fermo; senza, il cronometro.
    assertNull(running.shortCriticalText)
  }

  @Test fun beforeALessonItCountsToItsStartAndNoWrittenMinutesCanGoStale() {
    refresh("2026-11-17T07:45")
    val waiting = shown()!!
    assertEquals("Alle 08:00: Matematica", waiting.title())
    assertEquals(millis("2026-11-17T08:00"), waiting.`when`)
    assertEquals(Duration.ofMinutes(15).toMillis(), waiting.timeoutAfter)
  }

  @Test fun removedByThePersonItStaysAwayForTheDayOnly() {
    refresh("2026-11-17T08:20")
    remove(shown()!!)
    refresh("2026-11-17T08:22")
    assertNull(shown())
    refresh("2026-11-17T09:05")
    assertNull(shown())
    refresh("2026-11-18T08:05")
    assertEquals("Matematica", shown()?.title())
  }

  @Test fun aRoundThatRepublishedItDuringTheRemovalDoesNotKeepIt() {
    refresh("2026-11-17T08:20")
    val removed = shown()!!
    refresh("2026-11-17T08:22")
    receive(removed)
    assertNull("Non deve servire un altro giro", shown())
    refresh("2026-11-17T08:24")
    assertNull(shown())
  }

  @Test fun turningTheSwitchOffAndOnBringsItBack() {
    refresh("2026-11-17T08:20")
    remove(shown()!!)
    settings.value = AppSettings(notificationPreferences = NotificationPreferences(liveTimetable = false))
    refresh("2026-11-17T08:21")
    settings.value = AppSettings()
    refresh("2026-11-17T08:22")
    assertNotNull(shown())
  }

  /** Android manda lo stesso segnale quando la notifica scade: non e' la persona che la toglie. */
  @Test fun expiringIsNotARemovalAndTheNextLessonArrivesInSilence() {
    refresh("2026-11-17T08:20")
    val first = shown()!!
    assertNull(first.group)
    ShadowSystemClock.advanceBy(Duration.ofMinutes(40))
    remove(first)
    refresh("2026-11-17T09:00")
    val second = shown()!!
    assertEquals("Storia", second.title())
    assertEquals(Notification.GROUP_ALERT_SUMMARY, second.groupAlertBehavior)
    assertEquals("silent", second.group)
    // Il segnale in ritardo della prima ora non toglie la seconda.
    receive(first)
    refresh("2026-11-17T09:02")
    assertNotNull(shown())
    remove(shown()!!)
    refresh("2026-11-17T09:04")
    assertNull(shown())
  }

  private fun remove(notification: Notification) {
    manager.cancel(LiveTimetableNotificationId)
    receive(notification)
  }

  private fun receive(notification: Notification) =
    LiveTimetableRemovedReceiver().onReceive(app, Shadows.shadowOf(notification.deleteIntent).savedIntent)

  private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
  private fun millis(at: String) = LocalDateTime.parse(at).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
  private fun shown(): Notification? = manager.activeNotifications.singleOrNull { it.id == LiveTimetableNotificationId }?.notification

  private fun refresh(at: String) = runBlocking {
    refreshLiveTimetableNotification(
      context = app as Context,
      settingsStore = mockk<SettingsStore> { every { settings } returns this@LiveTimetableAndroid16Test.settings },
      snapshotCacheDao = mockk<SnapshotCacheDao> {
        coEvery { getByKey(any()) } answers {
          val key = firstArg<String>()
          if (LessonsCacheSection in key) SnapshotCacheEntity(key, Json.encodeToString(lessons), 1L) else null
        }
      },
      sessionStore = testSessionStore(),
      schoolYearStore = mockk<SchoolYearStore> { every { currentSchoolYearRef() } returns SchoolYearRef(2026, 2027) },
      json = Json,
      now = LocalDateTime.parse(at),
    )
  }
}
