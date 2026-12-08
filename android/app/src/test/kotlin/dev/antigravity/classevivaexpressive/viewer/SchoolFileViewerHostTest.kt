package dev.antigravity.classevivaexpressive.viewer

import android.net.Uri
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import dev.antigravity.classevivaexpressive.ClassevivaExpressiveApp
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerFile
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerRequest
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerRequestSaver
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaTextExtractionResult
import dev.antigravity.classevivaexpressive.feature.assistant.aria.sniffPhotoMimeFromStream
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileSource
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagePassword
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPosition
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerResumeSlot
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerPreset
import dev.antigravity.fluidengine.viewer.FluidViewerType
import dev.antigravity.fluidengine.viewer.office.FluidOfficeLicensesItalian
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfLicensesItalian
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolFileViewerHostTest {

  private class FakePdfPageSource(
    private val pages: List<String>,
    override val locked: Boolean = false,
  ) : FluidPageSource, FluidPageText, FluidPagePassword {
    override val count: Int get() = pages.size
    override suspend fun size(index: Int): IntSize = IntSize(600, 800)
    override suspend fun render(index: Int, target: IntSize): ImageBitmap = error("unused in unit test")
    override suspend fun unlock(password: String): Boolean = !locked
    override suspend fun pageText(index: Int): FluidPageTextLayout {
      val text = pages[index]
      return FluidPageTextLayout(text, FloatArray(text.length * 4))
    }
  }

  private fun minimalDocxBytes(paragraphText: String): ByteArray {
    val xml = """
      <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
        <w:body>
          <w:p><w:r><w:t>$paragraphText</w:t></w:r></w:p>
        </w:body>
      </w:document>
    """.trimIndent()
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
      zip.putNextEntry(ZipEntry("word/document.xml"))
      zip.write(xml.toByteArray(Charsets.UTF_8))
      zip.closeEntry()
    }
    return out.toByteArray()
  }

  @Test fun applicationHasZeroEagerInjectFieldsForIsolatedPdfProcessSafety() {
    // `@HiltAndroidApp` esegue `hiltInternalInject()` dentro `super.onCreate()` PRIMA che
    // `FluidPdfIsolation.isIsolatedProcess()` possa fermare l'avvio nel processo isolato `:fluid_pdf`.
    val injectedFields = ClassevivaExpressiveApp::class.java.declaredFields.filter { field ->
      field.isAnnotationPresent(Inject::class.java)
    }
    assertTrue(
      "ClassevivaExpressiveApp non deve avere campi @Inject (trovati: ${injectedFields.map { it.name }})",
      injectedFields.isEmpty(),
    )
  }

  @Test fun isolatedProcessReturnsEarlyFromOnCreateWithoutTouchingStartupEntryPoint() {
    var mainProcessStarted = false
    val isolatedApp = object : ClassevivaExpressiveApp() {
      override fun isIsolatedProcess(): Boolean = true
    }
    assertFalse(isolatedApp.initializeMainProcessIfNeeded { mainProcessStarted = true })
    assertFalse(mainProcessStarted)

    val mainApp = object : ClassevivaExpressiveApp() {
      override fun isIsolatedProcess(): Boolean = false
    }
    assertTrue(mainApp.initializeMainProcessIfNeeded { mainProcessStarted = true })
    assertTrue(mainProcessStarted)
  }

  @Test fun viewerItalianLicensesIncludePdfiumAndOfficeAttributions() {
    assertTrue(FluidPdfLicensesItalian.isNotEmpty())
    assertTrue(FluidOfficeLicensesItalian.isNotEmpty())
    val combined = (FluidPdfLicensesItalian + FluidOfficeLicensesItalian).distinctBy { it.name to it.licence }
    assertTrue(combined.any { it.name.contains("PDFium", ignoreCase = true) })
    assertTrue(combined.size >= FluidPdfLicensesItalian.size + FluidOfficeLicensesItalian.size - 1)
  }

  @Test fun resolveViewerEffectiveMimeOverridesGenericOctetStreamForOfficeDataAndPdf() {
    val docxType = FluidViewerType(
      preset = FluidViewerPreset.Pages,
      kind = FluidFileKind.Document,
      mimeType = null,
      language = null,
      family = "office",
      familyType = "docx",
    )
    val csvType = FluidViewerType(
      preset = FluidViewerPreset.Grid,
      kind = FluidFileKind.Spreadsheet,
      mimeType = null,
      language = null,
      family = "data",
      familyType = "csv",
    )
    val pdfType = FluidViewerType(
      preset = FluidViewerPreset.Pages,
      kind = FluidFileKind.Pdf,
      mimeType = null,
      language = null,
      family = "pdf",
      familyType = "pdf",
    )

    assertEquals(
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      resolveViewerEffectiveMime("application/octet-stream", null, "application/octet-stream", "relazione.docx"),
    )
    assertEquals(
      "text/csv",
      resolveViewerEffectiveMime("application/octet-stream", null, null, "voti.csv"),
    )
    assertEquals(
      "text/markdown",
      resolveViewerEffectiveMime("application/octet-stream", null, null, "appunti.md"),
    )
    assertEquals(
      "application/rtf",
      resolveViewerEffectiveMime("binary/octet-stream", null, null, "circolare.rtf"),
    )
    assertEquals(
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      resolveViewerEffectiveMime("application/octet-stream", docxType, null, "allegato_senza_estensione"),
    )
    assertEquals(
      "text/csv",
      resolveViewerEffectiveMime("application/octet-stream", csvType, null, "dati_senza_estensione"),
    )
    assertEquals(
      "application/pdf",
      resolveViewerEffectiveMime("application/octet-stream", pdfType, null, "documento"),
    )
    assertEquals(
      "text/markdown",
      resolveViewerEffectiveMime("Text/Markdown; charset=UTF-8", null, null, "file"),
    )
    assertEquals(
      "application/pdf",
      resolveViewerEffectiveMime("application/x-pdf", null, null, "circolare.pdf"),
    )
    assertEquals(
      "application/pdf",
      resolveViewerEffectiveMime("text/x-pdf", null, null, "circolare"),
    )
    assertEquals(
      "text/markdown",
      resolveViewerEffectiveMime("text/x-markdown", null, null, "appunti"),
    )
    assertEquals(
      "text/csv",
      resolveViewerEffectiveMime("application/csv", null, null, "dati"),
    )
    assertEquals(
      "application/rtf",
      resolveViewerEffectiveMime("text/rtf", null, null, "lettera"),
    )
    // MIME dichiarato in conflitto con il tipo realmente rilevato dal visore (es. .pdf o .jpg serviti come text/plain).
    assertEquals(
      "application/pdf",
      resolveViewerEffectiveMime("text/plain", pdfType, "text/plain", "manuale.pdf"),
    )
    assertEquals(
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      resolveViewerEffectiveMime("text/plain", docxType, "text/plain", "relazione.docx"),
    )
    val jpegAsTextType = FluidViewerType(
      preset = FluidViewerPreset.Image,
      kind = FluidFileKind.Image,
      mimeType = "text/plain",
      language = null,
    )
    assertEquals(
      "image/jpeg",
      resolveViewerEffectiveMime("text/plain", jpegAsTextType, "text/plain", "foto.jpg"),
    )
    // Conflitto dentro la stessa famiglia (es. `.jpg` dichiarato `image/png` ma provider/estensione JPEG).
    val jpegDeclaredAsPng = FluidViewerType(
      preset = FluidViewerPreset.Image,
      kind = FluidFileKind.Image,
      mimeType = "image/png",
      language = null,
    )
    assertEquals(
      "image/jpeg",
      resolveViewerEffectiveMime("image/png", jpegDeclaredAsPng, "image/jpeg", "foto.jpg"),
    )
    assertEquals(
      "image/jpeg",
      resolveViewerEffectiveMime("image/png", jpegDeclaredAsPng, "image/jpeg", "foto_senza_estensione"),
    )
    assertEquals(
      "application/octet-stream",
      resolveViewerEffectiveMime("text/plain", jpegAsTextType, "text/plain", "foto_senza_estensione"),
    )
    val apkAsTextType = FluidViewerType(
      preset = FluidViewerPreset.Unknown,
      kind = FluidFileKind.Executable,
      mimeType = "text/plain",
      language = null,
    )
    assertEquals(
      "application/octet-stream",
      resolveViewerEffectiveMime("text/plain", apkAsTextType, "text/plain", "app.apk"),
    )
  }

  @Test fun wrapResumeProviderWithGuardBlocksOldStudentEvenAfterNewStudentLogsIn() {
    var savedCount = 0
    val underlying = object : FluidViewerResumeSlot {
      override val position: FluidViewerPosition? = null
      override val stale: FluidViewerPosition? = null
      override fun save(position: FluidViewerPosition) {
        savedCount++
      }
      override fun dismissStale() = Unit
    }
    var liveStudentId: String? = "student-A"
    val guardedForA = wrapResumeProviderWithGuard(
      delegate = { underlying },
      allowWrites = { liveStudentId == "student-A" },
    )
    val slotA = requireNotNull(guardedForA(0))
    slotA.save(FluidViewerPosition(page = 3))
    assertEquals(1, savedCount)

    // Cambio studente verso B (anche dopo l'aggiornamento di `lastViewerStudentId`): il vecchio slot di A
    // rimane permanentemente bloccato quando il foglio completa il proprio `onDispose`.
    liveStudentId = "student-B"
    slotA.save(FluidViewerPosition(page = 4))
    assertEquals(1, savedCount)

    // Logout: bloccato.
    liveStudentId = null
    slotA.save(FluidViewerPosition(page = 5))
    assertEquals(1, savedCount)
  }

  @Test fun shouldPreserveViewerAriaOnDisposePreservesOnlyConfigurationChanges() {
    assertTrue(shouldPreserveViewerAriaOnDispose(isChangingConfigurations = true))
    assertFalse(shouldPreserveViewerAriaOnDispose(isChangingConfigurations = false))
  }

  @Test fun schoolViewerRequestSaverRoundTripsFilesAndCoercesIndex() {
    mockkStatic(Uri::class)
    try {
      val uriA = mockk<Uri>()
      val uriB = mockk<Uri>()
      every { uriA.toString() } returns "content://dev.antigravity.classevivaexpressive.fileprovider/cache/a.pdf"
      every { uriB.toString() } returns "content://dev.antigravity.classevivaexpressive.fileprovider/cache/b.docx"
      every { Uri.parse("content://dev.antigravity.classevivaexpressive.fileprovider/cache/a.pdf") } returns uriA
      every { Uri.parse("content://dev.antigravity.classevivaexpressive.fileprovider/cache/b.docx") } returns uriB

      val scope = SaverScope { true }
      val request = SchoolViewerRequest(
        files = listOf(
          SchoolViewerFile(uriA, "a.pdf", "application/pdf", 1024L, "comm:1", "rev1"),
          SchoolViewerFile(uriB, "b.docx", "application/octet-stream", 2048L, "mat:2", "rev2"),
        ),
        initialIndex = 1,
      )
      val saved = with(SchoolViewerRequestSaver) { scope.save(request) }
      assertNotNull(saved)
      val restored = SchoolViewerRequestSaver.restore(saved!!)
      assertNotNull(restored)
      assertEquals(1, restored!!.initialIndex)
      assertEquals(2, restored.files.size)
      assertEquals("a.pdf", restored.files[0].name)
      assertEquals("comm:1", restored.files[0].identity)
      assertEquals("b.docx", restored.files[1].name)
      assertEquals(2048L, restored.files[1].sizeBytes)

      val nullSaved = with(SchoolViewerRequestSaver) { scope.save(null) }
      assertNull(SchoolViewerRequestSaver.restore(nullSaved!!))
    } finally {
      unmockkStatic(Uri::class)
    }
  }

  @Test fun extractsDocxRtfMarkdownAndCsvThroughOfficialEngineExtractors() = runTest {
    val docx = minimalDocxBytes("Verifica di fisica giovedì ore 9:00")
    val docxResult = extractViewerFileTextForAria(
      appContext = null,
      stagedFile = null,
      fileName = "verifica.docx",
      mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      openDocument = null,
      openRawSource = { AiAssistFileSource.bytes(docx) },
      maxChars = 10_000,
      maxUtf8Bytes = 100_000L,
      pages = null,
    )
    assertTrue(docxResult is AriaTextExtractionResult.Ready)
    val docxText = (docxResult as AriaTextExtractionResult.Ready).source.open().use { it.readBytes().decodeToString() }
    assertTrue(docxText.contains("Verifica di fisica"))

    val rtf = "{\\rtf1\\ansi Circolare assemblea studentesca}".toByteArray(Charsets.ISO_8859_1)
    val rtfResult = extractViewerFileTextForAria(
      appContext = null,
      stagedFile = null,
      fileName = "circolare.rtf",
      mimeType = "application/rtf",
      openDocument = null,
      openRawSource = { AiAssistFileSource.bytes(rtf) },
      maxChars = 10_000,
      maxUtf8Bytes = 100_000L,
      pages = null,
    )
    assertTrue(rtfResult is AriaTextExtractionResult.Ready)
    val rtfText = (rtfResult as AriaTextExtractionResult.Ready).source.open().use { it.readBytes().decodeToString() }
    assertTrue(rtfText.contains("assemblea studentesca"))

    val md = "# Programma di storia\n\nRivoluzione industriale".toByteArray(Charsets.UTF_8)
    val mdResult = extractViewerFileTextForAria(
      appContext = null,
      stagedFile = null,
      fileName = "appunti.md",
      mimeType = "text/markdown",
      openDocument = null,
      openRawSource = { AiAssistFileSource.bytes(md) },
      maxChars = 10_000,
      maxUtf8Bytes = 100_000L,
      pages = null,
    )
    assertTrue(mdResult is AriaTextExtractionResult.Ready)
    val mdText = (mdResult as AriaTextExtractionResult.Ready).source.open().use { it.readBytes().decodeToString() }
    assertTrue(mdText.contains("Rivoluzione industriale"))
  }

  @Test fun extractsOpenUnlockedPdfRespectingPageRangeAndBlocksLockedOrBlankPdf() = runTest {
    val unlockedDoc = mockk<FluidViewerDocument>()
    every { unlockedDoc.content } returns FluidViewerContent.Pages(
      FakePdfPageSource(
        pages = listOf("Copertina", "Capitolo 2: Termodinamica", "Capitolo 3: Elettromagnetismo"),
        locked = false,
      ),
    )

    val result = extractViewerFileTextForAria(
      appContext = null,
      stagedFile = null,
      fileName = "dispensa.pdf",
      mimeType = "application/pdf",
      useOpenDocumentForPdf = true,
      openDocument = unlockedDoc,
      openRawSource = { null },
      maxChars = 10_000,
      maxUtf8Bytes = 100_000L,
      pages = AiAssistPageRange(from = 2, to = 2),
    )
    assertTrue(result is AriaTextExtractionResult.Ready)
    val extracted = (result as AriaTextExtractionResult.Ready).source.open().use { it.readBytes().decodeToString() }
    assertTrue(extracted.contains("[Pagina 2]"))
    assertTrue(extracted.contains("Termodinamica"))
    assertFalse(extracted.contains("Copertina"))
    assertFalse(extracted.contains("Elettromagnetismo"))

    val lockedDoc = mockk<FluidViewerDocument>()
    every { lockedDoc.content } returns FluidViewerContent.Pages(
      FakePdfPageSource(pages = listOf("Segreto"), locked = true),
    )
    val lockedResult = extractViewerFileTextForAria(
      appContext = null,
      stagedFile = null,
      fileName = "pagella.pdf",
      mimeType = "application/pdf",
      useOpenDocumentForPdf = true,
      openDocument = lockedDoc,
      openRawSource = { null },
      maxChars = 10_000,
      maxUtf8Bytes = 100_000L,
      pages = null,
    )
    assertEquals(AriaTextExtractionResult.Damaged, lockedResult)

    val blankScanDoc = mockk<FluidViewerDocument>()
    every { blankScanDoc.content } returns FluidViewerContent.Pages(
      FakePdfPageSource(pages = listOf("   ", ""), locked = false),
    )
    val scanResult = extractViewerFileTextForAria(
      appContext = null,
      stagedFile = null,
      fileName = "scansione.pdf",
      mimeType = "application/pdf",
      useOpenDocumentForPdf = true,
      openDocument = blankScanDoc,
      openRawSource = { null },
      maxChars = 10_000,
      maxUtf8Bytes = 100_000L,
      pages = null,
    )
    assertEquals(AriaTextExtractionResult.NoText, scanResult)
  }

  @Test fun unsupportedAndDamagedFilesMapToExplicitExtractionFailures() = runTest {
    val unsupported = extractViewerFileTextForAria(
      appContext = null,
      stagedFile = null,
      fileName = "archivio.bin",
      mimeType = "application/octet-stream",
      openDocument = null,
      openRawSource = { AiAssistFileSource.bytes(byteArrayOf(0, 1, 2, 3)) },
      maxChars = 10_000,
      maxUtf8Bytes = 100_000L,
      pages = null,
    )
    assertEquals(AriaTextExtractionResult.Unsupported, unsupported)

    val damagedDocx = extractViewerFileTextForAria(
      appContext = null,
      stagedFile = null,
      fileName = "rotto.docx",
      mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      openDocument = null,
      openRawSource = { AiAssistFileSource.bytes("non e' uno zip".toByteArray()) },
      maxChars = 10_000,
      maxUtf8Bytes = 100_000L,
      pages = null,
    )
    assertEquals(AriaTextExtractionResult.Damaged, damagedDocx)
  }

  @Test fun trimUtf8CodePointSafeNeverSplitsMultibyteOrSurrogatePairs() {
    // 'a' (1B) + 'è' (2B) + '€' (3B) + '🎓' (4B, surrogate pair UTF-16) = 10 byte totali
    val sample = "aè€🎓"
    assertEquals(10, sample.toByteArray(Charsets.UTF_8).size)
    assertArrayEquals("".toByteArray(Charsets.UTF_8), trimUtf8CodePointSafe(sample, 0))
    assertArrayEquals("a".toByteArray(Charsets.UTF_8), trimUtf8CodePointSafe(sample, 1))
    assertArrayEquals("a".toByteArray(Charsets.UTF_8), trimUtf8CodePointSafe(sample, 2))
    assertArrayEquals("aè".toByteArray(Charsets.UTF_8), trimUtf8CodePointSafe(sample, 3))
    assertArrayEquals("aè".toByteArray(Charsets.UTF_8), trimUtf8CodePointSafe(sample, 5))
    assertArrayEquals("aè€".toByteArray(Charsets.UTF_8), trimUtf8CodePointSafe(sample, 6))
    assertArrayEquals("aè€".toByteArray(Charsets.UTF_8), trimUtf8CodePointSafe(sample, 9))
    assertArrayEquals(sample.toByteArray(Charsets.UTF_8), trimUtf8CodePointSafe(sample, 10))
    assertArrayEquals(sample.toByteArray(Charsets.UTF_8), trimUtf8CodePointSafe(sample, 999))
  }

  @Test fun guessMimeFromFileNameCoversSchoolDocumentFormats() {
    assertEquals("application/pdf", guessMimeFromFileName("circolare.PDF"))
    assertEquals(
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      guessMimeFromFileName("relazione.docx"),
    )
    assertEquals(
      "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
      guessMimeFromFileName("orario.xlsx"),
    )
    assertEquals("text/markdown", guessMimeFromFileName("note.md"))
    assertEquals("text/csv", guessMimeFromFileName("voti.csv"))
    assertEquals("application/epub+zip", guessMimeFromFileName("libro.epub"))
    assertEquals("application/octet-stream", guessMimeFromFileName("senza_estensione"))
  }

  @Test fun sniffedPngSavedAsGifResolvesToPngBeforeAttachFileAndNeverOverridesExecutables() {
    val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00)
    val gifHeader = "GIF89a0123456789".toByteArray(Charsets.US_ASCII)

    val sniffedPng = sniffPhotoMimeFromStream { ByteArrayInputStream(pngHeader) }
    val sniffedGif = sniffPhotoMimeFromStream { ByteArrayInputStream(gifHeader) }
    assertEquals("image/png", sniffedPng)
    assertNull(sniffedGif)

    val imageType = FluidViewerType(
      preset = FluidViewerPreset.Image,
      kind = FluidFileKind.Image,
      mimeType = "image/gif",
      language = null,
      family = null,
      familyType = null,
    )
    assertEquals(
      "image/png",
      resolveViewerEffectiveMime(
        declaredMime = "image/gif",
        detectedType = imageType,
        providerMime = "image/gif",
        fileName = "foto.gif",
        sniffedPhotoMime = sniffedPng,
      ),
    )
    assertEquals(
      "image/gif",
      resolveViewerEffectiveMime(
        declaredMime = "image/gif",
        detectedType = imageType,
        providerMime = "image/gif",
        fileName = "animazione.gif",
        sniffedPhotoMime = sniffedGif,
      ),
    )

    val executableType = FluidViewerType(
      preset = FluidViewerPreset.Unknown,
      kind = FluidFileKind.Executable,
      mimeType = "application/vnd.android.package-archive",
      language = null,
    )
    assertEquals(
      "application/octet-stream",
      resolveViewerEffectiveMime(
        declaredMime = "image/png",
        detectedType = executableType,
        providerMime = "image/png",
        fileName = "app.apk",
        sniffedPhotoMime = sniffedPng,
      ),
    )
  }
}
