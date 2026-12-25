package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.data.repository.AbsencesSection
import dev.antigravity.classevivaexpressive.core.data.repository.AgendaSection
import dev.antigravity.classevivaexpressive.core.data.repository.CommunicationsSection
import dev.antigravity.classevivaexpressive.core.data.repository.DocumentsSection
import dev.antigravity.classevivaexpressive.core.data.repository.GradesSection
import dev.antigravity.classevivaexpressive.core.data.repository.LessonsSection
import dev.antigravity.classevivaexpressive.core.data.repository.MaterialsSection
import dev.antigravity.classevivaexpressive.core.data.repository.SchoolbooksSection
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundSyncPolicyTest {

  @Test
  fun delayMinutes_usesSchoolEveningAndQuietCadence() {
    assertEquals(2L, BackgroundSyncPolicy.delayMinutes(LocalDateTime.of(2026, 6, 3, 7, 0)))
    assertEquals(5L, BackgroundSyncPolicy.delayMinutes(LocalDateTime.of(2026, 6, 3, 19, 0)))
    assertEquals(15L, BackgroundSyncPolicy.delayMinutes(LocalDateTime.of(2026, 6, 7, 12, 0)))
    assertEquals(15L, BackgroundSyncPolicy.delayMinutes(LocalDateTime.of(2026, 6, 3, 23, 0)))
  }

  @Test
  fun delayMinutes_appliesFailureBackoffWithoutShorteningQuietCadence() {
    val schoolTime = LocalDateTime.of(2026, 6, 3, 10, 0)
    assertEquals(5L, BackgroundSyncPolicy.delayMinutes(schoolTime, consecutiveFailures = 1))
    assertEquals(10L, BackgroundSyncPolicy.delayMinutes(schoolTime, consecutiveFailures = 2))
    assertEquals(15L, BackgroundSyncPolicy.delayMinutes(schoolTime, consecutiveFailures = 3))

    val quietTime = LocalDateTime.of(2026, 6, 3, 23, 0)
    assertEquals(15L, BackgroundSyncPolicy.delayMinutes(quietTime, consecutiveFailures = 1))
  }

  @Test
  fun closedDaysSlowDownAndSchoolAndUncertainDaysDoNot() {
    val year = listOf(period("2026-09-14", "2027-01-23"), period("2027-01-25", "2027-06-08"))
    val firstOnly = year.take(1)
    val holiday = listOf(event("2026-12-23", "Vacanze di Natale dal 23/12 al 06/01"))
    fun delay(day: String, periods: List<Period> = year, agenda: List<AgendaItem> = emptyList()): Long {
      val date = LocalDate.parse(day)
      return BackgroundSyncPolicy.delayMinutes(
        now = date.atTime(10, 0),
        schoolClosed = BackgroundSyncPolicy.isSchoolClosed(date, periods, agenda) { emptyList() },
      )
    }

    assertEquals("mercoledì di scuola", 2L, delay("2026-11-11"))
    assertEquals("sabato", 2L, delay("2026-11-14"))
    assertEquals("domenica", 15L, delay("2026-11-15"))
    assertEquals("luglio, senza sapere altro", 15L, delay("2027-07-07", periods = emptyList()))
    assertEquals("festività fissa", 15L, delay("2026-12-08"))
    assertEquals("prima che comincino le lezioni", 15L, delay("2026-09-10"))
    assertEquals("dopo l'ultimo periodo", 15L, delay("2027-06-10"))
    assertEquals("vacanze di Natale scritte in agenda", 15L, delay("2026-12-29", agenda = holiday))
    assertEquals("rientro", 2L, delay("2027-01-07", agenda = holiday))
    // Un forse, o un periodo che manca, non rallenta un giorno che può essere di scuola.
    assertEquals("Natale senza date certe", 2L, delay("2026-12-29"))
    assertEquals("avviso da confermare", 2L, delay("2027-03-08", agenda = listOf(event("2027-03-08", "Sospensione delle lezioni 3A e 3B"))))
    assertEquals("manca il secondo periodo", 2L, delay("2027-03-10", periods = firstOnly))
    assertEquals("nessun periodo salvato", 2L, delay("2027-03-10", periods = emptyList()))
  }

  @Test
  fun aLessonSignedTodayKeepsTheSchoolPace() {
    val day = LocalDate.of(2026, 11, 11)
    val notice = listOf(event("2026-11-11", "Sospensione delle lezioni"))
    val lesson = Lesson(id = "1", subject = "Storia", date = "2026-11-11", time = "08:00", durationMinutes = 60)

    assertTrue(BackgroundSyncPolicy.isSchoolClosed(day, emptyList(), notice) { emptyList() })
    assertTrue(BackgroundSyncPolicy.isSchoolClosed(day, emptyList(), notice) { listOf(lesson.copy(date = "2026-11-10")) })
    assertFalse(BackgroundSyncPolicy.isSchoolClosed(day, emptyList(), notice) { listOf(lesson) })
  }

  private fun period(start: String, end: String) =
    Period(code = start, order = 1, label = "", description = "", isFinal = false, startDate = start, endDate = end)

  private fun event(date: String, title: String) =
    AgendaItem(id = title, title = title, subtitle = "", date = date, category = AgendaCategory.EVENT)

  @Test
  fun fastSections_followEnabledNotificationCategories() {
    val sections = BackgroundSyncPolicy.fastSections(
      NotificationPreferences(
        enabled = true,
        homework = false,
        communications = true,
        absences = true,
        grades = true,
        agenda = true,
        notes = false,
        liveTimetable = true,
      ),
    )

    assertEquals(setOf(GradesSection, AgendaSection, CommunicationsSection, AbsencesSection, LessonsSection), sections)
  }

  @Test
  fun fastSections_dropAbsencesWhenTheirNotificationIsOff() {
    val sections = BackgroundSyncPolicy.fastSections(NotificationPreferences(enabled = true, absences = false))

    assertFalse(AbsencesSection in sections)
  }

  @Test
  fun fastSections_emptyWhenNotificationsAreDisabled() {
    assertEquals(
      emptySet<String>(),
      BackgroundSyncPolicy.fastSections(NotificationPreferences(enabled = false)),
    )
  }

  @Test
  fun maintenanceSections_skipHeavyOnDemandSections() {
    val sections = BackgroundSyncPolicy.maintenanceSections()

    assertTrue(GradesSection in sections)
    assertTrue(AgendaSection in sections)
    assertTrue(CommunicationsSection in sections)
    assertFalse(AbsencesSection in sections)
    assertFalse(DocumentsSection in sections)
    assertFalse(MaterialsSection in sections)
    assertFalse(SchoolbooksSection in sections)
  }
}
