package dev.antigravity.classevivaexpressive.wear

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.Wearable
import dev.antigravity.classevivaexpressive.core.domain.wear.*
import dev.antigravity.fluidengine.wear.sync.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock

/** L'intento che apre l'app dell'orologio sulla schermata [route]. */
fun mainActivityIntent(context: Context, route: WearRoute = WearRoute.Home): Intent =
  Intent(context, MainActivity::class.java)
    .putExtra(MainActivity.ExtraRoute, route.uri)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

/** Il tocco di una complicazione: apre l'app sulla schermata [route]. Un request code per schermata, così non si sovrascrivono. */
fun mainActivityPendingIntent(context: Context, route: WearRoute): PendingIntent =
  PendingIntent.getActivity(
    context,
    route.ordinal,
    mainActivityIntent(context, route),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
  )

data class WatchRefresh(val event: FluidWearEvent, val reachable: Boolean?)

class WatchBridge(context: Context) {
  private val app = context.applicationContext
  internal val archive by lazy { WatchArchive.get(app) }
  val sync get() = archive.sync
  private val client by lazy { Wearable.getDataClient(app) }
  private val layer by lazy { FluidWearDataLayer(client, sync) }

  @Volatile internal var loaded: WatchArchive? = null
    private set

  internal suspend fun load(): WatchArchive = withContext(Dispatchers.IO) {
    archive.apply {
      sync.statuses.statuses
      sync.outbox.deliveries
    }.also { loaded = it }
  }

  suspend fun setShowGrades(show: Boolean) = withContext(Dispatchers.IO) { archive.setShowGrades(show) }

  /** Su IO come load(). Tile e quadrante condividono il limite dell'app senza rileggere il Data Layer. */
  internal suspend fun archiveForSurface(): WatchArchive {
    fun empty() = sync.statuses.statuses.value.keys.none { it in SchoolWearKeys.All }
    if (!empty()) return archive
    // Un'apertura in corso può già occupare il mutex. Non ritardare la risposta al quadrante.
    withTimeoutOrNull(1_500) {
      archive.mutex.withLock {
        if (!empty()) return@withLock
        safely {
          val event = archive.syncOnOpen() ?: return@safely
          val outgoing = archive.due().firstOrNull { it.event.id == event.id } ?: return@safely
          val request = FluidWearDataLayer.requestFor(outgoing.path, outgoing.bytes())
          Tasks.await(client.putDataItem(request), 1, TimeUnit.SECONDS)
          sync.outbox.markSent(event.id)
        }
      }
    }
    return archive
  }

  /** Un solo buffer, chiuso anche se un elemento non è leggibile. Una lettura fallita lascia intatta la copia offline. */
  suspend fun refreshFromPhone(): Int = withContext(Dispatchers.IO) {
    archive.mutex.withLock {
      val invalidated = mutableListOf<String>()
      val changed = safely {
        val uri = FluidWearDataLayer.wildcard(FluidWearPaths.StatusPrefix)
        val items = Tasks.await(client.getDataItems(uri, DataClient.FILTER_PREFIX))
        try {
          check(items.status.isSuccess)
          val present = items.mapNotNull { it.uri.path?.removePrefix(FluidWearPaths.StatusPrefix) }.toSet()
          archive.update(present, forget = { invalidated += it }) {
            for (item in items) {
              val path = item.uri.path ?: continue
              val bytes = FluidWearDataLayer.bytesOf(item) ?: continue
              sync.route(path, bytes)
            }
          }
        } finally {
          items.release()
        }
      }.orEmpty()
      WatchSurfaces.changed(app, archive, changed)
      safely { archive.syncOnOpen() }
      for (id in invalidated) safely { withdrawEvent(id) }
      safely { flush(resendAll = true) }
      changed.size
    }
  }

  /** Il callback del servizio tiene vivo il processo finché gli archivi sono scritti. */
  internal suspend fun accept(events: Iterable<DataEvent>) = withContext(Dispatchers.IO) {
    archive.mutex.withLock {
      val invalidated = mutableListOf<String>()
      val settled = mutableListOf<String>()
      val changed = archive.update(forget = { invalidated += it }) {
        FluidWearDataLayer.route(sync, events).forEach {
          if (it is FluidWearRouted.DeliverySettled) settled += it.delivery.event.id
        }
      }
      WatchSurfaces.changed(app, archive, changed)
      for (id in invalidated) safely { withdrawEvent(id) }
      for (id in settled) safely { layer.forget(id) }
    }
  }

  // Togliamo solo l'evento. La ricevuta del telefono potrebbe essere già in viaggio.
  private fun withdrawEvent(id: String) {
    Tasks.await(client.deleteDataItems(FluidWearDataLayer.wildcard(FluidWearPaths.event(id))))
  }

  private fun flush(resendAll: Boolean = false) {
    for (outgoing in archive.due(resendAll)) {
      Tasks.await(client.putDataItem(FluidWearDataLayer.requestFor(outgoing.path, outgoing.bytes())))
      sync.outbox.markSent(outgoing.event.id)
    }
  }

  suspend fun toggle(scope: WearScope, id: String, type: String): FluidWearEvent? = withContext(Dispatchers.IO) {
    archive.mutex.withLock {
      val event = safely { archive.enqueueHomework(scope, id, type) } ?: return@withLock null
      safely { flush() }
      event
    }
  }

  suspend fun requestSync(): WatchRefresh? = withContext(Dispatchers.IO) {
    archive.requestSync(
      flush = { safely { flush() } },
      connected = { safely { Tasks.await(Wearable.getNodeClient(app).connectedNodes, 3, TimeUnit.SECONDS).isNotEmpty() } },
    )
  }

  private suspend fun <T> safely(block: suspend () -> T): T? = try {
    block()
  } catch (e: Exception) {
    currentCoroutineContext().ensureActive()
    Log.w("ClassevivaWear", "Sincronizzazione non riuscita (${e.javaClass.simpleName})")
    null
  }
}
