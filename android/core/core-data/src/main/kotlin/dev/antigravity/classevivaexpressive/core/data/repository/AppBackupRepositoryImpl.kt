package dev.antigravity.classevivaexpressive.core.data.repository

import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalBackupSnapshot
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncRecorder
import dev.antigravity.classevivaexpressive.core.data.sync.captureAccountWork
import dev.antigravity.classevivaexpressive.core.data.sync.commitAccountWork
import dev.antigravity.classevivaexpressive.core.data.sync.withAccountWork

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.database.database.BackupTransactionRunner
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryDao
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryEntity
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventDao
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventEntity
import dev.antigravity.classevivaexpressive.core.database.database.GradeDao
import dev.antigravity.classevivaexpressive.core.database.database.GradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionDao
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionEntity
import dev.antigravity.classevivaexpressive.core.database.database.SeenGradeDao
import dev.antigravity.classevivaexpressive.core.database.database.SeenGradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.database.database.StudentScoreDao
import dev.antigravity.classevivaexpressive.core.database.database.StudentScoreSnapshotEntity
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalDao
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalEntity
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.AppBackupImportSummary
import dev.antigravity.classevivaexpressive.core.domain.model.AppBackupRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.OtherStudentBackupException
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 1: impostazioni, orari, eventi, voti visti, obiettivi, punteggi.
 * 2: i voti veri, la loro storia, e i periodi e le materie che servono a leggerli.
 * 3: anche la storia degli impegni d'agenda e dei compiti — le versioni precedenti che la
 *    cronologia mostra, che il registro non restituisce e che senza backup si perdevano.
 */
private const val BackupVersion = 3

/**
 * Un voto dentro il file di backup.
 *
 * **Non e' [GradeEntity], ed e' il punto.** Il resto di questo payload serializza le entity di Room
 * cosi' come sono, il che significa che il formato del file *e'* lo schema del database: il giorno
 * in cui qualcuno aggiunge una colonna non-nullable, ogni backup fatto prima diventa illeggibile, e
 * se ne accorge l'utente nel momento in cui sta cercando di recuperare i propri dati. Con un tipo
 * separato quella colonna non compila finche' non le si da' un valore in [toEntity]: la domanda la
 * fa il compilatore, non il decoder.
 *
 * Ogni campo che non sia identita' ha un default, cosi' un file scritto da una versione futura che
 * ne omette qualcuno continua a decodificare.
 */
@Serializable
internal data class GradeBackupEntry(
  val id: String,
  val studentId: String,
  val schoolYearId: String,
  val subject: String,
  val valueLabel: String,
  val date: String,
  val type: String,
  val numericValue: Double? = null,
  val description: String? = null,
  val weight: Double? = null,
  val notes: String? = null,
  val period: String? = null,
  val periodCode: String? = null,
  val teacher: String? = null,
  val color: String? = null,
  /** Quando il voto e' comparso la prima volta: e' cio' che distingue "gia' visto" da "nuovo". */
  val firstSeenAtMs: Long? = null,
)

/**
 * Una versione precedente di un voto, di un impegno o di un compito.
 *
 * `itemKind` non c'e' di proposito: lo dice la lista in cui sta (`gradeHistory`, `agendaHistory`,
 * `homeworkHistory`). Memorizzare una costante in ogni riga e' memorizzare rumore; al restore si
 * riscrive.
 */
@Serializable
internal data class GradeHistoryBackupEntry(
  val id: String,
  val studentId: String,
  val schoolYearId: String,
  val itemId: String,
  val recordedAtEpochMillis: Long,
  val payload: String,
)

/**
 * I periodi e le materie di un anno.
 *
 * Sono metadati dei voti, non un'altra funzione dell'app: la schermata Voti filtra ed etichetta per
 * periodo, e una lista dell'anno scorso senza i suoi periodi e' una lista che non si riesce a
 * leggere.
 *
 * Porta la tripla e il payload grezzo invece della riga di cache, cosi' il file non dipende dal
 * *formato della chiave*, che e' un dettaglio interno gia' cambiato una volta.
 */
@Serializable
internal data class GradeMetadataBackupEntry(
  val studentId: String,
  val schoolYearId: String,
  val section: String,
  val payload: String,
  val updatedAtEpochMillis: Long = 0L,
)

/**
 * La spunta locale «Fatto» / «Da fare» di un compito dentro il file di backup.
 *
 * Tipo separato da `HomeworkCompletionEntity` per lo stesso motivo di [GradeBackupEntry]: il formato
 * del file non deve diventare lo schema del database. Solo identita' e spunta, mai contenuti del
 * registro.
 */
@Serializable
internal data class HomeworkCompletionBackupEntry(
  val studentId: String,
  val schoolYearId: String,
  val homeworkId: String,
  val done: Boolean,
  val updatedAtEpochMillis: Long = 0L,
)

@Serializable
private data class AppBackupPayload(
  val version: Int = BackupVersion,
  val exportedAtEpochMillis: Long = 0L,
  val settings: AppSettings = AppSettings(),
  val selectedSchoolYearId: String? = null,
  val timetableTemplates: Map<String, TimetableTemplate> = emptyMap(),
  val customEvents: List<CustomEventEntity> = emptyList(),
  val seenGrades: List<SeenGradeEntity> = emptyList(),
  val subjectGoals: List<SubjectGoalEntity> = emptyList(),
  val scoreSnapshots: List<StudentScoreSnapshotEntity> = emptyList(),
  // Dalla versione 2. Ogni campo ha un default, quindi un file v1 decodifica qui dentro con le
  // liste vuote: non serve un parser separato per la versione vecchia.
  val exportedByStudentId: String? = null,
  val grades: List<GradeBackupEntry> = emptyList(),
  val gradeHistory: List<GradeHistoryBackupEntry> = emptyList(),
  val gradeMetadata: List<GradeMetadataBackupEntry> = emptyList(),
  // Dalla versione 3, con lo stesso default vuoto: un file v2 decodifica senza.
  val agendaHistory: List<GradeHistoryBackupEntry> = emptyList(),
  val homeworkHistory: List<GradeHistoryBackupEntry> = emptyList(),
  // Campo opzionale aggiunto senza cambiare versione: un file v1-v3 senza spunte decodifica con la
  // lista vuota, e un'app precedente (ignoreUnknownKeys) legge un file nuovo ignorandole.
  val homeworkCompletions: List<HomeworkCompletionBackupEntry> = emptyList(),
) {
  /** Gli studenti nominati nel file: fino alla 8.0.0-beta.1 anche piu' d'uno, e il proprietario era quello del primo voto. */
  fun studentIds(): Set<String> = buildSet {
    exportedByStudentId?.let(::add)
    seenGrades.mapTo(this) { it.studentId }
    subjectGoals.mapTo(this) { it.studentId }
    grades.mapTo(this) { it.studentId }
    gradeMetadata.mapTo(this) { it.studentId }
    (gradeHistory + agendaHistory + homeworkHistory).mapTo(this) { it.studentId }
    homeworkCompletions.mapTo(this) { it.studentId }
    removeAll { it.isBlank() }
  }
}

@Singleton
class DefaultAppBackupRepository @Inject constructor(
  private val json: Json,
  private val settingsStore: SettingsStore,
  private val schoolYearStore: SchoolYearStore,
  private val timetableTemplateStore: TimetableTemplateStore,
  private val customEventDao: CustomEventDao,
  private val seenGradeDao: SeenGradeDao,
  private val subjectGoalDao: SubjectGoalDao,
  private val studentScoreDao: StudentScoreDao,
  private val gradeDao: GradeDao,
  private val changeHistoryDao: ChangeHistoryDao,
  private val snapshotCacheDao: SnapshotCacheDao,
  private val transactionRunner: BackupTransactionRunner,
  private val sessionStore: SessionStore,
  private val homeworkCompletionDao: HomeworkCompletionDao,
  private val userLocalSync: UserLocalSyncRecorder = UserLocalSyncRecorder.NoOp,
) : AppBackupRepository {

  override suspend fun exportBackupTo(expectedAuthenticationEpoch: Long, write: suspend (String) -> Unit): Result<Unit> = backupResult("Esportazione backup non riuscita.") {
    val work = sessionStore.captureAccountWork(allowOffline = true, expectedAuthenticationEpoch = expectedAuthenticationEpoch)
    withContext(Dispatchers.IO) { withAccountWork(work) {
      // Reads may suspend without holding up logout. An obsolete payload can never reach SAF.
      val payload = createPayload(work.session.studentId)
      sessionStore.commitAccountWork(work) { write(payload) }
    } }
  }

  override suspend fun importBackupFrom(
    expectedAuthenticationEpoch: Long,
    acceptOtherStudents: Boolean,
    read: suspend () -> String,
  ): Result<AppBackupImportSummary> = importBackupFromOwned(expectedAuthenticationEpoch, acceptOtherStudents, read)

  private suspend fun importBackupFromOwned(
    expectedAuthenticationEpoch: Long?,
    acceptOtherStudents: Boolean,
    read: suspend () -> String,
  ): Result<AppBackupImportSummary> = backupResult("Importazione backup non riuscita.") {
    val work = sessionStore.captureAccountWork(allowOffline = true, expectedAuthenticationEpoch = expectedAuthenticationEpoch)
    withContext(Dispatchers.IO) { withAccountWork(work) {
      val payload = read()
      currentCoroutineContext().ensureActive()
      val decoded = json.decodeFromString<AppBackupPayload>(payload)
      if (decoded.version !in 1..BackupVersion) throw UnsupportedBackupVersionException()
      val studentId = work.session.studentId
      // Eventi, orario, impostazioni e punteggi non dicono di chi sono: finirebbero nel profilo attivo e nel suo Account Pampa.
      val students = decoded.studentIds()
      val foreign = students.any { it != studentId }
      val personalData = decoded.customEvents.isNotEmpty() || decoded.scoreSnapshots.isNotEmpty() ||
        decoded.timetableTemplates.isNotEmpty() || decoded.settings.subjectColors.isNotEmpty()
      // La 7.17.1 prendeva il proprietario dal primo voto: senza voti il file non dice di chi e'.
      val unknownOwner = students.isEmpty() && personalData
      if (!acceptOtherStudents && (foreign || unknownOwner)) {
        // Se intanto l'accesso e' cambiato si dice quello: la domanda sarebbe per chi non c'e' piu'.
        sessionStore.commitAccountWork(work) { throw OtherStudentBackupException(studentId in students, unknownOwner) }
      }
      // La 8.0 scrive sempre le spunte dei compiti: un file che non le nomina viene dalla 7.17.1 o da prima, e il suo orario
      // ha le correzioni con le chiavi di allora.
      val backup = if ("\"homeworkCompletions\"" in payload) {
        decoded
      } else {
        decoded.copy(timetableTemplates = decoded.timetableTemplates.mapValues { it.value.withPublishedMovesFolded() })
      }
      userLocalSync.beginLocalBulkWrite()
      try {
        val (summary, dataEpoch, snapshot) = sessionStore.commitAccountWork(work) {
          val imported = applyBackup(backup, studentId)
          userLocalSync.markLocalWrite()
          val importedSettings = settingsStore.readSettings()
          val captured = UserLocalBackupSnapshot(
            customEvents = customEventDao.getAll(),
            subjectGoals = subjectGoalDao.getAll().filter { it.studentId == studentId },
            timetableTemplates = timetableTemplateStore.readAllTemplates(),
            subjectColors = importedSettings.subjectColors,
            homeworkCompletions = homeworkCompletionDao.getByStudent(studentId),
            // L'import e' una scelta esplicita: propaga anche notifiche e sync periodico agli altri dispositivi.
            notificationPreferences = importedSettings.notificationPreferences,
            periodicSyncEnabled = importedSettings.periodicSyncEnabled,
          )
          Triple(imported, sessionStore.dataEpoch.value, captured)
        }
        userLocalSync.onBackupImported(studentId, dataEpoch, snapshot)
        summary
      } finally {
        userLocalSync.endLocalBulkWrite()
      }
    } }
  }

  override suspend fun exportBackup(): Result<String> = backupResult("Creazione backup non riuscita.") {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    withContext(Dispatchers.IO) { sessionStore.commitAccountWork(work) { createPayload(work.session.studentId) } }
  }

  override suspend fun importBackup(payload: String, acceptOtherStudents: Boolean): Result<AppBackupImportSummary> =
    importBackupFromOwned(null, acceptOtherStudents) { payload }

  private suspend fun <T> backupResult(message: String, block: suspend () -> T): Result<T> = try {
    Result.success(block())
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (unsupported: UnsupportedBackupVersionException) {
    Result.failure(unsupported)
  } catch (otherStudent: OtherStudentBackupException) {
    Result.failure(otherStudent)
  } catch (_: Exception) {
    Result.failure(IllegalStateException(message))
  }

  private class UnsupportedBackupVersionException : IllegalArgumentException("Backup creato con una versione non supportata.")

  /**
   * Solo i dati di [studentId], lo studente che ha fatto l'accesso: l'uscita lascia nel database voti e storico di chi
   * c'era prima. Eventi, orario e punteggi non hanno un proprietario, ma all'uscita si cancellano: sono gia' solo i suoi.
   */
  private suspend fun createPayload(studentId: String): String {
    val grades = gradeDao.getAll().filter { it.studentId == studentId }
    return json.encodeToString(
      AppBackupPayload(
        exportedAtEpochMillis = System.currentTimeMillis(),
        settings = settingsStore.readSettings(),
        selectedSchoolYearId = schoolYearStore.selectedSchoolYear().id,
        timetableTemplates = timetableTemplateStore.readAllTemplates(),
        customEvents = customEventDao.getAll(),
        seenGrades = seenGradeDao.getAll().filter { it.studentId == studentId },
        subjectGoals = subjectGoalDao.getAll().filter { it.studentId == studentId },
        scoreSnapshots = studentScoreDao.getAll(),
        exportedByStudentId = studentId,
        grades = grades.map(GradeEntity::toBackup),
        gradeHistory = changeHistoryDao.getAllByKind(HistoryKindGrade)
          .filter { it.studentId == studentId }
          .map(ChangeHistoryEntity::toGradeBackup),
        gradeMetadata = gradeMetadataFor(grades),
        agendaHistory = changeHistoryDao.getAllByKind(HistoryKindAgenda)
          .filter { it.studentId == studentId }
          .map(ChangeHistoryEntity::toGradeBackup),
        homeworkHistory = changeHistoryDao.getAllByKind(HistoryKindHomework)
          .filter { it.studentId == studentId }
          .map(ChangeHistoryEntity::toGradeBackup),
        homeworkCompletions = homeworkCompletionDao.getAll()
          .filter { it.studentId == studentId }
          .map(HomeworkCompletionEntity::toBackup),
      ),
    )
  }

  private suspend fun applyBackup(backup: AppBackupPayload, activeStudentId: String): AppBackupImportSummary {
    // DataStore prima, e fuori dalla transazione: Room non lo sa annullare, e fingere che tutto sia
    // atomico sarebbe peggio che dirlo. Sono scritture idempotenti, quindi un secondo tentativo dopo
    // un errore piu' avanti non fa danni.
    settingsStore.writeSettings(backup.settings)
    backup.selectedSchoolYearId?.toSchoolYearRefOrNull()?.let { schoolYearStore.selectSchoolYear(it) }
    val mergedTemplates = timetableTemplateStore.readAllTemplates() + backup.timetableTemplates
    // Una mappa vuota li' vorrebbe dire «lo studente e' uscito»: un file senza orari non tocca niente.
    if (backup.timetableTemplates.isNotEmpty()) timetableTemplateStore.writeAllTemplates(mergedTemplates)

    val gradeEntities = backup.grades.map(GradeBackupEntry::toEntity)

    transactionRunner.inTransaction {
      customEventDao.upsertAll(backup.customEvents)
      seenGradeDao.upsertAll(backup.seenGrades)
      subjectGoalDao.upsertAll(backup.subjectGoals)
      studentScoreDao.upsertAll(backup.scoreSnapshots)
      gradeDao.upsertAll(gradeEntities)
      changeHistoryDao.upsertAll(backup.gradeHistory.map { it.toEntity() })
      changeHistoryDao.upsertAll(backup.agendaHistory.map { it.toEntity(HistoryKindAgenda) })
      changeHistoryDao.upsertAll(backup.homeworkHistory.map { it.toEntity(HistoryKindHomework) })
      homeworkCompletionDao.upsertAll(
        backup.homeworkCompletions
          .filter { it.studentId.isNotBlank() && it.schoolYearId.isNotBlank() && it.homeworkId.isNotBlank() }
          .map(HomeworkCompletionBackupEntry::toEntity),
      )
      backup.gradeMetadata.forEach { metadata -> snapshotCacheDao.upsert(metadata.toEntity()) }
      rebuildGradesSnapshot(gradeEntities)
    }

    return AppBackupImportSummary(
      settingsImported = true,
      timetableTemplates = backup.timetableTemplates.size,
      customEvents = backup.customEvents.size,
      seenGrades = backup.seenGrades.size,
      subjectGoals = backup.subjectGoals.size,
      scoreSnapshots = backup.scoreSnapshots.size,
      grades = backup.grades.size,
      gradeHistory = backup.gradeHistory.size,
      gradeSchoolYears = backup.grades.map { it.schoolYearId }.distinct().sorted(),
      // Le righe si scrivono comunque: ogni query e' gia' filtrata per studentId, quindi i voti di
      // un altro profilo sono invisibili e innocui, e un restore non deve mai buttare via dati. Ma
      // si contano, cosi' chi importa il backup di qualcun altro capisce perche' non li vede.
      skippedForeignStudentGrades = backup.grades.count { it.studentId != activeStudentId },
    )
  }

  /** Periodi e materie di ogni anno che compare fra i voti esportati. */
  private suspend fun gradeMetadataFor(grades: List<GradeEntity>): List<GradeMetadataBackupEntry> {
    val wanted = grades
      .map { it.studentId to it.schoolYearId }
      .distinct()
      .flatMap { (studentId, yearId) ->
        val year = yearId.toSchoolYearRefOrNull() ?: return@flatMap emptyList()
        GradeMetadataSections.map { section ->
          MetadataRequest(
            studentId = studentId,
            schoolYearId = yearId,
            section = section,
            cacheKey = yearScopedCacheKey(studentId, section, year),
          )
        }
      }
    if (wanted.isEmpty()) return emptyList()
    val byKey = snapshotCacheDao.getByKeys(wanted.map { it.cacheKey }).associateBy { it.cacheKey }
    return wanted.mapNotNull { request ->
      val cached = byKey[request.cacheKey] ?: return@mapNotNull null
      GradeMetadataBackupEntry(
        studentId = request.studentId,
        schoolYearId = request.schoolYearId,
        section = request.section,
        payload = cached.payload,
        updatedAtEpochMillis = cached.updatedAtEpochMillis,
      )
    }
  }

  /**
   * Lo snapshot dei voti si **ricostruisce**, non si copia dal file.
   *
   * Il diff delle notifiche confronta lo snapshot di prima con quello di dopo la sincronizzazione.
   * Senza snapshot, la prima sincronizzazione dopo un restore troverebbe tutto nuovo e notificherebbe
   * ogni voto dell'anno; con quello salvato nel file, che puo' essere di settimane fa, notificherebbe
   * una finestra che dipende da quando e' stato fatto il backup. Sintetizzandolo da cio' che si e'
   * appena scritto, il "prima" combacia sempre con quello che l'utente ha davanti — e il file resta
   * la meta', perche' lo snapshot sarebbe la stessa lista una seconda volta.
   */
  private suspend fun rebuildGradesSnapshot(grades: List<GradeEntity>) {
    val now = System.currentTimeMillis()
    grades.map { it.studentId to it.schoolYearId }.distinct().forEach { (studentId, yearId) ->
      val year = yearId.toSchoolYearRefOrNull() ?: return@forEach
      // L'import aggiorna solo una parte delle righe. Le altre sono già note e restano nella tabella.
      val entities = gradeDao.getByYearOnce(studentId, yearId)
      snapshotCacheDao.upsert(
        SnapshotCacheEntity(
          cacheKey = yearScopedCacheKey(studentId, GradesSection, year),
          payload = json.encodeToString(entities.map { it.toGrade() }),
          updatedAtEpochMillis = now,
        ),
      )
    }
  }

  private fun GradeMetadataBackupEntry.toEntity(): SnapshotCacheEntity {
    val year = schoolYearId.toSchoolYearRefOrNull()
    val key = if (year != null) {
      yearScopedCacheKey(studentId, section, year)
    } else {
      "$studentId::$schoolYearId::$section"
    }
    return SnapshotCacheEntity(
      cacheKey = key,
      payload = payload,
      updatedAtEpochMillis = updatedAtEpochMillis,
    )
  }

  private fun String.toSchoolYearRefOrNull(): SchoolYearRef? {
    val parts = split("-")
    if (parts.size != 2) return null
    return SchoolYearRef(
      startYear = parts[0].toIntOrNull() ?: return null,
      endYear = parts[1].toIntOrNull() ?: return null,
    )
  }

  private data class MetadataRequest(
    val studentId: String,
    val schoolYearId: String,
    val section: String,
    val cacheKey: String,
  )
}

private val GradeMetadataSections = listOf(PeriodsSection, SubjectsSection)

internal fun GradeEntity.toBackup(): GradeBackupEntry = GradeBackupEntry(
  id = id,
  studentId = studentId,
  schoolYearId = schoolYearId,
  subject = subject,
  valueLabel = valueLabel,
  date = date,
  type = type,
  numericValue = numericValue,
  description = description,
  weight = weight,
  notes = notes,
  period = period,
  periodCode = periodCode,
  teacher = teacher,
  color = color,
  firstSeenAtMs = firstSeenAtMs,
)

internal fun GradeBackupEntry.toEntity(): GradeEntity = GradeEntity(
  id = id,
  studentId = studentId,
  schoolYearId = schoolYearId,
  subject = subject,
  valueLabel = valueLabel,
  numericValue = numericValue,
  description = description,
  date = date,
  type = type,
  weight = weight,
  notes = notes,
  period = period,
  periodCode = periodCode,
  teacher = teacher,
  color = color,
  firstSeenAtMs = firstSeenAtMs,
)

internal fun HomeworkCompletionEntity.toBackup(): HomeworkCompletionBackupEntry = HomeworkCompletionBackupEntry(
  studentId = studentId,
  schoolYearId = schoolYearId,
  homeworkId = homeworkId,
  done = done,
  updatedAtEpochMillis = updatedAtEpochMillis,
)

internal fun HomeworkCompletionBackupEntry.toEntity(): HomeworkCompletionEntity = HomeworkCompletionEntity(
  studentId = studentId,
  schoolYearId = schoolYearId,
  homeworkId = homeworkId,
  done = done,
  updatedAtEpochMillis = updatedAtEpochMillis,
)

internal fun ChangeHistoryEntity.toGradeBackup(): GradeHistoryBackupEntry = GradeHistoryBackupEntry(
  id = id,
  studentId = studentId,
  schoolYearId = schoolYearId,
  itemId = itemId,
  recordedAtEpochMillis = recordedAtEpochMillis,
  payload = payload,
)

internal fun GradeHistoryBackupEntry.toEntity(itemKind: String = HistoryKindGrade): ChangeHistoryEntity = ChangeHistoryEntity(
  id = id,
  studentId = studentId,
  schoolYearId = schoolYearId,
  itemKind = itemKind,
  itemId = itemId,
  recordedAtEpochMillis = recordedAtEpochMillis,
  payload = payload,
)

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBackupModule {
  @Binds
  abstract fun bindAppBackupRepository(impl: DefaultAppBackupRepository): AppBackupRepository
}
