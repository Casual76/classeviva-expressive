package dev.antigravity.classevivaexpressive.core.data.sync

import android.content.Context
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.classevivaexpressive.core.data.notifications.AbsencesChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.AgendaChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.CommunicationsChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.GradesChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.HomeworkChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.LiveTimetableChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.NotesChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.TestChannelId
import dev.antigravity.classevivaexpressive.core.data.repository.reconcileSchoolNotificationChannels
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideDao
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideEntity
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventDao
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventEntity
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionDao
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionEntity
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalDao
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalEntity
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.fluidengine.account.AccountClientConfig
import dev.antigravity.fluidengine.account.AccountProfile
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.AccountTransport
import dev.antigravity.fluidengine.account.AppKeyResult
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.KeyPurpose
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.StoreLocator
import dev.antigravity.fluidengine.account.TokenResult
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import dev.antigravity.fluidengine.account.crypto.PampaEnvelope
import dev.antigravity.fluidengine.account.crypto.PampaLabels
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.storage.EngineInstallId
import dev.antigravity.fluidengine.sync.FluidSync
import dev.antigravity.fluidengine.sync.FluidSyncWork
import dev.antigravity.fluidengine.sync.SqliteSyncStore
import dev.antigravity.fluidengine.sync.SyncAccepted
import dev.antigravity.fluidengine.sync.SyncConfig
import dev.antigravity.fluidengine.sync.SyncConflict
import dev.antigravity.fluidengine.sync.SyncDocument
import dev.antigravity.fluidengine.sync.SyncDocumentCodec
import dev.antigravity.fluidengine.sync.SyncFailure
import dev.antigravity.fluidengine.sync.SyncFormatException
import dev.antigravity.fluidengine.sync.SyncOverview
import dev.antigravity.fluidengine.sync.SyncPhrases
import dev.antigravity.fluidengine.sync.SyncPullResult
import dev.antigravity.fluidengine.sync.SyncPushBatch
import dev.antigravity.fluidengine.sync.SyncPushResult
import dev.antigravity.fluidengine.sync.SyncRelay
import dev.antigravity.fluidengine.sync.SyncRelayException
import dev.antigravity.fluidengine.sync.SyncRemoteRow
import dev.antigravity.fluidengine.sync.SyncReport
import dev.antigravity.fluidengine.sync.SyncResolution
import dev.antigravity.fluidengine.sync.SyncScheduler
import dev.antigravity.fluidengine.sync.SyncSealContext
import dev.antigravity.fluidengine.sync.SyncSealException
import dev.antigravity.fluidengine.sync.SyncSealedPayload
import dev.antigravity.fluidengine.sync.SyncSealer
import dev.antigravity.fluidengine.sync.SyncSnapshotRelay
import dev.antigravity.fluidengine.sync.SyncSpace
import dev.antigravity.fluidengine.sync.SyncSpaceId
import dev.antigravity.fluidengine.sync.SyncSpaceReport
import dev.antigravity.fluidengine.sync.SyncStore
import dev.antigravity.fluidengine.sync.SyncStoreTransaction
import dev.antigravity.fluidengine.sync.SyncStoredRecord
import dev.antigravity.fluidengine.sync.toSyncStatus
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Le **sole 7 raccolte utente locali** sincronizzate in modo cifrato via `:engine-sync` e Account Pampa.
 *
 * **Invariante di sicurezza:** credenziali Classeviva, token REST, cookie del portale, CIE e dati del
 * registro ufficiale non entrano MAI in questi spazi. Per i compiti viaggia solo la spunta locale
 * `{student_id, school_year_id, homework_id, done, removed}`: mai testo, materia o docente. Per le
 * notifiche viaggiano solo gli interruttori delle categorie e del sync periodico (un record per studente).
 */
object UserLocalSyncSpaces {
  val CustomEvents: SyncSpaceId = SyncSpaceId("custom_events")
  val SubjectGoals: SyncSpaceId = SyncSpaceId("subject_goals")
  val TimetableOverrides: SyncSpaceId = SyncSpaceId("timetable_overrides")
  val SubjectColors: SyncSpaceId = SyncSpaceId("subject_colors")
  val AgendaCategoryOverrides: SyncSpaceId = SyncSpaceId("agenda_category_overrides")
  val HomeworkCompletions: SyncSpaceId = SyncSpaceId("homework_completions")
  val NotificationPreferences: SyncSpaceId = SyncSpaceId("notification_preferences")

  val All: List<SyncSpaceId> = listOf(
    CustomEvents,
    SubjectGoals,
    TimetableOverrides,
    SubjectColors,
    AgendaCategoryOverrides,
    HomeworkCompletions,
    NotificationPreferences,
  )

  fun labelOf(space: SyncSpaceId): String = when (space) {
    CustomEvents -> "Eventi personali"
    SubjectGoals -> "Obiettivi materie"
    TimetableOverrides -> "Orario personalizzato"
    SubjectColors -> "Colori materie"
    AgendaCategoryOverrides -> "Categorie agenda"
    HomeworkCompletions -> "Compiti svolti"
    NotificationPreferences -> "Notifiche e sync"
    else -> space.value
  }
}

private const val RecordIdKeyDomainLabel = "classeviva-expressive:record-id:v1"

/**
 * Deriva una chiave HMAC-SHA256 da 32 byte specifica per l'Account Pampa (dall'epoca più vecchia
 * di `K_app`, condivisa da tutti i dispositivi dell'account). Non lascia mai materiale di chiave
 * in chiaro sul relay e impedisce attacchi a dizionario su `studentId` / nomi materie.
 */
internal fun deriveRecordIdKey(appKeys: AppKeyResult.Ok): ByteArray {
  val baseKey = appKeys.keys.entries.minByOrNull { it.key }?.value
    ?: throw SyncSealException("Chiave app assente per derivare gli identificativi")
  return hmacSha256(baseKey, RecordIdKeyDomainLabel.toByteArray(Charsets.UTF_8))
}

/**
 * Identificativo opaco, deterministico e protetto da HMAC-SHA256 (`[A-Za-z0-9_-]`, 46 caratteri):
 * - identico su due dispositivi dello stesso Account Pampa per lo stesso elemento;
 * - nessun `studentId`, materia o titolo ricostruibile per dizionario dal relay;
 * - mai `|` (rispetta il contratto K4 di [PampaLabels.recordAad]).
 */
internal fun syncRecordId(idKey: ByteArray, prefix: String, vararg parts: String): String {
  val mac = hmacSha256(idKey, parts.joinToString("\u0000").toByteArray(Charsets.UTF_8))
  return "${prefix}_${PampaBase64.encode(mac)}"
}

private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
  val mac = Mac.getInstance("HmacSHA256")
  mac.init(SecretKeySpec(key, "HmacSHA256"))
  return mac.doFinal(data)
}

/** Estrae il claim `sub` da un token JWT compatto se presente e valido; `null` per token opachi. */
internal fun extractJwtSubjectOrNull(token: String): String? {
  val firstDot = token.indexOf('.')
  if (firstDot <= 0) return null
  val secondDot = token.indexOf('.', firstDot + 1)
  if (secondDot <= firstDot + 1 || token.indexOf('.', secondDot + 1) != -1) return null
  val payloadB64 = token.substring(firstDot + 1, secondDot)
  return runCatching {
    val payloadJson = PampaBase64.decode(payloadB64).decodeToString()
    val obj = Json.parseToJsonElement(payloadJson) as? JsonObject ?: return null
    (obj["sub"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content
  }.getOrNull()
}

/**
 * Istantanea immutabile dei dati locali importati da un backup manuale, catturata DENTRO
 * `sessionStore.commitAccountWork` mentre `accountGuard` garantisce l'identità dello studente.
 */
data class UserLocalBackupSnapshot(
  val customEvents: List<CustomEventEntity>,
  val subjectGoals: List<SubjectGoalEntity>,
  val timetableTemplates: Map<String, dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate>,
  val subjectColors: Map<String, Int>,
  /** Dal 6° tipo user-local: default vuoto, cosi' i chiamanti e i backup precedenti restano validi. */
  val homeworkCompletions: List<HomeworkCompletionEntity> = emptyList(),
  /** Dal 7° tipo user-local: `null` = il backup non porta preferenze notifiche da propagare. */
  val notificationPreferences: NotificationPreferences? = null,
  /** Dal 7° tipo user-local: `null` = il backup non porta l'interruttore del sync periodico. */
  val periodicSyncEnabled: Boolean? = null,
)

/**
 * I singoli interruttori sincronizzati nello spazio `notification_preferences`. Ogni voce è un campo
 * LWW distinto del documento: due dispositivi che cambiano categorie diverse offline convergono
 * conservando ENTRAMBE le scelte.
 */
enum class NotificationPreferenceSyncField {
  ENABLED,
  HOMEWORK,
  COMMUNICATIONS,
  ABSENCES,
  GRADES,
  AGENDA,
  NOTES,
  TEST,
  LIVE_TIMETABLE,
  PERIODIC_SYNC,
  ;

  /** Il valore di questo interruttore in [preferences] / [periodicSyncEnabled]. */
  fun valueIn(preferences: NotificationPreferences, periodicSyncEnabled: Boolean): Boolean = when (this) {
    ENABLED -> preferences.enabled
    HOMEWORK -> preferences.homework
    COMMUNICATIONS -> preferences.communications
    ABSENCES -> preferences.absences
    GRADES -> preferences.grades
    AGENDA -> preferences.agenda
    NOTES -> preferences.notes
    TEST -> preferences.test
    LIVE_TIMETABLE -> preferences.liveTimetable
    PERIODIC_SYNC -> periodicSyncEnabled
  }

  /** [preferences] con questo interruttore a [value] (invariata per [PERIODIC_SYNC]). */
  fun applyTo(preferences: NotificationPreferences, value: Boolean): NotificationPreferences = when (this) {
    ENABLED -> preferences.copy(enabled = value)
    HOMEWORK -> preferences.copy(homework = value)
    COMMUNICATIONS -> preferences.copy(communications = value)
    ABSENCES -> preferences.copy(absences = value)
    GRADES -> preferences.copy(grades = value)
    AGENDA -> preferences.copy(agenda = value)
    NOTES -> preferences.copy(notes = value)
    TEST -> preferences.copy(test = value)
    LIVE_TIMETABLE -> preferences.copy(liveTimetable = value)
    PERIODIC_SYNC -> preferences
  }

  companion object {
    /** Tutti gli interruttori, incluso il sync periodico. */
    val ALL: Set<NotificationPreferenceSyncField> = entries.toSet()

    /** I soli campi di [NotificationPreferences] (senza il sync periodico). */
    val PREFERENCES: Set<NotificationPreferenceSyncField> = ALL - PERIODIC_SYNC

    /** Il campo che corrisponde a un canale di notifica dell'app, o `null` se sconosciuto. */
    fun forChannelId(channelId: String): NotificationPreferenceSyncField? = when (channelId) {
      HomeworkChannelId -> HOMEWORK
      CommunicationsChannelId -> COMMUNICATIONS
      AbsencesChannelId -> ABSENCES
      GradesChannelId -> GRADES
      AgendaChannelId -> AGENDA
      NotesChannelId -> NOTES
      TestChannelId -> TEST
      LiveTimetableChannelId -> LIVE_TIMETABLE
      else -> null
    }

    /** I soli campi in cui [preferences]/[periodicSyncEnabled] si discostano dai default di fabbrica. */
    fun nonDefault(preferences: NotificationPreferences, periodicSyncEnabled: Boolean): Set<NotificationPreferenceSyncField> {
      val defaults = NotificationPreferences()
      return ALL.filterTo(LinkedHashSet()) { field ->
        field.valueIn(preferences, periodicSyncEnabled) != field.valueIn(defaults, DefaultPeriodicSyncEnabled)
      }
    }

    private const val DefaultPeriodicSyncEnabled = true
  }
}

/**
 * Contratto di registrazione delle modifiche locali verso `:engine-sync`.
 * I repository chiamano questi metodi dopo la scrittura locale (best-effort, mai bloccante).
 */
interface UserLocalSyncRecorder {
  suspend fun onCustomEventSaved(studentId: String, event: CustomEvent)
  suspend fun onCustomEventDeleted(studentId: String, eventId: String)
  suspend fun onSubjectGoalSaved(studentId: String, subject: String, periodCode: String?, targetAverage: Double)
  suspend fun onSubjectGoalDeleted(studentId: String, subject: String, periodCode: String?)
  suspend fun onTimetableOverrideSaved(studentId: String, schoolYearId: String, fingerprint: String, slot: TemplateSlot)
  suspend fun onTimetableOverrideDeleted(studentId: String, schoolYearId: String, fingerprint: String)
  suspend fun onSubjectColorChanged(studentId: String, subjectKey: String, argb: Int?)
  suspend fun onSubjectColorsReset(studentId: String, clearedKeys: Set<String>)
  suspend fun onAgendaCategoryOverrideSaved(studentId: String, schoolYearId: String, agendaItemId: String, category: AgendaCategory)
  suspend fun onHomeworkCompletionSaved(studentId: String, schoolYearId: String, homeworkId: String, done: Boolean)
  suspend fun onHomeworkCompletionDeleted(studentId: String, schoolYearId: String, homeworkId: String)

  /**
   * Registra una modifica ESPLICITA dell'utente alle preferenze notifiche / sync periodico: scrive
   * con timestamp corrente i soli [changedFields] (LWW per-campo), così si propaga agli altri dispositivi
   * anche quando riporta un interruttore al valore di default.
   */
  suspend fun onNotificationPreferencesChanged(
    studentId: String,
    preferences: NotificationPreferences,
    periodicSyncEnabled: Boolean,
    changedFields: Set<NotificationPreferenceSyncField> = NotificationPreferenceSyncField.ALL,
  ) = Unit

  fun beginLocalBulkWrite() {}
  fun markLocalWrite() {}
  fun endLocalBulkWrite() {}
  suspend fun onBackupImported(studentId: String, expectedDataEpoch: Long, snapshot: UserLocalBackupSnapshot)
  suspend fun onClassevivaAccountCleared()

  companion object {
    val NoOp: UserLocalSyncRecorder = object : UserLocalSyncRecorder {
      override suspend fun onCustomEventSaved(studentId: String, event: CustomEvent) = Unit
      override suspend fun onCustomEventDeleted(studentId: String, eventId: String) = Unit
      override suspend fun onSubjectGoalSaved(studentId: String, subject: String, periodCode: String?, targetAverage: Double) = Unit
      override suspend fun onSubjectGoalDeleted(studentId: String, subject: String, periodCode: String?) = Unit
      override suspend fun onTimetableOverrideSaved(studentId: String, schoolYearId: String, fingerprint: String, slot: TemplateSlot) = Unit
      override suspend fun onTimetableOverrideDeleted(studentId: String, schoolYearId: String, fingerprint: String) = Unit
      override suspend fun onSubjectColorChanged(studentId: String, subjectKey: String, argb: Int?) = Unit
      override suspend fun onSubjectColorsReset(studentId: String, clearedKeys: Set<String>) = Unit
      override suspend fun onAgendaCategoryOverrideSaved(studentId: String, schoolYearId: String, agendaItemId: String, category: AgendaCategory) = Unit
      override suspend fun onHomeworkCompletionSaved(studentId: String, schoolYearId: String, homeworkId: String, done: Boolean) = Unit
      override suspend fun onHomeworkCompletionDeleted(studentId: String, schoolYearId: String, homeworkId: String) = Unit
      override suspend fun onNotificationPreferencesChanged(
        studentId: String,
        preferences: NotificationPreferences,
        periodicSyncEnabled: Boolean,
        changedFields: Set<NotificationPreferenceSyncField>,
      ) = Unit
      override suspend fun onBackupImported(studentId: String, expectedDataEpoch: Long, snapshot: UserLocalBackupSnapshot) = Unit
      override suspend fun onClassevivaAccountCleared() = Unit
    }
  }
}

/** Una versione in conflitto esposta alla UI (pronta per `FluidVersionChoiceSheet`). */
data class UserSyncVersionItem(
  val revision: String,
  val source: String,
  /** Zero o poco più (il 1970) per un dato che non ha una data. */
  val timeMillis: Long,
  val text: String,
  val current: Boolean,
)

/** Un conflitto pendente su un dato utente locale. */
data class UserSyncConflictItem(
  val spaceId: SyncSpaceId,
  val recordId: String,
  val field: String,
  val title: String,
  val versions: List<UserSyncVersionItem>,
  /** «Tieni tutte e due» ha senso solo per un evento: una materia ha un colore, un'ora una correzione. */
  val canKeepBoth: Boolean = true,
)

/** Stato osservabile della sincronizzazione cifrata dei dati locali. */
data class UserLocalSyncUiState(
  val accountState: AccountState = AccountState.NoStore,
  val status: SyncStatus = SyncStatus(),
  val pendingCount: Int = 0,
  val isSyncing: Boolean = false,
  val lastSuccessMillis: Long? = null,
  val conflicts: List<UserSyncConflictItem> = emptyList(),
  val canSyncNow: Boolean = false,
)

/**
 * Adattatore HTTP verso il relay cifrato dell'Account Pampa (`/v1/sync/{collection}`,
 * contratto `b/api.md` § 4.10 e `AccountSync.kt`). Il relay riceve esclusivamente byte sigillati.
 */
class PampaUserSyncRelay(
  private val baseUrl: String = DefaultBaseUrl,
  private val httpClient: OkHttpClient = defaultHttpClient(),
  private val tokenProvider: suspend () -> TokenResult,
  private val epochProvider: suspend () -> Int,
  private val onBeforeSend: (suspend (accessToken: String) -> Unit)? = null,
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SyncSnapshotRelay {

  override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult =
    readPage(space, since, limit, rescan = false)

  override suspend fun pullSnapshot(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult =
    readPage(space, since, limit, rescan = true)

  private suspend fun readPage(space: SyncSpaceId, since: Long, limit: Int, rescan: Boolean): SyncPullResult {
    val collection = validatedCollection(space)
    val access = requireAccessToken()
    val query = "since=$since&limit=$limit" + if (rescan) "&rescan=1" else ""
    val request = Request.Builder()
      .url("${baseUrl.trimEnd('/')}/v1/sync/$collection?$query")
      .get()
      .header("accept", "application/json")
      .header("authorization", "Bearer $access")
      .build()
    val (json, serverTime) = executeJson(request)
    if (json.optionalBoolean("cursorExpired") == true) {
      return SyncPullResult.CursorExpired(serverTime)
    }
    val rows = json.array("records").map(::parseRemoteRow)
    val next = json.number("next")
    val checkpoint = maxOf(json.number("checkpoint") ?: since, rows.maxOfOrNull { it.seq } ?: since)
    return SyncPullResult.Rows(
      rows = rows,
      next = next ?: checkpoint,
      hasMore = next != null,
      serverTimeMillis = serverTime,
    )
  }

  override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch): SyncPushResult {
    val collection = validatedCollection(space)
    val access = requireAccessToken()
    val fallbackEpoch = if (batch.changes.any { it.payload == null }) epochProvider().coerceAtLeast(1) else 1
    val bodyJson = buildJsonObject {
      putJsonArray("changes") {
        for (change in batch.changes) {
          addJsonObject {
            put("recordId", change.recordId)
            put("baseVersion", change.baseVersion)
            put("deleted", change.deleted)
            put("keyVersion", change.payload?.keyVersion?.takeIf { it > 0 } ?: fallbackEpoch)
            if (!change.deleted) {
              change.payload?.let { payload ->
                put("ciphertext", PampaBase64.encode(payload.bytes))
              }
            }
          }
        }
      }
    }
    val request = Request.Builder()
      .url("${baseUrl.trimEnd('/')}/v1/sync/$collection")
      .post(bodyJson.toString().toRequestBody(JsonMediaType))
      .header("accept", "application/json")
      .header("authorization", "Bearer $access")
      .header("idempotency-key", batch.idempotencyKey)
      .build()
    val (json, serverTime) = executeJson(request)
    val seq = json.number("seq") ?: 0L
    fun parseAccepted(key: String): List<SyncAccepted> = json.array(key).map { element ->
      val row = element as? JsonObject ?: unreadableResponse()
      val version = row.number("version")?.takeIf { it > 0 } ?: unreadableResponse()
      SyncAccepted(row.recordId(), version, seq)
    }
    val accepted = parseAccepted("accepted") + parseAccepted("applied")
    val conflicts = json.array("conflicts").map(::parseRemoteRow)
    return SyncPushResult(accepted = accepted, conflicts = conflicts, serverTimeMillis = serverTime)
  }

  private suspend fun requireAccessToken(): String {
    val token = when (val result = tokenProvider()) {
      is TokenResult.Ok -> result.token
      TokenResult.Offline -> throw SyncRelayException(SyncFailure.Offline)
      TokenResult.SignedOut -> throw SyncRelayException(
        SyncFailure.Rejected("signed_out", "Accedi con Pampa Store per sincronizzare i dati personali."),
      )
      TokenResult.NotAllowed -> throw SyncRelayException(
        SyncFailure.Rejected(
          "not_allowed",
          "La sincronizzazione cifrata sarà attiva non appena Pampa Store abiliterà il permesso sync.data per Classeviva Expressive.",
        ),
      )
      TokenResult.Disconnected -> throw SyncRelayException(
        SyncFailure.Rejected("disconnected", "L'app è scollegata dall'Account Pampa. Ricollegala da Pampa Store."),
      )
      is TokenResult.Unavailable -> throw SyncRelayException(
        SyncFailure.Rejected("unavailable", result.reason),
      )
    }
    onBeforeSend?.invoke(token)
    return token
  }

  private suspend fun executeJson(request: Request): Pair<JsonObject, Long> = withContext(ioDispatcher) {
    try {
      httpClient.newCall(request).execute().use { response ->
        val serverTime = response.header("Date")?.let(::parseHttpDate) ?: 0L
        val rawBody = response.body?.string().orEmpty()
        val parsed = runCatching {
          if (rawBody.isBlank()) JsonObject(emptyMap()) else RelayJson.parseToJsonElement(rawBody) as JsonObject
        }.getOrNull()

        if (response.code in 200..299 && response.code != 202) {
          return@withContext (parsed ?: unreadableResponse()) to serverTime
        }
        if (response.code == 429) {
          val retrySeconds = (parsed?.get("retryAfter") as? JsonPrimitive)?.longOrNull
            ?: response.header("Retry-After")?.toLongOrNull()
            ?: 60L
          throw SyncRelayException(SyncFailure.RetryLater(retrySeconds.coerceAtLeast(1L) * 1_000L))
        }
        val code = (parsed?.get("error") as? JsonPrimitive)?.content
          ?: if (response.code == 202) "waiting" else "http_${response.code}"
        val reason = (parsed?.get("reason") as? JsonPrimitive)?.content
        val message = (parsed?.get("message") as? JsonPrimitive)?.content
        if (code == "unavailable" || response.code >= 500) {
          throw SyncRelayException(SyncFailure.Offline)
        }
        throw SyncRelayException(SyncFailure.Rejected(reason ?: code, message))
      }
    } catch (e: SyncRelayException) {
      throw e
    } catch (e: IOException) {
      throw SyncRelayException(SyncFailure.Offline, e)
    }
  }

  private fun parseRemoteRow(value: JsonElement): SyncRemoteRow {
    val row = value as? JsonObject ?: unreadableResponse()
    val deleted = row.optionalBoolean("deleted") ?: unreadableResponse()
    val version = row.number("version")?.takeIf { it > 0 || deleted } ?: unreadableResponse()
    val seq = row.number("seq") ?: unreadableResponse()
    val keyVersion = row.number("keyVersion")?.takeIf { it in 1..Int.MAX_VALUE.toLong() } ?: unreadableResponse()
    val recordId = row.recordId()
    if (row["blob"] != null && row["blob"] !is JsonNull) {
      throw SyncRelayException(SyncFailure.Rejected("blob", "riga grande non supportata in questa raccolta"))
    }
    val ciphertext = row["ciphertext"]
    val payload = when {
      deleted && (ciphertext == null || ciphertext is JsonNull) -> null
      ciphertext is JsonPrimitive && ciphertext.isString -> try {
        SyncSealedPayload(PampaBase64.decode(ciphertext.content), keyVersion.toInt())
      } catch (_: IllegalArgumentException) {
        unreadableResponse()
      }
      else -> unreadableResponse()
    }
    return SyncRemoteRow(recordId = recordId, version = version, deleted = deleted, payload = payload, seq = seq)
  }

  private fun validatedCollection(space: SyncSpaceId): String {
    val value = space.value
    if (!CollectionPattern.matches(value)) {
      throw SyncRelayException(SyncFailure.Rejected("invalid_space", "spazio non valido"))
    }
    return value
  }

  private fun parseHttpDate(text: String): Long? =
    runCatching { ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()

  private fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: unreadableResponse()

  private fun JsonObject.recordId(): String =
    (this["recordId"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content ?: unreadableResponse()

  private fun JsonObject.number(key: String): Long? {
    val value = this[key]
    if (value == null || value is JsonNull) return null
    return (value as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull?.takeIf { it >= 0 } ?: unreadableResponse()
  }

  private fun JsonObject.optionalBoolean(key: String): Boolean? {
    val value = this[key] ?: return null
    return (value as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull ?: unreadableResponse()
  }

  private fun unreadableResponse(): Nothing =
    throw SyncRelayException(SyncFailure.Rejected("unreadable_response", "Risposta del servizio non leggibile."))

  companion object {
    const val DefaultBaseUrl: String = "https://account.pampa-apps.com"
    private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val CollectionPattern = Regex("^[a-z0-9_-]{1,64}$")
    private val RelayJson = Json { ignoreUnknownKeys = true }

    fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
      .followRedirects(false)
      .followSslRedirects(false)
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .writeTimeout(20, TimeUnit.SECONDS)
      .build()
  }
}

/**
 * Sigillo E2E per i dati locali sincronizzati di Classeviva Expressive:
 * AES-256-GCM con `K_app(dev.antigravity.classevivaexpressive)` dell'epoca da `PampaAccount.appKey`,
 * busta [PampaEnvelope] e dati associati K4 [PampaLabels.recordAad].
 */
class PampaUserSyncSealer(
  private val packageName: String,
  private val accountStateProvider: suspend () -> AccountState,
  private val appKeyProvider: suspend () -> AppKeyResult,
  private val liveAccountStateProvider: suspend () -> AccountState? = accountStateProvider,
  private val onKeysVerified: (suspend (accountId: String, derivedRecordIdKey: ByteArray) -> Unit)? = null,
) : SyncSealer {

  override suspend fun seal(context: SyncSealContext, plaintext: ByteArray): SyncSealedPayload {
    val accountId = requireSignedInAccountId(accountStateProvider())
    val keys = requireAppKeys()
    var derivedIdKey: ByteArray? = null
    val sealed = try {
      // Riverifica lo stato LIVE autorevole dallo Store DOPO `appKey()` (fail-closed se lo Store non risponde).
      val liveState = liveAccountStateProvider()
        ?: throw SyncSealException("Impossibile confermare l'Account Pampa live con Pampa Store")
      if (requireSignedInAccountId(liveState) != accountId) {
        throw SyncSealException("Account Pampa cambiato durante il caricamento delle chiavi")
      }
      val key = keys.keys[keys.current]
        ?: throw SyncSealException("Manca la chiave dell'epoca ${keys.current}")
      val aad = PampaLabels.recordAad(accountId, packageName, context.space.value, context.recordId, context.version)
      val envelope = PampaEnvelope.seal(key, keys.current, plaintext, aad)
      if (onKeysVerified != null) {
        derivedIdKey = deriveRecordIdKey(keys)
      }
      SyncSealedPayload(envelope.toJson().toByteArray(Charsets.UTF_8), keys.current)
    } catch (e: PampaCryptoException) {
      throw SyncSealException("Impossibile sigillare ${context.recordId}", e)
    } finally {
      keys.keys.values.forEach { it.fill(0) }
    }
    derivedIdKey?.let { onKeysVerified?.invoke(accountId, it) }
    return sealed
  }

  override suspend fun open(context: SyncSealContext, payload: SyncSealedPayload): ByteArray {
    val accountId = requireSignedInAccountId(accountStateProvider())
    val keys = requireAppKeys()
    var derivedIdKey: ByteArray? = null
    val opened = try {
      val envelope = PampaEnvelope.parseJson(payload.bytes.decodeToString())
      val key = keys.keys[envelope.epoch]
        ?: throw SyncSealException("Manca la chiave dell'epoca ${envelope.epoch}")
      val aad = PampaLabels.recordAad(accountId, packageName, context.space.value, context.recordId, context.version)
      // Prima verifica il tag AES-GCM e l'AAD K4: salva la chiave HMAC SOLO se la decifratura riesce
      // e lo stato LIVE autorevole dello Store conferma ancora lo stesso Account Pampa.
      val plaintext = envelope.open(key, aad)
      val liveState = liveAccountStateProvider()
        ?: throw SyncSealException("Impossibile confermare l'Account Pampa live durante la decifratura")
      if (requireSignedInAccountId(liveState) != accountId) {
        throw SyncSealException("Account Pampa cambiato durante la decifratura")
      }
      if (onKeysVerified != null) {
        derivedIdKey = deriveRecordIdKey(keys)
      }
      plaintext
    } catch (e: PampaCryptoException) {
      throw SyncSealException("La riga ${context.recordId} non si apre o non è al suo posto (K4)", e)
    } finally {
      keys.keys.values.forEach { it.fill(0) }
    }
    derivedIdKey?.let { onKeysVerified?.invoke(accountId, it) }
    return opened
  }

  private fun requireSignedInAccountId(state: AccountState): String = when (state) {
    is AccountState.SignedIn -> state.profile.id.takeIf(String::isNotBlank)
      ?: throw SyncSealException("Identificativo Account Pampa non disponibile")
    AccountState.NoStore -> throw SyncSealException("Pampa Store non installato")
    is AccountState.StoreTooOld -> throw SyncSealException("Aggiorna Pampa Store per cifrare i dati")
    AccountState.SignedOut -> throw SyncSealException("Accedi con Pampa Store per cifrare i dati")
  }

  private suspend fun requireAppKeys(): AppKeyResult.Ok = when (val result = appKeyProvider()) {
    is AppKeyResult.Ok -> result
    AppKeyResult.NoE2e -> throw SyncSealException("Cifratura end-to-end non ancora attiva sull'Account Pampa")
    AppKeyResult.Locked -> throw SyncSealException("Chiave dell'account bloccata: sblocca il dispositivo o Pampa Store")
    AppKeyResult.NeedsDoor -> throw SyncSealException("Apri Pampa Store per confermare le chiavi dell'account")
    AppKeyResult.NotAllowed -> throw SyncSealException("Permesso sync.data non ancora abilitato in Pampa Store")
    AppKeyResult.SignedOut -> throw SyncSealException("Accedi con Pampa Store")
    AppKeyResult.NoStore -> throw SyncSealException("Pampa Store non installato")
  }
}

/**
 * Motore e coordinatore della sincronizzazione cifrata multi-dispositivo per i **soli 7 tipi di dati utente locali**:
 * `custom_events`, `subject_goals`, `timetable_overrides`, `subject_colors`, `agenda_category_overrides`,
 * `homework_completions`, `notification_preferences`.
 *
 * Invarianti di concorrenza e sicurezza:
 * - `lifecycleMutex` non viene MAI tenuto durante I/O di rete (`syncAll`), `PampaAccount.token`/`appKey`
 *   o `sessionStore.commitAccountWork`: nessun deadlock con `PampaAccount.sessionLock` (`onWiped`) né con
 *   `sessionStore.accountGuard` (`logout`).
 * - Ogni `EngineBundle` è vincolato a `(generation, abortEpoch, dbFile)`: `abortEpoch` interrompe subito
 *   i giri in volo senza bloccare, mentre `journalGeneration` è incrementato esclusivamente sotto
 *   `lifecycleMutex` (sempre monotono rispetto ai bundle pubblicati).
 * - Relay e sealer verificano generazione e Account Pampa PRIMA e DOPO l'acquisizione di token/chiavi
 *   (inclusa la verifica del claim JWT `sub` se presente) e persistono [MetaRecordIdKey] già durante la
 *   decifratura di un worker a freddo.
 * - Le cancellazioni usano il campo LWW booleano [FieldRemoved] invece di tombstone permanenti.
 * - La materializzazione calcola il digest su **tutti i campi** del documento (così un merge CRDT su
 *   campi con stamp inferiore aggiorna sempre Room/DataStore) e rispetta la barriera `activeLocalBulkWrites`.
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class UserLocalSyncController internal constructor(
  private val appContext: Context?,
  private val customEventDao: CustomEventDao,
  private val subjectGoalDao: SubjectGoalDao,
  private val agendaCategoryOverrideDao: AgendaCategoryOverrideDao,
  private val homeworkCompletionDao: HomeworkCompletionDao,
  private val timetableTemplateStore: TimetableTemplateStore,
  private val settingsStore: SettingsStore,
  private val sessionStore: SessionStore,
  private val json: Json,
  private val accountStateFlow: Flow<AccountState>,
  private val appKeyProvider: suspend () -> AppKeyResult,
  private val storeFactory: (rotate: Boolean) -> SyncStore,
  private val relayFactory: (beforeSendTokenCheck: suspend (String) -> Unit) -> SyncRelay,
  private val sealerFactory: (onKeysVerified: suspend (String, ByteArray) -> Unit) -> SyncSealer,
  private val nodeProvider: () -> String,
  private val scheduler: SyncScheduler,
  private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val wall: () -> Long = System::currentTimeMillis,
  private val onWipeExternalStore: (SyncStore) -> Unit = {},
  private val liveAccountRefresher: (suspend () -> AccountState?)? = null,
  /**
   * Effetto collaterale dopo aver materializzato preferenze notifiche arrivate da un altro dispositivo
   * (es. riallineare i canali disabilitati di `FluidNotify`). Iniettato così i test JVM restano
   * disaccoppiati da `NotificationManager`; invocato FUORI da ogni lock del controller.
   */
  private val onNotificationPreferencesMaterialized: suspend (NotificationPreferences, Boolean) -> Unit = { _, _ -> },
) : UserLocalSyncRecorder {

  @Inject
  constructor(
    @ApplicationContext context: Context,
    customEventDao: CustomEventDao,
    subjectGoalDao: SubjectGoalDao,
    agendaCategoryOverrideDao: AgendaCategoryOverrideDao,
    homeworkCompletionDao: HomeworkCompletionDao,
    timetableTemplateStore: TimetableTemplateStore,
    settingsStore: SettingsStore,
    sessionStore: SessionStore,
    json: Json,
  ) : this(
    appContext = context.applicationContext,
    customEventDao = customEventDao,
    subjectGoalDao = subjectGoalDao,
    agendaCategoryOverrideDao = agendaCategoryOverrideDao,
    homeworkCompletionDao = homeworkCompletionDao,
    timetableTemplateStore = timetableTemplateStore,
    settingsStore = settingsStore,
    sessionStore = sessionStore,
    json = json,
    accountStateFlow = PampaAccount.state(context.applicationContext),
    appKeyProvider = { PampaAccount.appKey(context.applicationContext, KeyPurpose.APP) },
    storeFactory = { rotate ->
      val app = context.applicationContext
      val dbName = resolveOrRotateSyncDbName(app, rotate = rotate)
      SqliteSyncStore(app, dbName)
    },
    relayFactory = { beforeSendTokenCheck ->
      val app = context.applicationContext
      PampaUserSyncRelay(
        tokenProvider = { PampaAccount.token(app, "sync", setOf("sync.data")) },
        epochProvider = {
          when (val k = PampaAccount.appKey(app, KeyPurpose.APP)) {
            is AppKeyResult.Ok -> {
              val current = k.current
              k.keys.values.forEach { it.fill(0) }
              current
            }
            else -> 1
          }
        },
        onBeforeSend = beforeSendTokenCheck,
      )
    },
    sealerFactory = { onKeysVerified ->
      val app = context.applicationContext
      PampaUserSyncSealer(
        packageName = app.packageName,
        accountStateProvider = { PampaAccount.state(app).value },
        liveAccountStateProvider = { readAuthoritativePampaAccountState(app) },
        appKeyProvider = { PampaAccount.appKey(app, KeyPurpose.APP) },
        onKeysVerified = onKeysVerified,
      )
    },
    nodeProvider = { EngineInstallId.get(context.applicationContext) },
    scheduler = FluidSyncWork.scheduler(context.applicationContext),
    onWipeExternalStore = { store -> wipeAndroidSyncStore(context.applicationContext, store) },
    liveAccountRefresher = { readAuthoritativePampaAccountState(context.applicationContext) },
    onNotificationPreferencesMaterialized = { _, _ ->
      // Rilegge le preferenze correnti dentro `withSchoolNotificationDeliveryLock`, esattamente come
      // `SchoolSettingsRepository`: spegne le categorie disattivate e riarma quelle tornate attive.
      reconcileSchoolNotificationChannels(context.applicationContext) {
        settingsStore.settings.first().notificationPreferences
      }
    },
  )

  private data class EngineBundle(
    val generation: Long,
    val abortEpoch: Long,
    val store: GuardedSyncStore,
    val engine: FluidSync,
    /** Le versioni di questo dispositivo messe da parte al primo collegamento, dello studente attivo. */
    val localVersions: MutableStateFlow<Map<SyncSpaceId, Map<String, SyncDocument>>> = MutableStateFlow(emptyMap()),
  )

  private val lifecycleMutex = Mutex()
  private val materializationMutex = Mutex()
  private val bundleCreateLock = Any()
  /** Incrementato ESCLUSIVAMENTE dentro `lifecycleMutex` prima di pubblicare un nuovo [EngineBundle]. */
  private val journalGeneration = AtomicLong(0L)
  /** Incrementato subito (lock-free) da wipe/rotazioni per interrompere i giri in volo. */
  private val abortEpoch = AtomicLong(0L)
  private val localWriteSeq = AtomicLong(0L)
  private val activeLocalBulkWrites = AtomicInteger(0)
  private val scope = CoroutineScope(SupervisorJob() + dispatcher)
  private val bundleState = MutableStateFlow<EngineBundle?>(null)

  private val _uiState = MutableStateFlow(UserLocalSyncUiState())
  val uiState: StateFlow<UserLocalSyncUiState> = _uiState.asStateFlow()

  /** Il motore attivo per `FluidSyncHost` (`WorkManager` in background — mai sul thread principale). */
  val fluidSync: FluidSync
    get() = getOrCreateBundleSync().engine

  init {
    scope.launch {
      ensureBundle()
    }
    scope.launch {
      combine(
        accountStateFlow,
        bundleState,
        sessionStore.session.map { it?.studentId?.takeIf(String::isNotBlank) },
      ) { account, bundle, activeStudentId -> Triple(account, bundle, activeStudentId) }
        .flatMapLatest { (account, bundle, activeStudentId) ->
          if (bundle == null) {
            flowOf(buildUiState(account, SyncOverview(), emptyList()))
          } else {
            val spaces = UserLocalSyncSpaces.All.map { bundle.engine.space(it) }
            if (activeStudentId != null) runCatching { publishLocalVersions(bundle, activeStudentId) }
            val statesFlow = combine(spaces.map { it.state }) { it }
            val conflictsFlow = combine(statesFlow, bundle.localVersions) { states, localVersions ->
              if (activeStudentId == null) {
                emptyList()
              } else {
                UserLocalSyncSpaces.All.flatMapIndexed { index, spaceId ->
                  localVersions[spaceId].orEmpty().mapNotNull { (recordId, local) ->
                    val current = states[index].records[recordId]?.takeIf { it.text(FieldStudentId) == activeStudentId }
                    current?.let { toLocalVersionItem(spaceId, recordId, local, it) }
                  }
                } +
                states.flatMap { spaceState ->
                  spaceState.conflicts.mapNotNull { conflict ->
                    val doc = spaceState.records[conflict.recordId]
                    // Isolamento rigoroso per studente: mai esporre conflitti di un altro studente.
                    if (doc?.text(FieldStudentId) != activeStudentId) return@mapNotNull null
                    toConflictItem(conflict, doc, bundle.engine.node)
                  }
                }
              }
            }
            combine(
              bundle.engine.overview,
              conflictsFlow,
            ) { overview, conflicts ->
              buildUiState(account, overview, conflicts)
            }
          }
        }.collect { _uiState.value = it }
    }
    // Se cambia l'Account Pampa attivo, azzera proattivamente il registro prima di qualunque worker in background.
    // Conferma prima lo stato LIVE autorevole dallo Store (fuori da `lifecycleMutex`) così una risposta
    // malformata pubblicata da `PampaAccount.refresh()` (es. `accountId` numerico) non cancella mai il journal.
    scope.launch {
      accountStateFlow
        .map { (it as? AccountState.SignedIn)?.profile?.id?.takeIf(String::isNotBlank) }
        .distinctUntilChangedBy { it }
        .collect { accountId ->
          if (accountId != null) {
            runCatching {
              val authoritativeId = (refreshLiveAccountState() as? AccountState.SignedIn)
                ?.profile?.id?.takeIf(String::isNotBlank)
              if (authoritativeId != accountId) return@runCatching
              lifecycleMutex.withLock {
                val liveAccountId = (currentAccountState() as? AccountState.SignedIn)?.profile?.id?.takeIf(String::isNotBlank)
                if (liveAccountId == accountId) {
                  ensurePampaAccountLocked(accountId, allowRotateFromDifferentAccount = true)
                }
              }
            }
          }
        }
    }
    // Quando un worker di background completa un giro riuscito, materializza SOLO i delta remoti.
    scope.launch {
      bundleState.filterNotNull().flatMapLatest { bundle ->
        bundle.engine.overview
          .map { it.lastSuccessMillis to it.conflicts }
          .distinctUntilChangedBy { it }
          .map { (lastSuccess, _) -> Triple(bundle.generation, bundle.abortEpoch, lastSuccess) }
      }.collect { (gen, bundleAbort, lastSuccess) ->
        if (lastSuccess != null && isBundleStillCurrent(gen, bundleAbort)) {
          runCatching { materializeFromSpaces(expectedGeneration = gen, expectedAbortEpoch = bundleAbort) }
        }
      }
    }
  }

  private fun isBundleStillCurrent(generation: Long, bundleAbort: Long): Boolean =
    journalGeneration.get() == generation && abortEpoch.get() == bundleAbort

  private fun getOrCreateBundleSync(): EngineBundle =
    bundleState.value ?: synchronized(bundleCreateLock) {
      bundleState.value ?: createBundle(
        generation = journalGeneration.get(),
        bundleAbortEpoch = abortEpoch.get(),
        rotate = false,
      ).also { bundleState.value = it }
    }

  private suspend fun ensureBundle(): EngineBundle =
    bundleState.value ?: withContext(dispatcher) { getOrCreateBundleSync() }

  private fun createBundle(generation: Long, bundleAbortEpoch: Long, rotate: Boolean): EngineBundle {
    val rawStore = storeFactory(rotate)
    val store = GuardedSyncStore(
      delegate = rawStore,
      generation = generation,
      bundleAbortEpoch = bundleAbortEpoch,
    )
    val baseRelay = relayFactory { accessToken ->
      verifyTokenMatchesBundleAuthorityOrFail(
        generation = generation,
        bundleAbortEpoch = bundleAbortEpoch,
        store = store,
        accessToken = accessToken,
      )
    }
    val baseSealer = sealerFactory { accountId, derivedIdKey ->
      // Garantisce che anche un `FluidSyncWorker` a freddo salvi `MetaRecordIdKey` DOPO verifica GCM/K4.
      persistRecordIdKeyFromSealer(
        generation = generation,
        bundleAbortEpoch = bundleAbortEpoch,
        store = store,
        accountId = accountId,
        derivedIdKey = derivedIdKey,
      )
    }
    val guardedSealer = GuardedSyncSealer(
      delegate = baseSealer,
      generation = generation,
      bundleAbortEpoch = bundleAbortEpoch,
      store = store,
    )
    val guardedRelay = GuardedSyncRelay(
      delegate = baseRelay,
      sealer = guardedSealer,
      generation = generation,
      bundleAbortEpoch = bundleAbortEpoch,
      store = store,
    )
    val engine = FluidSync(
      store = store,
      relay = guardedRelay,
      sealer = guardedSealer,
      node = nodeProvider(),
      wall = wall,
      dispatcher = dispatcher,
      config = SyncConfig(pushBatchSize = 40),
      scheduler = scheduler,
    )
    UserLocalSyncSpaces.All.forEach { engine.space(it) }
    return EngineBundle(
      generation = generation,
      abortEpoch = bundleAbortEpoch,
      store = store,
      engine = engine,
    )
  }

  private suspend fun persistRecordIdKeyFromSealer(
    generation: Long,
    bundleAbortEpoch: Long,
    store: SyncStore,
    accountId: String,
    derivedIdKey: ByteArray,
  ) {
    if (!isBundleStillCurrent(generation, bundleAbortEpoch)) return
    withContext(dispatcher) {
      if (!isBundleStillCurrent(generation, bundleAbortEpoch)) return@withContext
      try {
        store.transaction {
          if (!isBundleStillCurrent(generation, bundleAbortEpoch)) return@transaction
          val storedAccount = meta("", MetaPampaAccountId)?.decodeToString()
          if (storedAccount == null || storedAccount == accountId) {
            if (storedAccount == null) {
              putMeta("", MetaPampaAccountId, accountId.toByteArray(Charsets.UTF_8))
            }
            if (meta("", MetaRecordIdKey) == null) {
              putMeta("", MetaRecordIdKey, derivedIdKey)
            }
          }
        }
      } catch (_: SyncRelayException) {
        // Bundle già ruotato/azzerato: ignora senza toccare il disco.
      }
    }
  }

  /**
   * Verifica che il bundle appartenga ancora alla generazione corrente e allo stesso Account Pampa
   * confermato autorevolmente dallo Store (protegge anche `FluidSyncWorker` lanciato direttamente
   * da WorkManager senza passare da `syncNow()`, evitando che un `accountId` malformato in cache
   * faccia scattare un wipe del journal valido).
   * Usa `MetaPampaAccountId` su disco come unica fonte di verità transazionale (nessun mirror in
   * memoria che possa divergere in caso di rollback SQLite) e ricontrolla `isBundleStillCurrent`
   * sia PRIMA sia DOPO `refreshLiveAccountState()` prima di toccare SQLite.
   */
  private suspend fun verifyBundleAuthorityOrFail(
    generation: Long,
    bundleAbortEpoch: Long,
    store: SyncStore,
    forSealer: Boolean,
  ): String {
    fun failWiped(): Nothing {
      if (forSealer) throw SyncSealException("Registro locale azzerato durante la sincronizzazione")
      throw SyncRelayException(SyncFailure.Rejected("wiped", "Registro locale azzerato."))
    }
    fun failAccountChanged(displacedOwner: String): Nothing {
      // Wipe condizionato a (generazione, epoca, titolare effettivo) e ricontrollato LIVE dallo Store:
      // un worker con lettura obsoleta di A non cancella mai il journal appena legato a B.
      scope.launch {
        runCatching {
          wipeLocalSyncJournalIfGeneration(
            expectedGeneration = generation,
            expectedAbortEpoch = bundleAbortEpoch,
            expectedDisplacedOwner = displacedOwner,
          )
        }
      }
      if (forSealer) throw SyncSealException("Account Pampa cambiato: registro in corso di pulizia")
      throw SyncRelayException(SyncFailure.Rejected("account_changed", "Account Pampa cambiato."))
    }

    if (!isBundleStillCurrent(generation, bundleAbortEpoch)) failWiped()
    val account = refreshLiveAccountState() ?: run {
      if (forSealer) throw SyncSealException("Impossibile confermare l'Account Pampa live con Pampa Store")
      throw SyncRelayException(SyncFailure.RetryLater(5_000L))
    }
    // CRITICO: se il refresh ha appena innescato una rotazione di bundle, ferma subito SENZA toccare SQLite.
    if (!isBundleStillCurrent(generation, bundleAbortEpoch)) failWiped()
    if (account !is AccountState.SignedIn || account.profile.id.isBlank()) {
      if (forSealer) throw SyncSealException("Account Pampa non connesso")
      throw SyncRelayException(SyncFailure.Rejected("signed_out", "Accedi con Pampa Store per sincronizzare i dati personali."))
    }
    val activeAccountId = account.profile.id

    val (outcome, mismatchedOwner) = withContext(dispatcher) {
      if (!isBundleStillCurrent(generation, bundleAbortEpoch)) return@withContext -1 to null
      try {
        store.transaction {
          if (!isBundleStillCurrent(generation, bundleAbortEpoch)) return@transaction -1 to null
          val stored = meta("", MetaPampaAccountId)?.decodeToString()
          if (stored != null && stored != activeAccountId) {
            1 to stored
          } else {
            if (stored == null) {
              putMeta("", MetaPampaAccountId, activeAccountId.toByteArray(Charsets.UTF_8))
            }
            0 to null
          }
        }
      } catch (_: SyncRelayException) {
        -1 to null
      }
    }
    if (outcome == -1 || !isBundleStillCurrent(generation, bundleAbortEpoch)) failWiped()
    if (outcome == 1) failAccountChanged(displacedOwner = mismatchedOwner.orEmpty())
    return activeAccountId
  }

  /**
   * Controllo fail-closed eseguito DOPO `PampaAccount.token()` e PRIMA di inviare la richiesta HTTP:
   * impedisce che un cambio Pampa A → B avvenuto tra il controllo iniziale e `token()` mandi un batch
   * cifrato di A con il token Bearer di B.
   */
  private suspend fun verifyTokenMatchesBundleAuthorityOrFail(
    generation: Long,
    bundleAbortEpoch: Long,
    store: SyncStore,
    accessToken: String,
  ) {
    val activeAccountId = verifyBundleAuthorityOrFail(
      generation = generation,
      bundleAbortEpoch = bundleAbortEpoch,
      store = store,
      forSealer = false,
    )
    val jwtSubject = extractJwtSubjectOrNull(accessToken)
    if (jwtSubject != null && jwtSubject != activeAccountId) {
      // Lo Store conferma ancora `activeAccountId` come titolare del bundle: blocca la richiesta HTTP
      // rifiutando il token incoerente SENZA cancellare il journal né le modifiche pendenti di A.
      throw SyncRelayException(SyncFailure.Rejected("account_changed", "Token emesso per un altro Account Pampa."))
    }
  }

  /**
   * Wrapper fail-closed di [SyncStore]: serializza la chiusura/rimozione del DB su disco rispetto
   * alle transazioni locali e impedisce a un worker obsoleto di riaprire mai il vecchio file SQLite
   * quando `FluidSync.syncAll()` prosegue sulle raccolte successive dopo una rotazione di bundle.
   */
  private inner class GuardedSyncStore(
    val delegate: SyncStore,
    private val generation: Long,
    private val bundleAbortEpoch: Long,
  ) : SyncStore {
    private val lock = Any()
    @Volatile private var retired: Boolean = false

    fun retireAndWipe(wipe: (SyncStore) -> Unit) {
      retired = true
      synchronized(lock) {
        wipe(delegate)
      }
    }

    override fun <T> transaction(block: SyncStoreTransaction.() -> T): T = synchronized(lock) {
      if (retired || !isBundleStillCurrent(generation, bundleAbortEpoch)) {
        throw SyncRelayException(SyncFailure.Rejected("wiped", "Registro locale azzerato."))
      }
      delegate.transaction(block)
    }
  }

  private inner class GuardedSyncRelay(
    private val delegate: SyncRelay,
    private val sealer: SyncSealer,
    private val generation: Long,
    private val bundleAbortEpoch: Long,
    private val store: SyncStore,
  ) : SyncSnapshotRelay {
    override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult {
      val accountId = verifyBundleAuthorityOrFail(generation, bundleAbortEpoch, store, forSealer = false)
      return linkAfterReading(generation, bundleAbortEpoch, store, sealer, accountId, space, since, delegate.pull(space, since, limit))
    }

    override suspend fun pullSnapshot(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult {
      val accountId = verifyBundleAuthorityOrFail(generation, bundleAbortEpoch, store, forSealer = false)
      val page = if (delegate is SyncSnapshotRelay) {
        delegate.pullSnapshot(space, since, limit)
      } else {
        delegate.pull(space, since, limit)
      }
      return linkAfterReading(generation, bundleAbortEpoch, store, sealer, accountId, space, since, page)
    }

    override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch): SyncPushResult {
      verifyBundleAuthorityOrFail(generation, bundleAbortEpoch, store, forSealer = false)
      return delegate.push(space, batch).also { giveWayToAccount(store, sealer, space, it.conflicts) }
    }
  }

  private inner class GuardedSyncSealer(
    private val delegate: SyncSealer,
    private val generation: Long,
    private val bundleAbortEpoch: Long,
    private val store: SyncStore,
  ) : SyncSealer {
    override suspend fun seal(context: SyncSealContext, plaintext: ByteArray): SyncSealedPayload {
      verifyBundleAuthorityOrFail(generation, bundleAbortEpoch, store, forSealer = true)
      return delegate.seal(context, plaintext)
    }

    override suspend fun open(context: SyncSealContext, payload: SyncSealedPayload): ByteArray {
      verifyBundleAuthorityOrFail(generation, bundleAbortEpoch, store, forSealer = true)
      return delegate.open(context, payload)
    }
  }

  private fun rejectedReport(failure: SyncFailure): SyncReport = SyncReport(
    listOf(
      SyncSpaceReport(
        space = UserLocalSyncSpaces.CustomEvents,
        pushed = 0,
        pulled = 0,
        merged = 0,
        conflicts = 0,
        supersededByDelete = 0,
        purged = 0,
        fullResync = false,
        failure = failure,
      ),
    ),
  )

  /**
   * Sincronizza adesso tutte le 7 raccolte utente locali:
   * 1. fuori da `lifecycleMutex`: legge lo stato Pampa e deriva l'eventuale chiave HMAC vincolata all'account;
   * 2. sotto `lifecycleMutex` (veloce, locale): riverifica che l'account live non sia cambiato durante la
   *    sospensione (così un vecchio ID A non cancella mai il journal già attivato per B);
   * 3. fuori da `lifecycleMutex`: esegue `syncAll()` (nessun deadlock con `PampaAccount.onWiped` né `accountGuard`);
   *    la prima volta, fra la lettura e l'invio, confronta i dati già sul telefono ([linkAfterReading]);
   * 4. materializza SOLO i delta remoti verificando generazione, `abortEpoch`, `localWriteSeq` e bulk write.
   */
  suspend fun syncNow(): SyncReport {
    val initialAccount = currentAccountState()
    val initialSignedInId = (initialAccount as? AccountState.SignedIn)?.profile?.id?.takeIf(String::isNotBlank)
    val fetched = if (initialSignedInId != null) {
      fetchRecordIdKeyOutsideLockIfMissing(expectedAccountId = initialSignedInId)
    } else {
      RecordIdKeyFetch.Unavailable(authoritativelyConfirmed = false)
    }
    if (fetched is RecordIdKeyFetch.AccountChanged) {
      return rejectedReport(SyncFailure.Rejected("account_changed", "Account Pampa cambiato durante la sincronizzazione."))
    }
    val authoritativelyConfirmed = when (fetched) {
      is RecordIdKeyFetch.Ready -> fetched.authoritativelyConfirmed
      is RecordIdKeyFetch.Unavailable -> fetched.authoritativelyConfirmed
      RecordIdKeyFetch.AccountChanged -> false
    }
    val bundle = try {
      lifecycleMutex.withLock {
        val liveSignedInId = (currentAccountState() as? AccountState.SignedIn)?.profile?.id?.takeIf(String::isNotBlank)
        if (initialSignedInId != null && liveSignedInId != initialSignedInId) {
          return rejectedReport(SyncFailure.Rejected("account_changed", "Account Pampa cambiato durante la sincronizzazione."))
        }
        if (liveSignedInId != null) {
          val allowed = ensurePampaAccountLocked(
            accountId = liveSignedInId,
            allowRotateFromDifferentAccount = authoritativelyConfirmed && liveSignedInId == initialSignedInId,
          )
          if (!allowed) {
            return rejectedReport(SyncFailure.RetryLater(5_000L))
          }
          if (fetched is RecordIdKeyFetch.Ready && liveSignedInId == initialSignedInId) {
            storeRecordIdKeyIfMissingLocked(expectedAccountId = liveSignedInId, idKey = fetched.key)
          }
        }
        ensureBundle()
      }
    } catch (e: SyncRelayException) {
      return rejectedReport(e.failure)
    }
    // CRITICO: `syncAll()` gira FUORI da `lifecycleMutex` per evitare deadlock con `PampaAccount.sessionLock`
    // (durante `onWiped`) e con `sessionStore.accountGuard` (durante logout/scritture repository).
    val report = try {
      bundle.engine.syncAll()
    } catch (e: SyncRelayException) {
      rejectedReport(e.failure)
    }
    if (isBundleStillCurrent(bundle.generation, bundle.abortEpoch)) {
      materializeFromSpaces(expectedGeneration = bundle.generation, expectedAbortEpoch = bundle.abortEpoch)
    }
    return report
  }

  /** Materializza SOLO i record remoti nuovi/cambiati rispetto all'ultimo stato già applicato in locale. */
  suspend fun materializeFromSpaces(
    expectedGeneration: Long? = null,
    expectedAbortEpoch: Long? = null,
  ) {
    val notificationUpdate = materializationMutex.withLock {
      materializeFromSpacesLocked(expectedGeneration, expectedAbortEpoch)
    }
    // Effetti collaterali (canali `FluidNotify`) FUORI da `materializationMutex` e `lifecycleMutex`:
    // il callback prende `withSchoolNotificationDeliveryLock` e non deve mai annidarsi nei lock del sync.
    if (notificationUpdate != null) {
      try {
        onNotificationPreferencesMaterialized(notificationUpdate.preferences, notificationUpdate.periodicSyncEnabled)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        // Best-effort: le preferenze sono già in DataStore e il prossimo worker le rispetta comunque.
      }
    }
  }

  private suspend fun materializeFromSpacesLocked(
    expectedGeneration: Long?,
    expectedAbortEpoch: Long?,
  ): NotificationPreferencesUpdate? {
    repeat(MaxMaterializationAttempts) {
      val prepared = try {
        lifecycleMutex.withLock {
          prepareMaterializationLocked(expectedGeneration, expectedAbortEpoch)
        }
      } catch (_: SyncRelayException) {
        return null
      } ?: return null
      if (!prepared.hasChanges) return null
      when (val result = applyMaterializationOutsideLifecycleLock(prepared)) {
        is MaterializationAttempt.Committed -> {
          try {
            lifecycleMutex.withLock {
              if (isBundleStillCurrent(result.outcome.generation, result.outcome.abortEpoch)) {
                commitMaterializedMetadataLocked(result.outcome)
              }
            }
          } catch (_: SyncRelayException) {
            // DataStore è già aggiornato: l'effetto collaterale va comunque riallineato.
          }
          return result.outcome.notificationPreferencesUpdate
        }
        MaterializationAttempt.AbortedByWipe -> return null
        MaterializationAttempt.RetryDueToLocalWrite -> Unit
      }
    }
    return null
  }

  /**
   * Risolve un conflitto scelto nel `FluidVersionChoiceSheet` (`engine-revisions`),
   * leggendo lo studente attivo DENTRO `lifecycleMutex` così un logout in volo impedisce mutazioni sul vecchio profilo.
   */
  suspend fun resolveConflict(
    conflict: UserSyncConflictItem,
    keep: List<String>,
    shown: List<String>,
  ): SyncResolution {
    val (resolution, bundle) = try {
      lifecycleMutex.withLock {
        val activeBundle = ensureBundle()
        val activeStudentId = sessionStore.session.value?.studentId?.takeIf(String::isNotBlank)
          ?: return@withLock SyncResolution.NotFound to activeBundle
        val space = activeBundle.engine.space(conflict.spaceId)
        space.load()
        val doc = space.document(conflict.recordId)
        if (doc?.text(FieldStudentId) != activeStudentId) {
          return@withLock SyncResolution.NotFound to activeBundle
        }
        if (conflict.field == LocalVersionField) {
          return@withLock resolveLocalVersionLocked(activeBundle, activeStudentId, conflict, doc, keep, shown) to activeBundle
        }
        val resolved = space.resolve(conflict.recordId, conflict.field, keep, shown)
        if (resolved is SyncResolution.Resolved && conflict.spaceId == UserLocalSyncSpaces.CustomEvents) {
          for (copyId in resolved.copies) {
            val copyDoc = space.document(copyId) ?: continue
            val originalEventId = copyDoc.text(FieldEventId) ?: copyId
            val originalTitle = copyDoc.text(FieldTitle).orEmpty()
            val copyEventId = "${originalEventId}_copy_${copyId.take(8)}"
            val copyTitle = if (originalTitle.endsWith(" (copia)")) originalTitle else "$originalTitle (copia)"
            space.edit(copyId) {
              text(FieldEventId, copyEventId)
              text(FieldTitle, copyTitle)
              bool(FieldRemoved, false)
            }
          }
        }
        resolved to activeBundle
      }
    } catch (_: SyncRelayException) {
      return SyncResolution.NotFound
    }
    if (resolution is SyncResolution.Resolved && isBundleStillCurrent(bundle.generation, bundle.abortEpoch)) {
      materializeFromSpaces(expectedGeneration = bundle.generation, expectedAbortEpoch = bundle.abortEpoch)
    }
    return resolution
  }

  /**
   * Richiamato da `PampaAccount.onWiped(context)` su uscita da remoto/revoca Account Pampa oppure
   * su logout/cambio studente Classeviva: segnala subito `abortEpoch`, ruota sotto `lifecycleMutex`
   * su una generazione sempre monotona e su un nuovo file SQLite **senza toccare** i record sul relay
   * né il lavoro periodico `FluidSyncWork.PeriodicName` (gestito esclusivamente da [syncPeriodicWorkPolicy]).
   */
  suspend fun wipeLocalSyncJournal() = withContext(NonCancellable) {
    // Segnala subito l'interruzione agli eventuali bundle già creati, serializzando rispetto
    // alla creazione a freddo su `bundleCreateLock` così nessun bundle nuovo può mai leggere
    // un'epoca precedente e venire pubblicato già invalidato prima della rotazione.
    synchronized(bundleCreateLock) {
      if (bundleState.value != null) {
        abortEpoch.incrementAndGet()
      }
    }
    localWriteSeq.incrementAndGet()
    lifecycleMutex.withLock {
      withContext(dispatcher) {
        synchronized(bundleCreateLock) {
          val previous = bundleState.value
          if (previous != null) {
            previous.store.retireAndWipe(onWipeExternalStore)
          } else {
            appContext?.let(::cancelPendingOneShotSyncWork)
          }
          val nextGeneration = journalGeneration.incrementAndGet()
          val nextAbortEpoch = abortEpoch.incrementAndGet()
          bundleState.value = createBundle(
            generation = nextGeneration,
            bundleAbortEpoch = nextAbortEpoch,
            rotate = true,
          )
        }
      }
    }
  }

  /**
   * Pulisce il journal SOLO se:
   * 1. lo Store LIVE conferma che [expectedDisplacedOwner] NON è più l'account attivo (così un worker
   *    con una lettura obsoleta di A non cancella mai il journal appena legato a B nella stessa generazione);
   * 2. sotto `lifecycleMutex`, il bundle attivo è ancora quello di `(expectedGeneration, expectedAbortEpoch)`
   *    e su disco appartiene ancora a [expectedDisplacedOwner].
   */
  private suspend fun wipeLocalSyncJournalIfGeneration(
    expectedGeneration: Long,
    expectedAbortEpoch: Long,
    expectedDisplacedOwner: String,
  ) = withContext(NonCancellable) {
    if (expectedDisplacedOwner.isBlank()) return@withContext
    val liveNow = refreshLiveAccountState() ?: return@withContext
    val ownerDisplaced = when (liveNow) {
      AccountState.SignedOut -> true
      is AccountState.SignedIn -> liveNow.profile.id.isNotBlank() && liveNow.profile.id != expectedDisplacedOwner
      AccountState.NoStore, is AccountState.StoreTooOld -> false
    }
    if (!ownerDisplaced) return@withContext

    lifecycleMutex.withLock {
      if (!isBundleStillCurrent(expectedGeneration, expectedAbortEpoch)) return@withLock
      val currentBundle = bundleState.value ?: return@withLock
      val currentStoredOwner = try {
        withContext(dispatcher) {
          currentBundle.store.transaction { meta("", MetaPampaAccountId)?.decodeToString() }
        }
      } catch (_: SyncRelayException) {
        return@withLock
      }
      if (currentStoredOwner != expectedDisplacedOwner) return@withLock

      localWriteSeq.incrementAndGet()
      withContext(dispatcher) {
        synchronized(bundleCreateLock) {
          if (!isBundleStillCurrent(expectedGeneration, expectedAbortEpoch)) return@synchronized
          val previous = bundleState.value
          if (previous != null) {
            previous.store.retireAndWipe(onWipeExternalStore)
          } else {
            appContext?.let(::cancelPendingOneShotSyncWork)
          }
          val nextGeneration = journalGeneration.incrementAndGet()
          val nextAbortEpoch = abortEpoch.incrementAndGet()
          bundleState.value = createBundle(
            generation = nextGeneration,
            bundleAbortEpoch = nextAbortEpoch,
            rotate = true,
          )
        }
      }
    }
  }

  override suspend fun onClassevivaAccountCleared() {
    try {
      wipeLocalSyncJournal()
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      // Logout già committato in SessionStore: la rotazione del journal locale è best-effort.
    }
  }

  /**
   * Unico proprietario di `FluidSyncWork.PeriodicName`: attiva il sync periodico quando sia l'Account
   * Pampa sia una sessione Classeviva sono attivi e lo cancella negli altri casi (nessuna race con i wipe).
   */
  fun syncPeriodicWorkPolicy(
    accountState: AccountState,
    classevivaSignedIn: Boolean = sessionStore.session.value?.studentId?.isNotBlank() == true,
  ) {
    val ctx = appContext ?: return
    if (accountState is AccountState.SignedIn && classevivaSignedIn) {
      runCatching { FluidSyncWork.schedulePeriodic(ctx) }
    } else {
      runCatching { WorkManager.getInstance(ctx).cancelUniqueWork(FluidSyncWork.PeriodicName) }
    }
  }

  // --- Barriera bulk write (import backup) & registrazione delle 7 modifiche locali --------------------------------

  override fun beginLocalBulkWrite() {
    activeLocalBulkWrites.incrementAndGet()
    localWriteSeq.incrementAndGet()
  }

  override fun markLocalWrite() {
    localWriteSeq.incrementAndGet()
  }

  override fun endLocalBulkWrite() {
    localWriteSeq.incrementAndGet()
    activeLocalBulkWrites.decrementAndGet()
  }

  override suspend fun onCustomEventSaved(studentId: String, event: CustomEvent) {
    if (studentId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val space = bundle.engine.space(UserLocalSyncSpaces.CustomEvents)
      space.load()
      val recordId = findCustomEventRecordId(space.state.value.records, idKey, studentId, event.id)
        ?: syncRecordId(idKey, "ce", studentId, event.id)
      space.edit(recordId) {
        text(FieldStudentId, studentId)
        text(FieldEventId, event.id)
        text(FieldTitle, event.title)
        longText(FieldDescription, event.description)
        text(FieldDate, event.date)
        text(FieldTime, event.time)
        text(FieldSubject, event.subject)
        text(FieldCategory, event.category.name)
        text(FieldCreatedAt, event.createdAt)
        bool(FieldRemoved, false)
      }
      recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.CustomEvents, studentId, recordId, event.id)
    }
  }

  override suspend fun onCustomEventDeleted(studentId: String, eventId: String) {
    if (studentId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val space = bundle.engine.space(UserLocalSyncSpaces.CustomEvents)
      space.load()
      val recordId = findCustomEventRecordId(space.state.value.records, idKey, studentId, eventId)
        ?: syncRecordId(idKey, "ce", studentId, eventId)
      space.edit(recordId) {
        text(FieldStudentId, studentId)
        text(FieldEventId, eventId)
        bool(FieldRemoved, true)
      }
      recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.CustomEvents, studentId, recordId, aliveTrackedKey = null, removedTrackedKey = eventId)
    }
  }

  override suspend fun onSubjectGoalSaved(studentId: String, subject: String, periodCode: String?, targetAverage: Double) {
    if (studentId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val recordId = syncRecordId(idKey, "sg", studentId, subject, periodCode.orEmpty())
      val space = bundle.engine.space(UserLocalSyncSpaces.SubjectGoals)
      space.edit(recordId) {
        text(FieldStudentId, studentId)
        text(FieldSubject, subject)
        text(FieldPeriodCode, periodCode)
        real(FieldTargetAverage, targetAverage)
        bool(FieldRemoved, false)
      }
      recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.SubjectGoals, studentId, recordId, recordId)
    }
  }

  override suspend fun onSubjectGoalDeleted(studentId: String, subject: String, periodCode: String?) {
    if (studentId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val recordId = syncRecordId(idKey, "sg", studentId, subject, periodCode.orEmpty())
      val space = bundle.engine.space(UserLocalSyncSpaces.SubjectGoals)
      space.edit(recordId) {
        text(FieldStudentId, studentId)
        text(FieldSubject, subject)
        text(FieldPeriodCode, periodCode)
        bool(FieldRemoved, true)
      }
      recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.SubjectGoals, studentId, recordId, null)
    }
  }

  override suspend fun onTimetableOverrideSaved(
    studentId: String,
    schoolYearId: String,
    fingerprint: String,
    slot: TemplateSlot,
  ) {
    if (studentId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val recordId = syncRecordId(idKey, "to", studentId, schoolYearId, fingerprint)
      val space = bundle.engine.space(UserLocalSyncSpaces.TimetableOverrides)
      space.edit(recordId) {
        text(FieldStudentId, studentId)
        text(FieldSchoolYearId, schoolYearId)
        text(FieldFingerprint, fingerprint)
        text(FieldSlotJson, json.encodeToString(slot))
        bool(FieldRemoved, false)
      }
      recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.TimetableOverrides, studentId, recordId, recordId)
    }
  }

  override suspend fun onTimetableOverrideDeleted(studentId: String, schoolYearId: String, fingerprint: String) {
    if (studentId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val recordId = syncRecordId(idKey, "to", studentId, schoolYearId, fingerprint)
      val space = bundle.engine.space(UserLocalSyncSpaces.TimetableOverrides)
      space.edit(recordId) {
        text(FieldStudentId, studentId)
        text(FieldSchoolYearId, schoolYearId)
        text(FieldFingerprint, fingerprint)
        bool(FieldRemoved, true)
      }
      recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.TimetableOverrides, studentId, recordId, null)
    }
  }

  override suspend fun onSubjectColorChanged(studentId: String, subjectKey: String, argb: Int?) {
    if (studentId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val recordId = syncRecordId(idKey, "sc", studentId, subjectKey)
      val space = bundle.engine.space(UserLocalSyncSpaces.SubjectColors)
      if (argb == null) {
        space.edit(recordId) {
          text(FieldStudentId, studentId)
          text(FieldSubjectKey, subjectKey)
          bool(FieldRemoved, true)
        }
        recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.SubjectColors, studentId, recordId, null)
      } else {
        space.edit(recordId) {
          text(FieldStudentId, studentId)
          text(FieldSubjectKey, subjectKey)
          integer(FieldArgb, argb.toLong())
          bool(FieldRemoved, false)
        }
        recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.SubjectColors, studentId, recordId, recordId)
      }
    }
  }

  override suspend fun onSubjectColorsReset(studentId: String, clearedKeys: Set<String>) {
    if (studentId.isBlank() || clearedKeys.isEmpty()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val space = bundle.engine.space(UserLocalSyncSpaces.SubjectColors)
      for (subjectKey in clearedKeys) {
        val recordId = syncRecordId(idKey, "sc", studentId, subjectKey)
        space.edit(recordId) {
          text(FieldStudentId, studentId)
          text(FieldSubjectKey, subjectKey)
          bool(FieldRemoved, true)
        }
        recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.SubjectColors, studentId, recordId, null)
      }
    }
  }

  override suspend fun onAgendaCategoryOverrideSaved(
    studentId: String,
    schoolYearId: String,
    agendaItemId: String,
    category: AgendaCategory,
  ) {
    if (studentId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val recordId = syncRecordId(idKey, "ac", studentId, schoolYearId, agendaItemId)
      val space = bundle.engine.space(UserLocalSyncSpaces.AgendaCategoryOverrides)
      space.edit(recordId) {
        text(FieldStudentId, studentId)
        text(FieldSchoolYearId, schoolYearId)
        text(FieldAgendaItemId, agendaItemId)
        text(FieldCategory, category.name)
        bool(FieldRemoved, false)
      }
      recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.AgendaCategoryOverrides, studentId, recordId, recordId)
    }
  }

  override suspend fun onHomeworkCompletionSaved(
    studentId: String,
    schoolYearId: String,
    homeworkId: String,
    done: Boolean,
  ) {
    if (studentId.isBlank() || schoolYearId.isBlank() || homeworkId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val recordId = syncRecordId(idKey, "hc", studentId, schoolYearId, homeworkId)
      val space = bundle.engine.space(UserLocalSyncSpaces.HomeworkCompletions)
      space.edit(recordId) {
        text(FieldStudentId, studentId)
        text(FieldSchoolYearId, schoolYearId)
        text(FieldHomeworkId, homeworkId)
        bool(FieldDone, done)
        bool(FieldRemoved, false)
      }
      recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.HomeworkCompletions, studentId, recordId, recordId)
    }
  }

  override suspend fun onHomeworkCompletionDeleted(studentId: String, schoolYearId: String, homeworkId: String) {
    if (studentId.isBlank() || schoolYearId.isBlank() || homeworkId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      val recordId = syncRecordId(idKey, "hc", studentId, schoolYearId, homeworkId)
      val space = bundle.engine.space(UserLocalSyncSpaces.HomeworkCompletions)
      space.edit(recordId) {
        text(FieldStudentId, studentId)
        text(FieldSchoolYearId, schoolYearId)
        text(FieldHomeworkId, homeworkId)
        bool(FieldRemoved, true)
      }
      recordLocalAppliedStampLocked(bundle.store, space, UserLocalSyncSpaces.HomeworkCompletions, studentId, recordId, null)
    }
  }

  override suspend fun onNotificationPreferencesChanged(
    studentId: String,
    preferences: NotificationPreferences,
    periodicSyncEnabled: Boolean,
    changedFields: Set<NotificationPreferenceSyncField>,
  ) {
    if (studentId.isBlank() || changedFields.isEmpty()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      writeNotificationPreferencesLocked(bundle, idKey, studentId, preferences, periodicSyncEnabled, changedFields)
    }
  }

  /** Un solo record per studente; scrive i soli [fields] (più `student_id`/`removed`) con lo stamp corrente. */
  private suspend fun writeNotificationPreferencesLocked(
    bundle: EngineBundle,
    idKey: ByteArray,
    studentId: String,
    preferences: NotificationPreferences,
    periodicSyncEnabled: Boolean,
    fields: Set<NotificationPreferenceSyncField>,
  ) {
    if (fields.isEmpty()) return
    val recordId = syncRecordId(idKey, "np", studentId)
    val space = bundle.engine.space(UserLocalSyncSpaces.NotificationPreferences)
    // Un interruttore arrivato dall'account e non ancora scritto nelle impostazioni deve arrivarci lo stesso.
    val before = space.document(recordId)
    val upToDate = before == null || withContext(dispatcher) {
      bundle.store.transaction { readAppliedStamps(UserLocalSyncSpaces.NotificationPreferences.value, studentId)[recordId] }
    } == documentStampSignature(before, isRecordDeleted(before))
    space.edit(recordId) {
      text(FieldStudentId, studentId)
      for (field in fields) {
        bool(field.docField(), field.valueIn(preferences, periodicSyncEnabled))
      }
      bool(FieldRemoved, false)
    }
    recordLocalAppliedStampLocked(
      bundle.store, space, UserLocalSyncSpaces.NotificationPreferences, studentId, recordId, recordId,
      applied = upToDate,
      chosen = fields.mapTo(HashSet()) { it.docField() },
    )
  }

  override suspend fun onBackupImported(
    studentId: String,
    expectedDataEpoch: Long,
    snapshot: UserLocalBackupSnapshot,
  ) {
    if (studentId.isBlank()) return
    runSyncWriteSafely(studentId) { bundle, idKey ->
      // Verifica dentro `lifecycleMutex` che lo studente non sia cambiato dopo `commitAccountWork`,
      // e registra esclusivamente l'istantanea immutabile catturata sotto `accountGuard`.
      if (sessionStore.dataEpoch.value != expectedDataEpoch ||
        sessionStore.session.value?.studentId != studentId
      ) {
        return@runSyncWriteSafely
      }
      val ceSpace = bundle.engine.space(UserLocalSyncSpaces.CustomEvents)
      for (entity in snapshot.customEvents) {
        val event = runCatching { json.decodeFromString<CustomEvent>(entity.payload) }.getOrNull() ?: continue
        val recordId = syncRecordId(idKey, "ce", studentId, event.id)
        ceSpace.edit(recordId) {
          text(FieldStudentId, studentId)
          text(FieldEventId, event.id)
          text(FieldTitle, event.title)
          longText(FieldDescription, event.description)
          text(FieldDate, event.date)
          text(FieldTime, event.time)
          text(FieldSubject, event.subject)
          text(FieldCategory, event.category.name)
          text(FieldCreatedAt, event.createdAt ?: entity.createdAt)
          bool(FieldRemoved, false)
        }
        recordLocalAppliedStampLocked(bundle.store, ceSpace, UserLocalSyncSpaces.CustomEvents, studentId, recordId, event.id)
      }

      val sgSpace = bundle.engine.space(UserLocalSyncSpaces.SubjectGoals)
      for (goal in snapshot.subjectGoals) {
        val recordId = syncRecordId(idKey, "sg", studentId, goal.subject, goal.periodCode.orEmpty())
        sgSpace.edit(recordId) {
          text(FieldStudentId, studentId)
          text(FieldSubject, goal.subject)
          text(FieldPeriodCode, goal.periodCode)
          real(FieldTargetAverage, goal.targetAverage)
          bool(FieldRemoved, false)
        }
        recordLocalAppliedStampLocked(bundle.store, sgSpace, UserLocalSyncSpaces.SubjectGoals, studentId, recordId, recordId)
      }

      val toSpace = bundle.engine.space(UserLocalSyncSpaces.TimetableOverrides)
      for ((schoolYearId, template) in snapshot.timetableTemplates) {
        for ((fingerprint, slot) in template.manualOverrides) {
          val recordId = syncRecordId(idKey, "to", studentId, schoolYearId, fingerprint)
          toSpace.edit(recordId) {
            text(FieldStudentId, studentId)
            text(FieldSchoolYearId, schoolYearId)
            text(FieldFingerprint, fingerprint)
            text(FieldSlotJson, json.encodeToString(slot))
            bool(FieldRemoved, false)
          }
          recordLocalAppliedStampLocked(bundle.store, toSpace, UserLocalSyncSpaces.TimetableOverrides, studentId, recordId, recordId)
        }
      }

      val scSpace = bundle.engine.space(UserLocalSyncSpaces.SubjectColors)
      for ((subjectKey, argb) in snapshot.subjectColors) {
        val recordId = syncRecordId(idKey, "sc", studentId, subjectKey)
        scSpace.edit(recordId) {
          text(FieldStudentId, studentId)
          text(FieldSubjectKey, subjectKey)
          integer(FieldArgb, argb.toLong())
          bool(FieldRemoved, false)
        }
        recordLocalAppliedStampLocked(bundle.store, scSpace, UserLocalSyncSpaces.SubjectColors, studentId, recordId, recordId)
      }

      val hcSpace = bundle.engine.space(UserLocalSyncSpaces.HomeworkCompletions)
      for (completion in snapshot.homeworkCompletions) {
        // Isolamento per studente: una riga di un altro profilo presente nel backup non viaggia mai.
        if (completion.studentId != studentId) continue
        if (completion.schoolYearId.isBlank() || completion.homeworkId.isBlank()) continue
        val recordId = syncRecordId(idKey, "hc", studentId, completion.schoolYearId, completion.homeworkId)
        hcSpace.edit(recordId) {
          text(FieldStudentId, studentId)
          text(FieldSchoolYearId, completion.schoolYearId)
          text(FieldHomeworkId, completion.homeworkId)
          bool(FieldDone, completion.done)
          bool(FieldRemoved, false)
        }
        recordLocalAppliedStampLocked(bundle.store, hcSpace, UserLocalSyncSpaces.HomeworkCompletions, studentId, recordId, recordId)
      }

      // Import di un backup = scelta esplicita: scrive TUTTI gli interruttori presenti nello snapshot.
      val importedPreferences = snapshot.notificationPreferences
      val importedPeriodic = snapshot.periodicSyncEnabled
      if (importedPreferences != null || importedPeriodic != null) {
        val fields = buildSet {
          if (importedPreferences != null) addAll(NotificationPreferenceSyncField.PREFERENCES)
          if (importedPeriodic != null) add(NotificationPreferenceSyncField.PERIODIC_SYNC)
        }
        writeNotificationPreferencesLocked(
          bundle = bundle,
          idKey = idKey,
          studentId = studentId,
          preferences = importedPreferences ?: NotificationPreferences(),
          periodicSyncEnabled = importedPeriodic ?: true,
          fields = fields,
        )
      }
    }
  }

  // --- Chiave HMAC ID vincolata all'account ------------------------------------------------------------------------

  /**
   * Riusa la chiave HMAC in cache SOLO se il journal appartiene già a [expectedAccountId]:
   * dopo `appKey()` verifica lo stato LIVE autorevole dello Store (fail-closed: se lo Store non
   * risponde o risponde in forma illeggibile non accetta mai la chiave, né ricade sul profilo in cache).
   */
  private suspend fun fetchRecordIdKeyOutsideLockIfMissing(expectedAccountId: String): RecordIdKeyFetch {
    val existing = runCatching {
      lifecycleMutex.withLock { readRecordIdKeyForAccountLocked(expectedAccountId) }
    }.getOrNull()
    if (existing != null) return RecordIdKeyFetch.Ready(existing, authoritativelyConfirmed = false)
    val appKey = runCatching { appKeyProvider() }.getOrNull() as? AppKeyResult.Ok
    if (appKey == null) {
      return when (val live = refreshLiveAccountState()) {
        is AccountState.SignedIn -> {
          if (live.profile.id == expectedAccountId) {
            RecordIdKeyFetch.Unavailable(authoritativelyConfirmed = true)
          } else {
            RecordIdKeyFetch.AccountChanged
          }
        }
        AccountState.SignedOut -> RecordIdKeyFetch.AccountChanged
        null, AccountState.NoStore, is AccountState.StoreTooOld ->
          RecordIdKeyFetch.Unavailable(authoritativelyConfirmed = false)
      }
    }
    return try {
      when (val live = refreshLiveAccountState()) {
        null -> RecordIdKeyFetch.Unavailable(authoritativelyConfirmed = false)
        is AccountState.SignedIn -> {
          if (live.profile.id == expectedAccountId) {
            RecordIdKeyFetch.Ready(deriveRecordIdKey(appKey), authoritativelyConfirmed = true)
          } else {
            RecordIdKeyFetch.AccountChanged
          }
        }
        AccountState.SignedOut -> RecordIdKeyFetch.AccountChanged
        AccountState.NoStore, is AccountState.StoreTooOld ->
          RecordIdKeyFetch.Unavailable(authoritativelyConfirmed = false)
      }
    } finally {
      appKey.keys.values.forEach { it.fill(0) }
    }
  }

  private suspend fun readRecordIdKeyForAccountLocked(expectedAccountId: String): ByteArray? {
    val bundle = ensureBundle()
    return withContext(dispatcher) {
      bundle.store.transaction {
        val storedAccount = meta("", MetaPampaAccountId)?.decodeToString()
        if (storedAccount != expectedAccountId) return@transaction null
        meta("", MetaRecordIdKey)
      }
    }
  }

  private suspend fun readBoundRecordIdKeyLocked(): ByteArray? {
    val bundle = ensureBundle()
    return withContext(dispatcher) {
      bundle.store.transaction {
        if (meta("", MetaPampaAccountId) == null) return@transaction null
        meta("", MetaRecordIdKey)
      }
    }
  }

  private suspend fun storeRecordIdKeyIfMissingLocked(expectedAccountId: String, idKey: ByteArray) {
    val bundle = ensureBundle()
    withContext(dispatcher) {
      bundle.store.transaction {
        val storedAccount = meta("", MetaPampaAccountId)?.decodeToString()
        if (storedAccount == expectedAccountId && meta("", MetaRecordIdKey) == null) {
          putMeta("", MetaRecordIdKey, idKey)
        }
      }
    }
  }

  private suspend fun ensurePampaAccountLocked(
    accountId: String,
    allowRotateFromDifferentAccount: Boolean,
  ): Boolean {
    val bundle = ensureBundle()
    // Unica fonte di verità transazionale su disco (`MetaPampaAccountId` sotto `GuardedSyncStore.lock`):
    // nessun mirror in memoria che possa divergere in caso di rollback SQLite.
    val action = withContext(dispatcher) {
      bundle.store.transaction {
        val stored = meta("", MetaPampaAccountId)?.decodeToString()
        when {
          stored == accountId -> 0
          stored == null -> {
            if (!allowRotateFromDifferentAccount) {
              -1
            } else {
              putMeta("", MetaPampaAccountId, accountId.toByteArray(Charsets.UTF_8))
              0
            }
          }
          else -> {
            if (!allowRotateFromDifferentAccount) -1 else 1
          }
        }
      }
    }
    if (action == -1) return false
    if (action == 1) {
      withContext(NonCancellable + dispatcher) {
        localWriteSeq.incrementAndGet()
        synchronized(bundleCreateLock) {
          val previous = bundleState.value ?: bundle
          previous.store.retireAndWipe(onWipeExternalStore)
          bundleState.value = null
          val nextGen = journalGeneration.incrementAndGet()
          val nextAbort = abortEpoch.incrementAndGet()
          val fresh = createBundle(
            generation = nextGen,
            bundleAbortEpoch = nextAbort,
            rotate = true,
          )
          // Lega `MetaPampaAccountId` su disco PRIMA di pubblicare `fresh` in `bundleState`.
          fresh.store.transaction {
            putMeta("", MetaPampaAccountId, accountId.toByteArray(Charsets.UTF_8))
          }
          bundleState.value = fresh
        }
      }
    }
    return true
  }

  // --- Il primo collegamento ---------------------------------------------------------------------------------------

  /**
   * Il primo collegamento di una raccolta, dentro la sua lettura: l'engine applica le pagine del relay e solo dopo manda.
   * Quando il relay non ha altro, e prima che parta qualcosa, si confrontano i dati che il telefono aveva gia'
   * ([linkLocalData]). Sta qui e non in [syncNow] perche' il lavoro in sottofondo chiama solo `syncAll()`. Se non riesce,
   * la sincronizzazione della raccolta si ferma e il prossimo giro riprova.
   */
  private suspend fun linkAfterReading(
    generation: Long,
    bundleAbortEpoch: Long,
    store: SyncStore,
    sealer: SyncSealer,
    accountId: String,
    space: SyncSpaceId,
    since: Long,
    page: SyncPullResult,
  ): SyncPullResult {
    // L'ora del telefono si prende insieme a quella del relay: dopo si puo' aspettare un lock, o la chiave.
    val phoneMillis = wall()
    if (page !is SyncPullResult.Rows) return page
    giveWayToAccount(store, sealer, space, page.rows)
    val studentId = sessionStore.session.value?.studentId?.takeIf(String::isNotBlank) ?: return page
    if (page.hasMore) return page
    val clock = LinkClock(page.serverTimeMillis, phoneMillis)
    val linked = withContext(dispatcher) { store.transaction { isLinked(space, studentId) } }
    if (linked && !isMissingSomething(store, space, studentId, clock)) return page
    // Queste righe non sono ancora nel registro: l'engine le applica prima di chiedere un'altra pagina.
    if (page.rows.isNotEmpty()) {
      return SyncPullResult.Rows(page.rows, page.next, hasMore = page.next > since, page.serverTimeMillis)
    }
    linkLocalData(generation, bundleAbortEpoch, store, accountId, space, clock)
    return page
  }

  /** Vero se al registro manca qualcosa che l'app ha salvato: il telefono era pieno, o si e' spenta fra le due scritture. */
  private suspend fun isMissingSomething(store: SyncStore, space: SyncSpaceId, studentId: String, clock: LinkClock): Boolean {
    val items = try {
      readLocalItems(space, studentId)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      return false // Quello che arriva passa lo stesso.
    }
    return withContext(dispatcher) {
      store.transaction {
        val idKey = meta("", MetaRecordIdKey) ?: return@transaction false
        val documents = records(space.value).associate { it.recordId to it.local }
        items.any { it.decide(documents[it.registeredId(documents, idKey, studentId)], clock, node = "", json).send.isNotEmpty() }
      }
    }
  }

  private fun LocalItem.registeredId(documents: Map<String, SyncDocument>, idKey: ByteArray, studentId: String): String =
    eventId?.let { findCustomEventRecordId(documents, idKey, studentId, it) } ?: recordId(idKey)

  /** Prima che l'engine unisca [rows] ai dati in coda: quelli senza data di questo telefono lasciano il posto ([giveWay]). */
  private suspend fun giveWayToAccount(store: SyncStore, sealer: SyncSealer, space: SyncSpaceId, rows: List<SyncRemoteRow>) {
    val studentId = sessionStore.session.value?.studentId?.takeIf(String::isNotBlank) ?: return
    val unsent = withContext(dispatcher) { store.transaction { unsentVersions(space, studentId) } }
    if (unsent.isEmpty()) return
    val arriving = rows.filter { it.recordId in unsent && !it.deleted }.mapNotNull { row ->
      val payload = row.payload ?: return@mapNotNull null
      try {
        row.recordId to SyncDocumentCodec.decode(sealer.open(SyncSealContext(space, row.recordId, row.version), payload))
      } catch (_: SyncSealException) {
        null // Non si apre nemmeno per l'engine, che la mette da parte.
      } catch (_: SyncFormatException) {
        null
      }
    }.toMap()
    withContext(dispatcher) {
      store.transaction {
        // Una riga messa da parte perche' non si apriva puo' essere stata unita prima di questa lettura: vale lo stesso.
        val known = unsent.mapNotNull { id -> record(space.value, id)?.base?.let { id to it } }.toMap()
        giveWay(space, known + arriving)
      }
    }
  }

  /**
   * Confronta i dati di [space] gia' sul telefono con quelli del registro, appena letto per intero. Interrotto a meta' si
   * rifa' da capo: cio' che era gia' scritto risulta uguale. Le versioni da parte si salvano per prime.
   */
  private suspend fun linkLocalData(
    generation: Long,
    bundleAbortEpoch: Long,
    store: SyncStore,
    accountId: String,
    space: SyncSpaceId,
    clock: LinkClock,
  ) {
    val (studentId, items) = try {
      val work = sessionStore.captureAccountWork(allowOffline = true)
      work.session.studentId to sessionStore.commitAccountWork(work) { readLocalItems(space, work.session.studentId) }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      throw SyncRelayException(SyncFailure.RetryLater(5_000L), error)
    }
    val idKey = when (val fetched = fetchRecordIdKeyOutsideLockIfMissing(accountId)) {
      is RecordIdKeyFetch.Ready -> fetched.key
      is RecordIdKeyFetch.Unavailable -> {
        // Niente da confrontare, ma non si chiude: senza la chiave cio' che si crea adesso non entrerebbe mai nel registro.
        if (items.isEmpty()) return
        throw SyncSealException("Le modifiche aspettano la chiave dell'account: sblocca il telefono o apri Pampa Store.")
      }
      RecordIdKeyFetch.AccountChanged ->
        throw SyncRelayException(SyncFailure.Rejected("account_changed", "Account Pampa cambiato durante la sincronizzazione."))
    }
    lifecycleMutex.withLock {
      if (!isBundleStillCurrent(generation, bundleAbortEpoch) || sessionStore.session.value?.studentId != studentId) {
        throw SyncRelayException(SyncFailure.RetryLater(5_000L))
      }
      storeRecordIdKeyIfMissingLocked(accountId, idKey)
      val node = nodeProvider()
      val decisions = withContext(dispatcher) {
        store.transaction {
          val edited = readAppliedStamps(space.value, studentId).keys
          val records = records(space.value).associateBy { it.recordId }
          val documents = records.mapValues { it.value.local }
          val decided = items.mapNotNull { item ->
            val recordId = item.registeredId(documents, idKey, studentId)
            val record = records[recordId]
            // Cio' che si e' cambiato dopo il collegamento e' gia' nel registro con la sua data. Se la data ce l'ha
            // anche il telefono si confronta lo stesso: con l'orologio indietro, nel registro sembra piu' vecchia.
            val left = when {
              item.independentFields -> item.without(record?.let(::unsentFields).orEmpty())
              item.dateMillis == null && recordId in edited -> return@mapNotNull null
              else -> item
            }
            recordId to left.decide(record?.local, clock, node, json)
          }.toMap()
          val aside = decided.mapNotNull { (recordId, decision) -> decision.aside?.let { recordId to it } }
          if (aside.isNotEmpty()) {
            val before = readLocalVersions(space, studentId)
            // Interrotto e ripreso: gli interruttori gia' partiti non si confrontano piu', ma restano da parte.
            writeLocalVersions(space, studentId, before + aside.map { (id, now) -> id to SyncDocument(before[id]?.fields.orEmpty() + now.fields) })
          }
          decided
        }
      }
      writeWithOwnDate(store, space, node, dispatcher, decisions)
      if (decisions.values.any { it.send.isNotEmpty() }) scheduler.requestSync()
      withContext(dispatcher) { store.transaction { markLinked(space, studentId) } }
      publishLocalVersions(ensureBundle(), studentId)
    }
  }

  private fun unsentFields(record: SyncStoredRecord): Set<String> =
    record.local.fields.filter { (name, field) -> field != record.base?.fields?.get(name) }.keys

  /** I dati di [space] di questo studente, dove li tiene l'app. */
  private suspend fun readLocalItems(space: SyncSpaceId, studentId: String): List<LocalItem> = when (space) {
    UserLocalSyncSpaces.CustomEvents -> customEventDao.getAll().mapNotNull { it.toLocalItem(studentId, json) }
    UserLocalSyncSpaces.SubjectGoals -> subjectGoalDao.getAll().filter { it.studentId == studentId }.map { it.toLocalItem() }
    UserLocalSyncSpaces.TimetableOverrides ->
      timetableTemplateStore.readAllTemplates().flatMap { (year, template) -> template.toLocalItems(studentId, year, json) }
    UserLocalSyncSpaces.SubjectColors -> settingsStore.readSettings().subjectColorItems(studentId)
    UserLocalSyncSpaces.AgendaCategoryOverrides -> agendaCategoryOverrideDao.getByStudent(studentId).map { it.toLocalItem() }
    UserLocalSyncSpaces.HomeworkCompletions -> homeworkCompletionDao.getByStudent(studentId).mapNotNull { it.toLocalItem() }
    UserLocalSyncSpaces.NotificationPreferences -> listOfNotNull(settingsStore.readSettings().notificationItem(studentId))
    else -> emptyList()
  }

  /** Mostra le versioni messe da parte. Dentro la transazione: l'ultima scritta e' anche l'ultima mostrata. */
  private suspend fun publishLocalVersions(bundle: EngineBundle, studentId: String) = withContext(dispatcher) {
    bundle.store.transaction {
      bundle.localVersions.value = UserLocalSyncSpaces.All.associateWith { readLocalVersions(it, studentId) }
    }
  }

  /** La scelta fra la versione dell'account e quella di questo dispositivo: quella scelta diventa una modifica di adesso. */
  private suspend fun resolveLocalVersionLocked(
    bundle: EngineBundle,
    studentId: String,
    conflict: UserSyncConflictItem,
    current: SyncDocument,
    keep: List<String>,
    shown: List<String>,
  ): SyncResolution {
    val spaceId = conflict.spaceId
    val local = withContext(dispatcher) { bundle.store.transaction { readLocalVersions(spaceId, studentId) } }[conflict.recordId]
      ?: return SyncResolution.NotFound
    val now = toLocalVersionItem(spaceId, conflict.recordId, local, current)?.versions?.map { it.revision }
    val keepBoth = keep.size > 1
    // Solo un evento puo' esistere in due copie: per gli altri dati se ne tiene una.
    if (now == null || now.toSet() != shown.toSet() || (keepBoth && !conflict.canKeepBoth)) return SyncResolution.Stale(null)
    val space = bundle.engine.space(spaceId)
    val copies = ArrayList<String>()
    if (keepBoth) {
      val copyId = UUID.randomUUID().toString()
      space.edit(copyId) {
        local.fields.forEach { (name, field) -> set(name, field.value) }
        text(FieldEventId, "${local.text(FieldEventId)}_copy_${copyId.take(8)}")
        text(FieldTitle, "${local.text(FieldTitle).orEmpty().removeSuffix(" (copia)")} (copia)")
      }
      copies += copyId
    } else if (keep.single() == now.last()) {
      space.edit(conflict.recordId) { local.fields.forEach { (name, field) -> set(name, field.value) } }
    }
    withContext(dispatcher) {
      bundle.store.transaction { writeLocalVersions(spaceId, studentId, readLocalVersions(spaceId, studentId) - conflict.recordId) }
    }
    publishLocalVersions(bundle, studentId)
    return SyncResolution.Resolved(copies)
  }

  // --- Materializzazione delta-only --------------------------------------------------------------------------------

  private suspend fun prepareMaterializationLocked(
    expectedGeneration: Long?,
    expectedAbortEpoch: Long?,
  ): PreparedMaterialization? {
    if (activeLocalBulkWrites.get() > 0) return null
    val generation = journalGeneration.get()
    val currentAbort = abortEpoch.get()
    if (expectedGeneration != null && generation != expectedGeneration) return null
    if (expectedAbortEpoch != null && currentAbort != expectedAbortEpoch) return null
    val work = runCatching { sessionStore.captureAccountWork(allowOffline = true) }.getOrNull() ?: return null
    val studentId = work.session.studentId.takeIf(String::isNotBlank) ?: return null
    val bundle = ensureBundle()
    if (bundle.generation != generation || bundle.abortEpoch != currentAbort) return null
    val writeSeq = localWriteSeq.get()

    UserLocalSyncSpaces.All.forEach { bundle.engine.space(it).load() }
    val (idKey, snapshot) = withContext(dispatcher) {
      bundle.store.transaction {
        val key = meta("", MetaRecordIdKey)
        val spacesSnap = UserLocalSyncSpaces.All.associateWith { spaceId ->
          val allRecords = records(spaceId.value)
          val appliedStamps = readAppliedStamps(spaceId.value, studentId)
          val previouslyMaterialized = readMaterializedIds(spaceId.value, studentId)
          if (!isLinked(spaceId, studentId)) {
            // Niente arriva in Room sopra dati non ancora confrontati con l'account.
            return@associateWith SpaceDeltaSnapshot(emptyMap(), emptyMap(), emptySet(), previouslyMaterialized, appliedStamps)
          }
          settleLocalVersions(spaceId, studentId, allRecords)

          val deltaAlive = LinkedHashMap<String, SyncDocument>()
          val deltaRemoved = LinkedHashMap<String, SyncDocument>()
          val allAliveKeys = HashSet<String>()
          val nextAppliedStamps = LinkedHashMap(appliedStamps)

          for (rec in allRecords) {
            val doc = rec.local
            val removed = isRecordDeleted(doc)
            val belongsToStudent = doc.text(FieldStudentId) == studentId
            if (!removed && belongsToStudent) {
              val trackedKey = if (spaceId == UserLocalSyncSpaces.CustomEvents) {
                doc.text(FieldEventId)?.takeIf(String::isNotBlank) ?: rec.recordId
              } else {
                rec.recordId
              }
              allAliveKeys += trackedKey
            }
            val sig = documentStampSignature(doc, removed)
            if (appliedStamps[rec.recordId] != sig) {
              if (removed) {
                if (doc.isDeleted || belongsToStudent) {
                  deltaRemoved[rec.recordId] = doc
                }
              } else if (belongsToStudent) {
                deltaAlive[rec.recordId] = doc
              }
              nextAppliedStamps[rec.recordId] = sig
            }
          }

          val purgedKeys = previouslyMaterialized - allAliveKeys
          SpaceDeltaSnapshot(
            deltaAlive = deltaAlive,
            deltaRemoved = deltaRemoved,
            purgedKeys = purgedKeys,
            allAliveKeys = allAliveKeys,
            nextAppliedStamps = nextAppliedStamps,
          )
        }
        key to spacesSnap
      }
    }
    publishLocalVersions(bundle, studentId)
    val hasChanges = snapshot.values.any {
      it.deltaAlive.isNotEmpty() || it.deltaRemoved.isNotEmpty() || it.purgedKeys.isNotEmpty()
    }
    return PreparedMaterialization(
      generation = generation,
      abortEpoch = currentAbort,
      localWriteSeq = writeSeq,
      work = work,
      studentId = studentId,
      idKey = idKey,
      snapshot = snapshot,
      hasChanges = hasChanges,
    )
  }

  /** Lascia andare le versioni da parte che l'account ha gia', confermate. */
  private fun SyncStoreTransaction.settleLocalVersions(space: SyncSpaceId, studentId: String, records: List<SyncStoredRecord>) {
    val versions = readLocalVersions(space, studentId).ifEmpty { return }
    val confirmed = records.filterNot { it.dirty }.associateBy { it.recordId }
    val open = versions.filter { (recordId, local) ->
      confirmed[recordId]?.let { disputedFields(local, it.local, json).isEmpty() } != true
    }
    if (open.size != versions.size) writeLocalVersions(space, studentId, open)
  }

  private suspend fun applyMaterializationOutsideLifecycleLock(
    prepared: PreparedMaterialization,
  ): MaterializationAttempt {
    val studentId = prepared.studentId
    val idKey = prepared.idKey
    val snapshot = prepared.snapshot
    return sessionStore.commitAccountWork(prepared.work) {
      if (!isBundleStillCurrent(prepared.generation, prepared.abortEpoch)) {
        return@commitAccountWork MaterializationAttempt.AbortedByWipe
      }
      if (activeLocalBulkWrites.get() > 0 || localWriteSeq.get() != prepared.localWriteSeq) {
        return@commitAccountWork MaterializationAttempt.RetryDueToLocalWrite
      }

      // 1. Custom events (solo delta)
      val ceSnap = snapshot.getValue(UserLocalSyncSpaces.CustomEvents)
      for ((_, doc) in ceSnap.deltaAlive) {
        val eventId = doc.text(FieldEventId)?.takeIf(String::isNotBlank) ?: continue
        val title = doc.text(FieldTitle) ?: continue
        val date = doc.text(FieldDate) ?: continue
        val category = doc.text(FieldCategory)
          ?.let { raw -> runCatching { AgendaCategory.valueOf(raw) }.getOrNull() }
          ?: AgendaCategory.EVENT
        val event = CustomEvent(
          id = eventId,
          title = title,
          description = doc.text(FieldDescription).orEmpty(),
          date = date,
          time = doc.text(FieldTime),
          subject = doc.text(FieldSubject).orEmpty(),
          category = category,
          createdAt = doc.text(FieldCreatedAt),
        )
        customEventDao.upsert(
          CustomEventEntity(
            id = event.id,
            payload = json.encodeToString(event),
            date = event.date,
            time = event.time,
            createdAt = event.createdAt,
          ),
        )
      }
      if (ceSnap.deltaRemoved.isNotEmpty() || ceSnap.purgedKeys.isNotEmpty()) {
        val removedEventIds = ceSnap.deltaRemoved.values.mapNotNull { it.text(FieldEventId) }.toSet()
        for (localEntity in customEventDao.getAll()) {
          if (localEntity.id in ceSnap.allAliveKeys) continue
          val canonicalRecordId = idKey?.let { syncRecordId(it, "ce", studentId, localEntity.id) }
          if (localEntity.id in removedEventIds ||
            (canonicalRecordId != null && canonicalRecordId in ceSnap.deltaRemoved) ||
            localEntity.id in ceSnap.purgedKeys
          ) {
            customEventDao.deleteById(localEntity.id)
          }
        }
      }

      if (!isBundleStillCurrent(prepared.generation, prepared.abortEpoch)) {
        return@commitAccountWork MaterializationAttempt.AbortedByWipe
      }

      // 2. Subject goals (solo delta)
      val sgSnap = snapshot.getValue(UserLocalSyncSpaces.SubjectGoals)
      for ((_, doc) in sgSnap.deltaAlive) {
        val subject = doc.text(FieldSubject)?.takeIf(String::isNotBlank) ?: continue
        val periodCode = doc.text(FieldPeriodCode)
        val targetAverage = doc.real(FieldTargetAverage) ?: continue
        subjectGoalDao.upsert(
          SubjectGoalEntity(
            id = "$studentId::$subject::${periodCode.orEmpty()}",
            studentId = studentId,
            subject = subject,
            periodCode = periodCode,
            targetAverage = targetAverage,
            updatedAtEpochMillis = doc.latestStamp.millis.takeIf { it > 0L } ?: wall(),
          ),
        )
      }
      if (sgSnap.deltaRemoved.isNotEmpty() || sgSnap.purgedKeys.isNotEmpty()) {
        for (doc in sgSnap.deltaRemoved.values) {
          val subject = doc.text(FieldSubject)?.takeIf(String::isNotBlank) ?: continue
          subjectGoalDao.delete(studentId, subject, doc.text(FieldPeriodCode))
        }
        if (idKey != null) {
          for (localGoal in subjectGoalDao.getAll().filter { it.studentId == studentId }) {
            val recordId = syncRecordId(idKey, "sg", studentId, localGoal.subject, localGoal.periodCode.orEmpty())
            if (recordId !in sgSnap.allAliveKeys && (recordId in sgSnap.deltaRemoved || recordId in sgSnap.purgedKeys)) {
              subjectGoalDao.delete(studentId, localGoal.subject, localGoal.periodCode)
            }
          }
        }
      }

      if (!isBundleStillCurrent(prepared.generation, prepared.abortEpoch)) {
        return@commitAccountWork MaterializationAttempt.AbortedByWipe
      }

      // 3. Timetable overrides (solo delta)
      val toSnap = snapshot.getValue(UserLocalSyncSpaces.TimetableOverrides)
      for ((_, doc) in toSnap.deltaAlive) {
        val schoolYearId = doc.text(FieldSchoolYearId)?.takeIf(String::isNotBlank) ?: continue
        val fingerprint = doc.text(FieldFingerprint)?.takeIf(String::isNotBlank) ?: continue
        val slotJson = doc.text(FieldSlotJson) ?: continue
        val slot = runCatching { json.decodeFromString<TemplateSlot>(slotJson) }.getOrNull() ?: continue
        timetableTemplateStore.writeOverride(schoolYearId, fingerprint, slot)
      }
      if (toSnap.deltaRemoved.isNotEmpty() || toSnap.purgedKeys.isNotEmpty()) {
        for (doc in toSnap.deltaRemoved.values) {
          val year = doc.text(FieldSchoolYearId)?.takeIf(String::isNotBlank) ?: continue
          val fp = doc.text(FieldFingerprint)?.takeIf(String::isNotBlank) ?: continue
          timetableTemplateStore.deleteOverride(year, fp)
        }
        if (idKey != null) {
          for ((schoolYearId, template) in timetableTemplateStore.readAllTemplates()) {
            for (fingerprint in template.manualOverrides.keys) {
              val recordId = syncRecordId(idKey, "to", studentId, schoolYearId, fingerprint)
              if (recordId !in toSnap.allAliveKeys && (recordId in toSnap.deltaRemoved || recordId in toSnap.purgedKeys)) {
                timetableTemplateStore.deleteOverride(schoolYearId, fingerprint)
              }
            }
          }
        }
      }

      if (!isBundleStillCurrent(prepared.generation, prepared.abortEpoch)) {
        return@commitAccountWork MaterializationAttempt.AbortedByWipe
      }

      // 4. Subject colors (solo delta)
      val scSnap = snapshot.getValue(UserLocalSyncSpaces.SubjectColors)
      val colorsToPut = LinkedHashMap<String, Int>()
      for ((_, doc) in scSnap.deltaAlive) {
        val subjectKey = doc.text(FieldSubjectKey)?.takeIf(String::isNotBlank) ?: continue
        val argb = doc.integer(FieldArgb)?.toInt() ?: continue
        colorsToPut[subjectKey] = argb
      }
      val removedColorKeys = scSnap.deltaRemoved.values.mapNotNull { it.text(FieldSubjectKey) }.toSet()
      if (colorsToPut.isNotEmpty() || scSnap.deltaRemoved.isNotEmpty() || scSnap.purgedKeys.isNotEmpty()) {
        settingsStore.update { current ->
          val nextColors = LinkedHashMap(current.subjectColors)
          nextColors.putAll(colorsToPut)
          val iterator = nextColors.keys.iterator()
          while (iterator.hasNext()) {
            val subjectKey = iterator.next()
            if (subjectKey in colorsToPut) continue
            val recordId = idKey?.let { syncRecordId(it, "sc", studentId, subjectKey) }
            val wasRemoved = subjectKey in removedColorKeys ||
              (recordId != null && recordId !in scSnap.allAliveKeys && (recordId in scSnap.deltaRemoved || recordId in scSnap.purgedKeys))
            if (wasRemoved) iterator.remove()
          }
          if (nextColors == current.subjectColors) current else current.copy(subjectColors = nextColors)
        }
      }

      if (!isBundleStillCurrent(prepared.generation, prepared.abortEpoch)) {
        return@commitAccountWork MaterializationAttempt.AbortedByWipe
      }

      // 5. Agenda category overrides (solo delta)
      val acSnap = snapshot.getValue(UserLocalSyncSpaces.AgendaCategoryOverrides)
      for ((_, doc) in acSnap.deltaAlive) {
        val schoolYearId = doc.text(FieldSchoolYearId)?.takeIf(String::isNotBlank) ?: continue
        val agendaItemId = doc.text(FieldAgendaItemId)?.takeIf(String::isNotBlank) ?: continue
        val category = doc.text(FieldCategory)
          ?.takeIf { raw -> runCatching { AgendaCategory.valueOf(raw) }.isSuccess }
          ?: continue
        agendaCategoryOverrideDao.upsert(
          AgendaCategoryOverrideEntity(
            studentId = studentId,
            schoolYearId = schoolYearId,
            agendaItemId = agendaItemId,
            category = category,
            updatedAtEpochMillis = doc.latestStamp.millis.takeIf { it > 0L } ?: wall(),
          ),
        )
      }

      if (!isBundleStillCurrent(prepared.generation, prepared.abortEpoch)) {
        return@commitAccountWork MaterializationAttempt.AbortedByWipe
      }

      // 6. Homework completions (solo delta)
      val hcSnap = snapshot.getValue(UserLocalSyncSpaces.HomeworkCompletions)
      for ((_, doc) in hcSnap.deltaAlive) {
        val schoolYearId = doc.text(FieldSchoolYearId)?.takeIf(String::isNotBlank) ?: continue
        val homeworkId = doc.text(FieldHomeworkId)?.takeIf(String::isNotBlank) ?: continue
        val done = doc.bool(FieldDone) ?: continue
        homeworkCompletionDao.upsert(
          HomeworkCompletionEntity(
            studentId = studentId,
            schoolYearId = schoolYearId,
            homeworkId = homeworkId,
            done = done,
            updatedAtEpochMillis = doc.latestStamp.millis.takeIf { it > 0L } ?: wall(),
          ),
        )
      }
      if (hcSnap.deltaRemoved.isNotEmpty() || hcSnap.purgedKeys.isNotEmpty()) {
        for (doc in hcSnap.deltaRemoved.values) {
          // Un record cancellato a livello di relay puo' non avere piu' campi: lo copre il giro per recordId sotto.
          if (doc.text(FieldStudentId) != studentId) continue
          val schoolYearId = doc.text(FieldSchoolYearId)?.takeIf(String::isNotBlank) ?: continue
          val homeworkId = doc.text(FieldHomeworkId)?.takeIf(String::isNotBlank) ?: continue
          homeworkCompletionDao.delete(studentId, schoolYearId, homeworkId)
        }
        if (idKey != null) {
          for (local in homeworkCompletionDao.getByStudent(studentId)) {
            val recordId = syncRecordId(idKey, "hc", studentId, local.schoolYearId, local.homeworkId)
            if (recordId !in hcSnap.allAliveKeys && (recordId in hcSnap.deltaRemoved || recordId in hcSnap.purgedKeys)) {
              homeworkCompletionDao.delete(studentId, local.schoolYearId, local.homeworkId)
            }
          }
        }
      }

      if (!isBundleStillCurrent(prepared.generation, prepared.abortEpoch)) {
        return@commitAccountWork MaterializationAttempt.AbortedByWipe
      }

      // 7. Notification preferences + sync periodico (solo delta, solo lo studente attivo).
      // Applica i soli campi presenti nel documento e conserva il valore corrente per quelli assenti.
      var notificationUpdate: NotificationPreferencesUpdate? = null
      val npSnap = snapshot.getValue(UserLocalSyncSpaces.NotificationPreferences)
      for ((_, doc) in npSnap.deltaAlive) {
        if (doc.text(FieldStudentId) != studentId) continue
        val remoteValues = NotificationPreferenceSyncField.ALL.mapNotNull { field ->
          doc.bool(field.docField())?.let { field to it }
        }
        if (remoteValues.isEmpty()) continue
        settingsStore.update { current ->
          var preferences = current.notificationPreferences
          var periodic = current.periodicSyncEnabled
          for ((field, value) in remoteValues) {
            if (field == NotificationPreferenceSyncField.PERIODIC_SYNC) {
              periodic = value
            } else {
              preferences = field.applyTo(preferences, value)
            }
          }
          if (preferences == current.notificationPreferences && periodic == current.periodicSyncEnabled) {
            current
          } else {
            notificationUpdate = NotificationPreferencesUpdate(preferences, periodic)
            current.copy(notificationPreferences = preferences, periodicSyncEnabled = periodic)
          }
        }
      }

      MaterializationAttempt.Committed(
        MaterializationOutcome(
          generation = prepared.generation,
          abortEpoch = prepared.abortEpoch,
          studentId = studentId,
          snapshot = snapshot,
          notificationPreferencesUpdate = notificationUpdate,
        ),
      )
    }
  }

  private suspend fun commitMaterializedMetadataLocked(outcome: MaterializationOutcome) {
    val bundle = ensureBundle()
    if (bundle.generation != outcome.generation || bundle.abortEpoch != outcome.abortEpoch) return
    withContext(dispatcher) {
      bundle.store.transaction {
        for ((spaceId, delta) in outcome.snapshot) {
          writeMaterializedIds(spaceId.value, outcome.studentId, delta.allAliveKeys)
          writeAppliedStamps(spaceId.value, outcome.studentId, delta.nextAppliedStamps)
        }
      }
    }
  }

  private suspend fun recordLocalAppliedStampLocked(
    store: SyncStore,
    space: SyncSpace,
    spaceId: SyncSpaceId,
    studentId: String,
    recordId: String,
    aliveTrackedKey: String?,
    removedTrackedKey: String? = null,
    applied: Boolean = true,
    /** I campi scelti adesso; `null` se la modifica riguarda tutto l'elemento. */
    chosen: Set<String>? = null,
  ) {
    val doc = space.document(recordId) ?: return
    val sig = documentStampSignature(doc, isRecordDeleted(doc))
    val chosenAgain = withContext(dispatcher) {
      store.transaction {
        val stamps = LinkedHashMap(readAppliedStamps(spaceId.value, studentId))
        if (applied) stamps[recordId] = sig
        writeAppliedStamps(spaceId.value, studentId, stamps)
        val tracked = HashSet(readMaterializedIds(spaceId.value, studentId))
        if (aliveTrackedKey != null) {
          tracked += aliveTrackedKey
        } else {
          tracked -= (removedTrackedKey ?: recordId)
        }
        writeMaterializedIds(spaceId.value, studentId, tracked)
        // Una modifica di adesso vale piu' della versione messa da parte. (Gli interruttori si scelgono uno per uno.)
        val versions = readLocalVersions(spaceId, studentId)
        val aside = versions[recordId]
        if (aside != null) {
          val left = versions - recordId
          writeLocalVersions(spaceId, studentId, if (chosen == null) left else left + (recordId to SyncDocument(aside.fields - chosen)))
        }
        aside != null
      }
    }
    if (chosenAgain) publishLocalVersions(ensureBundle(), studentId)
  }

  private fun SyncStoreTransaction.readMaterializedIds(space: String, studentId: String): Set<String> {
    val raw = meta(space, "${MetaMaterializedIds}_$studentId")?.decodeToString() ?: return emptySet()
    return raw.lineSequence().filter(String::isNotBlank).toSet()
  }

  private fun SyncStoreTransaction.writeMaterializedIds(
    space: String,
    studentId: String,
    ids: Set<String>,
  ) {
    val key = "${MetaMaterializedIds}_$studentId"
    if (ids.isEmpty()) {
      putMeta(space, key, null)
    } else {
      putMeta(space, key, ids.sorted().joinToString("\n").toByteArray(Charsets.UTF_8))
    }
  }

  private fun SyncStoreTransaction.readAppliedStamps(space: String, studentId: String): Map<String, String> {
    val raw = meta(space, "${MetaAppliedStamps}_$studentId")?.decodeToString() ?: return emptyMap()
    val result = LinkedHashMap<String, String>()
    for (line in raw.lineSequence()) {
      val sep = line.indexOf('\t')
      if (sep <= 0) continue
      result[line.substring(0, sep)] = line.substring(sep + 1)
    }
    return result
  }

  private fun SyncStoreTransaction.writeAppliedStamps(
    space: String,
    studentId: String,
    stamps: Map<String, String>,
  ) {
    val key = "${MetaAppliedStamps}_$studentId"
    if (stamps.isEmpty()) {
      putMeta(space, key, null)
    } else {
      val encoded = stamps.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}\t${it.value}" }
      putMeta(space, key, encoded.toByteArray(Charsets.UTF_8))
    }
  }

  private suspend fun runSyncWriteSafely(
    @Suppress("UNUSED_PARAMETER") studentId: String,
    block: suspend (bundle: EngineBundle, idKey: ByteArray) -> Unit,
  ) {
    localWriteSeq.incrementAndGet()
    try {
      val initialAccount = currentAccountState()
      val initialSignedInId = (initialAccount as? AccountState.SignedIn)?.profile?.id?.takeIf(String::isNotBlank)
      val fetched = if (initialSignedInId != null) {
        fetchRecordIdKeyOutsideLockIfMissing(expectedAccountId = initialSignedInId)
      } else {
        RecordIdKeyFetch.Unavailable(authoritativelyConfirmed = false)
      }
      if (fetched is RecordIdKeyFetch.AccountChanged) return
      val authoritativelyConfirmed = when (fetched) {
        is RecordIdKeyFetch.Ready -> fetched.authoritativelyConfirmed
        is RecordIdKeyFetch.Unavailable -> fetched.authoritativelyConfirmed
        RecordIdKeyFetch.AccountChanged -> false
      }
      lifecycleMutex.withLock {
        val liveSignedInId = (currentAccountState() as? AccountState.SignedIn)?.profile?.id?.takeIf(String::isNotBlank)
        if (initialSignedInId != null && liveSignedInId != initialSignedInId) {
          // Cambio account o logout durante `appKey()`: non toccare MAI il journal già attivato per B.
          return
        }
        val idKey = if (liveSignedInId != null) {
          val allowed = ensurePampaAccountLocked(
            accountId = liveSignedInId,
            allowRotateFromDifferentAccount = authoritativelyConfirmed && liveSignedInId == initialSignedInId,
          )
          if (!allowed) return
          if (fetched is RecordIdKeyFetch.Ready && liveSignedInId == initialSignedInId) {
            storeRecordIdKeyIfMissingLocked(expectedAccountId = liveSignedInId, idKey = fetched.key)
          }
          readRecordIdKeyForAccountLocked(expectedAccountId = liveSignedInId)
        } else {
          // Anche se Pampa Store è temporaneamente assente o in avvio a freddo, se il journal
          // è già legato a un account continuiamo a registrare le modifiche locali.
          readBoundRecordIdKeyLocked()
        } ?: return
        val bundle = ensureBundle()
        block(bundle, idKey)
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      // Le scritture locali in Room/DataStore sono gia' committate: il sync e' best-effort.
    }
  }

  private fun isRecordDeleted(doc: SyncDocument): Boolean =
    doc.isDeleted || doc.bool(FieldRemoved) == true

  /**
   * Digest su **tutti i campi** del documento (non solo `latestStamp`): garantisce che un merge CRDT
   * che conserva un campo locale più recente (es. `title` a T3) e incorpora una modifica remota
   * precedente su un altro campo (es. `description` a T2 < T3) cambi sempre firma e aggiorni Room.
   */
  private fun documentStampSignature(doc: SyncDocument, removed: Boolean): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update("r=${if (removed) 1 else 0};d=${if (doc.isDeleted) 1 else 0};".toByteArray(Charsets.UTF_8))
    if (doc.isDeleted) {
      val s = doc.latestStamp
      digest.update("del=${s.millis}:${s.counter}:${s.node};".toByteArray(Charsets.UTF_8))
    }
    for (fieldName in doc.fields.keys.sorted()) {
      val field = doc.fields.getValue(fieldName)
      val s = field.stamp
      digest.update("$fieldName=${s.millis}:${s.counter}:${s.node}:${field.alternatives.size};".toByteArray(Charsets.UTF_8))
    }
    return PampaBase64.encode(digest.digest())
  }

  private fun findCustomEventRecordId(
    records: Map<String, SyncDocument>,
    idKey: ByteArray,
    studentId: String,
    eventId: String,
  ): String? {
    val canonical = syncRecordId(idKey, "ce", studentId, eventId)
    if (canonical in records) return canonical
    return records.entries.firstOrNull { (_, doc) ->
      doc.text(FieldStudentId) == studentId && doc.text(FieldEventId) == eventId
    }?.key
  }

  private fun toConflictItem(conflict: SyncConflict, doc: SyncDocument?, localNode: String): UserSyncConflictItem {
    val title = when (conflict.space) {
      UserLocalSyncSpaces.CustomEvents -> doc?.text(FieldTitle)?.ifBlank { "Evento personale" } ?: "Evento personale"
      else -> UserLocalSyncSpaces.labelOf(conflict.space)
    }
    return UserSyncConflictItem(
      spaceId = conflict.space,
      recordId = conflict.recordId,
      field = conflict.field,
      title = title,
      versions = conflict.versions.map { version ->
        UserSyncVersionItem(
          revision = version.revision,
          source = if (version.node == localNode) "Questo dispositivo" else "Altro dispositivo (${version.node.take(6)})",
          timeMillis = version.millis,
          text = version.text ?: "(vuoto)",
          current = version.current,
        )
      },
    )
  }

  /** La domanda su una versione messa da parte; `null` se non c'e' piu' niente di diverso da [current]. */
  private fun toLocalVersionItem(
    spaceId: SyncSpaceId,
    recordId: String,
    local: SyncDocument,
    current: SyncDocument,
  ): UserSyncConflictItem? {
    val disputed = disputedFields(local, current, json)
    if (disputed.isEmpty()) return null
    fun version(document: SyncDocument, isCurrent: Boolean) = UserSyncVersionItem(
      // Tutte e due possono essere partite da qui senza data: il prefisso le tiene distinte.
      revision = (if (isCurrent) "account-" else "locale-") + document.latestStamp.encode(),
      source = if (isCurrent) "Account Pampa" else "Questo dispositivo",
      timeMillis = document.latestStamp.millis,
      text = userLocalText(spaceId, document, disputed, json),
      current = isCurrent,
    )
    return UserSyncConflictItem(
      spaceId = spaceId,
      recordId = recordId,
      field = LocalVersionField,
      title = userLocalTitle(spaceId, current, local),
      versions = listOf(version(current, isCurrent = true), version(local, isCurrent = false)),
      canKeepBoth = spaceId == UserLocalSyncSpaces.CustomEvents,
    )
  }

  private fun buildUiState(
    account: AccountState,
    overview: SyncOverview,
    conflicts: List<UserSyncConflictItem>,
  ): UserLocalSyncUiState {
    val status = when (account) {
      AccountState.NoStore -> SyncStatus(
        state = SyncState.IDLE,
        pending = overview.pending,
        notice = "Pampa Store non installato",
        message = "Installa Pampa Store per sincronizzare in modo cifrato eventi personali, obiettivi, orario, compiti, colori e notifiche tra i tuoi dispositivi.",
      )
      is AccountState.StoreTooOld -> SyncStatus(
        state = SyncState.IDLE,
        pending = overview.pending,
        notice = "Aggiorna Pampa Store",
        message = "Aggiorna Pampa Store per attivare la sincronizzazione cifrata dei dati locali.",
      )
      AccountState.SignedOut -> SyncStatus(
        state = SyncState.IDLE,
        pending = overview.pending,
        notice = "Account Pampa non connesso",
        message = "Accedi con Pampa Store nella sezione Account per sincronizzare i dati personali tra i dispositivi.",
      )
      is AccountState.SignedIn -> {
        val base = overview.toSyncStatus(phrases = SyncPhrases(), label = UserLocalSyncSpaces::labelOf)
        when (val failure = overview.failure) {
          is SyncFailure.Rejected -> when (failure.code) {
            "not_allowed" -> SyncStatus(
              state = SyncState.IDLE,
              lastSuccessfulSyncEpochMillis = overview.lastSuccessMillis,
              pending = overview.pending,
              notice = "In attesa di sync.data su Pampa Store",
              message = "Il relay cifrato è pronto: si attiverà appena Pampa Store abiliterà il permesso sync.data per Classeviva Expressive. Le modifiche locali restano al sicuro qui.",
            )
            "seal" -> base.copy(
              message = failure.message ?: "Le modifiche aspettano la chiave cifrata dell'Account Pampa.",
            )
            "disconnected" -> base.copy(
              message = "L'app è scollegata dall'Account Pampa. Ricollegala da Pampa Store.",
            )
            else -> base
          }
          else -> base
        }
      }
    }
    return UserLocalSyncUiState(
      accountState = account,
      status = status,
      pendingCount = overview.pending,
      isSyncing = overview.syncing,
      lastSuccessMillis = overview.lastSuccessMillis,
      conflicts = conflicts,
      canSyncNow = account is AccountState.SignedIn && !overview.syncing,
    )
  }

  private suspend fun currentAccountState(): AccountState =
    appContext?.let { PampaAccount.state(it).value } ?: accountStateFlow.first()

  private suspend fun refreshLiveAccountState(): AccountState? =
    if (liveAccountRefresher != null) liveAccountRefresher.invoke() else currentAccountState()

  private sealed interface RecordIdKeyFetch {
    class Ready(val key: ByteArray, val authoritativelyConfirmed: Boolean) : RecordIdKeyFetch
    data class Unavailable(val authoritativelyConfirmed: Boolean) : RecordIdKeyFetch
    data object AccountChanged : RecordIdKeyFetch
  }

  private data class SpaceDeltaSnapshot(
    val deltaAlive: Map<String, SyncDocument>,
    val deltaRemoved: Map<String, SyncDocument>,
    val purgedKeys: Set<String>,
    val allAliveKeys: Set<String>,
    val nextAppliedStamps: Map<String, String>,
  )

  private data class PreparedMaterialization(
    val generation: Long,
    val abortEpoch: Long,
    val localWriteSeq: Long,
    val work: AccountWork,
    val studentId: String,
    val idKey: ByteArray?,
    val snapshot: Map<SyncSpaceId, SpaceDeltaSnapshot>,
    val hasChanges: Boolean,
  )

  private data class MaterializationOutcome(
    val generation: Long,
    val abortEpoch: Long,
    val studentId: String,
    val snapshot: Map<SyncSpaceId, SpaceDeltaSnapshot>,
    /** Non null se la materializzazione ha cambiato preferenze notifiche o sync periodico in DataStore. */
    val notificationPreferencesUpdate: NotificationPreferencesUpdate? = null,
  )

  private data class NotificationPreferencesUpdate(
    val preferences: NotificationPreferences,
    val periodicSyncEnabled: Boolean,
  )

  private sealed interface MaterializationAttempt {
    data class Committed(val outcome: MaterializationOutcome) : MaterializationAttempt
    data object AbortedByWipe : MaterializationAttempt
    data object RetryDueToLocalWrite : MaterializationAttempt
  }

  private companion object {
    const val MaxMaterializationAttempts = 3
    const val MetaPampaAccountId = "pampa_account_id"
    const val MetaRecordIdKey = "record_id_hmac_key_v1"
    const val MetaMaterializedIds = "app_materialized_ids"
    const val MetaAppliedStamps = "app_applied_stamps_v2"
  }
}

private const val SyncDbPrefix = "fluid_sync_user_local_"
private const val LegacySyncDbName = "fluid_sync_user_local.db"
private const val SyncDbPointerFileName = "fluid_sync_active_db"
private val ValidSyncDbNamePattern = Regex("^fluid_sync_user_local_[a-zA-Z0-9_-]{1,64}\\.db$")

/**
 * Mantiene un nome di file SQLite distinto per ogni generazione di journal, e ripulisce eventuali
 * file orfani di generazioni precedenti sia durante una rotazione sia al successivo avvio a freddo.
 */
private fun resolveOrRotateSyncDbName(app: Context, rotate: Boolean): String {
  val pointer = File(app.noBackupFilesDir, SyncDbPointerFileName)
  val current = if (!rotate && pointer.isFile) {
    runCatching { pointer.readText(Charsets.UTF_8).trim() }
      .getOrNull()
      ?.takeIf { ValidSyncDbNamePattern.matches(it) }
  } else {
    null
  }
  if (current != null) {
    cleanupStaleSyncDbFiles(app, keepName = current)
    return current
  }

  val nextName = "${SyncDbPrefix}${UUID.randomUUID().toString().replace("-", "")}.db"
  runCatching {
    app.noBackupFilesDir.mkdirs()
    val tmp = File(app.noBackupFilesDir, "$SyncDbPointerFileName.tmp")
    tmp.writeText(nextName, Charsets.UTF_8)
    if (!tmp.renameTo(pointer)) {
      pointer.writeText(nextName, Charsets.UTF_8)
      tmp.delete()
    }
  }
  cleanupStaleSyncDbFiles(app, keepName = nextName)
  return nextName
}

private fun cleanupStaleSyncDbFiles(app: Context, keepName: String) {
  val baseDir = app.noBackupFilesDir
  val files = baseDir.listFiles().orEmpty()
  for (file in files) {
    val name = file.name
    val isOldSyncDb = name == LegacySyncDbName ||
      name.startsWith("$LegacySyncDbName-") ||
      (name.startsWith(SyncDbPrefix) && !name.startsWith(keepName))
    if (isOldSyncDb) {
      runCatching { file.delete() }
    }
  }
}

private fun cancelPendingOneShotSyncWork(app: Context) {
  // Cancella SOLO il lavoro one-shot del vecchio journal; `FluidSyncWork.PeriodicName` resta di
  // competenza esclusiva di `syncPeriodicWorkPolicy` per evitare race sui cambi di Account Pampa.
  runCatching {
    WorkManager.getInstance(app).cancelUniqueWork(FluidSyncWork.UniqueName)
  }
}

/**
 * Legge lo stato LIVE direttamente dal `ContentProvider` di Pampa Store verificato per pacchetto
 * e firma M1/M9 via [StoreLocator], **senza** passare da `PampaAccount.refresh()` (evita sia il
 * fallback sulla cache locale sia la pubblicazione di `accountId` malformati in `PampaAccount.state`).
 *
 * Restituisce `null` (fail-closed) se lo Store non risponde, rifiuta o restituisce una risposta
 * assente/illeggibile (`CallResult.Failed`, `ok` presente e diverso dal booleano `true`, `signedIn`
 * mancante o non booleano, `accountId` mancante/vuoto/non stringa).
 */
internal suspend fun readAuthoritativePampaAccountState(app: Context): AccountState? = withContext(Dispatchers.IO) {
  val locator = StoreLocator(
    config = AccountClientConfig(),
    devBuild = StoreLocator.isDebuggable(app),
    probe = StoreLocator.systemProbe(app),
  )
  val host = locator.locate() ?: return@withContext AccountState.NoStore
  parseAuthoritativeStateCall(
    AccountTransport.system(app).call(host.authority, AccountProtocol.METHOD_STATE, JsonObject(emptyMap())),
  )
}

internal fun parseAuthoritativeStateCall(result: CallResult): AccountState? {
  return when (result) {
    is CallResult.Ok -> {
      val s = result.json
      val okElement = s["ok"]
      if (okElement != null) {
        val okBool = (okElement as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
        if (okBool != true) return null
      }
      val signedIn = (s["signedIn"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull ?: return null
      if (!signedIn) {
        AccountState.SignedOut
      } else {
        val accountId = (s["accountId"] as? JsonPrimitive)
          ?.takeIf { it.isString }
          ?.content
          ?.takeIf(String::isNotBlank)
          ?: return null
        val displayName = (s["displayName"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        val initials = (s["initials"] as? JsonPrimitive)?.takeIf { it.isString }?.content
          ?: PampaAccountClient.initialsOf(displayName)
        val recovery = (s["recovery"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull == true
        val recoverySession = (s["sessionKind"] as? JsonPrimitive)?.takeIf { it.isString }?.content == "recovery"
        AccountState.SignedIn(
          AccountProfile(
            id = accountId,
            displayName = displayName,
            initials = initials,
            recovery = recovery,
            recoverySession = recoverySession,
          ),
        )
      }
    }
    CallResult.Denied, CallResult.Missing, is CallResult.Failed -> null
  }
}

private fun wipeAndroidSyncStore(app: Context, store: SyncStore) {
  cancelPendingOneShotSyncWork(app)
  if (store is SqliteSyncStore) {
    runCatching { store.close() }
    val dbFile = store.file
    listOf(dbFile, File("${dbFile.path}-wal"), File("${dbFile.path}-shm"), File("${dbFile.path}-journal"))
      .forEach { file -> runCatching { if (file.exists()) file.delete() } }
  }
}
