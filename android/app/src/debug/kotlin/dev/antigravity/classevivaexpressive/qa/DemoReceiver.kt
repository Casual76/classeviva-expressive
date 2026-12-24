package dev.antigravity.classevivaexpressive.qa

import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Process
import android.util.Log
import dagger.hilt.android.EntryPointAccessors
import dev.antigravity.classevivaexpressive.core.database.database.AgendaItemEntity
import dev.antigravity.classevivaexpressive.core.database.database.SeenGradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.datastore.StoredAuthSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.time.LocalDate
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking

/**
 * Riempie la build di prova con la giornata inventata di [DemoDay] e chiude l'app. Solo nelle build di prova: nella
 * versione che esce questo file non c'e'.
 *
 * Il comando va dato **due volte**, a un paio di secondi: la prima blocca la rete e chiude l'app, la seconda, con la rete gia'
 * bloccata da quando il processo e' nato, scrive i dati. Cosi' un accesso inventato non incontra mai un client vivo.
 *
 * `adb shell am broadcast -a dev.antigravity.classevivaexpressive.debug.DEMO -n <pacchetto>/dev.antigravity.classevivaexpressive.qa.DemoReceiver`
 */
class DemoReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (!context.packageName.endsWith(".debug")) return
    val pending = goAsync()
    thread {
      try {
        if (ProxySelector.getDefault() === NowhereProxy) {
          runBlocking { fill(EntryPointAccessors.fromApplication(context.applicationContext, OfflineNavigationQaEntryPoint::class.java)) }
          Log.i("Demo", "Giornata inventata pronta: riapri l'app.")
        } else {
          demoFlag(context).writeText("demo")
          Log.i("Demo", "Rete bloccata: ripeti il comando per scrivere i dati.")
        }
      } finally {
        pending.finish()
      }
      Process.killProcess(Process.myPid())
    }
  }
}

internal suspend fun fill(app: OfflineNavigationQaEntryPoint, today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()) {
  val year = SchoolYearSelectionPolicy.current(today)
  val demo = DemoDay(today, year.id)
  val database = app.database()
  app.settingsStore().update { it.copy(periodicSyncEnabled = false, notificationPreferences = it.notificationPreferences.copy(enabled = false)) }
  app.schoolYearStore().selectSchoolYear(year)
  database.gradeDao().replaceByYear(DemoDay.StudentId, year.id, demo.grades)
  // Uno solo da vedere: la Home ne parla senza riempirsi.
  database.seenGradeDao().upsertAll(
    demo.grades.drop(1).map { SeenGradeEntity("${DemoDay.StudentId}::${it.id}", DemoDay.StudentId, it.id, now) },
  )
  database.agendaDao().upsertAll(
    demo.agenda.map {
      AgendaItemEntity(
        id = it.id, studentId = DemoDay.StudentId, schoolYearId = year.id, title = it.title, subtitle = it.subtitle, date = it.date, time = it.time,
        detail = it.detail, subject = it.subject, teacher = it.teacher, category = it.category.name, sharePayload = null, createdAt = null,
      )
    },
  )
  database.communicationDao().upsertAll(demo.communications)
  database.absenceDao().upsertAll(demo.absences)
  demo.snapshots(now).forEach { (key, payload) -> database.snapshotCacheDao().upsert(SnapshotCacheEntity(key, payload, now)) }
  app.sessionStore().writeAuthSnapshot(StoredAuthSnapshot(session = UserSession("demo", DemoDay.StudentId, "demo", demo.profile)))
}

private fun demoFlag(context: Context) = File(context.noBackupFilesDir, "demo-offline")

/**
 * Con i dati finti dentro, nessuna richiesta lascia il telefono: ogni client passa da un proxy che non esiste. Un provider,
 * perche' nasce prima dell'Application e quindi prima dei client.
 */
class DemoNetworkGuard : ContentProvider() {
  override fun onCreate(): Boolean {
    if (context?.let { demoFlag(it).exists() } == true) ProxySelector.setDefault(NowhereProxy)
    return true
  }

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? = null
  override fun getType(uri: Uri): String? = null
  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = 0
  override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = 0
}

internal object NowhereProxy : ProxySelector() {
  private val nowhere = listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("demo.invalid", 9)))
  override fun select(uri: URI?): List<Proxy> = nowhere
  override fun connectFailed(uri: URI?, address: SocketAddress?, failure: IOException?) = Unit
}
