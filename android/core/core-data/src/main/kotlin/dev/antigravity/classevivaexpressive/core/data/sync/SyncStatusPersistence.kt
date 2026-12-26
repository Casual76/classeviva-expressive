package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.data.repository.AbsencesSection
import dev.antigravity.classevivaexpressive.core.data.repository.AgendaSection
import dev.antigravity.classevivaexpressive.core.data.repository.CommunicationsSection
import dev.antigravity.classevivaexpressive.core.data.repository.DocumentsSection
import dev.antigravity.classevivaexpressive.core.data.repository.GradesSection
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkSection
import dev.antigravity.classevivaexpressive.core.data.repository.LessonsSection
import dev.antigravity.classevivaexpressive.core.data.repository.MaterialsSection
import dev.antigravity.classevivaexpressive.core.data.repository.NotesSection
import dev.antigravity.classevivaexpressive.core.data.repository.PeriodsSection
import dev.antigravity.classevivaexpressive.core.data.repository.ProfileSection
import dev.antigravity.classevivaexpressive.core.data.repository.SchoolbooksSection
import dev.antigravity.classevivaexpressive.core.data.repository.SubjectsSection
import dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.RegistroFeature
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

internal const val SyncStatusSection = "sync_status:last_successful"

internal fun syncStatusCacheKey(studentId: String): String = "$studentId::$SyncStatusSection"

internal suspend fun SnapshotCacheDao.recordSuccessfulSync(studentId: String, completedAtEpochMillis: Long) {
  val key = syncStatusCacheKey(studentId)
  upsert(
    SnapshotCacheEntity(
      cacheKey = key,
      payload = completedAtEpochMillis.toString(),
      updatedAtEpochMillis = completedAtEpochMillis,
    ),
  )
}

internal data class DashboardSync(
  val status: SyncStatus = SyncStatus(),
  val cachedFeatures: Set<RegistroFeature> = emptySet(),
)

internal fun observePersistedSyncStatus(
  snapshotCacheDao: SnapshotCacheDao,
  studentId: String,
  schoolYear: SchoolYearRef,
  widgetJson: Json? = null,
): Flow<DashboardSync> {
  val syncKey = syncStatusCacheKey(studentId)
  val flows = (listOf(SyncStatusSection, ProfileSection) + syncStatusYearScopedSections).map { section ->
    val key = when (section) {
      SyncStatusSection -> syncKey
      ProfileSection -> "$studentId::$ProfileSection"
      else -> yearScopedCacheKey(studentId, section, schoolYear)
    }
    val read = widgetReaders[section]
    val copies = snapshotCacheDao.observeByKey(key).distinctUntilChanged().map { row ->
      val time = if (key == syncKey) row?.payload?.toLongOrNull() else null
      val feature = if (row == null || widgetJson == null || read == null) null
        else runSyncCatching { read(widgetJson, row.payload) }.getOrNull()
      (time ?: row?.updatedAtEpochMillis) to feature
    }
    if (widgetJson == null || read == null) copies else {
      val marker = snapshotCacheDao.observeByKey(fullRefreshFreshnessCacheKey(studentId, section, schoolYear))
      combine(copies, marker) { copy, last ->
        if (last?.payload == "unknown") copy.first to null else copy
      }
    }
  }
  return combine(flows) { copies ->
    DashboardSync(
      // Zero: voti da un backup che non dice quando è stato fatto.
      SyncStatus(lastSuccessfulSyncEpochMillis = copies.mapNotNull { it.first }.filter { it > 0L }.maxOrNull()),
      copies.mapNotNullTo(mutableSetOf()) { it.second },
    )
  }
}

// Anche una lista vuota vale, purché il lettore della sezione riesca a decodificarla.
private inline fun <reified T> widgetReader(feature: RegistroFeature): (Json, String) -> RegistroFeature = { json, payload ->
  json.decodeFromString<List<T>>(payload)
  feature
}

private val widgetReaders = mapOf(
  AgendaSection to widgetReader<AgendaItem>(RegistroFeature.AGENDA),
  HomeworkSection to widgetReader<Homework>(RegistroFeature.HOMEWORKS),
  GradesSection to widgetReader<Grade>(RegistroFeature.GRADES),
  CommunicationsSection to widgetReader<Communication>(RegistroFeature.NOTICEBOARD),
)

internal fun SyncStatus.withPersistedLastSuccess(persisted: SyncStatus): SyncStatus {
  val persistedLast = persisted.lastSuccessfulSyncEpochMillis ?: return this
  val currentLast = lastSuccessfulSyncEpochMillis
  return if (currentLast == null || persistedLast > currentLast) {
    copy(lastSuccessfulSyncEpochMillis = persistedLast)
  } else {
    this
  }
}

private val syncStatusYearScopedSections = listOf(
  GradesSection,
  PeriodsSection,
  SubjectsSection,
  LessonsSection,
  HomeworkSection,
  AgendaSection,
  AbsencesSection,
  CommunicationsSection,
  NotesSection,
  MaterialsSection,
  DocumentsSection,
  SchoolbooksSection,
)
