package dev.antigravity.classevivaexpressive.feature.assistant.aria

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W5-B · Chip brevi, contesti delle rotte Wave 4, recupero PampAI e righe di «Cosa vede Aria». */
class AriaContextualChipsTest {

  private val allRoutes = listOf(
    "home", "grades", "grade/g-1", "agenda", "agenda-detail/a-1", "communications", "notes",
    "lessons", "absences", "homework", "homework-detail/hw-1", "materials", "material-detail/m-1",
    "documents", "document-detail/d-1", "professors", "professor-detail/p-1", "meetings",
    "studentScore", "more", "subject/{subjectKey}", "analytics", null,
  )

  @Test fun everySuggestionIsAShortChipOfTwoToFourWords() {
    val contexts = allRoutes.map { AriaRouteContexts.forRoute(it) } +
      AriaRouteContexts.forRoute("communications", routeTab = "notes") +
      AriaRouteContexts.forRoute("communications", routeTab = "board")
    contexts.forEach { context ->
      assertTrue("${context.page.kind}: almeno due chip", context.suggestions.size >= 2)
      context.suggestions.forEach { chip ->
        val words = chip.trim().split(Regex("\\s+")).size
        assertTrue("«$chip» supera ${AriaRouteContexts.MaxSuggestionChars} caratteri", chip.length <= AriaRouteContexts.MaxSuggestionChars)
        assertTrue("«$chip» deve avere 2–4 parole (ne ha $words)", words in 2..4)
        assertFalse("«$chip»: l'assistente e' Aria, mai PampAI (F9.11)", chip.contains("PampAI"))
      }
    }
  }

  @Test fun homeAndSectionChipsMatchTheW5BCopy() {
    assertEquals(listOf("Riassumi oggi", "Prossime verifiche", "Cosa ho domani?"), AriaRouteContexts.forRoute("home").suggestions)
    assertEquals(listOf("Riassumi oggi", "Prossime verifiche", "Cosa ho domani?"), AriaRouteContexts.forRoute(null).suggestions)
    assertEquals(listOf("Media materie", "Quanto per il 7?", "Trend ultimi voti"), AriaRouteContexts.forRoute("grades").suggestions)
    assertEquals(listOf("Verifiche in arrivo", "Impegni settimana", "Aggiungi evento"), AriaRouteContexts.forRoute("agenda").suggestions)
    assertEquals(listOf("Riassumi non lette", "Cosa va firmato?", "Ultime note"), AriaRouteContexts.forRoute("communications").suggestions)
    assertEquals(listOf("Orario di domani", "Ultimi argomenti", "Cerca argomento"), AriaRouteContexts.forRoute("lessons").suggestions)
    assertEquals(listOf("Da giustificare", "Margine limite 25%", "Riepilogo anno"), AriaRouteContexts.forRoute("absences").suggestions)
    assertEquals(listOf("Compiti domani", "Piano di studio", "Compiti aperti"), AriaRouteContexts.forRoute("homework").suggestions)
    assertEquals(listOf("Prossimi colloqui", "Slot disponibili"), AriaRouteContexts.forRoute("meetings").suggestions)
    assertEquals(listOf("Statistiche docenti", "Docenti più severi"), AriaRouteContexts.forRoute("professors").suggestions)
  }

  @Test fun wave4SubjectAndAnalyticsRoutesHaveTheirOwnContext() {
    // La rotta reale della Scheda Materia e' il pattern NavHost `subject/{subjectKey}`.
    val subject = AriaRouteContexts.forRoute("subject/{subjectKey}", studentName = "Mario", schoolClass = "4F")
    assertEquals("subject", subject.page.kind)
    assertEquals("Scheda materia", subject.page.title)
    assertNull(subject.page.address)
    // Argomenti e note dei docenti: testo esterno -> domanda non fidata (F8.123).
    assertTrue(subject.untrusted)
    assertEquals(listOf("Preparami alla verifica", "Quanto per il target?", "Ultimi argomenti"), subject.suggestions)
    assertTrue(subject.page.lines.any { it.contains("Mario") && it.contains("4F") })
    assertEquals("subject", AriaRouteContexts.forRoute("subject/matematica").page.kind)

    val analytics = AriaRouteContexts.forRoute("analytics")
    assertEquals("analytics", analytics.page.kind)
    assertEquals("Andamento", analytics.page.title)
    assertNull(analytics.page.address)
    assertFalse(analytics.untrusted)
    assertEquals(listOf("Punti di forza", "Dove migliorare?", "Andamento anno"), analytics.suggestions)

    // Le rotte di prima restano dove erano (firma e comportamento compatibili).
    assertEquals("home", AriaRouteContexts.forRoute("unknown-route").page.kind)
    assertEquals("classevivaexpressive://open/grades", AriaRouteContexts.forRoute("grades?tab=x").page.address)
  }

  @Test fun recoveryCopyNamesPampaiOnceAndUsesShortVerbs() {
    assertEquals("Per usare Aria, installa PampAI", AriaRecoveryCopy.note(AiAssistEntry.ActionInstall, "PampAI non c'è"))
    assertEquals("Installa", AriaRecoveryCopy.actionLabel(AiAssistEntry.ActionInstall, AriaRecoveryCopy.InstallNote, "Installa PampAI"))

    assertEquals("Per usare Aria, aggiorna PampAI", AriaRecoveryCopy.note(AiAssistEntry.ActionUpdate, "PampAI va aggiornata"))
    assertEquals("Aggiorna", AriaRecoveryCopy.actionLabel(AiAssistEntry.ActionUpdate, AriaRecoveryCopy.UpdateNote, "Aggiorna PampAI"))
    // Una frase specifica dell'engine resta, il tasto si accorcia.
    val specific = "Per dettare con Aria, PampAI va aggiornata"
    assertEquals(specific, AriaRecoveryCopy.note(AiAssistEntry.ActionUpdate, specific))
    assertEquals("Aggiorna", AriaRecoveryCopy.actionLabel(AiAssistEntry.ActionUpdate, specific, "Aggiorna PampAI"))

    // Se la frase non nomina PampAI, lo nomina il tasto: altrimenti «Apri» non direbbe che cosa apre.
    val notReady = "Aria non è pronta: manca una chiave"
    assertEquals(notReady, AriaRecoveryCopy.note(AiAssistEntry.ActionOpen, notReady))
    assertEquals("Apri PampAI", AriaRecoveryCopy.actionLabel(AiAssistEntry.ActionOpen, notReady, "Apri PampAI"))
    assertEquals("Apri", AriaRecoveryCopy.actionLabel(AiAssistEntry.ActionOpen, "In PampAI hai detto no ai file", "Apri PampAI"))

    // Azioni che non riguardano PampAI (aggiornare quest'app) e nessuna azione restano dell'engine.
    assertEquals("Aggiorna l'app", AriaRecoveryCopy.actionLabel("update_app", "Per leggere i file con Aria, quest'app va aggiornata", "Aggiorna l'app"))
    assertNull(AriaRecoveryCopy.actionLabel(null, "Aria non è autorizzata per quest'app", null))

    listOf(AriaRecoveryCopy.InstallNote, AriaRecoveryCopy.UpdateNote).forEach { note ->
      assertEquals("«$note»: PampAI una volta sola", 1, Regex("PampAI").findAll(note).count())
    }
  }

  @Test fun attachmentChipIsCompactAndReadable() {
    val pdf = file(name = "Verifica storia.pdf", mime = "application/pdf", size = 1_887_437L, pages = 3)
    assertEquals("Verifica storia.pdf · 3 pag. · 1,8 MB", ariaAttachmentChipLabel(pdf))
    assertEquals("foto.jpg · 300 KB", ariaAttachmentChipLabel(file("foto.jpg", "image/jpeg", 300L * 1024L)))
    assertEquals("appunti.txt", ariaAttachmentChipLabel(file("appunti.txt", "text/plain", null)))
    assertEquals("uno.pdf · 1 pag. · 512 B", ariaAttachmentChipLabel(file("uno.pdf", "application/pdf", 512L, pages = 1)))
    assertEquals("2 MB", ariaFileWeight(2L * 1024L * 1024L))
  }

  @Test fun fileFactsWithoutPampaiPlanPromiseOnlyWhatIsKnown() {
    val pdf = ariaFileFacts(file("a.pdf", "application/pdf", 2048L, pages = 12), status = null)
    assertEquals("a.pdf", pdf.name)
    assertEquals(2048L, pdf.sizeBytes)
    assertTrue(pdf.pdf)
    assertFalse(pdf.photo)
    // Senza piano di PampAI un PDF non viene promesso «così com'è».
    assertFalse(pdf.original)
    assertNull(pdf.pages)
    assertNull(pdf.cost)

    val photo = ariaFileFacts(file("b.png", "image/png", 10L), status = null)
    assertTrue(photo.photo)
    assertTrue(photo.original)
    assertFalse(ariaFileFacts(file("b.png", "image/png", 10L).copy(forceTextOnly = true), status = null).original)
  }

  @Test fun pageTransparencyIsASingleShortLineWithoutTechnicalCounts() {
    val lines = listOf(
      ariaPageTransparencyLine(included = true, consentDenied = false, untrusted = false),
      ariaPageTransparencyLine(included = true, consentDenied = false, untrusted = true),
      ariaPageTransparencyLine(included = false, consentDenied = false, untrusted = false),
      ariaPageTransparencyLine(included = false, consentDenied = true, untrusted = true),
    )
    lines.forEach { line ->
      assertFalse("«$line» non deve contare caratteri", line.contains("caratteri"))
      assertFalse("«$line» e' una riga sola", line.contains('\n'))
    }
    assertEquals("Aria riceve solo la domanda.", lines[2])
    assertTrue(lines[1].contains("non esegue azioni"))
    assertTrue(lines[3].contains("bloccata in PampAI"))
  }

  private fun file(name: String, mime: String, size: Long?, pages: Int? = null) = AriaAttachedFile(
    name = name,
    mimeType = mime,
    sizeBytes = size,
    identity = "id:$name",
    revision = "r:$name",
    openSource = { AiAssistFileSource.bytes(byteArrayOf(1)) },
    pageCount = pages,
  )
}
