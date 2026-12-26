package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AbsenceToolsTest {
  private fun record(id: String, type: AbsenceType, hours: Int?) =
    AbsenceRecord(id = id, date = "2026-11-10", type = type, hours = hours, justified = true)

  /** «3 ore» detto di un ritardo si leggeva come tre ore perse: e' l'ora di lezione in cui si entra. */
  @Test
  fun theHourOfALateEntryIsNotToldAsAnAmount() = runTest {
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    every { ctx.today } returns LocalDate.of(2026, 11, 17)
    every { ctx.absences.observeAbsences() } returns flowOf(
      listOf(
        record("assente", AbsenceType.ABSENCE, 5),
        record("tardi", AbsenceType.LATE, 3),
        record("breve", AbsenceType.LATE, 0),
        record("fuori", AbsenceType.EXIT, 4),
      ),
    )

    val lines = AssenzeElencoTool().run(JsonObject(emptyMap()), ctx).text.lines()

    fun line(id: String) = lines.single { it.endsWith("id $id") }
    assertTrue(line("assente").contains(" · 5 ore · "))
    assertTrue(line("tardi").contains(" · entrata alla 3ª ora · "))
    assertTrue(line("fuori").contains(" · uscita alla 4ª ora · "))
    assertFalse(line("breve").contains("0 or"))
  }

  /** Due giornate intere e un'assenza di due ore non fanno «2 ore di assenza» in tutto l'anno. */
  @Test
  fun theHoursOfSomeAbsencesAreNotToldAsTheTotal() = runTest {
    suspend fun summary(vararg records: AbsenceRecord): List<String> {
      val ctx = mockk<AssistantToolContext>(relaxed = true)
      every { ctx.today } returns LocalDate.of(2026, 11, 17)
      every { ctx.absences.observeAbsences() } returns flowOf(records.toList())
      return AssenzeRiepilogoTool().run(JsonObject(emptyMap()), ctx).text.lines().filter { it.startsWith("ore di assenza") }
    }
    val wholeDay = record("giornata", AbsenceType.ABSENCE, null)
    val twoHours = record("due ore", AbsenceType.ABSENCE, 2)
    val late = record("tardi", AbsenceType.LATE, 3)

    assertEquals(
      listOf("ore di assenza (solo 1 su 3: delle altre il registro non dice le ore): 2"),
      summary(wholeDay, wholeDay, twoHours, late),
    )
    assertEquals(listOf("ore di assenza: 4"), summary(twoHours, twoHours, late))
    assertEquals(emptyList<String>(), summary(wholeDay, late))
  }

  /** Lo stesso numero di Home e «Altro»: anche quelle che si giustificano solo sul sito, ritardi compresi. */
  @Test
  fun theOnesToJustifyOnTheSiteAreCountedToo() = runTest {
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    every { ctx.today } returns LocalDate.of(2026, 11, 17)
    val open = record("sito", AbsenceType.ABSENCE, null).copy(justified = false)
    every { ctx.absences.observeAbsences() } returns flowOf(
      listOf(open, open.copy(id = "app", canJustify = true), open.copy(id = "tardi", type = AbsenceType.LATE), record("fatta", AbsenceType.ABSENCE, null)),
    )

    val lines = AssenzeRiepilogoTool().run(JsonObject(emptyMap()), ctx).text.lines()
    assertTrue(lines.toString(), "da giustificare in tutto: 3" in lines)
    assertTrue(lines.toString(), "ritardo: 1, 1 da giustificare" in lines)
    val rows = AssenzeElencoTool().run(JsonObject(emptyMap()), ctx).text.lines().filter { " · id " in it }
    assertEquals(rows.toString(), 3, rows.count { "DA GIUSTIFICARE" in it })
  }
}
