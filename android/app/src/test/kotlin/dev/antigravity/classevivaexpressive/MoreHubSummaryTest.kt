package dev.antigravity.classevivaexpressive

import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingBooking
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingSlot
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingTeacher
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoreHubSummaryTest {
  // Giovedi' 10 dicembre 2026.
  private val thursday = LocalDate.of(2026, 12, 10)

  private val week = TimetableTemplate(
    slots = listOf(
      TemplateSlot(dayOfWeek = 4, time = "08:00", durationMinutes = 60, subject = "INGLESE"),
      TemplateSlot(dayOfWeek = 4, time = "09:00", durationMinutes = 60, subject = "MATEMATICA"),
      TemplateSlot(dayOfWeek = 5, time = "08:00", durationMinutes = 60, subject = "FISICA"),
      TemplateSlot(dayOfWeek = 1, time = "08:00", durationMinutes = 60, subject = "LINGUA E LETTERATURA ITALIANA"),
    ),
  )

  @Test
  fun theLessonInProgressIsNow() {
    assertEquals("Adesso · Inglese", nextLessonLabel(thursday.atTime(8, 15), emptyList(), week))
  }

  @Test
  fun betweenLessonsTheNextOneTodayShowsItsTime() {
    val gap = week.copy(slots = week.slots.map { if (it.time == "09:00") it.copy(time = "10:00") else it })
    assertEquals("10:00 · Matematica", nextLessonLabel(thursday.atTime(9, 15), emptyList(), gap))
  }

  @Test
  fun afterTheLastLessonItIsTomorrow() {
    assertEquals("Domani 08:00 · Fisica", nextLessonLabel(thursday.atTime(14, 0), emptyList(), week))
  }

  @Test
  fun overTheWeekendItIsTheNextSchoolDay() {
    val fridayEvening = thursday.plusDays(1).atTime(18, 0)
    assertEquals("Lun 08:00 · Italiano", nextLessonLabel(fridayEvening, emptyList(), week))
  }

  @Test
  fun aLessonOfTheRegisterWinsOverTheTimetableAtTheSameHour() {
    val supply = Lesson(
      id = "l1",
      subject = "FILOSOFIA",
      date = thursday.toString(),
      time = "09:00",
      durationMinutes = 60,
    )
    assertEquals("Adesso · Filosofia", nextLessonLabel(thursday.atTime(9, 30), listOf(supply), week))
  }

  @Test
  fun withoutAnyTimetableThereIsNoLabel() {
    assertNull(nextLessonLabel(thursday.atTime(9, 0), emptyList(), TimetableTemplate()))
  }

  @Test
  fun meetingsPreferTheNextBookingAndFallBackToFreeSlots() {
    val now = thursday.atTime(12, 0)
    val slot = MeetingSlot(id = "s", teacherId = "t", date = "2026-12-10", startTime = "15:30")
    val booking = MeetingBooking(id = "b", teacher = MeetingTeacher(id = "t", name = "Rossi"), slot = slot, status = "BOOKED")
    assertEquals("Oggi 15:30", summary(now, MoreHubInputs(meetingBookings = listOf(booking))).meetingsBadge)

    val past = booking.copy(slot = slot.copy(date = "2026-12-01"))
    val free = listOf(
      slot.copy(id = "a", date = "2026-12-15"),
      slot.copy(id = "b", date = "2026-12-16"),
      slot.copy(id = "c", date = "2026-12-16", available = false),
      slot.copy(id = "d", date = "2026-11-30"),
    )
    assertEquals("2 liberi", summary(now, MoreHubInputs(meetingBookings = listOf(past), meetingSlots = free)).meetingsBadge)
    assertNull(summary(now, MoreHubInputs(meetingBookings = listOf(past))).meetingsBadge)
  }

  @Test
  fun documentsSayPagellaOnlyWhenThereIsAReport() {
    val now = thursday.atTime(12, 0)
    val documents = listOf(DocumentItem(id = "1", title = "Circolare", detail = ""), DocumentItem(id = "2", title = "Modulo", detail = ""))
    assertEquals("2 documenti", summary(now, MoreHubInputs(documents = documents)).documentsBadge)
    assertNull(summary(now, MoreHubInputs()).documentsBadge)
  }

  @Test
  fun aHomeworkWithoutSubjectTakesItFromItsText() {
    val now = thursday.atTime(12, 0)
    val homework = Homework(id = "h", subject = "", description = "Chimica: studiare pag. 4", dueDate = "2026-12-11")
    val result = summary(now, MoreHubInputs(homeworks = listOf(homework)))
    assertEquals(1, result.openHomeworksCount)
    assertEquals("Scienze naturali", result.nextHomeworkSubject)
  }

  @Test
  fun scoreAndSyncReadAsShortLabels() {
    val now = thursday.atTime(12, 0)
    val score = StudentScoreSnapshot(score = 83.6, label = "Ottimo", computedAtEpochMillis = 0L, components = emptyList(), sharePayload = "")
    assertEquals("84/100", summary(now, MoreHubInputs(studentScore = score)).studentScoreLabel)
    assertEquals(false, summary(now, MoreHubInputs(syncStatus = SyncStatus(state = SyncState.OFFLINE))).isSyncHealthy)
    // Un anno che la scuola non ha ancora aperto non e' un guasto.
    assertEquals(
      true,
      summary(now, MoreHubInputs(syncStatus = SyncStatus(state = SyncState.ERROR, schoolYearNotStarted = true))).isSyncHealthy,
    )
  }

  @Test
  fun subjectsAreWrittenToBeRead() {
    assertEquals("Matematica", readableSubject("MATEMATICA"))
    assertEquals("Storia dell'arte", readableSubject("DISEGNO E STORIA DELL'ARTE"))
    assertEquals("Diritto ed economia", readableSubject("DIRITTO ED ECONOMIA"))
    assertEquals("Fisica", readableSubject("FISICA / MATEMATICA"))
    assertNull(readableSubject("  "))
  }

  @Test
  fun absencesTileClarifiesJustifiedTotals() {
    assertEquals(AbsencesTileDisplay(0, "In ordine", FluidTone.Success), absencesTileDisplay(pending = 0, total = 0))
    assertEquals(AbsencesTileDisplay(1, "Giustificata", FluidTone.Success), absencesTileDisplay(pending = 0, total = 1))
    assertEquals(AbsencesTileDisplay(2, "Tutte giustificate", FluidTone.Success), absencesTileDisplay(pending = 0, total = 2))
    assertEquals(AbsencesTileDisplay(2, "da giustificare", FluidTone.Danger), absencesTileDisplay(pending = 2, total = 9))
  }

  private fun summary(now: LocalDateTime, inputs: MoreHubInputs) = buildMoreHubSummary(inputs.copy(now = now))
}
