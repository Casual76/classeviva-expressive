package dev.antigravity.classevivaexpressive.core.designsystem.theme

import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** L'app e' in italiano anche su un telefono in inglese. */
class SyncLabelLanguageTest {
  private val phone: Locale = Locale.getDefault()

  @Before fun english() = Locale.setDefault(Locale.US)
  @After fun restore() = Locale.setDefault(phone)

  @Test
  fun theLastUpdateIsInItalian() {
    assertEquals("Mai aggiornato", SyncStatus().lastSyncLabel())
    assertEquals("Aggiornamento in corso", SyncStatus(state = SyncState.SYNCING).lastSyncLabel())
    val old = SyncStatus(lastSuccessfulSyncEpochMillis = System.currentTimeMillis() - 3 * 86_400_000L).lastSyncLabel()
    assertTrue(old, old.startsWith("Aggiornato") && Regex("\\d{1,2}/\\d{1,2} \\d{1,2}:\\d{2}").containsMatchIn(old))
  }
}
