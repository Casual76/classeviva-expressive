package dev.antigravity.classevivaexpressive.wear

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradeEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskKind
import dev.antigravity.fluidengine.ui.fluid.rememberEmptyGlassBackdrop
import dev.antigravity.fluidengine.wear.components.FluidWearList
import dev.antigravity.fluidengine.wear.components.noticeItem
import dev.antigravity.fluidengine.wear.components.rememberFluidWearListState
import dev.antigravity.fluidengine.wear.components.staleItem
import dev.antigravity.fluidengine.wear.glass.FluidGlassCapsule
import dev.antigravity.fluidengine.wear.glass.FluidWearGlass
import dev.antigravity.fluidengine.wear.sync.FluidWearDelivery
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens

@Composable
internal fun SectionTitle(text: String, tint: Color, empty: Boolean = false) {
  Text(
    text, modifier = Modifier.fillMaxWidth()
      .padding(top = if (empty) watchDiameter * .17f else FluidWearDimens.TransportGap, bottom = FluidWearDimens.TransportGap)
      .semantics { heading() },
    style = MaterialTheme.typography.titleMedium, color = tint, textAlign = TextAlign.Center,
  )
}

@Composable
internal fun ScheduleScreen(snapshot: SchoolWearSnapshot, now: Long, onRefresh: () -> Unit) {
  val day = snapshot.schedule
  val lessons = day?.lessons.orEmpty()
  val colors = MaterialTheme.colorScheme
  val accent = lerp(colors.primary, colors.secondary, .5f)
  if (lessons.isEmpty() || snapshot.staleSchedule(now)) {
    FluidWearList(title = null, modifier = Modifier.roundEdges()) {
      item { SectionTitle("Orario", accent, empty = !snapshot.staleSchedule(now)) }
      if (snapshot.staleSchedule(now)) staleItem(StaleSchedule, "Riprova", onRefresh)
      else noticeItem(if (day == null) FirstRun else "Nessuna lezione in programma")
      item { ListEnd() }
    }
    return
  }
  // La prima riga è la lezione in corso, o la prossima: la lista parte da lì, senza animazione.
  FluidWearList(
    title = null, modifier = Modifier.roundEdges(),
    state = rememberFluidWearListState(WearStateMapper.scheduleStart(snapshot)),
  ) {
    item { SectionTitle(day?.dayLabel ?: "Orario", accent) }
    items(lessons) { entry ->
      val tint = if (entry.live) accent else colors.onSurfaceVariant
      SchoolRow(Modifier.semantics(mergeDescendants = true) {
        if (entry.live) {
          selected = true
          stateDescription = if (entry.uncertain) "Lezione da confermare" else "Lezione in corso"
        }
      }) {
        val large = LocalDensity.current.fontScale > 1.15f
        if (!large) {
          TonalTile(tint) {
            Text(entry.startTime, modifier = Modifier.padding(horizontal = FluidWearDimens.TimePillPaddingVertical),
              style = MaterialTheme.typography.labelSmall, color = tint)
          }
        }
        Column(Modifier.weight(1f), horizontalAlignment = if (large) Alignment.CenterHorizontally else Alignment.Start) {
          if (large) Text(entry.startTime, style = MaterialTheme.typography.labelSmall, color = tint)
          val align = if (large) TextAlign.Center else TextAlign.Start
          Text(entry.subject, style = MaterialTheme.typography.titleSmall, color = if (entry.live) accent else colors.onSurface,
            textAlign = align)
          Text(WearStateMapper.lessonDetail(entry).replace("fino alle ", "fino alle "),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = align)
        }
      }
    }
    item { ListEnd() }
  }
}

@Composable
internal fun TasksScreen(
  snapshot: SchoolWearSnapshot,
  deliveries: List<FluidWearDelivery>,
  onToggle: (WearTaskEntry, Boolean) -> Unit,
) {
  val work = snapshot.tasks
  val tasks = work?.items.orEmpty()
  val receipts = remember(deliveries, work?.scope) { WearStateMapper.homeworkDeliveries(deliveries, work?.scope) }
  val accent = MaterialTheme.colorScheme.secondary
  FluidWearList(title = null, modifier = Modifier.roundEdges()) {
    item { SectionTitle("Compiti", accent, empty = tasks.isEmpty()) }
    if (tasks.isEmpty()) noticeItem(if (work == null) FirstRun else "Niente in scadenza")
    items(tasks, key = { "${it.kind}-${it.canMarkDone}-${it.id}" }) { entry ->
      val delivery = if (entry.canMarkDone) receipts[entry.id] else null
      val done = WearStateMapper.isHomeworkDone(entry, delivery, snapshot.tasksUpdatedAtMillis)
      val receipt = WearStateMapper.visibleReceipt(delivery, snapshot.tasksUpdatedAtMillis)
      val canToggle = entry.canMarkDone && work?.scope != null
      val action = if (canToggle) Modifier.semantics(mergeDescendants = true) {
        role = Role.Checkbox
        toggleableState = ToggleableState(done)
        stateDescription = if (done) "Fatto" else "Da fare"
        onClick(label = if (done) "Segna come da fare" else "Segna come fatto", action = null)
      } else Modifier
      SchoolRow(action.padding(horizontal = FluidWearDimens.TimePillPaddingVertical), onClick = if (canToggle) ({ onToggle(entry, done) }) else null) {
        val colors = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth()) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(WearStateMapper.taskHeading(entry), modifier = Modifier.weight(1f),
              style = MaterialTheme.typography.bodySmall, color = accent)
            if (canToggle) {
              Icon(
                if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, contentDescription = null,
                tint = if (done) accent else colors.onSurfaceVariant, modifier = Modifier.size(FluidWearDimens.IconSmall),
              )
            }
          }
          Text(WearStateMapper.taskText(entry), style = MaterialTheme.typography.bodyMedium, color = if (done) colors.onSurfaceVariant else colors.onSurface,
            textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth(), maxLines = Int.MAX_VALUE, overflow = TextOverflow.Clip)
          WearStateMapper.receiptLabel(receipt)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.primary) }
        }
      }
    }
    // La prossima verifica può essere oltre le 15 righe inviate dal telefono.
    work?.nextAssessment?.takeUnless { test -> tasks.any { it.id == test.id && it.kind == WearTaskKind.ASSESSMENT } }
      ?.let { test -> noticeItem("${WearStateMapper.assessmentLabel(test)} · ${WearStateMapper.taskHeading(test)}\n${WearStateMapper.taskText(test)}") }
    item { ListEnd() }
  }
}

@Composable
internal fun GradesScreen(snapshot: SchoolWearSnapshot, onShowGrades: (Boolean) -> Unit) {
  val grades = snapshot.grades
  val entries = grades?.grades.orEmpty()
  val average = WearStateMapper.formatAverage(grades?.overallAverage)
    ?: snapshot.average?.value?.takeUnless { it.isBlank() || it == "—" }
  val accent = MaterialTheme.colorScheme.tertiary
  FluidWearList(title = null, modifier = Modifier.roundEdges()) {
    if (!snapshot.showGrades) {
      item { SectionTitle("Voti nascosti", accent, empty = true) }
      item { GradesSwitch(false, onShowGrades) }
    } else {
      if (average == null) item { SectionTitle("Voti", accent, empty = entries.isEmpty()) }
      else item {
        val gap = FluidWearDimens.ArcEdgeClearance
        val top = if (LocalDensity.current.fontScale > 1.15f) gap * 2 else gap
        Box(Modifier.fillMaxWidth().padding(top = top, bottom = gap), contentAlignment = Alignment.Center) {
          FluidGlassCapsule(
            backdrop = rememberEmptyGlassBackdrop(), tint = FluidWearGlass.pageTint(),
            modifier = Modifier.widthIn(max = watchDiameter * .76f).semantics(mergeDescendants = true) { heading() },
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(WearStateMapper.averageLabel(grades?.periodLabel), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
              Text(average, style = MaterialTheme.typography.numeralSmall,
                color = gradeColor(grades?.overallAverage ?: average.replace(',', '.').toDoubleOrNull()))
            }
          }
        }
      }
      if (entries.isEmpty()) noticeItem(if (grades == null) FirstRun else "Nessun voto recente")
      items(entries) { GradeRow(it) }
    }
    item { ListEnd() }
  }
}

@Composable
private fun TransformingLazyColumnItemScope.GradeRow(entry: WearGradeEntry) {
  val colors = MaterialTheme.colorScheme
  val tint = gradeColor(entry.numericValue)
  if (entry.displayValue.length > 4 && LocalDensity.current.fontScale > 1.15f) {
    SchoolRow {
      Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(entry.displayValue, style = MaterialTheme.typography.titleMedium, color = tint, textAlign = TextAlign.Center)
        Text(entry.subject, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        Text(WearStateMapper.gradeSubtitle(entry), style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
      }
    }
    return
  }
  SchoolRow {
    TonalTile(tint, Modifier.widthIn(max = watchDiameter * .40f)) {
      Text(entry.displayValue, style = MaterialTheme.typography.labelMedium, color = tint,
        modifier = Modifier.padding(horizontal = FluidWearDimens.ArcEdgeClearance), textAlign = TextAlign.Center)
    }
    Column(Modifier.weight(1f)) {
      Text(entry.subject, style = MaterialTheme.typography.titleSmall)
      Text(WearStateMapper.gradeSubtitle(entry), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
  }
}

@Composable
internal fun NoticeboardScreen(snapshot: SchoolWearSnapshot, now: Long) {
  val colors = MaterialTheme.colorScheme
  val accent = lerp(colors.secondary, colors.tertiary, .5f)
  val requests = snapshot.requests
  val titles = requests?.pendingTitles.orEmpty()
  FluidWearList(title = null, modifier = Modifier.roundEdges()) {
    item { SectionTitle("Bacheca", accent, empty = titles.isEmpty()) }
    if (titles.isEmpty()) {
      val clear = requests != null && requests.signatures + requests.joins + requests.unread == 0
      val summary = WearStateMapper.boardSummary(snapshot, now)
      val unread = requests?.unread ?: snapshot.noticeboard?.value?.toIntOrNull() ?: 0
      noticeItem(when {
        clear -> "Nessuna richiesta"
        unread > 0 -> "$summary\nApri sul telefono"
        else -> summary
      })
    } else {
      item {
        Text("Rispondi sul telefono", Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
          style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      }
      items(titles) { title ->
        SchoolRow {
          Text(title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
      }
    }
    item { ListEnd() }
  }
}
