package dev.antigravity.classevivaexpressive.core.designsystem.theme

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import java.time.LocalDate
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
  private var label by mutableStateOf(WeekLabel("14 – 20 dicembre"))
  private var width by mutableStateOf(368)
  private var scale by mutableStateOf(1f)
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
    scale = fontScale
    compose.mainClock.autoAdvance = false
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) {
        val density = LocalDensity.current
        CompositionLocalProvider(
          LocalDensity provides Density(density.density, scale),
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
            modifier = Modifier.padding(horizontal = 16.dp).width(width.dp),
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

  private fun labelBounds(): Rect = compose.onNodeWithText(label.text).fetchSemanticsNode().boundsInRoot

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
    width = 288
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

  /** Il posto delle frecce dentro il contenitore di vetro: e' quello che l'engine usa per il viaggio. */
  private fun arrowsInTheGlass(): Rect =
    FluidGlassContainerDiagnostics.lastRest.single { it.id == PeriodNavigatorIds.Arrows }.bounds

  /**
   * Sullo schermo le frecce erano ferme, ma nel contenitore no: cresceva verso l'inizio e per l'engine si spostavano di
   * tutta la larghezza di «Oggi». Il vetro partiva da li' e tornava al suo posto, sotto il dito (Alessio, S25, 17/12).
   */
  private fun assertTheArrowsDoNotTravel() {
    val before = arrowsInTheGlass()
    for (toCurrent in listOf(false, true)) {
      go(toCurrent)
      advance(2_000)
      assertEquals("le frecce non viaggiano", before, arrowsInTheGlass())
    }
  }

  @Test
  fun theArrowsDoNotTravelWhileTodayIsBorn() {
    show()
    assertTheArrowsDoNotTravel()
  }

  @Test
  fun theArrowsDoNotTravelInRightToLeft() {
    show(direction = LayoutDirection.Rtl)
    assertTheArrowsDoNotTravel()
  }

  @Test
  @Config(qualifiers = "w320dp-h800dp-xhdpi")
  fun theArrowsDoNotTravelUnderTheDate() {
    width = 288
    show(fontScale = 2f)
    assertTheArrowsDoNotTravel()
  }

  /** Le larghezze utili dei telefoni da 360 a 430 dp, e quella piu' stretta. */
  private val phones = listOf(288, 320, 340, 353, 371, 372, 390, 398)

  @Test
  @Config(qualifiers = "w900dp-h900dp-xhdpi")
  fun theArrowsDoNotMoveWhileWalkingAWholeSchoolYear() {
    show()
    val moved = mutableListOf<String>()
    for (size in listOf(1f, 1.3f, 2f)) {
      scale = size
      for (wide in phones) {
        width = wide
        var last: Rect? = null
        repeat(52) { back ->
          val monday = LocalDate.of(2026, 12, 14).minusWeeks(back.toLong())
          label = weekLabel(monday, monday.plusDays(6), LocalDate.of(2026, 12, 17))
          current = back == 0
          Snapshot.sendApplyNotifications()
          advance(32)
          val now = arrow("Settimana precedente")
          if (last != null && last != now) moved += "testo $size, $wide dp, «${label.text}»: $last -> $now"
          last = now
        }
      }
    }
    assertEquals(moved.joinToString("\n"), 0, moved.size)
  }

  /** Dove la riga sta per diventare due, il posto piu' delicato: li' le settimane piu' lunghe non vanno a capo. */
  @Test
  @Config(qualifiers = "w900dp-h900dp-xhdpi")
  fun theArrowsDoNotMoveWhereTheRowIsAboutToSplit() {
    show()
    val thisYear = LocalDate.of(2026, 12, 17)
    val weeks = (0L..130L).map { LocalDate.of(2026, 12, 14).minusWeeks(it) }.map { weekLabel(it, it.plusDays(6), thisYear) } +
      weekLabel(LocalDate.of(2029, 9, 24), LocalDate.of(2029, 9, 30), LocalDate.of(2029, 10, 1))
    val longest = weeks.distinct().sortedByDescending { it.text.length }.take(24)
    fun settle(wide: Int, week: WeekLabel): Rect {
      width = wide
      label = week
      Snapshot.sendApplyNotifications()
      advance(32)
      return arrow("Settimana precedente")
    }
    val moved = mutableListOf<String>()
    for (size in listOf(1f, 1.15f, 1.5f, 1.8f, 2f)) {
      scale = size
      var stacked = 200
      var inline = 880
      while (inline - stacked > 1) {
        val middle = (inline + stacked) / 2
        if (settle(middle, longest.first()).top < labelBounds().bottom) inline = middle else stacked = middle
      }
      for (wide in listOf(stacked, inline)) {
        val still = settle(wide, longest.first())
        for (week in longest) {
          val now = settle(wide, week)
          if (now != still) moved += "testo $size, $wide dp, «${week.text}»: $still -> $now"
        }
      }
    }
    assertEquals(moved.joinToString("\n"), 0, moved.size)
  }

  /** Con un altro carattere una settimana puo' venire un po' piu' lunga di quelle previste: le frecce non lo sentono. */
  @Test
  @Config(qualifiers = "w900dp-h900dp-xhdpi")
  fun aWeekALittleLongerThanExpectedDoesNotMoveTheArrows() {
    show()
    val usual = WeekLabel("14 – 20 dicembre")
    val longer = WeekLabel("30 apr – 6 mag ’29.")
    val moved = mutableListOf<String>()
    for (size in listOf(1f, 2f)) {
      scale = size
      for (wide in 140..640 step 3) {
        width = wide
        val places = listOf(usual, longer).map { week ->
          label = week
          Snapshot.sendApplyNotifications()
          advance(32)
          arrow("Settimana precedente")
        }
        if (places.distinct().size > 1) moved += "testo $size, $wide dp: $places"
      }
    }
    assertEquals(moved.joinToString("\n"), 0, moved.size)
  }

  @Test
  @Config(qualifiers = "w900dp-h900dp-xhdpi")
  fun theArrowsDoNotMoveWhenTodayAppearsAtAnyWidth() {
    show()
    val moved = mutableListOf<String>()
    for (size in listOf(1f, 1.3f, 1.5f, 2f)) {
      scale = size
      for (wide in 270..560 step 5) {
        width = wide
        current = true
        Snapshot.sendApplyNotifications()
        advance(32)
        val before = arrow("Settimana precedente")
        current = false
        Snapshot.sendApplyNotifications()
        advance(32)
        val after = arrow("Settimana precedente")
        if (before != after) moved += "testo $size, $wide dp: $before -> $after"
      }
    }
    assertEquals(moved.joinToString("\n"), 0, moved.size)
  }

  @Test
  fun onACommonPhoneTheDateAndTheButtonsShareTheRow() {
    show()
    val date = labelBounds()
    val arrow = arrow("Settimana precedente")
    assertTrue("$date $arrow", arrow.top < date.bottom && date.right < arrow.left)
  }

  @Test
  fun talkBackSaysTheShortMonthsInFull() {
    label = weekLabel(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 17))
    show()
    compose.onNodeWithContentDescription("30 novembre – 6 dicembre").assertExists()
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
