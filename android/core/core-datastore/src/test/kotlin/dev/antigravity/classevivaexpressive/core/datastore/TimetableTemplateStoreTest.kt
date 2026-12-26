package dev.antigravity.classevivaexpressive.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** L'orario scritto dalla 7.17.1 si rimette in ordine una volta sola; quello della 8.0 resta com'e'. */
class TimetableTemplateStoreTest {
  @get:Rule
  val folder = TemporaryFolder()

  private val year = "2026-2027"
  private fun slot(time: String, subject: String = "ARTE") = TemplateSlot(dayOfWeek = 1, time = time, durationMinutes = 60, subject = subject)
  private fun json(time: String) = """{"dayOfWeek":1,"time":"$time","durationMinutes":60,"subject":"ARTE"}"""

  private fun TestScope.dataStore() = PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { File(folder.root, "orario.preferences_pb") })

  private suspend fun TimetableTemplateStore.corrections() = observeTemplate(year).first().manualOverrides.mapValues { it.value.time }

  @Test
  fun correctionsOfThePublishedVersionBecomeOneAndNewOnesStayTwo() = runTest {
    val file = dataStore()
    // Come lo lascia la 7.17.1: una lezione spostata due volte, la seconda sotto l'ora mostrata.
    file.edit {
      it[stringPreferencesKey("timetable_templates")] =
        """{"templates":{"$year":{"slots":[${json("08:00")}],"manualOverrides":{"1:08:00":${json("09:00")},"1:09:00":${json("10:00")}}}}}"""
    }
    val store = TimetableTemplateStore(file)

    assertEquals(mapOf("1:08:00" to "10:00"), store.corrections())
    assertEquals(store.observeTemplate(year).first(), store.readAllTemplates().getValue(year))

    // Da qui in poi scrive la 8.0: le stesse chiavi sono due lezioni vere.
    store.writeTemplate(year, store.observeTemplate(year).first().copy(slots = listOf(slot("08:00")), manualOverrides = emptyMap()))
    store.writeOverride(year, "1:08:00", slot("09:00"))
    store.writeOverride(year, "1:09:00", slot("10:00"))
    assertEquals(mapOf("1:08:00" to "09:00", "1:09:00" to "10:00"), store.corrections())
    store.deleteOverride(year, "1:09:00")
    assertEquals(mapOf("1:08:00" to "09:00"), store.corrections())
  }

  @Test
  fun firstRecalculationFoldsOldMovesBeforeReplacingHoursAndNeverFoldsAgain() = runTest {
    val file = dataStore()
    file.edit {
      it[stringPreferencesKey("timetable_templates")] =
        """{"templates":{"$year":{"slots":[${json("08:00")}],"manualOverrides":{"1:08:00":${json("09:00")},"1:09:00":${json("10:00")}}}}}"""
    }
    val store = TimetableTemplateStore(file)
    val learned = TimetableTemplate(slots = listOf(slot("08:00"), slot("09:00")))
    store.writeTemplate(year, learned)
    assertEquals(mapOf("1:08:00" to "10:00"), store.corrections())

    val earlier = store.observeTemplate(year).first()
    store.deleteOverride(year, "1:08:00")
    store.writeOverride(year, "1:09:00", slot("10:00"))
    store.writeOverride(year, "1:10:00", slot("11:00"))
    store.writeTemplate(year, earlier)
    assertEquals(mapOf("1:09:00" to "10:00", "1:10:00" to "11:00"), store.corrections())
  }

  @Test
  fun aCorrectionOnTopOfOldOnesKeepsThemInOrder() = runTest {
    val file = dataStore()
    file.edit {
      it[stringPreferencesKey("timetable_templates")] =
        """{"templates":{"$year":{"slots":[${json("08:00")}],"manualOverrides":{"1:08:00":${json("09:00")},"1:09:00":${json("10:00")}}}}}"""
    }
    val store = TimetableTemplateStore(file)
    store.writeOverride(year, "1:12:00", slot("12:00", "LATINO"))
    assertEquals(mapOf("1:08:00" to "10:00", "1:12:00" to "12:00"), store.corrections())
  }
}
