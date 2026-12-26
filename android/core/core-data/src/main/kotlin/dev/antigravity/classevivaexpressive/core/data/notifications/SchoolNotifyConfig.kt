package dev.antigravity.classevivaexpressive.core.data.notifications

import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.antigravity.classevivaexpressive.core.data.R
import dev.antigravity.classevivaexpressive.core.data.repository.applyAgendaCategoryOverrides
import dev.antigravity.classevivaexpressive.core.data.repository.mergeHomeworksIntoAgenda
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideEntity
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyCenter
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyHealth
import dev.antigravity.fluidengine.foundation.notify.FluidNotifySettings
import dev.antigravity.fluidengine.foundation.notify.FluidReminderDelivery
import dev.antigravity.fluidengine.foundation.notify.FluidReminderInfo
import dev.antigravity.fluidengine.notify.FluidNotify
import dev.antigravity.fluidengine.notify.FluidNotifyChannel
import dev.antigravity.fluidengine.notify.FluidNotifyConfig
import dev.antigravity.fluidengine.notify.FluidNotifyEvent
import dev.antigravity.fluidengine.notify.FluidNotifyImportance
import dev.antigravity.fluidengine.notify.FluidNotifyLabels
import dev.antigravity.fluidengine.notify.FluidNotifyMessage
import dev.antigravity.fluidengine.notify.FluidNotifyReceiver
import dev.antigravity.fluidengine.notify.FluidNotifyRestoreReceiver
import dev.antigravity.fluidengine.notify.FluidNotifyResult
import dev.antigravity.fluidengine.notify.FluidReminderContent
import dev.antigravity.fluidengine.notify.FluidReminderTime
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

internal const val GradesThread = "school:voti"
internal const val HomeworkThread = "school:compiti"
internal const val AssessmentsThread = "school:verifiche"
internal const val AgendaHomeworkThread = "school:agenda_compiti"
internal const val CommunicationsThread = "school:comunicazioni"
internal const val AbsencesThread = "school:assenze"
internal const val NotesThread = "school:annotazioni"
internal const val TestThread = "school:test"

internal val AllSchoolNotificationThreads: List<String> = listOf(
  GradesThread,
  HomeworkThread,
  AssessmentsThread,
  AgendaHomeworkThread,
  CommunicationsThread,
  AbsencesThread,
  NotesThread,
  TestThread,
)

internal const val SchoolReminderPrefix = "school:"
internal const val SchoolAssessmentReminderPrefix = "school:assessment:"
internal const val SchoolHomeworkReminderPrefix = "school:homework:"

private const val LegacyLiveTimetableChannelId = "orario_live"
private const val MaxIndividualMessagesPerBatch = 3
private const val DefaultMaxScheduledReminders = 15
private val AssessmentReminderTime: LocalTime = LocalTime.of(18, 0)
private val HomeworkReminderTime: LocalTime = LocalTime.of(17, 0)
private const val DismissedRemindersPrefsName = "school_dismissed_reminders"
private const val DismissedRemindersKey = "dismissed_ids"
private const val SessionGuardPrefsName = "school_notify_session_guard"
private const val SessionGuardLoggedOutKey = "logged_out"
private const val SessionGuardClearedAtKey = "cleared_at_millis"
private const val SessionGuardScrubbedCutoffKey = "scrubbed_cutoff_millis"
private const val SessionGuardPurgedStudentsKey = "purged_students"
private const val FluidNotifyStoreFileName = "fluid_notify.json"
private const val FluidNotifyDigestAction = "dev.antigravity.fluidengine.notify.DIGEST"
private const val MainThreadSyncTimeoutMs = 1_500L
// Finestra del rate-gate di `FluidNotifyProfile.RateWindowMs` = 1_000 ms: il secondo sweep a
// 1_250 ms copre anche un `refreshDigestSummary()` ritardato di un'intera finestra + coda NMS.
internal val DigestGateSweepDelaysMs: LongArray = longArrayOf(250L, 1_250L)

private val ReminderReconcileLock = Any()
private val StartupGuardLock = Any()
private val ShadeMutationLock = Any()
private val SchoolNotificationDeliveryMutex = Mutex()
private var shadeClearGeneration: Long = 0L
private var shadeWipeEpoch: Long = 0L
private val channelEnableGenerations = HashMap<String, Long>()
private val NotifyJson = Json { ignoreUnknownKeys = true }

private object SchoolNotificationLockHeld : AbstractCoroutineContextElement(Key) {
  object Key : CoroutineContext.Key<SchoolNotificationLockHeld>
}

/**
 * Serializza lettura cache, consegna notifiche, riconciliazione promemoria e spegnimento categorie
 * su [SchoolNotificationDeliveryMutex], risultando rientrante sulla stessa coroutine (es. worker
 * che cattura la cache e invoca `SyncNotificationDispatcher.dispatch` nello stesso blocco).
 */
internal suspend fun <T> withSchoolNotificationDeliveryLock(block: suspend () -> T): T =
  if (coroutineContext[SchoolNotificationLockHeld.Key] != null) {
    block()
  } else {
    SchoolNotificationDeliveryMutex.withLock {
      withContext(SchoolNotificationLockHeld) {
        block()
      }
    }
  }

/**
 * Hook fornito da `Application` per isolare `noBackupFilesDir` sul solo thread corrente durante
 * l'installazione in quarantena di `FluidNotify` quando la pulizia su disco fallisce al cold start.
 */
interface FluidNotifyQuarantineScope {
  fun <T> runWithQuarantinedNoBackupDir(block: () -> T): T
}

private data class UnpurgedStartupContext(
  val launchActivity: Class<out Activity>?,
  val onEvent: (FluidNotifyEvent) -> Unit,
  val signedOutOnDisk: Boolean,
  val disabledChannels: Set<String>,
  val quarantineScope: FluidNotifyQuarantineScope?,
)

/**
 * Guardia fail-closed in memoria: se al cold start `fluid_notify.json` non e' stato ne' ripulito
 * ne' eliminato ne' troncato in-place, mette `FluidNotify` in quarantena su uno store vuoto (cosi'
 * neppure `FluidNotify.get()` chiamato da receiver di sistema o Activity puo' ripristinare dati
 * stantii) e impedisce l'uso del motore fino al ripristino pulito.
 */
@Volatile
private var unpurgedStartupContext: UnpurgedStartupContext? = null

@Volatile
private var quarantinedForProcess: Boolean = false

internal fun resetUnpurgedStartupContextForTest() {
  synchronized(StartupGuardLock) {
    unpurgedStartupContext = null
    quarantinedForProcess = false
  }
}

private fun recordPendingDisabledChannels(channels: Set<String>) {
  if (channels.isEmpty()) return
  synchronized(StartupGuardLock) {
    val base = unpurgedStartupContext ?: if (quarantinedForProcess) {
      UnpurgedStartupContext(null, {}, false, emptySet(), null)
    } else {
      null
    }
    unpurgedStartupContext = base?.copy(disabledChannels = base.disabledChannels + channels)
  }
}

private fun recordPendingLogout() {
  synchronized(StartupGuardLock) {
    val base = unpurgedStartupContext ?: if (quarantinedForProcess) {
      UnpurgedStartupContext(null, {}, false, emptySet(), null)
    } else {
      null
    }
    unpurgedStartupContext = base?.copy(
      signedOutOnDisk = true,
      disabledChannels = base.disabledChannels + AllSchoolChannelIds,
    )
  }
}

internal fun pendingUnpurgedDisabledChannelsForTest(): Set<String> =
  synchronized(StartupGuardLock) { unpurgedStartupContext?.disabledChannels.orEmpty() }

/**
 * Canali ausiliari o opzionali che non fanno parte delle 6 categorie scolastiche standard:
 * restano registrati in Android (per diagnostica avanzata, test e Now Bar Orario live), ma non
 * compaiono come canali utente in `FluidNotificationSettingsPage` ne' generano falsi avvisi in
 * `FluidNotificationHealthPage` («Le notifiche non arrivano?») se spenti dall'utente.
 */
internal val OptionalNotifyChannelIds: Set<String> = setOf(
  TestChannelId,
  LiveTimetableChannelId,
)

private val AllSchoolChannelIds: Set<String> = setOf(
  GradesChannelId,
  HomeworkChannelId,
  AgendaChannelId,
  CommunicationsChannelId,
  AbsencesChannelId,
  NotesChannelId,
  TestChannelId,
  LiveTimetableChannelId,
)

/**
 * ID storici usati dalla versione pre-4.0 (prima della migrazione su `:engine-notify`):
 * cancellandoli sugli spegnimenti e sul logout evitiamo che una notifica pubblicata prima
 * dell'aggiornamento resti bloccata nella tendina di Android.
 */
internal val LegacyNotificationIdsByChannel: Map<String, List<Int>> = mapOf(
  HomeworkChannelId to listOf(4100),
  CommunicationsChannelId to listOf(4200),
  AbsencesChannelId to listOf(4300),
  GradesChannelId to listOf(GradesNotificationId),
  AgendaChannelId to listOf(4500, 4501),
  NotesChannelId to listOf(4600),
  LiveTimetableChannelId to listOf(LiveTimetableNotificationId),
)

fun disabledChannelIdsFor(preferences: NotificationPreferences): Set<String> {
  if (!preferences.enabled) return AllSchoolChannelIds
  return buildSet {
    if (!preferences.grades) add(GradesChannelId)
    if (!preferences.homework) add(HomeworkChannelId)
    if (!preferences.agenda) add(AgendaChannelId)
    if (!preferences.communications) add(CommunicationsChannelId)
    if (!preferences.absences) add(AbsencesChannelId)
    if (!preferences.notes) add(NotesChannelId)
    if (!preferences.test) add(TestChannelId)
    if (!preferences.liveTimetable) add(LiveTimetableChannelId)
  }
}

/**
 * Canali scolastici registrati senza `NotificationChannelGroup` (coerente coi canali storici
 * pre-4.0 e con i controlli di `:engine-notify`, evitando un interruttore di gruppo separato che
 * Android lascia invisibile al controllo `channel.importance`).
 */
val SchoolNotifyChannels: List<FluidNotifyChannel> = listOf(
  FluidNotifyChannel(
    id = GradesChannelId,
    name = "Voti",
    description = "Nuovi voti e aggiornamenti alle valutazioni.",
    importance = FluidNotifyImportance.Urgent,
    summary = { count -> if (count == 1) "1 nuovo voto" else "$count nuovi voti" },
    digestible = false,
  ),
  FluidNotifyChannel(
    id = HomeworkChannelId,
    name = "Compiti",
    description = "Nuovi compiti assegnati dai docenti.",
    importance = FluidNotifyImportance.Normal,
    summary = { count -> if (count == 1) "1 nuovo compito" else "$count nuovi compiti" },
    digestible = true,
  ),
  FluidNotifyChannel(
    id = AgendaChannelId,
    name = "Verifiche & Agenda",
    description = "Verifiche, interrogazioni e altri eventi aggiunti all'agenda.",
    importance = FluidNotifyImportance.Urgent,
    summary = { count -> if (count == 1) "1 evento in agenda" else "$count eventi in agenda" },
    digestible = false,
  ),
  FluidNotifyChannel(
    id = CommunicationsChannelId,
    name = "Comunicazioni",
    description = "Bacheca, circolari e comunicazioni da leggere.",
    importance = FluidNotifyImportance.Normal,
    summary = { count -> if (count == 1) "1 nuova comunicazione" else "$count nuove comunicazioni" },
    digestible = true,
  ),
  FluidNotifyChannel(
    id = AbsencesChannelId,
    name = "Assenze",
    description = "Assenze, ritardi e uscite da controllare.",
    importance = FluidNotifyImportance.Urgent,
    summary = { count -> if (count == 1) "1 evento presenze" else "$count eventi presenze" },
    digestible = false,
  ),
  FluidNotifyChannel(
    id = NotesChannelId,
    name = "Annotazioni",
    description = "Nuove annotazioni e note dei docenti.",
    importance = FluidNotifyImportance.Normal,
    summary = { count -> if (count == 1) "1 nuova annotazione" else "$count nuove annotazioni" },
    digestible = true,
  ),
  FluidNotifyChannel(
    id = TestChannelId,
    name = "Test",
    description = "Notifiche di test e diagnostica locale.",
    importance = FluidNotifyImportance.Normal,
    digestible = false,
    badge = false,
  ),
  FluidNotifyChannel(
    id = LiveTimetableChannelId,
    name = "Orario live",
    description = "Stato live delle lezioni della mattinata (Now Bar / Live Updates).",
    importance = FluidNotifyImportance.Urgent,
    digestible = false,
    badge = false,
  ),
)

/**
 * Controlla se [channelId] e' effettivamente abilitato in Android: verifica sia `importance` del
 * canale sia, da Android 9 (API 28), che un eventuale `NotificationChannelGroup` associato non sia
 * bloccato (`isBlocked`).
 */
internal fun isChannelEffectivelyEnabled(
  manager: NotificationManager?,
  channelId: String,
): Boolean {
  val channel = manager?.getNotificationChannel(channelId) ?: return false
  if (channel.importance == NotificationManager.IMPORTANCE_NONE) return false
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
    val groupId = channel.group
    if (groupId != null && manager.getNotificationChannelGroup(groupId)?.isBlocked == true) {
      return false
    }
  }
  return true
}

/**
 * Esegue sul cold start (PRIMA di [FluidNotify.install], quando nessun thread scrittore dell'engine
 * e' ancora stato creato) la pulizia durevole di eventuali voci scolastiche rimaste in
 * `fluid_notify.json` e delle notifiche gia' pubblicate in barra di stato:
 * - su logout (anche se il processo e' terminato subito dopo la rimozione della sessione su disco
 *   e prima del marcatore o della cancellazione notifiche);
 * - per ogni canale disattivato nelle preferenze scolastiche (anche se il processo e' terminato
 *   tra il salvataggio delle preferenze e la pulizia in memoria).
 *
 * Fail-closed sulla privacy: se la riscrittura atomica di `fluid_notify.json` fallisce o il file
 * non e' leggibile mentre e' richiesta una pulizia, il file viene rimosso (`delete()`) invece di
 * lasciar ripubblicare promemoria o riepiloghi del vecchio account; le notifiche in barra di stato
 * vengono comunque sempre cancellate.
 *
 * @return `true` se lo stato su disco e' coerente e pulito, `false` se neppure il fallback di
 * rimozione del file e' riuscito (nel qual caso il chiamante ripulisce anche in memoria dopo install).
 */
fun purgeStaleFluidNotifyFileBeforeInstall(
  context: Context,
  signedOutOnDisk: Boolean = false,
  disabledChannels: Set<String> = emptySet(),
): Boolean {
  val appContext = context.applicationContext ?: context
  val state = SchoolNotifySessionGuard.read(appContext)
  val effectiveLoggedOut = state.loggedOut || signedOutOnDisk
  val needsCutoffScrub = state.clearedAtMillis > state.scrubbedCutoffMillis
  val needsLogoutPurge = effectiveLoggedOut || state.purgedStudents.isNotEmpty() || needsCutoffScrub
  if (!needsLogoutPurge && disabledChannels.isEmpty()) return true
  if (effectiveLoggedOut) {
    SchoolDismissedReminders.clear(appContext)
    LiveTimetableMemory.clear(appContext)
  }

  var diskClean = true
  val storeFile = runCatching {
    appContext.noBackupFilesDir?.let { dir -> File(dir, FluidNotifyStoreFileName) }
  }.getOrNull()
  if (storeFile == null) {
    diskClean = false
  } else if (storeFile.exists()) {
    val raw = runCatching { storeFile.readText() }.getOrNull()
    val scrubbed = raw?.let {
      scrubFluidNotifyJsonForPurge(
        rawJson = it,
        loggedOut = effectiveLoggedOut,
        clearedAtMillis = state.clearedAtMillis,
        purgedStudents = state.purgedStudents,
        disabledChannels = disabledChannels,
      )
    }
    if (scrubbed == null) {
      // Fail-closed: file illeggibile o schema non riscrivibile durante una pulizia obbligatoria ->
      // rimuovi o tronca il file di stato invece di far riemergere dati di un account uscito o spento.
      diskClean = deleteOrTruncateStoreFile(storeFile)
    } else if (scrubbed != raw) {
      val temp = File(storeFile.parentFile, "$FluidNotifyStoreFileName.purge.tmp")
      val written = runCatching {
        FileOutputStream(temp).use { fos ->
          fos.write(scrubbed.toByteArray(Charsets.UTF_8))
          fos.fd.sync()
        }
        try {
          Files.move(
            temp.toPath(),
            storeFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
          )
        } catch (_: Throwable) {
          Files.move(temp.toPath(), storeFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        true
      }.getOrDefault(false)
      if (!written) {
        runCatching { temp.delete() }
        // Fallback fail-closed: se la riscrittura atomica fallisce, cancella o tronca in-place il
        // file stantio per impedire a FluidNotify.install() di ripristinare promemoria/riepiloghi.
        diskClean = deleteOrTruncateStoreFile(storeFile)
      }
    }
  }

  // Cancella SEMPRE le notifiche gia' pubblicate in barra di stato, anche se il disco ha dato errore.
  cancelStaleStatusBarNotifications(
    context = appContext,
    loggedOut = effectiveLoggedOut,
    clearedAtMillis = state.clearedAtMillis,
    disabledChannels = disabledChannels,
  )
  if (diskClean && needsLogoutPurge) {
    SchoolNotifySessionGuard.markScrubbed(appContext, state.clearedAtMillis)
  }
  return diskClean
}

private fun deleteOrTruncateStoreFile(storeFile: File): Boolean {
  if (runCatching { storeFile.delete() || !storeFile.exists() }.getOrDefault(false)) return true
  // Troncatura a 0 byte: libera i blocchi e riesce anche con disco pieno (ENOSPC).
  val truncated = runCatching {
    FileChannel.open(storeFile.toPath(), StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { channel ->
      channel.force(true)
    }
    true
  }.getOrDefault(false)
  if (truncated) return true
  return runCatching {
    FileOutputStream(storeFile, false).use { fos ->
      fos.write("{\"v\":1}".toByteArray(Charsets.UTF_8))
      fos.fd.sync()
    }
    true
  }.getOrDefault(false)
}

private val SensitiveSchoolChannelIds: Set<String> = setOf(
  GradesChannelId,
  AbsencesChannelId,
  NotesChannelId,
)

private const val FluidNotifyExtraSensitive = "fluid.notify.sensitive"
private const val MaxDigestInboxLines = 6

internal fun shouldCancelDigestSummaryForChannel(channelId: String): Boolean =
  channelId != LiveTimetableChannelId && channelId != TestChannelId

/**
 * Sul fallback dopo timeout del thread principale, cancella subito solo le notifiche non-summary
 * del canale spento che NON appartengono a `fluid.digest`: lasciare i figli del digest alla lambda
 * gia' accodata sul main thread garantisce che `FluidNotify.cancelThread()` trovi `fromDigest` non
 * vuoto e programmi `refreshDigestSummary()` senza lasciare un riepilogo stantio in tendina.
 */
internal fun shouldCancelInTimeoutFallback(
  snapshot: ShadeNotificationSnapshot,
  channelId: String,
): Boolean = !snapshot.isGroupSummary &&
  snapshot.channelId == channelId &&
  snapshot.group != FluidNotifyChannel.DigestId

internal data class ShadeNotificationSnapshot(
  val tag: String?,
  val id: Int,
  val channelId: String?,
  val group: String?,
  val isGroupSummary: Boolean,
  val postTime: Long,
  val whenMillis: Long,
)

internal data class ShadeCleanupPlan(
  val notificationsToCancel: List<ShadeNotificationSnapshot>,
  val digestSummariesToCancel: List<ShadeNotificationSnapshot>,
  val digestSummariesToRebuild: List<Pair<ShadeNotificationSnapshot, List<ShadeNotificationSnapshot>>>,
)

/**
 * Pianifica la pulizia delle notifiche attive in barra di stato senza MAI cancellare il riepilogo
 * `fluid.digest` finche' restano figli di altre categorie abilitate: Android cancella a cascata
 * tutti i figli di un gruppo quando l'app cancella il suo summary (`FLAG_GROUP_SUMMARY`).
 * Quando restano figli validi, il summary va quindi riscritto in-place con i soli figli superstiti.
 */
internal fun planShadeCleanup(
  active: List<ShadeNotificationSnapshot>,
  disabledChannels: Set<String>,
  clearedAtMillis: Long,
  allowCancelEmptyDigestSummary: Boolean = true,
): ShadeCleanupPlan {
  val affectsDigestSummary = clearedAtMillis > 0L || disabledChannels.any(::shouldCancelDigestSummaryForChannel)
  fun isDigestSummary(item: ShadeNotificationSnapshot): Boolean =
    item.isGroupSummary && (item.channelId == FluidNotifyChannel.DigestId || item.group == FluidNotifyChannel.DigestId)

  val toCancel = mutableListOf<ShadeNotificationSnapshot>()
  val cancelledKeys = HashSet<Pair<String?, Int>>()
  active.forEach { item ->
    if (isDigestSummary(item)) return@forEach
    val preLogout = clearedAtMillis > 0L && item.postTime <= clearedAtMillis
    val onDisabledChannel = item.channelId != null && item.channelId in disabledChannels
    if (preLogout || onDisabledChannel) {
      toCancel += item
      cancelledKeys += (item.tag to item.id)
    }
  }

  val digestSummariesToCancel = mutableListOf<ShadeNotificationSnapshot>()
  val digestSummariesToRebuild = mutableListOf<Pair<ShadeNotificationSnapshot, List<ShadeNotificationSnapshot>>>()
  if (affectsDigestSummary) {
    val remainingDigestChildren = active
      .filter { item ->
        !item.isGroupSummary &&
          item.group == FluidNotifyChannel.DigestId &&
          (item.tag to item.id) !in cancelledKeys
      }
      .sortedByDescending { it.whenMillis }

    active.filter(::isDigestSummary).forEach { summary ->
      if (remainingDigestChildren.isEmpty()) {
        if (allowCancelEmptyDigestSummary) {
          digestSummariesToCancel += summary
        }
      } else {
        digestSummariesToRebuild += summary to remainingDigestChildren
      }
    }
  }
  return ShadeCleanupPlan(
    notificationsToCancel = toCancel,
    digestSummariesToCancel = digestSummariesToCancel,
    digestSummariesToRebuild = digestSummariesToRebuild,
  )
}

private fun StatusBarNotification.toShadeSnapshot(): ShadeNotificationSnapshot = ShadeNotificationSnapshot(
  tag = tag,
  id = id,
  channelId = notification.channelId,
  group = notification.group,
  isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
  postTime = postTime,
  whenMillis = notification.`when`,
)

internal fun isSensitiveShadeNotification(
  extraSensitive: Boolean,
  hasPublicVersion: Boolean,
  channelId: String?,
): Boolean = extraSensitive || hasPublicVersion || channelId in SensitiveSchoolChannelIds

private fun isSensitiveShadeNotification(notification: Notification): Boolean =
  isSensitiveShadeNotification(
    extraSensitive = notification.extras?.getBoolean(FluidNotifyExtraSensitive) == true,
    hasPublicVersion = notification.publicVersion != null,
    channelId = notification.channelId,
  )

private fun rebuildDigestSummaryInPlace(
  context: Context,
  summary: StatusBarNotification,
  remainingChildren: List<StatusBarNotification>,
): Notification {
  val labels = FluidNotifyLabels()
  fun publicTitle(notification: Notification): String =
    SchoolNotifyChannels.firstOrNull { it.id == notification.channelId }?.name ?: labels.digestChannel

  fun summaryLine(notification: Notification): CharSequence {
    if (isSensitiveShadeNotification(notification)) return publicTitle(notification)
    val extras = notification.extras
    return listOfNotNull(
      extras?.getCharSequence(NotificationCompat.EXTRA_TITLE),
      extras?.getCharSequence(NotificationCompat.EXTRA_TEXT),
    ).joinToString(" · ")
  }

  val style = NotificationCompat.InboxStyle()
  remainingChildren.take(MaxDigestInboxLines).forEach { child ->
    style.addLine(summaryLine(child.notification))
  }
  val title = labels.digestTitle(remainingChildren.size)
  val newest = remainingChildren.first().notification
  val text = if (isSensitiveShadeNotification(newest)) {
    publicTitle(newest)
  } else {
    newest.extras?.getCharSequence(NotificationCompat.EXTRA_TITLE)
  }
  val builder = NotificationCompat.Builder(context, FluidNotifyChannel.DigestId)
    .setSmallIcon(R.drawable.ic_stat_logo)
    .setContentTitle(title)
    .setContentText(text)
    .setWhen(newest.`when`)
    .setStyle(style.setBigContentTitle(title))
    .setGroup(FluidNotifyChannel.DigestId)
    .setGroupSummary(true)
    .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
    .setOnlyAlertOnce(true)
    .setSilent(true)
    .setAutoCancel(true)
    .setContentIntent(summary.notification.contentIntent)
  if (remainingChildren.any { isSensitiveShadeNotification(it.notification) }) {
    builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
    builder.setPublicVersion(
      NotificationCompat.Builder(context, FluidNotifyChannel.DigestId)
        .setSmallIcon(R.drawable.ic_stat_logo)
        .setContentTitle(labels.digestChannel)
        .setNumber(remainingChildren.size)
        .build(),
    )
  }
  return builder.build()
}

internal fun shouldAllowDigestSummaryRebuild(
  loggedOut: Boolean,
  currentClearGeneration: Long,
  expectedClearGeneration: Long?,
): Boolean = !loggedOut && (expectedClearGeneration == null || currentClearGeneration == expectedClearGeneration)

private fun applyShadeCleanupForDisabledChannels(
  context: Context,
  manager: NotificationManager,
  disabledChannels: Set<String>,
  clearedAtMillis: Long,
  expectedClearGeneration: Long? = null,
  allowCancelEmptyDigestSummary: Boolean = true,
) {
  synchronized(ShadeMutationLock) {
    val activeSbns = manager.activeNotifications.orEmpty()
    if (activeSbns.isEmpty()) return
    val byKey = activeSbns.associateBy { it.tag to it.id }
    val plan = planShadeCleanup(
      active = activeSbns.map { it.toShadeSnapshot() },
      disabledChannels = disabledChannels,
      clearedAtMillis = clearedAtMillis,
      allowCancelEmptyDigestSummary = allowCancelEmptyDigestSummary,
    )
    plan.notificationsToCancel.forEach { item ->
      manager.cancel(item.tag, item.id)
    }
    plan.digestSummariesToCancel.forEach { summary ->
      manager.cancel(summary.tag, summary.id)
    }
    if (plan.digestSummariesToRebuild.isEmpty()) return
    val loggedOutNow = SchoolNotifySessionGuard.read(context).loggedOut
    if (!shouldAllowDigestSummaryRebuild(loggedOutNow, shadeWipeEpoch, expectedClearGeneration)) {
      // Un logout o uno spegnimento globale e' intervenuto prima della ricostruzione: non
      // ripubblicare mai un riepilogo appartenente a una sessione chiusa o disattivata.
      return
    }
    plan.digestSummariesToRebuild.forEach { (summarySnap, remainingSnaps) ->
      val summarySbn = byKey[summarySnap.tag to summarySnap.id] ?: return@forEach
      val remainingSbns = remainingSnaps.mapNotNull { byKey[it.tag to it.id] }
      if (remainingSbns.isEmpty()) {
        if (allowCancelEmptyDigestSummary) {
          manager.cancel(summarySbn.tag, summarySbn.id)
        }
      } else {
        val rebuilt = rebuildDigestSummaryInPlace(context, summarySbn, remainingSbns)
        manager.notify(summarySbn.tag, summarySbn.id, rebuilt)
      }
    }
  }
}

private fun cancelStaleStatusBarNotifications(
  context: Context,
  loggedOut: Boolean,
  clearedAtMillis: Long,
  disabledChannels: Set<String> = emptySet(),
) {
  runCatching {
    val compat = NotificationManagerCompat.from(context)
    if (loggedOut || disabledChannels.containsAll(AllSchoolChannelIds)) {
      synchronized(ShadeMutationLock) {
        shadeClearGeneration++
        shadeWipeEpoch++
        LegacyNotificationIdsByChannel.values.flatten().forEach { compat.cancel(it) }
        compat.cancelAll()
      }
      return@runCatching
    }
    disabledChannels.forEach { channelId ->
      LegacyNotificationIdsByChannel[channelId].orEmpty().forEach { compat.cancel(it) }
    }
    val manager = context.getSystemService(NotificationManager::class.java) ?: return@runCatching
    applyShadeCleanupForDisabledChannels(
      context = context,
      manager = manager,
      disabledChannels = disabledChannels,
      clearedAtMillis = clearedAtMillis,
    )
  }
}

/**
 * Funzione pura che rimuove da `fluid_notify.json` (`v == 1`) le notifiche in coda nel riepilogo,
 * i promemoria pianificati e le consegne passate appartenenti a una sessione chiusa, ad account
 * rimossi o a categorie disattivate ([disabledChannels]), mantenendo intatte le preferenze utente
 * (`digestEnabled`, `digestTimes`, `digestChannels`).
 */
internal fun scrubFluidNotifyJsonForPurge(
  rawJson: String,
  loggedOut: Boolean,
  clearedAtMillis: Long,
  purgedStudents: Set<String>,
  disabledChannels: Set<String> = emptySet(),
): String? = runCatching {
  val root = NotifyJson.parseToJsonElement(rawJson).jsonObject
  val version = (root["v"] as? JsonPrimitive)?.intOrNull ?: return null
  if (version != 1) return null

  val wildcardPurge = loggedOut || "*" in purgedStudents
  val allSchoolDisabled = disabledChannels.containsAll(AllSchoolChannelIds)
  val disabledThreads: Set<String> = disabledChannels.flatMapTo(mutableSetOf()) { threadsForChannel(it) }

  fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
  fun JsonObject.lng(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

  fun matchesPurgedStudent(id: String): Boolean =
    purgedStudents.any { sid -> sid != "*" && sid.isNotBlank() && ":$sid:" in id }

  fun reminderMatchesDisabledChannel(obj: JsonObject, id: String): Boolean {
    if (disabledChannels.isEmpty()) return false
    if (allSchoolDisabled) return true
    val contentChannel = (obj["content"] as? JsonObject)?.str("channel")
    if (contentChannel != null && contentChannel in disabledChannels) return true
    if (AgendaChannelId in disabledChannels && id.startsWith(SchoolAssessmentReminderPrefix)) return true
    if (HomeworkChannelId in disabledChannels && id.startsWith(SchoolHomeworkReminderPrefix)) return true
    return false
  }

  var changed = false

  fun filterArray(key: String, shouldDrop: (JsonObject) -> Boolean): JsonArray {
    val original = (root[key] as? JsonArray)?.jsonArray ?: return JsonArray(emptyList())
    return buildJsonArray {
      original.forEach { element ->
        val obj = element as? JsonObject
        if (obj != null && shouldDrop(obj)) {
          changed = true
        } else {
          add(element)
        }
      }
    }
  }

  val nextReminders = filterArray("reminders") { item ->
    val id = item.str("id").orEmpty()
    id.startsWith(SchoolReminderPrefix) && (
      wildcardPurge ||
        matchesPurgedStudent(id) ||
        reminderMatchesDisabledChannel(item, id)
      )
  }
  val nextDeliveries = filterArray("deliveries") { item ->
    val id = item.str("id").orEmpty()
    val delivered = item.lng("delivered") ?: 0L
    id.startsWith(SchoolReminderPrefix) && (
      wildcardPurge ||
        matchesPurgedStudent(id) ||
        (clearedAtMillis > 0L && delivered <= clearedAtMillis)
      )
  }
  val nextDigestQueue = filterArray("digestQueue") { item ->
    val id = item.str("id").orEmpty()
    val thread = item.str("thread").orEmpty()
    val channel = item.str("channel").orEmpty()
    val time = item.lng("time") ?: 0L
    val isSchoolMessage = thread in AllSchoolNotificationThreads || channel in AllSchoolChannelIds
    isSchoolMessage && (
      wildcardPurge ||
        matchesPurgedStudent(id) ||
        (clearedAtMillis > 0L && time <= clearedAtMillis) ||
        channel in disabledChannels ||
        thread in disabledThreads
      )
  }

  if (!changed) return rawJson
  buildJsonObject {
    root.forEach { (k, v) ->
      when (k) {
        "reminders" -> put(k, nextReminders)
        "deliveries" -> put(k, nextDeliveries)
        "digestQueue" -> put(k, nextDigestQueue)
        else -> put(k, v)
      }
    }
  }.toString()
}.getOrNull()

private fun setEngineNotifyReceiversQuarantined(context: Context, quarantined: Boolean) {
  runCatching {
    val pm = context.packageManager ?: return@runCatching
    val receiverState = if (quarantined) {
      PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    } else {
      PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
    }
    pm.setComponentEnabledSetting(
      ComponentName(context, FluidNotifyReceiver::class.java),
      receiverState,
      PackageManager.DONT_KILL_APP,
    )
    if (quarantined) {
      pm.setComponentEnabledSetting(
        ComponentName(context, FluidNotifyRestoreReceiver::class.java),
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.DONT_KILL_APP,
      )
      val am = context.getSystemService(AlarmManager::class.java)
      val pi = PendingIntent.getBroadcast(
        context,
        0,
        Intent(FluidNotifyDigestAction).setClass(context, FluidNotifyReceiver::class.java),
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
      )
      if (pi != null) am?.cancel(pi)
    }
  }
}

private fun quarantineFluidNotifyInstance(
  appContext: Context,
  quarantineScope: FluidNotifyQuarantineScope?,
): Boolean {
  if (quarantineScope == null) return false
  if (runCatching { Looper.getMainLooper() }.getOrNull() == null) return false
  return runCatching {
    quarantineScope.runWithQuarantinedNoBackupDir {
      FluidNotify.install(
        context = appContext,
        config = FluidNotifyConfig(
          channels = SchoolNotifyChannels + AccessNotifyChannel,
          smallIcon = R.drawable.ic_stat_logo,
          labels = FluidNotifyLabels(),
        ),
      )
    }
    true
  }.getOrDefault(false)
}

/**
 * Installa `:engine-notify` nel processo principale con tutti i canali scolastici e le etichette
 * bloccate in italiano (`FluidNotifyLabels()`). Da chiamare solo dopo il guard
 * `FluidPdfIsolation.isIsolatedProcess()`.
 */
fun installSchoolNotifications(
  context: Context,
  launchActivity: Class<out Activity>? = null,
  onEvent: (FluidNotifyEvent) -> Unit = {},
  signedOutOnDisk: Boolean = false,
  disabledChannels: Set<String> = emptySet(),
  quarantineScope: FluidNotifyQuarantineScope? = null,
): FluidNotify? {
  val appContext = context.applicationContext ?: context
  // Serializza lettura della guardia, scrub/delete su disco, aggiornamento di `unpurgedStartupContext`
  // e installazione di `FluidNotify`: due retry concorrenti o un logout/spegnimento categoria
  // concorrente non possono mai sovrascriversi ne' azzerare una registrazione piu' recente.
  synchronized(StartupGuardLock) {
    val previous = unpurgedStartupContext
    val effectiveSignedOut = signedOutOnDisk || (previous?.signedOutOnDisk == true)
    val effectiveDisabled = previous?.disabledChannels.orEmpty() + disabledChannels
    val effectiveQuarantineScope = quarantineScope ?: previous?.quarantineScope
    val diskClean = purgeStaleFluidNotifyFileBeforeInstall(
      context = appContext,
      signedOutOnDisk = effectiveSignedOut,
      disabledChannels = effectiveDisabled,
    )
    if (!diskClean) {
      // Fail-closed: impedisce la lettura di `fluid_notify.json` stantio sia dal nostro codice sia
      // da `FluidNotify.get()` eventualmente invocato dai BroadcastReceiver dell'engine o Activity:
      // disabilita i receiver, cancella l'allarme del riepilogo e mette l'istanza in quarantena su
      // uno store vuoto.
      setEngineNotifyReceiversQuarantined(appContext, quarantined = true)
      unpurgedStartupContext = UnpurgedStartupContext(
        launchActivity = launchActivity ?: previous?.launchActivity,
        onEvent = if (launchActivity != null || previous == null) onEvent else previous.onEvent,
        signedOutOnDisk = effectiveSignedOut,
        disabledChannels = effectiveDisabled,
        quarantineScope = effectiveQuarantineScope,
      )
      if (!quarantinedForProcess && quarantineFluidNotifyInstance(appContext, effectiveQuarantineScope)) {
        quarantinedForProcess = true
      }
      return null
    }
    unpurgedStartupContext = null
    setEngineNotifyReceiversQuarantined(appContext, quarantined = false)
    if (quarantinedForProcess) {
      // Lo store su disco e' ora pulito per il prossimo riavvio del processo, ma in questo processo
      // l'istanza di FluidNotify e' gia' legata allo store di quarantena vuoto: restiamo fail-closed.
      return null
    }
    runCatching {
      appContext.getSystemService(NotificationManager::class.java)
        ?.deleteNotificationChannel(LegacyLiveTimetableChannelId)
    }
    return FluidNotify.install(
      context = appContext,
      config = FluidNotifyConfig(
        channels = SchoolNotifyChannels + AccessNotifyChannel,
        smallIcon = R.drawable.ic_stat_logo,
        labels = FluidNotifyLabels(),
        onEvent = onEvent,
        launchActivity = launchActivity,
      ),
    )
  }
}

/**
 * Consegna un Intent di apertura notifica a `:engine-notify` solo se il motore non e' in stato
 * fail-closed (evitando che `MainActivity` chiami direttamente `FluidNotify.get()` aggirando la
 * guardia di avvio).
 */
fun handleSchoolNotificationIntent(context: Context, intent: Intent?) {
  if (intent == null) return
  tryEnsureSchoolNotifications(context)?.handleIntent(intent)
}

internal fun ensureSchoolNotificationsInstalled(context: Context): FluidNotify? {
  val appContext = context.applicationContext ?: context
  synchronized(StartupGuardLock) {
    val pending = unpurgedStartupContext
    if (pending != null) {
      return installSchoolNotifications(
        context = appContext,
        launchActivity = pending.launchActivity,
        onEvent = pending.onEvent,
        signedOutOnDisk = pending.signedOutOnDisk,
        disabledChannels = pending.disabledChannels,
        quarantineScope = pending.quarantineScope,
      )
    }
    if (quarantinedForProcess) return null
    runCatching {
      appContext.getSystemService(NotificationManager::class.java)
        ?.deleteNotificationChannel(LegacyLiveTimetableChannelId)
    }
    val notify = FluidNotify.get(appContext)
    if (notify.config.channels.isEmpty()) {
      return installSchoolNotifications(appContext)
    }
    notify.ensureChannels()
    return notify
  }
}

internal fun tryEnsureSchoolNotifications(context: Context): FluidNotify? {
  if (runCatching { Looper.getMainLooper() }.getOrNull() == null) return null
  return runCatching { ensureSchoolNotificationsInstalled(context) }.getOrNull()
}

internal fun markSchoolNotificationsEnabled() {
  synchronized(ShadeMutationLock) {
    shadeClearGeneration++
  }
}

internal fun markSchoolChannelEnabled(channelId: String) {
  synchronized(ShadeMutationLock) {
    // Avanza SOLO la generazione del singolo canale (NON `shadeClearGeneration`): riattivare un
    // interruttore di categoria mentre il master switch resta spento non deve mai invalidare uno
    // sweep globale di `cancelAllSchoolNotifications()`.
    channelEnableGenerations[channelId] = (channelEnableGenerations[channelId] ?: 0L) + 1L
  }
}

internal fun currentShadeClearGenerationForTest(): Long =
  synchronized(ShadeMutationLock) { shadeClearGeneration }

internal fun currentChannelGenerationForTest(channelId: String): Long =
  synchronized(ShadeMutationLock) { channelEnableGenerations[channelId] ?: 0L }

internal fun isGlobalClearStillValid(expectedGeneration: Long): Boolean =
  synchronized(ShadeMutationLock) { shadeClearGeneration == expectedGeneration }

internal fun isChannelCancelStillValid(
  channelId: String,
  expectedChannelGeneration: Long,
): Boolean = synchronized(ShadeMutationLock) {
  (channelEnableGenerations[channelId] ?: 0L) == expectedChannelGeneration
}

internal fun markSchoolNotificationSessionActive(context: Context, studentId: String? = null) {
  val appContext = context.applicationContext ?: context
  synchronized(ShadeMutationLock) {
    // Avanza `shadeClearGeneration` SOLO se si esce davvero da uno stato `loggedOut` (nuovo
    // accesso), mai su una sync ripetuta di una sessione gia' attiva con notifiche spente.
    val transitionedFromLoggedOut = SchoolNotifySessionGuard.markSessionActive(appContext, studentId)
    if (transitionedFromLoggedOut) {
      shadeClearGeneration++
    }
  }
}

internal fun reminderBelongsToStudent(id: String, studentId: String?): Boolean {
  val clean = studentId?.takeIf(String::isNotBlank) ?: return false
  return id.startsWith("$SchoolAssessmentReminderPrefix$clean:") ||
    id.startsWith("$SchoolHomeworkReminderPrefix$clean:")
}

internal fun filterRemindersForStudent(
  items: List<FluidReminderInfo>,
  studentId: String?,
): List<FluidReminderInfo> = items.filter { reminderBelongsToStudent(it.id, studentId) }

internal fun filterDeliveriesForStudentSession(
  items: List<FluidReminderDelivery>,
  studentId: String?,
  clearedAtMillis: Long,
): List<FluidReminderDelivery> = items.filter { delivery ->
  reminderBelongsToStudent(delivery.id, studentId) && delivery.deliveredMillis >= clearedAtMillis
}

internal fun filterNotifySettingsForUi(settings: FluidNotifySettings): FluidNotifySettings =
  settings.copy(channels = settings.channels.filterNot { it.id in OptionalNotifyChannelIds })

internal fun filterNotifyHealthForUi(health: FluidNotifyHealth): FluidNotifyHealth =
  health.copy(
    checks = health.checks.filterNot { check ->
      OptionalNotifyChannelIds.any { optionalId -> check.id == "channel:$optionalId" }
    },
  )

/**
 * Espone il [FluidNotifyCenter] per le pagine native di `:engine-ui`
 * (`FluidNotificationSettingsPage`, `FluidUpcomingRemindersPage`, `FluidNotificationHealthPage`),
 * filtrando promemoria e storico consegne sul solo studente corrente (`studentId`) e dopo l'ultimo
 * logout, escludendo i canali opzionali (`Test`, `Orario live`) dai falsi allarmi di diagnostica
 * e sincronizzando la rimozione utente con la riconciliazione di background senza inversioni di lock.
 */
fun schoolNotifyCenter(
  context: Context,
  studentId: String? = null,
): FluidNotifyCenter? {
  val appContext = context.applicationContext ?: context
  val delegate = ensureSchoolNotificationsInstalled(appContext)?.center ?: return null
  val scopedSettings = FilteredStateFlow(delegate.settings, ::filterNotifySettingsForUi)
  val scopedHealth = FilteredStateFlow(delegate.health, ::filterNotifyHealthForUi)
  val scopedReminders = FilteredStateFlow(delegate.reminders) { list ->
    filterRemindersForStudent(list, studentId)
  }
  val scopedDeliveries = FilteredStateFlow(delegate.deliveries) { list ->
    filterDeliveriesForStudentSession(
      items = list,
      studentId = studentId,
      clearedAtMillis = SchoolNotifySessionGuard.clearedAtMillis(appContext),
    )
  }
  return object : FluidNotifyCenter by delegate {
    override val settings: StateFlow<FluidNotifySettings> = scopedSettings
    override val health: StateFlow<FluidNotifyHealth> = scopedHealth
    override val reminders: StateFlow<List<FluidReminderInfo>> = scopedReminders
    override val deliveries: StateFlow<List<FluidReminderDelivery>> = scopedDeliveries

    override fun cancelReminder(id: String) {
      synchronized(ReminderReconcileLock) {
        if (id.startsWith(SchoolReminderPrefix)) {
          SchoolDismissedReminders.markDismissed(appContext, id)
        }
        delegate.cancelReminder(id)
      }
    }
  }
}

private class FilteredStateFlow<T, R>(
  private val upstream: StateFlow<T>,
  private val transform: (T) -> R,
) : StateFlow<R> {
  override val value: R get() = transform(upstream.value)
  override val replayCache: List<R> get() = listOf(value)
  override suspend fun collect(collector: FlowCollector<R>): Nothing {
    var emitted = false
    var previous: R? = null
    upstream.collect { raw ->
      val next = transform(raw)
      if (!emitted || next != previous) {
        emitted = true
        previous = next
        collector.emit(next)
      }
    }
  }
}

/**
 * Un risultato accettato per avanzare il checkpoint di sincronizzazione: pubblicato subito (o in
 * coda nel rate-gate 4/s) oppure accodato nel riepilogo programmato scelto dall'utente.
 */
internal fun FluidNotifyResult.isAcceptedForCheckpoint(): Boolean =
  this == FluidNotifyResult.Posted || this == FluidNotifyResult.InDigest

internal fun postSchoolMessages(
  context: Context,
  messages: List<FluidNotifyMessage>,
): Result<Unit> {
  if (messages.isEmpty()) return Result.success(Unit)
  val appContext = context.applicationContext ?: context
  val notify = ensureSchoolNotificationsInstalled(appContext)
    ?: return Result.failure(IllegalStateException("Archivio notifiche temporaneamente non disponibile."))
  val manager = appContext.getSystemService(NotificationManager::class.java)
  var allAccepted = true
  var failureReason: String? = null
  // Serializzato su `ShadeMutationLock` insieme ai passaggi di `cancelThread` sul main thread:
  // nessun cleanup rimasto accodato dopo timeout puo' interporsi tra l'avanzamento della generazione
  // e `notify.post(message)` (incluso `enqueueDigest`) per scartare un messaggio appena pubblicato.
  synchronized(ShadeMutationLock) {
    shadeClearGeneration++
    messages.forEach { msg ->
      channelEnableGenerations[msg.channel] = (channelEnableGenerations[msg.channel] ?: 0L) + 1L
    }
    messages.forEach { message ->
      if (!isChannelEffectivelyEnabled(manager, message.channel)) {
        allAccepted = false
        failureReason = "Il canale Android della notifica è disattivato nelle impostazioni di sistema."
        return@forEach
      }
      val result = notify.post(message)
      if (!result.isAcceptedForCheckpoint()) {
        allAccepted = false
        failureReason = when (result) {
          FluidNotifyResult.NotificationsOff -> "Le notifiche sono disattivate nelle impostazioni di sistema."
          FluidNotifyResult.ChannelOff -> "Il canale Android della notifica è disattivato nelle impostazioni di sistema."
          else -> "Invio notifica non riuscito."
        }
      }
    }
  }
  return if (allAccepted) {
    Result.success(Unit)
  } else {
    Result.failure(IllegalStateException(failureReason ?: "Invio notifica non riuscito."))
  }
}

private fun runOnMainBlocking(block: () -> Unit): Boolean {
  val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
  if (mainLooper == null || Looper.myLooper() == mainLooper) {
    block()
    return true
  }
  val latch = CountDownLatch(1)
  val posted = Handler(mainLooper).post {
    try {
      block()
    } finally {
      latch.countDown()
    }
  }
  if (!posted) return false
  return runCatching { latch.await(MainThreadSyncTimeoutMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)
}

internal fun threadsForChannel(channelId: String): List<String> = when (channelId) {
  GradesChannelId -> listOf(GradesThread)
  HomeworkChannelId -> listOf(HomeworkThread)
  AgendaChannelId -> listOf(AssessmentsThread, AgendaHomeworkThread)
  CommunicationsChannelId -> listOf(CommunicationsThread)
  AbsencesChannelId -> listOf(AbsencesThread)
  NotesChannelId -> listOf(NotesThread)
  TestChannelId -> listOf(TestThread)
  else -> emptyList()
}

/**
 * Spegne immediatamente sia le notifiche in tendina sia eventuali notifiche gia' accodate nel
 * riepilogo programmato e i promemoria di una specifica categoria quando l'utente disattiva il
 * relativo interruttore in Impostazioni.
 */
fun cancelSchoolChannelNotifications(context: Context, channelId: String) {
  val appContext = context.applicationContext ?: context
  val threads = threadsForChannel(channelId)
  val (startWipeEpoch, startChannelGeneration) = synchronized(ShadeMutationLock) {
    shadeWipeEpoch to (channelEnableGenerations[channelId] ?: 0L)
  }
  // Registra SEMPRE la categoria appena spenta nella guardia di retry PRIMA di tentare
  // l'installazione, cosi' se il disco torna scrivibile proprio adesso il purge la ripulisce
  // prima che FluidNotify.install() esegua `reminders.restore()`.
  if (channelId != LiveTimetableChannelId) {
    recordPendingDisabledChannels(setOf(channelId))
  }
  val notify = if (channelId == LiveTimetableChannelId) null else tryEnsureSchoolNotifications(appContext)
  if (notify != null) {
    // Esegue sia `notify.cancelThread()` sia `applyShadeCleanupForDisabledChannels()` sul thread
    // principale (lo stesso su cui FluidNotify pubblica tutti i digest): cosi' nessun nuovo figlio
    // di un'altra categoria abilitata puo' interporsi tra lo snapshot dei figli e l'eventuale
    // cancellazione/riscrittura del riepilogo `fluid.digest`.
    val ranOnMain = runOnMainBlocking {
      // Verifica + `notify.cancelThread()` + pulizia tendina nella STESSA sezione critica
      // `ShadeMutationLock`, filtrando `cancelThread` solo su `channelEnableGenerations[channelId]`
      // cosi' un invio su un altro canale (es. Voti) non salta mai il `cancelThread` di Compiti.
      synchronized(ShadeMutationLock) {
        if ((channelEnableGenerations[channelId] ?: 0L) != startChannelGeneration) {
          return@synchronized
        }
        threads.forEach { thread -> runCatching { notify.cancelThread(thread) } }
        runCatching {
          val compat = NotificationManagerCompat.from(appContext)
          LegacyNotificationIdsByChannel[channelId].orEmpty().forEach { compat.cancel(it) }
          val manager = appContext.getSystemService(NotificationManager::class.java) ?: return@runCatching
          applyShadeCleanupForDisabledChannels(
            context = appContext,
            manager = manager,
            disabledChannels = setOf(channelId),
            clearedAtMillis = 0L,
            expectedClearGeneration = startWipeEpoch,
            // A caldo con motore attivo, MAI cancellare direttamente il summary `fluid.digest`
            // quando `activeNotifications` sembra vuoto: un figlio di un'altra categoria abilitata
            // potrebbe essere ancora in coda in NotificationManagerService (Android lo cancellerebbe
            // a cascata). L'eventuale summary orfano viene rimosso da Android stesso e dal gate di
            // `FluidNotify.refreshDigestSummary()`.
            allowCancelEmptyDigestSummary = false,
          )
        }
      }
    }
    if (!ranOnMain) {
      // Fallback su timeout del thread principale: cancella subito solo gli ID storici e i figli del
      // canale spento, lasciando l'aggiornamento del summary `fluid.digest` esclusivamente alla
      // lambda gia' accodata sul thread principale (nessuna cancellazione a cascata concorrente).
      runCatching {
        synchronized(ShadeMutationLock) {
          if ((channelEnableGenerations[channelId] ?: 0L) != startChannelGeneration) {
            return@synchronized
          }
          val compat = NotificationManagerCompat.from(appContext)
          LegacyNotificationIdsByChannel[channelId].orEmpty().forEach { compat.cancel(it) }
          val manager = appContext.getSystemService(NotificationManager::class.java) ?: return@synchronized
          manager.activeNotifications.orEmpty().forEach { sbn ->
            // Lascia intatti i figli di `fluid.digest` per la lambda sul main thread cosi'
            // `notify.cancelThread()` trova `fromDigest` non vuoto e ripulisce il riepilogo.
            if (shouldCancelInTimeoutFallback(sbn.toShadeSnapshot(), channelId)) {
              manager.cancel(sbn.tag, sbn.id)
            }
          }
        }
      }
    }
  } else {
    runCatching {
      val compat = NotificationManagerCompat.from(appContext)
      LegacyNotificationIdsByChannel[channelId].orEmpty().forEach { compat.cancel(it) }
      val manager = appContext.getSystemService(NotificationManager::class.java) ?: return@runCatching
      applyShadeCleanupForDisabledChannels(
        context = appContext,
        manager = manager,
        disabledChannels = setOf(channelId),
        clearedAtMillis = 0L,
        expectedClearGeneration = startWipeEpoch,
      )
    }
  }
  if (notify == null) return
  synchronized(ReminderReconcileLock) {
    if (isChannelCancelStillValid(channelId, startChannelGeneration)) {
      when (channelId) {
        AgendaChannelId -> cancelSchoolRemindersLocked(notify, SchoolAssessmentReminderPrefix)
        HomeworkChannelId -> cancelSchoolRemindersLocked(notify, SchoolHomeworkReminderPrefix)
      }
    }
  }
}

private fun cancelAllIfGenerationMatches(appContext: Context, expectedGeneration: Long) {
  runCatching {
    synchronized(ShadeMutationLock) {
      if (shadeClearGeneration != expectedGeneration) return@synchronized
      val compat = NotificationManagerCompat.from(appContext)
      LegacyNotificationIdsByChannel.values.flatten().forEach { compat.cancel(it) }
      compat.cancelAll()
    }
  }
}

private fun scheduleGuardedCancelAllSweep(appContext: Context, expectedGeneration: Long) {
  val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull() ?: return
  val handler = Handler(mainLooper)
  DigestGateSweepDelaysMs.forEach { delayMs ->
    handler.postDelayed(
      { cancelAllIfGenerationMatches(appContext, expectedGeneration) },
      delayMs,
    )
  }
}

/**
 * Spegne tutte le notifiche scolastiche attive (compresi gli ID storici pre-4.0), la coda del
 * riepilogo programmato, i promemoria pianificati e la Now Bar quando l'utente disattiva
 * l'interruttore generale delle notifiche.
 */
fun cancelAllSchoolNotifications(context: Context) {
  val appContext = context.applicationContext ?: context
  // Prima di qualsiasi retry di installazione, marca tutte le categorie come spente.
  recordPendingDisabledChannels(AllSchoolChannelIds)
  val clearGen = synchronized(ShadeMutationLock) {
    val gen = ++shadeClearGeneration
    shadeWipeEpoch++
    runCatching {
      val compat = NotificationManagerCompat.from(appContext)
      LegacyNotificationIdsByChannel.values.flatten().forEach { compat.cancel(it) }
      compat.cancelAll()
    }
    gen
  }
  // Ancora subito il primo sweep alla prima `cancelAll()`, senza attendere il main thread o i promemoria.
  scheduleGuardedCancelAllSweep(appContext, clearGen)
  val notify = tryEnsureSchoolNotifications(appContext)
  if (notify != null) {
    runOnMainBlocking {
      // Controllo `clearGen` + `notify.cancelThread()` + `cancelAll()` atomicamente dentro
      // `ShadeMutationLock`: nessun `postSchoolMessages()` puo' interporsi tra controllo e cancellazione.
      val stillValid = synchronized(ShadeMutationLock) {
        if (shadeClearGeneration != clearGen) return@synchronized false
        AllSchoolNotificationThreads.forEach { thread -> runCatching { notify.cancelThread(thread) } }
        cancelAllIfGenerationMatches(appContext, clearGen)
        true
      }
      if (stillValid) {
        scheduleGuardedCancelAllSweep(appContext, clearGen)
      }
    }
    synchronized(ReminderReconcileLock) {
      if (isGlobalClearStillValid(clearGen)) {
        cancelSchoolRemindersLocked(notify, SchoolReminderPrefix)
      }
    }
  }
}

/**
 * Pulisce in modo durevole tutte le notifiche scolastiche attive (compresi gli ID storici pre-4.0),
 * la coda del riepilogo programmato, i promemoria pianificati e la memoria delle rimozioni su logout
 * o cambio account, prevenendo qualsiasi fuga di dati fra sessioni anche in caso di terminazione
 * immediata del processo.
 */
fun clearSchoolNotificationsForLogout(context: Context, studentId: String? = null) {
  val appContext = context.applicationContext ?: context
  // Registra il logout su StartupGuardLock PRIMA di ShadeMutationLock per mantenere rigorosamente
  // l'ordine di lock `StartupGuardLock -> ShadeMutationLock` (mai l'inverso).
  recordPendingLogout()
  val clearGen = synchronized(ShadeMutationLock) {
    val gen = ++shadeClearGeneration
    shadeWipeEpoch++
    SchoolNotifySessionGuard.markLoggedOut(
      context = appContext,
      studentId = studentId,
      clearedAtMillis = System.currentTimeMillis(),
    )
    runCatching {
      val compat = NotificationManagerCompat.from(appContext)
      LegacyNotificationIdsByChannel.values.flatten().forEach { compat.cancel(it) }
      compat.cancelAll()
    }
    gen
  }
  // Ancora subito il primo sweep alla prima `cancelAll()`, senza attendere il main thread o i promemoria.
  scheduleGuardedCancelAllSweep(appContext, clearGen)
  val notify = tryEnsureSchoolNotifications(appContext)
  if (notify != null) {
    // Eseguito FUORI da ReminderReconcileLock per impedire qualsiasi deadlock col thread principale
    // se l'utente tocca «Rimuovi» su un promemoria mentre il logout e' in corso.
    runOnMainBlocking {
      // Controllo `clearGen` + `notify.cancelThread()` + `cancelAll()` atomicamente dentro
      // `ShadeMutationLock`: nessun `postSchoolMessages()` della nuova sessione puo' interporsi.
      val stillValid = synchronized(ShadeMutationLock) {
        if (shadeClearGeneration != clearGen) return@synchronized false
        AllSchoolNotificationThreads.forEach { thread ->
          runCatching { notify.cancelThread(thread) }
        }
        cancelAllIfGenerationMatches(appContext, clearGen)
        true
      }
      if (stillValid) {
        scheduleGuardedCancelAllSweep(appContext, clearGen)
      }
    }
  }
  synchronized(ReminderReconcileLock) {
    if (isGlobalClearStillValid(clearGen)) {
      SchoolDismissedReminders.clear(appContext)
      LiveTimetableMemory.clear(appContext)
      if (notify != null) {
        cancelSchoolRemindersLocked(notify, SchoolReminderPrefix)
      }
    }
  }
}

private fun cancelSchoolRemindersLocked(notify: FluidNotify, prefix: String) {
  runCatching {
    notify.reminders.upcoming()
      .filter { it.id.startsWith(prefix) }
      .forEach { reminder -> notify.reminders.cancel(reminder.id) }
  }
}

internal data class PlannedSchoolReminder(
  val id: String,
  val at: LocalDateTime,
  val content: FluidReminderContent,
)

internal data class SchoolReminderPlan(
  /** Promemoria futuri da programmare o aggiornare (mai nel passato). */
  val toSchedule: List<PlannedSchoolReminder> = emptyList(),
  /**
   * Identificativi validi da mantenere se gia' armati (comprende anche la finestra di grazia per
   * promemoria della sera stessa il cui allarme inesatto Android non e' ancora scattato).
   */
  val retainExistingIds: Set<String> = emptySet(),
)

/**
 * Pianifica i promemoria serali per verifiche (giorno prima alle 18:00, orizzonte 14 giorni) e
 * compiti non svolti (giorno prima alle 17:00, orizzonte 7 giorni):
 * - incorpora la data di scadenza nell'id (invariante a fuso orario e ora legale; se il docente
 *   sposta la data nasce un id nuovo e il promemoria viene ripianificato);
 * - esclude i promemoria rimossi dall'utente ([dismissedIds]) **prima** del tetto [maxReminders];
 * - non programma mai istanti passati, ma mantiene in [SchoolReminderPlan.retainExistingIds] i
 *   promemoria gia' armati la cui data di scadenza e' ancora futura (es. alle 17:02 durante la
 *   finestra di consegna di un allarme inesatto delle 17:00).
 */
internal fun planSchoolReminders(
  scope: NotificationScope?,
  agenda: List<AgendaItem>,
  homeworks: List<Homework>,
  preferences: NotificationPreferences,
  now: LocalDateTime,
  dismissedIds: Set<String> = emptySet(),
  maxReminders: Int = DefaultMaxScheduledReminders,
  overrides: List<AgendaCategoryOverrideEntity> = emptyList(),
): SchoolReminderPlan {
  if (!preferences.enabled || scope == null || maxReminders <= 0) return SchoolReminderPlan()
  val today = now.toLocalDate()
  val futureCandidates = mutableListOf<PlannedSchoolReminder>()
  val graceRetainIds = mutableSetOf<String>()
  val rows = applyAgendaCategoryOverrides(mergeHomeworksIntoAgenda(agenda, homeworks), overrides)
    .filterNot { it.done }

  if (preferences.agenda) {
    val maxAssessmentDate = today.plusDays(14)
    rows
      .asSequence()
      .filter { it.category == AgendaCategory.ASSESSMENT }
      .distinctBy { it.id }
      .forEach { item ->
        val date = runCatching { LocalDate.parse(item.date) }.getOrNull() ?: return@forEach
        if (!date.isAfter(today) || date.isAfter(maxAssessmentDate)) return@forEach
        val id = "$SchoolAssessmentReminderPrefix${scope.studentId}:${item.id}:${item.date}"
        if (id in dismissedIds) return@forEach
        val triggerAt = LocalDateTime.of(date.minusDays(1), AssessmentReminderTime)
        if (!triggerAt.isAfter(now)) {
          // Finestra di grazia: l'evento e' ancora futuro (domani) e l'allarme inesatto potrebbe
          // essere in coda in Android — non creare un nuovo allarme tardivo ma non cancellare uno
          // gia' armato.
          graceRetainIds += id
          return@forEach
        }
        val subject = item.subject?.takeIf(String::isNotBlank) ?: item.title.ifBlank { "Verifica" }
        val detail = item.detail?.takeIf(String::isNotBlank) ?: item.subtitle.takeIf(String::isNotBlank)
        futureCandidates += PlannedSchoolReminder(
          id = id,
          at = triggerAt,
          content = FluidReminderContent(
            title = "Verifica domani — $subject",
            text = detail?.take(140) ?: "In programma il ${readableDate(item.date)}.",
            channel = AgendaChannelId,
            open = NotificationDeepLinks.scoped(NotificationDeepLinks.agenda(item.id, item.date), scope),
            thread = AssessmentsThread,
          ),
        )
      }
  }

  if (preferences.homework) {
    val maxHomeworkDate = today.plusDays(7)
    rows
      .asSequence()
      .filter { it.category == AgendaCategory.HOMEWORK }
      .distinctBy { it.id }
      .forEach { item ->
        val due = runCatching { LocalDate.parse(item.date) }.getOrNull() ?: return@forEach
        if (!due.isAfter(today) || due.isAfter(maxHomeworkDate)) return@forEach
        // Il compito conserva id e link originali. Una voce riclassificata si apre in Agenda.
        val taskId = item.id.takeIf { it.startsWith("homework-") }?.removePrefix("homework-")
        val key = taskId ?: "agenda:${item.id}"
        val id = "$SchoolHomeworkReminderPrefix${scope.studentId}:$key:${item.date}"
        if (id in dismissedIds) return@forEach
        val triggerAt = LocalDateTime.of(due.minusDays(1), HomeworkReminderTime)
        if (!triggerAt.isAfter(now)) {
          graceRetainIds += id
          return@forEach
        }
        val subject = item.subject?.takeIf(String::isNotBlank) ?: "Compito"
        val detail = item.title.takeIf(String::isNotBlank)
        val link = if (taskId != null) NotificationDeepLinks.homework(taskId) else NotificationDeepLinks.agenda(item.id, item.date)
        futureCandidates += PlannedSchoolReminder(
          id = id,
          at = triggerAt,
          content = FluidReminderContent(
            title = "Compito per domani — $subject",
            text = detail?.take(140) ?: "Consegna entro il ${readableDate(item.date)}.",
            channel = HomeworkChannelId,
            open = NotificationDeepLinks.scoped(link, scope),
            thread = HomeworkThread,
          ),
        )
      }
  }

  val scheduled = futureCandidates
    .sortedWith(compareBy<PlannedSchoolReminder> { it.at }.thenBy { it.id })
    .take(maxReminders)
  val retainIds = scheduled.mapTo(mutableSetOf()) { it.id } + graceRetainIds
  return SchoolReminderPlan(
    toSchedule = scheduled,
    retainExistingIds = retainIds,
  )
}

internal fun reconcileSchoolReminders(
  context: Context,
  scope: NotificationScope?,
  agenda: List<AgendaItem>?,
  homeworks: List<Homework>?,
  preferences: NotificationPreferences,
  now: LocalDateTime = LocalDateTime.now(),
  zone: ZoneId = ZoneId.systemDefault(),
  overrides: List<AgendaCategoryOverrideEntity> = emptyList(),
) {
  val appContext = context.applicationContext ?: context
  val notify = tryEnsureSchoolNotifications(appContext) ?: return
  synchronized(ReminderReconcileLock) {
    val today = now.toLocalDate()
    SchoolDismissedReminders.pruneExpired(appContext, today)
    val dismissed = SchoolDismissedReminders.readAll(appContext)
    val reminders = notify.reminders
    val existing = reminders.upcoming().filter { it.id.startsWith(SchoolReminderPrefix) }
    // La fonte segue la riga anche quando «Cambia tipo» l'ha spostata sull'altro canale.
    val retained = existing.filter { alarm ->
      val id = alarm.id
      if (scope == null || !preferences.enabled || !reminderBelongsToStudent(id, scope.studentId) ||
        id in dismissed || parseDismissedReminderDate(id)?.isAfter(today) != true
      ) return@filter false
      val assessment = id.startsWith(SchoolAssessmentReminderPrefix)
      if (assessment && !preferences.agenda || !assessment && !preferences.homework) return@filter false
      val fromHomework = if (assessment) {
        id.startsWith("$SchoolAssessmentReminderPrefix${scope.studentId}:homework-")
      } else {
        !id.startsWith("$SchoolHomeworkReminderPrefix${scope.studentId}:agenda:")
      }
      if (fromHomework) homeworks == null else agenda == null
    }.mapTo(mutableSetOf()) { it.id }
    val existingById = existing.associateBy { it.id }
    // Senza Compiti, rispetta anche la scelta esplicita se quel giorno non ha allarmi dubbi.
    val knownAgenda = if (homeworks == null && scope != null) {
      val explicit = overrides.mapTo(mutableSetOf()) { it.agendaItemId }
      agenda.orEmpty().filter { item ->
        item.category != AgendaCategory.HOMEWORK ||
          (item.id in explicit && retained.none { it.endsWith(":${item.date}") }) ||
          "$SchoolHomeworkReminderPrefix${scope.studentId}:agenda:${item.id}:${item.date}" in existingById ||
          "$SchoolAssessmentReminderPrefix${scope.studentId}:${item.id}:${item.date}" in existingById
      }
    } else agenda.orEmpty()
    val plan = planSchoolReminders(
      scope = scope,
      agenda = knownAgenda,
      homeworks = homeworks.orEmpty(),
      preferences = preferences,
      now = now,
      dismissedIds = dismissed,
      maxReminders = DefaultMaxScheduledReminders - retained.size,
      overrides = overrides,
    )

    existing.forEach { current ->
      if (current.id !in retained && current.id !in plan.retainExistingIds) {
        reminders.cancel(current.id)
      }
    }

    plan.toSchedule.forEach { item ->
      val expectedAtMillis = item.at.atZone(zone).toInstant().toEpochMilli()
      val current = existingById[item.id]
      val unchanged = current != null &&
        current.atMillis == expectedAtMillis &&
        current.title == item.content.title &&
        current.text == item.content.text
      if (!unchanged) {
        reminders.schedule(
          id = item.id,
          at = FluidReminderTime.local(item.at),
          content = item.content,
          exact = true,
        )
      }
    }
  }
}

internal fun parseDismissedReminderDate(id: String): LocalDate? {
  val suffix = id.substringAfterLast(':', missingDelimiterValue = "")
  return runCatching { LocalDate.parse(suffix) }.getOrNull()
}

private object SchoolDismissedReminders {
  @Synchronized
  fun markDismissed(context: Context, id: String) {
    runCatching {
      val prefs = context.getSharedPreferences(DismissedRemindersPrefsName, Context.MODE_PRIVATE)
      val next = prefs.getStringSet(DismissedRemindersKey, emptySet()).orEmpty().toMutableSet()
      next += id
      prefs.edit().putStringSet(DismissedRemindersKey, next).commit()
    }
  }

  @Synchronized
  fun readAll(context: Context): Set<String> = runCatching {
    context.getSharedPreferences(DismissedRemindersPrefsName, Context.MODE_PRIVATE)
      .getStringSet(DismissedRemindersKey, emptySet()).orEmpty().toSet()
  }.getOrDefault(emptySet())

  /**
   * Rimuove solo le voci la cui data di scadenza incorporata nell'id e' gia' trascorsa (`< today`):
   * spegnere una categoria per un ciclo di sync o scendere oltre il tetto di 15 non fa mai perdere
   * una rimozione scelta dall'utente.
   */
  @Synchronized
  fun pruneExpired(context: Context, today: LocalDate) {
    runCatching {
      val prefs = context.getSharedPreferences(DismissedRemindersPrefsName, Context.MODE_PRIVATE)
      val stored = prefs.getStringSet(DismissedRemindersKey, emptySet()).orEmpty()
      if (stored.isEmpty()) return
      val kept = stored.filterTo(mutableSetOf()) { id ->
        val date = parseDismissedReminderDate(id)
        date != null && !date.isBefore(today)
      }
      if (kept.size != stored.size) {
        prefs.edit().putStringSet(DismissedRemindersKey, kept).commit()
      }
    }
  }

  @Synchronized
  fun clear(context: Context) {
    runCatching {
      context.getSharedPreferences(DismissedRemindersPrefsName, Context.MODE_PRIVATE)
        .edit()
        .clear()
        .commit()
    }
  }
}

private data class SessionGuardState(
  val loggedOut: Boolean,
  val clearedAtMillis: Long,
  val scrubbedCutoffMillis: Long,
  val purgedStudents: Set<String>,
)

private object SchoolNotifySessionGuard {
  @Synchronized
  fun read(context: Context): SessionGuardState = runCatching {
    val prefs = context.getSharedPreferences(SessionGuardPrefsName, Context.MODE_PRIVATE)
    SessionGuardState(
      loggedOut = prefs.getBoolean(SessionGuardLoggedOutKey, false),
      clearedAtMillis = prefs.getLong(SessionGuardClearedAtKey, 0L),
      scrubbedCutoffMillis = prefs.getLong(SessionGuardScrubbedCutoffKey, 0L),
      purgedStudents = prefs.getStringSet(SessionGuardPurgedStudentsKey, emptySet()).orEmpty().toSet(),
    )
  }.getOrDefault(
    SessionGuardState(loggedOut = false, clearedAtMillis = 0L, scrubbedCutoffMillis = 0L, purgedStudents = emptySet()),
  )

  @Synchronized
  fun clearedAtMillis(context: Context): Long = runCatching {
    context.getSharedPreferences(SessionGuardPrefsName, Context.MODE_PRIVATE)
      .getLong(SessionGuardClearedAtKey, 0L)
  }.getOrDefault(0L)

  @Synchronized
  fun markLoggedOut(context: Context, studentId: String?, clearedAtMillis: Long) {
    runCatching {
      val prefs = context.getSharedPreferences(SessionGuardPrefsName, Context.MODE_PRIVATE)
      val previousCutoff = prefs.getLong(SessionGuardClearedAtKey, 0L)
      val purged = prefs.getStringSet(SessionGuardPurgedStudentsKey, emptySet()).orEmpty().toMutableSet()
      purged += studentId?.takeIf(String::isNotBlank) ?: "*"
      prefs.edit()
        .putBoolean(SessionGuardLoggedOutKey, true)
        .putLong(SessionGuardClearedAtKey, maxOf(previousCutoff, clearedAtMillis))
        .putStringSet(SessionGuardPurgedStudentsKey, purged)
        .commit()
    }
  }

  @Synchronized
  fun markSessionActive(context: Context, studentId: String?): Boolean = runCatching {
    val prefs = context.getSharedPreferences(SessionGuardPrefsName, Context.MODE_PRIVATE)
    val loggedOut = prefs.getBoolean(SessionGuardLoggedOutKey, false)
    val purged = prefs.getStringSet(SessionGuardPurgedStudentsKey, emptySet()).orEmpty()
    val cleanStudent = studentId?.takeIf(String::isNotBlank)
    val removeSelf = cleanStudent != null && cleanStudent in purged
    if (loggedOut || removeSelf) {
      val editor = prefs.edit().putBoolean(SessionGuardLoggedOutKey, false)
      if (removeSelf) {
        editor.putStringSet(SessionGuardPurgedStudentsKey, purged - cleanStudent!!)
      }
      editor.commit()
    }
    loggedOut
  }.getOrDefault(false)

  @Synchronized
  fun markScrubbed(context: Context, scrubbedCutoffMillis: Long) {
    runCatching {
      val prefs = context.getSharedPreferences(SessionGuardPrefsName, Context.MODE_PRIVATE)
      val prev = prefs.getLong(SessionGuardScrubbedCutoffKey, 0L)
      prefs.edit()
        .remove(SessionGuardPurgedStudentsKey)
        .putLong(SessionGuardScrubbedCutoffKey, maxOf(prev, scrubbedCutoffMillis))
        .commit()
    }
  }
}

// --- Costruttori puri dei messaggi `FluidNotifyMessage` --------------------------------------------------------------

internal fun buildGradeNotificationMessages(
  changes: GradeNotificationChanges,
  scope: NotificationScope?,
): List<FluidNotifyMessage> {
  val total = changes.newItems.size + changes.updatedItems.size
  if (total == 0) return emptyList()
  val studentTag = scope?.studentId.orEmpty()
  if (total <= MaxIndividualMessagesPerBatch) {
    return buildList {
      changes.newItems.forEach { grade ->
        add(
          FluidNotifyMessage(
            id = "grade:$studentTag:${grade.id}:new",
            channel = GradesChannelId,
            title = "Nuovo voto — ${grade.subject}",
            text = formatGradeBody(grade),
            thread = GradesThread,
            open = NotificationDeepLinks.scoped(NotificationDeepLinks.grades(grade.id), scope),
            urgent = true,
            sensitive = true,
          ),
        )
      }
      changes.updatedItems.forEach { grade ->
        add(
          FluidNotifyMessage(
            id = "grade:$studentTag:${grade.id}:upd",
            channel = GradesChannelId,
            title = "Voto aggiornato — ${grade.subject}",
            text = formatGradeBody(grade),
            thread = GradesThread,
            open = NotificationDeepLinks.scoped(NotificationDeepLinks.grades(grade.id), scope),
            urgent = true,
            sensitive = true,
          ),
        )
      }
    }
  }

  val title = when {
    changes.newItems.isNotEmpty() && changes.updatedItems.isNotEmpty() -> {
      val newLabel = if (changes.newItems.size == 1) "1 nuovo voto" else "${changes.newItems.size} nuovi voti"
      val updatedLabel = if (changes.updatedItems.size == 1) "1 voto aggiornato" else "${changes.updatedItems.size} voti aggiornati"
      "$newLabel e $updatedLabel"
    }
    changes.newItems.isNotEmpty() -> "${changes.newItems.size} nuovi voti"
    else -> "${changes.updatedItems.size} voti aggiornati"
  }
  val lines = buildList {
    changes.newItems.sortedByDescending { it.date }.forEach { grade ->
      add("${gradeEmoji(grade.numericValue)} ${grade.valueLabel} · ${grade.subject}")
    }
    changes.updatedItems.sortedByDescending { it.date }.forEach { grade ->
      add("Aggiornato: ${gradeEmoji(grade.numericValue)} ${grade.valueLabel} · ${grade.subject}")
    }
  }
  val batchTag = (changes.newItems.map { "n:${it.id}" } + changes.updatedItems.map { "u:${it.id}" })
    .sorted()
    .joinToString(",")
    .hashCode()
    .toUInt()
    .toString(16)
  return listOf(
    FluidNotifyMessage(
      id = "grades-batch:$studentTag:$batchTag",
      channel = GradesChannelId,
      title = title,
      text = lines.take(6).joinToString("\n"),
      thread = GradesThread,
      open = NotificationDeepLinks.scoped(NotificationDeepLinks.grades(), scope),
      urgent = true,
      sensitive = true,
    ),
  )
}

private fun formatGradeBody(grade: Grade): String = buildList {
  val emoji = gradeEmoji(grade.numericValue)
  val typeSuffix = grade.type.takeIf(String::isNotBlank)?.let { " ($it)" }.orEmpty()
  add("$emoji ${grade.valueLabel}$typeSuffix · ${readableDate(grade.date)}")
  grade.description?.takeIf(String::isNotBlank)?.let { add(it) }
  grade.notes?.takeIf(String::isNotBlank)?.let { add("Note: $it") }
  grade.teacher?.takeIf(String::isNotBlank)?.let { add(it) }
}.joinToString("\n")

internal fun buildAgendaNotificationMessages(
  assessments: List<AgendaItem>,
  homeworks: List<AgendaItem>,
  scope: NotificationScope?,
): List<FluidNotifyMessage> {
  val studentTag = scope?.studentId.orEmpty()
  val messages = mutableListOf<FluidNotifyMessage>()

  if (assessments.isNotEmpty()) {
    if (assessments.size <= MaxIndividualMessagesPerBatch) {
      assessments.sortedBy { it.date }.forEach { item ->
        val subject = item.subject?.takeIf(String::isNotBlank) ?: item.title
        val detail = item.detail?.takeIf(String::isNotBlank) ?: item.subtitle
        messages += FluidNotifyMessage(
          id = "agenda-assessment:$studentTag:${item.id}",
          channel = AgendaChannelId,
          title = "Verifica — $subject",
          text = buildList {
            if (detail.isNotBlank()) add(detail.take(180))
            add("Data: ${readableDate(item.date)}")
          }.joinToString("\n"),
          thread = AssessmentsThread,
          open = NotificationDeepLinks.scoped(NotificationDeepLinks.agenda(item.id, item.date), scope),
          urgent = true,
        )
      }
    } else {
      val batchTag = assessments.map { it.id }.sorted().joinToString(",").hashCode().toUInt().toString(16)
      messages += FluidNotifyMessage(
        id = "agenda-assessments-batch:$studentTag:$batchTag",
        channel = AgendaChannelId,
        title = "${assessments.size} verifiche in agenda",
        text = assessments.sortedBy { it.date }.take(6).joinToString("\n") { item ->
          "${item.subject ?: item.title} · ${readableDate(item.date)}"
        },
        thread = AssessmentsThread,
        open = NotificationDeepLinks.scoped(NotificationDeepLinks.agenda(date = LocalDate.now().toString()), scope),
        urgent = true,
      )
    }
  }

  if (homeworks.isNotEmpty()) {
    if (homeworks.size <= MaxIndividualMessagesPerBatch) {
      homeworks.sortedBy { it.date }.forEach { item ->
        val subject = item.subject?.takeIf(String::isNotBlank) ?: item.title
        val detail = item.detail?.takeIf(String::isNotBlank) ?: item.subtitle
        messages += FluidNotifyMessage(
          id = "agenda-hw:$studentTag:${item.id}",
          channel = AgendaChannelId,
          title = "Compito da agenda — $subject",
          text = buildList {
            if (detail.isNotBlank()) add(detail.take(180))
            add("Entro: ${readableDate(item.date)}")
          }.joinToString("\n"),
          thread = AgendaHomeworkThread,
          open = NotificationDeepLinks.scoped(NotificationDeepLinks.agenda(item.id, item.date), scope),
          urgent = false,
        )
      }
    } else {
      val batchTag = homeworks.map { it.id }.sorted().joinToString(",").hashCode().toUInt().toString(16)
      messages += FluidNotifyMessage(
        id = "agenda-hw-batch:$studentTag:$batchTag",
        channel = AgendaChannelId,
        title = "${homeworks.size} compiti aggiunti in agenda",
        text = homeworks.sortedBy { it.date }.take(6).joinToString("\n") { item ->
          "${item.subject ?: item.title} · ${readableDate(item.date)}"
        },
        thread = AgendaHomeworkThread,
        open = NotificationDeepLinks.scoped(NotificationDeepLinks.agenda(date = LocalDate.now().toString()), scope),
        urgent = false,
      )
    }
  }

  return messages
}

internal fun buildHomeworkNotificationMessages(
  newItems: List<Homework>,
  scope: NotificationScope?,
): List<FluidNotifyMessage> {
  if (newItems.isEmpty()) return emptyList()
  val studentTag = scope?.studentId.orEmpty()
  if (newItems.size <= MaxIndividualMessagesPerBatch) {
    return newItems.sortedBy { it.dueDate }.map { hw ->
      val desc = hw.description.ifBlank { "Nessuna descrizione." }
      FluidNotifyMessage(
        id = "homework:$studentTag:${hw.id}",
        channel = HomeworkChannelId,
        title = "Nuovo compito — ${hw.subject}",
        text = "${desc.take(180)}\nConsegna entro: ${readableDate(hw.dueDate)}",
        thread = HomeworkThread,
        open = NotificationDeepLinks.scoped(NotificationDeepLinks.homework(hw.id), scope),
        urgent = false,
      )
    }
  }
  val batchTag = newItems.map { it.id }.sorted().joinToString(",").hashCode().toUInt().toString(16)
  return listOf(
    FluidNotifyMessage(
      id = "homework-batch:$studentTag:$batchTag",
      channel = HomeworkChannelId,
      title = "${newItems.size} nuovi compiti",
      text = newItems.sortedBy { it.dueDate }.take(6).joinToString("\n") { hw ->
        "${hw.subject} · entro ${readableDate(hw.dueDate)}"
      },
      thread = HomeworkThread,
      open = NotificationDeepLinks.scoped(NotificationDeepLinks.homework(), scope),
      urgent = false,
    ),
  )
}

internal fun buildCommunicationNotificationMessages(
  newItems: List<Communication>,
  scope: NotificationScope?,
): List<FluidNotifyMessage> {
  if (newItems.isEmpty()) return emptyList()
  val studentTag = scope?.studentId.orEmpty()
  if (newItems.size <= MaxIndividualMessagesPerBatch) {
    return newItems.sortedByDescending { it.date }.map { comm ->
      val preview = comm.contentPreview.ifBlank { comm.title }
      val senderLabel = comm.sender.ifBlank { null }
      val body = buildList {
        if (senderLabel != null) add("Mittente: $senderLabel")
        add(preview.take(240))
        if (comm.needsAck) add("Chiede la firma.")
        if (comm.needsReply) add("Richiede risposta.")
      }.joinToString("\n")
      FluidNotifyMessage(
        id = "comm:$studentTag:${comm.id}:${comm.pubId}",
        channel = CommunicationsChannelId,
        title = comm.title.ifBlank { "Nuova comunicazione" },
        text = body,
        thread = CommunicationsThread,
        open = NotificationDeepLinks.scoped(NotificationDeepLinks.communications(comm.pubId, comm.evtCode), scope),
        urgent = false,
      )
    }
  }
  val batchTag = newItems.map { "${it.id}:${it.pubId}" }.sorted().joinToString(",").hashCode().toUInt().toString(16)
  return listOf(
    FluidNotifyMessage(
      id = "comm-batch:$studentTag:$batchTag",
      channel = CommunicationsChannelId,
      title = "${newItems.size} nuove comunicazioni",
      text = newItems.sortedByDescending { it.date }.take(6).joinToString("\n") { comm ->
        "${comm.title.take(60)} · ${readableDate(comm.date)}"
      },
      thread = CommunicationsThread,
      open = NotificationDeepLinks.scoped(NotificationDeepLinks.communications(), scope),
      urgent = false,
    ),
  )
}

/**
 * Una registrazione e' nuova per id e data, non per tipo: fino alla 8.0.0-beta.1 ritardi e uscite erano salvati come
 * assenze, e il primo aggiornamento che li legge bene non deve riannunciare quelli di tutto l'anno.
 */
internal fun absencesToNotify(before: List<AbsenceRecord>, after: List<AbsenceRecord>): List<AbsenceRecord> =
  after.filterNot { candidate -> before.any { it.id == candidate.id && it.date == candidate.date } }

internal fun buildAbsenceNotificationMessages(
  newItems: List<AbsenceRecord>,
  scope: NotificationScope?,
): List<FluidNotifyMessage> {
  if (newItems.isEmpty()) return emptyList()
  val studentTag = scope?.studentId.orEmpty()
  if (newItems.size <= MaxIndividualMessagesPerBatch) {
    return newItems.sortedByDescending { it.date }.map { record ->
      val label = schoolAbsenceLabel(record)
      val late = record.type == AbsenceType.LATE
      val statusLine = if (!record.justified) "Da giustificare" else if (late) "Giustificato" else "Giustificata"
      val justifyNote = if (!record.justified && record.canJustify) "\nRicordati di presentare la giustifica." else ""
      FluidNotifyMessage(
        id = "absence:$studentTag:${record.id}:${record.date}:${record.type.name}",
        channel = AbsencesChannelId,
        title = if (late) "$label registrato" else "$label registrata",
        text = "$label del ${readableDate(record.date)} · $statusLine$justifyNote",
        thread = AbsencesThread,
        open = NotificationDeepLinks.scoped(NotificationDeepLinks.absences(record.id), scope),
        urgent = true,
        sensitive = true,
      )
    }
  }
  val batchTag = newItems.map { "${it.id}:${it.date}" }.sorted().joinToString(",").hashCode().toUInt().toString(16)
  return listOf(
    FluidNotifyMessage(
      id = "absences-batch:$studentTag:$batchTag",
      channel = AbsencesChannelId,
      title = "${newItems.size} nuovi eventi presenze",
      text = newItems.sortedByDescending { it.date }.take(6).joinToString("\n") { record ->
        val mark = if (record.justified) "✓" else "!"
        "$mark ${schoolAbsenceLabel(record)} · ${readableDate(record.date)}"
      },
      thread = AbsencesThread,
      open = NotificationDeepLinks.scoped(NotificationDeepLinks.absences(), scope),
      urgent = true,
      sensitive = true,
    ),
  )
}

/** Una nota e' nuova per id: se cambiano l'etichetta o la gravita' che le da' l'app, non si annuncia di nuovo. */
internal fun notesToNotify(before: List<Note>, after: List<Note>): List<Note> =
  after.filterNot { candidate -> before.any { it.id == candidate.id } }

internal fun buildNoteNotificationMessages(
  newItems: List<Note>,
  scope: NotificationScope?,
): List<FluidNotifyMessage> {
  if (newItems.isEmpty()) return emptyList()
  val studentTag = scope?.studentId.orEmpty()
  if (newItems.size <= MaxIndividualMessagesPerBatch) {
    return newItems.sortedByDescending { it.date }.map { note ->
      val body = buildList {
        if (note.categoryLabel.isNotBlank()) add("Categoria: ${note.categoryLabel}")
        if (note.author.isNotBlank()) add("Autore: ${note.author}")
        add(note.contentPreview.ifBlank { note.title }.take(240))
      }.joinToString("\n")
      FluidNotifyMessage(
        id = "note:$studentTag:${note.id}",
        channel = NotesChannelId,
        title = note.title.ifBlank { "Nuova annotazione" },
        text = body,
        thread = NotesThread,
        open = NotificationDeepLinks.scoped(NotificationDeepLinks.notes(note.id, note.categoryCode), scope),
        urgent = false,
        sensitive = true,
      )
    }
  }
  val batchTag = newItems.map { it.id }.sorted().joinToString(",").hashCode().toUInt().toString(16)
  return listOf(
    FluidNotifyMessage(
      id = "notes-batch:$studentTag:$batchTag",
      channel = NotesChannelId,
      title = "${newItems.size} nuove annotazioni",
      text = newItems.sortedByDescending { it.date }.take(6).joinToString("\n") { note ->
        "${note.title.take(50)} · ${note.author}"
      },
      thread = NotesThread,
      open = NotificationDeepLinks.scoped(NotificationDeepLinks.notes(), scope),
      urgent = false,
      sensitive = true,
    ),
  )
}

internal fun buildTestNotificationMessage(
  channelId: String,
  today: LocalDate = LocalDate.now(),
): FluidNotifyMessage = when (channelId) {
  GradesChannelId -> FluidNotifyMessage(
    id = "test:$GradesChannelId",
    channel = GradesChannelId,
    title = "Nuovo voto — Matematica",
    text = "${gradeEmoji(7.5)} 7.5 (Scritto) · ${readableDate(today.toString())}\nBuona padronanza degli argomenti trattati.",
    thread = GradesThread,
    open = NotificationDeepLinks.grades(),
    urgent = true,
    sensitive = true,
  )
  HomeworkChannelId -> {
    val dueFormatted = readableDate(today.plusDays(3).toString())
    FluidNotifyMessage(
      id = "test:$HomeworkChannelId",
      channel = HomeworkChannelId,
      title = "Nuovo compito — Matematica",
      text = "Esercizi pagina 142, da 1 a 15.\nConsegna entro: $dueFormatted",
      thread = HomeworkThread,
      open = NotificationDeepLinks.homework(),
      urgent = true,
    )
  }
  AgendaChannelId -> {
    val dateFormatted = readableDate(today.plusDays(5).toString())
    FluidNotifyMessage(
      id = "test:$AgendaChannelId",
      channel = AgendaChannelId,
      title = "Verifica — Matematica",
      text = "Verifica scritta su funzioni e limiti.\nData: $dateFormatted",
      thread = AssessmentsThread,
      open = NotificationDeepLinks.agenda(date = today.toString()),
      urgent = true,
    )
  }
  CommunicationsChannelId -> FluidNotifyMessage(
    id = "test:$CommunicationsChannelId",
    channel = CommunicationsChannelId,
    title = "Nuova comunicazione",
    text = "Mittente: Segreteria Didattica\nRiunione genitori programmata alle ore 17:00 in aula magna.",
    thread = CommunicationsThread,
    open = NotificationDeepLinks.communications(),
    urgent = true,
  )
  AbsencesChannelId -> FluidNotifyMessage(
    id = "test:$AbsencesChannelId",
    channel = AbsencesChannelId,
    title = "Assenza registrata",
    text = "Assenza del ${readableDate(today.minusDays(1).toString())} · Da giustificare\nRicordati di presentare la giustifica.",
    thread = AbsencesThread,
    open = NotificationDeepLinks.absences(),
    urgent = true,
    sensitive = true,
  )
  NotesChannelId -> FluidNotifyMessage(
    id = "test:$NotesChannelId",
    channel = NotesChannelId,
    title = "Nuova annotazione",
    text = "Categoria: Condotta\nAutore: Prof. Rossi\nNota disciplinare di prova.",
    thread = NotesThread,
    open = NotificationDeepLinks.notes(),
    urgent = true,
    sensitive = true,
  )
  else -> FluidNotifyMessage(
    id = "test:$TestChannelId",
    channel = TestChannelId,
    title = "Classeviva Expressive",
    text = "Notifica di test inviata correttamente tramite il centro notifiche.",
    thread = TestThread,
    open = NotificationDeepLinks.settings(),
    urgent = true,
  )
}

private fun schoolAbsenceLabel(record: AbsenceRecord): String = when (record.type) {
  AbsenceType.ABSENCE -> "Assenza"
  AbsenceType.LATE -> "Ritardo"
  AbsenceType.EXIT -> "Uscita anticipata"
}
