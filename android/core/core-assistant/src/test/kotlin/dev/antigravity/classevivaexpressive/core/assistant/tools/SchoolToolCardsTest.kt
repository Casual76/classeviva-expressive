package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.attachments.AttachmentReader
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataAccess
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataPage
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.tools.AiToolWrapper
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.foundation.FluidUntrusted
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolToolCardsTest {

  @Test fun allCatalogToolsWrapThroughPureAiToolWrapperAndHonorUntrustedRules() = runTest {
    val registry = AllTools.registry()
    assertEquals(47, registry.tools.size)
    registry.tools.forEach { tool ->
      assertTrue("${tool.name} must implement AiToolWrapper (F8.123c/F8.138)", tool is AiToolWrapper)
      val unwrapped = (tool as AiToolWrapper).wrapped
      assertFalse("${tool.name} must unwrap directly to concrete tool", unwrapped is AiToolWrapper)
      assertEquals(tool.name, unwrapped.name)
      // Promessa AiToolWrapper (F8.123d): parameters del wrapper coincidono esattamente con wrapped.
      assertEquals(unwrapped.parameters, tool.parameters)
    }

    // I tool con filtri scoped espongono ScopedSectionTool come strumento concreto dentro TracedTool
    // e rifiutano SEMPRE `aggiorna = true` (anche senza FluidUntrusted nel processo locale: F8.123).
    val votiTool = registry.find("voti_elenco")!!
    assertTrue((votiTool as AiToolWrapper).wrapped is ScopedSectionTool)

    val ctx = mockk<AssistantToolContext>(relaxed = true)
    val access = mockk<SchoolDataAccess>()
    every { ctx.schoolData } returns access
    every { ctx.schoolYear.observeSelectedSchoolYear() } returns flowOf(SchoolYearRef(2026, 2027))
    coEvery { access.read(any()) } returns SchoolDataPage(
      records = emptyList(), total = 0, nextCursor = null, aggregate = buildJsonObject {},
      account = "a", student = "s", year = "2026-2027", section = "grades",
      syncedAt = 1, observedAt = 2, stale = false, refreshed = false, complete = true, authValid = true,
      from = "2026-09-01", to = "2027-08-31",
    )

    // Anche SENZA FluidUntrusted in coroutine context (chiamata cross-process da AiToolHostProvider!),
    // sia ScopedSectionTool sia RegistroDatiTool rifiutano `aggiorna = true` (F8.123 via Binder).
    val refusedCrossProcess = votiTool.run(buildJsonObject { put("aggiorna", true) }, ctx)
    assertEquals(ToolOutcome.ERROR, refusedCrossProcess.result?.outcome)
    assertEquals("read_only_network_refused", refusedCrossProcess.result?.error?.code)

    val refusedRegistroCrossProcess = registry.find("registro_dati")!!.run(
      buildJsonObject { put("sezione", "grades"); put("aggiorna", true) },
      ctx,
    )
    assertEquals(ToolOutcome.ERROR, refusedRegistroCrossProcess.result?.outcome)
    assertEquals("read_only_network_refused", refusedRegistroCrossProcess.result?.error?.code)

    // `allegato_leggi` scarica dalla rete -> e' marcato `longRunning = true`, quindi PampAI lo esclude
    // automaticamente dalle domande non fidate (`AiAssistToolRules.reads`).
    assertTrue(registry.find("allegato_leggi")!!.longRunning)

    val untrusted = FluidUntrusted(
      caller = "dev.antigravity.classevivaexpressive",
      authority = "dev.antigravity.classevivaexpressive.ai.tools",
      fence = "test-fence",
      tools = true,
    )
    withContext(untrusted) {
      val refusedDirect = registry.find("registro_dati")!!.run(
        buildJsonObject { put("sezione", "grades"); put("aggiorna", true) },
        ctx,
      )
      assertEquals(ToolOutcome.ERROR, refusedDirect.result?.outcome)
      assertEquals("read_only_network_refused", refusedDirect.result?.error?.code)

      // Lettura cached sotto FluidUntrusted passa regolarmente.
      val allowedCached = votiTool.run(buildJsonObject { put("anno", "2026-2027"); put("aggiorna", false) }, ctx)
      assertEquals(ToolOutcome.COMPLETED, allowedCached.result?.outcome)
    }
    coVerify(exactly = 1) { access.read(match { !it.refresh }) }

    assertTrue(RegistroToolGroup.APP.awaitsConfirmation)
    RegistroToolGroup.entries.filter { it != RegistroToolGroup.APP }.forEach { group ->
      assertFalse("${group.id} must not await confirmation", group.awaitsConfirmation)
    }
  }

  @Test fun gradeCardValidatesAndRoundTripsThroughTypedResultCodec() = runTest {
    val grade = Grade(
      id = "g-1",
      subject = "Matematica",
      valueLabel = "7½",
      numericValue = 7.5,
      description = "Equazioni di secondo grado",
      date = "2026-11-12",
      type = "Scritto",
      weight = 100.0,
    )
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    every { ctx.grades.observeGrades() } returns flowOf(listOf(grade))

    val out = VotiDettaglioTool().run(buildJsonObject { put("id", "g-1") }, ctx)
    val card = requireNotNull(out.result?.card)
    assertEquals("school", card.domain)
    assertEquals("grade", card.view)
    assertEquals(1, card.version)
    assertNull(card.open)
    assertTrue(card.validate())
    assertEquals("Matematica", card.fields["subject"]!!.jsonPrimitive.content)
    assertEquals("2026-11-12", card.fields["date"]!!.jsonPrimitive.content)
    assertEquals("7½", card.fields["valueLabel"]!!.jsonPrimitive.content)
    assertEquals(7.5, card.fields["numericValue"]!!.jsonPrimitive.double, 0.001)
    assertEquals("written", card.fields["kind"]!!.jsonPrimitive.content)
    assertTrue(card.fields["countsInAverage"]!!.jsonPrimitive.boolean)

    assertBridgeRoundTrip(out)

    val nonCounted = SchoolToolCards.grade(grade.copy(weight = 0.0, type = "Orale"))!!
    assertFalse(nonCounted.fields["countsInAverage"]!!.jsonPrimitive.boolean)
    assertEquals("oral", nonCounted.fields["kind"]!!.jsonPrimitive.content)
    assertNull(SchoolToolCards.grade(grade.copy(date = "2026-02-30")))
  }

  @Test fun theCardOfASingleBlueGradeSaysItDoesNotCount() = runTest {
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    val access = mockk<SchoolDataAccess>()
    every { ctx.schoolData } returns access
    every { ctx.schoolYear.observeSelectedSchoolYear() } returns flowOf(SchoolYearRef(2026, 2027))
    suspend fun counts(color: String): Boolean {
      val row = buildJsonObject {
        put("id", "g1"); put("subject", "Fisica"); put("date", "2026-10-10")
        put("valueLabel", "4"); put("numericValue", 4.0); put("weight", 100.0); put("color", color)
      }
      coEvery { access.read(any()) } returns SchoolDataPage(
        listOf(row), 1, null, JsonObject(emptyMap()), "student-acc", "s1", "2026-2027", "grades",
        100L, 200L, false, false, true, true, "2026-09-01", "2027-08-31",
      )
      val out = RegistroDatiTool().run(buildJsonObject { put("sezione", "grades"); put("anno", "2026-2027") }, ctx)
      return requireNotNull(out.result?.card).fields["countsInAverage"]!!.jsonPrimitive.boolean
    }

    assertTrue(counts("red"))
    assertFalse(counts("blue"))
    assertFalse(counts("red+canceled"))
  }

  @Test fun averageCardFromRegistroDatiDoesNotMisattributePartialPageSubjectOrPeriod() = runTest {
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    val access = mockk<SchoolDataAccess>()
    every { ctx.schoolData } returns access
    every { ctx.schoolYear.observeSelectedSchoolYear() } returns flowOf(SchoolYearRef(2026, 2027))

    // Pagina parziale con limite = 1 su 5 voti totali (aggregato su tutte le materie!):
    // NON deve etichettare la media generale come "Fisica" o "1° Quadrimestre"!
    coEvery { access.read(any()) } returns SchoolDataPage(
      records = listOf(
        buildJsonObject {
          put("id", "g1"); put("subject", "Fisica"); put("date", "2026-10-10")
          put("valueLabel", "9"); put("numericValue", 9.0); put("period", "1° Quadrimestre")
        },
      ),
      total = 5,
      nextCursor = "cursor:1",
      aggregate = buildJsonObject { put("count", 5); put("weightedAverage", 7.2); put("numericCount", 5) },
      account = "student-acc",
      student = "s1",
      year = "2026-2027",
      section = "grades",
      syncedAt = 100L,
      observedAt = 200L,
      stale = false,
      refreshed = false,
      complete = true,
      authValid = true,
      from = "2026-09-01",
      to = "2027-08-31",
    )

    val partialOut = RegistroDatiTool().run(
      buildJsonObject { put("sezione", "grades"); put("anno", "2026-2027"); put("limite", 1) },
      ctx,
    )
    val partialCard = requireNotNull(partialOut.result?.card)
    assertEquals("average", partialCard.view)
    assertEquals("Media generale", partialCard.fields["subject"]!!.jsonPrimitive.content)
    assertNull(partialCard.fields["period"])
    assertEquals(7.2, partialCard.fields["average"]!!.jsonPrimitive.double, 0.001)
    assertEquals(5, partialCard.fields["gradesCount"]!!.jsonPrimitive.int)
    assertBridgeRoundTrip(partialOut)

    // Quando invece il filtro esplicito materia+periodo c'e', lo usa anche su pagina parziale.
    coEvery { ctx.matchPeriod(any()) } returns null
    val filteredOut = RegistroDatiTool().run(
      buildJsonObject {
        put("sezione", "grades"); put("anno", "2026-2027"); put("materia", "Fisica"); put("periodo", "1° Quadrimestre"); put("limite", 1)
      },
      ctx,
    )
    val filteredCard = requireNotNull(filteredOut.result?.card)
    assertEquals("Fisica", filteredCard.fields["subject"]!!.jsonPrimitive.content)
    assertEquals("1° Quadrimestre", filteredCard.fields["period"]!!.jsonPrimitive.content)

    assertNull(SchoolToolCards.average("Fisica", 10.5))
    assertNull(SchoolToolCards.average("   ", 7.0))
  }

  @Test fun agendaCardValidatesSingleDayAndOmitsWhenSpanningMultipleDays() = runTest {
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    val access = mockk<SchoolDataAccess>()
    every { ctx.schoolData } returns access
    every { ctx.schoolYear.observeSelectedSchoolYear() } returns flowOf(SchoolYearRef(2026, 2027))

    val singleDayRows = listOf(
      buildJsonObject {
        put("id", "a1"); put("date", "2026-11-18"); put("title", "Verifica di storia")
        put("category", "ASSESSMENT"); put("subject", "Storia"); put("time", "09:15")
      },
      buildJsonObject {
        put("id", "a2"); put("date", "2026-11-18"); put("title", "Esercizi pag. 42")
        put("category", "HOMEWORK"); put("subject", "Matematica")
      },
    )
    coEvery { access.read(any()) } returns SchoolDataPage(
      records = singleDayRows,
      total = 2,
      nextCursor = null,
      aggregate = buildJsonObject { put("count", 2) },
      account = "student-acc",
      student = "s1",
      year = "2026-2027",
      section = "agenda",
      syncedAt = 100L,
      observedAt = 200L,
      stale = false,
      refreshed = false,
      complete = true,
      authValid = true,
      from = "2026-11-18",
      to = "2026-11-18",
    )

    val out = RegistroDatiTool().run(
      buildJsonObject { put("sezione", "agenda"); put("anno", "2026-2027"); put("da", "2026-11-18"); put("a", "2026-11-18") },
      ctx,
    )
    val card = requireNotNull(out.result?.card)
    assertEquals("school", card.domain)
    assertEquals("agenda", card.view)
    assertNull(card.open)
    assertTrue(card.validate())
    assertEquals("2026-11-18", card.fields["date"]!!.jsonPrimitive.content)
    val items = card.fields["items"]!!.jsonArray
    assertEquals(2, items.size)
    assertEquals("test", items[0].jsonObject["kind"]!!.jsonPrimitive.content)
    assertEquals("09:15", items[0].jsonObject["time"]!!.jsonPrimitive.content)
    assertEquals("homework", items[1].jsonObject["kind"]!!.jsonPrimitive.content)

    val many = (1..15).map { i ->
      AgendaItem("id-$i", "Impegno $i", "", "2026-11-18", category = AgendaCategory.CUSTOM)
    }
    val capped = requireNotNull(SchoolToolCards.agenda(LocalDate.of(2026, 11, 18), many))
    assertTrue(capped.validate())
    assertEquals(12, capped.fields["items"]!!.jsonArray.size)
  }

  @Test fun timetableCardFromOrarioGiornoSortsByStartTimeAndRoundTrips() = runTest {
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    val date = LocalDate.of(2026, 11, 19)
    every { ctx.today } returns date
    every { ctx.lessons.observeLessons() } returns flowOf(emptyList<Lesson>())
    every { ctx.lessons.observeTimetableTemplate() } returns flowOf(TimetableTemplate())
    every { ctx.grades.observePeriods() } returns flowOf(emptyList())
    every { ctx.agenda.observeAgenda() } returns flowOf(emptyList())
    every { ctx.timetable.getScheduleForDate(date, any(), any()) } returns listOf(
      PredictiveTimetableUseCase.TimetableSlot(
        time = LocalTime.of(10, 5),
        durationMinutes = 60,
        subject = "Matematica",
        teacher = "Prof. Bianchi",
        room = "Lab 2",
        confidence = 0.9f,
        isPredicted = true,
      ),
      PredictiveTimetableUseCase.TimetableSlot(
        time = LocalTime.of(8, 10),
        durationMinutes = 60,
        subject = "Storia",
        teacher = "Prof. Rossi",
        room = "Aula 12",
        confidence = 1f,
        isPredicted = false,
      ),
    )

    val out = OrarioGiornoTool().run(buildJsonObject {}, ctx)
    val card = requireNotNull(out.result?.card)
    assertEquals("school", card.domain)
    assertEquals("timetable", card.view)
    assertNull(card.open)
    assertTrue(card.validate())
    val lessons = card.fields["lessons"]!!.jsonArray
    assertEquals(2, lessons.size)
    assertEquals("08:10", lessons[0].jsonObject["time"]!!.jsonPrimitive.content)
    assertEquals("Storia", lessons[0].jsonObject["subject"]!!.jsonPrimitive.content)
    assertFalse(lessons[0].jsonObject["planned"]!!.jsonPrimitive.boolean)
    assertEquals("10:05", lessons[1].jsonObject["time"]!!.jsonPrimitive.content)
    assertBridgeRoundTrip(out)
  }

  @Test fun comunicazioneToolIsPureLocalReadWithTruthfulPartialOrCompletedOutcome() = runTest {
    val withAttachment = Communication(
      id = "c-1",
      pubId = "pub-1",
      evtCode = "CF",
      title = "Assemblea di istituto",
      contentPreview = "Convocazione in aula magna",
      sender = "Dirigenza",
      date = "2026-11-15",
      read = false,
      attachments = listOf(RemoteAttachment("att-1", "circolare.pdf", "https://example.invalid/c.pdf", "application/pdf", portalOnly = false)),
    )
    val textOnly = withAttachment.copy(id = "c-2", attachments = emptyList())
    val emptyPreview = textOnly.copy(id = "c-3", contentPreview = "")
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    val commsRepo = mockk<CommunicationsRepository>(relaxed = true)
    every { ctx.communications } returns commsRepo
    every { commsRepo.observeCommunications() } returns flowOf(listOf(withAttachment, textOnly, emptyPreview))

    // 1. Con allegati non letti -> PARTIAL, card valida, ZERO chiamate di rete o markRead!
    val withAttOut = ComunicazioneTool().run(buildJsonObject { put("id", "c-1") }, ctx)
    assertEquals(ToolOutcome.PARTIAL, withAttOut.result?.outcome)
    assertNotNull(withAttOut.result?.card)
    assertBridgeRoundTrip(withAttOut)

    // 2. Anteprima locale vuota -> PARTIAL con card valida.
    val emptyOut = ComunicazioneTool().run(buildJsonObject { put("id", "c-3") }, ctx)
    assertEquals(ToolOutcome.PARTIAL, emptyOut.result?.outcome)
    assertNotNull(emptyOut.result?.card)

    // 3. Anche con testo locale presente e senza allegati -> PARTIAL (Room conserva solo anteprima
    //    troncata a 150 caratteri dal parser di rete, mai il corpo integrale garantito).
    val truncatedPreview = textOnly.copy(id = "c-2", contentPreview = "a".repeat(147) + "...")
    every { commsRepo.observeCommunications() } returns flowOf(listOf(withAttachment, truncatedPreview, emptyPreview))
    val previewOnlyOut = ComunicazioneTool().run(buildJsonObject { put("id", "c-2") }, ctx)
    assertEquals(ToolOutcome.PARTIAL, previewOnlyOut.result?.outcome)
    assertNotNull(previewOnlyOut.result?.card)
    assertBridgeRoundTrip(previewOnlyOut)

    // Invariante F8.123: nessuna chiamata a getCommunicationDetail (rete + markRead) ne' download allegati!
    coVerify(exactly = 0) { commsRepo.getCommunicationDetail(any(), any()) }
    coVerify(exactly = 0) { commsRepo.resolveAttachmentLocalPath(any()) }

    // Anche NotaDettaglioTool legge solo l'anteprima locale Room (troncata a 150 caratteri) -> PARTIAL, zero rete!
    val note = Note(
      id = "n-1",
      categoryCode = "NTTE",
      categoryLabel = "Nota disciplinare",
      title = "Ritardo",
      contentPreview = "n".repeat(147) + "...",
      author = "Prof. Rossi",
      date = "2026-11-16",
      read = false,
      severity = "warning",
    )
    every { commsRepo.observeNotes() } returns flowOf(listOf(note))
    val noteOut = NotaDettaglioTool().run(buildJsonObject { put("id", "n-1") }, ctx)
    assertEquals(ToolOutcome.PARTIAL, noteOut.result?.outcome)
    coVerify(exactly = 0) { commsRepo.getNoteDetail(any(), any()) }
  }

  @Test fun attachmentReaderGuardsByteLimitsAndBoundsRenderDimensions() {
    val tempFile = Files.createTempFile("oversized-test", ".pdf").toFile()
    try {
      tempFile.writeBytes(ByteArray(128))
      assertNotNull(AttachmentReader.readBoundedBytes(tempFile, 128))
      assertNull(AttachmentReader.readBoundedBytes(tempFile, 127))
    } finally {
      tempFile.delete()
    }

    // Pagina molto stretta e altissima (100 x 10000): deve rispettare sia lato lungo <= 1024 sia pixel totali <= 1M.
    val (wTall, hTall) = AttachmentReader.boundedRenderSize(100, 10_000)
    assertTrue(wTall in 1..AttachmentReader.MAX_RENDER_SIDE)
    assertTrue(hTall in 1..AttachmentReader.MAX_RENDER_SIDE)
    assertTrue(wTall.toLong() * hTall.toLong() <= AttachmentReader.MAX_RENDER_PIXELS.toLong())

    val (wWide, hWide) = AttachmentReader.boundedRenderSize(4_000, 3_000)
    assertEquals(AttachmentReader.MAX_RENDER_SIDE, wWide)
    assertTrue(hWide <= AttachmentReader.MAX_RENDER_SIDE)
    assertTrue(wWide.toLong() * hWide.toLong() <= AttachmentReader.MAX_RENDER_PIXELS.toLong())
  }

  private fun assertBridgeRoundTrip(output: ToolOutput) {
    val negotiated = buildJsonObject {
      put("protocol", 2)
      put("capabilities", JsonArray(listOf(JsonPrimitive("typed_results"))))
    }
    val bare = BridgeProtocol.resultResponse(output.text, false, emptyList())
    val wire = BridgeProtocol.withResult(bare, output, negotiated)
    val decoded = BridgeProtocol.resultOf(BridgeProtocol.parse(wire.toString())) as RemoteResult.Done
    assertEquals(output.result, decoded.result)
  }
}
