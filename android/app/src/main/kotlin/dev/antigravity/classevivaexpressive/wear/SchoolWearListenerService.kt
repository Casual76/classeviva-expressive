package dev.antigravity.classevivaexpressive.wear

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.antigravity.fluidengine.wear.sync.FluidWearEvent
import dev.antigravity.fluidengine.wear.sync.FluidWearListenerService
import dev.antigravity.fluidengine.wear.sync.FluidWearRole

/** Il grafo Hilt per il servizio del Data Layer, senza `@AndroidEntryPoint`. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WearListenerEntryPoint {
  fun schoolWearEventHandler(): SchoolWearEventHandler
}

/**
 * Il servizio del Data Layer lato telefono: Play services lo avvia anche ad app chiusa quando il
 * polso salva un evento (`/fluid-wear/event/...`). Il registro, le consegne ripetute e la ricevuta
 * li fa [FluidWearListenerService]; qui si dice solo se l'evento e' salvato.
 */
class SchoolWearListenerService : FluidWearListenerService() {

  override val role: FluidWearRole = FluidWearRole.Phone

  private val handler: SchoolWearEventHandler by lazy {
    EntryPointAccessors.fromApplication(applicationContext, WearListenerEntryPoint::class.java).schoolWearEventHandler()
  }

  override suspend fun onEvent(event: FluidWearEvent): Boolean = handler.handle(event)
}
