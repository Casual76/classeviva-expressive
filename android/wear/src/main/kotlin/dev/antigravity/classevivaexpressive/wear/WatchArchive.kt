package dev.antigravity.classevivaexpressive.wear

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import dev.antigravity.classevivaexpressive.core.domain.wear.*
import dev.antigravity.fluidengine.wear.sync.*
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** L'engine riscrive l'intero file a ogni chiave. In un singolo callback basta l'ultima copia. */
internal class BatchWearStore(private val disk: FluidWearStore) : FluidWearStore {
  private var batch: MutableMap<String, ByteArray>? = null

  override fun read(name: String): ByteArray? = batch?.get(name) ?: disk.read(name)

  override fun write(name: String, bytes: ByteArray) {
    val pending = batch
    if (pending == null) disk.write(name, bytes) else pending[name] = bytes
  }

  fun <T> together(block: () -> T): T {
    check(batch == null)
    val writes = mutableMapOf<String, ByteArray>()
    batch = writes
    try {
      return block()
    } finally {
      batch = null
      writes.forEach { (name, bytes) -> disk.write(name, bytes) }
    }
  }
}

/** Lo stesso archivio per attività, servizio e quadrante. Si apre su IO, nel percorso già usato dall'engine. */
internal class WatchArchive(store: FluidWearStore, private val application: Application? = null) {
  val mutex = Mutex()
  private val batch = BatchWearStore(store)
  val sync = FluidWearSync(FluidWearRole.Watch, batch)
  private val decoder = WatchSnapshotDecoder()
  private val prefs = application?.getSharedPreferences("wear_school", Context.MODE_PRIVATE)
  val showGrades = MutableStateFlow(prefs?.getBoolean("show_grades", true) ?: true)
  @Volatile private var hadData = prefs?.getBoolean("received", false) ?: false

  fun setShowGrades(show: Boolean) {
    if (show == showGrades.value) return
    prefs?.edit { putBoolean("show_grades", show) }
    showGrades.value = show
    application?.let { WatchSurfaces.refresh(it, setOf(SchoolWearKeys.Average)) }
  }

  fun snapshot(statuses: Map<String, FluidWearStatus>, now: Long, visible: Boolean = showGrades.value): SchoolWearSnapshot {
    val snapshot = decoder.snapshot(statuses, now, showGrades = visible)
    return if (hadData && statuses.isEmpty()) snapshot.copy(signedOut = true) else snapshot
  }

  /** Per le notifiche incrementali [present] è null. Solo una lettura completa può eliminare gli assenti. */
  fun update(
    present: Set<String>? = null,
    forget: (String) -> Unit = {},
    changes: () -> Unit,
  ): Set<String> = batch.together {
    val before = sync.statuses.statuses.value
    if (!hadData && before.keys.any { it in SchoolWearKeys.All }) rememberData()
    changes()
    if (present != null) {
      for (key in sync.statuses.statuses.value.keys - present) {
        if (key in SchoolWearKeys.All || key == SchoolWearKeys.Sync) sync.statuses.remove(key)
      }
    }
    val control = decoder.control(sync.statuses.get(SchoolWearKeys.Sync))
    if (control != null) {
      for (key in SchoolWearKeys.All) {
        val status = sync.statuses.get(key) ?: continue
        if (status.updatedAtMillis < control.sinceMillis ||
          (control.signedOut && status.updatedAtMillis <= control.sinceMillis)
        ) sync.statuses.remove(key)
      }
    }
    val after = sync.statuses.statuses.value
    if (!hadData && after.keys.any { it in SchoolWearKeys.All }) rememberData()
    val changed = (before.keys + after.keys).filterTo(mutableSetOf()) { before[it] != after[it] }
    if (SchoolWearKeys.Sync in changed) {
      val previous = SchoolWearCodec.decodeSync(before[SchoolWearKeys.Sync]?.detail)
      if (previous?.signedOut != control?.signedOut || previous?.sinceMillis != control?.sinceMillis) {
        changed.addAll(after.keys)
      }
    }
    if (present != null || SchoolWearKeys.OpenTasks in changed || SchoolWearKeys.Sync in changed) {
      val scope = if (control?.signedOut == true) null else decoder.scope(after[SchoolWearKeys.OpenTasks])
      refuseForeign(scope, forget)
    }
    changed
  }

  private fun rememberData() {
    hadData = true
    prefs?.edit { putBoolean("received", true) }
  }

  private fun refuseForeign(scope: WearScope?, forget: (String) -> Unit) {
    for (delivery in sync.outbox.deliveries.value) {
      if (delivery.state != FluidWearDeliveryState.Queued || delivery.event.type !in WearStateMapper.HomeworkEventTypes) continue
      val change = SchoolWearCodec.decodeChange(delivery.event.payload)
      if (change == null || scope != change.scope) {
        // L'engine non espone l'annullamento. Chiudiamo la riga in locale e togliamo
        // anche l'eventuale copia in attesa nel Data Layer.
        sync.outbox.onReceipt(FluidWearReceipt(delivery.event.id, FluidWearReceiptOutcome.Refused, sync.now()))
        if (delivery.lastSentAtMillis != null) forget(delivery.event.id)
      }
    }
  }

  suspend fun requestSync(flush: suspend () -> Unit, connected: suspend () -> Boolean?): WatchRefresh? {
    val event = mutex.withLock {
      val versions = sync.statuses.statuses.value.mapValues { it.value.updatedAtMillis }
      val payload = SchoolWearCodec.encodeSync(WearSyncPayload(versions = versions))
      val queued = try {
        sync.outbox.enqueue(SchoolWearEvents.RequestSync, payload, SchoolWearEvents.RequestSyncTtlMillis)
      } catch (_: java.io.IOException) {
        return null
      }
      flush()
      queued
    }
    return WatchRefresh(event, connected())
  }

  fun enqueueHomework(scope: WearScope, id: String, type: String): FluidWearEvent? {
    if (snapshot(sync.statuses.statuses.value, sync.now()).tasks?.scope != scope) return null
    val latest = WearStateMapper.latestHomeworkDelivery(id, sync.outbox.deliveries.value, scope)
    val previous = latest?.event?.let { SchoolWearCodec.decodeChange(it.payload)?.revision } ?: 0L
    val change = WearHomeworkChange(scope, id, maxOf(sync.now(), previous + 1))
    return sync.outbox.enqueue(type, SchoolWearCodec.encodeChange(change))
  }

  companion object {
    @Volatile private var instance: WatchArchive? = null

    fun get(context: Context): WatchArchive {
      val app = context.applicationContext as Application
      instance?.takeIf { it.application === app }?.let { return it }
      return synchronized(this) {
        instance?.takeIf { it.application === app }
          ?: WatchArchive(FluidWearFileStore(File(app.noBackupFilesDir, FluidWearSync.DirectoryName)), app)
            .also { instance = it }
      }
    }
  }
}
