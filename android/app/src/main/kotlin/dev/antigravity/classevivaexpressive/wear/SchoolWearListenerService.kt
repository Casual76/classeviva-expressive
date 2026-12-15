package dev.antigravity.classevivaexpressive.wear

import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.MessageEvent
import dev.antigravity.fluidengine.wear.sync.FluidWearPaths
import kotlinx.coroutines.Dispatchers
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.antigravity.fluidengine.wear.sync.FluidWearEvent
import dev.antigravity.fluidengine.wear.sync.FluidWearListenerService
import dev.antigravity.fluidengine.wear.sync.FluidWearRole
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryPhone
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Il grafo Hilt per il servizio del Data Layer, senza `@AndroidEntryPoint`. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WearListenerEntryPoint {
  fun publisher(): SchoolWearPublisher
  fun schoolWearEventHandler(): SchoolWearEventHandler
  fun watchDeliveryPhone(): WatchDeliveryPhone
}

/**
 * Il servizio del Data Layer lato telefono: Play services lo avvia anche ad app chiusa quando il
 * polso salva un evento (`/fluid-wear/event/...`). Il registro, le consegne ripetute e la ricevuta
 * li fa [FluidWearListenerService]; qui si dice solo se l'evento e' salvato.
 *
 * Porta anche i messaggi della consegna dell'app orologio (il saluto con la versione, gli stati dell'installazione):
 * vanno a [WatchDeliveryPhone], che decide se mandare un aggiornamento.
 */
class SchoolWearListenerService : FluidWearListenerService() {

  override val role: FluidWearRole = FluidWearRole.Phone

  private val handler: SchoolWearEventHandler by lazy {
    EntryPointAccessors.fromApplication(applicationContext, WearListenerEntryPoint::class.java).schoolWearEventHandler()
  }

  private fun rememberNode(node: String) = runBlocking(Dispatchers.IO) {
    absorbWearErrors {
      EntryPointAccessors.fromApplication(applicationContext, WearListenerEntryPoint::class.java).publisher().seen(node)
    }
  }

  override fun onDataChanged(dataEvents: DataEventBuffer) {
    dataEvents.firstOrNull { it.dataItem.uri.path?.startsWith(FluidWearPaths.EventPrefix) == true }
      ?.dataItem?.uri?.host?.let(::rememberNode)
    super.onDataChanged(dataEvents)
  }

  override suspend fun onEvent(event: FluidWearEvent): Boolean = handler.handle(event)

  override fun onMessageReceived(event: MessageEvent) {
    rememberNode(event.sourceNodeId)
    val delivery = EntryPointAccessors.fromApplication(applicationContext, WearListenerEntryPoint::class.java).watchDeliveryPhone()
    val job = delivery.dispatch(event.sourceNodeId, event.path, event.data ?: ByteArray(0))
      ?: return super.onMessageReceived(event)
    // Il lavoro va avanti nello scope della consegna; qui si tiene vivo il servizio mentre parte.
    runBlocking { withTimeoutOrNull(HoldMillis) { job.join() } }
  }

  private companion object {
    const val HoldMillis = 9_000L
  }
}
