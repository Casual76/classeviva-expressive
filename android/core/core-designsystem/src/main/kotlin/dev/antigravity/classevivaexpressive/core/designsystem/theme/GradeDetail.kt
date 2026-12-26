package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.domain.change.changeTimeline
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles

/**
 * Il dettaglio di un voto, come contenuto di un pop-up.
 *
 * Vive nel design system e non in una schermata perche' lo aprono in due: la lista dei voti e la
 * home. Erano due strade diverse per la stessa cosa — e una delle due era una schermata intera, che
 * per un voto e' un viaggio sproporzionato: si va, si guarda un numero, si torna indietro.
 *
 * Prende il modello di dominio invece di dodici parametri sciolti: questo modulo sa gia' cos'e' un
 * voto (lo sanno [GradeCard], [GradePill] e [gradeBand]), e spacchettarlo al call site sarebbe solo
 * un modo di far scrivere la stessa riga a due schermate.
 */
/** Il colore con cui tingere la finestra che mostra questo voto, o niente se non ne ha uno. */
@Composable
fun gradePaneTint(grade: Grade): Color? =
  gradeBand(grade.numericValue)?.let { gradeVividColors(it).start }

@Composable
fun GradeDetailContent(
  grade: Grade,
  modifier: Modifier = Modifier,
  dateLabel: String = gradeDateLabel(grade.date),
  historyDateLabel: (Long) -> String = ::gradeDateTimeLabel,
  /** Vero nel pop-up, che e' tinto del colore del voto; falso su una pagina normale. */
  onTint: Boolean = true,
  /** Il peso come lo dice il registro («Peso 100%», «Non fa media»); null se non c'e'. */
  weightLabel: String? = null,
  /** Il periodo del voto («Secondo periodo»); null se non c'e'. */
  periodLabel: String? = null,
  /** Di quanto il voto ha spostato la media della materia («Ha alzato la media di +0,12»); null se non si sa. */
  impactLabel: String? = null,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp, vertical = 20.dp)
      .padding(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Nessuna card qui dentro: il pannello **e'** il voto, tinto del suo colore da chi lo apre
    // (vedi `paneTint`). Rimetterci una superficie satura significherebbe una card dentro una card.
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = grade.subject.asReadableSubject(),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = listOfNotNull(grade.type.ifBlank { null }, dateLabel).joinToString(" · "),
          style = MaterialTheme.typography.bodyMedium,
          color = LocalContentColor.current.copy(alpha = 0.82f),
        )
      }
      Text(text = grade.valueLabel, style = FluidTextStyles.largeNumeric, maxLines = 1, softWrap = false)
    }
    GradeFacts(weightLabel = weightLabel, periodLabel = periodLabel, impactLabel = impactLabel)
    val judgement = listOfNotNull(grade.description, grade.notes, grade.teacher)
      .filter { it.isNotBlank() }
      .joinToString(" · ")
    if (judgement.isNotBlank()) {
      Text(
        text = judgement,
        style = MaterialTheme.typography.bodyMedium,
        color = LocalContentColor.current.copy(alpha = 0.78f),
      )
    }

    // Aperta, e subito sotto il giudizio: chi apre un voto segnato come modificato vuole sapere
    // cosa e' cambiato, e un tasto da premere per scoprirlo era un passaggio in piu' per la sola
    // domanda che lo aveva portato qui.
    val timeline = remember(grade) { grade.changeTimeline() }
    ChangeTimeline(entries = timeline, onTint = onTint, detectedAtLabel = historyDateLabel)

    // Niente frase di ripiego quando il registro non ha un giudizio: «Il registro non ha aggiunto un
    // giudizio a questa valutazione» era una riga intera per dire che non c'era niente da dire.
  }
}

/**
 * I fatti di contorno di un voto, in capsule: peso e periodo, e sotto, piu' in evidenza, di quanto ha
 * spostato la media. Sono la risposta alla domanda «quanto conta questo voto?», che il numero da solo
 * non da'.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GradeFacts(weightLabel: String?, periodLabel: String?, impactLabel: String?) {
  val chips = listOfNotNull(weightLabel, periodLabel).filter { it.isNotBlank() }
  if (chips.isEmpty() && impactLabel.isNullOrBlank()) return
  val content = LocalContentColor.current
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (chips.isNotEmpty()) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        chips.forEach { chip ->
          Text(
            text = chip,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = content,
            maxLines = 1,
            modifier = Modifier
              .clip(CircleShape)
              .background(content.copy(alpha = 0.14f))
              .padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }
    }
    if (!impactLabel.isNullOrBlank()) {
      Text(
        text = impactLabel,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = content,
      )
    }
  }
}
