package dev.antigravity.classevivaexpressive.wear

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.wear.tiles.TileService
import com.google.android.gms.wearable.Wearable
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearEvents
import dev.antigravity.fluidengine.wear.sync.FluidWearDataLayer
import dev.antigravity.fluidengine.wear.sync.FluidWearEvent
import dev.antigravity.fluidengine.wear.sync.FluidWearRole
import dev.antigravity.fluidengine.wear.sync.FluidWearSync
import dev.antigravity.fluidengine.wear.tiles.FluidWearSurfaces
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val Tag = "ClassevivaWear"

/** Le superfici dell'orologio da ridisegnare quando il telefono pubblica uno stato nuovo. */
object WatchSurfaces {
  val Tiles: List<Class<out TileService>> = listOf(
    LessonTileService::class.java,
    OverviewTileService::class.java,
  )

  val Complications: List<Class<*>> = listOf(
    LessonComplicationService::class.java,
    AverageComplicationService::class.java,
  )

  /** Chiede il ridisegno di Tile e complicazioni. Non lancia: un sistema che rifiuta non deve rompere il ponte. */
  fun refresh(context: Context) {
    runCatching { FluidWearSurfaces.refresh(context, tiles = Tiles, complications = Complications) }
      .onFailure { Log.w(Tag, "Ridisegno di Tile e complicazioni non riuscito", it) }
  }
}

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

/**
 * Il ponte col telefono visto dall'app: il processo ha un solo [FluidWearSync] (lo stesso della Tile, delle complicazioni
 * e del servizio del Data Layer) e l'adattatore del Data Layer col client di questo contesto.
 *
 * Ogni chiamata gira su IO e non lancia mai (salvo la cancellazione, che risale): senza telefono vicino o senza Play
 * services l'app resta in piedi e mostra quello che ha.
 */
class WatchBridge(context: Context) {
  private val appContext = context.applicationContext

  val sync: FluidWearSync = FluidWearSync.get(appContext, FluidWearRole.Watch)

  private val dataLayer: FluidWearDataLayer by lazy {
    FluidWearDataLayer(Wearable.getDataClient(appContext), sync)
  }

  /**
   * All'avvio e a ogni ritorno in primo piano: legge gli stati già sul Data Layer, riconsegna tutta la coda del polso e,
   * se qualcosa è cambiato, ridisegna Tile e complicazioni. Torna quanti stati sono cambiati (0 se non è riuscito).
   */
  suspend fun refreshFromPhone(): Int = withContext(Dispatchers.IO) {
    safely("Sincronizzazione col telefono") {
      val changed = dataLayer.pullStatuses()
      dataLayer.flush(resendAll = true)
      if (changed > 0) WatchSurfaces.refresh(appContext)
      changed
    } ?: 0
  }

  /**
   * Salva al polso l'evento [type] (prima di tutto, anche offline) e prova a consegnarlo subito. Torna l'evento
   * salvato, o `null` se nemmeno il salvataggio è riuscito.
   */
  suspend fun send(type: String, payload: String = "", ttlMillis: Long? = null): FluidWearEvent? =
    withContext(Dispatchers.IO) {
      val event = safely("Salvataggio dell'evento $type") { sync.outbox.enqueue(type, payload, ttlMillis) }
        ?: return@withContext null
      // La consegna può fallire (telefono lontano): l'evento resta «In coda» e riparte al prossimo flush.
      safely("Consegna dell'evento $type") { dataLayer.flush() }
      event
    }

  /** «Aggiorna»: chiede al telefono di ripubblicare tutto, poi rilegge gli stati. */
  suspend fun requestSync(): FluidWearEvent? {
    val event = send(SchoolWearEvents.RequestSync, ttlMillis = SchoolWearEvents.RequestSyncTtlMillis)
    refreshFromPhone()
    return event
  }

  private suspend fun <T> safely(what: String, block: suspend () -> T): T? = try {
    block()
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    Log.w(Tag, "$what non riuscita", e)
    null
  }
}
