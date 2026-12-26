package dev.antigravity.classevivaexpressive.core.data.repository

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.data.external.ExternalDashboardInvalidator
import dev.antigravity.classevivaexpressive.core.data.notifications.NotificationScope
import dev.antigravity.classevivaexpressive.core.data.notifications.decodeNotificationCheckpoint
import dev.antigravity.classevivaexpressive.core.data.notifications.encodeNotificationCheckpoint
import dev.antigravity.classevivaexpressive.core.data.notifications.notificationCheckpointCacheKey
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalBackupSnapshot
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncRecorder
import dev.antigravity.classevivaexpressive.core.data.sync.captureAccountWork
import dev.antigravity.classevivaexpressive.core.data.sync.commitAccountWork
import dev.antigravity.classevivaexpressive.core.data.sync.withAccountWork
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
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItemVersion
import dev.antigravity.classevivaexpressive.core.domain.model.AppBackupImportSummary
import dev.antigravity.classevivaexpressive.core.domain.model.AppBackupRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradeVersion
import dev.antigravity.classevivaexpressive.core.domain.model.OtherStudentBackupException
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import java.io.File
import java.nio.charset.CharacterCodingException
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 1: impostazioni, orari, eventi, voti visti, obiettivi, punteggi.
 * 2: i voti veri, la loro storia, e i periodi e le materie che servono a leggerli.
 * 3: anche la storia degli impegni d'agenda e dei compiti — le versioni precedenti che la
 *    cronologia mostra, che il registro non restituisce e che senza backup si perdevano.
 */
private const val BackupVersion = 3

class BackupFileException internal constructor(unsupported: Boolean = false) : IllegalArgumentException(
  if (unsupported) "Backup creato con una versione non supportata."
  else "Il file non è un backup valido o è danneggiato.",
)

class BackupSpaceException : IllegalStateException(
  "Non c'è abbastanza spazio per il ripristino. Liberane un po' e riprova. Non è cambiato nulla.",
)

class PartialBackupException(saved: List<String>, missing: List<String>, val skippedGoals: Int = 0) : IllegalStateException(buildString {
  fun List<String>.names() = if (size == 1) first() else dropLast(1).joinToString(", ") + " e " + last()
  append("Ripristino incompleto. ")
  if (saved.isNotEmpty()) append("Hai già ripristinato ${saved.names()}. ")
  append(if (missing.singleOrNull() in listOf("l’anno scolastico", "l’orario")) "Resta" else "Restano")
  append(" da ripristinare ${missing.names()}. Riprova con lo stesso file per completare il ripristino.")
})

private val backupJson = Json { ignoreUnknownKeys = true }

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
  private val externalDashboardInvalidators: Set<@JvmSuppressWildcards ExternalDashboardInvalidator>,
  @param:ApplicationContext private val context: Context,
  private val reminderRefresher: SchoolReminderRefresher,
  private val userLocalSync: UserLocalSyncRecorder = UserLocalSyncRecorder.NoOp,
) : AppBackupRepository {

  // Spenta finché non si decide se chiedere conferma anche a chi importa il proprio file della 7.17.1.
  internal var confirmLegacyPersonalData = false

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
      val payload = try { read() } catch (_: CharacterCodingException) { throw BackupFileException() }
      currentCoroutineContext().ensureActive()
      val (decoded, legacy) = readBackup(payload)
      val studentId = work.session.studentId
      // Eventi, orario, impostazioni e punteggi non dicono di chi sono: finirebbero nel profilo attivo e nel suo Account Pampa.
      val students = decoded.studentIds()
      val foreign = students.any { it != studentId }
      val personalData = decoded.customEvents.isNotEmpty() || decoded.scoreSnapshots.isNotEmpty() ||
        decoded.timetableTemplates.isNotEmpty() || decoded.settings.subjectColors.isNotEmpty()
      // La 7.17.1 prendeva il nome dal primo voto, che poteva essere di chi aveva già fatto l'uscita.
      val unknownOwner = personalData && (students.isEmpty() || (legacy && !foreign && confirmLegacyPersonalData))
      if (!acceptOtherStudents && (foreign || unknownOwner)) {
        // Se intanto l'accesso e' cambiato si dice quello: la domanda sarebbe per chi non c'e' piu'.
        sessionStore.commitAccountWork(work) { throw OtherStudentBackupException(studentId in students, unknownOwner) }
      }
      // La 7.17.1 accettava qualsiasi obiettivo. Verificarne prima il proprietario, anche se verrà saltato.
      val backup = decoded.copy(
        subjectGoals = decoded.subjectGoals.filter { it.subject.isNotBlank() && it.targetAverage in 1.0..10.0 },
        timetableTemplates = if (legacy) decoded.timetableTemplates.mapValues { it.value.withPublishedMovesFolded() }
          else decoded.timetableTemplates,
      )
      val summary = importSummary(backup, studentId, decoded.subjectGoals.size - backup.subjectGoals.size)
      checkFreeSpace(payload)
      userLocalSync.beginLocalBulkWrite()
      var admitted = false
      try {
        val (dataEpoch, snapshot, partial) = sessionStore.commitAccountWork(work) {
          admitted = true
          // Dopo l'ammissione terminiamo anche se la schermata si chiude al ritorno da Room.
          val failure = withContext(NonCancellable) {
            writeRoom(backup)
            val partial = backup.writePreferences(summary.skippedGoals)
            runCatching { userLocalSync.markLocalWrite() }
            externalDashboardInvalidators.notifySafely()
            runCatching { reconcileSchoolNotificationChannels(context) { settingsStore.readSettings().notificationPreferences } }
            partial
          }
          val captured = if (failure != null) null else runCatching {
            UserLocalBackupSnapshot(
              customEvents = customEventDao.getAll(),
              subjectGoals = subjectGoalDao.getAll().filter { it.studentId == studentId },
              timetableTemplates = timetableTemplateStore.readAllTemplates(),
              subjectColors = backup.settings.subjectColors,
              homeworkCompletions = homeworkCompletionDao.getByStudent(studentId),
              notificationPreferences = backup.settings.notificationPreferences,
              periodicSyncEnabled = backup.settings.periodicSyncEnabled,
            )
          }.getOrNull()
          Triple(sessionStore.dataEpoch.value, captured, failure)
        }
        if (partial != null) throw partial
        if (snapshot != null) runCatching { userLocalSync.onBackupImported(studentId, dataEpoch, snapshot) }
        currentCoroutineContext().ensureActive()
        summary
      } finally {
        // Il ricalcolo riacquisisce il blocco dell'accesso: va fatto fuori da commitAccountWork, anche se la schermata si e' chiusa.
        if (admitted) withContext(NonCancellable) { runCatching { reminderRefresher.refreshFromCache() } }
        runCatching { userLocalSync.endLocalBulkWrite() }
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
  } catch (failure: Exception) {
    when (failure) {
      is CancellationException -> throw failure
      is BackupFileException, is BackupSpaceException, is PartialBackupException, is OtherStudentBackupException -> Result.failure(failure)
      else -> Result.failure(IllegalStateException(message))
    }
  }

  private fun checkFreeSpace(payload: String) {
    // Con un percorso non accessibile File può restituire zero anche per la capacità totale.
    fun available(directory: () -> File?) = runCatching {
      directory()?.takeIf { it.totalSpace > 0L }?.usableSpace
    }.getOrNull()
    val free = listOfNotNull(
      available { context.getDatabasePath("classeviva_expressive_native.db").parentFile },
      available { context.filesDir },
    ).minOrNull() ?: return
    if (free < maxOf(20L * 1024 * 1024, 10L * payload.encodeToByteArray().size)) throw BackupSpaceException()
  }

  private fun readBackup(payload: String): Pair<AppBackupPayload, Boolean> = try {
    val root = backupJson.parseToJsonElement(payload).jsonObject
    val version = root.getValue("version").jsonPrimitive
    require(!version.isString)
    if (version.int !in 1..BackupVersion) throw BackupFileException(unsupported = true)
    val settings = root.getValue("settings").jsonObject
    // Gli esportatori dalla v1 scrivono anche i valori di serie e le raccolte vuote.
    require("themeMode" in settings && "networkConfig" in settings && "seenGrades" in root)
    root.getValue("timetableTemplates").jsonObject.values.forEach {
      require("slots" in it.jsonObject && "manualOverrides" in it.jsonObject)
    }
    val decoded = backupJson.decodeFromJsonElement<AppBackupPayload>(root)
    decoded.validateRows()
    decoded to ("homeworkCompletions" !in root)
  } catch (invalid: BackupFileException) {
    throw invalid
  } catch (_: Exception) {
    // Il messaggio del decoder può contenere dati dello studente.
    throw BackupFileException()
  }

  /** Le stringhe annidate sono gli stessi tipi che Agenda, Voti e Analisi leggeranno da Room. */
  private fun AppBackupPayload.validateRows() {
    fun checkScope(student: String, year: String) {
      require(student.isNotBlank() && year.toSchoolYearRefOrNull() != null)
    }

    // I vecchi parser conservavano anche le date nel formato restituito dalla scuola.
    fun checkDate(date: String) {
      require(date.isNotBlank())
    }

    require(exportedAtEpochMillis >= 0)
    settings.glassPreference?.let { require(it in 0f..1f) }
    selectedSchoolYearId?.let { require(it.toSchoolYearRefOrNull() != null) }
    timetableTemplates.forEach { (year, template) ->
      require(year.toSchoolYearRefOrNull() != null && template.sampledWeeks >= 0 && template.lastComputedAt >= 0)
      template.manualOverrides.keys.forEach { require(OverrideKey.matches(it.asciiDigits())) }
      (template.slots + template.manualOverrides.values).forEach { slot ->
        require(slot.dayOfWeek in 1..7 && slot.durationMinutes in 1..1440)
        require(slot.sampleCount >= 0 && slot.confidence in 0f..1f)
        LocalTime.parse(slot.time.asciiDigits().padStart(5, '0'))
        slot.endTime?.let { LocalTime.parse(it.asciiDigits()) }
      }
    }
    customEvents.checkIds { it.id }
    customEvents.forEach { row ->
      val event = backupJson.decodeFromString<CustomEvent>(row.payload)
      require(event.id == row.id && event.date == row.date && event.time == row.time && event.title.isNotBlank())
      LocalDate.parse(event.date)
      event.time?.let { LocalTime.parse(it) }
    }
    scoreSnapshots.checkIds { it.id }
    scoreSnapshots.forEach { row ->
      val score = backupJson.decodeFromString<StudentScoreSnapshot>(row.payload)
      require(score.score in 0.0..100.0 && score.computedAtEpochMillis == row.createdAtEpochMillis && row.createdAtEpochMillis >= 0)
    }
    seenGrades.checkIds { it.id }
    seenGrades.forEach { require(it.studentId.isNotBlank() && it.gradeId.isNotBlank() && it.seenAtEpochMillis >= 0) }
    subjectGoals.checkIds { it.id }
    subjectGoals.forEach { require(it.studentId.isNotBlank() && it.updatedAtEpochMillis >= 0) }
    grades.checkIds { it.id }
    grades.forEach {
      checkScope(it.studentId, it.schoolYearId)
      // Il registro può fornire un voto senza materia o senza etichetta, anche nello storico.
      require((it.firstSeenAtMs ?: 0L) >= 0)
      checkDate(it.date)
    }
    val agendaVersions = agendaHistory + homeworkHistory
    val history = gradeHistory + agendaVersions
    history.checkIds { it.id }
    history.forEach {
      checkScope(it.studentId, it.schoolYearId)
      require(it.itemId.isNotBlank() && it.recordedAtEpochMillis >= 0)
    }
    gradeHistory.forEach { checkDate(backupJson.decodeFromString<GradeVersion>(it.payload).date) }
    // Nello storico l'ora può essere testo libero, ad esempio «prima ora».
    agendaVersions.forEach { checkDate(backupJson.decodeFromString<AgendaItemVersion>(it.payload).date) }
    val metadataKeys = mutableSetOf<Triple<String, String, String>>()
    gradeMetadata.forEach {
      checkScope(it.studentId, it.schoolYearId)
      require(it.updatedAtEpochMillis >= 0 && metadataKeys.add(Triple(it.studentId, it.schoolYearId, it.section)))
      when (it.section) {
        PeriodsSection -> backupJson.decodeFromString<List<Period>>(it.payload).forEach { period ->
          checkDate(period.startDate)
          checkDate(period.endDate)
        }
        SubjectsSection -> backupJson.decodeFromString<List<Subject>>(it.payload)
        else -> throw BackupFileException()
      }
    }
    val choices = mutableSetOf<Triple<String, String, String>>()
    homeworkCompletions.forEach {
      checkScope(it.studentId, it.schoolYearId)
      require(it.homeworkId.isNotBlank() && it.updatedAtEpochMillis >= 0)
      require(choices.add(Triple(it.studentId, it.schoolYearId, it.homeworkId)))
    }
  }

  private inline fun <T> List<T>.checkIds(id: (T) -> String) {
    val keys = mapTo(mutableSetOf<String>(), id)
    require(keys.size == size && keys.none(String::isBlank))
  }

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

  private suspend fun writeRoom(backup: AppBackupPayload) {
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
      homeworkCompletionDao.upsertAll(backup.homeworkCompletions.map(HomeworkCompletionBackupEntry::toEntity))
      backup.gradeMetadata.forEach { metadata ->
        val row = metadata.toEntity()
        snapshotCacheDao.upsert(row.copy(updatedAtEpochMillis = lastReadAt(row.cacheKey, metadata.updatedAtEpochMillis)))
      }
      rebuildGradesSnapshot(gradeEntities, backup.exportedAtEpochMillis)
    }
  }

  private suspend fun AppBackupPayload.writePreferences(skippedGoals: Int): PartialBackupException? {
    val year = selectedSchoolYearId?.toSchoolYearRefOrNull()
    // Lo stesso ordine serve al messaggio in caso di interruzione, anche senza anno o orario.
    val writes = buildMap<String, suspend () -> Unit> {
      put("le impostazioni") { settingsStore.writeSettings(settings) }
      if (year != null) put("l’anno scolastico") { schoolYearStore.selectSchoolYear(year) }
      if (timetableTemplates.isNotEmpty()) put("l’orario") { timetableTemplateStore.importTemplates(timetableTemplates) }
    }
    for ((index, write) in writes.values.withIndex()) {
      try {
        write()
      } catch (_: Exception) {
        val saved = buildList {
          if (grades.isNotEmpty()) add("i voti")
          if (customEvents.isNotEmpty()) add("gli eventi")
          if (subjectGoals.isNotEmpty()) add("gli obiettivi")
          if (scoreSnapshots.isNotEmpty()) add("i punteggi")
          if (seenGrades.isNotEmpty()) add("i voti già visti")
          if (homeworkCompletions.isNotEmpty()) add("le spunte dei compiti")
          if (gradeHistory.isNotEmpty() || agendaHistory.isNotEmpty() || homeworkHistory.isNotEmpty()) add("lo storico")
          if (gradeMetadata.any { it.section == PeriodsSection }) add("i periodi")
          if (gradeMetadata.any { it.section == SubjectsSection }) add("le materie")
          addAll(writes.keys.take(index).map { part ->
            if (part == "l’anno scolastico" && schoolYearStore.lastSelectedSchoolYear != year)
              "la scelta dell’anno scolastico (ora è attivo un altro anno)"
            else part
          })
        }
        return PartialBackupException(saved, writes.keys.drop(index), skippedGoals)
      }
    }
    return null
  }

  private fun importSummary(backup: AppBackupPayload, activeStudentId: String, skippedGoals: Int): AppBackupImportSummary {
    return AppBackupImportSummary(
      settingsImported = true,
      timetableTemplates = backup.timetableTemplates.size,
      customEvents = backup.customEvents.size,
      seenGrades = backup.seenGrades.size,
      subjectGoals = backup.subjectGoals.size,
      skippedGoals = skippedGoals,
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

  /** Un ripristino non è una lettura dal registro: resta l'ora dell'ultima o, se non c'è, quella del file. */
  private suspend fun lastReadAt(cacheKey: String, inFile: Long): Long =
    snapshotCacheDao.getByKey(cacheKey)?.updatedAtEpochMillis?.takeIf { it > 0L } ?: minOf(inFile, System.currentTimeMillis())

  private suspend fun rebuildGradesSnapshot(grades: List<GradeEntity>, exportedAtEpochMillis: Long) {
    val now = System.currentTimeMillis()
    grades.groupBy { NotificationScope(it.studentId, it.schoolYearId) }.forEach { (scope, restored) ->
      val year = requireNotNull(scope.schoolYearId.toSchoolYearRefOrNull())
      // Il worker usa la copia completa se non ha ancora un riferimento separato per le notifiche.
      val all = gradeDao.getByYearOnce(scope.studentId, scope.schoolYearId).map { it.toGrade() }
      val payload = json.encodeToString(all)
      val gradesKey = yearScopedCacheKey(scope.studentId, GradesSection, year)
      snapshotCacheDao.upsert(SnapshotCacheEntity(gradesKey, payload, lastReadAt(gradesKey, exportedAtEpochMillis)))

      val key = notificationCheckpointCacheKey(scope)
      val checkpoint = decodeNotificationCheckpoint(snapshotCacheDao.getByKey(key)?.payload)
        ?.takeIf { it.scope == scope } ?: return@forEach
      // I voti importati sono già noti. Gli altri avvisi, anche quelli bloccati da Android, restano in attesa.
      val previous = checkpoint.grades?.let { runCatching { json.decodeFromString<List<Grade>>(it) }.getOrNull() }
      val baseline = if (previous == null) payload else {
        val importedIds = restored.mapTo(mutableSetOf()) { it.id }
        json.encodeToString(previous.filterNot { it.id in importedIds } + all.filter { it.id in importedIds })
      }
      snapshotCacheDao.upsert(SnapshotCacheEntity(key, encodeNotificationCheckpoint(checkpoint.copy(grades = baseline)), now))
    }
  }

  private fun GradeMetadataBackupEntry.toEntity(): SnapshotCacheEntity {
    val key = yearScopedCacheKey(studentId, section, requireNotNull(schoolYearId.toSchoolYearRefOrNull()))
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
    ).takeIf { it.startYear in 1000..9998 && it.endYear == it.startYear + 1 && it.id == this }
  }

  private data class MetadataRequest(
    val studentId: String,
    val schoolYearId: String,
    val section: String,
    val cacheKey: String,
  )
}

// Il vecchio orario usava le cifre della lingua del telefono. Convalidiamo senza cambiare le chiavi.
private fun String.asciiDigits() = map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString("")
private val OverrideKey = Regex("""[1-7]:(?:[01]?[0-9]|2[0-3]):[0-5][0-9](?:[+][1-9][0-9]*)?""")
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
