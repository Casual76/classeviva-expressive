package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionOutcome
import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionResult
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantAction
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantActionSink
import dev.antigravity.classevivaexpressive.core.assistant.actions.RefreshSection
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import io.mockk.coEvery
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
import org.junit.Assert.assertNotNull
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
    every { schoolYear.observeAvailableSchoolYears() } returns flowOf(listOf(SchoolYearRef(2026, 2027), SchoolYearRef(2025, 2026)))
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

  @Test fun bulkReadingIsUnavailableUntilTheBridgeBindsTheConfirmation() {
    assertEquals(null, AllTools.registry().find("bacheca_segna_tutte_lette"))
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

  @Test fun askingWhichYearIsShownNeedsNoConfirmation() = runTest {
    val tool = AllTools.registry().find("anno_in_uso")!!
    assertFalse(tool.needsConfirmation)
    assertFalse(tool.isAction)
    val answer = tool.run(empty, context()).text
    assertTrue(answer.contains("2026/27"))
    assertTrue(answer.contains("2025/26"))
    assertTrue(actions.isEmpty())
  }

  @Test fun changingYearAlwaysNamesItInTheConfirmation() = runTest {
    val tool = AllTools.registry().find("anno_scolastico")!!
    fun year(value: String) = JsonObject(mapOf("seleziona" to JsonPrimitive(value)))
    assertTrue(tool.needsConfirmation)
    assertEquals(listOf(JsonPrimitive("seleziona")), tool.parameters.getValue("required").jsonArray)
    for (args in listOf(empty, year(" "), year("2019/20"))) {
      tool.run(args, context())
      assertTrue(actions.isEmpty())
    }
    assertNotNull(tool.describe(year("2025/26"), context())?.title?.takeIf { it.contains("2025/26") })
    tool.run(year("2025/26"), context())
    assertEquals(AssistantAction.SelectSchoolYear(SchoolYearRef(2025, 2026)), actions.single())
  }
}
