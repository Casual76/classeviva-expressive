package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.fluidengine.wear.sync.FluidWearListenerService
import dev.antigravity.fluidengine.wear.sync.FluidWearRole
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus

/**
 * Il servizio del Data Layer dell'orologio: tiene gli stati del telefono (anche ad app chiusa), chiude la coda del polso
 * con le ricevute e chiede a Tile e complicazioni di ridisegnarsi quando qualcosa cambia.
 *
 * Le ricevute arrivano nello stesso [dev.antigravity.fluidengine.wear.sync.FluidWearSync] del processo che l'app osserva
 * (`outbox.deliveries`), quindi «In coda» diventa «Registrato» sullo schermo senza altro da fare qui.
 */
class WatchWearListenerService : FluidWearListenerService() {

  override val role: FluidWearRole = FluidWearRole.Watch

  override suspend fun onStatusChanged(status: FluidWearStatus) {
    WatchSurfaces.refresh(this)
  }

  override suspend fun onStatusRemoved(key: String) {
    WatchSurfaces.refresh(this)
  }
}
