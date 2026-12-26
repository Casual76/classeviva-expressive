package dev.antigravity.classevivaexpressive.feature.grades

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeBand
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeCard
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradePill
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PaintedChips
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeBand
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeVividColors
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.fluidengine.ui.fluid.FluidBarChart
import dev.antigravity.fluidengine.ui.fluid.FluidBarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChartEntry
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidDonutChart
import dev.antigravity.fluidengine.ui.fluid.FluidGauge
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabsSize
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPill
import dev.antigravity.fluidengine.ui.fluid.FluidLineChart
import dev.antigravity.fluidengine.ui.fluid.FluidRulerDial
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSelect
import dev.antigravity.fluidengine.ui.fluid.FluidSelectOption
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.FluidVividCard
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.Calculate
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Save
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.theme.FluidEditorialCard

// ─── Fascia riepilogo ───────────────────────────────────────────────────────

/**
 * La testa della pagina Voti, in una card sola: la media del periodo sul quadrante, e accanto una
 * riga di contesto («Anno 7,60 · 24 voti») con la pillola delle materie a rischio solo quando ce ne
 * sono. Sostituisce la fascia satura, le tre piastrelle con i loro riempitivi («tutto l'anno», «nel
 * periodo», «materie») e il grafico fisso: quattro blocchi che spingevano i voti a due terzi dello
 * schermo anche su un tablet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GradesSummaryStrip(
  periodAverage: Double?,
  heading: String,
  summaryLine: String,
  riskCount: Int,
  riskActive: Boolean,
  onRiskClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  FluidEditorialCard(modifier = modifier) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val band = gradeBand(periodAverage)
      if (periodAverage != null) {
        FluidGauge(
          value = periodAverage.toFloat().coerceIn(0f, 10f),
          range = 0f..10f,
          style = FluidGaugeStyle.Arc,
          // Il quadrante lavora in `Float`, dove 7,075 e' 7,0749998: la media si scrive da quella vera, come nel resto della pagina.
          valueText = { (if (it == periodAverage.toFloat()) periodAverage else it.toDouble()).format2() },
          minLabel = "",
          maxLabel = "",
          color = band?.let { gradeVividColors(it).start } ?: MaterialTheme.colorScheme.primary,
          size = 92.dp,
        )
      } else {
        Text(text = "--", style = FluidTextStyles.largeNumeric)
      }
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = heading,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
          itemVerticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = summaryLine,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
          )
          if (riskCount > 0) {
            RiskPill(count = riskCount, active = riskActive, onClick = onRiskClick)
          }
        }
      }
    }
  }
}

/** «1 a rischio», sul rosso della fascia insufficiente. Un tocco apre «Per materia» con le sole materie a rischio. */
@Composable
private fun RiskPill(count: Int, active: Boolean, onClick: () -> Unit) {
  val colors = gradeVividColors(GradeBand.Insufficiente)
  Text(
    text = if (active) "$count a rischio ✓" else "$count a rischio",
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.SemiBold,
    color = colors.content,
    maxLines = 1,
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(CircleShape)
      .background(colors.start)
      .clickable(role = Role.Button, onClickLabel = "Mostra le materie a rischio", onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 5.dp),
  )
}

// ─── Selettore periodo ──────────────────────────────────────────────────────

@Composable
internal fun PeriodSelector(
  periods: List<Period>,
  selectedCode: String?,
  onSelect: (String?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val ordered = remember(periods) { periods.sortedBy { it.order } }
  if (ordered.isEmpty()) return
  val selected = ordered.firstOrNull { it.code == selectedCode }
  if (ordered.size <= 3) {
    FluidGlassTabs(
      options = ordered,
      selected = selected ?: ordered.first(),
      onSelect = { onSelect(it.code) },
      modifier = modifier,
      size = FluidGlassTabsSize.Compact,
      label = { it.label.ifBlank { it.description } },
    )
  } else {
    FluidSelect(
      options = ordered.map { FluidSelectOption(it.code, it.label.ifBlank { it.description }) },
      selected = selected?.code,
      onSelect = onSelect,
      label = "Periodo",
      placeholder = "Scegli periodo",
      modifier = modifier.fillMaxWidth(),
    )
  }
}

// ─── Grafici (scheda «Andamento») ───────────────────────────────────────────

/**
 * L'andamento, un punto per giorno, con la linea del 6 come seconda serie: la soglia della
 * sufficienza si legge senza contare le tacche dell'asse.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GradeTrendChart(grades: List<Grade>, title: String = "Andamento") {
  val trend = remember(grades) { gradeTrendPoints(grades) }
  val latest = trend.lastOrNull() ?: return
  FluidEditorialCard {
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalArrangement = Arrangement.spacedBy(6.dp),
      itemVerticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = title,
        modifier = Modifier.padding(end = 12.dp),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Ultimo", style = MaterialTheme.typography.labelMedium)
        GradePill(value = latest.label, numericValue = latest.value, glass = false)
      }
    }
    FluidLineChart(
      series = listOf(
        FluidChartSeries("Voto", MaterialTheme.colorScheme.primary),
        FluidChartSeries("Sufficienza 6", gradeVividColors(GradeBand.Recuperabile).start),
      ),
      points = listOf(
        trend.map { it.value.toFloat() },
        trend.map { 6f },
      ),
      xLabels = trend.map { trendAxisLabel(it.date) },
      startAtZero = false,
      height = 168.dp,
      valueText = { formatGradeValue(it.toDouble()) },
      contentDescription = "Andamento dei voti, con la soglia del 6",
      scrubbing = true,
    )
  }
}

/** Quanti voti in ogni fascia, nei colori delle card: dice a colpo d'occhio di che colore e' l'anno. */
@Composable
internal fun GradeDistributionCard(grades: List<Grade>) {
  val distribution = remember(grades) { gradeBandDistribution(grades) }
  if (distribution.isEmpty()) return
  val entries = distribution.map { band ->
    FluidChartEntry(label = band.label, value = band.count.toFloat(), color = gradeVividColors(band.band).start)
  }
  val total = distribution.sumOf { it.count }
  FluidEditorialCard {
    Text("Voti per fascia", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    FluidDonutChart(
      entries = entries,
      centerValue = total.toString(),
      centerLabel = if (total == 1) "voto" else "voti",
      valueText = { slice -> slice.value.toInt().toString() },
      contentDescription = "Distribuzione dei voti per fascia",
    )
  }
}

/**
 * Le medie per materia, a barre orizzontali, coi nomi leggibili e accorciati. Un tocco su una barra
 * apre il dettaglio di quella materia. Il margine in fondo e a destra tiene la scala fuori dalla
 * Perla, che sta nell'angolo in basso a destra e copriva le ultime etichette.
 */
@Composable
internal fun SubjectAveragesChart(subjects: List<SubjectRow>, onSubjectClick: (String) -> Unit) {
  val rows = remember(subjects) { subjects.filter { it.average != null && it.average in 0.0..10.0 } }
  if (rows.isEmpty()) return
  val groups = remember(rows) {
    rows.map { row -> FluidBarGroup(shortSubjectName(row.subject), listOf(row.average!!.toFloat())) }
  }
  if (groups.all { it.values.single() == 0f }) return
  FluidEditorialCard(modifier = Modifier.padding(end = 12.dp, bottom = 12.dp)) {
    Text("Medie per materia", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Text(
      "Tocca una materia per aprirla",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val texts = remember(rows) { averageTexts(rows) }
    val writtenAs: (Float) -> String = remember(texts) { { texts[it] ?: it.toDouble().format1() } }
    // Per TalkBack il grafico dell'engine è una voce sola, con «Valore successivo» e «precedente»: qui la scelta resta
    // sempre vuota, quindi darebbero solo la prima e l'ultima materia. Al suo posto una voce che tiene a mente una
    // materia: le azioni la cambiano, il doppio tocco la apre. Non segna niente sul grafico.
    var heard by rememberSaveable { mutableIntStateOf(0) }
    val current = heard.coerceIn(rows.indices)
    val name = rows[current].subject.asReadableSubject()
    Box(
      modifier = Modifier.padding(end = 16.dp, bottom = 8.dp).clearAndSetSemantics {
        contentDescription = "Medie per materia"
        stateDescription = "$name, media ${rows[current].average!!.format1()}, ${current + 1} di ${rows.size}"
        role = Role.Button
        onClick(label = "Aprire $name") { onSubjectClick(rows[current].subject); true }
        customActions = buildList {
          if (current > 0) add(CustomAccessibilityAction("Materia precedente") { heard = current - 1; true })
          if (current < rows.lastIndex) add(CustomAccessibilityAction("Materia successiva") { heard = current + 1; true })
        }
      },
    ) {
      FluidBarChart(
        groups = groups,
        series = listOf(FluidChartSeries("Media", MaterialTheme.colorScheme.primary)),
        horizontal = true,
        maxValue = 10f,
        valueText = writtenAs,
        // Controllato e sempre vuoto: ogni tocco arriva qui come un indice e apre la materia, senza
        // lasciare una barra accesa dietro il pannello che si apre.
        selectedIndex = null,
        onSelectedChange = { index -> index?.let { rows.getOrNull(it) }?.let { onSubjectClick(it.subject) } },
        scrubbing = false,
      )
    }
  }
}

/** Le medie come le scrive il resto dell'app. Il grafico lavora in `Float`, dove 7,45 è 7,4499998: da lì uscirebbe 7,4. */
internal fun averageTexts(rows: List<SubjectRow>): Map<Float, String> =
  rows.mapNotNull { it.average }.associate { it.toFloat() to it.format1() }

// ─── Dettaglio materia ──────────────────────────────────────────────────────

/**
 * Il dettaglio di una materia: media, medie per categoria (solo quelle che hanno voti), obiettivo,
 * simulatore e i voti. Un `Column` e non una lista pigra: lo ospitano sia il pannello modale (dentro
 * la sua lista) sia il pannello destro del tablet, che sta dentro la lista della pagina.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SubjectDetailBody(
  subject: String,
  grades: List<Grade>,
  goal: SubjectGoalHint?,
  onOpenGrade: (String) -> Unit,
  onSetGoal: () -> Unit,
  modifier: Modifier = Modifier,
  simulatorInitiallyOpen: Boolean = false,
  onClose: (() -> Unit)? = null,
  gradeDateLabel: (String) -> String = { it },
) {
  val numeric = remember(grades) { grades.filter { it.numericValue != null } }
  val categories = remember(grades) { subjectCategoryAverages(grades) }
  val subjectAverage = remember(grades) { calculateSubjectAverage(grades) }

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Il nome leggibile, non in maiuscolo: con «SCIENZE NATURALI (BIOLOGIA, CHIMICA E SCIENZE DELLA
      // TERRA)» il titolo era due righe di lettere urlate.
      Text(
        text = subject.asReadableSubject(),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.weight(1f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (onClose != null) {
        IconButton(onClick = onClose) {
          FluidIcon(FluidIcons.Close, contentDescription = "Chiudi il dettaglio")
        }
      }
    }

    // La media sul colore della sua fascia, con le medie per categoria come capsule dentro la card:
    // il verdetto e le sue ragioni nello stesso posto.
    val averageBand = gradeBand(subjectAverage)
    if (subjectAverage != null && averageBand != null) {
      FluidVividCard(colors = gradeVividColors(averageBand)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Media della materia",
            // Il numero prende il suo posto per primo: col testo grande la scritta lo spingeva fuori dalla card.
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = LocalContentColor.current.copy(alpha = 0.86f),
          )
          Text(text = subjectAverage.format2(), style = FluidTextStyles.largeNumeric, maxLines = 1, softWrap = false)
        }
        if (categories.isNotEmpty()) {
          Spacer(Modifier.height(10.dp))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            categories.forEach { category -> CategoryCapsule(category) }
          }
        }
      }
    }

    GoalRow(goal = goal, onSetGoal = onSetGoal)

    if (numeric.isNotEmpty()) {
      GradeSimulator(
        subject = subject,
        grades = numeric,
        target = goal?.takeUnless { it.annualInPeriod }?.target,
        initiallyOpen = simulatorInitiallyOpen,
      )
    }

    if (gradeTrendPoints(grades).size >= 2) {
      GradeTrendChart(grades, title = "Andamento della materia")
    }

    FluidSectionHeader(if (grades.size == 1) "Il voto" else "Tutti i voti")
    grades.sortedByDescending { it.date }.forEach { grade ->
      val longDescription = grade.description?.trim()?.takeIf { it.length > 60 }
      GradeCard(
        valueLabel = grade.valueLabel,
        numericValue = grade.numericValue,
        // Tipo e argomento, non la materia: dentro la scheda di Matematica ripetere «Matematica» su
        // ogni voto era rumore.
        title = gradeTitleWithinSubject(grade),
        subtitle = gradeDateLabel(grade.date),
        meta = listOfNotNull(longDescription, grade.notes?.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { null },
        onClick = { onOpenGrade(grade.id) },
      )
    }
  }
}

/** «Scritto 7,0» in una capsula on-color, dentro la card satura della media. */
@Composable
private fun CategoryCapsule(category: CategoryAverage) {
  val content = LocalContentColor.current
  Text(
    text = "${category.label} ${category.average.format1()}",
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.SemiBold,
    color = content,
    maxLines = 1,
    modifier = Modifier
      .clip(CircleShape)
      .background(content.copy(alpha = 0.16f))
      .padding(horizontal = 12.dp, vertical = 5.dp),
  )
}

/**
 * L'obiettivo come una cosa che si legge e si tocca: «Obiettivo 7,5» col suo stato, o «Imposta
 * obiettivo». Era un ingranaggio senza parole in cima alla scheda, che nessuno associava a un voto.
 *
 * Senza obiettivo e' un tasto pieno come «Simula voto» subito sotto: il chip di vetro nel foglio restava vuoto
 * ([PaintedChips]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalRow(goal: SubjectGoalHint?, onSetGoal: () -> Unit) {
  if (goal == null) {
    FluidButton(
      text = "Imposta obiettivo",
      onClick = onSetGoal,
      style = FluidButtonStyle.Tinted,
      fillWidth = true,
      leading = { FluidIcon(FluidIcons.Star, contentDescription = null) },
    )
    return
  }
  // Il numero sta in fondo alla frase: se non c'e' posto accanto va sotto, tagliata non direbbe niente.
  FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
  ) {
    PaintedChips {
      FluidChip(
        label = "Obiettivo ${goal.target.formatTarget()}",
        selected = true,
        onClick = onSetGoal,
        leading = { FluidIcon(FluidIcons.Star, contentDescription = null, size = 16.dp) },
      )
    }
    Text(
      text = goal.label,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

// ─── Simulatore «E se…» ─────────────────────────────────────────────────────

/**
 * Il simulatore: la ghiera sceglie un voto (da 1 a 10, a quarti), la pillola il peso, «Aggiungi voto»
 * lo mette da parte per sceglierne un altro. La media si ricalcola **mentre la ghiera gira**: conta i
 * voti messi da parte piu' quello sotto l'indice. I voti messi da parte sono capsule: un tocco li toglie.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GradeSimulator(
  subject: String,
  grades: List<Grade>,
  target: Double?,
  initiallyOpen: Boolean,
) {
  var open by rememberSaveable(subject) { mutableStateOf(initiallyOpen) }
  var pending by rememberSaveable(subject) { mutableStateOf(7f) }
  var halfWeight by rememberSaveable(subject) { mutableStateOf(false) }
  var queued by remember(subject) { mutableStateOf(emptyList<HypotheticalGrade>()) }

  if (!open) {
    FluidButton(
      text = "Simula voto",
      onClick = { open = true },
      style = FluidButtonStyle.Tinted,
      fillWidth = true,
      leading = { FluidIcon(FluidIcons.Calculate, contentDescription = null) },
    )
    return
  }

  val weight = if (halfWeight) 0.5 else 1.0
  val current = HypotheticalGrade(pending.toDouble(), weight)
  val outcome = simulateSubject(grades, queued + current, target)

  FluidEditorialCard {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text("E se prendessi…", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
          text = if (queued.isEmpty()) "Gira la ghiera" else "Con ${queued.size + 1} voti ipotetici",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      outcome.simulated?.let { simulated ->
        Column(horizontalAlignment = Alignment.End) {
          Text(simulated.format2(), style = FluidTextStyles.largeNumeric, maxLines = 1, softWrap = false)
          outcome.delta?.let { DeltaCapsule(it) }
        }
      }
    }

    FluidRulerDial(
      value = pending,
      onValueChange = { pending = it },
      valueRange = 1f..10f,
      step = 0.25f,
      majorEvery = 4,
      neutralValue = 6f,
      valueText = { formatGradeValue(it.toDouble()) },
      contentDescription = "Voto ipotetico",
      modifier = Modifier.fillMaxWidth(),
    )

    // Uno sotto l'altro: in fila, nella finestra di un telefono, al tasto restava lo spazio di una lettera.
    FluidGlassTabs(
      options = listOf(false, true),
      selected = halfWeight,
      onSelect = { halfWeight = it },
      size = FluidGlassTabsSize.Compact,
      label = { half -> if (half) "Peso 50%" else "Peso 100%" },
    )
    FluidButton(
      text = "Aggiungi voto",
      onClick = { queued = queued + current },
      style = FluidButtonStyle.Tinted,
      fillWidth = true,
      leading = { FluidIcon(FluidIcons.Add, contentDescription = null) },
    )

    if (queued.isNotEmpty()) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
      ) {
        queued.forEachIndexed { index, hypothetical ->
          PaintedChips {
            FluidChip(
              label = hypothetical.label,
              selected = true,
              onClick = { queued = queued.filterIndexed { i, _ -> i != index } },
              leading = { FluidIcon(FluidIcons.Close, contentDescription = "Togli", size = 14.dp) },
            )
          }
        }
        FluidButton(text = "Azzera", onClick = { queued = emptyList() }, style = FluidButtonStyle.Plain)
      }
    }

    outcome.targetLabel?.let { label ->
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = if (outcome.targetReached == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** «+0,18» sul verde della sufficienza, «-0,12» sul rosso: i colori delle card, con il loro contrasto. */
@Composable
private fun DeltaCapsule(delta: Double) {
  val band = when {
    delta >= 0.005 -> GradeBand.Sufficiente
    delta <= -0.005 -> GradeBand.Insufficiente
    else -> null
  }
  val background = band?.let { gradeVividColors(it).start } ?: MaterialTheme.colorScheme.surfaceContainerHighest
  val content = band?.let { gradeVividColors(it).content } ?: MaterialTheme.colorScheme.onSurface
  Text(
    text = formatSignedDelta(delta),
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.SemiBold,
    color = content,
    maxLines = 1,
    modifier = Modifier
      .clip(CircleShape)
      .background(background)
      .padding(horizontal = 10.dp, vertical = 3.dp),
  )
}

// ─── Obiettivo ──────────────────────────────────────────────────────────────

/**
 * L'obiettivo di una materia, sulla ghiera (da 4 a 10, a quarti) invece che in un campo di testo:
 * mentre gira dice subito «Serve un 8,2». Il campo di testo chiedeva di scrivere un decimale con la
 * tastiera e di indovinare la virgola.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GoalContent(
  subject: String,
  grades: List<Grade>,
  initialValue: Double,
  hasGoal: Boolean,
  periodLabel: String,
  actionState: FluidActionState,
  onEdit: () -> Unit,
  onDismiss: () -> Unit,
  onClear: () -> Unit,
  onSave: (Double) -> Unit,
  onNewPeriodGoal: (() -> Unit)? = null,
) {
  var value by rememberSaveable(subject, initialValue, periodLabel) {
    mutableStateOf(initialValue.toFloat().coerceIn(4f, 10f))
  }
  val working = actionState is FluidActionState.Working || actionState == FluidActionState.Succeeded
  val error = if (actionState == FluidActionState.Failed) "Impossibile salvare l'obiettivo." else null
  val numeric = remember(grades) { grades.filter { it.numericValue != null } }
  val needed = goalNeededLabel(numeric, value.toDouble())

  Column(
    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp).padding(bottom = 32.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(text = "Obiettivo", style = MaterialTheme.typography.titleLarge)
      Text(
        text = "${subject.asReadableSubject()} · $periodLabel",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
    FluidRulerDial(
      value = value,
      onValueChange = {
        value = it
        onEdit()
      },
      valueRange = 4f..10f,
      step = 0.25f,
      majorEvery = 4,
      neutralValue = 6f,
      enabled = !working,
      valueText = { formatGradeValue(it.toDouble()) },
      contentDescription = "Media obiettivo",
      modifier = Modifier.fillMaxWidth(),
    )
    Text(
      text = needed ?: "Nessun voto che fa media: l'obiettivo vale dal primo.",
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
    )
    if (onNewPeriodGoal != null) {
      FluidButton(text = "Crea obiettivo per il periodo", onClick = onNewPeriodGoal, style = FluidButtonStyle.Plain, enabled = !working)
    }
    FluidInputErrorPill(message = error, trigger = if (error != null) 1 else 0)
    // «Salva» da solo, come nell'orario: in fila con gli altri due, su un telefono, si scriveva una sillaba per riga.
    FluidDropletActionButton(
      label = "Salva",
      pendingLabel = "Salvataggio…",
      errorLabel = "Riprova",
      icon = FluidIcons.Save,
      state = actionState,
      style = FluidGlassButtonStyle.Prominent,
      enabled = actionState != FluidActionState.Succeeded,
      modifier = Modifier.fillMaxWidth(),
      onClick = { onSave(value.toDouble()) },
    )
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      itemVerticalAlignment = Alignment.CenterVertically,
    ) {
      if (hasGoal) {
        FluidButton(text = "Rimuovi", onClick = onClear, style = FluidButtonStyle.Plain, enabled = !working)
      }
      FluidButton(text = "Annulla", onClick = onDismiss, style = FluidButtonStyle.Plain, enabled = !working)
    }
  }
}
