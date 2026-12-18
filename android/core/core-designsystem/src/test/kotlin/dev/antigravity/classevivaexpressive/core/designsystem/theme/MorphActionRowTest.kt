package dev.antigravity.classevivaexpressive.core.designsystem.theme

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.width

/** La fila accanto a qualcosa che le lascia il posto, come i filtri dell'Agenda accanto al tasto del mese. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class MorphActionRowTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var diagnosticsWere = false
  private var extra by mutableStateOf(false)
  private var any by mutableStateOf(true)
  private var gap by mutableStateOf(8.dp)
  private var newLabel by mutableStateOf("Nuovo")
  private var besideTaps = 0

  @Before
  fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After
  fun stop() {
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long) {
    Snapshot.sendApplyNotifications()
    repeat((ms / 16).toInt()) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun show(direction: LayoutDirection = LayoutDirection.Ltr) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
          Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("line"), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(48.dp).testTag("beside").clickable { besideTaps++ })
            MorphActionRow(gap = gap) {
              if (extra) FluidGlassButton(newLabel, onClick = {}, modifier = Modifier.morphId("extra"))
              if (any) FluidGlassButton("Fisso", onClick = {}, modifier = Modifier.morphId("still"))
            }
          }
        }
      }
    }
    advance(1_000)
  }

  private fun still(): Rect = FluidGlassContainerDiagnostics.lastRest.single { it.id == "still" }.bounds

  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

  private fun assertTheNeighbourStaysStill() {
    val glass = still()
    val screen = compose.onNodeWithText("Fisso").fetchSemanticsNode().boundsInRoot
    extra = true
    advance(64)
    val born = FluidGlassContainerDiagnostics.lastJourney.single { it.toId == "extra" }
    assertEquals("BornFromNeighbour", born.change)
    assertEquals("still", born.bornFromId)
    advance(2_000)
    assertEquals("nel vetro", glass, still())
    assertEquals("sullo schermo", screen, compose.onNodeWithText("Fisso").fetchSemanticsNode().boundsInRoot)
    extra = false
    advance(2_000)
    assertEquals("nel vetro, tornando", glass, still())
  }

  @Test
  fun theNeighbourStaysStillWhileAButtonIsBorn() {
    show()
    assertTheNeighbourStaysStill()
  }

  @Test
  fun theNeighbourStaysStillInRightToLeft() {
    show(LayoutDirection.Rtl)
    assertTheNeighbourStaysStill()
  }

  private fun button(text: String): Rect? =
    compose.onAllNodesWithText(text).fetchSemanticsNodes().singleOrNull()?.boundsInRoot

  /** Chi sta accanto si stringe e si allarga **nello stesso fotogramma** dei tasti, ne' prima ne' dopo. */
  private fun assertWhatIsBesideGivesWay(direction: LayoutDirection = LayoutDirection.Ltr) {
    show(direction)
    val alone = bounds("beside")
    val height = bounds("line").height
    val wrong = mutableListOf<String>()
    fun gap(): Float {
      val buttons = listOfNotNull(button("Nuovo"), button("Fisso"))
      val beside = bounds("beside")
      return if (direction == LayoutDirection.Ltr) buttons.minOf { it.left } - beside.right else beside.left - buttons.maxOf { it.right }
    }
    val room = gap()
    assertTrue("c'e' aria fra i due: $room", room >= 0f)
    for (born in listOf(true, false, true, false)) {
      extra = born
      repeat(30) { frame ->
        advance(16)
        val buttonThere = button("Nuovo") != null
        if (buttonThere != born) wrong += "$born, fotogramma $frame: tasto $buttonThere"
        if (gap() != room) wrong += "$born, fotogramma $frame: distanza ${gap()} invece di $room"
        if (bounds("line").height != height) wrong += "$born, fotogramma $frame: altezza ${bounds("line").height}"
      }
      compose.onNodeWithTag("beside").performClick()
    }
    assertEquals(wrong.take(6).joinToString("\n"), 0, wrong.size)
    assertEquals("tornato com'era", alone, bounds("beside"))
    assertEquals("i tocchi arrivano a chi sta accanto", 4, besideTaps)
  }

  /** La distanza dal vicino c'e' solo coi tasti, e non sposta il punto da cui parte il contenitore. */
  private fun assertTheGapBelongsToTheButtons(direction: LayoutDirection = LayoutDirection.Ltr) {
    show(direction)
    val glass = still()
    val beside = bounds("beside")
    val button = button("Fisso")!!
    val room = if (direction == LayoutDirection.Ltr) button.left - beside.right else beside.left - button.right
    assertEquals("8 dp", with(compose.density) { 8.dp.toPx() }, room, 1f)
    gap = 0.dp
    advance(1_000)
    assertEquals("nel vetro", glass, still())
    assertEquals("sullo schermo", button, button("Fisso"))
    any = false
    advance(16)
    val line = bounds("line")
    assertEquals("senza tasti chi sta accanto ha tutta la riga", line.width, bounds("beside").width, 1f)
    gap = 8.dp
    advance(1_000)
    assertEquals("nemmeno la distanza", line.width, bounds("beside").width, 1f)
  }

  @Test
  fun theGapBelongsToTheButtons() = assertTheGapBelongsToTheButtons()

  @Test
  fun theGapBelongsToTheButtonsInRightToLeft() = assertTheGapBelongsToTheButtons(LayoutDirection.Rtl)

  /** Anche in una riga che scorre, dove la fila non ha un limite di larghezza, la distanza c'e' solo coi tasti. */
  @Test
  fun theGapBelongsToTheButtonsInARowThatScrolls() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.width(100.dp).height(48.dp).testTag("beside"))
          MorphActionRow(gap = gap) {
            if (any) FluidGlassButton("Fisso", onClick = {}, modifier = Modifier.morphId("still"))
          }
          Box(Modifier.width(10.dp).height(48.dp).testTag("after"))
        }
      }
    }
    advance(1_000)
    val eight = with(compose.density) { 8.dp.toPx() }
    assertEquals(eight, button("Fisso")!!.left - bounds("beside").right, 1f)
    any = false
    advance(1_000)
    assertEquals("senza tasti niente distanza", bounds("beside").right, bounds("after").left, 1f)
  }

  /** Un nome troppo lungo (o il testo al 200%): si stringe il tasto, la fila non esce dalla riga. */
  @Test
  fun aButtonTooWideNeverLeavesTheLine() {
    newLabel = "Un tasto con un nome lungo che da solo riempirebbe gia' tutta la riga e anche di piu'"
    extra = true
    any = false
    show()
    val line = bounds("line")
    val button = button(newLabel)!!
    assertTrue("$button dentro $line", button.width > 0f && button.left >= line.left && button.right <= line.right)
  }

  @Test
  fun whatIsBesideGivesWayAtOnce() = assertWhatIsBesideGivesWay()

  @Test
  fun whatIsBesideGivesWayAtOnceInRightToLeft() = assertWhatIsBesideGivesWay(LayoutDirection.Rtl)

  @Test
  fun whatIsBesideGivesWayAtOnceWithTheOldGlass() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    assertWhatIsBesideGivesWay()
  }

  @Test
  @Config(sdk = [31])
  fun whatIsBesideGivesWayAtOnceBeforeAndroid13() = assertWhatIsBesideGivesWay()
}
