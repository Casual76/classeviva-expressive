package dev.antigravity.classevivaexpressive.wear

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Intent
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.classevivaexpressive.core.domain.wear.WearLessonEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchedulePayload
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBroadcastPendingResult
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LessonBoundaryReceiverTest {
  private val app = RuntimeEnvironment.getApplication()
  private val receiver = ComponentName(app, LessonBoundaryReceiver::class.java)
  private val alarm = shadowOf(app.getSystemService(AlarmManager::class.java)!!)
  private val archive = WatchArchive.get(app)
  private val tomorrow = LocalDate.now().plusDays(1)

  @Suppress("DEPRECATION")
  private fun registered(action: String) = app.packageManager
    .queryBroadcastReceivers(Intent(action).setPackage(app.packageName), 0)
    .any { it.activityInfo.name == receiver.className && !it.activityInfo.exported }

  // Robolectric instrada BOOT_COMPLETED solo a WorkManager. Verifichiamo il filtro sul manifest
  // unito e consegniamo al receiver l'intent con un PendingResult reale, fino a finish().
  private fun dispatch(intent: Intent) {
    assertEquals(receiver, intent.component)
    val target = LessonBoundaryReceiver()
    val result = ReflectionHelpers.callStaticMethod<BroadcastReceiver.PendingResult>(
      ShadowBroadcastPendingResult::class.java, "create",
      ClassParameter.from(Int::class.javaPrimitiveType!!, 0), ClassParameter.from(String::class.java, ""),
      ClassParameter.from(android.os.Bundle::class.java, android.os.Bundle()),
      ClassParameter.from(Boolean::class.javaPrimitiveType!!, false),
    )
    ReflectionHelpers.setField(target, "mPendingResult", result)
    target.onReceive(app, intent)
    assertTrue(shadowOf(target).wentAsync())
    shadowOf(result).future.get(5, TimeUnit.SECONDS)
  }

  @Suppress("DEPRECATION")
  @Test fun bootClockZoneAndUpgradeRebuildOneAlarmWhichItselfSchedulesTheNextBoundary() {
    val actions = listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED,
      Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED)
    for (action in actions) assertTrue(action, registered(action))
    assertFalse(registered(Intent.ACTION_DATE_CHANGED))
    fun alarms() = alarm.scheduledAlarms.filter { scheduled ->
      scheduled.operation?.let { shadowOf(it).savedIntent.component } == receiver
    }
    fun alarmIntent() = shadowOf(checkNotNull(alarms().single().operation)).savedIntent
    val key = SchoolWearKeys.TodaySchedule
    for ((index, action) in (actions + null).withIndex()) {
      val hour = 8 + index
      val payload = WearSchedulePayload("Domani", listOf(
        WearLessonEntry("%02d:00".format(hour), "%02d:00".format(hour + 1), "Arte"),
      ), date = tomorrow.toString())
      archive.sync.statuses.put(FluidWearStatus(key, "", "", SchoolWearCodec.encodeSchedule(payload),
        updatedAtMillis = archive.sync.now() + index))
      dispatch(if (action == null) alarmIntent() else Intent(action).setComponent(receiver))
      assertEquals(tomorrow.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        alarms().single().triggerAtMs)
      assertEquals(AlarmManager.RTC, alarms().single().getType())
      assertEquals(600_000L, alarms().single().windowLengthMs)
    }
    archive.sync.statuses.remove(key)
    dispatch(alarmIntent())
    assertTrue(alarms().isEmpty())
  }
}
