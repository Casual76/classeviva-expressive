package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupSeparator
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronLeft
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

private val dayMonthFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.ITALIAN)
private val dayShortMonthFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)

/** Il nome di una settimana: [text] si legge, [spoken] lo dice TalkBack. */
@Immutable
data class WeekLabel(val text: String, val spoken: String = text)

/** L'anno scolastico di un giorno, dal suo settembre. */
private fun schoolYearOf(day: LocalDate): Int = if (day.monthValue >= 9) day.year else day.year - 1

/**
 * «14 – 20 dicembre»; a cavallo di due mesi i mesi si accorciano, «30 nov – 6 dic», e TalkBack li dice per intero. Cosi'
 * tutte le settimane sono lunghe piu' o meno uguale, e i tasti accanto possono stare fermi (vedi [PeriodNavigator]).
 *
 * Fuori dall'anno scolastico di [today] c'e' anche l'anno, «17 – 23 nov ’25»: dentro, il mese basta a capirsi. A due
 * cifre, perche' per intero non stava accanto ai tasti sui telefoni comuni e li mandava a capo tutto l'anno.
 */
fun weekLabel(start: LocalDate, end: LocalDate, today: LocalDate): WeekLabel {
  // La settimana di oggi non e' mai «di un altro anno», neanche quella a cavallo fra agosto e settembre.
  val otherYear = today !in start..end && schoolYearOf(end) != schoolYearOf(today)
  val oneMonth = start.month == end.month
  fun range(month: DateTimeFormatter): String =
    "${if (oneMonth) start.dayOfMonth.toString() else start.format(month)} – ${end.format(month)}"
  val whole = range(dayMonthFormatter)
  return when {
    otherYear -> WeekLabel(
      text = "${range(dayShortMonthFormatter)} ’${"%02d".format(Locale.ROOT, end.year % 100)}",
      spoken = "$whole ${end.year}",
    )
    oneMonth -> WeekLabel(whole)
    else -> WeekLabel(text = range(dayShortMonthFormatter), spoken = whole)
  }
}

/** Le settimane piu' lunghe da scrivere: su queste si decide se data e tasti stanno in una riga. */
private val LongestWeeks = listOf(
  "20 – 26 settembre", "24 – 30 settembre", "22 – 28 novembre", "20 – 26 dicembre",
  "30 apr – 6 mag ’29", "29 apr – 5 mag ’30", "28 apr – 4 mag ’25",
)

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

/** Una larghezza letta durante la misura e usata nella stessa misura: non e' uno stato, non ricompone niente. */
private class MeasuredWidth {
  var px = 0
}

private fun Modifier.recordWidth(into: MeasuredWidth): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  into.px = placeable.width
  layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * La settimana che si guarda e i tasti per cambiarla.
 *
 * «Oggi» c'e' solo quando serve: **nasce dalle frecce** appena si lascia la settimana di oggi e ci rientra quando ci si
 * torna. Le frecce stanno ferme, perche' chi le tocca piu' volte di fila non se le deve vedere scappare da sotto il
 * dito, e il posto di «Oggi» resta libero anche quando lui non c'e': la data non va a capo.
 *
 * Con poco posto (telefono stretto, testo grande) i tasti passano sotto la data. Lo decide lo spazio, contando la
 * settimana piu' lunga da scrivere e «Oggi»: mai la settimana mostrata, altrimenti le frecce salirebbero e scenderebbero
 * passando da una all'altra.
 */
@Composable
fun PeriodNavigator(
  label: WeekLabel,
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
  // Lo stesso peso con cui il tasto di vetro scrive: in peso normale il posto tenuto libero era piu' stretto del tasto.
  val todayStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
  val measurer = rememberTextMeasurer()
  val todayWidth = remember(measurer, todayStyle, density) {
    measurer.measure(TodayLabel, todayStyle, maxLines = 1).size.width + with(density) { (TodayLabelPadding * 2).roundToPx() }
  }
  val longest = remember(measurer, labelStyle, density) {
    LongestWeeks.map { it to measurer.measure(it, labelStyle, maxLines = 1).size.width }.maxBy { it.second }
  }
  val arrows = remember { MeasuredWidth() }

  Layout(
    modifier = modifier,
    content = {
      Text(
        text = label.text,
        modifier = if (label.spoken == label.text) Modifier else Modifier.semantics { contentDescription = label.spoken },
        style = labelStyle,
        color = MaterialTheme.colorScheme.onBackground,
      )
      MorphActionRow {
        if (!isCurrent) {
          FluidGlassButton(
            text = TodayLabel,
            onClick = onToday,
            modifier = Modifier.morphId(PeriodNavigatorIds.Today),
            maxLines = 1,
          )
        }
        FluidGlassButtonGroup(modifier = Modifier.recordWidth(arrows).morphId(PeriodNavigatorIds.Arrows)) {
          FluidGlassButtonGroupItem(FluidIcons.ChevronLeft, previousLabel, onClick = onPrevious)
          FluidGlassButtonGroupSeparator()
          FluidGlassButtonGroupItem(FluidIcons.ChevronRight, nextLabel, onClick = onNext, enabled = canGoNext)
        }
      }
    },
  ) { (text, actions), constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val buttons = actions.measure(loose)
    val taken = LabelGap.roundToPx() + todayWidth + FluidMetrics.GlassSpacing.roundToPx() + arrows.px

    if (!constraints.hasBoundedWidth || longest.second + taken <= constraints.maxWidth) {
      // Sempre su una riga: se un carattere facesse una settimana piu' larga delle [LongestWeeks], lo spazio prima dei
      // tasti la regge, mentre un a capo sposterebbe le frecce.
      val date = text.measure(loose.copy(maxWidth = Constraints.Infinity))
      val width = if (constraints.hasBoundedWidth) constraints.maxWidth else date.width + taken
      val height = max(date.height, buttons.height)
      layout(width, height) {
        date.placeRelative(0, (height - date.height) / 2)
        buttons.placeRelative(width - buttons.width, (height - buttons.height) / 2)
      }
    } else {
      val width = constraints.maxWidth
      val date = text.measure(loose)
      // Col testo molto grande la settimana piu' lunga puo' andare a capo: il suo posto c'e' anche per le altre. Il
      // conto si fa un po' piu' stretti, per lo stesso motivo di sopra.
      val strict = Constraints(maxWidth = (width - LabelGap.roundToPx()).coerceAtLeast(1))
      val reserved = measurer.measure(longest.first, labelStyle, constraints = strict).size.height
      val top = max(date.height, reserved) + StackedGap.roundToPx()
      layout(width, top + buttons.height) {
        date.placeRelative(0, 0)
        buttons.placeRelative(width - buttons.width, top)
      }
    }
  }
}
