package dev.antigravity.classevivaexpressive.feature.absences

import dev.antigravity.classevivaexpressive.core.domain.math.AttendanceBudgetSnapshot
import dev.antigravity.classevivaexpressive.core.domain.math.calculateAttendanceBudget
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.toJustifyCount
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AbsencesLogicTest {

  private fun record(
    id: String,
    date: String,
    type: AbsenceType = AbsenceType.ABSENCE,
    hours: Int? = null,
    justified: Boolean = false,
    canJustify: Boolean = false,
  ) = AbsenceRecord(id = id, date = date, type = type, hours = hours, justified = justified, canJustify = canJustify)

  // ─── Etichette ───────────────────────────────────────────────────────────

  @Test
  fun absenceLabel_namesEachType() {
    assertEquals("Assenza", absenceLabel(AbsenceType.ABSENCE))
    assertEquals("Ritardo", absenceLabel(AbsenceType.LATE))
    assertEquals("Uscita anticipata", absenceLabel(AbsenceType.EXIT))
  }

  @Test
  fun kindLabel_isReadableWithoutCrypticLetters() {
    assertEquals("Assenza", absenceKindLabel(record("a", "2026-11-03", AbsenceType.ABSENCE, hours = 1)))
    assertEquals("Ritardo · 2ª ora", absenceKindLabel(record("b", "2026-11-03", AbsenceType.LATE, hours = 2)))
    assertEquals("Uscita · 4ª ora", absenceKindLabel(record("c", "2026-11-03", AbsenceType.EXIT, hours = 4)))
    assertEquals("Ritardo", absenceKindLabel(record("d", "2026-11-03", AbsenceType.LATE)))
    assertEquals("Uscita", absenceKindLabel(record("e", "2026-11-03", AbsenceType.EXIT, hours = 0)))
  }

  @Test
  fun hoursLabel_saysTheLessonHourNotTheClock() {
    assertEquals("Ingresso alla 2ª ora", hoursLabel(AbsenceType.LATE, 2))
    assertEquals("Uscita alla 4ª ora", hoursLabel(AbsenceType.EXIT, 4))
    // Di un'assenza il registro elenca le ore perse: e' un numero di ore, non il loro posto nella giornata.
    assertEquals("1 ora di assenza", hoursLabel(AbsenceType.ABSENCE, 1))
    assertEquals("5 ore di assenza", hoursLabel(AbsenceType.ABSENCE, 5))
  }

  @Test
  fun absenceTone_followsJustificationAndType() {
    assertEquals(FluidTone.Neutral, absenceTone(record("1", "2026-03-20", justified = true)))
    assertEquals(FluidTone.Danger, absenceTone(record("2", "2026-03-20")))
    assertEquals(FluidTone.Warning, absenceTone(record("3", "2026-03-21", AbsenceType.LATE)))
    assertEquals(FluidTone.Warning, absenceTone(record("4", "2026-03-22", AbsenceType.EXIT)))
  }

  @Test
  fun statusLabel_saysToJustifyWithOrWithoutTheRegisterLink() {
    assertEquals("Giustificata", absenceStatusLabel(record("1", "2026-03-20", justified = true)))
    assertEquals("Da giustificare", absenceStatusLabel(record("2", "2026-03-20", canJustify = true)))
    assertEquals("Da giustificare", absenceStatusLabel(record("3", "2026-03-20", canJustify = false)))
  }

  @Test
  fun rowMeta_showsOnlyARealReason() {
    assertEquals("Malattia", absenceRowMeta(record("1", "2026-03-20", justified = true).copy(justificationReason = " Malattia ")))
    assertNull(absenceRowMeta(record("2", "2026-03-20", justified = true)))
    assertNull(absenceRowMeta(record("3", "2026-03-20", canJustify = true).copy(justificationReason = "Bozza")))
  }

  @Test
  fun rowDate_includesTheWeekday() {
    assertEquals("Mar 3 nov 2026", "2026-11-03".toRowDate())
    assertEquals("non-una-data", "non-una-data".toRowDate())
  }

  // ─── Pending / storico / dettaglio ───────────────────────────────────────

  @Test
  fun history_excludesWhatIsAlreadyPending_newestFirst() {
    val toJustify = record("a1", "2026-11-03", canJustify = true)
    val justified = record("a2", "2026-11-10", AbsenceType.LATE, justified = true)
    val withoutLink = record("a3", "2026-10-01", AbsenceType.EXIT, canJustify = false)
    val all = listOf(withoutLink, toJustify, justified)

    val pending = pendingAbsences(all)
    val history = absenceHistory(all, pending)

    assertEquals(listOf("a1", "a3"), pending.map { it.id })
    assertEquals(listOf("a2"), history.map { it.id })
    // Lo stesso numero di Home, «Altro» e widget.
    assertEquals(all.toJustifyCount(), pending.size)
  }

  @Test
  fun detailLines_includeHourReasonAndJustificationDate() {
    val absence = record("a2", "2026-11-10", AbsenceType.LATE, hours = 2, justified = true)
      .copy(justificationDate = "2026-11-11", justificationReason = "Visita medica")

    val lines = absenceDetailLines(absence)

    assertEquals("Giustificato", lines[0])
    assertEquals("Ingresso alla 2ª ora", lines[1])
    assertEquals("Motivo: Visita medica", lines[2])
    assertEquals(4, lines.size)
    assertTrue(lines[3].startsWith("Giustificato il "))
  }

  @Test
  fun detailLines_neverSayAnHourZero() {
    val lines = absenceDetailLines(record("breve", "2026-11-10", AbsenceType.LATE, hours = 0, justified = true))
    assertEquals(listOf("Giustificato"), lines)
  }

  @Test
  fun detailLines_sayWhereToJustify() {
    val lines = absenceDetailLines(record("p", "2026-11-10", canJustify = false))
    assertEquals("Da giustificare", lines.first())
    assertEquals("Si giustifica sul sito di ClasseViva.", lines.last())
  }

  // ─── Filtri per tipo ─────────────────────────────────────────────────────

  @Test
  fun filterByType_emptySelectionMeansEverything() {
    val all = listOf(
      record("a", "2026-11-01", AbsenceType.ABSENCE),
      record("l", "2026-11-02", AbsenceType.LATE),
      record("e", "2026-11-03", AbsenceType.EXIT),
    )
    assertEquals(all, filterByType(all, emptySet()))
    assertEquals(listOf("l"), filterByType(all, setOf(AbsenceType.LATE)).map { it.id })
    assertEquals(listOf("a", "e"), filterByType(all, setOf(AbsenceType.ABSENCE, AbsenceType.EXIT)).map { it.id })
  }

  @Test
  fun typeCounts_andChipLabels() {
    val all = listOf(
      record("a1", "2026-11-01", AbsenceType.ABSENCE),
      record("a2", "2026-11-04", AbsenceType.ABSENCE),
      record("l", "2026-11-02", AbsenceType.LATE),
    )
    val counts = typeCounts(all)
    assertEquals(2, counts[AbsenceType.ABSENCE])
    assertEquals(1, counts[AbsenceType.LATE])
    assertEquals(0, counts[AbsenceType.EXIT])
    assertEquals("Assenze 2", typeChipLabel(AbsenceType.ABSENCE, 2))
    assertEquals("Ritardi 1", typeChipLabel(AbsenceType.LATE, 1))
    assertEquals("Uscite 0", typeChipLabel(AbsenceType.EXIT, 0))
  }

  @Test
  fun typesFromFilterIds_ignoresUnknownIds() {
    assertEquals(setOf(AbsenceType.LATE, AbsenceType.EXIT), typesFromFilterIds(setOf("LATE", "EXIT", "BOH")))
    assertTrue(typesFromFilterIds(emptySet()).isEmpty())
  }

  @Test
  fun absencesOn_matchesTheDayEvenWithATimeSuffix() {
    val all = listOf(record("a", "2026-11-03"), record("b", "2026-11-03T08:00"), record("c", "2026-11-04"))
    assertEquals(listOf("a", "b"), absencesOn("2026-11-03", all).map { it.id })
  }

  // ─── Calendario ──────────────────────────────────────────────────────────

  @Test
  fun calendarDays_countEachTypeAndPickTheDominantColor() {
    val days = absenceCalendarDays(
      listOf(
        record("a", "2026-11-03", AbsenceType.ABSENCE),
        record("l1", "2026-11-04", AbsenceType.LATE),
        record("e1", "2026-11-04", AbsenceType.EXIT),
        record("l2", "2026-11-05", AbsenceType.LATE),
        record("bad", "non-una-data", AbsenceType.LATE),
      ),
    )

    assertEquals(3, days.size)
    val third = days.getValue(LocalDate.of(2026, 11, 3))
    assertEquals(AbsenceType.ABSENCE, third.dominant)
    assertEquals(1, third.count)
    assertEquals("1 assenza", third.description)

    val fourth = days.getValue(LocalDate.of(2026, 11, 4))
    assertEquals(AbsenceType.EXIT, fourth.dominant)
    assertEquals(2, fourth.count)
    assertEquals("1 ritardo, 1 uscita", fourth.description)

    assertEquals(AbsenceType.LATE, days.getValue(LocalDate.of(2026, 11, 5)).dominant)
  }

  @Test
  fun calendarDays_absenceWinsOverEverything() {
    val day = absenceCalendarDays(
      listOf(
        record("l", "2026-11-06", AbsenceType.LATE),
        record("a", "2026-11-06", AbsenceType.ABSENCE),
        record("a2", "2026-11-06", AbsenceType.ABSENCE),
      ),
    ).getValue(LocalDate.of(2026, 11, 6))
    assertEquals(AbsenceType.ABSENCE, day.dominant)
    assertEquals("2 assenze, 1 ritardo", day.description)
  }

  // ─── «Cosa ho perso» ─────────────────────────────────────────────────────

  private fun lesson(id: String, date: String, time: String, subject: String, topic: String? = null) =
    Lesson(id = id, subject = subject, date = date, time = time, durationMinutes = 60, topic = topic)

  private fun homework(id: String, assigned: String?, created: String? = null) = Homework(
    id = id,
    subject = "MATEMATICA",
    description = "Esercizi pag. 12",
    dueDate = "2026-11-10",
    createdAt = created,
    assignedDate = assigned,
  )

  private fun material(id: String, sharedAt: String) = MaterialItem(
    id = id,
    teacherId = "t1",
    teacherName = "Rossi",
    folderId = "f1",
    folderName = "Dispense",
    title = "Slide $id",
    objectId = "o$id",
    objectType = "file",
    sharedAt = sharedAt,
    capabilityState = CapabilityState(),
  )

  @Test
  fun missedOnDay_correlatesLessonsHomeworksAndMaterialsByDate() {
    val missed = missedOnDay(
      date = "2026-11-03",
      lessons = listOf(
        lesson("l2", "2026-11-03", "09:00", "STORIA", "Rivoluzione francese"),
        lesson("l1", "2026-11-03", "08:00", "MATEMATICA", "Derivate"),
        lesson("l1b", "2026-11-03", "08:55", "MATEMATICA", "Derivate"),
        lesson("lx", "2026-11-04", "08:00", "INGLESE", "Present perfect"),
        lesson("l3", "2026-11-03", "10:00", "FISICA", "  "),
      ),
      homeworks = listOf(
        homework("h1", assigned = "2026-11-03"),
        homework("h2", assigned = null, created = "2026-11-03T12:00:00"),
        homework("h3", assigned = "2026-11-02"),
      ),
      materials = listOf(
        material("m1", "2026-11-03"),
        material("m2", "2026-11-03T15:30"),
        material("m3", "2026-11-05"),
      ),
    )

    // Ordinate per ora, due ore uguali una riga sola, argomento vuoto = nessun argomento.
    assertEquals(listOf("MATEMATICA", "STORIA", "FISICA"), missed.lessons.map { it.subject })
    assertEquals("Derivate", missed.lessons[0].topic)
    assertNull(missed.lessons[2].topic)
    assertEquals(listOf("h1", "h2"), missed.homeworks.map { it.id })
    assertEquals(listOf("m1", "m2"), missed.materials.map { it.id })
    assertFalse(missed.isEmpty)
  }

  @Test
  fun missedOnDay_isEmptyWhenTheCacheHasNothingForThatDay() {
    val missed = missedOnDay("2026-12-01", emptyList(), listOf(homework("h", "2026-11-03")), emptyList())
    assertTrue(missed.isEmpty)
    assertEquals("2026-12-01", missed.date)
  }

  // ─── Monte ore ───────────────────────────────────────────────────────────

  private fun budget(missed: Double, ratio: Float, warning: Boolean, critical: Boolean, hotspot: Int? = null) =
    AttendanceBudgetSnapshot(
      absentDays = 0,
      lateCount = 0,
      earlyExitCount = 0,
      estimatedHoursMissed = missed,
      estimatedAnnualHoursLimit = 247.5,
      estimatedAnnualTotalHours = 990.0,
      ratio = ratio,
      isWarning = warning,
      isCritical = critical,
      weekdayHotspot = hotspot,
    )

  @Test
  fun budgetHeadline_isMissedOverLimitInHours() {
    assertEquals("42 / 248 ore", budgetHeadline(budget(42.2, 0.04f, warning = false, critical = false)))
  }

  @Test
  fun onlyHoursBeyondTheLimitAreOverIt() {
    val template = TimetableTemplate(slots = (1..4).map { day ->
      TemplateSlot(dayOfWeek = day, time = "08:00", durationMinutes = 480, subject = "Laboratorio")
    })
    val days = List(32) { index ->
      record("a$index", LocalDate.of(2025, 9, 1).plusDays(index.toLong()).toString(), hours = 8)
    }
    fun estimate(last: Int) = calculateAttendanceBudget(days + record("last", "2025-11-10", hours = last), template)
    assertEquals("Da tenere d'occhio", budgetStatusLabel(estimate(7)))
    val atLimit = estimate(8)
    assertEquals("264 / 264 ore", budgetHeadline(atLimit))
    assertEquals("Raggiunto il 25% stimato", budgetStatusLabel(atLimit))
    assertEquals(FluidTone.Danger, budgetTone(atLimit))
    assertTrue(budgetNote(atLimit) != null)
    assertEquals("Oltre il 25% stimato", budgetStatusLabel(estimate(9)))
  }

  @Test
  fun budgetStatus_followsTheThresholds() {
    val ok = budget(42.0, 0.04f, warning = false, critical = false)
    val watch = budget(160.0, 0.16f, warning = true, critical = false)
    val over = budget(260.0, 0.26f, warning = true, critical = true)
    assertEquals("Nella norma" to FluidTone.Success, budgetStatusLabel(ok) to budgetTone(ok))
    assertEquals("Da tenere d'occhio" to FluidTone.Warning, budgetStatusLabel(watch) to budgetTone(watch))
    assertEquals("Oltre il 25% stimato" to FluidTone.Danger, budgetStatusLabel(over) to budgetTone(over))
    val note = "Il conto ufficiale è della scuola, che può concedere deroghe."
    assertEquals(listOf(null, note, note), listOf(ok, watch, over).map(::budgetNote))
    assertEquals(148.5f, budgetWarningHours(ok), 0.01f)
  }

  @Test
  fun weekdayHotspotLabel_isCapitalizedItalian() {
    assertEquals("Più frequente: Lunedì", weekdayHotspotLabel(1))
    assertEquals("Più frequente: Venerdì", weekdayHotspotLabel(5))
  }
}
