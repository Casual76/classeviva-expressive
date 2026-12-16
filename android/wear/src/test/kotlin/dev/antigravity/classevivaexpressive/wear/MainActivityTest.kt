package dev.antigravity.classevivaexpressive.wear

import android.app.Application
import android.content.Intent
import android.os.Bundle
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers

/** Le regole di [WearOpening] collegate davvero all'attività: schermo spento, Tile, menu delle app, processo chiuso. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "it-rIT-w227dp-h227dp-round-watch-xhdpi")
class MainActivityTest {
  private val app = RuntimeEnvironment.getApplication()
  private val controller = launch(null)
  private val activity get() = controller.get()

  private fun launch(state: Bundle?) =
    Robolectric.buildActivity(MainActivity::class.java, mainActivityIntent(app)).create(state).start().resume()

  private fun opening() = ReflectionHelpers.getField<WearOpening>(activity, "opening").id
  private fun route(of: MainActivity = activity) = ReflectionHelpers.callInstanceMethod<WearRoute>(of, "getRoute")
  private fun go(route: WearRoute) = ReflectionHelpers.callInstanceMethod<Unit>(
    activity, "setRoute", ReflectionHelpers.ClassParameter.from(WearRoute::class.java, route),
  )

  private fun away(seconds: Long, intent: Intent? = null) {
    controller.pause().stop()
    ShadowSystemClock.advanceBy(Duration.ofSeconds(seconds))
    intent?.let(controller::newIntent)
    controller.restart().start().resume()
  }

  @Test
  fun `meno di due minuti a schermo spento non sono una nuova apertura`() {
    go(WearRoute.Tasks)
    val before = opening()
    away(seconds = 119)
    assertEquals(before, opening())
    assertEquals(WearRoute.Tasks, route())
  }

  @Test
  fun `dopo due minuti la sezione resta ma le liste ripartono`() {
    go(WearRoute.Tasks)
    val before = opening()
    away(seconds = 121)
    assertNotEquals(before, opening())
    assertEquals(WearRoute.Tasks, route())
  }

  @Test
  fun `Tile e menu delle app aprono sempre da capo`() {
    go(WearRoute.Grades)
    val before = opening()
    away(seconds = 1, mainActivityIntent(app, WearRoute.Tasks))
    val fromTile = opening()
    assertNotEquals(before, fromTile)
    assertEquals(WearRoute.Tasks, route())
    away(seconds = 1, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(app, MainActivity::class.java))
    assertNotEquals(fromTile, opening())
    assertEquals(WearRoute.Home, route())
  }

  @Test
  fun `se il sistema ricrea l'attivita si torna nella stessa sezione`() {
    go(WearRoute.Tasks)
    val state = Bundle()
    controller.pause().stop().saveInstanceState(state)
    assertEquals(WearRoute.Tasks, route(launch(state).get()))
  }
}
