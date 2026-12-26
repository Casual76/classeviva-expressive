package dev.antigravity.classevivaexpressive.core.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.antigravity.classevivaexpressive.core.data.external.ExternalDashboardInvalidator
import dev.antigravity.classevivaexpressive.core.data.notifications.AbsencesCacheSection
import dev.antigravity.classevivaexpressive.core.data.notifications.AgendaCacheSection
import dev.antigravity.classevivaexpressive.core.data.notifications.CommunicationsCacheSection
import dev.antigravity.classevivaexpressive.core.data.notifications.GradesCacheSection
import dev.antigravity.classevivaexpressive.core.data.notifications.HomeworkCacheSection
import dev.antigravity.classevivaexpressive.core.data.notifications.LessonsCacheSection
import dev.antigravity.classevivaexpressive.core.data.notifications.NotesCacheSection
import dev.antigravity.classevivaexpressive.core.data.notifications.NotificationScope
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncNotificationDispatcher
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncSnapshotPayloads
import dev.antigravity.classevivaexpressive.core.data.notifications.decodeNotificationCheckpoint
import dev.antigravity.classevivaexpressive.core.data.notifications.encodeNotificationCheckpoint
import dev.antigravity.classevivaexpressive.core.data.notifications.notificationCheckpointCacheKey
import dev.antigravity.classevivaexpressive.core.data.notifications.reconcileAccessExpiredNotice
import dev.antigravity.classevivaexpressive.core.data.notifications.withSchoolNotificationDeliveryLock
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkDedicatedSection
import dev.antigravity.classevivaexpressive.core.data.repository.PeriodsSection
import dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

private const val ConsecutiveFailuresKey = "consecutive_failures"
private const val MaintenanceIntervalMillis: Long = 24L * 60L * 60L * 1000L
private const val TimetableMaxAgeMillis: Long = 24L * 60L * 60L * 1000L
private val CacheJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

@HiltWorker
class SchoolSyncWorker @AssistedInject constructor(
  @Assisted appContext: Context,
  @Assisted workerParams: WorkerParameters,
  private val sessionStore: SessionStore,
  private val settingsStore: SettingsStore,
  private val schoolYearStore: SchoolYearStore,
  private val snapshotCacheDao: SnapshotCacheDao,
  private val syncCoordinator: SchoolSyncCoordinator,
  private val notificationDispatcher: SyncNotificationDispatcher,
  private val timetableTemplateStore: TimetableTemplateStore,
  private val lessonsRepository: LessonsRepository,
  private val externalDashboardInvalidators: Set<@JvmSuppressWildcards ExternalDashboardInvalidator>,
) : CoroutineWorker(appContext, workerParams) {

  /**
   * La scadenza dell'accesso puo' arrivare a meta' giro, e con l'app aperta MainViewModel annulla proprio questo lavoro:
   * l'avviso si guarda alla fine comunque sia andata, perche' un altro giro non ci sara'.
   */
  override suspend fun doWork(): Result = try {
    synchronize()
  } finally {
    withContext(NonCancellable) { runCatching { reconcileAccessNotice() } }
  }

  private suspend fun reconcileAccessNotice() {
    val captured = sessionStore.captureAuthSnapshot()
    val rest = captured.snapshot?.authenticationState?.rest ?: return
    val settings = settingsStore.settings.first()
    // Un accesso o un'uscita nel frattempo cambiano il lease: l'avviso e' gia' stato tolto e non deve tornare.
    sessionStore.accountGuard.withCurrentAccount(captured.lease, requireReady = false) {
      reconcileAccessExpiredNotice(
        applicationContext,
        rest,
        allowed = settings.periodicSyncEnabled && settings.notificationPreferences.enabled,
      )
    }
  }

  private suspend fun synchronize(): Result {
    if (sessionStore.captureAuthSnapshot().storageUnavailable && !sessionStore.retryLoad()) {
      return Result.retry()
    }
    val work = runCatching { sessionStore.captureAccountWork() }.getOrNull() ?: return Result.success()
    var consecutiveFailures = inputData.getInt(ConsecutiveFailuresKey, 0)
    try {
      withAccountWork(work) {
        val settings = settingsStore.settings.first()
        if (!settings.periodicSyncEnabled) {
          sessionStore.commitAccountWork(work) { SyncWorkScheduler.cancel(applicationContext) }
          return@withAccountWork
        }
        val student = work.session.studentId
        val scope = NotificationScope(student, schoolYearStore.currentSchoolYearRef().id)
        val checkpointKey = notificationCheckpointCacheKey(scope)
        suspend fun checkpoint() = decodeNotificationCheckpoint(snapshotCacheDao.getByKey(checkpointKey)?.payload)
          ?.takeIf { it.scope == scope }
        // Al primo giro anche un ripristino durante la rete deve poter aggiornare il riferimento.
        if (checkpoint() == null) sessionStore.commitAccountWork(work) {
          if (checkpoint() == null) {
            val initial = capturePayloads(student)
            if (initial.scope == scope) snapshotCacheDao.upsert(
              SnapshotCacheEntity(checkpointKey, encodeNotificationCheckpoint(initial), System.currentTimeMillis()),
            )
          }
        }
        val fastSections = BackgroundSyncPolicy.fastSections(settings.notificationPreferences)
        var tooManyRequests = false
        if (fastSections.isNotEmpty()) {
          val status = syncCoordinator.refreshCurrentSchoolYearForNotifications(
            force = true, sections = fastSections, mode = BackgroundSyncMode.FAST,
          )
          tooManyRequests = status.tooManyRequests
          consecutiveFailures = status.nextFastFailureCount(consecutiveFailures, fastSections)
        } else consecutiveFailures = 0
        // The notification checkpoint is independent of UI/maintenance cache writes. Even if this
        // network attempt failed, a completed foreground refresh may have left undelivered changes.
        // Capture current payloads INSIDE accountGuard + withSchoolNotificationDeliveryLock so a
        // concurrent manual refresh cannot interleave and be overwritten by an older snapshot.
        sessionStore.commitAccountWork(work) {
          withSchoolNotificationDeliveryLock {
            val current = capturePayloads(work.session.studentId)
            if (current.scope == scope) {
              // Il ripristino o un altro giro può aver riconosciuto altri voti nel frattempo.
              val acknowledged = notificationDispatcher.dispatch(previous = checkpoint() ?: current, current = current)
              snapshotCacheDao.upsert(
                SnapshotCacheEntity(
                  cacheKey = checkpointKey,
                  payload = encodeNotificationCheckpoint(acknowledged),
                  updatedAtEpochMillis = System.currentTimeMillis(),
                ),
              )
            }
          }
        }
        // Dopo un 429 il giro finisce qui: restano le notifiche gia' in casa, non altre richieste.
        if (!tooManyRequests && maintenanceDue(work.session.studentId)) {
          val maintenanceSections = BackgroundSyncPolicy.maintenanceSections()
          val status = syncCoordinator.refreshCurrentSchoolYearMaintenance(force = true)
          if (status.tooManyRequests) consecutiveFailures = inputData.getInt(ConsecutiveFailuresKey, 0) + 1
          if (status.shouldAdvanceMaintenanceWindow(maintenanceSections)) markMaintenanceCompleted(work)
          if (status.state == SyncState.IDLE) regenerateTemplateIfStale()
        }
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      consecutiveFailures += 1
    }
    // Reads may suspend; admission is checked again when each external effect is actually made.
    try {
      sessionStore.commitAccountWork(work) { notifyExternalDashboardInvalidators() }
      val enabled = settingsStore.settings.first().periodicSyncEnabled
      val closedDay = closedSchoolDay(work.session.studentId)
      if (enabled) sessionStore.commitAccountWork(work) {
        SyncWorkScheduler.closedDay = closedDay
        SyncWorkScheduler.scheduleNext(applicationContext, consecutiveFailures)
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      // Logout, terminal authentication rejection, or a newer account owns these effects now.
    }
    return Result.success()
  }

  private suspend fun maintenanceDue(studentId: String): Boolean {
    val currentYear = schoolYearStore.currentSchoolYearRef()
    val lastCompletedAt = snapshotCacheDao.getByKey(maintenanceCacheKey(studentId, currentYear.id))?.updatedAtEpochMillis
      ?: return true
    return System.currentTimeMillis() - lastCompletedAt > MaintenanceIntervalMillis
  }

  private suspend fun markMaintenanceCompleted(work: AccountWork) {
    val studentId = work.session.studentId
    val currentYear = schoolYearStore.currentSchoolYearRef()
    sessionStore.commitAccountWork(work) { snapshotCacheDao.upsert(
      SnapshotCacheEntity(
        cacheKey = maintenanceCacheKey(studentId, currentYear.id),
        payload = "{}",
        updatedAtEpochMillis = System.currentTimeMillis(),
      ),
    ) }
  }

  /** Oggi, se la copia salvata dice che la scuola è chiusa. */
  private suspend fun closedSchoolDay(studentId: String): LocalDate? {
    val year = schoolYearStore.currentSchoolYearRef()
    val today = SyncWorkScheduler.today()
    val closed = BackgroundSyncPolicy.isSchoolClosed(
      day = today,
      periods = cachedList(studentId, PeriodsSection, year),
      agenda = cachedList(studentId, AgendaCacheSection, year),
      lessons = { cachedList(studentId, LessonsCacheSection, year) },
    )
    return today.takeIf { closed }
  }

  private suspend inline fun <reified T> cachedList(studentId: String, section: String, year: SchoolYearRef): List<T> =
    runCatching {
      snapshotCacheDao.getByKey(yearScopedCacheKey(studentId, section, year))
        ?.let { CacheJson.decodeFromString<List<T>>(it.payload) }
    }.getOrNull().orEmpty()

  private suspend fun regenerateTemplateIfStale() {
    val schoolYearId = schoolYearStore.currentSchoolYearRef().id
    val stored = timetableTemplateStore.observeTemplate(schoolYearId).first()
    val ageMs = System.currentTimeMillis() - stored.lastComputedAt
    val isStale = stored.lastComputedAt == 0L || ageMs > TimetableMaxAgeMillis
    if (isStale) {
      lessonsRepository.regenerateTimetableTemplate()
    }
  }

  private suspend fun capturePayloads(studentId: String): SyncSnapshotPayloads {
    val currentYear = schoolYearStore.currentSchoolYearRef()
    return SyncSnapshotPayloads(
      scope = NotificationScope(studentId, currentYear.id),
      homeworks = snapshotCacheDao.getByKey(yearScopedCacheKey(studentId, HomeworkCacheSection, currentYear))?.payload,
      dedicatedHomeworks = snapshotCacheDao.getByKey(yearScopedCacheKey(studentId, HomeworkDedicatedSection, currentYear))?.payload,
      communications = snapshotCacheDao.getByKey(yearScopedCacheKey(studentId, CommunicationsCacheSection, currentYear))?.payload,
      absences = snapshotCacheDao.getByKey(yearScopedCacheKey(studentId, AbsencesCacheSection, currentYear))?.payload,
      grades = snapshotCacheDao.getByKey(yearScopedCacheKey(studentId, GradesCacheSection, currentYear))?.payload,
      agenda = snapshotCacheDao.getByKey(yearScopedCacheKey(studentId, AgendaCacheSection, currentYear))?.payload,
      notes = snapshotCacheDao.getByKey(yearScopedCacheKey(studentId, NotesCacheSection, currentYear))?.payload,
      lessons = snapshotCacheDao.getByKey(yearScopedCacheKey(studentId, LessonsCacheSection, currentYear))?.payload,
    )
  }

  companion object {
    const val UniqueWorkName = "classeviva-expressive-periodic-sync"
  }

  private suspend fun notifyExternalDashboardInvalidators() {
    externalDashboardInvalidators.forEach { invalidator ->
      runCatching { invalidator.invalidateDashboard() }
    }
  }
}

object SyncWorkScheduler {
  /** Il giorno in cui l'ultimo giro ha trovato la scuola chiusa. Vale solo per quel giorno. */
  @Volatile internal var closedDay: LocalDate? = null

  /** Il giorno di oggi, sostituibile nelle prove. */
  internal var today: () -> LocalDate = LocalDate::now

  fun schedule(context: Context) {
    enqueue(context, ExistingWorkPolicy.REPLACE, consecutiveFailures = 0)
  }

  internal fun scheduleNext(context: Context, consecutiveFailures: Int) {
    enqueue(context, ExistingWorkPolicy.APPEND_OR_REPLACE, consecutiveFailures)
  }

  private fun enqueue(
    context: Context,
    policy: ExistingWorkPolicy,
    consecutiveFailures: Int,
  ) {
    val delayMinutes = BackgroundSyncPolicy.delayMinutes(
      consecutiveFailures = consecutiveFailures,
      schoolClosed = closedDay == today(),
    )
    val request = OneTimeWorkRequestBuilder<SchoolSyncWorker>()
      .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
      .setInputData(workDataOf(ConsecutiveFailuresKey to consecutiveFailures))
      .setConstraints(
        Constraints.Builder()
          .setRequiredNetworkType(NetworkType.CONNECTED)
          .build(),
      )
      .build()
    WorkManager.getInstance(context).enqueueUniqueWork(
      SchoolSyncWorker.UniqueWorkName,
      policy,
      request,
    )
  }

  fun cancel(context: Context) {
    // Era della scuola di chi esce: chi entra dopo può averne un'altra, aperta.
    closedDay = null
    WorkManager.getInstance(context).cancelUniqueWork(SchoolSyncWorker.UniqueWorkName)
  }
}

private fun maintenanceCacheKey(studentId: String, schoolYearId: String): String =
  "$studentId::$schoolYearId::background_maintenance"

private fun SyncStatus.nextFastFailureCount(current: Int, attemptedSections: Set<String>): Int {
  if (state == SyncState.IDLE) return 0
  // Un giro fermato da un 429 non e' riuscito a meta': azzerare qui farebbe ripartire subito al ritmo pieno.
  if (tooManyRequests) return current + 1
  val hasSuccessfulSection = attemptedSections.any { section -> section !in failedSections }
  if (state == SyncState.PARTIAL && hasSuccessfulSection) return 0
  return current + 1
}

private fun SyncStatus.shouldAdvanceMaintenanceWindow(attemptedSections: Set<String>): Boolean {
  if (state == SyncState.IDLE) return true
  // La finestra limita il traffico. Con un 429 reale non ripetere il giro prima delle 24 ore.
  // Una pausa già attiva restituisce ERROR, senza aver iniziato la manutenzione.
  if (tooManyRequests) return state == SyncState.PARTIAL
  return state == SyncState.PARTIAL && attemptedSections.any { section -> section !in failedSections }
}
