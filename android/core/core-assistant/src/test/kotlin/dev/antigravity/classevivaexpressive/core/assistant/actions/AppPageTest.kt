package dev.antigravity.classevivaexpressive.core.assistant.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPageTest {

  @Test
  fun `la pagina dei colloqui si apre con la sua parola`() {
    assertEquals(AppPage.COLLOQUI, AppPage.fromId("colloqui"))
    assertEquals(AppPage.COLLOQUI, AppPage.fromId(" Colloqui "))
    assertEquals("Colloqui", AppPage.COLLOQUI.label)
  }

  @Test
  fun `ogni pagina ha un id unico e minuscolo`() {
    val ids = AppPage.entries.map { it.id }
    assertEquals(ids.size, ids.toSet().size)
    assertTrue(ids.all { it == it.lowercase() })
  }
}
