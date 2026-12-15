package dev.antigravity.classevivaexpressive.wear

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Grade
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.fluidengine.wear.sync.FluidWearDeliveryState
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SwipeToDismissBox
import androidx.wear.compose.material3.Text
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradeEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskKind
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchSelfInstaller
import kotlinx.coroutines.flow.MutableStateFlow
import dev.antigravity.fluidengine.ui.fluid.rememberEmptyGlassBackdrop
import dev.antigravity.fluidengine.wear.ambient.FluidAmbientState
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.ambient.fluidBurnInShift
import dev.antigravity.fluidengine.wear.components.FluidEdgeGlowRing
import dev.antigravity.fluidengine.wear.components.FluidEdgeProgressRing
import dev.antigravity.fluidengine.wear.components.FluidWearList
import dev.antigravity.fluidengine.wear.components.FluidWearListRow
import dev.antigravity.fluidengine.wear.components.FluidWearListScope
import dev.antigravity.fluidengine.wear.components.FluidWearPill
import dev.antigravity.fluidengine.wear.components.FluidWearToast
import dev.antigravity.fluidengine.wear.components.noticeItem
import dev.antigravity.fluidengine.wear.glass.FluidGlassCapsule
import dev.antigravity.fluidengine.wear.glass.FluidGlassTimePill
import dev.antigravity.fluidengine.wear.sync.FluidWearDelivery
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import kotlinx.coroutines.delay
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
fun WearApp(bridge: WatchBridge, installer: WatchSelfInstaller?, route: WearRoute, onNavigate: (WearRoute) -> Unit) {
  val loaded by produceState<WatchArchive?>(bridge.loaded, bridge) { value = bridge.load() }
  val archive = loaded ?: return
  val statuses by archive.sync.statuses.statuses.collectAsStateWithLifecycle()
  val showGrades by archive.showGrades.collectAsStateWithLifecycle()
  val noUpdates = remember { MutableStateFlow<WatchInstallStatus?>(null) }
  val updateStatus by (installer?.status ?: noUpdates).collectAsStateWithLifecycle()
  val updateLine = WatchUpdateTexts.line(updateStatus, canRetry = installer?.canRetry == true)
  var autoUpdate by remember { mutableStateOf(installer?.autoUpdate ?: true) }
  val deliveries by bridge.sync.outbox.deliveries.collectAsStateWithLifecycle()
  val ambient = LocalFluidWearAmbient.current
  val now = rememberNowMillis(ambient, route, statuses, archive)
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
      val settled = bridge.sync.outbox.get(event.id)?.let(WearStateMapper::settledToast)
      if (settled != null) {
        val current = archive.snapshot(archive.sync.statuses.statuses.value, System.currentTimeMillis())
        toast = if (current.tasks?.scope == account) settled else WearStateMapper.ScopeChanged
      } else awaitingReceipt[event.id] = true
    }
  }

  Box(Modifier.fillMaxSize().background(Color.Black)) {
    if (ambient.isAmbient) {
      AmbientScreen(snapshot = snapshot, ambient = ambient, nowMillis = now)
    } else {
      BackHandler(enabled = route != WearRoute.Home) { onNavigate(WearRoute.Home) }
      val swipe = rememberSwipeToDismissBoxState()
      SwipeToDismissBox(
        onDismissed = { onNavigate(WearRoute.Home) },
        state = swipe,
        backgroundKey = WearRoute.Home,
        contentKey = route,
        userSwipeEnabled = route != WearRoute.Home,
      ) { isBackground ->
        val shown = if (isBackground) WearRoute.Home else route
        when (shown) {
          WearRoute.Home -> HomeScreen(
            snapshot = snapshot,
            nowMillis = now,
            refreshing = refreshing,
            onNavigate = onNavigate,
            onRefresh = onRefresh,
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
          WearRoute.Schedule -> ScheduleScreen(snapshot = snapshot, onBack = { onNavigate(WearRoute.Home) })
          WearRoute.Tasks -> TasksScreen(
            snapshot = snapshot,
            deliveries = deliveries,
            onToggle = onToggleHomework,
            onBack = { onNavigate(WearRoute.Home) },
          )
          WearRoute.Grades -> if (showGrades) {
            GradesScreen(snapshot = snapshot, onBack = { onNavigate(WearRoute.Home) })
          } else LaunchedEffect(Unit) { onNavigate(WearRoute.Home) }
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

// --- Ambient ---

/** L'always-on: nero assoluto, niente vetro né animazioni, l'ora, la lezione e (se c'è) l'anello sottile. */
@Composable
private fun AmbientScreen(snapshot: SchoolWearSnapshot, ambient: FluidAmbientState, nowMillis: Long) {
  val ring = WearStateMapper.lessonRing(snapshot, nowMillis)
  val lesson = snapshot.lesson
  Box(Modifier.fillMaxSize().background(Color.Black)) {
    if (ring != null) {
      FluidEdgeProgressRing(
        positionMs = { ring.positionAt(nowMillis) },
        durationMs = ring.durationMs,
        running = false,
        ambient = true,
        modifier = Modifier.fillMaxSize().fluidBurnInShift(ambient),
      )
    }
    Column(
      modifier = Modifier.fillMaxSize().fluidBurnInShift(ambient).padding(horizontal = 28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      FluidGlassTimePill(backdrop = null)
      Spacer(Modifier.height(8.dp))
      if (lesson != null && !lesson.isStale(nowMillis) && lesson.value != "—") {
        Text(
          text = WearStateMapper.lessonHeading(snapshot, nowMillis),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = lesson.title,
          style = MaterialTheme.typography.titleMedium,
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Center,
        )
        Text(
          text = lesson.value,
          style = MaterialTheme.typography.numeralSmall,
          color = Color.White,
          maxLines = 1,
        )
        WearStateMapper.statusDetail(lesson, nowMillis)?.let {
          Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
          )
        }
      } else {
        Text(text = "Classeviva", style = MaterialTheme.typography.titleMedium, color = Color.White)
      }
    }
  }
}

// --- Home ---

@Composable
private fun HomeScreen(
  snapshot: SchoolWearSnapshot,
  nowMillis: Long,
  refreshing: Boolean,
  onNavigate: (WearRoute) -> Unit,
  onRefresh: () -> Unit,
  update: WatchUpdateLine?,
  onUpdate: () -> Unit,
  autoUpdate: Boolean?,
  onAutoUpdate: () -> Unit,
) {
  if (snapshot.isEmpty) {
    FluidWearList(title = "Classeviva") {
      noticeItem(if (snapshot.signedOut) "Accedi nell’app sul telefono" else "Apri Classeviva sul telefono")
      updateItem(update, onUpdate)
      refreshItem(refreshing, onRefresh)
      autoUpdateItem(autoUpdate, onAutoUpdate)
    }
    return
  }
  val ring = WearStateMapper.lessonRing(snapshot, nowMillis)
  Box(Modifier.fillMaxSize()) {
    FluidWearList(title = null) {
      item { HomeHeader(snapshot, nowMillis) }
      updateItem(update, onUpdate)
      item {
        FluidWearListRow(
          title = "Orario",
          subtitle = WearStateMapper.scheduleSubtitle(snapshot.schedule),
          onClick = { onNavigate(WearRoute.Schedule) },
          leading = { IconTile(Icons.Rounded.Schedule) },
        )
      }
      item {
        FluidWearListRow(
          title = "Compiti e verifiche",
          subtitle = WearStateMapper.tasksSubtitle(snapshot.tasks, snapshot.nextUp, snapshot.openTasksCount),
          onClick = { onNavigate(WearRoute.Tasks) },
          leading = { IconTile(Icons.Rounded.Checklist) },
        )
      }
      if (snapshot.showGrades) item {
        FluidWearListRow(
          title = "Voti e media",
          subtitle = WearStateMapper.gradesSubtitle(snapshot.grades, snapshot.average),
          onClick = { onNavigate(WearRoute.Grades) },
          leading = { IconTile(Icons.Rounded.Grade) },
        )
      }
      snapshot.noticeboard?.let { board ->
        item {
          FluidWearListRow(
            title = board.title.ifBlank { "Bacheca" },
            subtitle = WearStateMapper.noticeboardSubtitle(board, nowMillis, snapshot.requests),
            leading = { IconTile(Icons.Rounded.Campaign) },
          )
        }
      }
      WearStateMapper.updatedLabel(snapshot)?.let { noticeItem(it) }
      refreshItem(refreshing, onRefresh)
      autoUpdateItem(autoUpdate, onAutoUpdate)
    }
    if (ring != null) {
      FluidEdgeGlowRing(
        positionMs = { ring.positionAt(System.currentTimeMillis()) },
        durationMs = ring.durationMs,
        running = ring.running,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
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

/** La testata della Home: l'ora sul vetro e il blocco «Adesso / Prossima». */
@Composable
private fun HomeHeader(snapshot: SchoolWearSnapshot, nowMillis: Long) {
  val lesson: FluidWearStatus? = snapshot.lesson
  Column(
    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    FluidGlassTimePill(backdrop = rememberEmptyGlassBackdrop())
    Spacer(Modifier.height(8.dp))
    if (lesson == null || lesson.value == "—" || lesson.isStale(nowMillis)) {
      Text(
        text = if (snapshot.scheduleStale || lesson?.isStale(nowMillis) == true) "Orario da aggiornare" else "Nessuna lezione",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      return@Column
    }
    Text(
      text = WearStateMapper.lessonHeading(snapshot, nowMillis),
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.primary,
    )
    Text(
      text = lesson.title,
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center,
    )
    Text(
      text = if (snapshot.schedule?.date == null) lesson.value
        else if (WearStateMapper.lessonRing(snapshot, nowMillis)?.running == true) "Fino alle ${lesson.value}" else "Alle ${lesson.value}",
      style = if (snapshot.schedule?.date == null) MaterialTheme.typography.numeralSmall else MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurface,
      textAlign = TextAlign.Center,
      maxLines = 2,
    )
    WearStateMapper.statusDetail(lesson, nowMillis)?.let {
      Text(
        text = it,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
      )
    }
  }
}

private fun FluidWearListScope.refreshItem(refreshing: Boolean, onRefresh: () -> Unit) {
  item {
    Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
      FluidWearPill(onClick = onRefresh, label = if (refreshing) "Aggiorno…" else "Aggiorna") {
        Icon(
          imageVector = Icons.Rounded.Refresh,
          contentDescription = null,
          modifier = Modifier.size(FluidWearDimens.IconSmall),
        )
      }
    }
  }
}

private fun FluidWearListScope.backItem(onBack: () -> Unit) {
  item {
    Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
      FluidWearPill(onClick = onBack, label = "Indietro") {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = null,
          modifier = Modifier.size(FluidWearDimens.IconSmall),
        )
      }
    }
  }
}

// --- Orario ---

@Composable
private fun ScheduleScreen(snapshot: SchoolWearSnapshot, onBack: () -> Unit) {
  val schedule = snapshot.schedule
  val lessons = schedule?.lessons.orEmpty().withIndex().toList()
  FluidWearList(title = schedule?.dayLabel ?: "Orario") {
    if (lessons.isEmpty()) {
      noticeItem(when {
        snapshot.scheduleStale -> "Orario da aggiornare"
        schedule == null -> "Orario non ancora sincronizzato"
        else -> "Nessuna lezione in programma"
      })
    } else {
      items(lessons, key = { it.index }) { indexed ->
        val entry = indexed.value
        FluidWearListRow(
          title = entry.subject,
          subtitle = WearStateMapper.lessonSubtitle(entry),
          selected = entry.live,
          leading = { TextTile(entry.startTime, highlighted = entry.live) },
        )
      }
    }
    backItem(onBack)
  }
}

// --- Compiti e verifiche ---

@Composable
private fun TasksScreen(
  snapshot: SchoolWearSnapshot,
  deliveries: List<FluidWearDelivery>,
  onToggle: (WearTaskEntry, Boolean) -> Unit,
  onBack: () -> Unit,
) {
  val tasks = snapshot.tasks?.items.orEmpty()
  val receipts = remember(deliveries, snapshot.tasks?.scope) {
    WearStateMapper.homeworkDeliveries(deliveries, snapshot.tasks?.scope)
  }
  FluidWearList(title = "Compiti") {
    if (tasks.isEmpty()) {
      noticeItem(if (snapshot.tasks == null) "Compiti non ancora sincronizzati" else "Niente in scadenza")
    } else {
      items(tasks, key = { "${it.kind}-${it.canMarkDone}-${it.id}" }) { entry ->
        val delivery = if (entry.canMarkDone) receipts[entry.id] else null
        val done = WearStateMapper.isHomeworkDone(entry, delivery, snapshot.tasksUpdatedAtMillis)
        val receipt = WearStateMapper.visibleReceipt(delivery, snapshot.tasksUpdatedAtMillis)
        FluidWearListRow(
          title = entry.title,
          subtitle = WearStateMapper.taskSubtitle(entry, receipt),
          onClick = { onToggle(entry, done) }.takeIf { entry.canMarkDone && snapshot.tasks?.scope != null },
          leading = { IconTile(taskIcon(entry.kind), highlighted = entry.kind != WearTaskKind.HOMEWORK) },
          trailing = {
            if (entry.canMarkDone) {
              Icon(
                imageVector = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (done) "Fatto" else "Da fare",
                tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(FluidWearDimens.IconSmall),
              )
            }
          },
        )
      }
    }
    backItem(onBack)
  }
}

private fun taskIcon(kind: WearTaskKind): ImageVector = when (kind) {
  WearTaskKind.HOMEWORK -> Icons.Rounded.EditNote
  WearTaskKind.ASSESSMENT -> Icons.Rounded.Quiz
  WearTaskKind.EVENT -> Icons.Rounded.Event
}

// --- Voti e media ---

@Composable
private fun GradesScreen(snapshot: SchoolWearSnapshot, onBack: () -> Unit) {
  val grades = snapshot.grades
  val entries = grades?.grades.orEmpty().withIndex().toList()
  val average = WearStateMapper.formatAverage(grades?.overallAverage) ?: snapshot.average?.value?.takeUnless { it == "—" }
  FluidWearList(title = "Voti") {
    if (average != null) {
      item {
        Box(Modifier.fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.Center) {
          FluidGlassCapsule(backdrop = rememberEmptyGlassBackdrop()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = grades?.periodLabel?.let { "Media · $it" } ?: "Media",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = average,
                style = MaterialTheme.typography.numeralSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
              )
            }
          }
        }
      }
    }
    if (entries.isEmpty()) {
      noticeItem(if (grades == null) "Voti non ancora sincronizzati" else "Nessun voto recente")
    } else {
      items(entries, key = { it.index }) { indexed ->
        val entry = indexed.value
        FluidWearListRow(
          title = entry.subject,
          subtitle = WearStateMapper.gradeSubtitle(entry),
          leading = { GradeTile(entry) },
        )
      }
    }
    backItem(onBack)
  }
}

// --- Tessere delle righe ---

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

/** La tessera con un orario corto (l'inizio della lezione). */
@Composable
private fun TextTile(text: String, highlighted: Boolean) {
  val color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
  Box(Modifier.fillMaxSize().background(color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
    Text(text = text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
  }
}

/** Il voto come badge compatto: accento se sufficiente, rosso se no, neutro se non è un numero. */
@Composable
private fun GradeTile(entry: WearGradeEntry) {
  val color = when (WearStateMapper.isPassing(entry)) {
    true -> MaterialTheme.colorScheme.primary
    false -> MaterialTheme.colorScheme.error
    null -> MaterialTheme.colorScheme.onSurfaceVariant
  }
  Box(Modifier.fillMaxSize().background(color.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
    Text(text = entry.displayValue, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1)
  }
}
