package dev.antigravity.classevivaexpressive.feature.absences

import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.antigravity.fluidengine.ui.theme.FluidTone

class AbsencesLogicTest {

  // ─── absenceLabel ─────────────────────────────────────────────────────────

  @Test
  fun absenceLabel_returnsAssenzaForAbsenceType() {
    assertEquals("Assenza", absenceLabel(AbsenceType.ABSENCE))
  }

  @Test
  fun absenceLabel_returnsRitardoForLateType() {
    assertEquals("Ritardo", absenceLabel(AbsenceType.LATE))
  }

  @Test
  fun absenceLabel_returnsUscitaForExitType() {
    assertEquals("Uscita anticipata", absenceLabel(AbsenceType.EXIT))
  }

  // ─── badgeLabel ───────────────────────────────────────────────────────────

  @Test
  fun badgeLabel_returnsCorrectLetterForEachType() {
    assertEquals("A", badgeLabel(AbsenceType.ABSENCE))
    assertEquals("R", badgeLabel(AbsenceType.LATE))
    assertEquals("U", badgeLabel(AbsenceType.EXIT))
  }

  // ─── hoursLabel ───────────────────────────────────────────────────────────

  @Test
  fun hoursLabel_returnsIngressoLabelForLate() {
    assertEquals("Ingresso alla 2ª ora", hoursLabel(AbsenceType.LATE, 2))
  }

  @Test
  fun hoursLabel_returnsUscitaLabelForExit() {
    assertEquals("Uscita alla 4ª ora", hoursLabel(AbsenceType.EXIT, 4))
  }

  @Test
  fun hoursLabel_returnsOraLabelForAbsence() {
    assertEquals("1ª ora", hoursLabel(AbsenceType.ABSENCE, 1))
  }

  // ─── absenceTone ──────────────────────────────────────────────────────────

  @Test
  fun absenceTone_returnsNeutralForJustifiedAbsence() {
    val absence = AbsenceRecord(
      id = "1",
      date = "2026-03-20",
      type = AbsenceType.ABSENCE,
      justified = true,
    )
    assertEquals(FluidTone.Neutral, absenceTone(absence))
  }

  @Test
  fun absenceTone_returnsDangerForUnjustifiedAbsence() {
    val absence = AbsenceRecord(
      id = "2",
      date = "2026-03-20",
      type = AbsenceType.ABSENCE,
      justified = false,
    )
    assertEquals(FluidTone.Danger, absenceTone(absence))
  }

  @Test
  fun absenceTone_returnsWarningForUnjustifiedLateEntry() {
    val absence = AbsenceRecord(
      id = "3",
      date = "2026-03-21",
      type = AbsenceType.LATE,
      justified = false,
    )
    assertEquals(FluidTone.Warning, absenceTone(absence))
  }

  @Test
  fun absenceTone_returnsWarningForUnjustifiedExit() {
    val absence = AbsenceRecord(
      id = "4",
      date = "2026-03-22",
      type = AbsenceType.EXIT,
      justified = false,
    )
    assertEquals(FluidTone.Warning, absenceTone(absence))
  }

  // ─── pending / storico / dettaglio ───────────────────────────────────────

  @Test
  fun history_excludesWhatIsAlreadyPending_newestFirst() {
    val toJustify = AbsenceRecord(id = "a1", date = "2026-11-03", type = AbsenceType.ABSENCE, justified = false, canJustify = true)
    val justified = AbsenceRecord(id = "a2", date = "2026-11-10", type = AbsenceType.LATE, justified = true)
    val notFromApp = AbsenceRecord(id = "a3", date = "2026-10-01", type = AbsenceType.EXIT, justified = false, canJustify = false)
    val all = listOf(toJustify, justified, notFromApp)

    val pending = pendingAbsences(all)
    val history = absenceHistory(all, pending)

    assertEquals(listOf("a1"), pending.map { it.id })
    assertEquals(listOf("a2", "a3"), history.map { it.id })
  }

  @Test
  fun detailLines_includeHourReasonAndJustificationDate() {
    val absence = AbsenceRecord(
      id = "a2",
      date = "2026-11-10",
      type = AbsenceType.LATE,
      hours = 2,
      justified = true,
      justificationDate = "2026-11-11",
      justificationReason = "Visita medica",
    )

    val lines = absenceDetailLines(absence)

    assertEquals("Giustificata", lines[0])
    assertEquals("Ingresso alla 2ª ora", lines[1])
    assertEquals("Motivo: Visita medica", lines[2])
    assertEquals(4, lines.size)
    assertTrue(lines[3].startsWith("Giustificata il "))
  }
}
