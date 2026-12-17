package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupSeparator
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronLeft
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

private val dayMonthFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.ITALIAN)
private val dayMonthYearFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALIAN)

/** «14 – 20 dicembre», «28 dicembre – 3 gennaio»; con l'anno quando non e' quello di [today]. */
fun weekRangeLabel(start: LocalDate, end: LocalDate, today: LocalDate): String {
  val last = end.format(if (end.year == today.year) dayMonthFormatter else dayMonthYearFormatter)
  return if (start.month == end.month) "${start.dayOfMonth} – $last" else "${start.format(dayMonthFormatter)} – $last"
}

/** I nomi dei due vetri di [PeriodNavigator]. */
internal object PeriodNavigatorIds {
  const val Today = "period-today"
  const val Arrows = "period-arrows"
}

private const val TodayLabel = "Oggi"

/** Il margine ai due lati della scritta di un tasto di vetro: serve solo a tenere libero il posto di «Oggi». */
private val TodayLabelPadding = 20.dp

/** Fra la data e i tasti. */
private val LabelGap = 12.dp

/** Fra la data e i tasti quando stanno uno sotto l'altra. */
private val StackedGap = 8.dp

/**
 * Il periodo che si guarda (una settimana, un mese) e i tasti per cambiarlo.
 *
 * «Oggi» c'e' solo quando serve: **nasce dalle frecce** appena si lascia il periodo di oggi e ci rientra quando ci si
 * torna. Le frecce stanno ferme in fondo alla riga, perche' chi le tocca piu' volte di fila non se le deve vedere
 * scappare da sotto il dito, e il posto di «Oggi» resta libero anche quando lui non c'e': la data non va a capo.
 *
 * Con poco posto (telefono stretto, testo grande) i tasti passano sotto la data. Lo decide la data con «Oggi» gia'
 * contato, cosi' la disposizione non cambia quando il tasto compare.
 */
@Composable
fun PeriodNavigator(
  label: String,
  previousLabel: String,
  nextLabel: String,
  isCurrent: Boolean,
  onPrevious: () -> Unit,
  onNext: () -> Unit,
  onToday: () -> Unit,
  modifier: Modifier = Modifier,
  canGoNext: Boolean = true,
) {
  val density = LocalDensity.current
  val labelStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
  val todayStyle = MaterialTheme.typography.bodyLarge
  val measurer = rememberTextMeasurer()
  val todayWidth = remember(measurer, todayStyle, density) {
    measurer.measure(TodayLabel, todayStyle, maxLines = 1).size.width + with(density) { (TodayLabelPadding * 2).roundToPx() }
  }
  val labelWidth = remember(measurer, label, labelStyle, density) {
    measurer.measure(label, labelStyle, maxLines = 1).size.width
  }

  Layout(
    modifier = modifier,
    content = {
      Text(text = label, style = labelStyle, color = MaterialTheme.colorScheme.onBackground)
      MorphActionRow {
        if (!isCurrent) {
          FluidGlassButton(
            text = TodayLabel,
            onClick = onToday,
            modifier = Modifier.morphId(PeriodNavigatorIds.Today),
            maxLines = 1,
          )
        }
        FluidGlassButtonGroup(modifier = Modifier.morphId(PeriodNavigatorIds.Arrows)) {
          FluidGlassButtonGroupItem(FluidIcons.ChevronLeft, previousLabel, onClick = onPrevious)
          FluidGlassButtonGroupSeparator()
          FluidGlassButtonGroupItem(FluidIcons.ChevronRight, nextLabel, onClick = onNext, enabled = canGoNext)
        }
      }
    },
  ) { (text, actions), constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val buttons = actions.measure(loose)
    val spacing = FluidMetrics.GlassSpacing.roundToPx()
    val reserved = if (isCurrent) buttons.width + spacing + todayWidth else buttons.width
    val gap = LabelGap.roundToPx()
    val inline = !constraints.hasBoundedWidth || labelWidth + gap + reserved <= constraints.maxWidth

    if (inline) {
      val date = text.measure(loose)
      val width = if (constraints.hasBoundedWidth) constraints.maxWidth else date.width + gap + reserved
      val height = max(date.height, buttons.height)
      layout(width, height) {
        date.placeRelative(0, (height - date.height) / 2)
        buttons.placeRelative(width - buttons.width, (height - buttons.height) / 2)
      }
    } else {
      val width = constraints.maxWidth
      val date = text.measure(loose)
      val top = date.height + StackedGap.roundToPx()
      layout(width, top + buttons.height) {
        date.placeRelative(0, 0)
        buttons.placeRelative(width - buttons.width, top)
      }
    }
  }
}
