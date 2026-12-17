package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardSelectionTest {

  private val selection = FluidSelectionState<String>()

  @Test
  fun chosenRowsAreOnlyTheOnesStillSelectable() {
    selection.select("a")
    selection.select("b")
    assertEquals(setOf("b"), selection.chosenAmong(setOf("b", "c")))
  }

  @Test
  fun selectAllTakesWhatWasOnScreenAndTapsTakeRowsOut() {
    selection.selectAllOf(setOf("a", "b", "c"))
    assertEquals(setOf("a", "b", "c"), selection.chosenAmong(setOf("a", "b", "c")))
    selection.toggle("b")
    assertEquals(setOf("a", "c"), selection.chosenAmong(setOf("a", "b", "c")))
  }

  @Test
  fun aNoticeArrivedAfterSelectAllIsNeverChosenByItself() {
    selection.selectAllOf(setOf("a", "b"))
    val selectable = setOf("a", "b", "new")
    assertEquals(setOf("a", "b"), selection.chosenAmong(selectable))

    assertFalse("la selezione resta aperta", selection.settleOn(selectable))
    assertEquals(setOf("a", "b"), selection.chosenAmong(selectable))
    selection.toggle("new")
    assertEquals("un tocco la aggiunge, non la toglie", setOf("a", "b", "new"), selection.chosenAmong(selectable))
  }

  @Test
  fun rowsThatLeaveTheListLeaveTheSelectionForGood() {
    selection.select("a")
    selection.select("b")
    assertFalse(selection.settleOn(setOf("a")))
    assertEquals("un filtro tolto non le riporta", setOf("a"), selection.chosenAmong(setOf("a", "b")))
  }

  @Test
  fun theSelectionEndsWhenEverythingChosenWasRead() {
    selection.select("a")
    assertTrue(selection.settleOn(setOf("b")))

    selection.clear()
    selection.selectAllOf(setOf("a", "b"))
    assertTrue(selection.settleOn(emptySet()))
  }

  @Test
  fun untickingTheLastRowKeepsTheSelectionOpen() {
    selection.select("a")
    selection.toggle("a")
    assertFalse(selection.settleOn(setOf("a", "b")))
    assertEquals(emptySet<String>(), selection.chosenAmong(setOf("a", "b")))

    selection.selectAllOf(setOf("a"))
    selection.toggle("a")
    assertFalse(selection.settleOn(setOf("a", "b")))
    assertEquals(emptySet<String>(), selection.chosenAmong(setOf("a", "b")))
  }

  @Test
  fun nothingChangesWhileTheListStaysTheSame() {
    selection.selectAllOf(setOf("a", "b"))
    val before = selection.mode
    assertFalse(selection.settleOn(setOf("b", "a")))
    assertEquals("«Seleziona tutto» resta acceso", before, selection.mode)
  }
}
