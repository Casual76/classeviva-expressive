package dev.antigravity.classevivaexpressive.wear

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import dev.antigravity.classevivaexpressive.core.domain.wear.*
import dev.antigravity.fluidengine.wear.sync.*
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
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
internal class WatchArchive(
  store: FluidWearStore, private val application: Application? = null, clock: () -> Long = System::currentTimeMillis,
) {
  val mutex = Mutex()
  private val batch = BatchWearStore(store)
  val sync = FluidWearSync(FluidWearRole.Watch, batch, clock)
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
      invalidateForeign(scope, forget)
    }
    changed
  }

  private fun rememberData() {
    hadData = true
    prefs?.edit { putBoolean("received", true) }
  }

  // L'engine non sa annullare una singola consegna. L'elenco locale blocca anche i reinvii
  // dopo un riavvio, ma lascia passare una vera ricevuta tardiva sullo stesso ID.
  private val invalidated = MutableStateFlow(
    batch.read(InvalidatedFile)?.decodeToString()?.lineSequence()?.filter(String::isNotBlank)?.toSet().orEmpty(),
  )

  private fun invalidateForeign(scope: WearScope?, forget: (String) -> Unit) {
    val blocked = buildSet {
      for (delivery in sync.outbox.deliveries.value) {
        if (delivery.state != FluidWearDeliveryState.Queued || delivery.event.type !in WearStateMapper.HomeworkEventTypes) continue
        val id = delivery.event.id
        val change = SchoolWearCodec.decodeChange(delivery.event.payload)
        if (id in invalidated.value || change == null || scope != change.scope) {
          add(id)
          if (id !in invalidated.value && delivery.lastSentAtMillis != null) forget(id)
        }
      }
    }
    if (blocked != invalidated.value) {
      batch.write(InvalidatedFile, blocked.joinToString("\n").encodeToByteArray())
      invalidated.value = blocked
    }
  }

  private fun visible(delivery: FluidWearDelivery, blocked: Set<String>) =
    if (!delivery.confirmedByPhone && delivery.event.id in blocked) delivery.copy(state = FluidWearDeliveryState.Expired)
    else delivery

  val deliveries by lazy {
    combine(sync.outbox.deliveries, invalidated) { queue, blocked -> queue.map { visible(it, blocked) } }
  }

  fun delivery(id: String) = sync.outbox.get(id)?.let { visible(it, invalidated.value) }

  fun due(resendAll: Boolean = false): List<FluidWearOutgoing> {
    val scope = decoder.scope(sync.statuses.get(SchoolWearKeys.OpenTasks))
    return sync.outbox.due(resendAll).filter { outgoing ->
      val event = outgoing.event
      when (event.type) {
        // Riaprire l'app ritenta le spunte, senza duplicare una richiesta già sul Data Layer.
        SchoolWearEvents.RequestSync -> outgoing.attempt == 0
        // Ricontrollo anche dopo un arresto fra il salvataggio degli stati e quello degli annullamenti.
        in WearStateMapper.HomeworkEventTypes -> event.id !in invalidated.value &&
          scope != null && SchoolWearCodec.decodeChange(event.payload)?.scope == scope
        else -> true
      }
    }
  }

  /** Chiamata sotto mutex dopo la lettura del Data Layer, anche se la lettura non è riuscita. */
  fun syncOnOpen(): FluidWearEvent? {
    val now = sync.now()
    val last = sync.outbox.deliveries.value.lastOrNull { it.event.type == SchoolWearEvents.RequestSync }
      ?.event?.createdAtMillis
    if (last != null && now - last in 0 until OpenCooldownMillis) return null
    val statuses = sync.statuses.statuses.value
    val data = snapshot(statuses, now)
    val quiet = data.updatedAtMillis?.let { now - it >= SilenceMillis } ?: true
    if (last != null && !data.isEmpty && !quiet && !data.staleSchedule(now) &&
      statuses[SchoolWearKeys.OpenTasks]?.isStale(now) != true) return null
    return enqueueSync()
  }

  private fun enqueueSync(): FluidWearEvent {
    val versions = sync.statuses.statuses.value.mapValues { it.value.updatedAtMillis }
    val payload = SchoolWearCodec.encodeSync(WearSyncPayload(versions = versions))
    return sync.outbox.enqueue(SchoolWearEvents.RequestSync, payload, SchoolWearEvents.RequestSyncTtlMillis)
  }

  suspend fun requestSync(flush: suspend () -> Unit, connected: suspend () -> Boolean?): WatchRefresh? {
    val event = mutex.withLock {
      val queued = try {
        enqueueSync()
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
    private const val InvalidatedFile = "annullati.fws"
    private const val OpenCooldownMillis = 15 * 60_000L
    private const val SilenceMillis = 6 * 60 * 60_000L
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
