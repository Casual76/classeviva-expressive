package dev.antigravity.classevivaexpressive.viewer

import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerPresentationTest {

  @Test fun readableTitleCleansTechnicalSchoolFileNames() {
    assertEquals("2026 CIRC 142 assemblea istituto", readableViewerTitle("2026_CIRC_142_assemblea_istituto.pdf"))
    // Doppia estensione: anche la seconda, se e' nota.
    assertEquals("Verbale", readableViewerTitle("verbale.pdf.pdf"))
    assertEquals("Pagella primo quadrimestre", readableViewerTitle("pagella_primo_quadrimestre.pdf.p7m"))
    // Un codice opaco in testa (hash lungo o UUID) se ne va; un anno o un protocollo restano.
    assertEquals("Programma svolto", readableViewerTitle("3f2a9c1b7d4e8f60a1b2_programma-svolto.docx"))
    assertEquals(
      "Uscita didattica",
      readableViewerTitle("a1b2c3d4-e5f6-7890-abcd-ef1234567890_uscita_didattica.pdf"),
    )
    // Un nome «a slug» perde i trattini, tranne quelli di una data.
    assertEquals("Orario 2026-01-15", readableViewerTitle("orario-2026-01-15.xlsx"))
    assertEquals("Documento finale", readableViewerTitle("Documento%20finale.pdf"))
    assertEquals("Foto lavagna", readableViewerTitle("foto+lavagna.jpg"))
  }

  @Test fun readableTitleLeavesHumanNamesAloneAndNeverReturnsBlank() {
    // Un nome gia' scritto per le persone resta com'e' (trattini e punti compresi), senza estensione.
    assertEquals("Circolare n. 12 - uscita anticipata", readableViewerTitle("Circolare n. 12 - uscita anticipata.pdf"))
    assertEquals("Pagella", readableViewerTitle("Pagella.pdf"))
    assertEquals("Senza estensione", readableViewerTitle("senza_estensione"))
    // Niente di leggibile: torna il nome originale.
    assertEquals("___.pdf", readableViewerTitle("___.pdf"))
    assertEquals("", readableViewerTitle(""))
  }

  @Test fun viewerTitleFileNameKeepsTheExtensionForTheEngineToStrip() {
    assertEquals("2026 CIRC 142 assemblea istituto.pdf", viewerTitleFileName("2026_CIRC_142_assemblea_istituto.pdf"))
    assertEquals("Pagella.pdf", viewerTitleFileName("Pagella.pdf"))
    assertEquals("Verbale.pdf", viewerTitleFileName("verbale.pdf.pdf"))
    assertEquals("Senza estensione", viewerTitleFileName("senza_estensione"))
    assertEquals("pdf", viewerFileExtension("a.pdf"))
    assertNull(viewerFileExtension("Circolare n. 12"))
    assertNull(viewerFileExtension(".nascosto"))
  }

  @Test fun readableInfoShowsTheCleanTitleButKeepsTheOriginalNameInTheDetails() {
    val original = "2026_CIRC_142_assemblea_istituto.pdf"
    val info = FluidViewerInfo(FluidFileInfo(name = original, mimeType = "application/pdf"))
    val readable = withReadableViewerTitle(info)

    assertEquals("2026 CIRC 142 assemblea istituto.pdf", readable.file.name)
    // Il titolo del pannello e il tipo restano quelli del file vero.
    assertEquals(original, readable.title)
    assertEquals(info.file.kind, readable.file.kind)
    assertEquals("application/pdf", readable.file.mimeType)
    val section = readable.sections.last()
    assertEquals(ViewerOriginalFileSectionTitle, section.title)
    assertEquals(ViewerOriginalFileRowLabel, section.rows.single().label)
    assertEquals(original, section.rows.single().value)

    // Un nome gia' leggibile non cambia niente.
    val plain = FluidViewerInfo(FluidFileInfo(name = "Pagella.pdf", mimeType = "application/pdf"))
    assertSame(plain, withReadableViewerTitle(plain))
  }

  @Test fun ariaSuggestionsFollowTheFileType() {
    val image = listOf("Trascrivi testo", "Spiega immagine", "Date o formule")
    val reportCard = listOf("Analizza i voti", "Dove migliorare?", "Punti di forza")
    val sheet = listOf("Spiega tabella", "Totali e medie", "Punti chiave")
    val document = listOf("Riassumi in 3 punti", "Date e scadenze", "Cosa devo fare?")

    assertEquals(image, viewerAriaSuggestions("foto_lavagna.jpg", "comm:1", FluidFileKind.Image))
    // Prima che il visore apra il file, l'estensione basta.
    assertEquals(image, viewerAriaSuggestions("scansione.heic", null, null))

    assertEquals(reportCard, viewerAriaSuggestions("documento.pdf", "document:42", FluidFileKind.Pdf))
    assertEquals(reportCard, viewerAriaSuggestions("Scheda_valutazione.pdf", "comm:3", FluidFileKind.Pdf))
    assertEquals(reportCard, viewerAriaSuggestions("ESITO_scrutinio.pdf", null, FluidFileKind.Pdf))
    // Una pagella fotografata parla comunque di voti.
    assertEquals(reportCard, viewerAriaSuggestions("pagella.jpg", null, FluidFileKind.Image))

    assertEquals(sheet, viewerAriaSuggestions("voti_classe.xlsx", "material:1", FluidFileKind.Spreadsheet))
    assertEquals(sheet, viewerAriaSuggestions("dati.csv", null, null))
    assertEquals(sheet, viewerAriaSuggestions("orario.ods", null, FluidFileKind.Other))

    assertEquals(document, viewerAriaSuggestions("2026_CIRC_142_assemblea_istituto.pdf", "comm:9", FluidFileKind.Pdf))
    assertEquals(document, viewerAriaSuggestions("relazione.docx", "homework:1:a", FluidFileKind.Document))
    assertEquals(document, viewerAriaSuggestions("slide_storia.pptx", null, FluidFileKind.Presentation))
  }

  @Test fun everyAriaSuggestionIsAShortChip() {
    for (category in ViewerAriaFileCategory.entries) {
      val suggestions = viewerAriaSuggestions(category)
      assertEquals(category.name, 3, suggestions.size)
      assertEquals(category.name, 3, suggestions.distinct().size)
      for (chip in suggestions) {
        val words = chip.trim().split(Regex("\\s+")).size
        assertTrue("«$chip» ha $words parole", words in 2..4)
      }
    }
  }

  @Test fun switchingAttachmentChangesSuggestionsAndContext() {
    // Il visore multi-file: scorrendo da una circolare a una foto, spunti e righe seguono il file attivo.
    val files = listOf(
      Triple("2026_CIRC_142_assemblea_istituto.pdf", "comm:1", FluidFileKind.Pdf),
      Triple("lavagna.jpg", "comm:1:b", FluidFileKind.Image),
    )
    val first = viewerAriaSuggestions(files[0].first, files[0].second, files[0].third)
    val second = viewerAriaSuggestions(files[1].first, files[1].second, files[1].third)
    assertNotEquals(first, second)

    assertEquals(
      listOf(
        "Nome file: 2026_CIRC_142_assemblea_istituto.pdf",
        "Tipo: PDF",
        "Pagine: 3",
        "Allegato 1 di 2",
      ),
      viewerAriaContextLines(files[0].first, files[0].third, pageCount = 3, position = 0, total = files.size),
    )
    assertEquals(
      listOf("Nome file: lavagna.jpg", "Tipo: Immagine (JPG)", "Allegato 2 di 2"),
      viewerAriaContextLines(files[1].first, files[1].third, pageCount = null, position = 1, total = files.size),
    )
  }

  @Test fun contextLinesForASingleFileSkipUnknownPagesAndPosition() {
    assertEquals(
      listOf("Nome file: voti.xlsx", "Tipo: Foglio di calcolo (XLSX)"),
      viewerAriaContextLines("voti.xlsx", FluidFileKind.Spreadsheet, pageCount = 0),
    )
    assertEquals(
      listOf("Nome file: allegato", "Tipo: File"),
      viewerAriaContextLines("allegato", null, pageCount = null),
    )
  }
}
