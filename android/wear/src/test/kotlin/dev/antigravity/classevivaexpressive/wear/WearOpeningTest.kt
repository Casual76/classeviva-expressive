package dev.antigravity.classevivaexpressive.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WearOpeningTest {
  private var time = 1_000L
  private val opening = WearOpening { time }

  @Test
  fun `uno schermo spento per poco non fa ripartire le liste`() {
    val before = opening.id
    opening.stopped()
    time += WearOpening.KeepMillis - 1
    opening.restarted()
    assertEquals(before, opening.id)
  }

  @Test
  fun `dopo una lunga assenza e una nuova apertura`() {
    val before = opening.id
    opening.stopped()
    time += WearOpening.KeepMillis
    opening.restarted()
    assertNotEquals(before, opening.id)
  }

  @Test
  fun `le assenze brevi non si sommano`() {
    val before = opening.id
    repeat(5) {
      opening.stopped()
      time += WearOpening.KeepMillis / 2
      opening.restarted()
      time += WearOpening.KeepMillis
    }
    assertEquals(before, opening.id)
  }

  @Test
  fun `una Tile apre sempre da capo`() {
    val before = opening.id
    opening.stopped()
    opening.renew()
    assertNotEquals(before, opening.id)
  }

  @Test
  fun `un processo ricreato non eredita la posizione vecchia`() {
    val before = opening.id
    time += 1
    assertNotEquals(before, WearOpening { time }.id)
  }
}
