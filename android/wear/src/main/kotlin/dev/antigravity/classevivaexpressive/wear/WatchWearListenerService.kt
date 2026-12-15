package dev.antigravity.classevivaexpressive.wear

import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchInstallerHost
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchSelfInstaller
import dev.antigravity.fluidengine.wear.sync.FluidWearListenerService
import dev.antigravity.fluidengine.wear.sync.FluidWearRole
import com.google.android.gms.wearable.DataEventBuffer
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Il servizio del Data Layer dell'orologio: tiene gli stati del telefono (anche ad app chiusa), chiude la coda del polso
 * con le ricevute e chiede a Tile e complicazioni di ridisegnarsi quando qualcosa cambia.
 *
 * Le ricevute arrivano nello stesso [dev.antigravity.fluidengine.wear.sync.FluidWearSync] del processo che l'app osserva
 * (`outbox.deliveries`), quindi «In coda» diventa «Registrato» sullo schermo senza altro da fare qui.
 *
 * Porta anche la consegna dell'app (`:wear-delivery`): i messaggi del telefono (saluto chiesto, offerta) e il canale
 * dell'APK vanno all'installatore dell'Application.
 */
class WatchWearListenerService : FluidWearListenerService() {

  override val role: FluidWearRole = FluidWearRole.Watch

  private val installer: WatchSelfInstaller?
    get() = (application as? WatchInstallerHost)?.watchInstaller

  override fun onDataChanged(dataEvents: DataEventBuffer) {
    // Un solo salvataggio e un solo ridisegno per blocco, inclusi i ritiri.
    runBlocking { WatchBridge(this@WatchWearListenerService).accept(dataEvents) }
  }

  override fun onMessageReceived(event: MessageEvent) {
    val installer = installer?.takeIf { it.handles(event.path) } ?: return super.onMessageReceived(event)
    val node = event.sourceNodeId
    val path = event.path
    val data = event.data ?: ByteArray(0)
    hold(installer.launch { onMessage(node, path, data) })
  }

  override fun onChannelOpened(channel: ChannelClient.Channel) {
    val installer = installer?.takeIf { it.handles(channel.path) } ?: return super.onChannelOpened(channel)
    hold(installer.launch { onChannelOpened(channel) })
  }

  override fun onInputClosed(channel: ChannelClient.Channel, closeReason: Int, appSpecificErrorCode: Int) {
    val installer = installer?.takeIf { it.handles(channel.path) }
      ?: return super.onInputClosed(channel, closeReason, appSpecificErrorCode)
    hold(installer.launch { onInputClosed(channel, closeReason) })
  }

  /** Tiene vivo il servizio mentre il lavoro parte; non lo annulla se ci mette di piu' (va avanti nello scope suo). */
  private fun hold(job: Job) {
    runBlocking { withTimeoutOrNull(HoldMillis) { job.join() } }
  }

  private companion object {
    const val HoldMillis = 9_000L
  }
}
