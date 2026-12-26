package dev.antigravity.classevivaexpressive.feature.widgets

/** Che cosa disegna una riga: decide icona e tono nel renderer. */
internal enum class WidgetRowKind {
  LESSON_NOW,
  LESSON_NEXT,
  HOMEWORK,
  ASSESSMENT,
  EVENT,
  GRADE,
  COMMUNICATION,
  ABSENCE,
}

/**
 * Una riga del widget, qualunque cosa racconti. [foldedTitle] e' la stessa riga su una sola linea,
 * per la cella `stacked` troppo bassa per titolo e valore impilati ([WidgetLayout.compactStackedRow]).
 */
internal data class WidgetRowItem(
  val id: String,
  val kind: WidgetRowKind,
  val title: String,
  val subtitle: String?,
  val trailing: String?,
  val foldedTitle: String,
  val deepLink: String,
)

/**
 * La frase del widget vuoto. Nel formato [compact] la riga «Aggiornato …» sotto il titolo non c'è, quindi i dati fermi da
 * oltre un giorno li dice il messaggio stesso.
 */
internal fun SchoolWidgetModel.emptyMessageFor(compact: Boolean): String =
  if (showsStaleMessage(compact)) "Dati non aggiornati" else emptyMessage

internal fun SchoolWidgetModel.showsStaleMessage(compact: Boolean): Boolean = compact && emptyButStale

/**
 * Distribuisce lezione, impegni e segnali (voti nuovi, circolari, assenze) sul budget concesso da
 * [WidgetLayout]: una lista per colonna, ognuna di al piu' [rowLimit] righe.
 *
 * - Una sola riga (la cella piu' piccola): la lezione **in corso** ha la precedenza, con il numero
 *   di novita' a destra; poi il primo impegno; poi il primo segnale — o il riepilogo «2 voti nuovi ·
 *   1 circolare» se i segnali sono di piu' tipi —; per ultima la prossima lezione. Cosi' un widget
 *   senza impegni ma con un voto nuovo non dice mai «Nessun impegno».
 * - Due colonne con impegni e segnali: impegni a sinistra (sotto la lezione), segnali a destra.
 * - Altrimenti una lista sola: la lezione, gli impegni e — se c'e' posto, o se manca il piede coi
 *   contatori — almeno un segnale, l'ultimo posto riassumendo quelli che non entrano.
 */
internal fun planWidgetRows(
  model: SchoolWidgetModel,
  rowLimit: Int,
  columns: Int,
  hasFooter: Boolean,
): List<List<WidgetRowItem>> {
  if (model.status != WidgetStatus.CONTENT) return emptyList()
  val perColumn = rowLimit.coerceAtLeast(1)
  val budget = perColumn * columns.coerceAtLeast(1)
  val lesson = model.currentLessonLine
  val upcoming = model.upcoming.map { it.toRow() }
  val signals = model.signals

  if (budget == 1) {
    val row = when {
      lesson?.isCurrent == true -> lesson.toRow(badge = noveltyBadge(signals))
      upcoming.isNotEmpty() -> upcoming.first()
      signals.isNotEmpty() -> fitSignals(signals, 1).first()
      lesson != null -> lesson.toRow()
      else -> null
    }
    return listOfNotNull(row).let { if (it.isEmpty()) emptyList() else listOf(it) }
  }

  val lessonRows = listOfNotNull(lesson?.toRow())
  if (columns >= 2 && upcoming.isNotEmpty() && signals.isNotEmpty()) {
    val left = lessonRows + upcoming.take(perColumn - lessonRows.size)
    val right = fitSignals(signals, perColumn)
    return listOf(left, right).filter { it.isNotEmpty() }
  }

  val slots = budget - lessonRows.size
  val content = when {
    signals.isEmpty() -> upcoming.take(slots)
    upcoming.isEmpty() -> fitSignals(signals, slots)
    else -> {
      // Con il piede dei contatori i segnali sono gia' contati li': una riga la prendono solo
      // da tre posti in su. Senza piede sono l'unico modo di vederli, quindi bastano due posti.
      val reserve = if (slots >= (if (hasFooter) 3 else 2)) 1 else 0
      val upcomingTake = minOf(upcoming.size, slots - reserve)
      upcoming.take(upcomingTake) + fitSignals(signals, slots - upcomingTake)
    }
  }
  return (lessonRows + content).chunked(perColumn)
}

/**
 * Al massimo [slots] righe di segnali. Quelli che non entrano non spariscono: l'ultima riga li
 * riassume («Altro: 3 voti nuovi · 1 circolare»), o diventa «+N» se sono tutti dello stesso tipo.
 */
internal fun fitSignals(signals: List<WidgetSignalItem>, slots: Int): List<WidgetRowItem> {
  if (slots <= 0 || signals.isEmpty()) return emptyList()
  if (signals.size <= slots) return signals.map { it.toRow() }
  if (slots == 1) {
    return if (signals.map { it.kind }.distinct().size == 1) {
      val first = signals.first()
      val more = "+${signals.size - 1}"
      listOf(
        WidgetRowItem(
          id = first.id,
          kind = first.kind.rowKind,
          title = first.headline,
          subtitle = first.subtitle.takeIf(String::isNotBlank),
          trailing = more,
          foldedTitle = "${first.headline} · $more",
          deepLink = first.kind.listDeepLink,
        ),
      )
    } else {
      listOf(summaryRow(signals, prefix = ""))
    }
  }
  return signals.take(slots - 1).map { it.toRow() } + summaryRow(signals.drop(slots - 1), prefix = "Altro: ")
}

/** «2 voti nuovi · 1 circolare · 1 giustificazione»: quanti segnali ci sono, per tipo, in ordine di priorita'. */
internal fun signalSummary(signals: List<WidgetSignalItem>): String {
  val grades = signals.count { it.kind == WidgetSignalKind.GRADE }
  val communications = signals.count { it.kind == WidgetSignalKind.COMMUNICATION }
  val absences = signals.filter { it.kind == WidgetSignalKind.ABSENCE }.sumOf { it.count }
  return buildList {
    if (grades > 0) add(if (grades == 1) "1 voto nuovo" else "$grades voti nuovi")
    if (communications > 0) add(if (communications == 1) "1 circolare" else "$communications circolari")
    if (absences > 0) add(if (absences == 1) "1 giustificazione" else "$absences giustificazioni")
  }.joinToString(" · ")
}

private fun summaryRow(signals: List<WidgetSignalItem>, prefix: String): WidgetRowItem {
  val first = signals.first()
  val kinds = signals.map { it.kind }.distinct()
  val title = prefix + signalSummary(signals)
  return WidgetRowItem(
    id = "summary-${first.id}",
    kind = first.kind.rowKind,
    title = title,
    subtitle = null,
    trailing = null,
    foldedTitle = title,
    deepLink = if (kinds.size == 1) first.kind.listDeepLink else WidgetDeepLinks.home(),
  )
}

/** Accanto alla lezione in corso, nella cella da una riga: quante novita' aspettano. */
private fun noveltyBadge(signals: List<WidgetSignalItem>): String? {
  if (signals.isEmpty()) return null
  val kinds = signals.map { it.kind }.distinct()
  val count = signals.sumOf { it.count }
  if (kinds.size > 1) return "$count novità"
  return when (kinds.single()) {
    WidgetSignalKind.GRADE -> if (count == 1) "1 voto" else "$count voti"
    WidgetSignalKind.COMMUNICATION -> if (count == 1) "1 circolare" else "$count circolari"
    // «3 giustificazioni» coprirebbe la lezione, e «3 da fare» sembrerebbero compiti.
    WidgetSignalKind.ABSENCE -> "$count novità"
  }
}

internal fun WidgetUpcomingItem.toRow(): WidgetRowItem = WidgetRowItem(
  id = id,
  kind = when (type) {
    WidgetUpcomingType.HOMEWORK -> WidgetRowKind.HOMEWORK
    WidgetUpcomingType.ASSESSMENT -> WidgetRowKind.ASSESSMENT
    WidgetUpcomingType.EVENT -> WidgetRowKind.EVENT
  },
  title = title,
  subtitle = subtitle.takeIf(String::isNotBlank),
  trailing = dateLabel.takeIf(String::isNotBlank),
  foldedTitle = if (dateLabel.isNotBlank()) "$dateLabel · $title" else title,
  deepLink = deepLink,
)

internal fun WidgetSignalItem.toRow(): WidgetRowItem = WidgetRowItem(
  id = id,
  kind = kind.rowKind,
  title = title,
  subtitle = subtitle.takeIf(String::isNotBlank),
  trailing = trailing.takeIf(String::isNotBlank),
  foldedTitle = headline,
  deepLink = deepLink,
)

internal fun WidgetLessonLine.toRow(badge: String? = null): WidgetRowItem = WidgetRowItem(
  id = if (isCurrent) "lesson-now" else "lesson-next",
  kind = if (isCurrent) WidgetRowKind.LESSON_NOW else WidgetRowKind.LESSON_NEXT,
  // Con il numero di novita' a destra l'orario resta nel titolo, per intero.
  title = if (badge != null) text else label,
  subtitle = subtitle.takeIf(String::isNotBlank),
  trailing = badge ?: timeLabel,
  foldedTitle = if (badge != null) "$badge · $text" else text,
  deepLink = deepLink,
)

private val WidgetSignalKind.rowKind: WidgetRowKind
  get() = when (this) {
    WidgetSignalKind.GRADE -> WidgetRowKind.GRADE
    WidgetSignalKind.COMMUNICATION -> WidgetRowKind.COMMUNICATION
    WidgetSignalKind.ABSENCE -> WidgetRowKind.ABSENCE
  }

private val WidgetSignalKind.listDeepLink: String
  get() = when (this) {
    WidgetSignalKind.GRADE -> WidgetDeepLinks.grades()
    WidgetSignalKind.COMMUNICATION -> WidgetDeepLinks.communications()
    WidgetSignalKind.ABSENCE -> WidgetDeepLinks.absences()
  }
