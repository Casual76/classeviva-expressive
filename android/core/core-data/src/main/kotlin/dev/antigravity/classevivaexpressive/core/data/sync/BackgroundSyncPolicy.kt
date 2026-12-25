package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.data.repository.AbsencesSection
import dev.antigravity.classevivaexpressive.core.data.repository.AgendaSection
import dev.antigravity.classevivaexpressive.core.data.repository.CommunicationsSection
import dev.antigravity.classevivaexpressive.core.data.repository.GradesSection
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkSection
import dev.antigravity.classevivaexpressive.core.data.repository.LessonsSection
import dev.antigravity.classevivaexpressive.core.data.repository.NotesSection
import dev.antigravity.classevivaexpressive.core.data.repository.PeriodsSection
import dev.antigravity.classevivaexpressive.core.data.repository.ProfileSection
import dev.antigravity.classevivaexpressive.core.data.repository.SubjectsSection
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolCalendar
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class BackgroundSyncMode {
  FULL,
  FAST,
  MAINTENANCE,
}

internal object BackgroundSyncPolicy {
  private val schoolStart: LocalTime = LocalTime.of(6, 45)
  private val schoolEnd: LocalTime = LocalTime.of(18, 30)
  private val eveningEnd: LocalTime = LocalTime.of(22, 30)

  fun delayMinutes(
    now: LocalDateTime = LocalDateTime.now(),
    consecutiveFailures: Int = 0,
    schoolClosed: Boolean = false,
  ): Long {
    val baseDelay = when {
      schoolClosed || now.dayOfWeek == DayOfWeek.SUNDAY -> 15L
      now.toLocalTime() >= schoolStart && now.toLocalTime() < schoolEnd -> 2L
      now.toLocalTime() >= schoolEnd && now.toLocalTime() < eveningEnd -> 5L
      else -> 15L
    }
    val failureDelay = when {
      consecutiveFailures <= 0 -> baseDelay
      consecutiveFailures == 1 -> 5L
      consecutiveFailures == 2 -> 10L
      else -> 15L
    }
    return maxOf(baseDelay, failureDelay)
  }

  /**
   * Oggi la scuola è chiusa di sicuro. Un giorno incerto resta al ritmo di sempre, e una lezione firmata oggi vale più
   * di ogni avviso: una «sospensione» può riguardare solo mezza mattina. [lessons] si legge solo se serve.
   */
  inline fun isSchoolClosed(
    day: LocalDate,
    periods: List<Period>,
    agenda: List<AgendaItem>,
    lessons: () -> List<Lesson>,
  ): Boolean = SchoolCalendar.of(periods, agenda).on(day, today = day) == SchoolDay.Closed &&
    lessons().none { it.date.take(10) == day.toString() }

  fun fastSections(preferences: NotificationPreferences): Set<String> {
    if (!preferences.enabled) return emptySet()
    return buildSet {
      if (preferences.grades) add(GradesSection)
      if (preferences.agenda) add(AgendaSection)
      if (preferences.homework) add(HomeworkSection)
      if (preferences.communications) add(CommunicationsSection)
      // Il coordinatore ha gia' il ramo FAST per le assenze (unisce la finestra di date invece di
      // sostituirla): mancava solo qui, e senza sezione la notifica "Assenze" non poteva scattare.
      if (preferences.absences) add(AbsencesSection)
      if (preferences.notes) add(NotesSection)
      if (preferences.liveTimetable) add(LessonsSection)
    }
  }

  fun maintenanceSections(): Set<String> = setOf(
    ProfileSection,
    GradesSection,
    PeriodsSection,
    SubjectsSection,
    LessonsSection,
    HomeworkSection,
    AgendaSection,
    CommunicationsSection,
    NotesSection,
  )
}
