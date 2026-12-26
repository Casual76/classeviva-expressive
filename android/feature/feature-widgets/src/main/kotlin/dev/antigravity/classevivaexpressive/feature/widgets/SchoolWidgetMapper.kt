package dev.antigravity.classevivaexpressive.feature.widgets

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.RegistroFeature
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.toJustifyLabel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class WidgetStatus {
  CONTENT,
  LOGGED_OUT,
  EMPTY,
}

enum class WidgetUpcomingType {
  HOMEWORK,
  ASSESSMENT,
  EVENT,
}

data class WidgetUpcomingItem(
  val id: String,
  val title: String,
  val subtitle: String,
  val dateLabel: String,
  val sortKey: String,
  val type: WidgetUpcomingType,
  val deepLink: String,
)

data class WidgetGradeItem(
  val id: String,
  val subject: String,
  val valueLabel: String,
  val dateLabel: String,
  val deepLink: String,
)

data class WidgetCommunicationItem(
  val id: String,
  val title: String,
  val sender: String,
  val dateLabel: String,
  val deepLink: String,
)

/** Cio' che c'e' di nuovo da aprire, nell'ordine in cui il widget lo propone: voti, circolari, assenze. */
enum class WidgetSignalKind {
  GRADE,
  COMMUNICATION,
  ABSENCE,
}

/**
 * Un segnale azionabile gia' pronto per una riga: [headline] e' la forma su una sola riga
 * («Matematica · 8,5», il titolo della circolare, «2 giustificazioni da fare») che il widget piu'
 * piccolo usa quando non ha posto per titolo e valore separati.
 */
data class WidgetSignalItem(
  val id: String,
  val kind: WidgetSignalKind,
  val title: String,
  val subtitle: String,
  val trailing: String,
  val headline: String,
  val deepLink: String,
  /** Quanti elementi conta il segnale: 1 per voti e circolari, il totale per le assenze. */
  val count: Int = 1,
)

/**
 * La riga «Ora / Prossima lezione». [text] e' la forma intera («Ora: Matematica · fino 10:05»),
 * [label] e [timeLabel] le sue due meta' per una riga con titolo e valore a destra. [validUntil] e'
 * l'orario in cui la riga smette di essere vera (fine della lezione in corso o inizio della
 * prossima): il widget si ridisegna li'.
 */
data class WidgetLessonLine(
  val isCurrent: Boolean,
  val text: String,
  val label: String,
  val timeLabel: String,
  val subtitle: String,
  val validUntil: LocalTime,
  val deepLink: String,
)

data class SchoolWidgetModel(
  val status: WidgetStatus,
  val header: String,
  val syncLabel: String,
  val syncWarning: Boolean,
  val refreshing: Boolean,
  val lastRefreshError: String,
  val upcoming: List<WidgetUpcomingItem>,
  val unseenGrades: List<WidgetGradeItem>,
  val unreadCommunications: List<WidgetCommunicationItem>,
  val unseenGradeCount: Int,
  val unreadCommunicationCount: Int,
  val emptyMessage: String,
  /** Vuoto, ma con dati di oltre un giorno fa: «Nessun impegno» potrebbe non essere più vero. */
  val emptyButStale: Boolean = false,
  /** Assenze da giustificare: compaiono fra i segnali, senza pillola propria nel piede. */
  val pendingJustificationCount: Int = 0,
  /** Voti nuovi, circolari non lette e assenze da giustificare in ordine di priorita'. */
  val signals: List<WidgetSignalItem> = emptyList(),
  val currentLessonLine: WidgetLessonLine? = null,
)

object SchoolWidgetMapper {
  fun map(
    snapshot: DashboardSnapshot,
    preferences: SchoolWidgetPreferences,
    hasSession: Boolean,
    today: LocalDate = LocalDate.now(),
    nowEpochMillis: Long = System.currentTimeMillis(),
    now: LocalTime = LocalTime.now(),
  ): SchoolWidgetModel {
    if (!hasSession) {
      return SchoolWidgetModel(
        status = WidgetStatus.LOGGED_OUT,
        header = "Classeviva Oggi",
        syncLabel = "Accesso richiesto",
        syncWarning = false,
        refreshing = preferences.refreshing,
        lastRefreshError = preferences.lastRefreshError,
        upcoming = emptyList(),
        unseenGrades = emptyList(),
        unreadCommunications = emptyList(),
        unseenGradeCount = 0,
        unreadCommunicationCount = 0,
        emptyMessage = "Accedi per vedere compiti, voti e comunicazioni.",
      )
    }

    val privacy = preferences.privacyMode
    val upcoming = snapshot.upcomingItems
      .asSequence()
      // Un compito gia' svolto non e' piu' una scadenza aperta: sul widget non si conta ne' si mostra.
      .filterNot { it.done }
      .mapNotNull { item -> item.toWidgetUpcomingItem(preferences, privacy, today) }
      .sortedWith(compareBy<WidgetUpcomingItem> { it.sortKey }.thenBy { it.title })
      .toList()

    val unseenGrades = if (preferences.showGrades) {
      snapshot.unseenGrades.map { grade -> grade.toWidgetGradeItem(privacy, today) }
    } else {
      emptyList()
    }
    val unreadCommunications = if (preferences.showCommunications) {
      snapshot.unreadCommunications.map { communication -> communication.toWidgetCommunicationItem(privacy, today) }
    } else {
      emptyList()
    }

    val cached = snapshot.cachedFeatures
    val known = with(preferences) {
      (!(showHomework || showAssessments || showOtherEvents) || RegistroFeature.AGENDA in cached) &&
        (!showHomework || RegistroFeature.HOMEWORKS in cached) &&
        (!showGrades || RegistroFeature.GRADES in cached) &&
        (!showCommunications || RegistroFeature.NOTICEBOARD in cached)
    }
    val lastSync = snapshot.syncStatus.lastSuccessfulSyncEpochMillis
    val stale = lastSync == null || nowEpochMillis - lastSync > StaleWarningMillis
    val syncLabel = when {
      preferences.refreshing -> "Aggiornamento..."
      snapshot.syncStatus.state == SyncState.PARTIAL -> "Aggiornamento parziale"
      snapshot.syncStatus.state == SyncState.OFFLINE -> "Offline"
      snapshot.syncStatus.state == SyncState.ERROR -> "Non aggiornato"
      lastSync != null -> "Aggiornato ${formatSyncMoment(lastSync, today)}"
      else -> "Dati non aggiornati"
    }
    val pendingJustifications = snapshot.pendingAbsenceJustificationsCount.coerceAtLeast(0)
    val signals = buildSignals(snapshot, preferences, privacy, today, pendingJustifications)
    val lessonLine = lessonLine(snapshot.todayLessons, today, now, privacy, snapshot.lessonsToConfirm)
    val hasContent = upcoming.isNotEmpty() || signals.isNotEmpty() || lessonLine != null

    return SchoolWidgetModel(
      status = if (hasContent) WidgetStatus.CONTENT else WidgetStatus.EMPTY,
      header = "Classeviva Oggi",
      syncLabel = syncLabel,
      syncWarning = stale || snapshot.syncStatus.state in setOf(SyncState.PARTIAL, SyncState.OFFLINE, SyncState.ERROR),
      refreshing = preferences.refreshing,
      lastRefreshError = preferences.lastRefreshError,
      upcoming = upcoming,
      unseenGrades = unseenGrades,
      unreadCommunications = unreadCommunications,
      unseenGradeCount = snapshot.unseenGrades.size.takeIf { preferences.showGrades } ?: 0,
      unreadCommunicationCount = snapshot.unreadCommunications.size.takeIf { preferences.showCommunications } ?: 0,
      emptyMessage = if (!known || lastSync == null) {
        "Dati non ancora disponibili."
      } else {
        "Nessun impegno o elemento da leggere nei prossimi giorni."
      },
      emptyButStale = !hasContent && known && lastSync != null && stale,
      pendingJustificationCount = pendingJustifications,
      signals = signals,
      currentLessonLine = lessonLine,
    )
  }

  /**
   * I segnali azionabili nell'ordine di priorita' del widget. Quando non ci sono impegni il primo
   * diventa la riga principale: e' il motivo per cui il widget ha qualcosa da dire.
   */
  private fun buildSignals(
    snapshot: DashboardSnapshot,
    preferences: SchoolWidgetPreferences,
    privacy: WidgetPrivacyMode,
    today: LocalDate,
    pendingJustifications: Int,
  ): List<WidgetSignalItem> = buildList {
    if (preferences.showGrades) {
      snapshot.unseenGrades.forEach { grade -> add(grade.toSignal(privacy, today)) }
    }
    if (preferences.showCommunications) {
      snapshot.unreadCommunications.forEach { communication -> add(communication.toSignal(privacy, today)) }
    }
    if (pendingJustifications > 0) {
      val title = toJustifyLabel(pendingJustifications)
      add(
        WidgetSignalItem(
          id = "absences-pending",
          kind = WidgetSignalKind.ABSENCE,
          title = title,
          subtitle = "Assenze",
          trailing = "",
          headline = title,
          deepLink = WidgetDeepLinks.absences(),
          count = pendingJustifications,
        ),
      )
    }
  }

  private fun Grade.toSignal(privacy: WidgetPrivacyMode, today: LocalDate): WidgetSignalItem {
    val whenLabel = parseDate(date)?.let { dateLabel(today, it) } ?: date
    return if (privacy == WidgetPrivacyMode.FULL) {
      val subjectLabel = readableSubject(subject).ifBlank { "Voto" }
      val value = readableGradeValue(valueLabel)
      WidgetSignalItem(
        id = id,
        kind = WidgetSignalKind.GRADE,
        title = subjectLabel,
        subtitle = listOf("Voto nuovo", whenLabel).filter(String::isNotBlank).joinToString(" · "),
        trailing = value,
        headline = listOf(subjectLabel, value).filter(String::isNotBlank).joinToString(" · "),
        deepLink = WidgetDeepLinks.grades(id),
      )
    } else {
      WidgetSignalItem(
        id = id,
        kind = WidgetSignalKind.GRADE,
        title = "Voto da aprire",
        subtitle = "Voto nuovo",
        trailing = whenLabel,
        headline = "Voto da aprire",
        deepLink = WidgetDeepLinks.grades(id),
      )
    }
  }

  private fun Communication.toSignal(privacy: WidgetPrivacyMode, today: LocalDate): WidgetSignalItem {
    val whenLabel = parseDate(date)?.let { dateLabel(today, it) } ?: date
    val safeTitle = if (privacy == WidgetPrivacyMode.FULL) title.trim().ifBlank { "Circolare da leggere" } else "Comunicazione da leggere"
    return WidgetSignalItem(
      id = id,
      kind = WidgetSignalKind.COMMUNICATION,
      title = safeTitle,
      subtitle = if (privacy == WidgetPrivacyMode.FULL) sender else "Bacheca",
      trailing = whenLabel,
      headline = safeTitle,
      deepLink = WidgetDeepLinks.communications(pubId = pubId, evtCode = evtCode),
    )
  }

  /**
   * «Ora: Matematica · fino 10:05» se una lezione di oggi e' in corso a [now], altrimenti
   * «Prossima: Fisica · 10:05» per la prima che deve ancora cominciare; niente a giornata finita.
   * «Forse» per le ore in [toConfirm], come sull'orologio: la scuola potrebbe essere chiusa.
   */
  internal fun lessonLine(
    lessons: List<Lesson>,
    today: LocalDate,
    now: LocalTime,
    privacy: WidgetPrivacyMode = WidgetPrivacyMode.FULL,
    toConfirm: Set<String> = emptySet(),
  ): WidgetLessonLine? {
    val slots = lessons
      .filter { lesson -> lesson.date.isBlank() || parseDate(lesson.date) == today }
      .mapNotNull { lesson ->
        val start = parseTime(lesson.time) ?: return@mapNotNull null
        val end = lesson.endTime?.let(::parseTime)
          ?: start.plusMinutes(lesson.durationMinutes.takeIf { it > 0 }?.toLong() ?: 60L)
        if (!end.isAfter(start)) return@mapNotNull null
        Triple(lesson, start, end)
      }
      .sortedBy { (_, start, _) -> start }
    val current = slots.firstOrNull { (_, start, end) -> !now.isBefore(start) && now.isBefore(end) }
    if (current != null) {
      val (lesson, _, end) = current
      val maybe = if (lesson.id in toConfirm) "forse " else ""
      val label = if (privacy == WidgetPrivacyMode.FULL) {
        "Ora: $maybe${readableSubject(lesson.subject).ifBlank { "Lezione" }}"
      } else {
        "Ora: ${maybe}lezione in corso"
      }
      val timeLabel = "fino ${end.format(TimeFormatter)}"
      return WidgetLessonLine(
        isCurrent = true,
        text = "$label · $timeLabel",
        label = label,
        timeLabel = timeLabel,
        subtitle = lesson.detail(privacy),
        validUntil = end,
        deepLink = WidgetDeepLinks.lessons(),
      )
    }
    val next = slots.firstOrNull { (_, start, _) -> start.isAfter(now) } ?: return null
    val (lesson, start, _) = next
    val maybe = lesson.id in toConfirm
    val label = when {
      privacy == WidgetPrivacyMode.FULL ->
        "Prossima: ${if (maybe) "forse " else ""}${readableSubject(lesson.subject).ifBlank { "Lezione" }}"
      maybe -> "Forse lezione"
      else -> "Prossima lezione"
    }
    val timeLabel = start.format(TimeFormatter)
    return WidgetLessonLine(
      isCurrent = false,
      text = "$label · $timeLabel",
      label = label,
      timeLabel = timeLabel,
      subtitle = lesson.detail(privacy),
      validUntil = start,
      deepLink = WidgetDeepLinks.lessons(),
    )
  }

  private fun Lesson.detail(privacy: WidgetPrivacyMode): String {
    if (privacy != WidgetPrivacyMode.FULL) return ""
    return listOfNotNull(teacher?.trim(), room?.trim()?.let { "Aula $it" })
      .filter(String::isNotBlank)
      .joinToString(" · ")
  }

  private fun AgendaItem.toWidgetUpcomingItem(
    preferences: SchoolWidgetPreferences,
    privacy: WidgetPrivacyMode,
    today: LocalDate,
  ): WidgetUpcomingItem? {
    val parsedDate = parseDate(date) ?: return null
    if (parsedDate.isBefore(today)) return null
    val type = when (category) {
      AgendaCategory.HOMEWORK -> {
        if (!preferences.showHomework || parsedDate.isAfter(today.plusDays(preferences.homeworkDays.toLong()))) return null
        WidgetUpcomingType.HOMEWORK
      }
      AgendaCategory.ASSESSMENT -> {
        if (!preferences.showAssessments || parsedDate.isAfter(today.plusDays(preferences.assessmentDays.toLong()))) return null
        WidgetUpcomingType.ASSESSMENT
      }
      AgendaCategory.EVENT,
      AgendaCategory.CUSTOM,
      -> {
        if (!preferences.showOtherEvents || parsedDate.isAfter(today.plusDays(preferences.assessmentDays.toLong()))) return null
        WidgetUpcomingType.EVENT
      }
      AgendaCategory.LESSON -> return null
    }
    val safeTitle = when (privacy) {
      WidgetPrivacyMode.FULL -> title.ifBlank { subject ?: subtitle }
      WidgetPrivacyMode.DISCREET -> when (type) {
        WidgetUpcomingType.HOMEWORK -> "Compito in arrivo"
        WidgetUpcomingType.ASSESSMENT -> "Verifica in arrivo"
        WidgetUpcomingType.EVENT -> "Impegno in arrivo"
      }
    }
    val safeSubtitle = when (privacy) {
      WidgetPrivacyMode.FULL -> subject?.takeIf(String::isNotBlank) ?: subtitle
      WidgetPrivacyMode.DISCREET -> type.label
    }
    return WidgetUpcomingItem(
      id = id,
      title = safeTitle,
      subtitle = safeSubtitle,
      dateLabel = dateLabel(today, parsedDate),
      sortKey = "${parsedDate}-${time.orEmpty()}-$id",
      type = type,
      deepLink = if (category == AgendaCategory.HOMEWORK && id.startsWith(HomeworkIdPrefix)) {
        WidgetDeepLinks.homework(id.removePrefix(HomeworkIdPrefix))
      } else {
        WidgetDeepLinks.agenda(agendaId = id, date = date)
      },
    )
  }

  private fun Grade.toWidgetGradeItem(
    privacy: WidgetPrivacyMode,
    today: LocalDate,
  ): WidgetGradeItem {
    val parsedDate = parseDate(date)
    return WidgetGradeItem(
      id = id,
      subject = if (privacy == WidgetPrivacyMode.FULL) subject else "Voto da aprire",
      valueLabel = if (privacy == WidgetPrivacyMode.FULL) valueLabel else "--",
      dateLabel = parsedDate?.let { dateLabel(today, it) } ?: date,
      deepLink = WidgetDeepLinks.grades(id),
    )
  }

  private fun Communication.toWidgetCommunicationItem(
    privacy: WidgetPrivacyMode,
    today: LocalDate,
  ): WidgetCommunicationItem {
    val parsedDate = parseDate(date)
    return WidgetCommunicationItem(
      id = id,
      title = if (privacy == WidgetPrivacyMode.FULL) title else "Comunicazione da leggere",
      sender = if (privacy == WidgetPrivacyMode.FULL) sender else "Bacheca",
      dateLabel = parsedDate?.let { dateLabel(today, it) } ?: date,
      deepLink = WidgetDeepLinks.communications(pubId = pubId, evtCode = evtCode),
    )
  }

  private val WidgetUpcomingType.label: String
    get() = when (this) {
      WidgetUpcomingType.HOMEWORK -> "Compito"
      WidgetUpcomingType.ASSESSMENT -> "Verifica"
      WidgetUpcomingType.EVENT -> "Agenda"
    }
}

internal object WidgetDeepLinks {
  fun home(): String = "classevivaexpressive://open/home"
  fun grades(gradeId: String? = null): String = open("grades", "gradeId" to gradeId)
  fun agenda(agendaId: String? = null, date: String? = null): String =
    open("agenda", "agendaId" to agendaId, "date" to date)

  fun homework(homeworkId: String? = null): String = open("homework", "homeworkId" to homeworkId)
  fun lessons(): String = open("lessons")
  fun absences(): String = open("absences")
  fun communications(pubId: String? = null, evtCode: String? = null): String =
    open("communications", "tab" to "board", "pubId" to pubId, "evtCode" to evtCode)

  private fun open(path: String, vararg params: Pair<String, String?>): String {
    val query = params
      .filter { (_, value) -> !value.isNullOrBlank() }
      .joinToString("&") { (key, value) -> "$key=${value.orEmpty().encodeUrlPart()}" }
    val base = "classevivaexpressive://open/$path"
    return if (query.isBlank()) base else "$base?$query"
  }

  private fun String.encodeUrlPart(): String = java.net.URLEncoder
    .encode(this, Charsets.UTF_8.name())
    .replace("+", "%20")
}

private const val HomeworkIdPrefix = "homework-"
private const val StaleWarningMillis = 24L * 60L * 60L * 1000L
private val ShortDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")

private val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val WeekdayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ITALIAN)

private fun parseDate(value: String): LocalDate? {
  return runCatching { LocalDate.parse(value) }.getOrNull()
}

private fun parseTime(value: String?): LocalTime? {
  val trimmed = value?.trim().orEmpty()
  if (trimmed.isEmpty()) return null
  return runCatching { LocalTime.parse(trimmed) }.getOrNull()
    ?: runCatching { LocalTime.parse(trimmed.padStart(5, '0')) }.getOrNull()
}

/**
 * Il registro scrive spesso le materie tutte maiuscole («MATEMATICA E COMPLEMENTI»): sul widget,
 * a 13 sp, si leggono meglio in minuscolo con l'iniziale maiuscola. Un nome gia' scritto con le
 * minuscole resta com'e'.
 */
internal fun readableSubject(subject: String): String {
  val trimmed = subject.trim().replace(Regex("\\s+"), " ")
  if (trimmed.isEmpty() || trimmed.any(Char::isLowerCase)) return trimmed
  val lower = trimmed.lowercase()
  return lower.replaceFirstChar { it.titlecase() }
}

/** «8.5» diventa «8,5»: i voti si leggono con la virgola. Mezzi voti e segni («7½», «6+») restano. */
internal fun readableGradeValue(value: String): String {
  val trimmed = value.trim()
  return if (Regex("^\\d+\\.\\d+$").matches(trimmed)) trimmed.replace('.', ',') else trimmed
}

private fun dateLabel(today: LocalDate, date: LocalDate): String {
  return when (date) {
    today -> "Oggi"
    today.plusDays(1) -> "Domani"
    else -> date.format(ShortDateFormatter)
  }
}

/**
 * «14:05» se e' di oggi, altrimenti il giorno: l'ora da sola si legge sempre come quella di oggi, e tutti e due col
 * carattere grande non ci stanno. Da una settimana in poi il nome del giorno non dice piu' quale, e resta la data.
 */
private fun formatSyncMoment(epochMillis: Long, today: LocalDate): String {
  val moment = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
  val day = moment.toLocalDate()
  return when {
    day >= today -> moment.format(TimeFormatter)
    day == today.minusDays(1) -> "ieri"
    day > today.minusDays(7) -> day.format(WeekdayFormatter)
    else -> day.format(ShortDateFormatter)
  }
}
