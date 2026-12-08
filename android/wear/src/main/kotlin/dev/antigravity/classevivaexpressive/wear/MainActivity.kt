package dev.antigravity.classevivaexpressive.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.ambient.rememberFluidAmbientState
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import kotlinx.coroutines.launch

/**
 * L'app dell'orologio. Una sola attività: la schermata è uno stato ([WearRoute]), scelto dall'extra [ExtraRoute] (Tile
 * e complicazioni) o dal deep-link `classeviva-wear://…`.
 *
 * A ogni ritorno in primo piano ([onStart], che copre anche il primo avvio) rilegge gli stati dal Data Layer e
 * riconsegna la coda del polso: è il momento in cui il telefono è più probabilmente vicino.
 */
class MainActivity : ComponentActivity() {

  private lateinit var bridge: WatchBridge
  private var route by mutableStateOf(WearRoute.Home)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    bridge = WatchBridge(this)
    route = routeOf(intent)
    setContent {
      val ambient = rememberFluidAmbientState(this@MainActivity)
      CompositionLocalProvider(LocalFluidWearAmbient provides ambient) {
        FluidWearTheme(brand = ClassevivaWearBrand) {
          WearApp(bridge = bridge, route = route, onNavigate = { route = it })
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    route = routeOf(intent)
  }

  override fun onStart() {
    super.onStart()
    lifecycleScope.launch { bridge.refreshFromPhone() }
  }

  companion object {
    /** L'extra con l'URI della schermata da aprire (un valore di [WearRoute.uri]). */
    const val ExtraRoute: String = "dev.antigravity.classevivaexpressive.wear.ROUTE"

    fun routeOf(intent: Intent?): WearRoute =
      WearRoute.parse(intent?.getStringExtra(ExtraRoute)) ?: WearRoute.parse(intent?.dataString) ?: WearRoute.Home
  }
}
