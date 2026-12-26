package dev.antigravity.classevivaexpressive.core.data.notifications

import dev.antigravity.classevivaexpressive.core.data.sync.captureAccountWork

import android.annotation.SuppressLint
import android.app.Notification
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.classevivaexpressive.core.data.repository.LessonsSection
import dev.antigravity.classevivaexpressive.core.data.repository.AbsencesSection
import dev.antigravity.classevivaexpressive.core.data.repository.AgendaSection
import dev.antigravity.classevivaexpressive.core.data.repository.CommunicationsSection
import dev.antigravity.classevivaexpressive.core.data.repository.GradesSection
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkSection
import dev.antigravity.classevivaexpressive.core.data.repository.NotesSection
import dev.antigravity.classevivaexpressive.core.data.repository.applyHomeworkCompletions
import dev.antigravity.classevivaexpressive.core.data.repository.buildLessonsWithFallback
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideDao
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionDao
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationChannelStatus
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationRuntimeState
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

const val HomeworkChannelId = "compiti"
const val CommunicationsChannelId = "comunicazioni"
const val AbsencesChannelId = "assenze"
const val GradesChannelId = "voti"
const val AgendaChannelId = "verifiche_agenda"
const val NotesChannelId = "annotazioni"
const val TestChannelId = "test"
const val LiveTimetableChannelId = "orario_live_v2"
internal const val GradesNotificationId = 4400
internal const val LiveTimetableNotificationId = 4700
private const val LegacyLiveTimetableChannelId = "orario_live"

internal const val HomeworkCacheSection = HomeworkSection
internal const val CommunicationsCacheSection = CommunicationsSection
internal const val AbsencesCacheSection = AbsencesSection
internal const val GradesCacheSection = GradesSection
internal const val AgendaCacheSection = AgendaSection
internal const val NotesCacheSection = NotesSection
internal const val LessonsCacheSection = LessonsSection

internal object NotificationDeepLinks {
  private const val Scheme = "classevivaexpressive"
  private const val Authority = "open"

  fun home(): String = open("home")
  fun settings(): String = open("settings")
  fun access(): String = open("access")
  fun grades(gradeId: String? = null): String = open("grades", "gradeId" to gradeId)
  fun agenda(agendaId: String? = null, date: String? = null): String = open("agenda", "agendaId" to agendaId, "date" to date)
  fun homework(homeworkId: String? = null): String = open("homework", "homeworkId" to homeworkId)
  fun communications(pubId: String? = null, evtCode: String? = null): String =
    open("communications", "tab" to "board", "pubId" to pubId, "evtCode" to evtCode)
  fun notes(noteId: String? = null, categoryCode: String? = null): String =
    open("notes", "noteId" to noteId, "categoryCode" to categoryCode)
  fun absences(absenceId: String? = null): String = open("absences", "absenceId" to absenceId)
  fun lessons(): String = open("lessons")

  private fun open(path: String, vararg params: Pair<String, String?>): String {
    val query = params
      .filter { (_, value) -> !value.isNullOrBlank() }
      .joinToString("&") { (key, value) -> "${key.encodeUrlPart()}=${value.orEmpty().encodeUrlPart()}" }
    val base = "$Scheme://$Authority/${path.encodeUrlPart()}"
    return if (query.isBlank()) base else "$base?$query"
  }

  fun scoped(link: String, scope: NotificationScope?): String {
    if (scope == null) return link
    val separator = if ('?' in link) "&" else "?"
    return link + separator + "studentId=${scope.studentId.encodeUrlPart()}" +
      "&schoolYearId=${scope.schoolYearId.encodeUrlPart()}"
  }

  private fun String.encodeUrlPart(): String {
    return URLEncoder.encode(this, StandardCharsets.UTF_8.toString()).replace("+", "%20")
  }
}

object AppNotificationChannels {
  fun create(context: Context) {
    if (tryEnsureSchoolNotifications(context) != null) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    runCatching { manager.deleteNotificationChannel(LegacyLiveTimetableChannelId) }
    SchoolNotifyChannels.forEach { definition ->
      val existing = manager.getNotificationChannel(definition.id)
      if (existing == null) {
        manager.createNotificationChannel(
          NotificationChannel(definition.id, definition.name, definition.importance.androidImportance).apply {
            description = definition.description
          },
        )
      }
    }
  }

  fun labels(): Map<String, String> = SchoolNotifyChannels.associate { it.id to it.name }
}

fun readNotificationRuntimeState(context: Context): NotificationRuntimeState {
  AppNotificationChannels.create(context)
  val managerCompat = NotificationManagerCompat.from(context)
  val manager = context.getSystemService(NotificationManager::class.java)
  val permissionGranted = hasNotificationPermission(context)
  val channels = SchoolNotifyChannels.map { definition ->
    val enabled = isChannelEffectivelyEnabled(manager, definition.id)
    NotificationChannelStatus(
      id = definition.id,
      label = definition.name,
      enabled = enabled,
    )
  }
  return NotificationRuntimeState(
    permissionGranted = permissionGranted,
    appNotificationsEnabled = managerCompat.areNotificationsEnabled(),
    channels = channels,
  )
}

fun sendTestNotification(
  context: Context,
  preferences: NotificationPreferences,
): Result<Unit> = sendTestNotificationForChannel(context, TestChannelId, preferences)

fun sendTestNotificationForChannel(
  context: Context,
  channelId: String,
  preferences: NotificationPreferences,
): Result<Unit> = runCatching {
  require(preferences.enabled) { "Attiva prima l'interruttore generale delle notifiche." }
  val runtime = readNotificationRuntimeState(context)
  require(runtime.appNotificationsEnabled) { "Le notifiche sono disattivate nelle impostazioni di sistema." }
  require(runtime.permissionGranted) { "Concedi il permesso notifiche per inviare il test." }
  AppNotificationChannels.create(context)
  val channel = runtime.channels.firstOrNull { it.id == channelId }
  require(channel?.enabled != false) {
    "Il canale Android \"${channel?.label?.ifBlank { channelId } ?: channelId}\" è disattivato nelle impostazioni di sistema."
  }
  postSchoolMessages(context, listOf(buildTestNotificationMessage(channelId))).getOrThrow()
}

internal fun dismissGradeNotifications(context: Context) {
  runCatching { tryEnsureSchoolNotifications(context)?.cancelThread(GradesThread) }
  runCatching { NotificationManagerCompat.from(context).cancel(GradesNotificationId) }
}

@Singleton
class SyncNotificationDispatcher @Inject constructor(
  @param:ApplicationContext private val context: Context,
  private val json: Json,
  private val settingsStore: SettingsStore,
  private val homeworkCompletionDao: HomeworkCompletionDao,
  private val agendaCategoryOverrideDao: AgendaCategoryOverrideDao,
) {
  suspend fun dispatch(previous: SyncSnapshotPayloads, current: SyncSnapshotPayloads): SyncSnapshotPayloads =
    withSchoolNotificationDeliveryLock {
      val preferences = settingsStore.settings.first().notificationPreferences
      val runtime = readNotificationRuntimeState(context)
      fun canDeliver(channelId: String): Boolean = runtime.permissionGranted && runtime.appNotificationsEnabled &&
        runtime.channels.firstOrNull { it.id == channelId }?.enabled == true
      val scope = current.scope
      if (scope != null) {
        markSchoolNotificationSessionActive(context, scope.studentId)
      }
      // Ownership stays with the selected category while Android blocks it. Its checkpoint retains
      // the pending change; routing it to another channel would notify it twice on recovery.
      val homeworkChannelOn = preferences.enabled && preferences.homework
      val agendaChannelOn = preferences.enabled && preferences.agenda
      val homeworkCheckpoint = advanceHomeworkNotificationCheckpoint(
        previous, current, preferences.enabled && preferences.homework, canDeliver(HomeworkChannelId),
        deliver = { before, after, dedicatedPrimed ->
          dispatchHomeworks(before, after, dedicatedPrimed, agendaChannelOn, scope).isSuccess
        },
      )

      val checkpoint = previous.copy(
        scope = scope,
        grades = advanceNotificationCheckpoint(
          previous.grades, current.grades, preferences.enabled && preferences.grades, canDeliver(GradesChannelId),
          decode = { decodeListOrNull<Grade>(it) },
          deliver = { before, after -> dispatchGrades(before, after, scope).isSuccess },
        ),
        agenda = advanceNotificationCheckpoint(
          previous.agenda, current.agenda, preferences.enabled && preferences.agenda, canDeliver(AgendaChannelId),
          decode = { decodeListOrNull<AgendaItem>(it) },
          deliver = { before, after ->
            dispatchAgendaEvents(before, after, current, homeworkChannelOn, scope).isSuccess
          },
        ),
        homeworks = homeworkCheckpoint.homeworks,
        dedicatedHomeworks = homeworkCheckpoint.dedicatedHomeworks,
        communications = advanceNotificationCheckpoint(
          previous.communications, current.communications,
          preferences.enabled && preferences.communications, canDeliver(CommunicationsChannelId),
          decode = { decodeListOrNull<Communication>(it) },
          deliver = { before, after -> dispatchCommunications(before, after, scope).isSuccess },
        ),
        absences = advanceNotificationCheckpoint(
          previous.absences, current.absences, preferences.enabled && preferences.absences, canDeliver(AbsencesChannelId),
          decode = { decodeListOrNull<AbsenceRecord>(it) },
          deliver = { before, after -> dispatchAbsences(before, after, scope).isSuccess },
        ),
        notes = advanceNotificationCheckpoint(
          previous.notes, current.notes, preferences.enabled && preferences.notes, canDeliver(NotesChannelId),
          decode = { decodeListOrNull<Note>(it) },
          deliver = { before, after -> dispatchNotes(before, after, scope).isSuccess },
        ),
        lessons = current.lessons,
      )
      // Se le spunte non si leggono i promemoria restano com'erano: gli avvisi gia' dati vanno segnati lo stesso, o
      // al giro dopo tornerebbero.
      try {
        reconcileCachedReminders(
          context, scope, current.agenda, current.homeworks, preferences, json, homeworkCompletionDao, agendaCategoryOverrideDao,
        )
      } catch (error: CancellationException) {
        throw error
      } catch (_: Throwable) {
      }
      if (preferences.enabled && preferences.liveTimetable && canDeliver(LiveTimetableChannelId)) {
        dispatchLiveTimetable(current)
      } else {
        NotificationManagerCompat.from(context).cancel(LiveTimetableNotificationId)
      }
      checkpoint
    }

  private fun dispatchLiveTimetable(
    current: SyncSnapshotPayloads,
  ) {
    if (Build.VERSION.SDK_INT < 36) return

    publishLiveTimetable(
      context = context,
      lessons = buildLessonsWithFallback(
        lessons = decodeList<Lesson>(current.lessons),
        agenda = decodeList<AgendaItem>(current.agenda),
      ),
      scope = current.scope,
      now = LocalDateTime.now(),
    )
  }

  private fun dispatchGrades(
    before: List<Grade>,
    after: List<Grade>,
    scope: NotificationScope?,
  ): Result<Unit> {
    val changes = gradeNotificationChanges(before, after)
    return postSchoolMessages(context, buildGradeNotificationMessages(changes, scope))
  }

  private fun dispatchAgendaEvents(
    before: List<AgendaItem>,
    after: List<AgendaItem>,
    current: SyncSnapshotPayloads,
    homeworkChannelOn: Boolean,
    scope: NotificationScope?,
  ): Result<Unit> {
    // Una riga d'agenda che e' anche un compito della sezione Compiti la annuncia il canale dei compiti.
    val coveredByHomework = if (homeworkChannelOn) {
      agendaIdsCoveredByDedicatedHomework(decodeList<Homework>(current.homeworks))
    } else {
      emptySet()
    }
    val newRelevant = after
      .filterNot { it.category == AgendaCategory.ASSESSMENT && it.date < LocalDate.now().toString() }
      .filter { it.category == AgendaCategory.ASSESSMENT || it.category == AgendaCategory.HOMEWORK }
      .filterNot { it.category == AgendaCategory.HOMEWORK && it.id in coveredByHomework }
    val prevRelevant = before.filter { it.category == AgendaCategory.ASSESSMENT || it.category == AgendaCategory.HOMEWORK }
    val newItems = newRelevant.filterNot { candidate -> prevRelevant.any { it.id == candidate.id } }
    if (newItems.isEmpty()) return Result.success(Unit)

    val assessments = newItems.filter { it.category == AgendaCategory.ASSESSMENT }
    val homeworks = newItems.filter { it.category == AgendaCategory.HOMEWORK }
    return postSchoolMessages(context, buildAgendaNotificationMessages(assessments, homeworks, scope))
  }

  private fun dispatchHomeworks(
    before: List<Homework>,
    after: List<Homework>,
    dedicatedPrimed: Boolean,
    agendaChannelOn: Boolean,
    scope: NotificationScope?,
  ): Result<Unit> {
    val newItems = homeworksToNotify(
      before = before,
      after = after,
      dedicatedPrimed = dedicatedPrimed,
      agendaChannelOn = agendaChannelOn,
    )
    return postSchoolMessages(context, buildHomeworkNotificationMessages(newItems, scope))
  }

  private fun dispatchCommunications(
    before: List<Communication>,
    after: List<Communication>,
    scope: NotificationScope?,
  ): Result<Unit> {
    val newItems = after.filterNot { candidate ->
      before.any { it.id == candidate.id && it.pubId == candidate.pubId }
    }
    return postSchoolMessages(context, buildCommunicationNotificationMessages(newItems, scope))
  }

  private fun dispatchAbsences(
    before: List<AbsenceRecord>,
    after: List<AbsenceRecord>,
    scope: NotificationScope?,
  ): Result<Unit> {
    return postSchoolMessages(context, buildAbsenceNotificationMessages(absencesToNotify(before, after), scope))
  }

  private fun dispatchNotes(
    before: List<Note>,
    after: List<Note>,
    scope: NotificationScope?,
  ): Result<Unit> {
    return postSchoolMessages(context, buildNoteNotificationMessages(notesToNotify(before, after), scope))
  }

  private inline fun <reified T> decodeListOrNull(payload: String): List<T>? =
    runCatching { json.decodeFromString<List<T>>(payload) }.getOrNull()

  private inline fun <reified T> decodeList(payload: String?): List<T> =
    payload?.let { decodeListOrNull<T>(it) }.orEmpty()
}

private data class LiveTimetableSnapshot(
  val current: ParsedLiveLesson,
  val next: ParsedLiveLesson?,
  val progress: Int,
  /** Dove finisce il conto alla rovescia: l'inizio dell'ora che si aspetta, la fine di quella in corso. */
  val countdownTo: LocalTime,
  val countdownToEpochMillis: Long,
  val isWaiting: Boolean,
  val totalLessons: Int,
  val currentPosition: Int,
  val progressSegments: List<LiveProgressSegment>,
  val progressPoints: List<LiveProgressPoint>,
) {
  companion object {
    fun from(date: LocalDate, now: LocalTime, lessons: List<Lesson>): LiveTimetableSnapshot? {
      val parsed = lessons.mapNotNull { lesson ->
        val start = runCatching { LocalTime.parse(lesson.time) }.getOrNull() ?: return@mapNotNull null
        val end = lesson.endTime
          ?.takeIf(String::isNotBlank)
          ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
          ?: start.plusMinutes(lesson.durationMinutes.coerceAtLeast(60).toLong())
        ParsedLiveLesson(lesson, start, end)
      }.filter { it.end.isAfter(it.start) }

      if (parsed.isEmpty()) return null
      val first = parsed.first()
      val last = parsed.last()
      if (now.isBefore(first.start.minusMinutes(30)) || !now.isBefore(last.end)) return null

      val activeIndex = parsed.indexOfFirst { !now.isBefore(it.start) && now.isBefore(it.end) }
      val selectedIndex = if (activeIndex >= 0) activeIndex else parsed.indexOfFirst { now.isBefore(it.start) }
      val selected = parsed.getOrNull(selectedIndex) ?: return null
      val timelineProgress = Duration.between(first.start, now.coerceIn(first.start, last.end)).toMinutes().toInt()
      val countdownTo = if (activeIndex < 0) selected.start else selected.end
      val countdownToMillis = LocalDateTime.of(date, countdownTo)
        .atZone(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
      val timeline = buildLiveProgressTimeline(first.start, parsed, selectedIndex)

      return LiveTimetableSnapshot(
        current = selected,
        next = parsed.getOrNull(selectedIndex + 1),
        progress = timelineProgress.coerceIn(0, timeline.totalMinutes),
        countdownTo = countdownTo,
        countdownToEpochMillis = countdownToMillis,
        isWaiting = activeIndex < 0,
        totalLessons = parsed.size,
        currentPosition = selectedIndex + 1,
        progressSegments = timeline.segments,
        progressPoints = timeline.points,
      )
    }
  }
}

private data class ParsedLiveLesson(
  val lesson: Lesson,
  val start: LocalTime,
  val end: LocalTime,
)

private data class LiveProgressSegment(
  val length: Int,
  val color: Int,
  val id: Int,
)

private data class LiveProgressPoint(
  val position: Int,
  val color: Int,
  val id: Int,
)

private data class LiveProgressTimeline(
  val totalMinutes: Int,
  val segments: List<LiveProgressSegment>,
  val points: List<LiveProgressPoint>,
)

private fun buildLiveProgressTimeline(
  dayStart: LocalTime,
  lessons: List<ParsedLiveLesson>,
  selectedIndex: Int,
): LiveProgressTimeline {
  val segments = mutableListOf<LiveProgressSegment>()
  val points = mutableListOf<LiveProgressPoint>()
  var cursor = dayStart

  lessons.forEachIndexed { index, parsed ->
    val gap = Duration.between(cursor, parsed.start).toMinutes().toInt()
    if (gap > 0) {
      segments += LiveProgressSegment(
        length = gap,
        color = Color.rgb(160, 168, 180),
        id = 1_000 + index,
      )
    }

    val offset = Duration.between(dayStart, parsed.start).toMinutes().toInt()
    if (offset > 0) {
      points += LiveProgressPoint(
        position = offset,
        color = if (index == selectedIndex) Color.rgb(26, 115, 232) else Color.rgb(94, 99, 104),
        id = 2_000 + index,
      )
    }

    val lessonLength = Duration.between(parsed.start, parsed.end).toMinutes().toInt().coerceAtLeast(1)
    segments += LiveProgressSegment(
      length = lessonLength,
      color = when {
        index < selectedIndex -> Color.rgb(52, 168, 83)
        index == selectedIndex -> Color.rgb(66, 133, 244)
        else -> Color.rgb(138, 180, 248)
      },
      id = 3_000 + index,
    )
    cursor = parsed.end
  }

  val total = segments.sumOf { it.length }.coerceAtLeast(1)
  return LiveProgressTimeline(totalMinutes = total, segments = segments, points = points)
}

private fun LocalTime.coerceIn(start: LocalTime, end: LocalTime): LocalTime = when {
  isBefore(start) -> start
  isAfter(end) -> end
  else -> this
}

@RequiresApi(36)
private fun buildLiveTimetableNotification(
  context: Context,
  snapshot: LiveTimetableSnapshot,
  launchIntent: PendingIntent?,
  day: String,
  timeoutMillis: Long,
  silent: Boolean,
): Notification {
  val current = snapshot.current.lesson
  val next = snapshot.next?.lesson
  val currentInterval = if (!current.endTime.isNullOrBlank()) {
    "${current.time} - ${current.endTime}"
  } else {
    "${snapshot.current.start} - ${snapshot.current.end}"
  }
  val stateLabel = if (snapshot.isWaiting) "Tra poco" else "In corso"
  val currentLine = listOfNotNull(
    "$stateLabel / $currentInterval",
    current.teacher?.takeIf(String::isNotBlank),
    current.room?.takeIf(String::isNotBlank)?.let { "Aula $it" },
  ).joinToString(" / ").ifBlank { "Docente in corso" }

  val nextLine = next?.let { lesson ->
    val nextInterval = if (!lesson.endTime.isNullOrBlank()) {
      "${lesson.time} - ${lesson.endTime}"
    } else {
      lesson.time
    }
    buildString {
      append("Dopo: ${lesson.subject} ($nextInterval)")
      lesson.teacher?.takeIf(String::isNotBlank)?.let { append(" / $it") }
      lesson.room?.takeIf(String::isNotBlank)?.let { append(" / Aula $it") }
    }
  } ?: "Ultima ora della mattinata"
  val subText = "Ora ${snapshot.currentPosition}/${snapshot.totalLessons} / $nextLine"
  // Niente minuti scritti: resterebbero fermi fino al giro dopo. Li conta il cronometro di sistema, anche nella pillola,
  // che senza un testo breve mostra quello.
  val title = if (snapshot.isWaiting) "Alle ${current.time}: ${current.subject}" else current.subject

  val style = NotificationCompat.ProgressStyle()
    .setStyledByProgress(true)
    .setProgress(snapshot.progress)
    .setProgressSegments(
      snapshot.progressSegments.map {
        NotificationCompat.ProgressStyle.Segment(it.length)
          .setColor(it.color)
          .setId(it.id)
      },
    )
    .setProgressPoints(
      snapshot.progressPoints.map {
        NotificationCompat.ProgressStyle.Point(it.position)
          .setColor(it.color)
          .setId(it.id)
      },
    )
    .setProgressStartIcon(
      IconCompat.createWithResource(context, dev.antigravity.classevivaexpressive.core.data.R.drawable.ic_stat_logo),
    )
    .setProgressTrackerIcon(
      IconCompat.createWithResource(context, dev.antigravity.classevivaexpressive.core.data.R.drawable.ic_stat_logo),
    )
    .setProgressEndIcon(
      IconCompat.createWithResource(context, dev.antigravity.classevivaexpressive.core.data.R.drawable.ic_stat_logo),
    )

  val builder = NotificationCompat.Builder(context, LiveTimetableChannelId)
    .setSmallIcon(dev.antigravity.classevivaexpressive.core.data.R.drawable.ic_stat_logo)
    .setContentTitle(title)
    .setContentText(currentLine)
    .setStyle(style)
    .setSubText(subText)
    .setWhen(snapshot.countdownToEpochMillis)
    .setShowWhen(true)
    .setUsesChronometer(true)
    .setChronometerCountDown(true)
    .setOngoing(true)
    .setOnlyAlertOnce(true)
    .setSilent(silent)
    .setTimeoutAfter(timeoutMillis)
    .setDeleteIntent(LiveTimetableRemovedReceiver.pendingIntent(context, day, snapshot.countdownToEpochMillis, timeoutMillis))
    .setColor(Color.rgb(66, 133, 244))
    .setCategory(Notification.CATEGORY_PROGRESS)
    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
    .setRequestPromotedOngoing(true)
    .setContentIntent(launchIntent)

  launchIntent?.let {
    builder.addAction(
      dev.antigravity.classevivaexpressive.core.data.R.drawable.ic_stat_logo,
      "Apri orario",
      it,
    )
  }
  return builder.build()
}

/** Le correzioni locali valgono per la sera. Il confronto delle novità usa le copie originali. */
private suspend fun reconcileCachedReminders(
  context: Context,
  scope: NotificationScope?,
  agendaPayload: String?,
  homeworkPayload: String?,
  preferences: NotificationPreferences,
  json: Json,
  completions: HomeworkCompletionDao,
  overrides: AgendaCategoryOverrideDao,
) {
  val agenda = agendaPayload?.let { runCatching { json.decodeFromString<List<AgendaItem>>(it) }.getOrNull() }
  val tasks = homeworkPayload?.let { runCatching { json.decodeFromString<List<Homework>>(it) }.getOrNull() }
  val homeworks = if (scope == null || tasks.isNullOrEmpty()) tasks else {
    applyHomeworkCompletions(tasks, completions.getForScope(scope.studentId, scope.schoolYearId))
  }
  val choices = if (scope == null || (agenda.isNullOrEmpty() && tasks.isNullOrEmpty())) emptyList() else {
    overrides.observeByYear(scope.studentId, scope.schoolYearId).first()
  }
  reconcileSchoolReminders(context, scope, agenda, homeworks, preferences, overrides = choices)
}

/**
 * Riconcilia i promemoria scolastici (`FluidReminders`) dalla cache locale corrente anche quando
 * l'utente apre o aggiorna l'app in primo piano (indipendentemente dal sync periodico in background).
 */
suspend fun refreshSchoolRemindersFromCache(
  context: Context,
  settingsStore: SettingsStore,
  snapshotCacheDao: dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao,
  sessionStore: dev.antigravity.classevivaexpressive.core.datastore.SessionStore,
  schoolYearStore: dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore,
  homeworkCompletionDao: HomeworkCompletionDao,
  agendaCategoryOverrideDao: AgendaCategoryOverrideDao,
  json: Json,
) {
  val work = runCatching { sessionStore.captureAccountWork(allowOffline = true) }.getOrNull() ?: return
  val studentId = work.session.studentId
  val currentYear = schoolYearStore.currentSchoolYearRef()
  // Ordine di lock fisso: accountGuard -> SchoolNotificationDeliveryMutex -> ReminderReconcileLock.
  // La lettura della cache avviene DENTRO i lock cosi' un refresh partito prima di una consegna non
  // puo' applicare una snapshot vecchia dopo un refresh piu' recente.
  sessionStore.accountGuard.withCurrentAccount(work.lease, requireReady = false) {
    withSchoolNotificationDeliveryLock {
      val prefs = settingsStore.settings.first().notificationPreferences
      val agendaPayload = snapshotCacheDao
        .getByKey(dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey(studentId, AgendaCacheSection, currentYear))
        ?.payload
      val homeworksPayload = snapshotCacheDao
        .getByKey(dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey(studentId, HomeworkCacheSection, currentYear))
        ?.payload
      markSchoolNotificationSessionActive(context, studentId)
      reconcileCachedReminders(
        context, NotificationScope(studentId, currentYear.id), agendaPayload, homeworksPayload,
        prefs, json, homeworkCompletionDao, agendaCategoryOverrideDao,
      )
    }
  }
}

/**
 * Esposto per ricalcolare la notifica live on-demand (es. avvio app, cambio lezione)
 * senza dover passare dal worker periodico.
 */
suspend fun refreshLiveTimetableNotification(
  context: Context,
  settingsStore: SettingsStore,
  snapshotCacheDao: dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao,
  sessionStore: dev.antigravity.classevivaexpressive.core.datastore.SessionStore,
  schoolYearStore: dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore,
  json: Json,
  now: LocalDateTime = LocalDateTime.now(),
) {
  if (Build.VERSION.SDK_INT < 36) return
  val work = runCatching { sessionStore.captureAccountWork(allowOffline = true) }.getOrNull() ?: return
  val studentId = work.session.studentId
  val currentYear = schoolYearStore.currentSchoolYearRef()
  sessionStore.accountGuard.withCurrentAccount(work.lease, requireReady = false) {
    withSchoolNotificationDeliveryLock {
      val prefs = settingsStore.settings.first().notificationPreferences
      if (!prefs.enabled || !prefs.liveTimetable) {
        NotificationManagerCompat.from(context).cancel(LiveTimetableNotificationId)
        // Riaccendere l'interruttore e' il modo di rivederla oggi dopo averla tolta.
        LiveTimetableMemory.clear(context)
        return@withSchoolNotificationDeliveryLock
      }
      val runtime = readNotificationRuntimeState(context)
      if (!runtime.permissionGranted || !runtime.appNotificationsEnabled) return@withSchoolNotificationDeliveryLock
      AppNotificationChannels.create(context)

      val lessonsPayload = snapshotCacheDao
        .getByKey(dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey(studentId, LessonsCacheSection, currentYear))
        ?.payload
      val agendaPayload = snapshotCacheDao
        .getByKey(dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey(studentId, AgendaCacheSection, currentYear))
        ?.payload
      val lessons = dev.antigravity.classevivaexpressive.core.data.repository.buildLessonsWithFallback(
        lessons = runCatching { json.decodeFromString<List<Lesson>>(lessonsPayload ?: "") }.getOrDefault(emptyList()),
        agenda = runCatching { json.decodeFromString<List<AgendaItem>>(agendaPayload ?: "") }.getOrDefault(emptyList()),
      )
      publishLiveTimetable(context, lessons, NotificationScope(studentId, currentYear.id), now)
    }
  }
}

/** L'orario dal vivo di oggi per la notifica: la pubblica, la aggiorna, o la toglie se la giornata non ne ha. */
@RequiresApi(36)
private fun publishLiveTimetable(
  context: Context,
  lessons: List<Lesson>,
  scope: NotificationScope?,
  now: LocalDateTime,
) {
  val today = now.toLocalDate()
  val todayLessons = lessons
    .filter { it.date == today.toString() }
    .filterNot { it.subject.isBlank() && it.teacher.isNullOrBlank() }
    .sortedBy { it.time }
  val snapshot = todayLessons
    .takeIf { items -> items.any { !it.teacher.isNullOrBlank() } }
    ?.let { LiveTimetableSnapshot.from(today, now.toLocalTime(), it) }
  val day = liveTimetableDayKey(scope, today)
  // Tolta, si leva comunque: un giro partito nello stesso istante puo' averla appena rimessa.
  if (snapshot == null || LiveTimetableMemory.isDismissed(context, day)) {
    NotificationManagerCompat.from(context).cancel(LiveTimetableNotificationId)
    return
  }
  val posted = notifyCompat(
    context = context,
    notificationId = LiveTimetableNotificationId,
    notification = buildLiveTimetableNotification(
      context = context,
      snapshot = snapshot,
      launchIntent = launchPendingIntent(context, NotificationDestination.Lessons, scope),
      day = day,
      timeoutMillis = Duration.between(now.toLocalTime(), snapshot.countdownTo).toMillis().coerceAtLeast(1_000L),
      // Scade a ogni fine ora e torna con la successiva: suona solo la prima della giornata.
      silent = LiveTimetableMemory.wasAnnounced(context, day),
    ),
  )
  if (posted.isSuccess) LiveTimetableMemory.markAnnounced(context, day)
}

internal fun gradeEmoji(numericValue: Double?): String = when {
  numericValue == null -> "📝"
  numericValue >= 9.0 -> "⭐"
  numericValue >= 7.5 -> "🟢"
  numericValue >= 6.0 -> "🟡"
  else -> "🔴"
}

internal fun readableDate(value: String): String {
  val parsed = runCatching { LocalDate.parse(value) }.getOrNull() ?: return value
  return "%02d/%02d/%04d".format(parsed.dayOfMonth, parsed.monthValue, parsed.year)
}

private fun launchPendingIntent(
  context: Context,
  destination: NotificationDestination = NotificationDestination.Home,
  scope: NotificationScope? = null,
): PendingIntent? {
  val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
  intent.action = Intent.ACTION_VIEW
  intent.data = Uri.parse(NotificationDeepLinks.scoped(destination.uri().toString(), scope))
  intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
  return PendingIntent.getActivity(
    context,
    intent.data.toString().hashCode(),
    intent,
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
  )
}

private sealed interface NotificationDestination {
  fun uri(): Uri

  data object Home : NotificationDestination {
    override fun uri(): Uri = Uri.parse(NotificationDeepLinks.home())
  }

  data object Lessons : NotificationDestination {
    override fun uri(): Uri = Uri.parse(NotificationDeepLinks.lessons())
  }
}

private fun hasNotificationPermission(context: Context): Boolean {
  return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
  } else {
    true
  }
}

@SuppressLint("MissingPermission")
private fun notifyCompat(
  context: Context,
  notificationId: Int,
  notification: Notification,
): Result<Unit> {
  if (!hasNotificationPermission(context)) {
    return Result.failure(SecurityException("Permesso notifiche non concesso."))
  }
  return runCatching {
    val manager = NotificationManagerCompat.from(context)
    check(manager.areNotificationsEnabled()) { "Notifiche disattivate nelle impostazioni di sistema." }
    val systemManager = context.getSystemService(NotificationManager::class.java)
    check(isChannelEffectivelyEnabled(systemManager, notification.channelId)) {
      "Canale notifiche disattivato nelle impostazioni di sistema."
    }
    markSchoolNotificationsEnabled()
    manager.notify(notificationId, notification)
  }
}
