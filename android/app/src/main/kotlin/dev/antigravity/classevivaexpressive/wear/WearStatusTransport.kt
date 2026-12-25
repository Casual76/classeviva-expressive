package dev.antigravity.classevivaexpressive.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.Wearable
import dev.antigravity.fluidengine.wear.sync.FluidWearDataLayer
import dev.antigravity.fluidengine.wear.sync.FluidWearRole
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.sync.FluidWearSync
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Il trasporto degli stati verso l'orologio, ridotto a due verbi: cosi' [SchoolWearPublisher] e i
 * suoi test girano sulla JVM senza Play services.
 */
interface WearStatusTransport {
  suspend fun publish(status: FluidWearStatus): Boolean
  suspend fun withdraw(key: String): Boolean
}

/** Il ponte spento (`BuildConfig.WATCH_BRIDGE`): non c'e' nessun orologio a cui mandare o da cui ritirare. */
object NoWatchTransport : WearStatusTransport {
  override suspend fun publish(status: FluidWearStatus): Boolean = true
  override suspend fun withdraw(key: String): Boolean = true
}

/**
 * Il trasporto vero, sul Data Layer di Wear OS (`:engine-wear-sync` + `play-services-wearable`).
 *
 * Non lancia mai: su un telefono o tablet senza Play services (o senza l'API Wearable) ogni
 * chiamata fallisce in silenzio, e l'app non se ne accorge. Il client si crea solo alla prima
 * pubblicazione, mai all'avvio.
 */
class PlayServicesWearTransport(context: Context) : WearStatusTransport {
  private val appContext = context.applicationContext

  private val layer by lazy {
    FluidWearDataLayer(Wearable.getDataClient(appContext), FluidWearSync.get(appContext, FluidWearRole.Phone))
  }

  override suspend fun publish(status: FluidWearStatus): Boolean =
    absorbWearErrors(onError = ::logFailure) { layer.publish(status) }

  override suspend fun withdraw(key: String): Boolean =
    absorbWearErrors(onError = ::logFailure) { layer.withdraw(key) }

  private fun logFailure(error: Throwable) {
    // Solo il tipo: il messaggio di Play services puo' contenere il percorso (e quindi la chiave).
    Log.w(Tag, "Data Layer: ${error.javaClass.simpleName}")
  }

  private companion object {
    const val Tag = "SchoolWear"
  }
}

/**
 * Esegue [block] assorbendo ogni errore del trasporto: torna `true` se e' andato a buon fine.
 *
 * Una `CancellationException` si rilancia sempre quando a essere annullata e' la coroutine che
 * chiama (logout, processo che chiude). Un `Task` di Play services annullato da solo lancia
 * anch'esso una `CancellationException` mentre chi aspetta e' ancora vivo: quella si assorbe come
 * un errore qualunque, altrimenti fermerebbe per sempre il ciclo del publisher.
 */
internal suspend inline fun absorbWearErrors(
  noinline onError: (Throwable) -> Unit = {},
  block: () -> Unit,
): Boolean = try {
  block()
  true
} catch (cancel: CancellationException) {
  currentCoroutineContext().ensureActive()
  onError(cancel)
  false
} catch (error: Exception) {
  onError(error)
  false
} catch (linkage: LinkageError) {
  // Play services assente o di una versione che non ha la classe: mai un crash per l'orologio.
  onError(linkage)
  false
}
