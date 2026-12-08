package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.Schoolbook
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolbookCourse
import dev.antigravity.fluidengine.ui.theme.FluidTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolbookAndDocumentsLogicTest {

  @Test
  fun summaryAddsUpOnlyBooksStillToBuyOncePerIsbn() {
    val shared = book("1", isbn = "978-1", price = 24.90, toBuy = true)
    val courses = listOf(
      SchoolbookCourse(id = "a", title = "Matematica", books = listOf(shared, book("2", isbn = "978-2", price = 30.0, toBuy = true))),
      SchoolbookCourse(id = "b", title = "Fisica", books = listOf(shared.copy(id = "1-bis"), book("3", isbn = "978-3", price = 19.4, toBuy = true, owned = true))),
      SchoolbookCourse(id = "c", title = "Storia", books = listOf(book("4", isbn = "978-4", price = 15.0))),
    )

    val summary = schoolbookSummary(courses)

    assertEquals(4, summary.total)
    assertEquals(2, summary.toBuy)
    assertEquals(54.90, summary.toBuyTotal!!, 0.001)
    assertEquals(0, summary.toBuyWithoutPrice)
    assertEquals("2 da acquistare · € 54,90", summary.label())
  }

  @Test
  fun summarySaysAtLeastWhenSomePricesAreMissing() {
    val summary = schoolbookSummary(
      listOf(SchoolbookCourse("a", "Corso", listOf(book("1", price = 1234.5, toBuy = true), book("2", isbn = "x2", price = null, toBuy = true)))),
    )
    assertEquals("2 da acquistare · almeno € 1.234,50", summary.label())

    val noPrices = schoolbookSummary(listOf(SchoolbookCourse("a", "Corso", listOf(book("1", price = null, toBuy = true)))))
    assertNull(noPrices.toBuyTotal)
    assertEquals("1 da acquistare", noPrices.label())

    assertEquals("Niente da acquistare", schoolbookSummary(emptyList()).label())
  }

  @Test
  fun badgesSayOnlyUsefulThingsAndNeverInfo() {
    assertEquals(listOf("Da acquistare"), book("1", toBuy = true).badges().map { it.label })
    assertEquals(listOf("Posseduto"), book("1", toBuy = true, owned = true).badges().map { it.label })
    assertEquals(
      listOf("Nuova adozione", "Consigliato"),
      book("1").copy(newAdoption = true, recommended = true).badges().map { it.label },
    )
    assertTrue(book("1").badges().isEmpty())
    assertEquals(FluidTone.Warning, book("1", toBuy = true).badges().single().tone)
    assertTrue(
      listOf(book("1"), book("2", toBuy = true), book("3", owned = true)).flatMap { it.badges() }.none { it.label.equals("INFO", true) },
    )
  }

  @Test
  fun bylineAndShareTextCarryWhatYouNeedToBuyIt() {
    val book = Schoolbook(
      id = "1", isbn = "9788808123456", title = "Matematica.blu", volume = "2", author = "Bergamini",
      publisher = "Zanichelli", subject = "MATEMATICA", price = 32.5,
    )
    assertEquals("Bergamini · Zanichelli · Vol. 2", book.byline())
    assertEquals("€ 32,50", book.priceLabel())
    assertTrue(book.shareText().contains("ISBN 9788808123456"))
    assertNull(book.copy(price = 0.0).priceLabel())
  }

  @Test
  fun reportsLeadAndConfirmLinkIsOnlyAnHttpLink() {
    val report = DocumentItem(id = "r", title = "Pagella", detail = "", kind = DocumentKind.SCHOOL_REPORT, portalConfirmUrl = "https://web.spaggiari.eu/ok")
    val doc = DocumentItem(id = "d", title = "Circolare", detail = "", confirmUrl = "javascript:void(0)")
    val (reports, others) = splitReports(listOf(doc, report))

    assertEquals(listOf("r"), reports.map { it.id })
    assertEquals(listOf("d"), others.map { it.id })
    assertEquals("https://web.spaggiari.eu/ok", report.confirmLink())
    assertNull(doc.confirmLink())
  }

  private fun book(
    id: String,
    isbn: String = "isbn-$id",
    price: Double? = 10.0,
    toBuy: Boolean = false,
    owned: Boolean = false,
  ) = Schoolbook(
    id = id,
    isbn = isbn,
    title = "Libro $id",
    subject = "MATEMATICA",
    price = price,
    toBuy = toBuy,
    alreadyOwned = owned,
  )
}
