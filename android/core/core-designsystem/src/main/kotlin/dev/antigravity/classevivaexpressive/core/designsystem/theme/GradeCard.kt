package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.FluidVividCard
import dev.antigravity.fluidengine.ui.fluid.FluidVividColors

/**
 * Un voto come superficie intera del proprio colore.
 *
 * E' il posto dove la regola "il tono sta sulla piastrella, mai sullo sfondo" NON si applica: un
 * voto non e' una riga in un gruppo, e' un fatto che sta da solo, e il suo colore e' l'informazione
 * principale che porta. La fascia viene da [gradeBand].
 *
 * **La card non si muove, e non deve.** C'e' stato un momento in cui la fascia piu' alta aveva una
 * banda di luce che la attraversava: su una superficie di questa taglia non si leggeva come pregio,
 * si leggeva come un difetto di disegno. Il voto si distingue per il colore che ha, non per quanto
 * si agita. Se torna la tentazione, l'effetto esiste ancora nell'engine (`FluidVividEffect`) e la
 * risposta e' comunque no.
 *
 * **Tre livelli di testo e non cinque.** La versione precedente impilava data, materia, tipo e
 * giudizio in quattro corpi quasi uguali a opacita' quasi uguali: una poltiglia in cui l'occhio non
 * sapeva dove posarsi. Ora c'e' il numero, cosa riguarda, e una riga sola che lo colloca nel tempo.
 *
 * La stessa card serve a un voto e alla media di una materia: sono la stessa cosa — un numero, cosa
 * riguarda, e da dove viene — e meritano la stessa forma.
 *
 * Un valore non numerico non ha una fascia e resta su una superficie neutra: colorare "N.C." di
 * verde o di rosso direbbe una cosa che il registro non ha detto.
 *
 * [progress] e [progressLabel] (opzionali, Wave 2-B) disegnano sotto il titolo una barra sottile
 * verso un obiettivo e una riga sola che dice quanto manca («→ serve 7,8», «Obiettivo raggiunto ✓»):
 * al posto della catena «target 7,5 / 7,0 / 8,0 / Serve almeno 7,8» che diceva l'obiettivo due volte.
 */
@Composable
fun GradeCard(
  valueLabel: String,
  numericValue: Double?,
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  meta: String? = null,
  unseen: Boolean = false,
  edited: Boolean = false,
  onClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  progress: Float? = null,
  progressLabel: String? = null,
) {
  val band = gradeBand(numericValue)
  val colors = if (band != null) {
    gradeVividColors(band)
  } else {
    FluidVividColors(
      start = MaterialTheme.colorScheme.surfaceContainerHigh,
      end = MaterialTheme.colorScheme.surfaceContainerHigh,
      content = MaterialTheme.colorScheme.onSurface,
    )
  }

  FluidVividCard(
    colors = colors,
    modifier = modifier,
    onClick = onClick,
    contextActions = contextActions,
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title.asReadableSubject(),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(3.dp))
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = LocalContentColor.current.copy(alpha = GradeCardSubtitleAlpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        // Il numero non va mai a capo e non cede larghezza: la colonna del titolo ha il peso e si
        // stringe lei. Un «7½» spezzato su due righe non e' piu' un voto.
        Text(
          text = valueLabel,
          style = FluidTextStyles.largeNumeric,
          maxLines = 1,
          softWrap = false,
        )
        GradeCardFlag(unseen = unseen, edited = edited)
      }
    }
    if (progress != null) {
      Spacer(modifier = Modifier.height(12.dp))
      GoalProgress(progress = progress, label = progressLabel)
    }
    if (!meta.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = meta,
        style = MaterialTheme.typography.bodySmall,
        color = LocalContentColor.current.copy(alpha = GradeCardMetaAlpha),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Il segnale di stato del voto: un pallino e una parola in tondo, nella capsula on-color di ogni
 * superficie satura. Era «NUOVO» / «MODIFICATO» in maiuscoletto spaziato: accanto al numero grande
 * pesava quanto lui, e «MODIFICATO» rubava al titolo un terzo della riga.
 */
@Composable
private fun GradeCardFlag(unseen: Boolean, edited: Boolean) {
  val label = when {
    unseen -> "Nuovo"
    edited -> "Modificato"
    else -> return
  }
  val content = LocalContentColor.current
  Row(
    modifier = Modifier
      .clip(CircleShape)
      .background(content.copy(alpha = 0.18f))
      .padding(horizontal = 8.dp, vertical = 2.dp),
    horizontalArrangement = Arrangement.spacedBy(5.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(6.dp)
        .clip(CircleShape)
        .background(if (unseen) content else content.copy(alpha = 0.55f)),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.SemiBold,
      color = content,
      maxLines = 1,
      softWrap = false,
    )
  }
}

/**
 * La barra verso l'obiettivo, nel colore del contenuto della card: sulla superficie della fascia il
 * contrasto e' quello del testo, in chiaro come in scuro. La pista e' lo stesso colore piu' tenue.
 */
@Composable
private fun GoalProgress(progress: Float, label: String?) {
  val content = LocalContentColor.current
  val fraction = progress.coerceIn(0f, 1f)
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .semantics(mergeDescendants = true) {
        if (label != null) contentDescription = label
      },
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .weight(1f)
        .height(4.dp)
        .clip(CircleShape)
        .background(content.copy(alpha = 0.24f)),
    ) {
      if (fraction > 0f) {
        Box(
          modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(fraction)
            .clip(CircleShape)
            .background(content),
        )
      }
    }
    if (!label.isNullOrBlank()) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 200.dp),
      )
    }
  }
}

/**
 * Il nome di una materia, smesso di urlare.
 *
 * Il registro le manda tutte in maiuscolo ("SCIENZE NATURALI (BIOLOGIA, CHIMICA, SCIENZE DELLA
 * TERRA)"), che su una card larga come questa e' una riga di lettere maiuscole lunga due righe: non
 * si legge, si decifra. La conversione avviene solo se **non c'e' una sola minuscola** in tutta la
 * stringa, cosi' un nome gia' scritto bene non viene toccato e nessun acronimo isolato viene
 * rovinato per sbaglio.
 */
fun String.asReadableSubject(): String {
  if (isBlank()) return this
  if (any { it.isLowerCase() }) return this
  val lowered = lowercase()
  val firstLetter = lowered.indexOfFirst { it.isLetter() }
  if (firstLetter < 0) return lowered
  return lowered.substring(0, firstLetter) +
    lowered[firstLetter].uppercaseChar() +
    lowered.substring(firstLetter + 1)
}

/**
 * Opacita' del testo secondario e dei metadati su superficie satura: scelte per tenere >= 4.5:1
 * WCAG AA su entrambi i capi di tutte e cinque le fasce (chiaro e scuro).
 */
internal const val GradeCardSubtitleAlpha: Float = 0.90f
internal const val GradeCardMetaAlpha: Float = 0.86f
