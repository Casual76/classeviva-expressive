package dev.antigravity.classevivaexpressive

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaViewMode
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkDetail
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.RepositoryRefreshMetadata
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.ViewPreferencesRepository
import dev.antigravity.classevivaexpressive.feature.agenda.AgendaDetailRoute
import dev.antigravity.classevivaexpressive.feature.agenda.AgendaRoute
import dev.antigravity.classevivaexpressive.feature.agenda.AgendaViewModel
import dev.antigravity.classevivaexpressive.feature.communications.CommunicationsRoute
import dev.antigravity.classevivaexpressive.feature.communications.CommunicationsViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.DocumentDetailRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DocumentsViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.HomeworkDetailRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.HomeworkViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.MaterialDetailRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.MaterialsRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.MaterialsViewModel
import dev.antigravity.classevivaexpressive.feature.lessons.LessonsRoute
import dev.antigravity.classevivaexpressive.feature.lessons.LessonsViewModel
import dev.antigravity.classevivaexpressive.feature.lessons.ProfessorDetailRoute
import dev.antigravity.classevivaexpressive.feature.lessons.ProfessorsViewModel
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** I tasti che le pagine hanno ceduto alla barra in alto, al vicino o alla capsula: ci sono tutti e si raggiungono. */
class PageActionsTest : PageTest() {

  private val today: LocalDate = LocalDate.now()

  // Il pannello accanto, su un tablet.

  private fun pane(id: String, detail: @Composable (String) -> Unit) {
    show {
      AdaptiveListDetail(
        ambient = FeatureIdentity.Materials.ambient(),
        emptyTitle = "Niente aperto",
        emptyMessage = "Scegli una riga.",
        emptyIcon = FluidIcons.Forum,
        onOpenPage = {},
        list = { _, _, onOpen -> FluidButton(text = "Apri la riga", onClick = { onOpen(id) }) },
        detail = detail,
      )
    }
    tap("Apri la riga")
  }

  private fun assertThePaneCloses() {
    tap("Chiudi il dettaglio")
    assertShown("Niente aperto")
  }

  private fun materials() = MaterialsViewModel(
    mockk<MaterialsRepository>(relaxed = true).also {
      every { it.observeMaterials() } returns flowOf(listOf(material))
      every { it.observeMaterialsRefreshMetadata() } returns flowOf(RepositoryRefreshMetadata())
    },
  )

  private val material = MaterialItem(
    id = "m1", teacherId = "t1", teacherName = "Rossi Anna", folderId = "f1", folderName = "Dispense",
    title = "Le derivate", objectId = "o1", objectType = "file", sharedAt = "2026-12-01",
    capabilityState = CapabilityState(),
  )

  private fun documents() = DocumentsViewModel(
    mockk<DocumentsRepository>(relaxed = true).also {
      every { it.observeDocuments() } returns flowOf(listOf(DocumentItem(id = "d1", title = "Patto formativo", detail = "PDF")))
      every { it.observeSchoolbooks() } returns flowOf(emptyList())
      every { it.observeDocumentsRefreshMetadata() } returns flowOf(RepositoryRefreshMetadata())
      every { it.observeSchoolbooksRefreshMetadata() } returns flowOf(RepositoryRefreshMetadata())
    },
  )

  private fun homework(): HomeworkViewModel {
    val exercise = Homework(id = "h1", subject = "Matematica", description = "Esercizi", dueDate = today.toString())
    return HomeworkViewModel(
      mockk<HomeworkRepository>(relaxed = true).also {
        every { it.observeHomeworks() } returns flowOf(listOf(exercise))
        coEvery { it.getHomeworkDetail(any()) } returns Result.success(HomeworkDetail(homework = exercise, fullText = "Esercizi"))
      },
    )
  }

  private fun professors() = ProfessorsViewModel(
    mockk<LessonsRepository>(relaxed = true).also {
      every { it.observeLessons() } returns flowOf(
        listOf(Lesson(id = "l1", subject = "Matematica", date = today.toString(), time = "08:00", durationMinutes = 60, teacher = "ROSSI ANNA")),
      )
    },
    mockk<GradesRepository>(relaxed = true).also {
      every { it.observeGrades() } returns flowOf(emptyList())
      every { it.observeSubjects() } returns flowOf(emptyList())
    },
    mockk<MaterialsRepository>(relaxed = true).also { every { it.observeMaterials() } returns flowOf(emptyList()) },
  )

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun aMaterialInThePaneIsSharedAndClosed() {
    val viewModel = materials()
    pane("m1") { MaterialDetailRoute(itemId = it, onBack = null, viewModel = viewModel) }
    assertShown("Le derivate")
    button("Condividi").assertExists()
    assertThePaneCloses()
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun aMissingMaterialInThePaneCloses() {
    val viewModel = materials()
    pane("altro") { MaterialDetailRoute(itemId = it, onBack = null, viewModel = viewModel) }
    assertShown("Materiale non disponibile")
    assertThePaneCloses()
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun aDocumentInThePaneIsSharedAndClosed() {
    val viewModel = documents()
    pane("d1") { DocumentDetailRoute(documentId = it, onBack = null, viewModel = viewModel) }
    assertShown("Patto formativo")
    button("Condividi").assertExists()
    assertThePaneCloses()
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun aMissingDocumentInThePaneCloses() {
    val viewModel = documents()
    pane("altro") { DocumentDetailRoute(documentId = it, onBack = null, viewModel = viewModel) }
    assertThePaneCloses()
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun aHomeworkInThePaneCloses() {
    val viewModel = homework()
    pane("h1") { HomeworkDetailRoute(homeworkId = it, onBack = null, viewModel = viewModel) }
    assertShown("Esercizi")
    assertThePaneCloses()
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun aMissingHomeworkInThePaneCloses() {
    val viewModel = homework()
    pane("altro") { HomeworkDetailRoute(homeworkId = it, onBack = null, viewModel = viewModel) }
    assertShown("Compito non disponibile")
    assertThePaneCloses()
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun aProfessorInThePaneCloses() {
    val viewModel = professors()
    pane("ROSSI ANNA") { ProfessorDetailRoute(teacherName = it, onBack = null, viewModel = viewModel) }
    assertShown("Dettaglio docente")
    assertThePaneCloses()
  }

  // Il telefono.

  @Test
  fun aMaterialOpenedInASheetIsStillShared() {
    val viewModel = materials()
    show { MaterialsRoute(onBack = {}, onOpenMaterial = null, viewModel = viewModel) }
    tap("Azioni per Le derivate")
    tap("Dettagli")
    assertGone("Dettagli")
    button("Condividi").assertExists()
  }

  private fun agenda(mode: AgendaViewMode = AgendaViewMode.MONTH) = AgendaViewModel(
    mockk<AgendaRepository>(relaxed = true).also {
      every { it.observeAgenda() } returns flowOf(
        listOf(AgendaItem(id = "e1", title = "Ripetizioni", subtitle = "", date = today.toString(), category = AgendaCategory.CUSTOM)),
      )
      every { it.observeCustomEvents() } returns flowOf(
        listOf(CustomEvent(id = "e1", title = "Ripetizioni", description = "Portare il libro", subject = "", date = today.toString())),
      )
    },
    dashboard(),
    mockk<ViewPreferencesRepository>(relaxed = true).also { every { it.observeAgendaViewMode() } returns flowOf(mode) },
    mockk<LessonsRepository>(relaxed = true).also {
      every { it.observeLessons() } returns flowOf(emptyList())
      every { it.observeTimetableTemplate() } returns flowOf(TimetableTemplate())
    },
    mockk<GradesRepository>(relaxed = true).also {
      every { it.observeGrades() } returns flowOf(emptyList())
      every { it.observeSubjects() } returns flowOf(emptyList())
    },
  )

  private fun dashboard() = mockk<DashboardRepository>(relaxed = true).also {
    every { it.observeDashboard() } returns flowOf(DashboardSnapshot())
    every { it.observeSyncStatus() } returns flowOf(SyncStatus())
    every { it.latestDashboard() } returns null
  }

  @Test
  fun anEventOfYoursIsEditedSharedAndDeletedFromTheBar() {
    val viewModel = agenda()
    show { AgendaDetailRoute(entryId = "e1", onBack = {}, viewModel = viewModel) }
    assertShown("Ripetizioni")
    button("Modifica").assertExists()
    button("Condividi").assertExists()
    tap("Altro")
    button("Elimina").assertExists()
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun theAgendaWeekOffersTodayOnlyElsewhere() {
    val viewModel = agenda(AgendaViewMode.WEEK)
    show { AgendaRoute(viewModel = viewModel) }
    assertGone("Oggi")
    tap("Settimana precedente")
    tap("Oggi")
    assertGone("Oggi")
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun onATabletTheEventBesideTheListKeepsEveryAction() {
    val viewModel = agenda()
    show { AgendaRoute(viewModel = viewModel) }
    button("Modifica").assertExists()
    button("Condividi").assertExists()
    // Anche l'elenco ha il suo menu: quello del dettaglio e' l'ultimo.
    val menus = compose.onAllNodes(hasClickAction() and hasContentDescription("Altro"))
    val before = buttons("Elimina")
    menus[menus.fetchSemanticsNodes().lastIndex].performClick()
    advance(1_500)
    assertEquals("«Elimina» nel menu", before + 1, buttons("Elimina"))
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun onATabletTheCalendarPopUpKeepsEveryAction() {
    val viewModel = agenda()
    show { AgendaRoute(viewModel = viewModel) }
    tap("Calendario")
    compose.onNode(hasClickAction() and hasText("Ripetizioni", substring = true)).performClick()
    advance(1_500)
    listOf("Modifica", "Condividi", "Elimina").forEach { button(it).assertExists() }
  }

  private fun assertTheDetailBarFits(direction: LayoutDirection) {
    val viewModel = agenda()
    show(fontScale = 2f, direction = direction) { AgendaDetailRoute(entryId = "e1", onBack = {}, viewModel = viewModel) }
    val inTheBar = listOf("Modifica", "Condividi").filter { buttons(it) == 1 }
    val screen = compose.activity.window.decorView.width
    inTheBar.forEach { name ->
      val place = button(name).fetchSemanticsNode().boundsInRoot
      assertTrue("$name $place", place.left >= 0 && place.right <= screen && place.width > 40)
    }
    tap("Altro")
    (listOf("Modifica", "Condividi", "Elimina") - inTheBar.toSet()).forEach { button(it).assertExists() }
  }

  @Test
  @Config(qualifiers = "en-rUS-w320dp-h700dp-xhdpi")
  fun onASmallPhoneAtTwoHundredPercentEveryActionIsReachable() = assertTheDetailBarFits(LayoutDirection.Ltr)

  @Test
  @Config(qualifiers = "en-rUS-w320dp-h700dp-night-xhdpi")
  fun inRightToLeftEveryActionIsReachable() = assertTheDetailBarFits(LayoutDirection.Rtl)

  @Test
  fun theCalendarBringsYouBackToToday() {
    val viewModel = agenda()
    show { AgendaRoute(viewModel = viewModel) }
    tap("Calendario")
    button("Oggi").assertExists()
    tap("Mostra il mese intero")
    assertGone("Oggi")
  }

  @Test
  fun theTimetableOffersTodayOnlyElsewhere() = assertTheTimetableOffersTodayOnlyElsewhere()

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun onATabletTheTimetableOffersTodayOnlyElsewhere() = assertTheTimetableOffersTodayOnlyElsewhere()

  private fun lessons() = LessonsViewModel(
    mockk<LessonsRepository>(relaxed = true).also {
      every { it.observeLessons() } returns flowOf(
        (0L..20L).map { Lesson(id = "l$it", subject = "Storia", date = today.minusDays(it).toString(), time = "08:00", durationMinutes = 60) },
      )
      every { it.observeTimetableTemplate() } returns flowOf(TimetableTemplate())
    },
  )

  /** Piu' di un anno indietro: la settimana e' sempre di un altro anno scolastico, e nel nome c'e' l'anno («nov ’25»). */
  private fun assertTheWeekOfAnotherYearSaysTheYear() {
    assertGone(" ’")
    repeat(53) { tap("Settimana precedente", settle = 64) }
    advance(800)
    assertShown(" ’")
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun theAgendaWeekOfAnotherYearSaysTheYear() {
    val viewModel = agenda(AgendaViewMode.WEEK)
    show { AgendaRoute(viewModel = viewModel) }
    assertTheWeekOfAnotherYearSaysTheYear()
  }

  @Test
  fun theTimetableWeekOfAnotherYearSaysTheYear() {
    val viewModel = lessons()
    show { LessonsRoute(onBack = {}, viewModel = viewModel) }
    tap("Lezioni svolte")
    assertTheWeekOfAnotherYearSaysTheYear()
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun onATabletTheTimetableWeekOfAnotherYearSaysTheYear() = theTimetableWeekOfAnotherYearSaysTheYear()

  private fun assertTheTimetableOffersTodayOnlyElsewhere() {
    val viewModel = lessons()
    show { LessonsRoute(onBack = {}, viewModel = viewModel) }
    tap("Lezioni svolte")
    assertGone("Oggi")
    tap("Settimana precedente")
    tap("Oggi")
    assertGone("Oggi")
  }

  @Test
  fun anUnreadNoticeIsMarkedFromItsCapsuleWhichThenShrinks() {
    val notice = Communication(
      id = "c1", pubId = "c1", evtCode = "CIR", title = "Sciopero", contentPreview = "Testo", sender = "Scuola",
      date = "2026-12-10", read = false, capabilityState = CapabilityState(),
    )
    val board = MutableStateFlow(listOf(notice))
    val repository = mockk<CommunicationsRepository>(relaxed = true)
    every { repository.observeCommunications() } returns board
    every { repository.observeNotes() } returns flowOf(emptyList())
    coEvery { repository.getCommunicationDetail(any(), any()) } returns
      Result.success(CommunicationDetail(communication = notice, content = "Il testo intero"))
    coEvery { repository.markCommunicationRead(any()) } answers {
      board.value = listOf(notice.copy(read = true))
      Result.success(Unit)
    }
    val viewModel = CommunicationsViewModel(repository, dashboard(), mockk<AgendaRepository>(relaxed = true))
    show { CommunicationsRoute(viewModel = viewModel) }
    assertShown("Mai aggiornato")
    compose.onNode(hasText("Sciopero", substring = true) and hasClickAction()).performClick()
    advance(1_500)
    button("Condividi").assertExists()

    // La capsula si stringe un po' alla volta, e «Aggiungi all'agenda» la segue: nessuno scatto, nemmeno l'ultimo.
    fun follower(): Float = button("Aggiungi all'agenda").fetchSemanticsNode().boundsInRoot.left
    val path = mutableListOf(follower())
    button("Segna come letta").performClick()
    repeat(120) {
      advance(16)
      path += follower()
    }
    val steps = path.zipWithNext { before, after -> before - after }.filter { it != 0f }
    assertTrue("si stringe: $path", path.last() < path.first() - 80)
    assertTrue("l'ultimo passo e' di un pixel o due: $steps", steps.last() < 3f)
    assertGone("Segna come letta")
    button("Condividi").assertExists()
  }
}
