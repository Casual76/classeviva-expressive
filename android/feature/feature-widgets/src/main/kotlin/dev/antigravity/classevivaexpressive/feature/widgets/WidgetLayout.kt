package dev.antigravity.classevivaexpressive.feature.widgets

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.widget.EngineWidgetLayout
import dev.antigravity.fluidengine.widget.EngineWidgetMetrics
import dev.antigravity.fluidengine.widget.resolveEngineWidgetLayout

/**
 * Budget di layout del widget home basato su [resolveEngineWidgetLayout] di `:engine-widget`,
 * esteso con il layout a due colonne per le celle larghe da tablet ([WidgetMetrics.TwoColumnWidth]).
 */
internal data class WidgetLayout(
  val engine: EngineWidgetLayout,
  /**
   * Quante colonne di righe. Due solo su una cella larga quanto quelle di un tablet: li' una colonna
   * sola lascia righe lunghe mezzo schermo con il titolo a sinistra e il niente a destra, e le
   * righe in piu' — il riepilogo ne ha fino a otto — stanno affiancate invece di essere tagliate.
   */
  val columns: Int = 1,
  /**
   * Vero se la cella `stacked` con scala caratteri grande non ha altezza sufficiente per una riga
   * impilata a due righe (titolo + data sotto): in quel caso la riga comprime data e titolo su una
   * sola riga (13 sp) evitando qualsiasi taglio verticale del testo.
   */
  val compactStackedRow: Boolean = false,
) {
  val padding: Dp get() = engine.padding
  val compact: Boolean get() = engine.compact
  val stacked: Boolean get() = engine.stacked
  val rowLimit: Int get() = engine.rowLimit
  val showSyncLine: Boolean get() = engine.showSubtitle
  val showCounters: Boolean get() = engine.showFooter

  /** Quante righe si mostrano in tutto: [rowLimit] per colonna. */
  val totalRows: Int get() = rowLimit * columns
}

internal object WidgetMetrics {
  /** Oltre quattro righe per colonna un widget smette di essere leggibile a colpo d'occhio. */
  const val MaxRows: Int = EngineWidgetMetrics.MaxRows

  /** Da questa larghezza le righe stanno su due colonne: la cella di un widget largo su un tablet. */
  val TwoColumnWidth: Dp = 440.dp

  /**
   * La parte di una colonna occupata dal testo a scala 1×: di [TwoColumnWidth] meno il padding del
   * widget e lo spazio fra le colonne restano ~204 dp per colonna, di cui ~60 non crescono col
   * carattere (padding della riga, tessera dell'icona, spazi). Il resto cresce con il `fontScale`.
   */
  val ColumnTextWidth: Dp = 144.dp

  /**
   * La larghezza da cui le due colonne non si schiacciano alla scala caratteri [fontScale]: a 1×
   * [TwoColumnWidth]; sopra, ogni colonna chiede in piu' il testo cresciuto (a 2× ~728 dp, cioe'
   * niente doppia colonna su quasi nessun tablet in verticale: meglio una colonna leggibile).
   */
  fun twoColumnWidth(fontScale: Float): Dp {
    val scale = if (fontScale.isFinite() && fontScale > 1f) fontScale else 1f
    return TwoColumnWidth + ColumnTextWidth * ((scale - 1f) * 2f)
  }
}

/**
 * Traduce la cella concessa dal launcher e la scala caratteri di sistema nel budget ufficiale
 * di `:engine-widget`, scegliendo due colonne quando la cella non e' compatta ed e' larga almeno
 * [WidgetMetrics.twoColumnWidth] alla scala caratteri attiva e ripiegando su riga singola compatta se un launcher concede una
 * cella `stacked` troppo bassa per la scala caratteri attiva.
 */
internal fun resolveWidgetLayout(
  size: DpSize,
  hasCounters: Boolean,
  fontScale: Float? = null,
): WidgetLayout {
  val scale = (fontScale ?: 1f).coerceAtLeast(1f)
  val engine = if (fontScale != null) {
    resolveEngineWidgetLayout(
      size = size,
      hasFooter = hasCounters,
      maxRows = EngineWidgetMetrics.MaxRows,
      fontScale = fontScale,
    )
  } else {
    resolveEngineWidgetLayout(
      size = size,
      hasFooter = hasCounters,
      maxRows = EngineWidgetMetrics.MaxRows,
    )
  }
  val compactStackedRow = engine.stacked && !fitsTwoLineStackedRow(size, engine, scale)
  return WidgetLayout(
    engine = engine,
    columns = if (!engine.compact && size.width >= WidgetMetrics.twoColumnWidth(scale)) 2 else 1,
    compactStackedRow = compactStackedRow,
  )
}

private fun fitsTwoLineStackedRow(
  size: DpSize,
  engine: EngineWidgetLayout,
  scale: Float,
): Boolean {
  val lineHeight = widgetLineHeightPerSp
  val headerHeight = if (engine.compact) {
    grownHeight(EngineWidgetMetrics.CompactHeaderHeight, scale, lineHeight, fixed = 0.dp, minContent = 30.dp, 15f)
  } else {
    grownHeight(EngineWidgetMetrics.HeaderHeight, scale, lineHeight, fixed = 0.dp, minContent = 36.dp, 17f, 12f)
  }
  val twoLineStackedHeight = grownHeight(
    EngineWidgetMetrics.StackedRowHeight,
    scale,
    lineHeight,
    fixed = 15.dp,
    minContent = 0.dp,
    13f,
    11f,
  )
  val available = size.height - engine.padding * 2 - headerHeight - EngineWidgetMetrics.Gap
  return available >= twoLineStackedHeight
}

/** Stessa formula di `EngineWidgetLayout.kt` (incluso `lineHeightPerSp` Roboto ≈ 1,33). */
private fun grownHeight(
  base: Dp,
  scale: Float,
  lineHeightPerSp: Float,
  fixed: Dp,
  minContent: Dp,
  vararg linesSp: Float,
): Dp {
  if (scale <= 1f) return base
  val text = linesSp.fold(0f) { sum, sp -> sum + sp * lineHeightPerSp * scale + 1f }.dp
  return maxOf(base, fixed + maxOf(minContent, text))
}

private val widgetLineHeightPerSp: Float by lazy {
  runCatching {
    listOf(Typeface.DEFAULT, Typeface.create("sans-serif-medium", Typeface.NORMAL), Typeface.DEFAULT_BOLD).maxOf { face ->
      val metrics = Paint().apply { typeface = face; textSize = 100f }.fontMetrics
      (metrics.bottom - metrics.top) / 100f
    }
  }.getOrNull()?.takeIf { it.isFinite() && it in 0.5f..3f } ?: 1.33f
}
