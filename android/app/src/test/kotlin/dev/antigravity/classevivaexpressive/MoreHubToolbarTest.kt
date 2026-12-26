package dev.antigravity.classevivaexpressive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.feature.lessons.LessonsRoute
import dev.antigravity.classevivaexpressive.feature.lessons.LessonsViewModel
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.page.FluidPageTransition
import dev.antigravity.fluidengine.ui.page.FluidPeerMove
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * «Altro» era l'unica scheda senza tasti in alto: da Home «Aggiorna» spariva e, aprendo l'Orario, ricompariva dal
 * niente. Adesso resta al suo posto di pagina in pagina, e gli altri tasti nascono da lui.
 */
class MoreHubToolbarTest : PageTest() {
  private var diagnosticsWere = false
  private lateinit var nav: NavHostController
  private var refreshed = 0
  private var refreshing by mutableStateOf(false)
  private var syncStatus by mutableStateOf(SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = 1_000L))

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

  @Composable
  private fun App() {
    nav = rememberNavController()
    val peer = remember {
      FluidPeerMove<NavBackStackEntry> { from, to ->
        peerDirection(normalizeRoute(from.destination.route), normalizeRoute(to.destination.route))
      }
    }
    FluidNavHost(navController = nav, startDestination = "home", peer = peer) {
      composable("home") {
        FluidScreen(title = "Ciao", toolbar = { button("refresh", FluidIcons.Refresh, "Aggiorna", onClick = {}) }) {}
      }
      composable("more") { More() }
      composable("lessons", transition = FluidPageTransition.Expand) {
        LessonsRoute(onBack = { nav.popBackStack() }, viewModel = lessons)
      }
    }
  }

  @Composable
  private fun More() = MoreHubScreen(
    onOpenBugReport = {}, onOpenLessons = { nav.navigate("lessons") }, onOpenAbsences = {}, onOpenMaterials = {},
    onOpenSettings = {}, onOpenNotes = {}, onOpenHomework = {}, onOpenDocuments = {}, onOpenProfessors = {},
    onOpenStudentScore = {}, onOpenAnalytics = {},
    syncStatus = syncStatus,
    isRefreshing = refreshing,
    onRefresh = {
      refreshed++
      refreshing = true
    },
  )

  private val lessons = LessonsViewModel(
    mockk<LessonsRepository>(relaxed = true).also {
      every { it.observeLessons() } returns flowOf(
        listOf(Lesson(id = "l", subject = "Storia", date = LocalDate.now().toString(), time = "08:00", durationMinutes = 60)),
      )
      every { it.observeTimetableTemplate() } returns flowOf(TimetableTemplate())
    },
  )

  /** Cosa e' successo al vetro di «Aggiorna» andando a [route]: vuoto se e' rimasto dov'era. */
  private fun journeyOfRefresh(route: String?): List<String> {
    val before = FluidGlassContainerDiagnostics.totalJourneys
    compose.runOnUiThread { if (route == null) nav.popBackStack() else nav.navigate(route) }
    advance(1_500)
    if (FluidGlassContainerDiagnostics.totalJourneys == before) return emptyList()
    return FluidGlassContainerDiagnostics.lastJourney
      .filter { "(refresh#" in "${it.fromId} ${it.toId}" }
      .map { it.change }
      .filterNot { it == "Matched" || it == "Identity" }
  }

  private fun assertRefreshNeverLeaves() {
    show { App() }
    assertEquals("Home → Altro", emptyList<String>(), journeyOfRefresh("more"))
    assertEquals("in Altro", 1, buttons("Aggiorna"))
    assertEquals("Altro → Orario", emptyList<String>(), journeyOfRefresh("lessons"))
    assertEquals("Orario → Altro", emptyList<String>(), journeyOfRefresh(null))
  }

  @Test
  fun theSameRefreshButtonStaysFromHomeToThePagesOfAltro() = assertRefreshNeverLeaves()

  @Test
  fun aFirstLogin429IsVisibleWithoutOpeningSyncDetails() {
    syncStatus = SyncStatus(
      state = SyncState.ERROR, tooManyRequests = true, message = "I dati aggiornati non sono ancora arrivati.",
    )
    show { More() }
    assertShown("I dati aggiornati non sono ancora arrivati.")
    assertEquals(0, refreshed)
  }

  @Test
  fun altroRefreshesFromItsButton() {
    show { More() }
    tap("Aggiorna")
    assertEquals(1, refreshed)
  }

  private fun pull() {
    compose.onRoot().performTouchInput { swipeDown(startY = 300f, endY = 1_500f, durationMillis = 400) }
    advance(1_500)
  }

  @Test
  fun altroRefreshesWhenPulledAndIsReadyForTheNextPull() {
    show { More() }
    pull()
    assertEquals(1, refreshed)
    refreshing = false
    advance(1_500)
    pull()
    assertEquals("finito il primo se ne puo' chiedere un altro", 2, refreshed)
  }

  @Test
  fun retryingFromTheSyncDetailsRefreshesAltro() {
    syncStatus = SyncStatus(state = SyncState.ERROR, message = "offline")
    show { More() }
    tap("Sincronizzazione non riuscita")
    tap("Riprova adesso")
    assertEquals(1, refreshed)
  }

  @Test
  fun theBarOfAltroSaysHowTheSyncWent() {
    show { More() }
    assertShown("Sincronizzazione completata")
    syncStatus = SyncStatus(state = SyncState.ERROR, message = "offline")
    advance(1_000)
    assertShown("Sincronizzazione non riuscita")
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun onATabletTheSameRefreshButtonStays() = assertRefreshNeverLeaves()
}
