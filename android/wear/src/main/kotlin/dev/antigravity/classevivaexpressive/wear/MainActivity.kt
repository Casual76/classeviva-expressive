package dev.antigravity.classevivaexpressive.wear

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchInstallerHost
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.ambient.rememberFluidAmbientState
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import dev.antigravity.fluidengine.wear.tiles.FluidTileAction
import kotlinx.coroutines.launch

/**
 * L'app dell'orologio. Una sola attività: la schermata è uno stato ([WearRoute]), scelto dall'extra [ExtraRoute] (Tile
 * e complicazioni) o dal deep-link `classeviva-wear://…`.
 *
 * A ogni ritorno in primo piano ([onStart], che copre anche il primo avvio) rilegge gli stati dal Data Layer e
 * riconsegna la coda del polso: è il momento in cui il telefono è più probabilmente vicino. Nello stesso momento saluta
 * il telefono con la versione installata (così sa se mandare un aggiornamento) e, se Android aspetta una conferma per
 * un aggiornamento già arrivato, la riapre.
 */
class MainActivity : ComponentActivity() {

  private lateinit var bridge: WatchBridge
  private val opening = WearOpening()
  private var route by mutableStateOf(WearRoute.Home)
  private val installer get() = (application as? WatchInstallerHost)?.watchInstaller

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    bridge = WatchBridge(this)
    // Se il sistema ha chiuso l'attività, si torna nella sezione lasciata e non in quella dell'intent di allora.
    route = WearRoute.parse(savedInstanceState?.getString(ExtraRoute)) ?: routeOf(intent)
    setContent {
      val ambient = rememberFluidAmbientState(this@MainActivity)
      CompositionLocalProvider(LocalFluidWearAmbient provides ambient) {
        FluidWearTheme(brand = ClassevivaWearBrand) {
          WearApp(bridge, installer, route, opening = opening.id, onNavigate = { route = it })
        }
      }
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    outState.putString(ExtraRoute, route.uri)
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    // singleTask può riaprire la stessa attività da una Tile, anche sulla stessa schermata.
    opening.renew()
    route = routeOf(intent)
  }

  override fun onRestart() {
    super.onRestart()
    opening.restarted()
  }

  override fun onStop() {
    opening.stopped()
    super.onStop()
  }

  override fun onStart() {
    super.onStart()
    lifecycleScope.launch { bridge.refreshFromPhone() }
    installer?.let { updates ->
      lifecycleScope.launch { updates.announce() }
      // Una conferma di Android rimasta in sospeso (notifica persa, schermo spento): l'app aperta la ripropone.
      updates.resumeConfirmation()
    }
    askNotificationPermissionOnce()
  }

  /** Le notifiche dell'aggiornamento (Wear OS 4+ le chiede): una volta sola, alla prima apertura. */
  private fun askNotificationPermissionOnce() {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
    val prefs = getSharedPreferences(PrefsName, MODE_PRIVATE)
    if (prefs.getBoolean(KeyAskedNotifications, false)) return
    prefs.edit { putBoolean(KeyAskedNotifications, true) }
    // Senza ActivityResult: l'esito non serve (le notifiche partono se c'e' il permesso), e l'API dei risultati vuole un
    // Fragment piu' recente di quello che una dipendenza porta nell'APK dell'orologio.
    runCatching { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), RequestNotifications) }
  }

  companion object {
    /** L'extra con l'URI della schermata da aprire (un valore di [WearRoute.uri]). */
    const val ExtraRoute: String = "dev.antigravity.classevivaexpressive.wear.ROUTE"
    private const val PrefsName = "wear_app"
    private const val KeyAskedNotifications = "asked_notifications"
    private const val RequestNotifications = 0x5746

    fun routeOf(intent: Intent?): WearRoute =
      WearRoute.parse(intent?.getStringExtra(ExtraRoute))
        // Il tasto «Apri» delle Tile: la sezione la scrive l'engine nel suo extra.
        ?: WearRoute.parse(intent?.getStringExtra(FluidTileAction.DeepLinkExtra))
        ?: WearRoute.parse(intent?.dataString)
        ?: oldTileRoute(intent?.component)
        ?: WearRoute.Home

    /** I due nomi a cui puntano le Tile disegnate prima della R39 (vedi il manifest). */
    private fun oldTileRoute(component: ComponentName?): WearRoute? = when (component?.className) {
      MainActivity::class.java.name + "Schedule" -> WearRoute.Schedule
      MainActivity::class.java.name + "Tasks" -> WearRoute.Tasks
      else -> null
    }
  }
}
