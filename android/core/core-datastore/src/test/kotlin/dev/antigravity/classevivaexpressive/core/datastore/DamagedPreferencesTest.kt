package dev.antigravity.classevivaexpressive.core.datastore

import android.content.Context
import android.content.ContextWrapper
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaViewMode
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.ThemeMode
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Un archivio delle preferenze rovinato davvero, aperto come fa l'app: si riparte dai valori predefiniti e si torna a
 * scrivere. Prima ogni lettura falliva, a ogni avvio.
 */
class DamagedPreferencesTest {
  @get:Rule
  val folder = TemporaryFolder()

  private val year = "2026-2027"
  private val slot = TemplateSlot(dayOfWeek = 1, time = "08:00", durationMinutes = 60, subject = "ARTE")

  private class FakeContext(private val files: File) : ContextWrapper(null) {
    override fun getApplicationContext(): Context = this
    override fun getFilesDir(): File = files
    fun preferences(name: String) = File(files, "datastore/classeviva_$name.preferences_pb.preferences_pb")
  }

  /**
   * L'app che si riapre su un archivio scritto da [write] e rovinato da [damage]. In una cartella nuova: nello stesso
   * processo un file si apre una volta sola.
   */
  private suspend fun reopened(
    name: String,
    write: suspend (Context) -> Unit,
    damage: (ByteArray) -> ByteArray = { it.copyOf(it.size / 2) },
  ): FakeContext {
    val before = FakeContext(folder.newFolder())
    write(before)
    val after = FakeContext(folder.newFolder())
    after.preferences(name).apply { parentFile!!.mkdirs() }.writeBytes(damage(before.preferences(name).readBytes()))
    return after
  }

  @Test
  fun viewSettingsAndSchoolYearStartAgainFromTheirDefaults() = runBlocking<Unit> {
    val view = ViewPreferencesStore(
      reopened("view", { ViewPreferencesStore(it).setAgendaViewMode(AgendaViewMode.WEEK) }),
    )
    assertEquals(AgendaViewMode.MONTH, view.observeAgendaViewMode().first())
    view.setAgendaViewMode(AgendaViewMode.WEEK)
    assertEquals(AgendaViewMode.WEEK, view.observeAgendaViewMode().first())

    // Un blocco di zeri: come resta un file quando il telefono si spegne mentre scrive.
    val dark = AppSettings(themeMode = ThemeMode.DARK)
    val settings = SettingsStore(reopened("settings", { SettingsStore(it).writeSettings(dark) }) { ByteArray(it.size) })
    assertEquals(AppSettings(), settings.readSettings())
    settings.writeSettings(dark)
    assertEquals(dark, settings.readSettings())

    val today = LocalDate.now()
    val previous = SchoolYearSelectionPolicy.available(today).first { it != SchoolYearSelectionPolicy.current(today) }
    val years = SchoolYearStore(reopened("school_year", { SchoolYearStore(it).selectSchoolYear(previous) }))
    assertEquals(years.currentSchoolYearRef(), years.selectedSchoolYear())
    years.selectSchoolYear(previous)
    assertEquals(previous, years.selectedSchoolYear())
  }

  @Test
  fun theTimetableStartsAgainAndTheDamagedFileIsKeptUntilTheStudentLeaves() = runBlocking<Unit> {
    val context = reopened("timetable", { TimetableTemplateStore(it).writeOverride(year, "1:08:00", slot) })
    val file = context.preferences("timetable")
    val copy = File(file.path + ".rovinato")
    val damaged = file.readBytes()
    val store = TimetableTemplateStore(context)

    assertEquals(TimetableTemplate(), store.observeTemplate(year).first())
    assertArrayEquals(damaged, copy.readBytes())

    store.writeOverride(year, "1:09:00", slot)
    assertEquals(setOf("1:09:00"), store.readAllTemplates().getValue(year).manualOverrides.keys)
    assertTrue(file.length() > 0)
    assertTrue(copy.exists())

    store.writeAllTemplates(emptyMap())
    assertFalse(copy.exists())
  }

  @Test
  fun theDamagedFileLeavesWithTheStudentEvenWhenThePhoneIsFull() = runBlocking<Unit> {
    val context = reopened("timetable", { TimetableTemplateStore(it).writeOverride(year, "1:08:00", slot) })
    val file = context.preferences("timetable")
    val store = TimetableTemplateStore(context)
    store.readAllTemplates()
    assertTrue(File(file.path + ".rovinato").exists())
    // Una cartella piena al posto del file provvisorio: la scrittura non riesce, come a telefono pieno.
    File(file.path + ".tmp/piena").mkdirs()

    assertTrue(runCatching { store.writeAllTemplates(emptyMap()) }.isFailure)
    assertFalse(File(file.path + ".rovinato").exists())
  }

  /** «Disconnetti» puo' essere la prima cosa che tocca il file: la copia nasce proprio mentre lo si svuota. */
  @Test
  fun leavingAsTheFirstOperationKeepsNoCopy() = runBlocking<Unit> {
    val context = reopened("timetable", { TimetableTemplateStore(it).writeOverride(year, "1:08:00", slot) })
    val store = TimetableTemplateStore(context)

    store.writeAllTemplates(emptyMap())

    assertTrue(store.readAllTemplates().isEmpty())
    assertFalse(File(context.preferences("timetable").path + ".rovinato").exists())
  }
}
