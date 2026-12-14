package dev.antigravity.classevivaexpressive.core.assistant.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPageTest {

  @Test
  fun `una pagina si apre con la sua parola`() {
    assertEquals(AppPage.DOCUMENTI, AppPage.fromId("documenti"))
    assertEquals(AppPage.DOCUMENTI, AppPage.fromId(" Documenti "))
    assertEquals("Documenti e libri", AppPage.DOCUMENTI.label)
  }

  @Test
  fun `i colloqui non ci sono piu`() {
    // Tolti dall'app (14/12): Aria non deve poterli aprire.
    assertNull(AppPage.fromId("colloqui"))
  }

  @Test
  fun `ogni pagina ha un id unico e minuscolo`() {
    val ids = AppPage.entries.map { it.id }
    assertEquals(ids.size, ids.toSet().size)
    assertTrue(ids.all { it == it.lowercase() })
  }
}
