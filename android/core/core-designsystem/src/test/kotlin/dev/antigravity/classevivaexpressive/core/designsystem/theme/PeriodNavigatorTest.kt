package dev.antigravity.classevivaexpressive.core.designsystem.theme

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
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

/**
 * «Oggi» non compare dal niente: nasce dalle frecce quando si lascia il periodo di oggi e ci rientra quando ci si torna,
 * e le frecce restano sotto il dito.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class PeriodNavigatorTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var diagnosticsWere = false
  private var current by mutableStateOf(true)
  private var label by mutableStateOf("14 – 20 dicembre")
  private var today = 0
  private var previous = 0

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
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun show(
    fontScale: Float = 1f,
    direction: LayoutDirection = LayoutDirection.Ltr,
    canGoNext: Boolean = true,
  ) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) {
        val density = LocalDensity.current
        CompositionLocalProvider(
          LocalDensity provides Density(density.density, fontScale),
          LocalLayoutDirection provides direction,
        ) {
          PeriodNavigator(
            label = label,
            previousLabel = "Settimana precedente",
            nextLabel = "Settimana successiva",
            isCurrent = current,
            onPrevious = { previous++ },
            onNext = {},
            onToday = { today++ },
            canGoNext = canGoNext,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          )
        }
      }
    }
    advance(1_000)
  }

  private fun go(toCurrent: Boolean) {
    current = toCurrent
    Snapshot.sendApplyNotifications()
    advance(64)
  }

  private fun arrow(description: String): Rect =
    compose.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot

  private fun labelBounds(): Rect = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot

  private fun todayBounds(): Rect = compose.onNodeWithText("Oggi").fetchSemanticsNode().boundsInRoot

  @Test
  fun todayIsBornFromTheArrowsAndMergesBackIntoThem() {
    show()
    assertEquals(0, compose.onAllNodesWithText("Oggi").fetchSemanticsNodes().size)
    assertEquals("la prima misura non viaggia", 0L, FluidGlassContainerDiagnostics.totalJourneys)

    go(toCurrent = false)
    val born = FluidGlassContainerDiagnostics.lastJourney.single { it.toId == PeriodNavigatorIds.Today }
    assertEquals("BornFromNeighbour", born.change)
    assertEquals(PeriodNavigatorIds.Arrows, born.bornFromId)
    advance(1_000)
    compose.onNodeWithText("Oggi").performClick()
    assertEquals(1, today)

    go(toCurrent = true)
    val merged = FluidGlassContainerDiagnostics.lastJourney.single { it.fromId == PeriodNavigatorIds.Today }
    assertEquals("MergeIntoNeighbour", merged.change)
    assertEquals(PeriodNavigatorIds.Arrows, merged.mergesIntoId)
    advance(1_000)
    assertEquals(0, compose.onAllNodesWithText("Oggi").fetchSemanticsNodes().size)
    assertEquals(0L, FluidGlassContainerDiagnostics.totalOrderWarnings)
  }

  private fun assertTheArrowsStayUnderTheFinger(direction: LayoutDirection = LayoutDirection.Ltr) {
    val before = arrow("Settimana precedente") to arrow("Settimana successiva")
    val labelBefore = labelBounds()
    go(toCurrent = false)
    advance(1_000)
    assertEquals(before, arrow("Settimana precedente") to arrow("Settimana successiva"))
    assertEquals("la data non si sposta e non va a capo", labelBefore, labelBounds())
    val today = todayBounds()
    val date = labelBounds()
    val arrows = if (direction == LayoutDirection.Ltr) before.first else before.second
    if (direction == LayoutDirection.Ltr) {
      assertTrue("«Oggi» sta prima delle frecce: $today $arrows", today.right <= arrows.left)
    } else {
      assertTrue("«Oggi» sta prima delle frecce: $today", today.left >= before.first.right)
    }
    assertTrue("«Oggi» non copre la data: $today $date", !today.overlaps(date))
  }

  @Test
  fun theArrowsDoNotMoveWhenTodayAppears() {
    show()
    assertTheArrowsStayUnderTheFinger()
  }

  @Test
  @Config(qualifiers = "w320dp-h800dp-xhdpi")
  fun theArrowsDoNotMoveOnANarrowPhoneWithTheTextAtTwoHundredPercent() {
    show(fontScale = 2f)
    assertTheArrowsStayUnderTheFinger()
    val date = labelBounds()
    assertTrue("con poco posto i tasti vanno sotto la data", arrow("Settimana precedente").top >= date.bottom)
  }

  @Test
  fun theArrowsDoNotMoveInRightToLeft() {
    show(direction = LayoutDirection.Rtl)
    assertTheArrowsStayUnderTheFinger(LayoutDirection.Rtl)
  }

  @Test
  fun theNextArrowTurnsOffWhenThereIsNothingAhead() {
    show(canGoNext = false)
    compose.onNodeWithContentDescription("Settimana successiva").assertIsNotEnabled()
    compose.onNodeWithContentDescription("Settimana precedente").performClick()
    advance(64)
    assertEquals(1, previous)
  }
}
