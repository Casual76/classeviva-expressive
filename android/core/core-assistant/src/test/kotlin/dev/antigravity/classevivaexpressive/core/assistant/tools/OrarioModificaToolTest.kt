package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionOutcome
import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionResult
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantAction
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantActionSink
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

/** L'assistente corregge la lezione che si vede a quell'ora, anche se e' li' perche' qualcuno l'ha spostata. */
class OrarioModificaToolTest {
  private fun lesson(time: String, subject: String) = TemplateSlot(dayOfWeek = 1, time = time, durationMinutes = 60, subject = subject)
  private val art = lesson("08:00", "ARTE")
  private val physics = lesson("09:00", "FISICA")
  private val artMoved = TimetableTemplate(slots = listOf(art), manualOverrides = mapOf("1:08:00" to art.copy(time = "09:00")))
  private val bothMoved = TimetableTemplate(
    slots = listOf(art, physics),
    manualOverrides = mapOf("1:08:00" to art.copy(time = "09:00"), "1:09:00" to physics.copy(time = "10:00")),
  )

  /** Quello che si vede il lunedi' dopo aver salvato la richiesta. */
  private suspend fun ask(stored: TimetableTemplate, time: String, subject: String, room: String? = null): List<String> {
    val lessons = mockk<LessonsRepository> { every { observeTimetableTemplate() } returns flowOf(stored.withOverridesApplied()) }
    val asked = slot<AssistantAction>()
    val sink = mockk<AssistantActionSink> { coEvery { perform(capture(asked)) } returns ActionResult(ActionOutcome.DONE) }
    val context = mockk<AssistantToolContext>()
    every { context.actionsEnabled } returns true
    every { context.lessons } returns lessons
    every { context.actions } returns sink
    OrarioModificaTool().run(
      buildJsonObject {
        put("giorno", "lunedi")
        put("ora", time)
        put("materia", subject)
        room?.let { put("aula", it) }
      },
      context,
    )
    val saved = asked.captured as AssistantAction.SaveSlotOverride
    return stored.copy(manualOverrides = stored.manualOverrides + (saved.fingerprint to saved.slot)).withOverridesApplied().slots
      .map { listOfNotNull(it.time, it.subject, it.room).joinToString(" ") }
  }

  @Test
  fun aMovedLessonIsCorrectedWhereItIsNow() = runTest {
    assertEquals(listOf("09:00 ARTE Lab"), ask(artMoved, "09:00", "ARTE", "Lab"))
    assertEquals(listOf("09:00 ARTE Lab", "10:00 FISICA"), ask(bothMoved, "09:00", "ARTE", "Lab"))
    assertEquals(listOf("09:00 ARTE", "10:00 CHIMICA"), ask(bothMoved, "10:00", "CHIMICA"))
  }

  @Test
  fun aLessonAddedInTheFreedHourDoesNotEraseTheMovedOne() = runTest {
    assertEquals(listOf("08:00 LATINO", "09:00 ARTE"), ask(artMoved, "08:00", "LATINO"))
  }

  @Test
  fun untouchedAndEmptyHoursWorkAsBefore() = runTest {
    val plain = TimetableTemplate(slots = listOf(art, physics))
    assertEquals(listOf("08:00 STORIA", "09:00 FISICA"), ask(plain, "08:00", "STORIA"))
    assertEquals(listOf("08:00 ARTE", "09:00 FISICA", "11:00 LATINO"), ask(plain, "11:00", "LATINO"))
    // «8:00» e' la stessa casella di «08:00», non una lezione in piu'.
    assertEquals(listOf("08:00 STORIA", "09:00 FISICA"), ask(plain, "8:00", "STORIA"))
  }
}
