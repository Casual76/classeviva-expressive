package dev.antigravity.classevivaexpressive.feature.widgets

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The layout budget is the one part of the widget a test can hold on to: everything below it is
 * RemoteViews, and the host silently truncates whatever does not fit rather than failing.
 */
class WidgetLayoutTest {

  @Test
  fun `smallest cell keeps one row and drops everything optional`() {
    val layout = resolveWidgetLayout(DpSize(180.dp, 110.dp), hasCounters = true)

    assertTrue(layout.compact)
    assertEquals(1, layout.rowLimit)
    assertFalse("counters do not fit next to a row here", layout.showCounters)
    assertFalse(layout.showSyncLine)
  }

  @Test
  fun `a short but wide cell is still compact`() {
    val layout = resolveWidgetLayout(DpSize(260.dp, 110.dp), hasCounters = true)

    assertTrue("height decides compactness as much as width does", layout.compact)
    assertEquals(1, layout.rowLimit)
  }

  @Test
  fun `counters take their space from the rows`() {
    val withCounters = resolveWidgetLayout(DpSize(180.dp, 180.dp), hasCounters = true)
    val withoutCounters = resolveWidgetLayout(DpSize(180.dp, 180.dp), hasCounters = false)

    assertTrue(withCounters.showCounters)
    assertFalse(withoutCounters.showCounters)
    assertTrue(
      "nothing unread means the rows get the space back",
      withoutCounters.rowLimit > withCounters.rowLimit,
    )
  }

  @Test
  fun `a full-size cell shows the sync line, rows and counters`() {
    val layout = resolveWidgetLayout(DpSize(300.dp, 240.dp), hasCounters = true)

    assertFalse(layout.compact)
    assertTrue(layout.showSyncLine)
    assertTrue(layout.showCounters)
    assertEquals(2, layout.rowLimit)
  }

  @Test
  fun `a taller cell buys more rows`() {
    val tall = resolveWidgetLayout(DpSize(300.dp, 300.dp), hasCounters = true)
    val standard = resolveWidgetLayout(DpSize(300.dp, 240.dp), hasCounters = true)

    assertTrue(tall.rowLimit > standard.rowLimit)
  }

  @Test
  fun `the list stops being glanceable past four rows`() {
    val layout = resolveWidgetLayout(DpSize(300.dp, 900.dp), hasCounters = true)

    assertEquals(WidgetMetrics.MaxRows, layout.rowLimit)
  }

  @Test
  fun `a tablet-wide cell puts the rows on two columns`() {
    val phone = resolveWidgetLayout(DpSize(300.dp, 300.dp), hasCounters = false)
    val tablet = resolveWidgetLayout(DpSize(460.dp, 300.dp), hasCounters = false)

    assertEquals(1, phone.columns)
    assertEquals(2, tablet.columns)
    assertEquals(tablet.rowLimit * 2, tablet.totalRows)
  }

  @Test
  fun `a wide but short cell stays one column`() {
    val layout = resolveWidgetLayout(DpSize(460.dp, 110.dp), hasCounters = false)

    assertTrue(layout.compact)
    assertEquals(1, layout.columns)
  }

  @Test
  fun `narrow 2x2 cell uses engine stacked mode without truncating titles`() {
    val small = resolveWidgetLayout(DpSize(158.dp, 158.dp), hasCounters = true, fontScale = 1f)
    val medium = resolveWidgetLayout(DpSize(180.dp, 180.dp), hasCounters = true, fontScale = 1f)

    assertTrue(small.stacked)
    assertTrue(small.compact)
    assertEquals(1, small.columns)
    assertFalse(medium.stacked)
  }

  @Test
  fun `minimum resizable cell 160x130 fits two-line stacked row up to 130 percent and collapses cleanly at 200 percent`() {
    val at100 = resolveWidgetLayout(DpSize(160.dp, 130.dp), hasCounters = true, fontScale = 1.0f)
    val at130 = resolveWidgetLayout(DpSize(160.dp, 130.dp), hasCounters = true, fontScale = 1.3f)
    val at200 = resolveWidgetLayout(DpSize(160.dp, 130.dp), hasCounters = true, fontScale = 2.0f)
    val tallAt200 = resolveWidgetLayout(DpSize(160.dp, 160.dp), hasCounters = true, fontScale = 2.0f)

    assertTrue(at100.stacked && at100.compact && !at100.compactStackedRow)
    assertTrue(at130.stacked && at130.compact && !at130.compactStackedRow)
    assertTrue("130dp at 200% (~154dp needed for 2 lines) must collapse to 1-line (~123.5dp)", at200.compactStackedRow)
    assertFalse("160dp at 200% fits full 2-line stacked row (~154dp)", tallAt200.compactStackedRow)
    assertEquals(1, at200.rowLimit)
    assertFalse(at200.showCounters)
    assertEquals(1, at200.columns)
  }

  @Test
  fun `forced short 160x110 cell at large fontScale collapses stacked row to single line instead of clipping`() {
    val cramped = resolveWidgetLayout(DpSize(160.dp, 110.dp), hasCounters = true, fontScale = 2.0f)
    val normal = resolveWidgetLayout(DpSize(160.dp, 110.dp), hasCounters = true, fontScale = 1.0f)

    assertTrue(cramped.stacked)
    assertEquals(1, cramped.rowLimit)
    assertTrue("cramped 110dp cell at 200% must fold trailing date into single line", cramped.compactStackedRow)
    assertFalse("at 100% 110dp fits two-line stacked row", normal.compactStackedRow)
  }

  @Test
  fun `large system fontScale reduces row budget instead of clipping rows mid-line`() {
    val normal = resolveWidgetLayout(DpSize(300.dp, 300.dp), hasCounters = true, fontScale = 1f)
    val large = resolveWidgetLayout(DpSize(300.dp, 300.dp), hasCounters = true, fontScale = 1.6f)

    assertTrue("larger text must fit fewer rows", large.rowLimit < normal.rowLimit)
  }

  @Test
  fun `two columns need more width as the system text grows`() {
    val tabletAt100 = resolveWidgetLayout(DpSize(460.dp, 300.dp), hasCounters = false, fontScale = 1f)
    val tabletAt200 = resolveWidgetLayout(DpSize(460.dp, 300.dp), hasCounters = false, fontScale = 2f)
    val wideAt200 = resolveWidgetLayout(DpSize(760.dp, 400.dp), hasCounters = false, fontScale = 2f)

    assertEquals(2, tabletAt100.columns)
    assertFalse("at 200% the same cell must not squeeze two columns", tabletAt200.compact)
    assertEquals("at 200% a 460dp cell keeps one readable column", 1, tabletAt200.columns)
    assertEquals("a really wide cell still affords two columns at 200%", 2, wideAt200.columns)
  }

  @Test
  fun `two-column threshold grows with fontScale and never shrinks below the base`() {
    assertEquals(WidgetMetrics.TwoColumnWidth, WidgetMetrics.twoColumnWidth(1f))
    assertEquals(WidgetMetrics.TwoColumnWidth, WidgetMetrics.twoColumnWidth(0.85f))
    assertEquals(WidgetMetrics.TwoColumnWidth, WidgetMetrics.twoColumnWidth(Float.NaN))
    assertTrue(WidgetMetrics.twoColumnWidth(1.3f) > WidgetMetrics.TwoColumnWidth)
    assertEquals(728f, WidgetMetrics.twoColumnWidth(2f).value, 0.5f)
  }
}
