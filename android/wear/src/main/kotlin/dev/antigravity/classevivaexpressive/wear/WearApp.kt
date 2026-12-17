package dev.antigravity.classevivaexpressive.wear

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Grade
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SwipeToDismissBox
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchSelfInstaller
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.wear.ambient.BurnInReach
import dev.antigravity.fluidengine.wear.ambient.FluidAmbientState
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.ambient.fluidBurnInShift
import dev.antigravity.fluidengine.wear.components.FluidEdgeProgressRing
import dev.antigravity.fluidengine.wear.components.FluidWearList
import dev.antigravity.fluidengine.wear.components.FluidWearListRow
import dev.antigravity.fluidengine.wear.components.FluidWearListScope
import dev.antigravity.fluidengine.wear.components.FluidWearToast
import dev.antigravity.fluidengine.wear.components.noticeItem
import dev.antigravity.fluidengine.wear.components.staleItem
import dev.antigravity.fluidengine.wear.glass.FluidGlassTimePill
import dev.antigravity.fluidengine.wear.sync.FluidWearDeliveryState
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Quanto resta a schermo un avviso. */
private const val ToastMillis = 2_200L

/** Ogni quanto si rilegge l'ora fuori dall'ambient (stato vecchio, anello della lezione, «Adesso / Prossima»). */
private const val ClockTickMillis = 15_000L

/**
 * La radice dell'app dell'orologio: osserva gli stati del ponte e la coda del polso, sceglie la schermata e tiene
 * l'avviso. In ambient mostra solo l'essenziale ([AmbientScreen]).
 */
@Composable
fun WearApp(
  bridge: WatchBridge, installer: WatchSelfInstaller?, route: WearRoute, opening: Long = 0L, onNavigate: (WearRoute) -> Unit,
) {
  FluidMotionPolicyProvider { SchoolApp(bridge, installer, route, opening, onNavigate) }
}

@Composable
private fun SchoolApp(
  bridge: WatchBridge, installer: WatchSelfInstaller?, route: WearRoute, opening: Long, onNavigate: (WearRoute) -> Unit,
) {
  val loaded by produceState<WatchArchive?>(bridge.loaded, bridge) { value = bridge.load() }
  val archive = loaded ?: return
  val statuses by archive.sync.statuses.statuses.collectAsStateWithLifecycle()
  val showGrades by archive.showGrades.collectAsStateWithLifecycle()
  val noUpdates = remember { MutableStateFlow<WatchInstallStatus?>(null) }
  val updateStatus by (installer?.status ?: noUpdates).collectAsStateWithLifecycle()
  val updateLine = WatchUpdateTexts.line(updateStatus, canRetry = installer?.canRetry == true)
  var autoUpdate by remember { mutableStateOf(installer?.autoUpdate ?: true) }
  val deliveries by archive.deliveries.collectAsStateWithLifecycle(initialValue = emptyList())
  val ambient = LocalFluidWearAmbient.current
  // Orario si posiziona al primo fotogramma: l’ora si rilegge prima, quando l’app si apre, lo schermo si riaccende o
  // si cambia sezione.
  val now = key(opening, ambient.isAmbient, route) { rememberNowMillis(ambient, route, statuses, archive) }
  val snapshot = remember(statuses, now, showGrades) { archive.snapshot(statuses, now, showGrades) }
  val scope = rememberCoroutineScope()

  var toast by remember { mutableStateOf<String?>(null) }
  var refreshing by remember { mutableStateOf(false) }
  // Gli eventi toccati in questa sessione di cui si aspetta la ricevuta, per dire «Registrato» quando arriva.
  val awaitingReceipt = remember { mutableStateMapOf<String, Boolean>() }

  LaunchedEffect(toast) {
    if (toast != null) {
      delay(ToastMillis)
      toast = null
    }
  }

  var request by remember { mutableStateOf<WatchRefresh?>(null) }
  var lastMessage by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(deliveries, statuses, request) {
    request?.let { refresh ->
      val delivery = deliveries.firstOrNull { it.event.id == refresh.event.id } ?: return@let
      val message = if (delivery.state == FluidWearDeliveryState.Queued && refresh.reachable == false) {
        "Telefono non raggiungibile"
      } else WearStateMapper.refreshLabel(delivery, snapshot.sync, statuses)
      if (message != lastMessage) toast = message
      lastMessage = message
    }
    for (id in awaitingReceipt.keys.toList()) {
      val delivery = deliveries.firstOrNull { it.event.id == id } ?: continue
      val message = WearStateMapper.settledToast(delivery) ?: continue
      awaitingReceipt.remove(id)
      val scopeChanged = SchoolWearCodec.decodeChange(delivery.event.payload)?.scope != snapshot.tasks?.scope
      toast = if (scopeChanged) WearStateMapper.ScopeChanged else message
    }
  }

  val onRefresh: () -> Unit = {
    if (!refreshing) {
      refreshing = true
      scope.launch {
        lastMessage = null
        request = bridge.requestSync()
        refreshing = false
        if (request == null) toast = "Aggiornamento non riuscito"
      }
    }
  }

  val onToggleHomework: (WearTaskEntry, Boolean) -> Unit = { entry, currentlyDone ->
    val type = WearStateMapper.toggleEventType(currentlyDone)
    toast = WearStateMapper.enqueuedToast(markedDone = !currentlyDone)
    scope.launch {
      val account = snapshot.tasks?.scope ?: return@launch
      val event = bridge.toggle(account, entry.id, type)
      if (event == null) {
        toast = "Non salvato, riprova"
        return@launch
      }
      // La ricevuta può essere già arrivata mentre si consegnava: allora lo si dice subito.
      val settled = archive.delivery(event.id)?.let(WearStateMapper::settledToast)
      if (settled != null) {
        val current = archive.snapshot(archive.sync.statuses.statuses.value, System.currentTimeMillis())
        toast = if (current.tasks?.scope == account) settled else WearStateMapper.ScopeChanged
      } else awaitingReceipt[event.id] = true
    }
  }

  val today = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
  // Le posizioni delle liste. Sopravvivono all’ambient; una nuova apertura, un altro giorno o un altro account
  // ripartono da capo e buttano quelle vecchie.
  val screens = key(opening, today, snapshot.sync?.sinceMillis) { rememberSaveableStateHolder() }
  // Orario riparte dalla lezione in corso se nel frattempo è cambiata, ma non sotto gli occhi di chi legge:
  // si guarda solo all’apertura, entrando in Orario e quando lo schermo si accende o si spegne.
  val scheduleDate = snapshot.schedule?.date
  val scheduleStart = remember(opening, ambient.isAmbient, scheduleDate, route == WearRoute.Schedule) {
    WearStateMapper.scheduleStart(snapshot)
  }
  val homeScreen by rememberUpdatedState<@Composable () -> Unit> {
    HomeScreen(
      snapshot = snapshot,
      nowMillis = now,
      refreshing = refreshing,
      onNavigate = onNavigate,
      onRefresh = onRefresh,
      onShowGrades = { visible -> scope.launch { bridge.setShowGrades(visible) } },
      update = updateLine,
      onUpdate = { installer?.confirmOrRetry() },
      autoUpdate = if (installer != null) autoUpdate else null,
      onAutoUpdate = {
        installer?.let { updates ->
          autoUpdate = !autoUpdate
          updates.autoUpdate = autoUpdate
          // Il telefono lo legge dal saluto: glielo si dice subito.
          scope.launch { updates.announce() }
        }
      },
    )
  }
  // Una Home sola. Durante lo scorrimento sta dietro, a gesto finito passa davanti: con due copie quella davanti
  // leggerebbe la posizione prima che l'altra l'abbia salvata, e la lista ripartirebbe dall'alto.
  val home = remember(screens) {
    movableContentOf<Boolean> { active ->
      screens.SaveableStateProvider(WearRoute.Home.name) {
        Box(Modifier.fillMaxSize().hierarchicalFocusGroup(active = active)) { homeScreen() }
      }
    }
  }
  Box(Modifier.fillMaxSize().background(Color.Black)) {
    if (ambient.isAmbient) {
      AmbientScreen(snapshot = snapshot, ambient = ambient, nowMillis = now)
    } else {
      AppScaffold(timeText = { TimeText() }) {
        val current = if (snapshot.signedOut) WearRoute.Home else route
        BackHandler(enabled = current != WearRoute.Home) { onNavigate(WearRoute.Home) }
        val swipe = rememberSwipeToDismissBoxState()
        SwipeToDismissBox(
          onDismissed = { onNavigate(WearRoute.Home) },
          state = swipe,
          backgroundKey = WearRoute.Home,
          contentKey = current,
          userSwipeEnabled = current != WearRoute.Home,
        ) { isBackground ->
          val shown = if (isBackground) WearRoute.Home else current
          if (shown == WearRoute.Home) home(!isBackground) else key(screens) {
            screens.SaveableStateProvider(shown.name) {
              Box(Modifier.fillMaxSize().hierarchicalFocusGroup(active = true)) {
                when (shown) {
                  WearRoute.Home -> Unit
                  WearRoute.Schedule -> key(scheduleDate, scheduleStart) { ScheduleScreen(snapshot, now, onRefresh) }
                  WearRoute.Tasks -> TasksScreen(snapshot, deliveries, onToggleHomework)
                  WearRoute.Grades -> GradesScreen(snapshot) { visible -> scope.launch { bridge.setShowGrades(visible) } }
                  WearRoute.Noticeboard -> NoticeboardScreen(snapshot, now)
                }
              }
            }
          }
        }
      }
    }
    FluidWearToast(message = if (ambient.isAmbient) null else toast)
  }
}

/** Il timer breve vive solo nella Home visibile. L'orario si aggiorna al cambio di lezione. */
@Composable
private fun rememberNowMillis(
  ambient: FluidAmbientState, route: WearRoute, statuses: Map<String, FluidWearStatus>, archive: WatchArchive,
): Long {
  val owner = LocalLifecycleOwner.current
  val isAmbient = ambient.isAmbient
  val now by produceState(System.currentTimeMillis(), ambient.updateTick, isAmbient, route, statuses, owner) {
    value = System.currentTimeMillis()
    if (isAmbient) return@produceState
    owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
      while (true) {
        value = System.currentTimeMillis()
        val boundary = if (route == WearRoute.Schedule) archive.snapshot(statuses, value).nextBoundaryMillis else null
        val midnight = java.time.LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val wait = if (route == WearRoute.Home) ClockTickMillis else minOf(boundary ?: midnight, midnight) - value
        delay(wait.coerceAtLeast(1L))
      }
    }
  }
  return now
}

/**
 * La riga dell'aggiornamento dell'app ([WatchUpdateTexts]): c'e' solo mentre un aggiornamento arriva, aspetta la
 * conferma o non e' riuscito. Il tocco riapre la conferma di Android o riprova con il file gia' verificato.
 */
private fun FluidWearListScope.updateItem(update: WatchUpdateLine?, onUpdate: () -> Unit) {
  update ?: return
  item {
    FluidWearListRow(
      title = update.title,
      subtitle = update.subtitle,
      onClick = if (update.actionable) onUpdate else null,
      leading = { IconTile(Icons.Rounded.SystemUpdate) },
    )
  }
}

/** Gli aggiornamenti dell'app mandati dal telefono da soli: acceso di serie. Spento, l'orologio accetta solo quelli chiesti. */
private fun FluidWearListScope.autoUpdateItem(enabled: Boolean?, onToggle: () -> Unit) {
  enabled ?: return
  item {
    FluidWearListRow(
      title = "Aggiornamenti automatici",
      subtitle = if (enabled) "Attivi: arrivano dal telefono" else "Spenti: solo quelli chiesti dal telefono",
      onClick = onToggle,
      leading = { IconTile(Icons.Rounded.SystemUpdate, highlighted = enabled) },
    )
  }
}

/** La tessera da 40 dp di una riga con un'icona nell'accento. */
@Composable
private fun IconTile(icon: ImageVector, highlighted: Boolean = true) {
  val tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
  Box(
    Modifier.fillMaxSize().background(tint.copy(alpha = 0.18f)),
    contentAlignment = Alignment.Center,
  ) {
    Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(FluidWearDimens.IconSmall))
  }
}

internal const val FirstRun = "Apri Classeviva Expressive sul telefono"
private const val SignedOut = "Accedi nell’app sul telefono"
internal const val StaleSchedule = "Orario da aggiornare"

@Composable
private fun AmbientScreen(snapshot: SchoolWearSnapshot, ambient: FluidAmbientState, nowMillis: Long) {
  val ring = WearStateMapper.lessonRing(snapshot, nowMillis)
  val stale = snapshot.staleSchedule(nowMillis)
  val time = snapshot.lessonTime()?.takeUnless { stale }
  val muted = if (ambient.lowBitAmbient) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
  // L'offset massimo è la diagonale del passo di burn-in. L'arco resta intero anche a ore 4:30.
  val inset = if (ambient.burnInProtectionRequired) BurnInReach * 1.5f else FluidWearDimens.RingInset
  Box(Modifier.fillMaxSize().fluidBurnInShift(ambient), contentAlignment = Alignment.Center) {
    if (ring != null && time != null) {
      FluidEdgeProgressRing(
        positionMs = { ring.positionAt(nowMillis) }, durationMs = ring.durationMs,
        running = false, ambient = true, inset = inset, modifier = Modifier.fillMaxSize(),
        color = if (ambient.lowBitAmbient) Color.White else MaterialTheme.colorScheme.primary,
      )
    }
    Column(
      Modifier.fillMaxWidth(.7f),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(FluidWearDimens.TimePillPaddingVertical),
    ) {
      FluidGlassTimePill(backdrop = null)
      val title = when {
        stale -> StaleSchedule
        snapshot.signedOut -> SignedOut
        snapshot.isEmpty -> FirstRun
        time == null -> "Nessuna lezione"
        else -> snapshot.lesson?.title.orEmpty()
      }
      Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
      if (time != null) Text(time, style = MaterialTheme.typography.labelMedium, color = muted, textAlign = TextAlign.Center)
    }
  }
}

@Composable
private fun HomeScreen(
  snapshot: SchoolWearSnapshot,
  nowMillis: Long,
  refreshing: Boolean,
  onNavigate: (WearRoute) -> Unit,
  onRefresh: () -> Unit,
  onShowGrades: (Boolean) -> Unit,
  update: WatchUpdateLine?,
  onUpdate: () -> Unit,
  autoUpdate: Boolean?,
  onAutoUpdate: () -> Unit,
) {
  val empty = snapshot.signedOut || (snapshot.isEmpty && snapshot.updatedAtMillis == null)
  val stale = snapshot.staleSchedule(nowMillis)
  val ring = WearStateMapper.lessonRing(snapshot, nowMillis)?.takeIf { snapshot.lessonTime() != null }
  var headerVisible by rememberSaveable { mutableStateOf(true) }
  val colors = MaterialTheme.colorScheme
  val lessons = lerp(colors.primary, colors.secondary, .5f)
  val board = lerp(colors.secondary, colors.tertiary, .5f)
  val refresh = if (refreshing) "Aggiorno…" else "Aggiorna"
  Box(Modifier.fillMaxSize()) {
    FluidWearList(
      title = null,
      modifier = Modifier.roundEdges(hasRing = ring != null && headerVisible, clearClock = !headerVisible),
    ) {
      if (empty) {
        item { SectionTitle(stringResource(R.string.app_name).replace(" ", "\n"), colors.primary) }
        noticeItem(if (snapshot.signedOut) SignedOut else "Apri l’app sul telefono")
      } else {
        when {
          stale -> {
            item { SectionTitle("Orario", lessons) }
            staleItem(StaleSchedule, if (refreshing) refresh else "Riprova", onRefresh)
          }
          snapshot.lessonTime() == null -> {
            item { SectionTitle("Oggi", lessons) }
            noticeItem(if (snapshot.schedule != null) "Nessuna lezione" else "Orario non sincronizzato")
          }
          else -> item {
            DisposableEffect(Unit) { onDispose { headerVisible = false } }
            HomeHeader(snapshot, Modifier.onGloballyPositioned { headerVisible = it.positionInRoot().y >= 0 })
          }
        }
      }
      updateItem(update, onUpdate)
      if (!empty) {
        if (!stale) item {
          CenteredPill("Orario", Icons.Rounded.Schedule, lessons) { onNavigate(WearRoute.Schedule) }
        }
        item {
          MenuRow("Compiti", WearStateMapper.tasksSummary(snapshot), Icons.Rounded.Checklist, colors.secondary) {
            onNavigate(WearRoute.Tasks)
          }
        }
        snapshot.tasks?.nextAssessment?.let { test ->
          item {
            MenuRow(WearStateMapper.assessmentLabel(test), WearStateMapper.taskHeading(test), Icons.Rounded.Quiz, colors.secondary) {
              onNavigate(WearRoute.Tasks)
            }
          }
        }
        if (snapshot.showGrades) item {
          MenuRow("Voti", WearStateMapper.gradesSubtitle(snapshot.grades, snapshot.average),
            Icons.Rounded.Grade, colors.tertiary) { onNavigate(WearRoute.Grades) }
        }
        if (snapshot.requests != null || snapshot.noticeboard != null) item {
          MenuRow("Bacheca", WearStateMapper.boardSummary(snapshot, nowMillis), Icons.Rounded.Campaign, board) {
            onNavigate(WearRoute.Noticeboard)
          }
        }
        snapshot.toJustify?.takeIf { it > 0 }?.let { count ->
          noticeItem("${WearStateMapper.absenceLabel(count)}\nGiustifica dal telefono")
        }
        WearStateMapper.updatedLabel(snapshot, now = nowMillis)?.let { noticeItem(it) }
      }
      if (!stale) item { CenteredPill(refresh, Icons.Rounded.Refresh, colors.primary, onRefresh) }
      if (!empty) item(key = "privacy") { GradesSwitch(snapshot.showGrades, onShowGrades) }
      // Separa le preferenze dell'app dalle azioni sul registro.
      if (autoUpdate != null) item { ListEnd() }
      autoUpdateItem(autoUpdate, onAutoUpdate)
      item { ListEnd() }
    }
    if (ring != null && headerVisible) {
      // Una sola lettura ogni 15 s, come il resto della Home. Nessun timer per l'anello.
      FluidEdgeProgressRing(
        positionMs = { ring.positionAt(nowMillis) }, durationMs = ring.durationMs, running = false,
        modifier = Modifier.fillMaxSize(), clearTop = FluidWearDimens.DiscLarge,
        stroke = FluidWearDimens.EdgeRingStroke, inset = 0.dp,
        glow = FluidWearDimens.ArcEdgeClearance, head = true,
      )
    }
  }
}

@Composable
private fun HomeHeader(snapshot: SchoolWearSnapshot, modifier: Modifier) {
  val lesson = snapshot.lesson ?: return
  val large = LocalDensity.current.fontScale > 1.15f
  val day = snapshot.schedule?.dayLabel?.takeUnless { it == "Oggi" }
  val detail = lesson.roomDetail()?.let { if (day == null) it else it.removePrefix(day).removePrefix(" · ") }
  Column(
    modifier.fillMaxWidth(.94f).heightIn(min = watchDiameter * .39f)
      .padding(top = if (large) 4.dp else 0.dp)
      .semantics(mergeDescendants = true) { heading() },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(if (large) 1.dp else FluidWearDimens.TimePillPaddingVertical, Alignment.CenterVertically),
  ) {
    if (day != null) Text(day, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    Text(lesson.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Text(snapshot.lessonTime().orEmpty(), style = MaterialTheme.typography.titleMedium,
      textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary)
    if (!detail.isNullOrBlank()) {
      Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center)
    }
  }
}

@Composable
private fun TransformingLazyColumnItemScope.CenteredPill(label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
  Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    ListPill(label, onClick) {
      Icon(icon, contentDescription = null, Modifier.size(FluidWearDimens.IconSmall), tint = tint)
    }
  }
}

@Composable
private fun TransformingLazyColumnItemScope.MenuRow(title: String, subtitle: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
  SchoolRow(onClick = onClick) {
    TonalTile(tint) { Icon(icon, null, Modifier.size(FluidWearDimens.IconMedium), tint = tint) }
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
