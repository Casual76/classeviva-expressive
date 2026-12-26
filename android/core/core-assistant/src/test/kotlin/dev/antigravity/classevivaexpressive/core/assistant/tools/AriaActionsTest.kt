package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionOutcome
import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionResult
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantAction
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantActionSink
import dev.antigravity.classevivaexpressive.core.assistant.actions.RefreshSection
import dev.antigravity.classevivaexpressive.core.assistant.runtime.AssistantActionExecutor
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AriaActionsTest {
  private val trip = Communication("a", "10", "CF", "Gita a Roma", "", "Scuola", "2026-03-19", false)
  private val meeting = trip.copy(id = "b", pubId = "20", title = "Riunione per la gita", date = "2026-03-21")
  private val board = MutableStateFlow(listOf(trip, meeting, trip.copy(id = "c", pubId = "30", title = "Orario", read = true)))
  private val communications = mockk<CommunicationsRepository> {
    every { observeCommunications() } returns board
  }
  private val actions = mutableListOf<AssistantAction>()
  private val sink = mockk<AssistantActionSink> {
    coEvery { perform(capture(actions)) } returns ActionResult(ActionOutcome.DONE)
  }
  private val empty = JsonObject(emptyMap())
  private fun id(value: String) = JsonObject(mapOf("id" to JsonPrimitive(value)))

  private fun context(): AssistantToolContext = mockk(relaxed = true) {
    every { actionsEnabled } returns true
    every { actions } returns sink
    every { communications } returns this@AriaActionsTest.communications
    every { schoolYear.observeSelectedSchoolYear() } returns flowOf(SchoolYearRef(2026, 2027))
    every { auth } returns null
  }

  @Test fun oldNameNeverMarksEverythingEvenIfTrusted() = runTest {
    val tool = BachecaSegnaLetteTool()
    for (args in listOf(empty, id(" "), id("null"))) {
      val answer = tool.run(args, context())
      assertTrue(actions.isEmpty())
      assertTrue(answer.text.contains("Quale circolare"))
    }
    val registered = AllTools.registry().find(tool.name)!!
    assertEquals(listOf(JsonPrimitive("id")), registered.parameters.getValue("required").jsonArray)
    registered.run(empty, context())
    assertTrue(actions.isEmpty())
    registered.run(id("10"), context())
    assertEquals(AssistantAction.MarkRead("a", trip.title), actions.single())
  }

  @Test fun ambiguousTitleDoesNotPickTheNewestNotice() = runTest {
    val tool = AllTools.registry().find("bacheca_segna_lette")!!
    val answer = tool.run(id("gita"), context())
    assertTrue(actions.isEmpty())
    assertTrue(answer.text.contains("Quale circolare"))
    tool.run(id("Roma"), context())
    assertEquals(AssistantAction.MarkRead("a", trip.title), actions.single())
  }

  @Test fun onlyConfirmedNoticesReachTheRegister() = runTest {
    val tool = AllTools.registry().find("bacheca_segna_tutte_lette")!!
    assertEquals(RegistroToolGroup.APP, tool.group)
    assertTrue(tool.isAction && tool.needsConfirmation)
    val prompt = tool.describe(empty, context())!!
    assertTrue("${prompt.title} ${prompt.detail}".contains("2 circolari"))
    tool.run(empty, context())
    val action = actions.single()
    assertTrue(action.needsConfirmation)
    val executor = AssistantActionExecutor(mockk(), communications, mockk(), mockk(), mockk(), mockk(), mockk())
    assertEquals(ActionOutcome.UNAVAILABLE, executor.perform(action).outcome)
    board.value += trip.copy(id = "d", pubId = "40")
    coEvery { communications.markCommunicationsRead(setOf("a", "b")) } returns Result.success(Unit)
    assertEquals(ActionOutcome.DONE, executor.performPreConfirmed(action).outcome)
    coVerify(exactly = 1) { communications.markCommunicationsRead(setOf("a", "b")) }
    coVerify(exactly = 0) { communications.markAllAsRead() }
    tool.run(empty, context())
    assertEquals(1, actions.size)
  }

  @Test fun aChangedBoardRequiresAnotherConfirmationEvenAtEqualCount() = runTest {
    val tool = AllTools.registry().find("bacheca_segna_tutte_lette")!!
    val incoming = trip.copy(id = "d", pubId = "40")
    for (after in listOf(listOf(trip, meeting, incoming), listOf(trip, incoming))) {
      board.value = listOf(trip, meeting)
      tool.describe(empty, context())
      board.value = after
      val answer = tool.run(empty, context())
      assertTrue(answer.text.contains("Bacheca è cambiata"))
      assertTrue(actions.isEmpty())
    }
    board.value = emptyList()
    assertFalse(tool.describe(empty, context())!!.title.endsWith("?"))
    tool.run(empty, context())
    assertTrue(actions.isEmpty())
  }

  @Test fun refreshingEverythingRequiresAnExplicitChoice() = runTest {
    val tool = AllTools.registry().find("aggiorna_dati")!!
    fun section(value: String) = JsonObject(mapOf("sezione" to JsonPrimitive(value)))
    for (args in listOf(empty, section("  "))) {
      assertTrue(tool.run(args, context()).text.contains("Quale sezione"))
      assertTrue(actions.isEmpty())
    }
    val unknown = tool.run(section("votii"), context())
    assertEquals(ToolOutcome.ERROR, unknown.result?.outcome)
    for (valid in RefreshSection.entries) assertTrue(unknown.text.contains(valid.id))
    assertTrue(actions.isEmpty())
    assertEquals(null, RefreshSection.fromId("votii"))
    assertEquals(null, RefreshSection.fromId(null))
    tool.run(section("voti"), context())
    tool.run(section("tutto"), context())
    assertEquals(listOf(AssistantAction.Refresh(RefreshSection.VOTI), AssistantAction.Refresh(RefreshSection.TUTTO)), actions)
  }
}
