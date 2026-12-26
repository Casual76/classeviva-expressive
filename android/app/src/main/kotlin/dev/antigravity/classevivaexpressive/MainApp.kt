package dev.antigravity.classevivaexpressive

import dev.antigravity.classevivaexpressive.core.designsystem.theme.studentIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.identity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.StudentAvatar
import dev.antigravity.classevivaexpressive.core.designsystem.theme.toFluid
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.fluidengine.ui.fluid.FluidAmbientSurface
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSizing
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainer
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.LocalFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.fluidGlassId
import dev.antigravity.fluidengine.ui.fluid.fluidReadingWidth
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidGauge
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeStyle
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDot
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectSwatchDot
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectPalette
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.classevivaexpressive.core.domain.model.toJustifyLabel
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.isSpecified
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScreenMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackGitHub
import dev.antigravity.fluidengine.feedback.FluidFeedbackHost
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabels
import dev.antigravity.fluidengine.feedback.LocalFluidFeedback
import dev.antigravity.fluidengine.feedback.rememberFluidFeedbackState
import dev.antigravity.fluidengine.security.FluidAppLockHost
import dev.antigravity.fluidengine.security.FluidSecurityLabels
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareLabels
import dev.antigravity.classevivaexpressive.cie.CieBrowserSession
import dev.antigravity.classevivaexpressive.cie.CieLoginActivity
import dev.antigravity.classevivaexpressive.cie.CieLoginOutcome
import dev.antigravity.classevivaexpressive.core.domain.model.AuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.PortalAuthenticationState
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.autofill.contentType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import dev.antigravity.classevivaexpressive.core.data.notifications.schoolNotifyCenter
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPagePublisher
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaPagePublisher
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalFluidConfirmationState
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalSchoolFileViewer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolFileViewerOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerRequest
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerRequestSaver
import dev.antigravity.classevivaexpressive.core.designsystem.theme.countLabel
import dev.antigravity.classevivaexpressive.viewer.SchoolFileViewerHost
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.feature.absences.AbsencesRoute
import dev.antigravity.classevivaexpressive.feature.agenda.AgendaDetailRoute
import dev.antigravity.classevivaexpressive.feature.agenda.AgendaRoute
import dev.antigravity.classevivaexpressive.feature.agenda.AgendaViewModel
import dev.antigravity.classevivaexpressive.feature.communications.CommunicationsRoute
import dev.antigravity.classevivaexpressive.feature.communications.CommunicationsViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.AnalyticsRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DashboardRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DocumentsRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DocumentDetailRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DocumentsViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.HomeworkRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.HomeworkDetailRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.HomeworkViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.MaterialsRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.MaterialDetailRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.MaterialsViewModel
import dev.antigravity.classevivaexpressive.feature.dashboard.StudentScoreRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.SubjectHubRoute
import dev.antigravity.classevivaexpressive.feature.grades.GradesRoute
import dev.antigravity.classevivaexpressive.feature.grades.GradeDetailRoute
import dev.antigravity.classevivaexpressive.feature.grades.GradesViewModel
import dev.antigravity.classevivaexpressive.feature.lessons.LessonsRoute
import dev.antigravity.classevivaexpressive.feature.lessons.ProfessorsRoute
import dev.antigravity.classevivaexpressive.feature.lessons.ProfessorDetailRoute
import dev.antigravity.classevivaexpressive.feature.lessons.ProfessorsViewModel
import dev.antigravity.classevivaexpressive.feature.settings.SettingsRoute
import dev.antigravity.classevivaexpressive.core.assistant.actions.AppPage
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaNavigator
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaOverlayHost
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaPageContext
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaRouteContexts
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaViewModel
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaDefaults
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHome
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaUnavailable
import dev.antigravity.fluidengine.aiui.aria.fluidAskAriaPage
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import androidx.compose.foundation.layout.BoxScope
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChromeController
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidBottomInset
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationDelivery
import dev.antigravity.fluidengine.viewer.FluidViewerResumeStore
import dev.antigravity.fluidengine.viewer.office.FluidOfficeLicensesItalian
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfLicensesItalian
import dev.antigravity.classevivaexpressive.wear.watchapp.WatchAppDestination
import dev.antigravity.classevivaexpressive.wear.watchapp.WatchAppRoute
import dev.antigravity.classevivaexpressive.core.data.update.ClassevivaUpdateChannel
import dev.antigravity.classevivaexpressive.wear.watchapp.WatchDeliveryLicensesItalian
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSelectHost
import dev.antigravity.fluidengine.ui.fluid.FluidSweepHost
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidTabBadge
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.rememberFluidConfirmationState
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Backpack
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.Campaign
import dev.antigravity.fluidengine.ui.fluid.icons.Checklist
import dev.antigravity.fluidengine.ui.fluid.icons.Error
import dev.antigravity.fluidengine.ui.fluid.icons.EventBusy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Gavel
import dev.antigravity.fluidengine.ui.fluid.icons.Group
import dev.antigravity.fluidengine.ui.fluid.icons.Home
import dev.antigravity.fluidengine.ui.fluid.icons.Insights
import dev.antigravity.fluidengine.ui.fluid.icons.Leaderboard
import dev.antigravity.fluidengine.ui.fluid.icons.MenuBook
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.icons.Shield
import dev.antigravity.fluidengine.ui.fluid.icons.Speed
import androidx.lifecycle.viewModelScope
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateController
import dev.antigravity.fluidengine.ui.fluid.FluidUpdatePromptSheet
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateUiState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidUpdateController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.navigateToPeer
import dev.antigravity.fluidengine.ui.page.FluidPageTransition
import dev.antigravity.fluidengine.ui.page.FluidPeerMove
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSweepController
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidLoading
import dev.antigravity.fluidengine.ui.theme.FluidScreenSurface
import dev.antigravity.fluidengine.ui.theme.FluidTone

internal val ClassevivaFeedbackConfig = FluidFeedbackConfig(
  appName = "Classeviva Expressive",
  github = FluidFeedbackGitHub(
    owner = "Casual76",
    repo = "classeviva-expressive",
    template = "app_bug_report.md",
    labels = listOf("bug", "app-report"),
  ),
)
internal const val AssistantHistoryRouteName = "assistant"
internal const val AssistantConversationRouteName = "assistant/{conversationId}"
private const val ConsumedAgendaRequestKey = "consumed-agenda-request"
private const val ConsumedGradeRequestKey = "consumed-grade-request"
private const val ConsumedHomeworkRequestKey = "consumed-homework-request"
private const val ConsumedMaterialRequestKey = "consumed-material-request"
private const val ConsumedDocumentRequestKey = "consumed-document-request"

/**
 * Le note disciplinari: una scheda della Bacheca, non una pagina a parte. Altro → Note, Aria e
 * `/open/notes` arrivano tutti qui, cosi' la barra mostra Bacheca e Indietro riporta a Home.
 */
internal const val NotesRoute = "communications?tab=notes"

/** Un compito dentro l'agenda porta questo prefisso davanti al suo id (`AgendaHomeworkMerge`). */
private const val HomeworkAgendaPrefix = "homework-"

private data class TopLevelDestination(
  val baseRoute: String,
  val navigateRoute: String,
  val label: String,
  val icon: ImageVector,
  val filledIcon: ImageVector,
)

private val topLevelDestinations = listOf(
  TopLevelDestination("home", "home", "Home", FluidIcons.Home, FluidIcons.Filled.Home),
  TopLevelDestination("grades", "grades", "Voti", FluidIcons.Leaderboard, FluidIcons.Filled.Leaderboard),
  TopLevelDestination("agenda", "agenda", "Agenda", FluidIcons.CalendarMonth, FluidIcons.Filled.CalendarMonth),
  TopLevelDestination("communications", "communications?tab=board", "Bacheca", FluidIcons.Campaign, FluidIcons.Filled.Campaign),
  TopLevelDestination("more", "more", "Altro", FluidIcons.Backpack, FluidIcons.Filled.Backpack),
)

internal val topLevelRouteOrder = topLevelDestinations.map { it.baseRoute }
internal val topLevelRoutes = topLevelRouteOrder.toSet()

@Composable
fun MainApp(
  viewModel: MainViewModel = hiltViewModel(),
  incomingIntents: Flow<Intent> = emptyFlow(),
  onIncomingIntentHandled: (Intent) -> Unit = {},
  /** Le scorciatoie di una tastiera fisica: vedi [KeyboardShortcut]. */
  shortcuts: Flow<KeyboardShortcut> = emptyFlow(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val sharedAppearance by viewModel.sharedAppearance.collectAsStateWithLifecycle()
  val selectedSchoolYear by viewModel.selectedSchoolYear.collectAsStateWithLifecycle()
  val tabBadges by viewModel.tabBadges.collectAsStateWithLifecycle()
  val pendingAuthConfirmation by viewModel.pendingAuthConfirmation.collectAsStateWithLifecycle()
  val linkYearSwitch by viewModel.linkYearSwitch.collectAsStateWithLifecycle()
  // L'aggiornamento dall'app: un controllore solo, alla radice, cosi' il foglio (qui) e la sezione delle
  // impostazioni (piu' in basso) parlano dello stesso download. Lo scope e' quello del ViewModel: un
  // download non si ferma cambiando pagina.
  val update = rememberFluidUpdateController(
    updater = viewModel.updater,
    scope = viewModel.viewModelScope,
    currentVersion = BuildConfig.VERSION_NAME.substringBefore("-"),
    ignoredVersion = uiState.settings.ignoredStableUpdateVersion,
    // La stessa linea che segue l'app orologio (WatchAppModule).
    channel = ClassevivaUpdateChannel.current,
    checkOnStart = true,
  )
  // "Piu' tardi": il foglio si chiude per questa sessione, e torna con un controllo nuovo (a mano,
  // dalle impostazioni) che trova ancora una versione.
  var updatePromptDismissed by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(update.state) {
    if (update.state is FluidUpdateUiState.Checking) updatePromptDismissed = false
  }
  val notificationHostState = rememberFluidNotificationHostState()
  val glassModalHostState = rememberFluidGlassModalHostState()
  val confirmationState = rememberFluidConfirmationState()
  var appLinkError by rememberSaveable { mutableStateOf<String?>(null) }
  LaunchedEffect(uiState.session?.studentId) { appLinkError = null }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    viewModel.onAppResumed()
  }

  LaunchedEffect(viewModel, notificationHostState) {
    viewModel.inAppNotifications.collect { notification ->
      // A queued item is still durable: rotation or process death can discard the in-memory FIFO.
      // Remove it from DataStore only after the card has really been laid out or consumed.
      val delivery = notificationHostState.show(notification)
      if (delivery != FluidNotificationDelivery.Rejected) {
        viewModel.acknowledgeInAppNotification(notification.id)
      }
    }
  }

  val context = LocalContext.current
  val appLock = remember(context) {
    (context.applicationContext as? ClassevivaExpressiveApp)?.appLock
  }
  val allowLeaving: () -> Unit = remember(appLock) { { appLock?.allowLeaving() } }
  var reauthenticationVisible by remember { mutableStateOf(false) }
  var authNoticeSequence by remember { mutableStateOf(0L) }
  val cieLauncher = rememberLauncherForActivityResult(CieLoginActivity.Contract(), viewModel::completeCieLogin)
  val openCieLogin: () -> Unit = {
    viewModel.beginCieLogin()?.let { epoch ->
      allowLeaving()
      runCatching { cieLauncher.launch(epoch) }.onFailure { viewModel.completeCieLogin(CieLoginOutcome.Failed) }
    }
  }
  LaunchedEffect(Unit) { runCatching { CieBrowserSession.clearIdle(context) } }
  var previousStudent by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(uiState.isLoading, uiState.session?.studentId) {
    if (!uiState.isLoading) {
      if (previousStudent != null && uiState.session == null) {
        reauthenticationVisible = false
        runCatching { CieBrowserSession.clearIdle(context, cancelActive = true) }
      }
      previousStudent = uiState.session?.studentId
    }
  }
  LaunchedEffect(uiState.authenticationSuccessVersion) {
    if (uiState.authenticationSuccessVersion > 0) reauthenticationVisible = false
  }
  LaunchedEffect(pendingAuthConfirmation) {
    val profileName = pendingAuthConfirmation ?: return@LaunchedEffect
    confirmationState.show(
      title = "Accesso completato",
      subtitle = profileName.takeIf(String::isNotBlank),
      preset = FluidConfirmationPreset.Success,
    )
    viewModel.consumeAuthConfirmation()
  }
  LaunchedEffect(uiState.authError, uiState.session?.studentId, reauthenticationVisible) {
    val error = uiState.authError
    if (error != null && uiState.session != null && !reauthenticationVisible) {
      authNoticeSequence++
      notificationHostState.show(FluidNotification(
        id = "authentication-error:$authNoticeSequence",
        title = "Accesso non completato",
        message = error,
        tone = FluidNotificationTone.Warning,
        durationMillis = 7_000L,
        actions = listOf(FluidNotificationAction("Riprova", { viewModel.clearAuthError(); reauthenticationVisible = true })),
      ))
    }
  }
  LaunchedEffect(uiState.isLoading, uiState.authentication, uiState.session?.studentId) {
    val restExpired = uiState.authentication.rest == RestAuthenticationState.REAUTHENTICATION_REQUIRED
    val portalExpired = uiState.authentication.portal == PortalAuthenticationState.REAUTHENTICATION_REQUIRED
    if (!uiState.isLoading && uiState.session != null && (restExpired || portalExpired)) {
      authNoticeSequence++
      notificationHostState.show(FluidNotification(
        id = "authentication:$authNoticeSequence",
        title = if (restExpired) "Accesso da aggiornare" else "Accesso al portale da aggiornare",
        message = if (restExpired) "Accedi di nuovo, con password o CIE, per riprendere gli aggiornamenti. I dati salvati restano disponibili offline."
          else "Il registro continua ad aggiornarsi. Per le funzioni del portale serve un nuovo accesso.",
        tone = FluidNotificationTone.Warning,
        durationMillis = 9_000L,
        actions = listOf(FluidNotificationAction("Accedi di nuovo", { reauthenticationVisible = true })),
      ))
    }
  }
  var notificationPermissionRequested by rememberSaveable { mutableStateOf(false) }
  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
    onResult = viewModel::onNotificationPermissionResult,
  )
  LaunchedEffect(
    uiState.isLoading,
    uiState.session?.studentId,
    uiState.settings.notificationPreferences.enabled,
    notificationPermissionRequested,
  ) {
    val shouldRequestPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      !uiState.isLoading &&
      uiState.session != null &&
      uiState.settings.notificationPreferences.enabled &&
      !notificationPermissionRequested &&
      context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
      android.content.pm.PackageManager.PERMISSION_GRANTED

    if (shouldRequestPermission) {
      notificationPermissionRequested = true
      allowLeaving()
      notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
  }

  ClassevivaExpressiveTheme(settings = uiState.settings, sharedAppearance = sharedAppearance) {
    val chromeController = rememberFluidChromeController()
    val sweepController = rememberFluidSweepController()
    val fallbackRootBackdrop = rememberGlassBackdrop()
    val ariaOverlaySlot = remember { AriaRootOverlaySlot() }
    val ariaModalHostState = rememberFluidGlassModalHostState()
    val viewerModalHostState = rememberFluidGlassModalHostState()
    var openViewerRequest by rememberSaveable(stateSaver = SchoolViewerRequestSaver) {
      mutableStateOf<SchoolViewerRequest?>(null)
    }
    val appGate = resolveMainAppGate(uiState)
    val currentStudentId = uiState.session?.studentId
    var lastViewerStudentId by rememberSaveable { mutableStateOf(currentStudentId) }
    val viewerSessionValid = appGate == MainAppGate.Authenticated &&
      (lastViewerStudentId == null || lastViewerStudentId == currentStudentId)
    // Ogni istanza del visore e' legata al proprio `ownerStudentId` e controlla questo riferimento
    // aggiornato sincronamente in composizione: dopo logout o cambio studente l'`onDispose` di un
    // foglio precedente resta permanentemente bloccato anche dopo che `lastViewerStudentId` passa
    // al nuovo studente.
    val liveViewerStudentId = remember { AtomicReference<String?>(null) }
    liveViewerStudentId.set(if (appGate == MainAppGate.Authenticated) currentStudentId else null)
    LaunchedEffect(appGate, currentStudentId) {
      when (appGate) {
        MainAppGate.Loading -> Unit
        MainAppGate.Login, MainAppGate.StorageUnavailable -> {
          openViewerRequest = null
          if (lastViewerStudentId != null) {
            withContext(Dispatchers.IO) {
              runCatching { File(context.cacheDir, "fluid-feedback").deleteRecursively() }
              runCatching { File(context.cacheDir, "fluid-share").deleteRecursively() }
              runCatching {
                val store = FluidViewerResumeStore.get(context)
                store.prune { false }
                store.flush()
              }
            }
          }
          lastViewerStudentId = null
        }
        MainAppGate.Authenticated -> {
          if (lastViewerStudentId != null && currentStudentId != lastViewerStudentId) {
            openViewerRequest = null
            withContext(Dispatchers.IO) {
              runCatching { File(context.cacheDir, "fluid-feedback").deleteRecursively() }
              runCatching { File(context.cacheDir, "fluid-share").deleteRecursively() }
              runCatching {
                val store = FluidViewerResumeStore.get(context)
                store.prune { false }
                store.flush()
              }
            }
          }
          lastViewerStudentId = currentStudentId
        }
      }
    }
    val schoolFileViewer = remember(ariaOverlaySlot) {
      SchoolFileViewerOpener { files, initial ->
        if (files.isNotEmpty()) {
          ariaOverlaySlot.dismiss?.invoke()
          openViewerRequest = SchoolViewerRequest(files, initial)
        }
      }
    }
    LaunchedEffect(chromeController, shortcuts) {
      shortcuts.collect { if (it == KeyboardShortcut.Refresh) chromeController.refreshFront() }
    }
    CompositionLocalProvider(
      LocalFluidNotificationHostState provides notificationHostState,
      LocalFluidGlassModalHostState provides glassModalHostState,
      LocalFluidConfirmationState provides confirmationState,
      LocalAllowAppLeaving provides allowLeaving,
      LocalAriaOpener provides ariaOverlaySlot.open,
      LocalSchoolFileViewer provides schoolFileViewer,
    ) {
      FluidMotionPolicyProvider {
        val feedbackScopeKey = "${appGate.name}:${currentStudentId.orEmpty()}"
        val rootSurfaceContent: @Composable () -> Unit = {
          // Scope legato a gate + studente: su logout o cambio studente l'host di feedback (incluso
          // `FluidShareSheet` e l'eventuale `shareItem` ZIP) viene smontato e ricreato da zero.
          key(feedbackScopeKey) {
            val feedbackState = rememberFluidFeedbackState(config = ClassevivaFeedbackConfig)
            FluidFeedbackHost(
              state = feedbackState,
              labels = FluidFeedbackLabels(),
              shareLabels = FluidShareLabels(),
            ) {
            FluidScreenSurface(modifier = Modifier.fillMaxSize()) {
              FluidSweepHost(controller = sweepController, modifier = Modifier.fillMaxSize()) {
                FluidSelectHost(modifier = Modifier.fillMaxSize()) {
                  Box(modifier = Modifier.fillMaxSize()) {
                // Quando un foglio/avviso di Aria o il visore file in-app e' aperto sul proprio host
                // dedicato, oscura semanticamente pagina, modali sottostanti e superficie Aria
                // cosi' TalkBack non attraversa lo scrim verso il contenuto dietro.
                Box(
                  modifier = Modifier
                    .fillMaxSize()
                    .then(
                      if (ariaModalHostState.isPresenting || viewerModalHostState.isPresenting) {
                        Modifier.clearAndSetSemantics { hideFromAccessibility() }
                      } else {
                        Modifier
                      },
                    ),
                ) {
                // The page under an open glass modal stays visible — that is the point of the material —
                // so it has to be taken away from accessibility by hand, or TalkBack walks through the
                // scrim into content the eye can plainly see is behind something.
                Box(modifier = Modifier.fillMaxSize().fluidGlassModalObscured()) {
                  when (appGate) {
                    MainAppGate.Loading -> LoadingScreen()
                    MainAppGate.StorageUnavailable -> StorageUnavailableScreen(
                      isRetrying = uiState.isAuthenticating,
                      error = uiState.authError,
                      onRetry = viewModel::retryStorageRestore,
                      canStartOver = viewModel.canStartOver.collectAsStateWithLifecycle().value,
                      onStartOver = viewModel::startOver,
                    )
                    MainAppGate.Login -> LoginScreen(
                      isLoading = uiState.isAuthenticating,
                      error = uiState.authError,
                      onClearError = viewModel::clearAuthError,
                      onLogin = viewModel::login,
                      onCieLogin = openCieLogin,
                    )
                    MainAppGate.Authenticated -> AuthenticatedApp(
                      chromeController = chromeController,
                      ariaOverlaySlot = ariaOverlaySlot,
                      ariaModalHostState = ariaModalHostState,
                      update = update,
                      onSkipUpdate = { version ->
                        viewModel.ignoreUpdateVersion(version)
                        update.reset()
                      },
                      incomingIntents = incomingIntents,
                      onIncomingIntentHandled = { intent ->
                        appLinkError = null
                        onIncomingIntentHandled(intent)
                      },
                      studentId = uiState.session?.studentId.orEmpty(),
                      schoolYearId = selectedSchoolYear?.id,
                      schoolYearLabel = selectedSchoolYear?.label,
                      // Lo stesso nome delle Impostazioni e dell'hub «Altro» (vedi `studentIdentity`).
                      studentName = uiState.session?.profile?.identity()?.takeIf { it.hasName }?.displayName,
                      schoolClass = uiState.session?.profile?.schoolClass?.takeIf(String::isNotBlank),
                      tabBadges = tabBadges,
                      syncStatus = viewModel.syncStatus,
                      moreHubSummary = viewModel.moreHubSummary,
                      moreHubRefreshingFor = viewModel.moreHubRefreshingFor,
                      onRefreshMoreHub = viewModel::refreshMoreHub,
                      // Le stesse cose che coprono la barra: un modale, il visore, l'accesso, un avviso.
                      // Ctrl+1…5 non deve cambiare sezione sotto qualcosa che la nasconde.
                      isShellObscured = {
                        openViewerRequest != null ||
                          reauthenticationVisible ||
                          appLinkError != null ||
                          glassModalHostState.isOnScreen ||
                          viewerModalHostState.isPresenting ||
                          confirmationState.isVisible
                      },
                      linkYearSwitch = linkYearSwitch,
                      onSwitchSchoolYear = viewModel::switchSchoolYearForLink,
                      onLinkYearSwitchConsumed = viewModel::consumeLinkYearSwitch,
                      onAppLinkRejected = { mismatch ->
                        appLinkError = when (mismatch) {
                          AppLinkScopeMismatch.STUDENT -> "Questa notifica appartiene a un altro account. Accedi con l’account che l’ha ricevuta."
                          AppLinkScopeMismatch.SCHOOL_YEAR -> "Questa notifica riguarda un altro anno scolastico. Seleziona quell’anno nelle impostazioni per consultare i suoi dati."
                          null -> "Non riesco ad aprire questo collegamento. Puoi raggiungere i dati dalla sezione corrispondente."
                        }
                      },
                      shortcuts = shortcuts,
                      authentication = uiState.authentication,
                      authenticating = uiState.isAuthenticating,
                      onReauthenticate = { viewModel.clearAuthError(); reauthenticationVisible = true },
                      onCieLogin = openCieLogin,
                      onLogout = viewModel::logout,
                      onDismissViewer = { openViewerRequest = null },
                    )
                  }
                }
                // This is the direct result of a tap, so explain it immediately even while an older
                // session/sync notice is waiting in the transient notification queue.
                appLinkError?.let { message ->
                  FluidAlert(
                    onDismissRequest = { appLinkError = null },
                    title = "Collegamento non disponibile",
                    message = message,
                    actions = listOf(FluidAlertAction("Chiudi", { appLinkError = null }, FluidAlertAction.Emphasis.Preferred)),
                  )
                }
                AuthenticationSheet(
                  visible = reauthenticationVisible && uiState.session != null,
                  initialUsername = uiState.session?.username.orEmpty(),
                  busy = uiState.isAuthenticating,
                  error = uiState.authError,
                  onDismiss = { viewModel.clearAuthError(); reauthenticationVisible = false },
                  onClearError = viewModel::clearAuthError,
                  onLogin = viewModel::login,
                  onCieLogin = openCieLogin,
                )
                // Above the tab bar — the reason the modal lives in-root at all — and below Aria &
                // notifications so the user can ask Aria directly about an open detail sheet.
                FluidGlassModalHost(
                  state = glassModalHostState,
                  backdrop = chromeController.activeBackdrop.value,
                )
                if (ariaOverlaySlot.isActive && glassModalHostState.isOnScreen) {
                  Box(
                    modifier = Modifier
                      .fillMaxSize()
                      .pointerInput(ariaOverlaySlot) {
                        awaitEachGesture {
                          val down = awaitFirstDown(requireUnconsumed = false)
                          down.consume()
                          val up = waitForUpOrCancellation()
                          if (up != null) {
                            up.consume()
                            ariaOverlaySlot.dismiss?.invoke()
                          }
                        }
                      },
                  )
                }
                ariaOverlaySlot.overlay?.invoke(this, chromeController.activeBackdrop.value ?: fallbackRootBackdrop)
                }
                FluidGlassModalHost(
                  state = ariaModalHostState,
                  backdrop = chromeController.activeBackdrop.value ?: fallbackRootBackdrop,
                )
                // Visore in-app Fluid Engine 4.0 R35 (`FluidFileViewer` in foglio): dichiara
                // `LocalFluidBottomInset = 0.dp` per tenere la fila in basso a 28 dp dal bordo (F6C.20)
                // e usa un host modali dedicato sopra la shell ma sotto le notifiche di sistema.
                CompositionLocalProvider(
                  LocalFluidGlassModalHostState provides viewerModalHostState,
                  LocalFluidBottomInset provides 0.dp,
                ) {
                  val activeViewerRequest = openViewerRequest.takeIf { viewerSessionValid }
                  SchoolFileViewerHost(
                    request = activeViewerRequest,
                    onDismissRequest = { openViewerRequest = null },
                    navigator = AriaNavigator { _, _ -> openViewerRequest = null },
                    ownerStudentId = currentStudentId,
                    isOwnerSessionActive = { owner ->
                      owner != null && liveViewerStudentId.get() == owner
                    },
                  )
                  FluidGlassModalHost(
                    state = viewerModalHostState,
                    backdrop = chromeController.activeBackdrop.value ?: fallbackRootBackdrop,
                  )
                }
                FluidNotificationHost(
                  state = notificationHostState,
                  backdrop = chromeController.activeBackdrop.value,
                  modifier = Modifier.align(Alignment.TopCenter),
                )
                FluidUpdatePromptSheet(
                  state = update.state.takeUnless { updatePromptDismissed },
                  onInstall = update::install,
                  onLater = { updatePromptDismissed = true },
                  onSkip = {
                    update.available?.version?.let { version ->
                      viewModel.ignoreUpdateVersion(version)
                      update.reset()
                    }
                    updatePromptDismissed = true
                  },
                )
                FluidFullScreenConfirmation(
                  state = confirmationState,
                    sweepController = sweepController,
                    backdrop = chromeController.activeBackdrop.value,
                  )
                  }
                }
              }
            }
          }
          }
        }
        if (appLock != null) {
          FluidAppLockHost(
            lock = appLock,
            appName = "Classeviva Expressive",
            labels = FluidSecurityLabels(),
            content = rootSurfaceContent,
          )
        } else {
          rootSurfaceContent()
        }
      }
    }
  }
}

private val SyncStatus.waitingForFirstRead get() = tooManyRequests && lastSuccessfulSyncEpochMillis == null

internal enum class MainAppGate { Loading, StorageUnavailable, Login, Authenticated }

internal fun resolveMainAppGate(uiState: MainUiState): MainAppGate = when {
  uiState.isLoading -> MainAppGate.Loading
  uiState.session == null && uiState.authentication.rest == RestAuthenticationState.STORAGE_UNAVAILABLE ->
    MainAppGate.StorageUnavailable
  uiState.session == null -> MainAppGate.Login
  else -> MainAppGate.Authenticated
}

@Composable
private fun LoadingScreen() {
  Box(
    modifier = Modifier.fillMaxSize(),
    contentAlignment = Alignment.Center,
  ) {
    FluidLoading()
  }
}

@Composable
internal fun StorageUnavailableScreen(
  isRetrying: Boolean,
  error: String?,
  onRetry: () -> Unit,
  canStartOver: Boolean = false,
  onStartOver: () -> Unit = {},
) {
  var confirmStartOver by rememberSaveable { mutableStateOf(false) }
  // Se il processo muore con la conferma aperta, al ritorno si ricomincia da «Riprova»: la conferma non torna da sola.
  LaunchedEffect(canStartOver) { if (!canStartOver) confirmStartOver = false }
  if (confirmStartOver && canStartOver) {
    FluidAlert(
      onDismissRequest = { confirmStartOver = false },
      title = "Ricominciare da capo?",
      message = StartOverMessage,
      actions = listOf(
        FluidAlertAction("Annulla", { confirmStartOver = false }),
        FluidAlertAction(
          "Cancella e ricomincia",
          {
            confirmStartOver = false
            onStartOver()
          },
          FluidAlertAction.Emphasis.Destructive,
        ),
      ),
    )
  }
  val systemBars = WindowInsets.systemBars.asPaddingValues()
  FluidAmbientSurface(ambient = FeatureIdentity.Overview.ambient()) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .fluidReadingWidth(max = LoginMaxWidth)
        .testTag("storage_unavailable_screen"),
      contentPadding = PaddingValues(
        start = 24.dp,
        end = 24.dp,
        top = systemBars.calculateTopPadding() + 28.dp,
        bottom = systemBars.calculateBottomPadding() + 28.dp,
      ),
      verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
      item {
        // Rassicurare prima di spiegare: i dati ci sono ancora, e di solito basta riprovare.
        LoginEditorialHeader(
          title = StorageUnavailableTitle,
          emblem = FluidIcons.Shield,
          pill = null,
          detail = StorageUnavailableDetail,
        )
      }
      if (error != null) {
        item {
          FluidInlineMessage(
            message = error,
            tone = FluidTone.Warning,
          )
        }
      }
      item {
        StorageUnavailableActions(
          isRetrying = isRetrying,
          canStartOver = canStartOver,
          onRetry = onRetry,
          onStartOver = { confirmStartOver = true },
        )
      }
    }
  }
}

/**
 * «Riprova» e, dopo un tentativo fallito, «Ricomincia», che nasce dal vetro di «Riprova» e ci rientra. Il posto per tutti e
 * due c'e' gia' prima: la pagina sta al centro, e se crescesse «Riprova» si sposterebbe sotto il dito.
 */
@Composable
private fun StorageUnavailableActions(isRetrying: Boolean, canStartOver: Boolean, onRetry: () -> Unit, onStartOver: () -> Unit) {
  val glass = rememberFluidGlassNamespace()
  FluidGlassContainer(modifier = Modifier.fillMaxWidth()) {
    Column(
      modifier = Modifier.fillMaxWidth().heightIn(min = FluidMetrics.TouchTarget * 2 + FluidMetrics.GlassSpacing),
      verticalArrangement = Arrangement.spacedBy(FluidMetrics.GlassSpacing),
    ) {
      LoginPrimaryButton(
        label = "Riprova",
        pendingLabel = "Riprovo…",
        busy = isRetrying,
        enabled = true,
        onClick = onRetry,
        modifier = Modifier.fluidGlassId("retry", glass).testTag("storage_unavailable_retry"),
      )
      if (canStartOver) {
        FluidGlassButton(
          text = "Ricomincia",
          onClick = onStartOver,
          modifier = Modifier.fluidGlassId("start-over", glass).fillMaxWidth().testTag("storage_unavailable_start_over"),
          enabled = !isRetrying,
          sizing = FluidButtonSizing.Flexible,
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
internal fun LoginScreen(
  isLoading: Boolean,
  error: String?,
  onClearError: () -> Unit,
  onLogin: (String, String) -> Unit,
  onCieLogin: () -> Unit = {},
) {
  var username by rememberSaveable { mutableStateOf("") }
  var password by remember { mutableStateOf("") }

  fun submit() {
    if (username.isNotBlank() && password.isNotBlank() && !isLoading) {
      onLogin(username.trim(), password)
    }
  }

  val systemBars = WindowInsets.systemBars.asPaddingValues()
  // La prima pagina che si vede ha lo stesso fondale di quella che viene dopo, invece del grigio
  // piatto; e su uno schermo largo il modulo e' una colonna in mezzo, non due campi lunghi quanto
  // la finestra.
  FluidAmbientSurface(ambient = FeatureIdentity.Overview.ambient()) {
  LazyColumn(
    modifier = Modifier.fillMaxSize().fluidReadingWidth(max = LoginMaxWidth),
    contentPadding = PaddingValues(
      start = 24.dp,
      end = 24.dp,
      top = systemBars.calculateTopPadding() + 28.dp,
      bottom = systemBars.calculateBottomPadding() + 28.dp,
    ),
    verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
  ) {
    item {
      LoginEditorialHeader(modifier = Modifier.padding(bottom = 8.dp))
    }
    item {
      Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        FluidTextField(
          value = username,
          onValueChange = {
            username = it
            if (error != null) onClearError()
          },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("login_username")
            .contentType(ContentType.Username + ContentType.EmailAddress),
          label = "Username o codice studente",
          enabled = !isLoading,
          isError = error != null,
          clearDroplet = true,
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Next,
          ),
        )
        FluidTextField(
          value = password,
          onValueChange = {
            password = it
            if (error != null) onClearError()
          },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("login_password")
            .contentType(ContentType.Password),
          label = "Password",
          enabled = !isLoading,
          isError = error != null,
          clearDroplet = true,
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
          ),
          keyboardActions = KeyboardActions(onDone = { submit() }),
          secret = true,
        )
        if (error != null) {
          FluidInlineMessage(message = error, tone = FluidTone.Danger)
        }
        // Prima l'azione principale, a tutta larghezza; la CIE e' l'alternativa, dopo un «oppure» discreto.
        LoginPrimaryButton(
          label = "Accedi",
          pendingLabel = "Accesso in corso…",
          busy = isLoading,
          enabled = username.isNotBlank() && password.isNotBlank(),
          onClick = ::submit,
          modifier = Modifier
            .padding(top = 4.dp)
            .fluidSweepOrigin(key = "login_submit")
            .testTag("login_submit"),
        )
        LoginOrDivider()
        FluidButton(
          text = "Entra con Carta d’Identità (CIE)",
          onClick = onCieLogin,
          modifier = Modifier.testTag("login_cie"),
          style = FluidButtonStyle.Tinted,
          enabled = !isLoading,
          fillWidth = true,
        )
        Text(
          LoginMethodsNote,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
  }
}

/** Quanto e' largo il modulo di accesso su uno schermo largo: quello di un telefono comodo. */
private val LoginMaxWidth = 480.dp

/** La pagina che si vede quando l'archivio protetto dell'accesso non si apre: parole semplici, niente gergo. */
internal const val StorageUnavailableTitle = "Non riesco ad aprire l’accesso"
internal const val StorageUnavailableDetail =
  "I tuoi dati salvati sono al sicuro e non sono stati toccati. Riprova: di solito basta un momento."

/** Che cosa si perde ricominciando, detto prima. */
internal const val StartOverMessage =
  "Il telefono non riesce più ad aprire l’accesso salvato. Ricominciando si cancellano da questo dispositivo l’orario " +
    "personalizzato, gli eventi che hai aggiunto, i colori delle materie, i punteggi, i «Fatto» dei compiti e i file scaricati. Per rientrare ti serviranno le credenziali di Classeviva o " +
    "la CIE: voti, compiti e circolari tornano dal registro. Se hai un backup, potrai importarlo."

/**
 * The app shell: screen content edge to edge, with a floating tab bar over it.
 *
 * The bar no longer reserves layout space. It used to consume a hard 92dp strip at the bottom of
 * every screen, which is why text ran into an invisible wall near the bottom of a list. Now content
 * occupies the whole display and simply pads its *scroll* by the bar's height, so the last item can
 * be scrolled clear of the bar while everything in between passes underneath it through the glass.
 *
 * **La barra si ripiega, non sparisce.** Scivolare fuori dallo schermo toglie alla pagina il suo
 * unico punto fermo proprio mentre si muove, e per riaverla bisogna scorrere all'indietro: una
 * navigazione che si nasconde quando la stai usando. Ripiegata resta — si raccoglie sulla scheda in
 * cui sei, al centro, e un tocco la riapre.
 */
@Composable
internal fun TopLevelNavigationSuite(
  currentRoute: String?,
  showNavigationSuite: Boolean,
  onNavigateRoute: (String) -> Unit,
  onReselectRoute: (String) -> Unit = {},
  scrollToTop: FluidScrollToTopBus = remember { FluidScrollToTopBus() },
  chromeController: FluidChromeController = rememberFluidChromeController(),
  /**
   * Quanto la barra e' uscita con la pagina: 0 dove c'e', 1 dove non c'e' (una pagina di dettaglio),
   * in mezzo mentre le pagine si muovono, anche sotto il dito di un back. Si legge in disegno
   * (`FluidPageHostState.fractionToward`), mai in composizione.
   */
  barHidden: () -> Float = { if (showNavigationSuite) 0f else 1f },
  tabBadges: MainTabBadges = MainTabBadges(),
  /** Stato di «Chiedi ad Aria» (Perla + superficie F9.16). */
  ariaState: FluidAskAriaState? = null,
  /** Motivo per cui Aria non e' disponibile (goccia spenta, F9.17). */
  ariaUnavailable: FluidAskAriaUnavailable? = null,
  /** Se mostrare la goccia Perla sulla pagina corrente (nascosta in Impostazioni / Segnalazione). */
  showAriaHome: Boolean = false,
  /** L'overlay di Aria: sopra la pagina e la barra, sotto i modali della radice. */
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},
  content: @Composable () -> Unit,
) {
  val fallbackBackdrop = rememberGlassBackdrop()
  val barScroll = rememberFluidFloatingTabBarScrollConnection()
  val chromeScrollConnection = rememberFluidChromeScrollConnection(
    controller = chromeController,
    enabled = showNavigationSuite,
  )
  val tabItems = remember(tabBadges) {
    topLevelDestinations.map { destination ->
      val badge = when (destination.baseRoute) {
        "grades" -> tabBadges.unseenGrades.takeIf { it > 0 }?.let { count ->
          FluidTabBadge(count = count, contentDescription = countLabel(count, "nuovo voto", "nuovi voti"))
        }
        "communications" -> tabBadges.unreadCommunications.takeIf { it > 0 }?.let { count ->
          FluidTabBadge(
            count = count,
            contentDescription = countLabel(count, "comunicazione da leggere", "comunicazioni da leggere"),
            showsWhenFolded = true,
          )
        }
        "more" -> tabBadges.unjustifiedAbsences.takeIf { it > 0 }?.let { count ->
          FluidTabBadge(
            count = count,
            contentDescription = toJustifyLabel(count),
          )
        }
        else -> null
      }
      FluidTabItem(
        route = destination.baseRoute,
        label = destination.label,
        icon = destination.icon,
        badge = badge,
        filledIcon = destination.filledIcon,
      )
    }
  }
  val routeOf = remember {
    topLevelDestinations.associate { it.baseRoute to it.navigateRoute }
  }

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .nestedScroll(chromeScrollConnection)
      .then(if (showNavigationSuite) Modifier.nestedScroll(barScroll) else Modifier),
  ) {
    // Una navigazione sola, in basso, su ogni formato. Il rail laterale del tablet e' stato
    // provato e tolto: era una colonna alta un pollice con quattro voci in cima, il suo fondale
    // non coincideva mai con quello della pagina, e soprattutto era una *seconda* navigazione da
    // imparare per la stessa app. La barra ripiegabile fa le stesse cose meglio, e sul tablet il
    // pollice sta comunque in basso.
    // Col tasto dell'assistente sopra la pillola, la pagina lascia libero anche il suo spazio.
    val density = LocalDensity.current
    val ariaOccupiedDp = if (ariaState?.isOpen == true) {
      with(density) { ariaState.occupiedHeightPx.toDp() }
    } else {
      0.dp
    }
    val wideTablet = maxWidth >= 840.dp
    val baseBottomInset = when {
      showNavigationSuite && showAriaHome && ariaState != null && !wideTablet ->
        FluidFloatingTabBarDefaults.ContentInset + FluidAskAriaDefaults.HomeSize + 12.dp
      showNavigationSuite -> FluidFloatingTabBarDefaults.ContentInset
      showAriaHome && ariaState != null -> FluidAskAriaDefaults.HomeSize + 24.dp
      else -> 0.dp
    }
    val bottomInset = maxOf(baseBottomInset, ariaOccupiedDp)
    val backdrop = chromeController.activeBackdrop.value ?: fallbackBackdrop

    ProvideFluidChrome(
      controller = chromeController,
      bottomInset = bottomInset,
      scrollToTop = scrollToTop,
    ) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .fluidChromePages()
          .then(if (ariaState != null) Modifier.fluidAskAriaPage(ariaState) else Modifier),
      ) {
        content()
      }
    }

    val ariaActive = ariaState?.isOpen == true || ariaState?.showsWhy == true
    val ariaBarHidden by animateFloatAsState(
      targetValue = if (ariaActive) 1f else 0f,
      animationSpec = FluidMotion.standard(),
      label = "ariaBarHidden",
    )
    val onSelect: (FluidTabItem) -> Unit = { item ->
      if (!ariaActive) onNavigateRoute(routeOf[item.route] ?: item.route)
    }
    val onReselect: (FluidTabItem) -> Unit = { item ->
      if (!ariaActive) onReselectRoute(item.route)
    }
    val tabBarClearancePx = with(density) { (FluidFloatingTabBarDefaults.BottomMargin + 32.dp).toPx() }

    Box(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        // La barra non viaggia con la pagina: sta ferma e, dove la pagina che arriva non la vuole
        // (o mentre Aria / il callout `AskAriaWhy` occupano la fascia inferiore), scende fuori dallo schermo.
        .graphicsLayer {
          val hidden = maxOf(barHidden(), ariaBarHidden).coerceIn(0f, 1f)
          translationY = hidden * (size.height + tabBarClearancePx)
          alpha = (1f - ariaBarHidden).coerceIn(0f, 1f)
        }
        // Su uno schermo largo la barra resta compatta e centrata (stile dock) anziche'
        // schiacciata sulla colonna sinistra, lasciando respiro ai margini e all'orb di Aria a destra.
        // Sopra una pagina a tre colonne sta dentro quella di mezzo: piu' larga, sporgeva nel bordo
        // delle colonne ai lati (la card «Prossima scadenza» della Home, Tab S9).
        .widthIn(max = floatingTabBarMaxWidth(maxWidth, density.fontScale))
        .navigationBarsPadding()
        .padding(
          horizontal = FluidFloatingTabBarDefaults.HorizontalMargin,
          vertical = FluidFloatingTabBarDefaults.BottomMargin,
        ),
    ) {
      // La barra vede la chrome della pagina: in una selezione la pillola delle schede diventa la capsula
      // delle azioni, nello stesso vetro, e poi torna com'era.
      CompositionLocalProvider(LocalFluidChromeController provides chromeController) {
        FluidFloatingTabBar(
          items = tabItems,
          selectedRoute = currentRoute,
          onSelect = onSelect,
          onReselect = onReselect,
          scrollConnection = barScroll,
          backdrop = backdrop,
          foldAlignment = Alignment.CenterHorizontally,
        )
      }
    }

    if (ariaState != null && showAriaHome) {
      val ariaHomeBottom by animateDpAsState(
        targetValue = when {
          ariaState.showsWhy -> FluidAskAriaDefaults.FieldHeight + FluidAskAriaDefaults.KeyboardGap + 16.dp
          showNavigationSuite && !wideTablet -> FluidFloatingTabBarDefaults.ContentInset + 4.dp
          showNavigationSuite -> FluidFloatingTabBarDefaults.BottomMargin + 4.dp
          else -> 16.dp
        },
        animationSpec = FluidMotion.standard(),
        label = "ariaHomeBottom",
      )
      Box(
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .navigationBarsPadding()
          .padding(end = 16.dp, bottom = ariaHomeBottom),
      ) {
        FluidAskAriaHome(
          state = ariaState,
          backdrop = backdrop,
          unavailable = ariaUnavailable,
        )
      }
    }

    overlay(backdrop)
  }
}

@Preview(name = "Login Light", showBackground = true)
@Preview(
  name = "Login Dark",
  showBackground = true,
  uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun LoginScreenPreview() {
  ClassevivaExpressiveTheme(settings = AppSettings()) {
    FluidScreenSurface {
      LoginScreen(
        isLoading = false,
        error = null,
        onClearError = {},
        onLogin = { _, _ -> },
      )
    }
  }
}

@Preview(name = "Compact 360, font 2x", widthDp = 360, heightDp = 800, fontScale = 2f, showBackground = true)
@Preview(name = "Adaptive Shell", widthDp = 900, heightDp = 700, showBackground = true)
@Composable
private fun TopLevelNavigationSuitePreview() {
  ClassevivaExpressiveTheme(settings = AppSettings()) {
    FluidScreenSurface {
      val chromeController = rememberFluidChromeController()
      TopLevelNavigationSuite(
        currentRoute = "more",
        showNavigationSuite = true,
        onNavigateRoute = {},
        chromeController = chromeController,
      ) {
        MoreHubScreen(
          onOpenBugReport = {},
          onOpenLessons = {},
          onOpenAbsences = {},
          onOpenMaterials = {},
          onOpenSettings = {},
          onOpenNotes = {},
          onOpenHomework = {},
          onOpenDocuments = {},
          onOpenProfessors = {},
          onOpenStudentScore = {},
          onOpenAnalytics = {},
          syncStatus = SyncStatus(),
          isRefreshing = false,
          onRefresh = {},
          summary = MoreHubSummary(
            pendingAbsencesCount = 2,
            totalAbsencesCount = 9,
            openHomeworksCount = 3,
            nextHomeworkSubject = "Matematica",
            nextLessonLabel = "Adesso · Fisica",
            unreadNotesCount = 1,
            totalNotesCount = 4,
            materialsCount = 14,
            documentsBadge = "Pagella",
            professorsCount = 11,
            studentScoreLabel = "84/100",
            student = studentIdentity("Studente", "Esempio"),
            schoolClass = "4F",
            schoolYearLabel = "2026/27",
          ),
        )
      }
    }
  }
}

/** La beta poteva salvare questa pagina. Navigation deve ritrovarla anche a ponte spento. */
internal fun NavGraphBuilder.watchPage(navController: NavHostController) {
  composable(
    route = WatchAppDestination.Name,
    transition = FluidPageTransition.Expand,
    deepLinks = if (WatchAppDestination.Available) {
      listOf(navDeepLink { uriPattern = WatchAppDestination.DeepLink })
    } else emptyList(),
  ) { entry ->
    if (WatchAppDestination.Available) {
      WatchAppRoute(onBack = navController::navigateUp)
    } else {
      // Anche quando era sotto un'altra pagina, e torna in cima con un Indietro.
      val top by navController.currentBackStackEntryAsState()
      LaunchedEffect(entry, top) {
        if (top == entry && navController.currentBackStackEntry == entry) {
          navController.navigate("settings") {
            popUpTo(WatchAppDestination.Name) { inclusive = true }
            launchSingleTop = true
          }
        }
      }
    }
  }
}

internal fun NavHostController.handleIncomingIntent(intent: Intent): Boolean {
  val uri = intent.data ?: return false
  val link = resolveAppLink(uri.toString())
  if (link != null) {
    openAppLink(link)
    return true
  }
  // A malformed internal command must not fall through to a broader deep-link pattern.
  if (uri.scheme == "classevivaexpressive" && uri.host == "open") return false
  return handleDeepLink(Intent(intent).setFlags(0))
}

/** Apre la rotta di un collegamento gia' risolto, sopra Home: la stessa pila per notifiche, widget e «Cambia anno e apri». */
internal fun NavHostController.openAppLink(link: AppLink) {
  navigate(link.route) {
    popUpTo(graph.startDestinationId)
    launchSingleTop = link.route == "home"
  }
}

/** Una richiesta d'apertura (`materialId`, `documentId`…) non ancora servita da questa voce della pila. */
internal fun pendingItemRequest(
  requestedId: String?,
  consumedId: String?,
): String? = requestedId
  ?.takeIf(String::isNotBlank)
  ?.takeUnless { it == consumedId }

internal fun pendingGradeRequest(
  requestedGradeId: String?,
  consumedGradeId: String?,
): String? = requestedGradeId
  ?.takeIf(String::isNotBlank)
  ?.takeUnless { it == consumedGradeId }

internal fun pendingAgendaRequest(
  requestedAgendaId: String?,
  consumedAgendaId: String?,
): String? = requestedAgendaId
  ?.takeIf(String::isNotBlank)
  ?.takeUnless { it == consumedAgendaId }

internal fun pendingHomeworkRequest(
  requestedHomeworkId: String?,
  consumedHomeworkId: String?,
): String? = requestedHomeworkId
  ?.takeIf(String::isNotBlank)
  ?.takeUnless { it == consumedHomeworkId }

@Stable
private class AriaRootOverlaySlot {
  var overlay by mutableStateOf<(@Composable BoxScope.(GlassBackdropState) -> Unit)?>(null)
  var open by mutableStateOf<(() -> Unit)?>(null)
  var dismiss by mutableStateOf<(() -> Unit)?>(null)
  var isActive by mutableStateOf(false)
}

@Composable
private fun AuthenticatedApp(
  chromeController: FluidChromeController,
  ariaOverlaySlot: AriaRootOverlaySlot,
  ariaModalHostState: FluidGlassModalHostState,
  update: FluidUpdateController,
  onSkipUpdate: (String) -> Unit,
  incomingIntents: Flow<Intent>,
  onIncomingIntentHandled: (Intent) -> Unit,
  studentId: String,
  schoolYearId: String?,
  schoolYearLabel: String? = null,
  studentName: String? = null,
  schoolClass: String? = null,
  tabBadges: MainTabBadges = MainTabBadges(),
  syncStatus: StateFlow<SyncStatus>,
  /** I numeri vivi dell'hub «Altro»: raccolti solo mentre la pagina e' aperta. */
  moreHubSummary: StateFlow<MoreHubSummary>,
  /** Lo studente per cui «Altro» sta aggiornando, o null. */
  moreHubRefreshingFor: StateFlow<String?>,
  onRefreshMoreHub: () -> Unit,
  /** Vero quando qualcosa di globale copre la shell (modale, visore, accesso): vedi Ctrl+1…5. */
  isShellObscured: () -> Boolean = { false },
  /** Il cambio d'anno chiesto da un collegamento, dal [MainViewModel]. */
  linkYearSwitch: LinkYearSwitchState = LinkYearSwitchState.Idle,
  onSwitchSchoolYear: (String) -> Unit = {},
  onLinkYearSwitchConsumed: () -> Unit = {},
  onAppLinkRejected: suspend (AppLinkScopeMismatch?) -> Unit,
  shortcuts: Flow<KeyboardShortcut> = emptyFlow(),
  authentication: AuthenticationState = AuthenticationState(),
  authenticating: Boolean = false,
  onReauthenticate: () -> Unit = {},
  onCieLogin: () -> Unit = {},
  onLogout: () -> Unit = {},
  onDismissViewer: () -> Unit = {},
) {
  // Prima del primo aggiornamento una pagina vuota può essere solo in attesa del registro.
  val currentSyncStatus = syncStatus.collectAsStateWithLifecycle()
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = navBackStackEntry?.destination
  val currentRoute = currentDestination?.route?.substringBefore("?")
  val showNavigationSuite = currentRoute in topLevelRoutes

  val scrollToTop = remember { FluidScrollToTopBus() }
  // Lo stato dell'host delle pagine: la barra lo legge per uscire con la pagina di dettaglio.
  val pages = rememberFluidPageHostState()
  val barHidden: () -> Float = {
    pages.fractionToward { key ->
      val route = (key as? NavBackStackEntry)?.destination?.route?.substringBefore("?")
      route != null && route !in topLevelRoutes
    }
  }
  val peerMove = remember {
    FluidPeerMove<NavBackStackEntry> { from, to ->
      peerDirection(normalizeRoute(from.destination.route), normalizeRoute(to.destination.route))
    }
  }

  fun navigateRoute(route: String) {
    navController.navigate(route)
  }

  // Lo stato delle schede lasciate non si conserva (niente `saveState`/`restoreState`): la pila e'
  // una sola e `navigateToPeer` la svuota fino al grafo compreso, e lo stato salvato sotto il grafo
  // non torna mai alla scheda che lo riapre (vedi la nota di `FluidPeerNavigation.kt`). Tenerlo
  // vorrebbe un host per scheda, una scelta dell'engine, non della shell.
  /**
   * Passare a una sezione della barra, che sia dalla barra o toccando qualcosa sulla pagina (la
   * media di Home che apre Voti): una pila sola, il passo laterale delle schede.
   */
  fun navigateTopLevelRoute(targetRoute: String) {
    navController.navigateToPeer(targetRoute)
  }

  /** Il compito [homeworkId]: l'elenco dei compiti lo apre (pagina sul telefono, pannello sul tablet). */
  fun openHomework(homeworkId: String) {
    navigateRoute("homework?homeworkId=${Uri.encode(homeworkId)}")
  }

  /** Una voce dell'agenda: un compito apre il suo dettaglio, il resto il dettaglio dell'agenda. */
  fun openAgendaItem(itemId: String) {
    val homeworkId = itemId.takeIf { it.startsWith(HomeworkAgendaPrefix) }
      ?.removePrefix(HomeworkAgendaPrefix)
      ?.takeIf(String::isNotBlank)
    if (homeworkId != null) {
      openHomework(homeworkId)
    } else {
      navigateTopLevelRoute("agenda?agendaId=${Uri.encode(itemId)}")
    }
  }

  /** La Scheda Materia [subjectKey], sopra la pagina da cui la si apre. */
  fun openSubject(subjectKey: String) {
    if (subjectKey.isNotBlank()) navigateRoute(subjectRoute(subjectKey))
  }

  /**
   * Il docente [teacherName] da fuori dell'elenco Docenti (la Scheda Materia): si apre l'elenco e
   * gli si chiede di aprire il docente, come fa un collegamento. `professor-detail` da solo non va:
   * su un tablet torna alla pagina sotto per riaprirsi nel pannello, e sotto non ci sarebbe l'elenco.
   */
  fun openProfessor(teacherName: String) {
    if (teacherName.isBlank()) return
    navigateRoute("professors")
    navController.currentBackStackEntry?.savedStateHandle?.set(PaneOpenRequestKey, teacherName)
  }

  /** Una comunicazione della Bacheca, aperta nel suo pop-up; senza `evtCode` solo la Bacheca. */
  fun openCommunication(pubId: String, evtCode: String?) {
    val event = evtCode?.takeIf(String::isNotBlank)
    if (pubId.isBlank() || event == null) {
      navigateTopLevelRoute("communications?tab=board")
    } else {
      navigateTopLevelRoute("communications?tab=board&pubId=${Uri.encode(pubId)}&evtCode=${Uri.encode(event)}")
    }
  }

  /** Il collegamento [link], gia' controllato per studente e anno. */
  fun openResolvedLink(link: AppLink) {
    onDismissViewer()
    navController.openAppLink(link)
  }

  // Indietro da una sezione riporta a Home, come ha sempre fatto l'app; da Home esce. La pila delle
  // schede e' una sola (`navigateToPeer`): senza questo un indietro da Voti uscirebbe dall'app.
  BackHandler(enabled = currentRoute in topLevelRoutes && currentRoute != "home") {
    navController.navigateToPeer("home")
  }

  // Un collegamento di un altro anno dello stesso profilo: non si scarta, si tiene qui finche'
  // l'utente decide («Cambia anno e apri» o «Annulla»). Legato allo studente: cambiando account sparisce.
  var pendingYearSwitchLink by rememberSaveable(studentId) { mutableStateOf<String?>(null) }
  val currentAuthentication by rememberUpdatedState(authentication)
  val currentOnReauthenticate by rememberUpdatedState(onReauthenticate)

  LaunchedEffect(navController, incomingIntents, studentId, schoolYearId) {
    incomingIntents.collect { intent ->
      val link = intent.data?.toString()?.let(::resolveAppLink)
      // School-year preferences can finish loading after authentication. Retain the tap until
      // the actual selected year is known, instead of comparing it with a temporary default.
      if (link?.schoolYearId != null && schoolYearId == null) return@collect
      val mismatch = link?.scopeMismatch(studentId, schoolYearId.orEmpty())
      if (mismatch == AppLinkScopeMismatch.SCHOOL_YEAR) {
        onIncomingIntentHandled(intent)
        onLinkYearSwitchConsumed()
        pendingYearSwitchLink = intent.data?.toString()
      } else if (mismatch != null) {
        onIncomingIntentHandled(intent)
        onAppLinkRejected(mismatch)
      } else if (link?.route == AccessLinkRoute) {
        onIncomingIntentHandled(intent)
        // Un avviso toccato quando si e' gia' rientrati apre l'app e basta.
        if (currentAuthentication.rest == RestAuthenticationState.REAUTHENTICATION_REQUIRED) currentOnReauthenticate()
      } else {
        val handled = navController.handleIncomingIntent(intent)
        onIncomingIntentHandled(intent)
        if (!handled) onAppLinkRejected(null)
      }
    }
  }

  // Solo Aria via PampAI (Fluid Engine 4.0 R35): Perla `FluidAskAriaHome` + superficie `FluidAskAria`.
  val ariaState = rememberFluidAskAriaState()
  val ariaViewModel: AriaViewModel = hiltViewModel()
  val ariaStatus by ariaViewModel.status.collectAsStateWithLifecycle()
  val ariaUnavailable = ariaViewModel.unavailableFor(ariaStatus)
  val showAriaHome = currentRoute != "settings"
  val feedback = LocalFluidFeedback.current
  // Mappa immutabile per `NavBackStackEntry` (`LocalLifecycleOwner`): zero race durante le transizioni
  // e nessun reset distruttivo quando la nuova pagina ha gia' pubblicato il proprio dettaglio.
  var publishedAriaPages by remember { mutableStateOf<Map<Any, Pair<Any, AriaPublishedPage>>>(emptyMap()) }
  val ariaPagePublisher = remember {
    object : AriaPagePublisher {
      override fun publish(owner: Any, token: Any, page: AriaPublishedPage) {
        publishedAriaPages = publishedAriaPages + (owner to (token to page))
      }

      override fun clear(owner: Any, token: Any) {
        if (publishedAriaPages[owner]?.first === token) {
          publishedAriaPages = publishedAriaPages - owner
        }
      }
    }
  }
  var lastAriaStudentId by rememberSaveable { mutableStateOf(studentId) }
  var lastNavEntryId by remember { mutableStateOf(navBackStackEntry?.id) }
  LaunchedEffect(studentId) {
    // Azzera bozza e stato SOLO al vero cambio studente, preservando la bozza salvata su ricreazione.
    if (studentId != lastAriaStudentId) {
      lastAriaStudentId = studentId
      publishedAriaPages = emptyMap()
      ariaState.close()
      ariaState.draft = ""
    }
  }
  LaunchedEffect(navBackStackEntry?.id) {
    val nextId = navBackStackEntry?.id
    if (nextId != lastNavEntryId) {
      lastNavEntryId = nextId
      ariaState.onPageInteraction()
    }
  }
  LaunchedEffect(showAriaHome) {
    if (!showAriaHome) ariaState.onPageInteraction()
  }
  val activeRouteTab = navBackStackEntry?.arguments?.getString("tab")
  // W5-B: `forRoute` conosce la Scheda Materia («subject/…») e Andamento («analytics»), quindi riceve la rotta vera.
  val routeAriaContext = AriaRouteContexts.forRoute(
    route = currentDestination?.route,
    routeTab = activeRouteTab,
    studentName = studentName,
    schoolClass = schoolClass,
    schoolYearLabel = schoolYearLabel ?: schoolYearId,
  )
  val activeAriaPageContext = navBackStackEntry?.let { publishedAriaPages[it]?.second }?.let { published ->
    AriaRouteContexts.fromPublished(published, fallback = routeAriaContext)
  } ?: routeAriaContext

  /** Dove porta una pagina chiesta da Aria (`cv_apri`): le sezioni principali si aprono, le altre si spingono. */
  fun openAssistantPage(page: AppPage, itemId: String?) {
    onDismissViewer()
    val id = itemId?.trim()?.takeIf(String::isNotEmpty)
    when (page) {
      AppPage.HOME -> navigateTopLevelRoute("home")
      AppPage.VOTI -> navigateTopLevelRoute(if (id != null) "grades?gradeId=${Uri.encode(id)}" else "grades")
      AppPage.AGENDA -> if (id != null) openAgendaItem(id) else navigateTopLevelRoute("agenda")
      // Una comunicazione si apre con `pubId:evtCode`; con il solo `pubId` resta la Bacheca.
      AppPage.BACHECA -> if (id != null) {
        openCommunication(id.substringBefore(':'), id.substringAfter(':', "").takeIf(String::isNotBlank))
      } else {
        navigateTopLevelRoute("communications?tab=board")
      }
      AppPage.ORARIO -> navigateRoute("lessons")
      AppPage.COMPITI -> if (id != null) openHomework(id) else navigateRoute("homework")
      AppPage.ASSENZE -> navigateRoute(if (id != null) "absences?absenceId=${Uri.encode(id)}" else "absences")
      AppPage.NOTE -> navigateTopLevelRoute(NotesRoute)
      AppPage.DIDATTICA -> navigateRoute(if (id != null) "materials?materialId=${Uri.encode(id)}" else "materials")
      AppPage.DOCUMENTI -> navigateRoute(if (id != null) "documents?documentId=${Uri.encode(id)}" else "documents")
      AppPage.PROFESSORI -> navigateRoute("professors")
      AppPage.PUNTEGGIO -> navigateRoute("studentScore")
      AppPage.IMPOSTAZIONI -> navigateRoute("settings")
      AppPage.ASSISTENTE -> ariaState.onHome()
    }
  }

  // Ctrl+1…5: le cinque sezioni della barra, nell'ordine in cui stanno — come le schede di un
  // browser. Sulla sezione in cui si e' gia', come toccare di nuovo la sua scheda: torna in cima.
  // La stessa guardia dei tocchi sulla barra: con Aria aperta (o il suo «perche'») la barra e'
  // nascosta e non risponde, e lo stesso sotto un modale globale, il visore o il foglio d'accesso.
  val shellObscured by rememberUpdatedState(isShellObscured)
  LaunchedEffect(navController, shortcuts) {
    shortcuts.collect { shortcut ->
      val index = (shortcut as? KeyboardShortcut.Section)?.index ?: return@collect
      if (ariaState.isOpen || ariaState.showsWhy || ariaModalHostState.isPresenting || shellObscured()) {
        return@collect
      }
      val destination = topLevelDestinations.getOrNull(index) ?: return@collect
      val current = navController.currentDestination?.route?.substringBefore("?")?.takeIf { it in topLevelRoutes }
      if (current == destination.baseRoute) scrollToTop.request() else navigateTopLevelRoute(destination.navigateRoute)
    }
  }

  // Riapre il collegamento appena l'anno selezionato e' quello giusto: dopo «Cambia anno e apri»,
  // o se l'utente l'ha cambiato da se' mentre l'avviso era aperto.
  LaunchedEffect(pendingYearSwitchLink, linkYearSwitch, schoolYearId) {
    val raw = pendingYearSwitchLink ?: return@LaunchedEffect
    val link = resolveAppLink(raw)
    val target = link?.schoolYearId
    if (link == null || target == null || link.studentId != null && link.studentId != studentId) {
      pendingYearSwitchLink = null
      onLinkYearSwitchConsumed()
      return@LaunchedEffect
    }
    if (schoolYearId == target && linkYearSwitch !is LinkYearSwitchState.Switching) {
      pendingYearSwitchLink = null
      onLinkYearSwitchConsumed()
      openResolvedLink(link)
    }
  }

  val currentAriaOverlay by rememberUpdatedState<@Composable BoxScope.(GlassBackdropState) -> Unit> { backdrop ->
    AriaOverlayHost(
      ariaState = ariaState,
      viewModel = ariaViewModel,
      pageContext = activeAriaPageContext,
      backdrop = backdrop,
      navigator = AriaNavigator { page, itemId -> openAssistantPage(page, itemId) },
      sheetModalHostState = ariaModalHostState,
    )
  }
  LaunchedEffect(ariaState.isOpen, ariaState.showsWhy) {
    ariaOverlaySlot.isActive = ariaState.isOpen || ariaState.showsWhy
  }
  DisposableEffect(ariaOverlaySlot, ariaState) {
    ariaOverlaySlot.overlay = { backdrop -> currentAriaOverlay(backdrop) }
    ariaOverlaySlot.open = { ariaState.onHome() }
    ariaOverlaySlot.dismiss = { ariaState.onPageInteraction() }
    ariaOverlaySlot.isActive = ariaState.isOpen || ariaState.showsWhy
    onDispose {
      ariaOverlaySlot.overlay = null
      ariaOverlaySlot.open = null
      ariaOverlaySlot.dismiss = null
      ariaOverlaySlot.isActive = false
    }
  }

  TopLevelNavigationSuite(
    currentRoute = currentRoute?.takeIf { it in topLevelRoutes },
    showNavigationSuite = showNavigationSuite,
    barHidden = barHidden,
    tabBadges = tabBadges,
    onNavigateRoute = { targetRoute ->
      navigateTopLevelRoute(targetRoute)
    },
    onReselectRoute = { scrollToTop.request() },
    scrollToTop = scrollToTop,
    chromeController = chromeController,
    ariaState = ariaState,
    ariaUnavailable = ariaUnavailable,
    showAriaHome = showAriaHome,
  ) {
    Column(Modifier.fillMaxSize()) {
      val status = currentSyncStatus.value
      if (currentRoute != "home" && currentRoute != "more" && status.waitingForFirstRead) {
        FluidInlineMessage("I dati aggiornati non sono ancora arrivati.", tone = FluidTone.Warning,
          modifier = Modifier.padding(top = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()))
      }
      CompositionLocalProvider(LocalAriaPagePublisher provides ariaPagePublisher) {
      FluidNavHost(
        navController = navController,
        startDestination = "home",
        modifier = Modifier.fillMaxSize(),
        peer = peerMove,
        state = pages,
      ) {
        composable("home") { entry ->
          DashboardRoute(
            onNavigateGrades = { navigateTopLevelRoute("grades") },
            onNavigateAgenda = { navigateTopLevelRoute("agenda") },
            onNavigateLessons = { navigateRoute("lessons") },
            onNavigateCommunications = {
              navigateTopLevelRoute("communications?tab=board")
            },
            onOpenGrade = { gradeId -> navigateTopLevelRoute("grades?gradeId=${Uri.encode(gradeId)}") },
            // Ogni elemento di Home apre se stesso, non soltanto la sua sezione.
            onOpenAgendaItem = { item -> openAgendaItem(item.id) },
            onOpenCommunication = { communication ->
              openCommunication(communication.pubId, communication.evtCode)
            },
            onOpenHomework = { homeworkId -> openHomework(homeworkId) },
            onNavigateAbsences = { navigateRoute("absences") },
            onNavigateNotes = { navigateTopLevelRoute(NotesRoute) },
          )
        }
        composable(
          route = "agenda?agendaId={agendaId}&date={date}",
          arguments = listOf(
            navArgument("agendaId") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
            navArgument("date") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
          ),
          deepLinks = listOf(
            navDeepLink { uriPattern = "classevivaexpressive://open/agenda?agendaId={agendaId}&date={date}" },
            navDeepLink { uriPattern = "classevivaexpressive://open/agenda?date={date}" },
            navDeepLink { uriPattern = "classevivaexpressive://open/agenda" },
          ),
        ) { entry ->
          val requestedEntryId = entry.arguments?.getString("agendaId")
          val consumedEntryId by entry.savedStateHandle
            .getStateFlow<String?>(ConsumedAgendaRequestKey, null)
            .collectAsStateWithLifecycle()
          val pendingEntryId = pendingAgendaRequest(requestedEntryId, consumedEntryId)
          LaunchedEffect(pendingEntryId) {
            val entryId = pendingEntryId ?: return@LaunchedEffect
            entry.savedStateHandle[ConsumedAgendaRequestKey] = entryId
            // A cold/deep-link request has no composed source element: use the normal Push policy.
            navigateRoute(route = "agenda-detail/${Uri.encode(entryId)}")
          }
          AgendaRoute(
            initialAgendaId = null,
            initialDate = entry.arguments?.getString("date"),
            onOpenEntry = { entryId ->
              navigateRoute("agenda-detail/${Uri.encode(entryId)}")
            },
          )
        }
        composable(
          route = "agenda-detail/{entryId}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(navArgument("entryId") { type = NavType.StringType }),
        ) { entry ->
          val parentEntry = remember(entry) { navController.previousBackStackEntry ?: entry }
          val agendaViewModel: AgendaViewModel = hiltViewModel(parentEntry)
          AgendaDetailRoute(
            entryId = entry.arguments?.getString("entryId").orEmpty(),
            onBack = { navController.popBackStack() },
            viewModel = agendaViewModel,
          )
        }
        composable(
          route = "grades?gradeId={gradeId}",
          arguments = listOf(
            navArgument("gradeId") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
          ),
          deepLinks = listOf(
            navDeepLink { uriPattern = "classevivaexpressive://open/grades?gradeId={gradeId}" },
            navDeepLink { uriPattern = "classevivaexpressive://open/grades" },
          ),
        ) { entry ->
          val requestedGradeId = entry.arguments?.getString("gradeId")
          val consumedGradeId by entry.savedStateHandle
            .getStateFlow<String?>(ConsumedGradeRequestKey, null)
            .collectAsStateWithLifecycle()
          // Niente `onOpenGrade`: senza, la schermata apre il proprio pop-up invece di
          // navigare a una pagina intera. Per guardare un numero e tornare indietro, un viaggio
          // di rotta era sproporzionato — e il pop-up esisteva gia', semplicemente non veniva
          // mai raggiunto. La rotta `grade/{gradeId}` resta per i collegamenti dalle notifiche.
          GradesRoute(
            initialGradeId = pendingGradeRequest(requestedGradeId, consumedGradeId),
            onInitialGradeConsumed = { gradeId ->
              entry.savedStateHandle[ConsumedGradeRequestKey] = gradeId
            },
          )
        }
        composable(
          route = "grade/{gradeId}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(
            navArgument("gradeId") { type = NavType.StringType },
          ),
        ) { entry ->
          val gradesBackStackEntry = remember(entry) {
            navController.getBackStackEntry("grades?gradeId={gradeId}")
          }
          val gradesViewModel: GradesViewModel = hiltViewModel(gradesBackStackEntry)
          GradeDetailRoute(
            gradeId = entry.arguments?.getString("gradeId").orEmpty(),
            onBack = { navController.popBackStack() },
            viewModel = gradesViewModel,
          )
        }
        composable(
          route = "communications?tab={tab}&pubId={pubId}&evtCode={evtCode}&noteId={noteId}&categoryCode={categoryCode}",
          arguments = listOf(
            navArgument("tab") {
              defaultValue = "board"
              type = NavType.StringType
            },
            navArgument("pubId") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
            navArgument("evtCode") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
            navArgument("noteId") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
            navArgument("categoryCode") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
          ),
          deepLinks = listOf(
            navDeepLink {
              uriPattern = "classevivaexpressive://open/communications?tab={tab}&pubId={pubId}&evtCode={evtCode}"
            },
            navDeepLink { uriPattern = "classevivaexpressive://open/communications?tab={tab}" },
            navDeepLink {
              uriPattern = "classevivaexpressive://open/notes?noteId={noteId}&categoryCode={categoryCode}"
            },
            navDeepLink { uriPattern = "classevivaexpressive://open/notes" },
          ),
        ) { entry ->
          // Il dettaglio non e' piu' una rotta: e' il pop-up di vetro dichiarato dentro
          // CommunicationsRoute e disegnato alla radice. I deep link continuano ad arrivare qui
          // con gli stessi argomenti, che ora aprono la tab e poi il modale.
          CommunicationsRoute(
            initialTab = entry.arguments?.getString("tab") ?: "board",
            initialCommunicationPubId = entry.arguments?.getString("pubId"),
            initialCommunicationEvtCode = entry.arguments?.getString("evtCode"),
            initialNoteId = entry.arguments?.getString("noteId"),
            initialNoteCategoryCode = entry.arguments?.getString("categoryCode"),
            onBack = if (currentRoute == "communications") null else { { navController.navigateUp() } },
          )
        }
        // Alias storico: le note sono la scheda della Bacheca. Chi arriva ancora qui (un collegamento
        // vecchio, una pila ripristinata) passa alla scheda vera, con la barra e l'Indietro della Bacheca.
        composable("notes") {
          LaunchedEffect(Unit) { navigateTopLevelRoute(NotesRoute) }
        }
        composable("more") { entry ->
          val held by moreHubSummary.collectAsStateWithLifecycle()
          val refreshingFor by moreHubRefreshingFor.collectAsStateWithLifecycle()
          MoreHubScreen(
            summary = held.heldFor(studentId, schoolYearId),
            syncStatus = currentSyncStatus.value,
            isRefreshing = refreshingFor != null && refreshingFor == studentId,
            onRefresh = onRefreshMoreHub,
            onOpenBugReport = { feedback?.open() },
            onOpenNotes = { navigateTopLevelRoute(NotesRoute) },
            onOpenLessons = { navigateRoute("lessons") },
            onOpenAbsences = { navigateRoute("absences") },
            onOpenMaterials = { navigateRoute("materials") },
            onOpenSettings = { navigateRoute("settings") },
            onOpenHomework = { navigateRoute("homework") },
            onOpenDocuments = { navigateRoute("documents") },
            onOpenProfessors = { navigateRoute("professors") },
            onOpenStudentScore = { navigateRoute("studentScore") },
            onOpenAnalytics = { navigateRoute(AnalyticsRouteName) },
            // La Perla di Aria sta gia' su questa pagina: una riga che fa la stessa cosa e' un doppione.
            onOpenAssistant = if (showAriaHome) null else { { ariaState.onHome() } },
          )
        }
        composable(
          route = "materials?materialId={materialId}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(
            navArgument("materialId") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
          ),
        ) { entry ->
          val materialsViewModel: MaterialsViewModel = hiltViewModel()
          val paneRequest by entry.savedStateHandle
            .getStateFlow<String?>(PaneOpenRequestKey, null)
            .collectAsStateWithLifecycle()
          val consumedMaterialId by entry.savedStateHandle
            .getStateFlow<String?>(ConsumedMaterialRequestKey, null)
            .collectAsStateWithLifecycle()
          val pendingMaterialId = pendingItemRequest(entry.arguments?.getString("materialId"), consumedMaterialId)
          AdaptiveListDetail(
            openRequest = paneRequest ?: pendingMaterialId,
            onOpenRequestConsumed = { materialId ->
              if (materialId == paneRequest) {
                entry.savedStateHandle[PaneOpenRequestKey] = null
              } else {
                entry.savedStateHandle[ConsumedMaterialRequestKey] = materialId
              }
            },
            ambient = FeatureIdentity.Materials.ambient(),
            emptyTitle = "Nessun materiale aperto",
            emptyMessage = "Scegli un file o un link dall'elenco per vederlo qui.",
            emptyIcon = FluidIcons.Folder,
            onOpenPage = { itemId -> navigateRoute("material-detail/${Uri.encode(itemId)}") },
            list = { inPane, selectedId, onOpen ->
              MaterialsRoute(
                onBack = navController::navigateUp,
                onOpenMaterial = onOpen,
                selectedId = selectedId,
                inPane = inPane,
                viewModel = materialsViewModel,
              )
            },
            detail = { itemId ->
              MaterialDetailRoute(itemId = itemId, onBack = null, viewModel = materialsViewModel)
            },
          )
        }
        composable(
          route = "material-detail/{itemId}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(navArgument("itemId") { type = NavType.StringType }),
        ) { entry ->
          val parentEntry = remember(entry) { navController.previousBackStackEntry ?: entry }
          val materialsViewModel: MaterialsViewModel = hiltViewModel(parentEntry)
          val detailId = entry.arguments?.getString("itemId").orEmpty()
          PaneAwareDetail(
            id = detailId,
            onWide = { id ->
              navController.previousBackStackEntry?.savedStateHandle?.set(PaneOpenRequestKey, id)
              navController.popBackStack()
            },
          ) {
            MaterialDetailRoute(
              itemId = entry.arguments?.getString("itemId").orEmpty(),
              onBack = { navController.popBackStack() },
              viewModel = materialsViewModel,
            )
          }
        }
        composable(
          route = "homework?homeworkId={homeworkId}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(
            navArgument("homeworkId") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
          ),
          deepLinks = listOf(
            navDeepLink { uriPattern = "classevivaexpressive://open/homework?homeworkId={homeworkId}" },
            navDeepLink { uriPattern = "classevivaexpressive://open/homework" },
          ),
        ) { entry ->
          val requestedHomeworkId = entry.arguments?.getString("homeworkId")
          val consumedHomeworkId by entry.savedStateHandle
            .getStateFlow<String?>(ConsumedHomeworkRequestKey, null)
            .collectAsStateWithLifecycle()
          val pendingHomeworkId = pendingHomeworkRequest(requestedHomeworkId, consumedHomeworkId)
          val homeworkViewModel: HomeworkViewModel = hiltViewModel()
          val paneRequest by entry.savedStateHandle
            .getStateFlow<String?>(PaneOpenRequestKey, null)
            .collectAsStateWithLifecycle()
          AdaptiveListDetail(
            ambient = FeatureIdentity.Homework.ambient(),
            emptyTitle = "Nessun compito aperto",
            emptyMessage = "Scegli un compito dall'elenco per leggerne consegna e scadenza qui.",
            emptyIcon = FluidIcons.Checklist,
            onOpenPage = { homeworkId -> navigateRoute("homework-detail/${Uri.encode(homeworkId)}") },
            openRequest = paneRequest ?: pendingHomeworkId,
            onOpenRequestConsumed = { homeworkId ->
              if (homeworkId == paneRequest) {
                entry.savedStateHandle[PaneOpenRequestKey] = null
              } else {
                entry.savedStateHandle[ConsumedHomeworkRequestKey] = homeworkId
              }
            },
            list = { inPane, selectedId, onOpen ->
              HomeworkRoute(
                initialHomeworkId = null,
                onBack = navController::navigateUp,
                onOpenHomework = onOpen,
                selectedId = selectedId,
                inPane = inPane,
                viewModel = homeworkViewModel,
              )
            },
            detail = { homeworkId ->
              HomeworkDetailRoute(homeworkId = homeworkId, onBack = null, viewModel = homeworkViewModel)
            },
          )
        }
        composable(
          route = "homework-detail/{homeworkId}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(navArgument("homeworkId") { type = NavType.StringType }),
        ) { entry ->
          val parentEntry = remember(entry) { navController.previousBackStackEntry ?: entry }
          val homeworkViewModel: HomeworkViewModel = hiltViewModel(parentEntry)
          val detailId = entry.arguments?.getString("homeworkId").orEmpty()
          PaneAwareDetail(
            id = detailId,
            onWide = { id ->
              navController.previousBackStackEntry?.savedStateHandle?.set(PaneOpenRequestKey, id)
              navController.popBackStack()
            },
          ) {
            HomeworkDetailRoute(
              homeworkId = entry.arguments?.getString("homeworkId").orEmpty(),
              onBack = { navController.popBackStack() },
              viewModel = homeworkViewModel,
            )
          }
        }
        composable(
          route = "documents?documentId={documentId}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(
            navArgument("documentId") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
          ),
        ) { entry ->
          val documentsViewModel: DocumentsViewModel = hiltViewModel()
          val paneRequest by entry.savedStateHandle
            .getStateFlow<String?>(PaneOpenRequestKey, null)
            .collectAsStateWithLifecycle()
          val consumedDocumentId by entry.savedStateHandle
            .getStateFlow<String?>(ConsumedDocumentRequestKey, null)
            .collectAsStateWithLifecycle()
          val pendingDocumentId = pendingItemRequest(entry.arguments?.getString("documentId"), consumedDocumentId)
          AdaptiveListDetail(
            openRequest = paneRequest ?: pendingDocumentId,
            onOpenRequestConsumed = { documentId ->
              if (documentId == paneRequest) {
                entry.savedStateHandle[PaneOpenRequestKey] = null
              } else {
                entry.savedStateHandle[ConsumedDocumentRequestKey] = documentId
              }
            },
            ambient = FeatureIdentity.Documents.ambient(),
            emptyTitle = "Nessun documento aperto",
            emptyMessage = "Scegli una pagella o un documento dall'elenco per vederlo qui.",
            emptyIcon = FluidIcons.MenuBook,
            onOpenPage = { documentId -> navigateRoute("document-detail/${Uri.encode(documentId)}") },
            list = { inPane, selectedId, onOpen ->
              DocumentsRoute(
                onBack = navController::navigateUp,
                onOpenDocument = onOpen,
                selectedId = selectedId,
                inPane = inPane,
                viewModel = documentsViewModel,
              )
            },
            detail = { documentId ->
              DocumentDetailRoute(documentId = documentId, onBack = null, viewModel = documentsViewModel)
            },
          )
        }
        composable(
          route = "document-detail/{documentId}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(navArgument("documentId") { type = NavType.StringType }),
        ) { entry ->
          val parentEntry = remember(entry) { navController.previousBackStackEntry ?: entry }
          val documentsViewModel: DocumentsViewModel = hiltViewModel(parentEntry)
          val detailId = entry.arguments?.getString("documentId").orEmpty()
          PaneAwareDetail(
            id = detailId,
            onWide = { id ->
              navController.previousBackStackEntry?.savedStateHandle?.set(PaneOpenRequestKey, id)
              navController.popBackStack()
            },
          ) {
            DocumentDetailRoute(
              documentId = entry.arguments?.getString("documentId").orEmpty(),
              onBack = { navController.popBackStack() },
              viewModel = documentsViewModel,
            )
          }
        }
        composable(
          route = "lessons",
          transition = FluidPageTransition.Expand,
          deepLinks = listOf(
            navDeepLink { uriPattern = "classevivaexpressive://open/lessons" },
          ),
        ) { entry ->
          LessonsRoute(onBack = navController::navigateUp)
        }
        composable(
          route = "absences?absenceId={absenceId}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(
            navArgument("absenceId") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
          ),
          deepLinks = listOf(
            navDeepLink { uriPattern = "classevivaexpressive://open/absences?absenceId={absenceId}" },
            navDeepLink { uriPattern = "classevivaexpressive://open/absences" },
          ),
        ) { entry ->
          AbsencesRoute(
            initialAbsenceId = entry.arguments?.getString("absenceId"),
            onBack = navController::navigateUp,
          )
        }
        composable("professors", transition = FluidPageTransition.Expand) { entry ->
          val professorsViewModel: ProfessorsViewModel = hiltViewModel()
          val paneRequest by entry.savedStateHandle
            .getStateFlow<String?>(PaneOpenRequestKey, null)
            .collectAsStateWithLifecycle()
          AdaptiveListDetail(
            openRequest = paneRequest,
            onOpenRequestConsumed = { entry.savedStateHandle[PaneOpenRequestKey] = null },
            ambient = FeatureIdentity.People.ambient(),
            emptyTitle = "Nessun docente aperto",
            emptyMessage = "Scegli un docente dall'elenco per vederne materie, voti e presenza qui.",
            emptyIcon = FluidIcons.Group,
            onOpenPage = { teacherName -> navigateRoute("professor-detail/${Uri.encode(teacherName)}") },
            list = { inPane, selectedId, onOpen ->
              ProfessorsRoute(
                onBack = navController::navigateUp,
                onOpenProfessor = onOpen,
                selectedId = selectedId,
                inPane = inPane,
                viewModel = professorsViewModel,
                onOpenSubject = ::openSubject,
              )
            },
            detail = { teacherName ->
              ProfessorDetailRoute(
                teacherName = teacherName,
                onBack = null,
                viewModel = professorsViewModel,
                onOpenSubject = ::openSubject,
              )
            },
          )
        }
        composable(
          route = "professor-detail/{teacherName}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(navArgument("teacherName") { type = NavType.StringType }),
        ) { entry ->
          val parentEntry = remember(entry) { navController.previousBackStackEntry ?: entry }
          val professorsViewModel: ProfessorsViewModel = hiltViewModel(parentEntry)
          val detailId = entry.arguments?.getString("teacherName").orEmpty()
          PaneAwareDetail(
            id = detailId,
            onWide = { id ->
              navController.previousBackStackEntry?.savedStateHandle?.set(PaneOpenRequestKey, id)
              navController.popBackStack()
            },
          ) {
            ProfessorDetailRoute(
              teacherName = entry.arguments?.getString("teacherName").orEmpty(),
              onBack = { navController.popBackStack() },
              viewModel = professorsViewModel,
              onOpenSubject = ::openSubject,
            )
          }
        }
        composable(
          route = "settings",
          transition = FluidPageTransition.Expand,
          deepLinks = listOf(
            navDeepLink { uriPattern = "classevivaexpressive://open/settings" },
          ),
        ) { entry ->
          val settingsContext = LocalContext.current
          val notifyCenter = remember(settingsContext, studentId) {
            schoolNotifyCenter(settingsContext, studentId = studentId)
          }
          SettingsRoute(
            authentication = authentication,
            authenticating = authenticating,
            onReauthenticate = onReauthenticate,
            onCieLogin = onCieLogin,
            onLogout = onLogout,
            additionalLicenses = AppLicensesItalian + FluidPdfLicensesItalian + FluidOfficeLicensesItalian + WatchDeliveryLicensesItalian,
            notifyCenter = notifyCenter,
            onOpenWatch = { navController.navigate(WatchAppDestination.Name) }.takeIf { WatchAppDestination.InSettings },
            onBack = navController::navigateUp,
            update = update,
            currentVersion = BuildConfig.VERSION_NAME,
            onSkipUpdate = onSkipUpdate,
          )
        }
        watchPage(navController)
        composable(
          route = AssistantHistoryRouteName,
          transition = FluidPageTransition.Expand,
          deepLinks = listOf(navDeepLink { uriPattern = "classevivaexpressive://open/assistant" }),
        ) {
          LaunchedEffect(Unit) {
            navController.popBackStack()
            ariaState.onHome()
          }
        }
        composable(
          route = AssistantConversationRouteName,
          transition = FluidPageTransition.Expand,
          arguments = listOf(navArgument("conversationId") { type = NavType.StringType }),
          deepLinks = listOf(navDeepLink { uriPattern = "classevivaexpressive://open/assistant?conversationId={conversationId}" }),
        ) {
          // I deep link storici portano un ID Room numerico locale, non un `chatId` segreto di PampAI:
          // apriamo PampAI direttamente senza passare un ID locale a `openChatIntent`.
          LaunchedEffect(Unit) {
            navController.popBackStack()
            ariaViewModel.openPampaiApp()
          }
        }
        // La Scheda Materia e Andamento sono pagine figlie: fuori da `topLevelRoutes`, quindi la
        // barra si nasconde (come sulle altre sotto-pagine) e Indietro torna a chi le ha aperte.
        composable(
          route = SubjectRouteName,
          transition = FluidPageTransition.Expand,
          arguments = listOf(navArgument(SubjectRouteArgument) { type = NavType.StringType }),
        ) { entry ->
          SubjectHubRoute(
            // Navigation decodifica gia' gli argomenti di percorso: un secondo decode romperebbe
            // una chiave con un `%` (lo stesso vale per `teacherName` di `professor-detail`).
            subjectKey = entry.arguments?.getString(SubjectRouteArgument).orEmpty(),
            onBack = { navController.popBackStack() },
            onOpenGrade = { gradeId -> navigateTopLevelRoute("grades?gradeId=${Uri.encode(gradeId)}") },
            onOpenHomework = ::openHomework,
            onOpenAgendaItem = ::openAgendaItem,
            onOpenProfessor = ::openProfessor,
          )
        }
        composable(
          route = AnalyticsRouteName,
          transition = FluidPageTransition.Expand,
        ) {
          AnalyticsRoute(
            onBack = { navController.popBackStack() },
            onOpenSubject = ::openSubject,
            onOpenStudentScore = { navigateRoute("studentScore") },
          )
        }
        composable(
          route = "studentScore?payload={payload}",
          transition = FluidPageTransition.Expand,
          arguments = listOf(
            navArgument("payload") {
              nullable = true
              defaultValue = null
              type = NavType.StringType
            },
          ),
          deepLinks = listOf(
            navDeepLink { uriPattern = "classevivaexpressive://student-score/import?payload={payload}" },
          ),
        ) { entry ->
          StudentScoreRoute(
            initialImportPayload = entry.arguments?.getString("payload"),
            onBack = { navController.popBackStack() },
          )
        }
      }
      }
    }
  }

  // «Cambia anno e apri»: un collegamento di un altro anno dello stesso profilo non manda piu'
  // nelle impostazioni a cercare l'anno a mano. L'avviso resta finche' il cambio non e' riuscito
  // (poi il collegamento si riapre da solo, vedi sopra) o l'utente non rinuncia.
  val pendingYearTarget = pendingYearSwitchLink?.let(::resolveAppLink)?.schoolYearId
  if (pendingYearTarget != null && pendingYearTarget != schoolYearId) {
    val switching = linkYearSwitch is LinkYearSwitchState.Switching
    val failure = (linkYearSwitch as? LinkYearSwitchState.Failed)
      ?.takeIf { it.schoolYearId == pendingYearTarget }
      ?.message
    val currentYear = schoolYearLabel ?: schoolYearId?.let(::schoolYearLabelOf)
    val cancel: () -> Unit = {
      if (!switching) {
        pendingYearSwitchLink = null
        onLinkYearSwitchConsumed()
      }
    }
    FluidAlert(
      onDismissRequest = cancel,
      title = "Collegamento di un altro anno",
      message = failure ?: buildString {
        append("Questo collegamento riguarda l’anno scolastico ${schoolYearLabelOf(pendingYearTarget)}")
        if (currentYear != null) append(", mentre stai consultando il $currentYear")
        append(". Passo a quell’anno e lo apro? Potrai tornare all’anno di prima dalle impostazioni.")
      },
      actions = listOf(
        FluidAlertAction("Annulla", cancel, enabled = !switching),
        FluidAlertAction(
          label = when {
            switching -> "Cambio anno…"
            failure != null -> "Riprova"
            else -> "Cambia anno e apri"
          },
          onClick = { onSwitchSchoolYear(pendingYearTarget) },
          emphasis = FluidAlertAction.Emphasis.Preferred,
          enabled = !switching,
        ),
      ),
    )
  }
}

/** Sotto questa larghezza di colonna l'hub e' una pagina sola; sopra (tablet, ~840 dp di finestra) due riquadri. */
private val MoreHubTwoPaneMinWidth = 720.dp

/** L'altezza minima di una card del Bento: le quattro hanno la stessa struttura, cosi' le righe restano pari. */
private val MoreHubTileMinHeight = 128.dp

/**
 * L'hub «Altro» come sala di controllo (Wave 3-C).
 *
 * In alto le quattro sezioni che si aprono ogni giorno, ognuna col suo numero vivo; sotto l'archivio
 * della scuola, una riga per voce col valore a destra e niente spiegazioni (il nome basta); in fondo
 * chi sei e lo stato dei dati, che apre le Impostazioni. Il testo e' quello che serve a decidere se
 * toccare, non a descrivere la voce.
 */
@Composable
internal fun MoreHubScreen(
  onOpenBugReport: () -> Unit,
  onOpenLessons: () -> Unit,
  onOpenAbsences: () -> Unit,
  onOpenMaterials: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenNotes: () -> Unit,
  onOpenHomework: () -> Unit,
  onOpenDocuments: () -> Unit,
  onOpenProfessors: () -> Unit,
  onOpenStudentScore: () -> Unit,
  onOpenAnalytics: () -> Unit,
  syncStatus: SyncStatus,
  isRefreshing: Boolean,
  onRefresh: () -> Unit,
  summary: MoreHubSummary = MoreHubSummary(),
  /**
   * Aria dalla pagina; null quando la Perla e' gia' sulla pagina (la shell la mostra quasi ovunque)
   * o l'assistente e' spento, e allora la riga non c'e'.
   */
  onOpenAssistant: (() -> Unit)? = null,
) {
  val metrics = rememberFluidScreenMetrics()
  // Su tablet due riquadri equilibrati: Bento e profilo a sinistra, l'archivio a destra. Le
  // colonne si contano anche con la scala del testo, quindi a 200% si torna a una colonna sola.
  val twoPane = metrics.contentWidth.isSpecified &&
    metrics.contentWidth >= MoreHubTwoPaneMinWidth &&
    metrics.columns(maxColumns = 2) >= 2
  val bento: @Composable () -> Unit = {
    MoreHubBento(
      summary = summary,
      onOpenAbsences = onOpenAbsences,
      onOpenHomework = onOpenHomework,
      onOpenLessons = onOpenLessons,
      onOpenNotes = onOpenNotes,
    )
  }
  val archive: @Composable () -> Unit = {
    MoreHubArchiveSection(
      summary = summary,
      onOpenMaterials = onOpenMaterials,
      onOpenDocuments = onOpenDocuments,
      onOpenProfessors = onOpenProfessors,
      onOpenStudentScore = onOpenStudentScore,
      onOpenAnalytics = onOpenAnalytics,
    )
  }
  val profile: @Composable () -> Unit = {
    MoreHubProfileSection(
      summary = summary,
      onOpenSettings = onOpenSettings,
      onOpenBugReport = onOpenBugReport,
      onOpenAssistant = onOpenAssistant,
    )
  }

  FluidScreen(
    title = "Altro",
    // Era l'unica scheda senza fondale: le altre quattro hanno la loro lavata di colore e il loro
    // motivo, e passando ad "Altro" la pagina diventava grigia come un'altra app. Il tono e' quello
    // della casa, perche' qui non c'e' una sezione: c'e' l'indice di tutte.
    ambient = FeatureIdentity.Settings.ambient(),
    contentMaxWidth = FluidColumnsDefaults.WideContentMaxWidth,
    metrics = metrics,
    // Gli stessi due tasti delle altre schede e delle pagine che si aprono da qui: era l'unica scheda con la barra vuota,
    // e «Aggiorna» spariva arrivando da Home e ricompariva dal niente aprendo l'Orario.
    toolbar = {
      sync(status = syncStatus.toFluid(), onRetry = onRefresh)
      button("refresh", FluidIcons.Refresh, "Aggiorna", onClick = onRefresh)
    },
    isRefreshing = isRefreshing,
    onRefresh = onRefresh,
  ) {
    if (syncStatus.waitingForFirstRead) {
      item { FluidInlineMessage("I dati aggiornati non sono ancora arrivati.", tone = FluidTone.Warning) }
    }
    if (twoPane) {
      item(key = "more:panes", contentType = "more:panes") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(FluidColumnsDefaults.Spacing),
          verticalAlignment = Alignment.Top,
        ) {
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(FluidScreenDefaults.ItemSpacing),
          ) {
            bento()
            profile()
          }
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(FluidScreenDefaults.ItemSpacing),
          ) {
            archive()
          }
        }
      }
    } else {
      item(key = "more:bento", contentType = "more:bento") { bento() }
      item(key = "more:archive", contentType = "more:section") { archive() }
      item(key = "more:profile", contentType = "more:section") { profile() }
    }
  }
}

/**
 * Le quattro sezioni ad alta frequenza, in una griglia 2×2.
 *
 * Con il testo di sistema a 150% e oltre su uno schermo stretto le card vanno una per riga: due
 * colonne da 160 dp con un numero a 64 sp spezzano le parole a meta' (il fix del 200%).
 */
@Composable
private fun MoreHubBento(
  summary: MoreHubSummary,
  onOpenAbsences: () -> Unit,
  onOpenHomework: () -> Unit,
  onOpenLessons: () -> Unit,
  onOpenNotes: () -> Unit,
) {
  val tiles = listOf<@Composable (Modifier) -> Unit>(
    { modifier -> MoreHubAbsencesTile(summary, onOpenAbsences, modifier) },
    { modifier -> MoreHubHomeworkTile(summary, onOpenHomework, modifier) },
    { modifier -> MoreHubLessonsTile(summary, onOpenLessons, modifier) },
    { modifier -> MoreHubNotesTile(summary, onOpenNotes, modifier) },
  )
  val fontScale = LocalDensity.current.fontScale
  BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
    val singleColumn = fontScale >= 1.5f && maxWidth < 600.dp
    Column(verticalArrangement = Arrangement.spacedBy(FluidColumnsDefaults.GridSpacing)) {
      if (singleColumn) {
        tiles.forEach { tile -> tile(Modifier.fillMaxWidth()) }
      } else {
        tiles.chunked(2).forEach { row ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FluidColumnsDefaults.GridSpacing),
          ) {
            row.forEach { tile -> tile(Modifier.weight(1f)) }
          }
        }
      }
    }
  }
}

/**
 * Una card del Bento: icona e nome in alto, il dato grande in mezzo, una riga di stato in fondo.
 *
 * Il bordo e il velo [urgent] sono l'unico colore forte della pagina, e solo dove c'e' qualcosa da
 * fare: una card che chiede attenzione tutti i giorni smette di chiederla.
 */
@Composable
private fun MoreHubTile(
  title: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  urgent: Boolean = false,
  trailing: (@Composable () -> Unit)? = null,
  value: @Composable () -> Unit,
  footer: @Composable () -> Unit,
) {
  val accent = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
  FluidCard(
    modifier = modifier
      .heightIn(min = MoreHubTileMinHeight)
      .then(
        if (urgent) {
          Modifier.border(1.dp, accent.copy(alpha = 0.45f), ContinuousCornerShape(FluidRadius.Card))
        } else {
          Modifier
        },
      ),
    glass = true,
    highlighted = urgent,
    onClick = onClick,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FluidIcon(icon, contentDescription = null, tint = accent, size = 20.dp)
      Text(
        text = title,
        modifier = Modifier.weight(1f),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      trailing?.invoke()
    }
    value()
    footer()
  }
}

@Composable
private fun MoreHubBigNumber(value: Int) {
  Text(
    text = value.toString(),
    style = MaterialTheme.typography.headlineLarge,
    fontWeight = FontWeight.Bold,
    maxLines = 1,
  )
}

@Composable
private fun MoreHubQuietText(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
  )
}

@Composable
private fun MoreHubAbsencesTile(summary: MoreHubSummary, onClick: () -> Unit, modifier: Modifier) {
  val pending = summary.pendingAbsencesCount
  val total = summary.totalAbsencesCount
  val display = absencesTileDisplay(pending = pending, total = total)
  MoreHubTile(
    title = "Assenze",
    icon = FluidIcons.EventBusy,
    onClick = onClick,
    modifier = modifier,
    urgent = pending > 0,
    trailing = if (total > 0) {
      {
        // L'anello dice quanta parte e' gia' a posto: pieno e' «in ordine», anche senza leggere.
        FluidGauge(
          value = (total - pending).coerceAtLeast(0).toFloat(),
          range = 0f..total.toFloat(),
          style = FluidGaugeStyle.Ring,
          label = "Assenze giustificate",
          valueText = { justified -> "${justified.roundToInt()} su $total" },
          size = 28.dp,
        )
      }
    } else {
      null
    },
    value = { MoreHubBigNumber(display.number) },
    footer = {
      FluidStatusBadge(label = display.badgeLabel, tone = display.badgeTone)
    },
  )
}

@Composable
private fun MoreHubHomeworkTile(summary: MoreHubSummary, onClick: () -> Unit, modifier: Modifier) {
  val open = summary.openHomeworksCount
  val subject = summary.nextHomeworkSubject
  MoreHubTile(
    title = "Compiti",
    icon = FluidIcons.Checklist,
    onClick = onClick,
    modifier = modifier,
    value = { MoreHubBigNumber(open) },
    footer = {
      when {
        open == 0 -> MoreHubQuietText("Nessuno aperto")
        subject != null -> {
          val palette = subjectPalette()
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            SubjectKeys.keyOf(subject)?.let { key -> SubjectSwatchDot(color = palette.baseForKey(key), size = 10.dp) }
            Text(
              text = subject,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        else -> MoreHubQuietText("da fare")
      }
    },
  )
}

@Composable
private fun MoreHubLessonsTile(summary: MoreHubSummary, onClick: () -> Unit, modifier: Modifier) {
  val label = summary.nextLessonLabel
  // «Adesso · Matematica» si legge in due righe: quando (piccolo) e cosa (grande).
  val whenText = label?.substringBefore(" · ", missingDelimiterValue = "")?.takeIf(String::isNotBlank)
  val whatText = label?.substringAfter(" · ")
  val isNow = whenText == "Adesso"
  MoreHubTile(
    title = "Orario",
    icon = FluidIcons.Schedule,
    onClick = onClick,
    modifier = modifier,
    value = {
      if (whenText != null) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (isNow) FluidLiveDot()
          Text(
            text = whenText,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
          )
        }
      }
    },
    footer = {
      Text(
        text = whatText ?: "Orario settimanale",
        style = if (whatText != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    },
  )
}

@Composable
private fun MoreHubNotesTile(summary: MoreHubSummary, onClick: () -> Unit, modifier: Modifier) {
  val unread = summary.unreadNotesCount
  val total = summary.totalNotesCount
  MoreHubTile(
    title = "Note",
    icon = FluidIcons.Gavel,
    onClick = onClick,
    modifier = modifier,
    urgent = unread > 0,
    value = { MoreHubBigNumber(if (unread > 0) unread else total) },
    footer = {
      when {
        unread > 0 -> FluidStatusBadge(label = if (unread == 1) "nuova" else "nuove", tone = FluidTone.Warning)
        total == 0 -> MoreHubQuietText("Nessuna nota")
        else -> MoreHubQuietText(if (total == 1) "nota" else "note")
      }
    },
  )
}

/** L'archivio della scuola: una riga per voce, il valore vivo a destra, niente sottotitoli. */
@Composable
private fun MoreHubArchiveSection(
  summary: MoreHubSummary,
  onOpenMaterials: () -> Unit,
  onOpenDocuments: () -> Unit,
  onOpenProfessors: () -> Unit,
  onOpenStudentScore: () -> Unit,
  onOpenAnalytics: () -> Unit,
) {
  MoreHubSection("Scuola e archivio") {
    FluidListGroup(glass = true) {
      MoreHubArchiveRow(
        title = "Didattica",
        icon = FluidIcons.Folder,
        badge = summary.materialsCount.takeIf { it > 0 }?.let { "$it file" },
        onClick = onOpenMaterials,
      )
      FluidListDivider()
      MoreHubArchiveRow(
        title = "Documenti e libri",
        icon = FluidIcons.MenuBook,
        badge = summary.documentsBadge,
        badgeTone = if (summary.documentsBadge == "Pagella") FluidTone.Primary else FluidTone.Neutral,
        onClick = onOpenDocuments,
      )
      FluidListDivider()
      MoreHubArchiveRow(
        title = "Docenti",
        icon = FluidIcons.Group,
        badge = summary.professorsCount.takeIf { it > 0 }?.toString(),
        onClick = onOpenProfessors,
      )
      FluidListDivider()
      // Andamento e Punteggio uno sotto l'altro: tutti e due rispondono a «come sto andando?».
      MoreHubArchiveRow(
        title = "Andamento",
        icon = FluidIcons.Insights,
        badge = null,
        onClick = onOpenAnalytics,
      )
      FluidListDivider()
      MoreHubArchiveRow(
        title = "Punteggio",
        icon = FluidIcons.Speed,
        badge = summary.studentScoreLabel,
        badgeTone = FluidTone.Primary,
        onClick = onOpenStudentScore,
      )
    }
  }
}

@Composable
private fun MoreHubArchiveRow(
  title: String,
  icon: ImageVector,
  badge: String?,
  onClick: () -> Unit,
  badgeTone: FluidTone = FluidTone.Neutral,
) {
  FluidListRow(
    title = title,
    subtitle = "",
    titleMaxLines = 2,
    leading = { FluidIcon(icon, contentDescription = null) },
    labels = if (badge != null) {
      { FluidStatusBadge(label = badge, tone = badgeTone) }
    } else {
      null
    },
    onClick = onClick,
  )
}

/**
 * Chi sei e lo stato dei dati, in una card che apre le Impostazioni; sotto le due azioni sull'app.
 *
 * La riga di Aria c'e' solo quando la Perla non e' gia' sulla pagina (vedi [MoreHubScreen]).
 */
@Composable
private fun MoreHubProfileSection(
  summary: MoreHubSummary,
  onOpenSettings: () -> Unit,
  onOpenBugReport: () -> Unit,
  onOpenAssistant: (() -> Unit)?,
) {
  // Nome, iniziali e colore da `studentIdentity`, come nelle Impostazioni: prima qui c'era «ALESSIO PAMPALONI» con
  // «AP» verde e la' «ALESSIO» con «A» verde acqua.
  val student = summary.student
  val details = listOfNotNull(
    summary.schoolClass.takeIf(String::isNotBlank)?.let { "Classe $it" },
    summary.schoolYearLabel?.takeIf(String::isNotBlank),
  ).joinToString(" · ")
  MoreHubSection("Profilo e app") {
    FluidCard(glass = true, onClick = onOpenSettings) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        StudentAvatar(student)
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Text(
            text = student.displayName,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (details.isNotEmpty()) MoreHubQuietText(details)
        }
        FluidLiveDot(
          color = if (summary.isSyncHealthy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
          pulsing = summary.isSyncHealthy,
          contentDescription = if (summary.isSyncHealthy) "Dati aggiornati" else "Aggiornamento non riuscito",
        )
        FluidIcon(
          FluidIcons.Settings,
          contentDescription = "Impostazioni",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    FluidListGroup(glass = true) {
      if (onOpenAssistant != null) {
        FluidListRow(
          title = "Aria",
          subtitle = "",
          tone = FluidTone.Primary,
          leading = { FluidIcon(FluidIcons.AutoAwesome, contentDescription = null) },
          onClick = onOpenAssistant,
        )
        FluidListDivider()
      }
      FluidListRow(
        title = "Segnala un problema",
        subtitle = "",
        leading = { FluidIcon(FluidIcons.Error, contentDescription = null) },
        onClick = onOpenBugReport,
      )
    }
  }
}

/**
 * Una sezione dell'hub: la testata e il suo contenuto, in un blocco solo.
 *
 * Sul telefono sono un item ciascuna; nei due riquadri del tablet stanno insieme, e la testata non
 * puo' finire in cima a una colonna col suo gruppo in fondo a un'altra.
 */
@Composable
private fun MoreHubSection(title: String, content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(FluidScreenDefaults.ItemSpacing)) {
    FluidSectionHeader(title)
    content()
  }
}

/** Cosa chiede una tastiera fisica, dall'Activity che riceve i tasti alla navigazione che risponde. */
sealed interface KeyboardShortcut {
  /** Ctrl+R, F5: aggiorna la pagina davanti. */
  data object Refresh : KeyboardShortcut

  /** Ctrl+1…5: la sezione della barra in quella posizione, da zero. */
  data class Section(val index: Int) : KeyboardShortcut
}
