package dev.antigravity.classevivaexpressive.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Una pagina che si apre mentre si salva deve arrivare al valore nuovo. Fino a DataStore 1.2.1 ogni tanto restava su
 * quello di prima, fino alla scrittura dopo: per questo la versione non va abbassata sotto la 1.3.0.
 */
class OpenedWhileWritingTest {
  @get:Rule
  val folder = TemporaryFolder()

  @Test
  fun whoOpensDuringAWriteGetsTheNewValue() = runBlocking(Dispatchers.Default) {
    val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    try {
      val store = TimetableTemplateStore(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "orario.preferences_pb") })
      // Succede di rado, circa una volta su cento: se ne provano tante.
      repeat(400) { round ->
        val room = "Aula $round"
        val write = launch { store.writeOverride(Year, Hour, TemplateSlot(1, "08:00", durationMinutes = 60, subject = "ARTE", room = room)) }
        val page = async { withTimeoutOrNull(10_000) { store.observeTemplate(Year).first { it.manualOverrides[Hour]?.room == room } } }
        write.join()
        assertNotNull("apertura $round: il valore salvato non arriva", page.await())
      }
    } finally {
      scope.cancel()
    }
  }

  private companion object {
    const val Year = "2026-2027"
    const val Hour = "1:08:00"
  }
}
