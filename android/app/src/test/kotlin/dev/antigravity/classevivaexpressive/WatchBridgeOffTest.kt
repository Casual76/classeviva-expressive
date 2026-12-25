package dev.antigravity.classevivaexpressive

import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.EntryPointAccessors
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryRetryReceiver
import dev.antigravity.classevivaexpressive.wear.watchapp.WatchAppDestination
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.FluidPageNavigator
import dev.antigravity.fluidengine.ui.navigation.composable
import java.net.ProxySelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** L'app vera, col suo avvio e il suo grafo, ma senza rete. */
class OfflineApp : ClassevivaExpressiveApp() {
  override fun onCreate() {
    ProxySelector.setDefault(dev.antigravity.classevivaexpressive.qa.NowhereProxy)
    super.onCreate()
  }
}

/** Col ponte dell'orologio spento Play services non c'e' davvero: ne' nell'APK, ne' in queste prove. Niente lo deve cercare. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WatchBridgeOffTest {
  @Before fun onlyWithoutTheBridge() {
    assumeFalse(BuildConfig.WATCH_BRIDGE)
    assertThrows(ClassNotFoundException::class.java) { Class.forName("com.google.android.gms.wearable.Wearable") }
  }

  @Test @Config(application = OfflineApp::class)
  fun theAppStartsAndOldWatchLeftoversAreIgnored() {
    val app = RuntimeEnvironment.getApplication() as OfflineApp
    assertNotNull(app.workManagerConfiguration.workerFactory)
    assertNotNull(EntryPointAccessors.fromApplication(app, AppStartupEntryPoint::class.java).sessionStore())
    // Il «Riprova» di una notifica lasciata da una beta, e il lavoro d'invio: chiedono qui la consegna, e non c'e'.
    assertNull(app.watchDeliveryPhone)
    WatchDeliveryRetryReceiver().onReceive(app, shadowOf(WatchDeliveryRetryReceiver.retryIntent(app)).savedIntent)
  }
}

/** Una beta poteva essere chiusa sulla pagina «Orologio»: riaprendosi l'app deve ritrovarla, e tornare alle Impostazioni. */
class WatchPageRestoredTest : PageTest() {
  private lateinit var after: NavHostController

  /** Riapre l'app con le pagine che una beta aveva lasciato aperte, dalla Home in su. */
  private fun reopenWith(vararg pages: String) {
    val before = NavHostController(compose.activity).apply {
      navigatorProvider.addNavigator(FluidPageNavigator())
      setViewModelStore(ViewModelStore())
      graph = NavGraphBuilder(navigatorProvider, "home", null).apply {
        for (route in listOf("home", "settings", "lessons", WatchAppDestination.Name)) composable(route) { }
      }.build()
      for (page in pages) navigate(page)
    }
    val state = checkNotNull(before.saveState())
    show {
      val controller = rememberNavController()
      after = remember(controller) { controller.apply { restoreState(state) } }
      FluidNavHost(navController = after, startDestination = "home") {
        composable("home") { Text("Home prova") }
        composable("settings") { Text("Impostazioni prova") }
        composable("lessons") { Text("Orario prova") }
        watchPage(after)
      }
    }
  }

  private fun assertOnSettings() {
    assertShown("Impostazioni prova")
    assertEquals(listOf("home", "settings"), listOf(after.previousBackStackEntry?.destination?.route, after.currentDestination?.route))
  }

  @Test fun aSavedWatchPageBecomesTheSettings() {
    assumeFalse(BuildConfig.WATCH_BRIDGE)
    reopenWith("settings", WatchAppDestination.Name)
    assertOnSettings()
  }

  @Test fun aWatchPageUnderAnotherIsNotAnEmptyPageOnTheWayBack() {
    assumeFalse(BuildConfig.WATCH_BRIDGE)
    reopenWith("settings", WatchAppDestination.Name, "lessons")
    assertShown("Orario prova")
    compose.runOnUiThread { after.navigateUp() }
    advance(3_000)
    assertOnSettings()
  }
}
