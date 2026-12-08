package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.Schoolbook
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolbookCourse
import dev.antigravity.fluidengine.ui.theme.FluidTone

// ─────────────────────────────────────────────────────────────────────────────
// LIBRI E DOCUMENTI — logica pura (Wave 4-B)
// ─────────────────────────────────────────────────────────────────────────────

/** Il riepilogo in testa alla scheda Libri. */
internal data class SchoolbookSummary(
  val total: Int,
  val toBuy: Int,
  /** La somma dei prezzi noti dei libri da acquistare; null se nessuno ha un prezzo. */
  val toBuyTotal: Double?,
  /** Quanti dei libri da acquistare non hanno un prezzo: il totale e' allora un minimo. */
  val toBuyWithoutPrice: Int,
)

/** Un libro adottato in due corsi e' un libro solo: si compra una volta. */
private fun List<SchoolbookCourse>.distinctBooks(): List<Schoolbook> =
  flatMap { it.books }.distinctBy { it.isbn.ifBlank { it.id } }

internal fun Schoolbook.needsPurchase(): Boolean = toBuy && !alreadyOwned

internal fun schoolbookSummary(courses: List<SchoolbookCourse>): SchoolbookSummary {
  val books = courses.distinctBooks()
  val toBuy = books.filter { it.needsPurchase() }
  val prices = toBuy.mapNotNull { book -> book.price?.takeIf { it.isFinite() && it > 0.0 } }
  return SchoolbookSummary(
    total = books.size,
    toBuy = toBuy.size,
    toBuyTotal = prices.takeIf { it.isNotEmpty() }?.sum(),
    toBuyWithoutPrice = toBuy.size - prices.size,
  )
}

/** «3 da acquistare · € 74,30»; «Niente da acquistare» quando non c'e' niente. */
internal fun SchoolbookSummary.label(): String = when {
  toBuy == 0 -> "Niente da acquistare"
  toBuyTotal == null -> "$toBuy da acquistare"
  else -> buildString {
    append("$toBuy da acquistare · ")
    if (toBuyWithoutPrice > 0) append("almeno ")
    append(formatEuro(toBuyTotal))
  }
}

/** Un'etichetta di un libro: solo quelle che dicono qualcosa. Mai «INFO». */
internal data class SchoolbookBadge(val label: String, val tone: FluidTone)

internal fun Schoolbook.badges(): List<SchoolbookBadge> = buildList {
  when {
    alreadyOwned -> add(SchoolbookBadge("Posseduto", FluidTone.Success))
    toBuy -> add(SchoolbookBadge("Da acquistare", FluidTone.Warning))
  }
  if (newAdoption) add(SchoolbookBadge("Nuova adozione", FluidTone.Info))
  if (recommended) add(SchoolbookBadge("Consigliato", FluidTone.Neutral))
}

/** Autore, editore e volume: la riga sotto il titolo. */
internal fun Schoolbook.byline(): String = listOfNotNull(
  author?.trim()?.takeIf(String::isNotBlank),
  publisher?.trim()?.takeIf(String::isNotBlank),
  volume?.trim()?.takeIf(String::isNotBlank)?.let { if (it.startsWith("vol", ignoreCase = true)) it else "Vol. $it" },
).joinToString(" · ")

internal fun Schoolbook.priceLabel(): String? = price?.takeIf { it.isFinite() && it > 0.0 }?.let(::formatEuro)

/** Il testo che si condivide di un libro: quello che serve per comprarlo. */
internal fun Schoolbook.shareText(): String = listOfNotNull(
  title,
  subtitle?.takeIf(String::isNotBlank),
  byline().takeIf(String::isNotBlank),
  isbn.takeIf(String::isNotBlank)?.let { "ISBN $it" },
  priceLabel(),
).joinToString("\n")

/** Le pagelle in testa, gli altri documenti dopo: una pagella e' l'esito, il resto e' archivio. */
internal fun splitReports(documents: List<DocumentItem>): Pair<List<DocumentItem>, List<DocumentItem>> =
  documents.partition { it.kind == DocumentKind.SCHOOL_REPORT }

/** Il link per la presa visione, se il registro ne da' uno. */
internal fun DocumentItem.confirmLink(): String? =
  (portalConfirmUrl ?: confirmUrl)?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }
