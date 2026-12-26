package dev.antigravity.classevivaexpressive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaOpener
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AbsencesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategoryEdit
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaViewMode
import dev.antigravity.classevivaexpressive.core.domain.model.AppBackupRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityResolver
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradeVersion
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkDetail
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialAsset
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoteDetail
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationRuntimeState
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.RepositoryRefreshMetadata
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Schoolbook
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolbookCourse
import dev.antigravity.classevivaexpressive.core.domain.model.SettingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreComparison
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreComponent
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.ThemeMode
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.domain.model.ViewPreferencesRepository
import dev.antigravity.classevivaexpressive.feature.absences.AbsencesRoute
import dev.antigravity.classevivaexpressive.feature.absences.AbsencesViewModel
import dev.antigravity.classevivaexpressive.feature.agenda.AgendaDetailRoute
import dev.antigravity.classevivaexpressive.feature.agenda.AgendaRoute
import dev.antigravity.classevivaexpressive.feature.agenda.AgendaViewModel
import dev.antigravity.classevivaexpressive.feature.assistant.settings.AssistantSettingsUiState
import dev.antigravity.classevivaexpressive.feature.assistant.settings.AssistantSettingsViewModel
import dev.antigravity.classevivaexpressive.feature.communications.CommunicationsRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DashboardRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DashboardViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.DocumentsRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DocumentsViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.HomeworkRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.HomeworkViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.MaterialsRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.MaterialsViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.StudentScoreRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.StudentScoreViewModel
import dev.antigravity.classevivaexpressive.feature.grades.GradesRoute
import dev.antigravity.classevivaexpressive.feature.grades.GradesViewModel
import dev.antigravity.classevivaexpressive.feature.lessons.LessonsRoute
import dev.antigravity.classevivaexpressive.feature.lessons.LessonsViewModel
import dev.antigravity.classevivaexpressive.feature.lessons.ProfessorsRoute
import dev.antigravity.classevivaexpressive.feature.lessons.ProfessorsViewModel
import dev.antigravity.classevivaexpressive.feature.settings.SettingsRoute
import dev.antigravity.classevivaexpressive.feature.settings.SettingsViewModel
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.time.LocalDate
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.fail
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Ogni foglio dell'app (`FluidGlassModalPortal`), aperto dalla pagina vera col suo view model e dati lunghi in
 * italiano, a 100% e 200% su due telefoni (360×640 e 412×900): margini, tasti raggiungibili e parole intere.
 */
@Config(qualifiers = SheetsPageTest.Q412)
class SheetsPageTest : PageTest() {

  companion object {
    const val Q360 = "it-rIT-w360dp-h640dp-notnight-xhdpi"
    const val Q412 = "it-rIT-w412dp-h900dp-notnight-xhdpi"
    private const val MODAL_HOST_TAG = "sheets-test-modal-host"
    /** `FluidDateCapsule` ha un'altezza fissa e al 200% taglia la data: segnalato all'engine il 26/12, da togliere con la cura. */
    private val DateCapsuleText = Regex("(Lun|Mar|Mer|Gio|Ven|Sab|Dom) \\d{1,2} \\p{L}{3}")

    private const val STATUS_BAR_DP = 24f
    /** I tre tasti: la barra piu' alta. */
    private const val NAVIGATION_BAR_DP = 48f
    private const val MIN_MARGIN_DP = 16f
    private const val MARGIN_TOLERANCE_DP = 0.5f
    private const val MIN_NARROW_TEXT_DP = 72f
    private const val MAX_NARROW_TEXT_LINES = 4

    private const val SUBJECT_MATH = "MATEMATICA E COMPLEMENTI DI MATEMATICA"
    private const val SUBJECT_ITALIAN = "LINGUA E LETTERATURA ITALIANA"
    private const val SUBJECT_SCIENCE = "SCIENZE NATURALI CHIMICA E BIOLOGIA"
    private const val SUBJECT_HISTORY = "STORIA E FILOSOFIA CONTEMPORANEA"
    private const val SUBJECT_SYSTEMS = "SISTEMI AUTOMATICI E TELECOMUNICAZIONI"
    private const val TEACHER_LONG = "PROF.SSA FRANCESCA MARCHETTI-BELLINI"
  }

  private val today: LocalDate = LocalDate.now()
  private val absenceDay = today.minusDays(2).toString()
  private val schoolYear = run {
    val start = if (today.monthValue >= 9) today.year else today.year - 1
    SchoolYearRef(start, start + 1)
  }
  private val activePeriodCode = if (today.monthValue in 2..8) "Q2" else "Q1"
  private val activePeriodLabel = if (activePeriodCode == "Q1") "Primo periodo" else "Secondo periodo"

  // ─── Prove: 22 fogli × 2 telefoni × 2 scale ──────────────────────────────

  @Test @Config(qualifiers = Q360) fun auth_360_100() = checkSheet("auth", 360, 100, "Aggiorna l’accesso", ::openAuth)
  @Test @Config(qualifiers = Q360) fun auth_360_200() = checkSheet("auth", 360, 200, "Aggiorna l’accesso", ::openAuth)
  @Test fun auth_412_100() = checkSheet("auth", 412, 100, "Aggiorna l’accesso", ::openAuth)
  @Test fun auth_412_200() = checkSheet("auth", 412, 200, "Aggiorna l’accesso", ::openAuth)

  @Test @Config(qualifiers = Q360) fun assenza_360_100() = checkSheet("assenza", 360, 100, "Assenza del", ::openAssenza)
  @Test @Config(qualifiers = Q360) fun assenza_360_200() = checkSheet("assenza", 360, 200, "Assenza del", ::openAssenza)
  @Test fun assenza_412_100() = checkSheet("assenza", 412, 100, "Assenza del", ::openAssenza)
  @Test fun assenza_412_200() = checkSheet("assenza", 412, 200, "Assenza del", ::openAssenza)

  @Test @Config(qualifiers = Q360) fun agendaNuovo_360_100() = checkSheet("agenda-nuovo", 360, 100, "Nuovo evento", ::openAgendaNuovo)
  @Test @Config(qualifiers = Q360) fun agendaNuovo_360_200() = checkSheet("agenda-nuovo", 360, 200, "Nuovo evento", ::openAgendaNuovo)
  @Test fun agendaNuovo_412_100() = checkSheet("agenda-nuovo", 412, 100, "Nuovo evento", ::openAgendaNuovo)
  @Test fun agendaNuovo_412_200() = checkSheet("agenda-nuovo", 412, 200, "Nuovo evento", ::openAgendaNuovo)

  @Test @Config(qualifiers = Q360) fun agendaDettaglio_360_100() = checkSheet("agenda-dettaglio", 360, 100, "Dettaglio agenda", ::openAgendaDettaglio)
  @Test @Config(qualifiers = Q360) fun agendaDettaglio_360_200() = checkSheet("agenda-dettaglio", 360, 200, "Dettaglio agenda", ::openAgendaDettaglio)
  @Test fun agendaDettaglio_412_100() = checkSheet("agenda-dettaglio", 412, 100, "Dettaglio agenda", ::openAgendaDettaglio)
  @Test fun agendaDettaglio_412_200() = checkSheet("agenda-dettaglio", 412, 200, "Dettaglio agenda", ::openAgendaDettaglio)

  @Test @Config(qualifiers = Q360) fun agendaTipo_360_100() = checkSheet("agenda-tipo", 360, 100, "Cambia tipo", ::openAgendaTipo)
  @Test @Config(qualifiers = Q360) fun agendaTipo_360_200() = checkSheet("agenda-tipo", 360, 200, "Cambia tipo", ::openAgendaTipo)
  @Test fun agendaTipo_412_100() = checkSheet("agenda-tipo", 412, 100, "Cambia tipo", ::openAgendaTipo)
  @Test fun agendaTipo_412_200() = checkSheet("agenda-tipo", 412, 200, "Cambia tipo", ::openAgendaTipo)

  @Test @Config(qualifiers = Q360) fun agendaModifica_360_100() = checkSheet("agenda-modifica", 360, 100, "Modifica evento", ::openAgendaModifica)
  @Test @Config(qualifiers = Q360) fun agendaModifica_360_200() = checkSheet("agenda-modifica", 360, 200, "Modifica evento", ::openAgendaModifica)
  @Test fun agendaModifica_412_100() = checkSheet("agenda-modifica", 412, 100, "Modifica evento", ::openAgendaModifica)
  @Test fun agendaModifica_412_200() = checkSheet("agenda-modifica", 412, 200, "Modifica evento", ::openAgendaModifica)

  @Test @Config(qualifiers = Q360) fun circolare_360_100() = checkSheet("circolare", 360, 100, "Dettaglio comunicazione", ::openCircolare)
  @Test @Config(qualifiers = Q360) fun circolare_360_200() = checkSheet("circolare", 360, 200, "Dettaglio comunicazione", ::openCircolare)
  @Test fun circolare_412_100() = checkSheet("circolare", 412, 100, "Dettaglio comunicazione", ::openCircolare)
  @Test fun circolare_412_200() = checkSheet("circolare", 412, 200, "Dettaglio comunicazione", ::openCircolare)

  @Test @Config(qualifiers = Q360) fun nota_360_100() = checkSheet("nota", 360, 100, "Dettaglio nota", ::openNota)
  @Test @Config(qualifiers = Q360) fun nota_360_200() = checkSheet("nota", 360, 200, "Dettaglio nota", ::openNota)
  @Test fun nota_412_100() = checkSheet("nota", 412, 100, "Dettaglio nota", ::openNota)
  @Test fun nota_412_200() = checkSheet("nota", 412, 200, "Dettaglio nota", ::openNota)

  @Test @Config(qualifiers = Q360) fun punteggio_360_100() = checkSheet("punteggio", 360, 100, "Confronto punteggio", ::openPunteggio)
  @Test @Config(qualifiers = Q360) fun punteggio_360_200() = checkSheet("punteggio", 360, 200, "Confronto punteggio", ::openPunteggio)
  @Test fun punteggio_412_100() = checkSheet("punteggio", 412, 100, "Confronto punteggio", ::openPunteggio)
  @Test fun punteggio_412_200() = checkSheet("punteggio", 412, 200, "Confronto punteggio", ::openPunteggio)

  @Test @Config(qualifiers = Q360) fun compito_360_100() = checkSheet("compito", 360, 100, "Dettaglio compito", ::openCompito)
  @Test @Config(qualifiers = Q360) fun compito_360_200() = checkSheet("compito", 360, 200, "Dettaglio compito", ::openCompito)
  @Test fun compito_412_100() = checkSheet("compito", 412, 100, "Dettaglio compito", ::openCompito)
  @Test fun compito_412_200() = checkSheet("compito", 412, 200, "Dettaglio compito", ::openCompito)

  @Test @Config(qualifiers = Q360) fun materialeAnteprima_360_100() = checkSheet("materiale-anteprima", 360, 100, "Anteprima materiale", ::openMaterialeAnteprima)
  @Test @Config(qualifiers = Q360) fun materialeAnteprima_360_200() = checkSheet("materiale-anteprima", 360, 200, "Anteprima materiale", ::openMaterialeAnteprima)
  @Test fun materialeAnteprima_412_100() = checkSheet("materiale-anteprima", 412, 100, "Anteprima materiale", ::openMaterialeAnteprima)
  @Test fun materialeAnteprima_412_200() = checkSheet("materiale-anteprima", 412, 200, "Anteprima materiale", ::openMaterialeAnteprima)

  @Test @Config(qualifiers = Q360) fun materialeDettaglio_360_100() = checkSheet("materiale-dettaglio", 360, 100, "Dettaglio materiale", ::openMaterialeDettaglio)
  @Test @Config(qualifiers = Q360) fun materialeDettaglio_360_200() = checkSheet("materiale-dettaglio", 360, 200, "Dettaglio materiale", ::openMaterialeDettaglio)
  @Test fun materialeDettaglio_412_100() = checkSheet("materiale-dettaglio", 412, 100, "Dettaglio materiale", ::openMaterialeDettaglio)
  @Test fun materialeDettaglio_412_200() = checkSheet("materiale-dettaglio", 412, 200, "Dettaglio materiale", ::openMaterialeDettaglio)

  @Test @Config(qualifiers = Q360) fun libro_360_100() = checkSheet("libro", 360, 100, "Dettaglio libro", ::openLibro)
  @Test @Config(qualifiers = Q360) fun libro_360_200() = checkSheet("libro", 360, 200, "Dettaglio libro", ::openLibro)
  @Test @Config(qualifiers = Q360) fun libro_360_130() = checkSheet("libro", 360, 130, "Dettaglio libro", ::openLibro)
  @Test @Config(qualifiers = Q360) fun obiettivo_360_130() = checkSheet("obiettivo", 360, 130, "Obiettivo materia", ::openObiettivo)
  @Test fun libro_412_100() = checkSheet("libro", 412, 100, "Dettaglio libro", ::openLibro)
  @Test fun libro_412_200() = checkSheet("libro", 412, 200, "Dettaglio libro", ::openLibro)

  @Test @Config(qualifiers = Q360) fun documento_360_100() = checkSheet("documento", 360, 100, "Dettaglio documento", ::openDocumento)
  @Test @Config(qualifiers = Q360) fun documento_360_200() = checkSheet("documento", 360, 200, "Dettaglio documento", ::openDocumento)
  @Test fun documento_412_100() = checkSheet("documento", 412, 100, "Dettaglio documento", ::openDocumento)
  @Test fun documento_412_200() = checkSheet("documento", 412, 200, "Dettaglio documento", ::openDocumento)

  @Test @Config(qualifiers = Q360) fun materia_360_100() = checkSheet("materia", 360, 100, "Dettaglio materia", ::openMateria)
  @Test @Config(qualifiers = Q360) fun materia_360_200() = checkSheet("materia", 360, 200, "Dettaglio materia", ::openMateria)
  @Test fun materia_412_100() = checkSheet("materia", 412, 100, "Dettaglio materia", ::openMateria)
  @Test fun materia_412_200() = checkSheet("materia", 412, 200, "Dettaglio materia", ::openMateria)

  @Test @Config(qualifiers = Q360) fun obiettivo_360_100() = checkSheet("obiettivo", 360, 100, "Obiettivo materia", ::openObiettivo)
  @Test @Config(qualifiers = Q360) fun obiettivo_360_200() = checkSheet("obiettivo", 360, 200, "Obiettivo materia", ::openObiettivo)
  @Test fun obiettivo_412_100() = checkSheet("obiettivo", 412, 100, "Obiettivo materia", ::openObiettivo)
  @Test fun obiettivo_412_200() = checkSheet("obiettivo", 412, 200, "Obiettivo materia", ::openObiettivo)

  @Test @Config(qualifiers = Q360) fun votoVoti_360_100() = checkSheet("voto-voti", 360, 100, "Dettaglio voto", ::openVotoVoti)
  @Test @Config(qualifiers = Q360) fun votoVoti_360_200() = checkSheet("voto-voti", 360, 200, "Dettaglio voto", ::openVotoVoti)
  @Test fun votoVoti_412_100() = checkSheet("voto-voti", 412, 100, "Dettaglio voto", ::openVotoVoti)
  @Test fun votoVoti_412_200() = checkSheet("voto-voti", 412, 200, "Dettaglio voto", ::openVotoVoti)

  @Test @Config(qualifiers = Q360) fun docente_360_100() = checkSheet("docente", 360, 100, "Dettaglio docente", ::openDocente)
  @Test @Config(qualifiers = Q360) fun docente_360_200() = checkSheet("docente", 360, 200, "Dettaglio docente", ::openDocente)
  @Test fun docente_412_100() = checkSheet("docente", 412, 100, "Dettaglio docente", ::openDocente)
  @Test fun docente_412_200() = checkSheet("docente", 412, 200, "Dettaglio docente", ::openDocente)

  @Test @Config(qualifiers = Q360) fun votoHome_360_100() = checkSheet("voto-home", 360, 100, "Dettaglio voto", ::openVotoHome)
  @Test @Config(qualifiers = Q360) fun votoHome_360_200() = checkSheet("voto-home", 360, 200, "Dettaglio voto", ::openVotoHome)
  @Test fun votoHome_412_100() = checkSheet("voto-home", 412, 100, "Dettaglio voto", ::openVotoHome)
  @Test fun votoHome_412_200() = checkSheet("voto-home", 412, 200, "Dettaglio voto", ::openVotoHome)

  @Test @Config(qualifiers = Q360) fun orarioSlot_360_100() = checkSheet("orario-slot", 360, 100, "Slot orario", ::openOrarioSlot)
  @Test @Config(qualifiers = Q360) fun orarioSlot_360_200() = checkSheet("orario-slot", 360, 200, "Slot orario", ::openOrarioSlot)
  @Test fun orarioSlot_412_100() = checkSheet("orario-slot", 412, 100, "Slot orario", ::openOrarioSlot)
  @Test fun orarioSlot_412_200() = checkSheet("orario-slot", 412, 200, "Slot orario", ::openOrarioSlot)

  @Test @Config(qualifiers = Q360) fun orarioModifica_360_100() = checkSheet("orario-modifica", 360, 100, "Modifica slot orario", ::openOrarioModifica)
  @Test @Config(qualifiers = Q360) fun orarioModifica_360_200() = checkSheet("orario-modifica", 360, 200, "Modifica slot orario", ::openOrarioModifica)
  @Test fun orarioModifica_412_100() = checkSheet("orario-modifica", 412, 100, "Modifica slot orario", ::openOrarioModifica)
  @Test fun orarioModifica_412_200() = checkSheet("orario-modifica", 412, 200, "Modifica slot orario", ::openOrarioModifica)

  @Test @Config(qualifiers = Q360) fun coloreMateria_360_100() = checkSheet("colore-materia", 360, 100, "Colore della materia", ::openColoreMateria)
  @Test @Config(qualifiers = Q360) fun coloreMateria_360_200() = checkSheet("colore-materia", 360, 200, "Colore della materia", ::openColoreMateria)
  @Test fun coloreMateria_412_100() = checkSheet("colore-materia", 412, 100, "Colore della materia", ::openColoreMateria)
  @Test fun coloreMateria_412_200() = checkSheet("colore-materia", 412, 200, "Colore della materia", ::openColoreMateria)

  // ─── Controllo unico (margini, tasti raggiungibili, parole intere) + foto ─

  private fun checkSheet(
    sheet: String,
    phone: Int,
    scale: Int,
    paneTitlePrefix: String,
    open: (Float) -> Unit,
  ) {
    open(scale / 100f)
    dispatchStatusBarInsets()
    advance(400)

    val density = compose.activity.resources.displayMetrics.density
    val statusBarPx = (STATUS_BAR_DP * density).roundToInt()
    val photosDir = System.getenv("SHEET_PHOTOS")?.takeIf(String::isNotBlank)?.let(::File)

    fun currentPanel(): SemanticsNode {
      val host = compose.onNodeWithTag(MODAL_HOST_TAG, useUnmergedTree = true).fetchSemanticsNode()
      val matches = mutableListOf<SemanticsNode>()
      fun collect(node: SemanticsNode) {
        val title = node.config.getOrNull(SemanticsProperties.PaneTitle)
        if (title != null && title.startsWith(paneTitlePrefix)) matches += node
        node.children.forEach(::collect)
      }
      collect(host)
      return matches.lastOrNull()
        ?: error("Foglio $sheet (${phone}dp, $scale%): pannello «$paneTitlePrefix» non trovato. Parole: ${words()}")
    }

    fun capturePhoto(suffix: String = "") {
      val dir = photosDir ?: return
      dir.mkdirs()
      val view = compose.activity.window.decorView
      if (view.width <= 0 || view.height <= 0) return
      val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
      try {
        var status = PixelCopy.ERROR_UNKNOWN
        compose.runOnUiThread {
          PixelCopy.request(
            compose.activity.window,
            android.graphics.Rect(0, 0, view.width, view.height),
            bitmap,
            { status = it },
            Handler(Looper.getMainLooper()),
          )
        }
        shadowOf(Looper.getMainLooper()).idle()
        if (status != PixelCopy.SUCCESS) {
          compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        }
        val canvas = Canvas(bitmap)
        val line = Paint().apply {
          color = Color.argb(215, 220, 38, 38)
          strokeWidth = max(1f, density)
        }
        canvas.drawLine(0f, statusBarPx.toFloat(), bitmap.width.toFloat(), statusBarPx.toFloat(), line)
        File(dir, "$sheet-$phone-$scale$suffix.png").outputStream().use { out ->
          bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
      } finally {
        bitmap.recycle()
      }
    }

    val marginViolations = LinkedHashSet<String>()
    val wordViolations = LinkedHashSet<String>()
    val buttonsSeen = LinkedHashMap<Int, ButtonSnapshot>()
    val buttonsReachable = HashSet<Int>()
    val textsSeen = LinkedHashMap<Int, String>()
    val textsReadToTheEnd = HashSet<Int>()
    var minMarginSeenDp = Float.POSITIVE_INFINITY
    var panelTopDp = Float.POSITIVE_INFINITY

    val tolPx = max(1.5f, density)
    val screenW = compose.activity.window.decorView.width.toFloat()
    val screenH = compose.activity.window.decorView.height.toFloat()

    fun inspect(panel: SemanticsNode) {
      val panelRect = panel.boundsInRoot
      val visiblePanel = Rect(
        left = max(panelRect.left, 0f),
        top = max(panelRect.top, 0f),
        right = min(panelRect.right, screenW),
        bottom = min(panelRect.bottom, screenH),
      )
      panelTopDp = min(panelTopDp, panelRect.top / density)

      fun walk(node: SemanticsNode, inHorizontalScroll: Boolean) {
        val isHorizScroll = SemanticsProperties.HorizontalScrollAxisRange in node.config
        if (node.id != panel.id) {
          val sizeW = node.size.width.toFloat()
          val sizeH = node.size.height.toFloat()
          val pos = node.positionInRoot
          val unclipped = Rect(pos.x, pos.y, pos.x + sizeW, pos.y + sizeH)
          val visible = node.boundsInRoot
          val texts = node.config.getOrNull(SemanticsProperties.Text)
            ?.map { it.text }
            ?.filter(String::isNotBlank)
            .orEmpty()
          val hasText = texts.isNotEmpty()
          val isButton = SemanticsActions.OnClick in node.config &&
            SemanticsProperties.EditableText !in node.config
          val label = labelOf(node, texts)

          if (sizeW > 0f && sizeH > 0f && (hasText || isButton || isHorizScroll)) {
            val checkRect = if (inHorizontalScroll) visible else unclipped
            if (!inHorizontalScroll || (visible.width > 0f && visible.height > 0f)) {
              val leftDp = (checkRect.left - panelRect.left) / density
              val rightDp = (panelRect.right - checkRect.right) / density
              val worstDp = min(leftDp, rightDp)
              if (worstDp < minMarginSeenDp) minMarginSeenDp = worstDp
              if (leftDp < MIN_MARGIN_DP - MARGIN_TOLERANCE_DP) {
                marginViolations += "margine sinistro ${fmt(leftDp)} dp (< 16 dp) su «$label»"
              }
              if (rightDp < MIN_MARGIN_DP - MARGIN_TOLERANCE_DP) {
                marginViolations += "margine destro ${fmt(rightDp)} dp (< 16 dp) su «$label»"
              }
            }
          }

          if (isButton) {
            val horizTol = max(tolPx, 4.5f * density)
            val wholeInside = sizeW > 0f && sizeH > 0f && if (inHorizontalScroll) {
              unclipped.top >= visiblePanel.top - tolPx &&
                unclipped.bottom <= visiblePanel.bottom + tolPx &&
                (visible.width <= 0f || visible.height >= sizeH - tolPx)
            } else {
              unclipped.left >= visiblePanel.left - tolPx &&
                unclipped.right <= visiblePanel.right + tolPx &&
                unclipped.top >= visiblePanel.top - tolPx &&
                unclipped.bottom <= visiblePanel.bottom + tolPx &&
                visible.width >= sizeW - horizTol &&
                visible.height >= sizeH - tolPx
            }
            if (wholeInside) buttonsReachable += node.id
            buttonsSeen[node.id] = ButtonSnapshot(
              label = label,
              unclipped = unclipped,
              visible = visible,
              panel = visiblePanel,
            )
          }

          // Un foglio senza tasti che non scorre si tradisce solo dal testo: tagliato sotto, o schiacciato dalla colonna.
          if (hasText && !inHorizontalScroll) {
            textsSeen[node.id] = label
            if (visible.height > 0f && visible.bottom >= unclipped.bottom - tolPx && unclipped.bottom <= visiblePanel.bottom + tolPx) {
              textsReadToTheEnd += node.id
            }
          }

          if (hasText && sizeH > 0f) {
            val layouts = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            layouts.forEach { layout ->
              val widthDp = layout.size.width / density
              val lines = layout.lineCount
              if (widthDp < MIN_NARROW_TEXT_DP && lines > MAX_NARROW_TEXT_LINES) {
                wordViolations += "testo schiacciato «$label»: largo ${fmt(widthDp)} dp su $lines righe"
              }
              if (!layout.multiParagraph.didExceedMaxLines && layout.size.height < layout.multiParagraph.height - tolPx &&
                !DateCapsuleText.matches(label)
              ) {
                wordViolations += "testo tagliato in altezza «$label»"
              }
            }
          }
        }
        // Sotto `clearAndSetSemantics` vivono le sonde di misura non posate (es. FluidFilterChips).
        if (node.id == panel.id || !node.config.isClearingSemantics) {
          val childHoriz = inHorizontalScroll || isHorizScroll
          node.children.forEach { walk(it, childHoriz) }
        }
      }

      walk(panel, inHorizontalScroll = false)
    }

    fun findVerticalScrollable(panel: SemanticsNode): SemanticsNode? {
      val candidates = mutableListOf<SemanticsNode>()
      fun walk(node: SemanticsNode) {
        if (node.id != panel.id &&
          SemanticsProperties.VerticalScrollAxisRange in node.config &&
          SemanticsActions.ScrollBy in node.config
        ) {
          candidates += node
        }
        node.children.forEach(::walk)
      }
      walk(panel)
      return candidates.firstOrNull {
        it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() > 0f
      } ?: candidates.firstOrNull()
    }

    val topPanel = currentPanel()
    inspect(topPanel)
    capturePhoto()

    var scrolled = false
    var steps = 0
    while (steps < 50) {
      val panel = currentPanel()
      val scrollable = findVerticalScrollable(panel) ?: break
      val range = scrollable.config[SemanticsProperties.VerticalScrollAxisRange]
      val before = range.value()
      val maxVal = range.maxValue()
      if (maxVal <= 0f || (maxVal.isFinite() && before >= maxVal - 1e-3f)) break
      // Piccolo: un tasto alto quasi quanto la parte che scorre deve capitare intero almeno una volta.
      val stepPx = (scrollable.boundsInRoot.height * 0.35f).coerceAtLeast(120f)
      var moved = false
      compose.runOnUiThread {
        moved = scrollable.config[SemanticsActions.ScrollBy].action?.invoke(0f, stepPx) == true
      }
      advance(600)
      val afterPanel = currentPanel()
      inspect(afterPanel)
      val after = findVerticalScrollable(afterPanel)
        ?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value()
        ?: before
      // In una lista pigra il valore e' stimato e puo' anche scendere: ferma e' solo se non cambia.
      if (!moved || after == before) break
      scrolled = true
      steps++
    }

    if (scrolled) {
      capturePhoto("-fondo")
    }

    val unreachableButtons = buttonsSeen
      .filterKeys { it !in buttonsReachable }
      .values
      .map { snap ->
        val u = snap.unclipped
        val v = snap.visible
        val p = snap.panel
        "tasto non visibile intero «${snap.label}»: " +
          "tasto=[${fmt(u.left / density)}..${fmt(u.right / density)}, ${fmt(u.top / density)}..${fmt(u.bottom / density)}] dp, " +
          "visibile=${fmt(v.width / density)}×${fmt(v.height / density)} dp, " +
          "pannello=[${fmt(p.left / density)}..${fmt(p.right / density)}, ${fmt(p.top / density)}..${fmt(p.bottom / density)}] dp"
      }

    val unreadTexts = textsSeen.filterKeys { it !in textsReadToTheEnd }.values.distinct()
      .map { "testo mai visibile fino in fondo «$it»" }

    val violations = marginViolations.toList() + unreachableButtons + wordViolations.toList() + unreadTexts
    val minMarginText = if (minMarginSeenDp.isFinite()) "${fmt(minMarginSeenDp)}dp" else "n/a"
    println(
      "SHEET_CHECK|$sheet|$phone|$scale|${if (violations.isEmpty()) "OK" else "FAIL"}|" +
        "minMargin=$minMarginText|panelTop=${fmt(panelTopDp)}dp|scrolled=$scrolled|" +
        "buttons=${buttonsReachable.size}/${buttonsSeen.size}|violations=${violations.size}",
    )

    if (violations.isNotEmpty()) {
      fail(
        "Foglio «$sheet» (${phone}dp, $scale%) non valido:\n" +
          violations.joinToString("\n") { " - $it" },
      )
    }
  }

  private data class ButtonSnapshot(
    val label: String,
    val unclipped: Rect,
    val visible: Rect,
    val panel: Rect,
  )

  private fun labelOf(node: SemanticsNode, texts: List<String>): String {
    val merged = texts.joinToString(" ").trim()
    if (merged.isNotEmpty()) return merged.take(60)
    val desc = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")?.trim().orEmpty()
    if (desc.isNotEmpty()) return desc.take(60)
    val childTexts = mutableListOf<String>()
    fun collect(n: SemanticsNode) {
      n.config.getOrNull(SemanticsProperties.Text)?.forEach { if (it.text.isNotBlank()) childTexts += it.text }
      n.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { if (it.isNotBlank()) childTexts += it }
      n.children.forEach(::collect)
    }
    node.children.forEach(::collect)
    return childTexts.joinToString(" ").trim().ifEmpty { "nodo#${node.id}" }.take(60)
  }

  private fun fmt(value: Float): String = String.format(Locale.US, "%.1f", value)

  // ─── Montaggio con rientro barra di stato (24 dp) e host modali ──────────

  private fun showForSheet(
    fontScale: Float,
    settings: AppSettings = AppSettings(themeMode = ThemeMode.LIGHT),
    content: @Composable () -> Unit,
  ) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val modals = rememberFluidGlassModalHostState()
      ClassevivaExpressiveTheme(settings) {
        CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale),
          LocalFluidGlassModalHostState provides modals,
          LocalAriaOpener provides {},
        ) {
          Box(Modifier.fillMaxSize()) {
            content()
            Box(Modifier.fillMaxSize().testTag(MODAL_HOST_TAG)) {
              FluidGlassModalHost(state = modals, backdrop = null)
            }
          }
        }
      }
    }
    compose.runOnUiThread {
      WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
    }
    dispatchStatusBarInsets()
    advance(300)
    dispatchStatusBarInsets()
    advance(1_200)
  }

  private fun dispatchStatusBarInsets() {
    val statusBarPx = (STATUS_BAR_DP * compose.activity.resources.displayMetrics.density).roundToInt()
    val navigationBarPx = (NAVIGATION_BAR_DP * compose.activity.resources.displayMetrics.density).roundToInt()
    val insets = WindowInsetsCompat.Builder()
      .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusBarPx, 0, 0))
      .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navigationBarPx))
      .build()
    compose.runOnUiThread {
      ViewCompat.dispatchApplyWindowInsets(compose.activity.findViewById(android.R.id.content), insets)
    }
  }

  private fun clickSemantics(
    matcher: SemanticsMatcher,
    settle: Long = 1_500,
    scrollListIfMissing: Boolean = true,
  ) {
    var nodes = compose.onAllNodes(matcher).fetchSemanticsNodes()
    if (nodes.isEmpty() && scrollListIfMissing) {
      repeat(12) {
        val scrollables = compose.onAllNodes(
          SemanticsMatcher("vertical-scroll") {
            SemanticsProperties.VerticalScrollAxisRange in it.config &&
              SemanticsActions.ScrollBy in it.config
          },
        ).fetchSemanticsNodes()
        val target = scrollables.firstOrNull {
          it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() > 0f
        } ?: scrollables.firstOrNull() ?: return@repeat
        compose.runOnUiThread {
          target.config[SemanticsActions.ScrollBy].action?.invoke(0f, 360f)
        }
        advance(400)
        nodes = compose.onAllNodes(matcher).fetchSemanticsNodes()
        if (nodes.isNotEmpty()) return@repeat
      }
    }
    if (nodes.isEmpty()) error("Controllo non trovato per $matcher. Parole: ${words()}")
    compose.onAllNodes(matcher)[0].performSemanticsAction(SemanticsActions.OnClick)
    advance(settle)
  }

  private fun clickLabel(label: String, substring: Boolean = false, settle: Long = 1_500) {
    val matcher = hasClickAction() and (
      hasText(label, substring = substring, ignoreCase = true) or
        hasContentDescription(label, substring = substring, ignoreCase = true)
    )
    clickSemantics(matcher, settle = settle)
  }

  // ─── Dati finti lunghi e realistici in italiano ──────────────────────────

  private fun dashboardRepo(snapshot: DashboardSnapshot = DashboardSnapshot()): DashboardRepository =
    mockk<DashboardRepository>(relaxed = true).also {
      every { it.observeDashboard() } returns flowOf(snapshot)
      every { it.observeSyncStatus() } returns flowOf(
        SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = 1_795_000_000_000L),
      )
      every { it.latestDashboard() } returns snapshot
      coEvery { it.refreshDashboard(any()) } returns Result.success(snapshot)
    }

  private fun samplePeriods(): List<Period> = listOf(
    Period("Q1", 1, "Primo periodo", "Primo periodo", false, "${schoolYear.startYear}-09-10", "${schoolYear.endYear}-01-31"),
    Period("Q2", 2, "Secondo periodo", "Secondo periodo", true, "${schoolYear.endYear}-02-01", "${schoolYear.endYear}-06-10"),
  )

  private fun sampleGrades(): List<Grade> = listOf(
    Grade(
      id = "g-1",
      subject = SUBJECT_MATH,
      valueLabel = "8½",
      numericValue = 8.5,
      description = "Verifica scritta su limiti notevoli, continuità, derivate fondamentali e studio completo di funzione razionale fratta",
      date = today.minusDays(4).toString(),
      type = "Scritto",
      weight = 1.0,
      notes = "Ottima padronanza del metodo algebrico e buona chiarezza nell'esposizione grafica del grafico probabile",
      period = activePeriodLabel,
      periodCode = activePeriodCode,
      teacher = TEACHER_LONG,
      history = listOf(
        GradeVersion(
          recordedAtEpochMillis = 1_794_800_000_000L,
          subject = SUBJECT_MATH,
          valueLabel = "8",
          numericValue = 8.0,
          description = "Verifica scritta su limiti notevoli e continuità",
          date = today.minusDays(4).toString(),
          type = "Scritto",
          weight = 1.0,
          teacher = TEACHER_LONG,
        ),
      ),
    ),
    Grade(
      id = "g-2",
      subject = SUBJECT_MATH,
      valueLabel = "7",
      numericValue = 7.0,
      description = "Interrogazione orale sui teoremi di Rolle, Lagrange e Cauchy",
      date = today.minusDays(14).toString(),
      type = "Orale",
      weight = 1.0,
      period = activePeriodLabel,
      periodCode = activePeriodCode,
      teacher = TEACHER_LONG,
    ),
    Grade(
      id = "g-3",
      subject = SUBJECT_ITALIAN,
      valueLabel = "7½",
      numericValue = 7.5,
      description = "Analisi del testo poetico e saggio breve sul Romanticismo italiano",
      date = today.minusDays(8).toString(),
      type = "Scritto",
      weight = 1.0,
      period = activePeriodLabel,
      periodCode = activePeriodCode,
      teacher = "PROF. MATTEO SANTORO",
    ),
  )

  private fun sampleTimetable(): TimetableTemplate = TimetableTemplate(
    slots = listOf(
      TemplateSlot(1, "08:00", "09:00", 60, SUBJECT_MATH, TEACHER_LONG, "Edificio B · Piano 2 · Aula 214", 0.95f, 8, confirmed = false),
      TemplateSlot(1, "09:00", "10:00", 60, SUBJECT_ITALIAN, "PROF. MATTEO SANTORO", "Aula 214", 0.9f, 7, confirmed = true),
      TemplateSlot(2, "10:00", "11:00", 60, SUBJECT_SCIENCE, "PROF.SSA ELENA FERRI", "Laboratorio Chimica", 0.9f, 6, confirmed = false),
      TemplateSlot(3, "11:00", "12:00", 60, SUBJECT_HISTORY, "PROF. LORENZO CONTI", "Aula 214", 0.9f, 6, confirmed = false),
      TemplateSlot(4, "08:00", "09:00", 60, SUBJECT_SYSTEMS, "PROF. DAVIDE MORETTI", "Laboratorio Sistemi", 0.9f, 6, confirmed = false),
    ),
    sampledWeeks = 8,
    lastComputedAt = 1_795_000_000_000L,
  )

  private fun sampleLessons(): List<Lesson> = listOf(
    Lesson(
      id = "l-1",
      subject = SUBJECT_MATH,
      date = absenceDay,
      time = "08:00",
      endTime = "09:00",
      durationMinutes = 60,
      topic = "Teorema di De L'Hôpital, forme indeterminate e calcolo di asintoti obliqui con esercizi guidati alla lavagna",
      teacher = TEACHER_LONG,
      room = "Aula 214",
    ),
    Lesson(
      id = "l-2",
      subject = SUBJECT_ITALIAN,
      date = absenceDay,
      time = "09:00",
      endTime = "10:00",
      durationMinutes = 60,
      topic = "Lettura e commento integrale del canto XXVI dell'Inferno di Dante Alighieri: la figura di Ulisse",
      teacher = "PROF. MATTEO SANTORO",
      room = "Aula 214",
    ),
  )

  private fun sampleMaterial(): MaterialItem = MaterialItem(
    id = "mat-1",
    teacherId = "t-1",
    teacherName = TEACHER_LONG,
    folderId = "fld-1",
    folderName = "Dispense di analisi matematica e preparazione esame",
    title = "Appunti riassuntivi su limiti, derivate e studio completo di funzione",
    objectId = "obj-1",
    objectType = "file",
    sharedAt = absenceDay,
    capabilityState = CapabilityState(),
  )

  // ─── Aperture dei 22 fogli ───────────────────────────────────────────────

  private fun openAuth(fontScale: Float) {
    showForSheet(fontScale) {
      AuthenticationSheet(
        visible = true,
        initialUsername = "S1234567A · Giulia Marchetti",
        busy = false,
        error = "Le credenziali inserite non sono state accettate dal registro elettronico: controlla codice studente e password prima di riprovare.",
        onDismiss = {},
        onClearError = {},
        onLogin = { _, _ -> },
        onCieLogin = {},
      )
    }
  }

  private fun openAssenza(fontScale: Float) {
    val absence = AbsenceRecord(
      id = "abs-1",
      date = absenceDay,
      type = AbsenceType.ABSENCE,
      hours = 6,
      justified = false,
    )
    val homework = Homework(
      id = "hw-abs",
      subject = SUBJECT_MATH,
      description = "Svolgere gli esercizi dal n. 42 al n. 56 a pagina 318 sullo studio di funzione razionale fratta e determinazione degli asintoti.",
      dueDate = "2026-11-24",
      assignedDate = absenceDay,
      teacher = TEACHER_LONG,
    )
    val absencesRepo = mockk<AbsencesRepository>(relaxed = true).also {
      every { it.observeAbsences() } returns flowOf(listOf(absence))
      every { it.observeAbsencesStuckSince() } returns flowOf(null)
    }
    val lessonsRepo = mockk<LessonsRepository>(relaxed = true).also {
      every { it.observeLessons() } returns flowOf(sampleLessons())
      every { it.observeTimetableTemplate() } returns flowOf(sampleTimetable())
    }
    val homeworkRepo = mockk<HomeworkRepository>(relaxed = true).also {
      every { it.observeHomeworks() } returns flowOf(listOf(homework))
    }
    val materialsRepo = mockk<MaterialsRepository>(relaxed = true).also {
      every { it.observeMaterials() } returns flowOf(listOf(sampleMaterial()))
    }
    val vm = AbsencesViewModel(absencesRepo, lessonsRepo, homeworkRepo, materialsRepo)
    showForSheet(fontScale) {
      AbsencesRoute(initialAbsenceId = "abs-1", onBack = {}, viewModel = vm)
    }
  }

  private fun agendaViewModel(): AgendaViewModel {
    val customEvent = CustomEvent(
      id = "ev-1",
      title = "Verifica scritta di matematica su limiti, derivate e studio completo di funzione",
      description = "Ripassare tutti gli esercizi svolti in classe sulle forme indeterminate, sui teoremi del calcolo differenziale e sul tracciamento del grafico probabile.",
      subject = SUBJECT_MATH,
      date = today.plusDays(1).toString(),
      time = "09:00",
      category = AgendaCategory.ASSESSMENT,
    )
    val customItem = AgendaItem(
      id = "ev-1",
      title = customEvent.title,
      subtitle = SUBJECT_MATH,
      date = customEvent.date,
      time = customEvent.time,
      detail = customEvent.description,
      subject = SUBJECT_MATH,
      teacher = TEACHER_LONG,
      category = AgendaCategory.ASSESSMENT,
    )
    val registerHomework = AgendaItem(
      id = "ag-reg",
      title = "Traduzione e analisi grammaticale del brano di storia antica a pagina 214",
      subtitle = SUBJECT_ITALIAN,
      date = today.plusDays(2).toString(),
      detail = "Completare la traduzione sul quaderno e preparare una breve esposizione orale dei temi principali del capitolo.",
      subject = SUBJECT_ITALIAN,
      teacher = "PROF. MATTEO SANTORO",
      category = AgendaCategory.HOMEWORK,
    )
    val agendaRepo = mockk<AgendaRepository>(relaxed = true).also {
      every { it.observeAgenda() } returns flowOf(listOf(customItem, registerHomework))
      every { it.observeCustomEvents() } returns flowOf(listOf(customEvent))
      every { it.observeAgendaStuckSince() } returns flowOf(null)
      every { it.beginCategoryEdit(any()) } answers {
        AgendaCategoryEdit("studente", schoolYear.id, firstArg())
      }
    }
    val prefsRepo = mockk<ViewPreferencesRepository>(relaxed = true).also {
      every { it.observeAgendaViewMode() } returns flowOf(AgendaViewMode.MONTH)
    }
    val lessonsRepo = mockk<LessonsRepository>(relaxed = true).also {
      every { it.observeLessons() } returns flowOf(sampleLessons())
      every { it.observeTimetableTemplate() } returns flowOf(sampleTimetable())
    }
    val gradesRepo = mockk<GradesRepository>(relaxed = true).also {
      every { it.observeGrades() } returns flowOf(sampleGrades())
      every { it.observeSubjects() } returns flowOf(
        listOf(
          Subject("1", SUBJECT_MATH, 1),
          Subject("2", SUBJECT_ITALIAN, 2),
          Subject("3", SUBJECT_SCIENCE, 3),
          Subject("4", SUBJECT_HISTORY, 4),
          Subject("5", SUBJECT_SYSTEMS, 5),
        ),
      )
    }
    return AgendaViewModel(agendaRepo, dashboardRepo(), prefsRepo, lessonsRepo, gradesRepo)
  }

  private fun openAgendaNuovo(fontScale: Float) {
    val vm = agendaViewModel()
    showForSheet(fontScale) { AgendaRoute(viewModel = vm) }
    clickLabel("Nuovo evento")
  }

  private fun openAgendaDettaglio(fontScale: Float) {
    val vm = agendaViewModel()
    showForSheet(fontScale) { AgendaRoute(initialAgendaId = "ev-1", viewModel = vm) }
  }

  private fun openAgendaTipo(fontScale: Float) {
    val vm = agendaViewModel()
    showForSheet(fontScale) { AgendaDetailRoute(entryId = "ag-reg", onBack = {}, viewModel = vm) }
    clickLabel("Compito")
  }

  private fun openAgendaModifica(fontScale: Float) {
    val vm = agendaViewModel()
    showForSheet(fontScale) { AgendaDetailRoute(entryId = "ev-1", onBack = {}, viewModel = vm) }
    if (buttons("Modifica") == 0) clickLabel("Altro", settle = 600)
    clickLabel("Modifica")
  }

  private fun openCircolare(fontScale: Float) {
    val comm = Communication(
      id = "cir-1",
      pubId = "cir-1",
      evtCode = "CIR",
      title = "Circolare n. 142 — Uscita didattica al Laboratorio Nazionale di Fisica Nucleare e convegno scientifico",
      contentPreview = "Si comunica agli studenti delle classi quinte e alle famiglie l'organizzazione dell'uscita didattica.",
      sender = "DIRIGENZA SCOLASTICA — LICEO SCIENTIFICO STATALE",
      date = "2026-11-17",
      read = false,
      attachments = listOf(
        RemoteAttachment(
          id = "att-1",
          name = "Programma dettagliato uscita didattica e modulo autorizzazione.pdf",
          mimeType = "application/pdf",
        ),
      ),
      needsAck = true,
      needsJoin = true,
      needsReply = true,
      needsFile = true,
      joinReply = NoticeboardReply.PENDING,
      signReply = NoticeboardReply.PENDING,
    )
    val detail = CommunicationDetail(
      communication = comm,
      content = "Si informano le famiglie e gli studenti delle classi quinte che mercoledì 2 dicembre si terrà la visita guidata presso il Laboratorio Nazionale di Fisica Nucleare con seminario introduttivo sulla fisica delle particelle.\n\n" +
        "La partenza è prevista alle ore 07:45 dal piazzale dell'istituto e il rientro intorno alle ore 17:30. Si prega di confermare la presa visione e l'adesione entro lunedì 25 novembre e di consegnare l'autorizzazione firmata sul portale scolastico.",
      portalDetailUrl = "https://web.spaggiari.eu/sif/app/default/bacheca_personale.php?com_id=142",
      signatureChecked = true,
      sourceStudentId = "studente",
      sourceSchoolYearId = schoolYear.id,
    )
    val repo = mockk<CommunicationsRepository>(relaxed = true).also {
      every { it.observeCommunications() } returns flowOf(listOf(comm))
      every { it.observeCommunicationsStuckSince() } returns flowOf(null)
      every { it.observeNotes() } returns flowOf(emptyList())
      coEvery { it.getCommunicationDetail("cir-1", "CIR") } returns Result.success(detail)
      coEvery { it.refreshCommunications(any()) } returns Result.success(listOf(comm))
    }
    val vm = boardViewModel(repo, dashboardRepo())
    showForSheet(fontScale) {
      CommunicationsRoute(
        initialCommunicationPubId = "cir-1",
        initialCommunicationEvtCode = "CIR",
        viewModel = vm,
      )
    }
  }

  private fun openNota(fontScale: Float) {
    val note = Note(
      id = "n-1",
      categoryCode = "NTCL",
      categoryLabel = "Nota disciplinare di classe",
      title = "Richiamo collettivo durante l'esercitazione di laboratorio di fisica sperimentale",
      contentPreview = "Durante l'ora di laboratorio alcuni gruppi non hanno rispettato le consegne di sicurezza.",
      date = "2026-11-15",
      author = TEACHER_LONG,
      read = false,
      severity = "warning",
    )
    val detail = NoteDetail(
      note = note,
      content = "Durante l'esercitazione pratica di laboratorio sulle misure di ottica geometrica diversi gruppi hanno continuato a parlare ad alta voce interrompendo la spiegazione delle procedure di sicurezza e ritardando la consegna della relazione scritta.\n\n" +
        "Si richiama l'intera classe a mantenere un comportamento collaborativo e responsabile nelle prossime attività sperimentali.",
    )
    val repo = mockk<CommunicationsRepository>(relaxed = true).also {
      every { it.observeCommunications() } returns flowOf(emptyList())
      every { it.observeCommunicationsStuckSince() } returns flowOf(null)
      every { it.observeNotes() } returns flowOf(listOf(note))
      coEvery { it.getNoteDetail("n-1", "NTCL") } returns Result.success(detail)
      coEvery { it.refreshCommunications(any()) } returns Result.success(emptyList())
    }
    val vm = boardViewModel(repo, dashboardRepo())
    showForSheet(fontScale) {
      CommunicationsRoute(
        initialTab = "notes",
        initialNoteId = "n-1",
        initialNoteCategoryCode = "NTCL",
        viewModel = vm,
      )
    }
  }

  private fun openPunteggio(fontScale: Float) {
    val current = StudentScoreSnapshot(
      score = 81.4,
      label = "Molto buono",
      computedAtEpochMillis = 1_795_000_000_000L,
      components = listOf(
        StudentScoreComponent("Media voti", 38.0, 45.0, 0.45),
        StudentScoreComponent("Presenza e puntualità", 24.4, 30.0, 0.30),
        StudentScoreComponent("Voti dal 7 in su", 19.0, 25.0, 0.25),
      ),
      sharePayload = "payload-corrente",
    )
    val imported = current.copy(score = 76.8, label = "Buono", sharePayload = "payload-finto")
    val comparison = StudentScoreComparison(current = current, imported = imported, difference = 4.6)
    val repo = mockk<StudentScoreRepository>(relaxed = true).also {
      every { it.observeCurrentScore() } returns flowOf(current)
      every { it.observeSnapshots() } returns flowOf(listOf(current))
      coEvery { it.refreshStudentScore(any()) } returns Result.success(current)
      coEvery { it.importPayload("payload-finto") } returns Result.success(comparison)
    }
    val vm = StudentScoreViewModel(repo)
    showForSheet(fontScale) {
      StudentScoreRoute(initialImportPayload = "payload-finto", onBack = {}, viewModel = vm)
    }
  }

  private fun openCompito(fontScale: Float) {
    val hw = Homework(
      id = "hw-1",
      subject = SUBJECT_MATH,
      description = "Studiare il paragrafo sulle derivate delle funzioni composte e svolgere gli esercizi applicativi sul quaderno.",
      dueDate = today.plusDays(2).toString(),
      assignedDate = absenceDay,
      teacher = TEACHER_LONG,
      source = HomeworkSource.DEDICATED,
      attachments = listOf(
        RemoteAttachment("hw-att-1", "Scheda esercizi integrativi derivate e massimi relativi.pdf", mimeType = "application/pdf"),
      ),
    )
    val detail = HomeworkDetail(
      homework = hw,
      fullText = "Studiare in modo approfondito i paragrafi 4 e 5 del capitolo sulle derivate delle funzioni composte e inverse. Svolgere tutti gli esercizi guidati dal n. 112 al n. 130 a pagina 402, riportando tutti i passaggi algebrici e il dominio di derivabilità.\n\n" +
        "Preparare inoltre due domande di chiarimento sui punti che risultano meno immediati in vista della verifica scritta della settimana prossima.",
      assignedDate = absenceDay,
      teacher = TEACHER_LONG,
    )
    val repo = mockk<HomeworkRepository>(relaxed = true).also {
      every { it.observeHomeworks() } returns flowOf(listOf(hw))
      coEvery { it.getHomeworkDetail("hw-1") } returns Result.success(detail)
      coEvery { it.refreshHomeworks(any()) } returns Result.success(listOf(hw))
    }
    val vm = HomeworkViewModel(repo)
    showForSheet(fontScale) {
      HomeworkRoute(initialHomeworkId = "hw-1", onBack = {}, onOpenHomework = null, viewModel = vm)
    }
  }

  private fun materialsViewModel(): Pair<MaterialsViewModel, MaterialItem> {
    val item = sampleMaterial()
    val asset = MaterialAsset(
      id = item.id,
      title = item.title,
      objectType = "text",
      textPreview = "Sintesi operativa per il ripasso dell'unità didattica su limiti, continuità e calcolo differenziale.\n\n" +
        "1. Verificare sempre il dominio naturale della funzione e studiare il comportamento agli estremi tramite limiti notevoli.\n" +
        "2. Calcolare la derivata prima per determinare gli intervalli di monotonia, i punti stazionari e gli eventuali massimi e minimi relativi.\n" +
        "3. Utilizzare la derivata seconda per individuare la concavità e i punti di flesso, completando il tracciamento del grafico probabile.",
    )
    val repo = mockk<MaterialsRepository>(relaxed = true).also {
      every { it.observeMaterials() } returns flowOf(listOf(item))
      every { it.observeMaterialsRefreshMetadata() } returns flowOf(RepositoryRefreshMetadata())
      coEvery { it.openAsset(any()) } returns Result.success(asset)
      coEvery { it.refreshMaterials(any()) } returns Result.success(listOf(item))
    }
    return MaterialsViewModel(repo) to item
  }

  private fun openMaterialeAnteprima(fontScale: Float) {
    val (vm, item) = materialsViewModel()
    showForSheet(fontScale) { MaterialsRoute(onBack = {}, onOpenMaterial = null, viewModel = vm) }
    clickLabel(item.title, substring = true)
  }

  private fun openMaterialeDettaglio(fontScale: Float) {
    val (vm, item) = materialsViewModel()
    showForSheet(fontScale) { MaterialsRoute(onBack = {}, onOpenMaterial = null, viewModel = vm) }
    clickLabel("Azioni per ${item.title}", settle = 600)
    clickLabel("Dettagli")
  }

  private fun documentsViewModel(): Pair<DocumentsViewModel, DocumentItem> {
    val doc = DocumentItem(
      id = "doc-1",
      title = "Regolamento di istituto e patto educativo di corresponsabilità 2026-2027",
      detail = "Documento ufficiale pubblicato dalla segreteria didattica · Aggiornato a novembre 2026 · Formato PDF",
      kind = DocumentKind.DOCUMENT,
    )
    val book = Schoolbook(
      id = "bk-1",
      isbn = "9788808520418",
      title = "Corso di fisica sperimentale: meccanica, termodinamica, onde ed elettromagnetismo",
      subtitle = "Volume 3 per il quinto anno dei licei scientifici con eserciziario multimediale",
      volume = "Vol. 3",
      author = "Ugo Amaldi · Giovanni Bianchi",
      publisher = "Zanichelli Editore",
      subject = "FISICA E LABORATORIO DI FISICA",
      price = 36.90,
      toBuy = true,
      newAdoption = true,
      recommended = true,
      recommendedFor = "Classe 5ª B — Indirizzo Scienze Applicate",
    )
    val course = SchoolbookCourse(
      id = "crs-1",
      title = "Classe 5ª B — Liceo Scientifico Scienze Applicate",
      books = listOf(book),
    )
    val repo = mockk<DocumentsRepository>(relaxed = true).also {
      every { it.observeDocuments() } returns flowOf(listOf(doc))
      every { it.observeSchoolbooks() } returns flowOf(listOf(course))
      every { it.observeDocumentsRefreshMetadata() } returns flowOf(RepositoryRefreshMetadata())
      every { it.observeSchoolbooksRefreshMetadata() } returns flowOf(RepositoryRefreshMetadata())
      coEvery { it.refreshDocuments(any()) } returns Result.success(listOf(doc))
    }
    return DocumentsViewModel(repo) to doc
  }

  private fun openLibro(fontScale: Float) {
    val (vm, _) = documentsViewModel()
    showForSheet(fontScale) { DocumentsRoute(onBack = {}, onOpenDocument = null, viewModel = vm) }
    clickLabel("Libri", settle = 800)
    clickLabel("Corso di fisica sperimentale", substring = true)
  }

  private fun openDocumento(fontScale: Float) {
    val (vm, doc) = documentsViewModel()
    showForSheet(fontScale) { DocumentsRoute(onBack = {}, onOpenDocument = null, viewModel = vm) }
    clickLabel("Azioni per ${doc.title}", settle = 600)
    clickLabel("Dettagli")
  }

  private fun gradesViewModel(): GradesViewModel {
    val repo = mockk<GradesRepository>(relaxed = true).also {
      every { it.observeGrades() } returns flowOf(sampleGrades())
      every { it.observePeriods() } returns flowOf(samplePeriods())
      every { it.observeSeenGradeStates() } returns flowOf(emptyList())
      every { it.observeSubjectGoals() } returns flowOf(
        listOf(SubjectGoal("studente", SUBJECT_MATH, periodCode = null, targetAverage = 8.5)),
      )
    }
    val years = mockk<SchoolYearRepository>(relaxed = true).also {
      every { it.observeSelectedSchoolYear() } returns flowOf(schoolYear)
      every { it.observeAvailableSchoolYears() } returns flowOf(listOf(schoolYear))
    }
    return GradesViewModel(repo, dashboardRepo(), years)
  }

  private fun openMateria(fontScale: Float) {
    val vm = gradesViewModel()
    showForSheet(fontScale) { GradesRoute(viewModel = vm) }
    clickLabel("Per materia", settle = 800)
    clickLabel("Matematica e complementi", substring = true)
  }

  private fun openObiettivo(fontScale: Float) {
    openMateria(fontScale)
    clickLabel("Obiettivo 8,5", substring = true)
  }

  private fun openVotoVoti(fontScale: Float) {
    val vm = gradesViewModel()
    showForSheet(fontScale) { GradesRoute(initialGradeId = "g-1", viewModel = vm) }
  }

  private fun openDocente(fontScale: Float) {
    val lessonsRepo = mockk<LessonsRepository>(relaxed = true).also {
      every { it.observeLessons() } returns flowOf(sampleLessons())
    }
    val gradesRepo = mockk<GradesRepository>(relaxed = true).also {
      every { it.observeGrades() } returns flowOf(sampleGrades())
      every { it.observeSubjects() } returns flowOf(
        listOf(Subject("1", SUBJECT_MATH, 1, teachers = listOf(TEACHER_LONG))),
      )
    }
    val materialsRepo = mockk<MaterialsRepository>(relaxed = true).also {
      every { it.observeMaterials() } returns flowOf(listOf(sampleMaterial()))
    }
    val vm = ProfessorsViewModel(lessonsRepo, gradesRepo, materialsRepo)
    showForSheet(fontScale) { ProfessorsRoute(onBack = {}, onOpenProfessor = null, viewModel = vm) }
    clickLabel("Marchetti-Bellini", substring = true)
  }

  private fun openVotoHome(fontScale: Float) {
    val snapshot = DashboardSnapshot(
      profile = StudentProfile(id = "studente", name = "Giulia", surname = "Marchetti"),
      averageLabel = "7,67",
      averageNumeric = 7.67,
      recentGrades = sampleGrades(),
      unseenGrades = listOf(sampleGrades().first()),
      syncStatus = SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = 1_795_000_000_000L),
    )
    val lessonsRepo = mockk<LessonsRepository>(relaxed = true).also {
      every { it.observeTimetableTemplate() } returns flowOf(TimetableTemplate())
    }
    val vm = DashboardViewModel(dashboardRepo(snapshot), lessonsRepo)
    showForSheet(fontScale) {
      DashboardRoute(
        onNavigateGrades = {},
        onNavigateAgenda = {},
        onNavigateLessons = {},
        onNavigateCommunications = {},
        onOpenGrade = {},
        viewModel = vm,
      )
    }
    clickLabel("Matematica e complementi", substring = true)
  }

  private fun lessonsViewModel(): Pair<LessonsViewModel, TimetableTemplate> {
    val timetable = sampleTimetable()
    val repo = mockk<LessonsRepository>(relaxed = true).also {
      every { it.observeLessons() } returns flowOf(sampleLessons())
      every { it.observeTimetableTemplate() } returns flowOf(timetable)
    }
    return LessonsViewModel(repo) to timetable
  }

  private fun openOrarioSlot(fontScale: Float) {
    val (vm, timetable) = lessonsViewModel()
    showForSheet(fontScale) { LessonsRoute(onBack = {}, viewModel = vm) }
    vm.openSlot(timetable.slots.first(), timetable)
    advance(1_500)
  }

  private fun openOrarioModifica(fontScale: Float) {
    val (vm, timetable) = lessonsViewModel()
    showForSheet(fontScale) { LessonsRoute(onBack = {}, viewModel = vm) }
    vm.startEditing(timetable.slots.first(), timetable)
    advance(1_500)
  }

  private fun openColoreMateria(fontScale: Float) {
    val settings = AppSettings(
      themeMode = ThemeMode.LIGHT,
      subjectColors = mapOf("x:sistemi automatici e telecomunicazioni" to 0xFF2E7D32.toInt()),
    )
    val settingsRepo = mockk<SettingsRepository>(relaxed = true).also {
      every { it.observeSettings() } returns flowOf(settings)
      every { it.observeNotificationRuntimeState() } returns flowOf(NotificationRuntimeState())
    }
    val authRepo = mockk<dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository>(relaxed = true).also {
      every { it.session } returns MutableStateFlow(
        UserSession("token", "studente", "S1", StudentProfile(id = "studente", name = "Giulia", surname = "Marchetti")),
      )
    }
    val yearsRepo = mockk<SchoolYearRepository>(relaxed = true).also {
      every { it.observeSelectedSchoolYear() } returns flowOf(schoolYear)
      every { it.observeAvailableSchoolYears() } returns flowOf(listOf(schoolYear))
    }
    val capabilityResolver = mockk<CapabilityResolver>(relaxed = true).also {
      every { it.observeCapabilityMatrix() } returns flowOf(emptyList())
    }
    val backupRepo = mockk<AppBackupRepository>(relaxed = true)
    val gradesRepo = mockk<GradesRepository>(relaxed = true).also {
      every { it.observeSubjects() } returns flowOf(
        listOf(
          Subject("1", SUBJECT_SYSTEMS, 1),
          Subject("2", SUBJECT_MATH, 2),
          Subject("3", SUBJECT_ITALIAN, 3),
        ),
      )
    }
    val lessonsRepo = mockk<LessonsRepository>(relaxed = true).also {
      every { it.observeTimetableTemplate() } returns flowOf(TimetableTemplate())
    }
    val vm = SettingsViewModel(
      settingsRepository = settingsRepo,
      authRepository = authRepo,
      schoolYearRepository = yearsRepo,
      capabilityResolver = capabilityResolver,
      appBackupRepository = backupRepo,
      applicationContext = compose.activity.applicationContext,
      gradesRepository = gradesRepo,
      lessonsRepository = lessonsRepo,
    )
    val assistant = mockk<AssistantSettingsViewModel>(relaxed = true).also {
      every { it.state } returns MutableStateFlow(AssistantSettingsUiState())
      every { it.effects } returns MutableSharedFlow()
    }
    showForSheet(fontScale, settings = settings) {
      SettingsRoute(
        viewModel = vm,
        assistantViewModel = assistant,
        accountVisible = MutableStateFlow(false),
        accountState = MutableStateFlow(AccountState.SignedOut),
      )
    }
    clickLabel("Aspetto", settle = 1_000)
    clickLabel("Colori delle materie", settle = 1_000)
    clickLabel("Sistemi automatici e telecomunicazioni", substring = true)
  }
}
