package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideEntity
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventEntity
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionEntity
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalEntity
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.sync.FluidSync
import dev.antigravity.fluidengine.sync.SyncDocument
import dev.antigravity.fluidengine.sync.SyncDocumentCodec
import dev.antigravity.fluidengine.sync.SyncField
import dev.antigravity.fluidengine.sync.SyncHlc
import dev.antigravity.fluidengine.sync.SyncPushBatch
import dev.antigravity.fluidengine.sync.SyncRelay
import dev.antigravity.fluidengine.sync.SyncSealContext
import dev.antigravity.fluidengine.sync.SyncSealedPayload
import dev.antigravity.fluidengine.sync.SyncSealer
import dev.antigravity.fluidengine.sync.SyncSpaceId
import dev.antigravity.fluidengine.sync.SyncStore
import dev.antigravity.fluidengine.sync.SyncStoreTransaction
import dev.antigravity.fluidengine.sync.SyncStoredRecord
import dev.antigravity.fluidengine.sync.SyncValue
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/*
 * Il primo collegamento: i dati che il telefono aveva prima che il registro del sync li conoscesse (l'account appena
 * collegato, un nuovo accesso dopo un'uscita) si confrontano con quelli dell'account PRIMA di mandare o scrivere qualcosa.
 *
 * - Con una data vera vince la modifica piu' nuova, e viaggia con la sua data, non con quella del collegamento.
 * - Senza data, se i due valori sono diversi, vale quello dell'account e quello del telefono resta da parte finche' chi
 *   usa l'app non sceglie, nello stesso foglio degli altri conflitti.
 *
 * Qui c'e' la logica; quando gira e sotto quali lock lo decide [UserLocalSyncController].
 */

/** Lo stamp di un dato senza data: perde contro ogni scrittura vera, ma parte se sul relay non c'e' niente. */
internal const val UndatedMillis = 1L

/** Al posto del campo, in un conflitto fra la versione dell'account e quella di questo dispositivo messa da parte. */
internal const val LocalVersionField = "app_local_version"

/** Il relay dice l'ora al secondo, e la risposta viaggia: sotto questa differenza l'orologio del telefono e' giusto. */
private const val ClockToleranceMillis = 30_000L

/** Un dato gia' sul telefono, nella forma in cui viaggia. */
internal class LocalItem(
  private val prefix: String,
  private val idParts: List<String>,
  val fields: Map<String, SyncValue?>,
  val dateMillis: Long? = null,
  /** L'evento si riconosce anche dal suo id: una copia nata da «tieni tutte e due» ha un altro recordId. */
  val eventId: String? = null,
  /** Gli interruttori delle notifiche sono scelte indipendenti: si confrontano uno per uno. */
  val independentFields: Boolean = false,
) {
  fun recordId(idKey: ByteArray): String = syncRecordId(idKey, prefix, *idParts.toTypedArray())

  /** Lo stesso dato senza i campi [known], che il registro conosce gia'. Di chi e' resta sempre scritto. */
  fun without(known: Set<String>): LocalItem =
    LocalItem(prefix, idParts, fields.filterKeys { it !in known || it == FieldStudentId }, dateMillis, eventId, independentFields)
}

private fun String?.asText(): SyncValue? = this?.let(SyncValue::Text)

internal fun CustomEventEntity.toLocalItem(studentId: String, json: Json): LocalItem? {
  val event = runCatching { json.decodeFromString<CustomEvent>(payload) }.getOrNull() ?: return null
  return LocalItem(
    prefix = "ce",
    idParts = listOf(studentId, event.id),
    fields = mapOf(
      FieldStudentId to studentId.asText(),
      FieldEventId to event.id.asText(),
      FieldTitle to event.title.asText(),
      FieldDescription to SyncValue.LongText(event.description),
      FieldDate to event.date.asText(),
      FieldTime to event.time.asText(),
      FieldSubject to event.subject.asText(),
      FieldCategory to event.category.name.asText(),
      FieldCreatedAt to (event.createdAt ?: createdAt).asText(),
      FieldRemoved to SyncValue.Bool(false),
    ),
    eventId = event.id,
  )
}

internal fun SubjectGoalEntity.toLocalItem(): LocalItem = LocalItem(
  prefix = "sg",
  idParts = listOf(studentId, subject, periodCode.orEmpty()),
  fields = mapOf(
    FieldStudentId to studentId.asText(),
    FieldSubject to subject.asText(),
    FieldPeriodCode to periodCode.asText(),
    FieldTargetAverage to SyncValue.Real(targetAverage),
    FieldRemoved to SyncValue.Bool(false),
  ),
  dateMillis = updatedAtEpochMillis,
)

internal fun TimetableTemplate.toLocalItems(studentId: String, schoolYearId: String, json: Json): List<LocalItem> =
  manualOverrides.map { (fingerprint, slot) ->
    LocalItem(
      prefix = "to",
      idParts = listOf(studentId, schoolYearId, fingerprint),
      fields = mapOf(
        FieldStudentId to studentId.asText(),
        FieldSchoolYearId to schoolYearId.asText(),
        FieldFingerprint to fingerprint.asText(),
        FieldSlotJson to json.encodeToString(slot).asText(),
        FieldRemoved to SyncValue.Bool(false),
      ),
    )
  }

internal fun AppSettings.subjectColorItems(studentId: String): List<LocalItem> = subjectColors.map { (subjectKey, argb) ->
  LocalItem(
    prefix = "sc",
    idParts = listOf(studentId, subjectKey),
    fields = mapOf(
      FieldStudentId to studentId.asText(),
      FieldSubjectKey to subjectKey.asText(),
      FieldArgb to SyncValue.Integer(argb.toLong()),
      FieldRemoved to SyncValue.Bool(false),
    ),
  )
}

internal fun AgendaCategoryOverrideEntity.toLocalItem(): LocalItem = LocalItem(
  prefix = "ac",
  idParts = listOf(studentId, schoolYearId, agendaItemId),
  fields = mapOf(
    FieldStudentId to studentId.asText(),
    FieldSchoolYearId to schoolYearId.asText(),
    FieldAgendaItemId to agendaItemId.asText(),
    FieldCategory to category.asText(),
    FieldRemoved to SyncValue.Bool(false),
  ),
  dateMillis = updatedAtEpochMillis,
)

/** Solo la spunta locale, mai contenuti del registro. */
internal fun HomeworkCompletionEntity.toLocalItem(): LocalItem? =
  if (schoolYearId.isBlank() || homeworkId.isBlank()) null else LocalItem(
    prefix = "hc",
    idParts = listOf(studentId, schoolYearId, homeworkId),
    fields = mapOf(
      FieldStudentId to studentId.asText(),
      FieldSchoolYearId to schoolYearId.asText(),
      FieldHomeworkId to homeworkId.asText(),
      FieldDone to SyncValue.Bool(done),
      FieldRemoved to SyncValue.Bool(false),
    ),
    dateMillis = updatedAtEpochMillis,
  )

/**
 * Solo gli interruttori diversi dai valori di fabbrica: su un telefono appena installato sono tutti accesi senza che
 * nessuno li abbia scelti, e non possono contare come una scelta.
 */
internal fun AppSettings.notificationItem(studentId: String): LocalItem? {
  val chosen = NotificationPreferenceSyncField.nonDefault(notificationPreferences, periodicSyncEnabled)
  if (chosen.isEmpty()) return null
  return LocalItem(
    prefix = "np",
    idParts = listOf(studentId),
    fields = buildMap {
      put(FieldStudentId, studentId.asText())
      chosen.forEach { put(it.docField(), SyncValue.Bool(it.valueIn(notificationPreferences, periodicSyncEnabled))) }
      put(FieldRemoved, SyncValue.Bool(false))
    },
    independentFields = true,
  )
}

internal fun NotificationPreferenceSyncField.docField(): String = when (this) {
  NotificationPreferenceSyncField.ENABLED -> FieldNotifEnabled
  NotificationPreferenceSyncField.HOMEWORK -> FieldNotifHomework
  NotificationPreferenceSyncField.COMMUNICATIONS -> FieldNotifCommunications
  NotificationPreferenceSyncField.ABSENCES -> FieldNotifAbsences
  NotificationPreferenceSyncField.GRADES -> FieldNotifGrades
  NotificationPreferenceSyncField.AGENDA -> FieldNotifAgenda
  NotificationPreferenceSyncField.NOTES -> FieldNotifNotes
  NotificationPreferenceSyncField.TEST -> FieldNotifTest
  NotificationPreferenceSyncField.LIVE_TIMETABLE -> FieldNotifLiveTimetable
  NotificationPreferenceSyncField.PERIODIC_SYNC -> FieldPeriodicSyncEnabled
}

/**
 * Le date del telefono viste con l'ora del relay ([serverMillis], 0 se non la dice). Con l'orologio avanti di ore le date
 * salvate sono avanti di ore, ma l'orologio puo' anche essersi spostato dopo: valgono tutte e due le letture, tranne
 * quelle nel futuro.
 */
internal class LinkClock(private val serverMillis: Long, phoneMillis: Long) {
  private val offset = (serverMillis - phoneMillis).takeIf { serverMillis > 0 && abs(it) > ClockToleranceMillis } ?: 0L
  private val now = phoneMillis + offset

  /**
   * Le letture possibili di [millis], per prima quella con cui parte (l'orologio di adesso e' di solito lo stesso con cui il
   * dato e' stato scritto); nessuna se la data non c'e' o non regge.
   */
  fun datesOf(millis: Long?): List<Long> = listOfNotNull(millis?.plus(offset), millis)
    .filter { it > UndatedMillis && it <= now + ClockToleranceMillis }
    .map { minOf(it, now) }

  /** La data di un dato dell'account; `null` se era partito senza data o se sta nel futuro. */
  fun accountDateOf(document: SyncDocument): Long? = document.latestStamp.millis
    .takeIf { it > UndatedMillis && (serverMillis <= 0 || it <= now + ClockToleranceMillis) }
}

/**
 * Che cosa fare di un dato locale: i campi da mandare con la data [atMillis], e la versione da mettere da parte. Un dato
 * senza data si mette da parte anche quando parte: se prima che arrivi un altro dispositivo manda il suo, si chiede.
 */
internal class LocalDecision(
  val send: Map<String, SyncValue?> = emptyMap(),
  val atMillis: Long = UndatedMillis,
  val aside: SyncDocument? = null,
)

/** Confronta questo dato con [account], lo stesso elemento com'e' nell'account (`null` se non c'e'). */
internal fun LocalItem.decide(account: SyncDocument?, clock: LinkClock, node: String, json: Json): LocalDecision {
  // Una pietra tombale dell'engine e' definitiva (l'app non ne fa: cancella con [FieldRemoved]).
  if (account?.isDeleted == true) return LocalDecision()
  val dates = clock.datesOf(dateMillis)
  val at = dates.firstOrNull() ?: UndatedMillis
  // Un elemento nuovo parte anche coi campi vuoti: due telefoni con lo stesso evento non devono completarsi a vicenda.
  val missing = fields.filter { (name, value) -> account == null || (value != null && name !in account.fields) }
  val changed = fields.filter { (name, value) -> name !in missing && !sameForTheUser(name, value, account?.get(name), json) }

  fun aside(which: Map<String, SyncValue?>): SyncDocument {
    val stamp = SyncHlc(at, 0, node)
    val whole = if (independentFields) which + (FieldStudentId to fields[FieldStudentId]) else fields
    return SyncDocument(whole.mapValues { SyncField(it.value, stamp) })
  }

  val accountDate = account?.let(clock::accountDateOf)
  return when {
    changed.isEmpty() -> LocalDecision(missing, at, if (dates.isEmpty() && missing.isNotEmpty()) aside(missing) else null)
    dates.isNotEmpty() && accountDate != null && dates.all { it > accountDate } -> LocalDecision(fields, at)
    dates.isNotEmpty() && accountDate != null && dates.all { it <= accountDate } -> LocalDecision()
    independentFields -> LocalDecision(missing, at, aside(missing + changed))
    else -> LocalDecision(aside = aside(fields))
  }
}

/** Vero se [local] e [account] sono la stessa cosa per chi usa l'app. */
private fun sameForTheUser(field: String, local: SyncValue?, account: SyncValue?, json: Json): Boolean {
  if (local == account || field == FieldCreatedAt) return true
  if (field == FieldRemoved) return (local == SyncValue.Bool(true)) == (account == SyncValue.Bool(true))
  if (!local.isTextOrNull() || !account.isTextOrNull()) return false
  if (local.plainText() == account.plainText()) return true
  if (field != FieldSlotJson) return false
  // Quante lezioni si sono viste a quell'ora lo conta l'app da sola: non e' una correzione diversa.
  fun shown(value: SyncValue?) = value.plainText()
    .let { runCatching { json.decodeFromString<TemplateSlot>(it) }.getOrNull() }
    ?.copy(confidence = 0f, sampleCount = 0)
  val slot = shown(local)
  return slot != null && slot == shown(account)
}

private fun SyncValue?.isTextOrNull(): Boolean = this == null || this is SyncValue.Text || this is SyncValue.LongText

private fun SyncValue?.plainText(): String = when (this) {
  is SyncValue.Text -> text
  is SyncValue.LongText -> text
  else -> ""
}

/** I campi in cui [aside] e' ancora diverso da [current]: se non ce ne sono, non c'e' piu' niente da scegliere. */
internal fun disputedFields(aside: SyncDocument, current: SyncDocument, json: Json): Set<String> =
  aside.fields.filterNot { (name, field) -> sameForTheUser(name, field.value, current[name], json) }.keys

/**
 * Scrive nel registro [writes] con la data di ciascuno, dalla piu' vecchia: l'engine timbra sempre con l'orologio di
 * adesso, quindi lo fa un secondo motore sullo stesso registro, con un orologio tutto suo e senza rete. Il motore vero le
 * trova da mandare come le altre. Quando l'engine avra' una scrittura con la data, basta quella.
 */
internal suspend fun writeWithOwnDate(
  store: SyncStore,
  space: SyncSpaceId,
  node: String,
  dispatcher: CoroutineDispatcher,
  writes: Map<String, LocalDecision>,
) {
  var at = 0L
  val writer = FluidSync(OwnClockStore(store), NoNetwork, NoNetwork, node, wall = { at }, dispatcher = dispatcher)
  for ((recordId, decision) in writes.entries.filter { it.value.send.isNotEmpty() }.sortedBy { it.value.atMillis }) {
    at = decision.atMillis
    writer.space(space).edit(recordId) { decision.send.forEach { (name, value) -> set(name, value) } }
  }
}

/** Lo stesso registro senza lo spazio `""`, dove l'engine tiene l'orologio: quello vero non si legge e non torna indietro. */
private class OwnClockStore(private val delegate: SyncStore) : SyncStore {
  override fun <T> transaction(block: SyncStoreTransaction.() -> T): T = delegate.transaction {
    val real = this
    object : SyncStoreTransaction by real {
      override fun meta(space: String, key: String): ByteArray? = if (space.isEmpty()) null else real.meta(space, key)

      override fun putMeta(space: String, key: String, value: ByteArray?) {
        if (space.isNotEmpty()) real.putMeta(space, key, value)
      }
    }.block()
  }
}

private object NoNetwork : SyncRelay, SyncSealer {
  override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int) = error("solo scritture locali")
  override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch) = error("solo scritture locali")
  override suspend fun seal(context: SyncSealContext, plaintext: ByteArray) = error("solo scritture locali")
  override suspend fun open(context: SyncSealContext, payload: SyncSealedPayload) = error("solo scritture locali")
}

// --- I campi dei documenti ------------------------------------------------------------------------------------------

internal const val FieldStudentId = "student_id"
internal const val FieldEventId = "event_id"
internal const val FieldTitle = "title"
internal const val FieldDescription = "description"
internal const val FieldDate = "date"
internal const val FieldTime = "time"
internal const val FieldSubject = "subject"
internal const val FieldCategory = "category"
internal const val FieldCreatedAt = "created_at"
internal const val FieldPeriodCode = "period_code"
internal const val FieldTargetAverage = "target_average"
internal const val FieldSchoolYearId = "school_year_id"
internal const val FieldFingerprint = "fingerprint"
internal const val FieldSlotJson = "slot_json"
internal const val FieldSubjectKey = "subject_key"
internal const val FieldArgb = "argb"
internal const val FieldAgendaItemId = "agenda_item_id"
internal const val FieldHomeworkId = "homework_id"
internal const val FieldDone = "done"
internal const val FieldNotifEnabled = "notif_enabled"
internal const val FieldNotifHomework = "notif_homework"
internal const val FieldNotifCommunications = "notif_communications"
internal const val FieldNotifAbsences = "notif_absences"
internal const val FieldNotifGrades = "notif_grades"
internal const val FieldNotifAgenda = "notif_agenda"
internal const val FieldNotifNotes = "notif_notes"
internal const val FieldNotifTest = "notif_test"
internal const val FieldNotifLiveTimetable = "notif_live_timetable"
internal const val FieldPeriodicSyncEnabled = "periodic_sync_enabled"
internal const val FieldRemoved = "removed"

// --- Le versioni di questo dispositivo messe da parte, nel registro -------------------------------------------------

private const val MetaLocalVersions = "app_local_versions_v1"
private const val MetaFirstLink = "app_first_link_v1"

/** Vero se i dati di [studentId] in [space] sono gia' stati confrontati con l'account. */
internal fun SyncStoreTransaction.isLinked(space: SyncSpaceId, studentId: String): Boolean =
  meta(space.value, "${MetaFirstLink}_$studentId") != null

internal fun SyncStoreTransaction.markLinked(space: SyncSpaceId, studentId: String) =
  putMeta(space.value, "${MetaFirstLink}_$studentId", byteArrayOf(1))

internal fun SyncStoreTransaction.readLocalVersions(space: SyncSpaceId, studentId: String): Map<String, SyncDocument> {
  val raw = meta(space.value, "${MetaLocalVersions}_$studentId")?.decodeToString() ?: return emptyMap()
  return raw.lineSequence().mapNotNull { line ->
    val (recordId, encoded) = line.split('\t', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
    runCatching { recordId to SyncDocumentCodec.decode(PampaBase64.decode(encoded)) }.getOrNull()
  }.toMap()
}

internal fun SyncStoreTransaction.writeLocalVersions(
  space: SyncSpaceId,
  studentId: String,
  versions: Map<String, SyncDocument>,
) = putMeta(
  space.value,
  "${MetaLocalVersions}_$studentId",
  versions.takeIf { it.isNotEmpty() }?.entries
    ?.joinToString("\n") { (recordId, document) -> "$recordId\t${PampaBase64.encode(SyncDocumentCodec.encode(document))}" }
    ?.encodeToByteArray(),
)

/** Le versioni messe da parte che sono anche in coda: partono, ma nell'account non ci sono ancora. */
internal fun SyncStoreTransaction.unsentVersions(space: SyncSpaceId, studentId: String): Set<String> =
  readLocalVersions(space, studentId).keys.filterTo(HashSet()) { record(space.value, it)?.dirty == true }

/**
 * Le righe [account] stanno per essere unite a quelle in coda: un dato di qui senza data lascia il posto a quello
 * dell'account, arrivato prima. Hanno lo stesso stamp, e fra i due l'engine sceglierebbe dal nome del dispositivo. Quello
 * di qui e' gia' da parte, e la domanda si apre da sola.
 */
internal fun SyncStoreTransaction.giveWay(space: SyncSpaceId, account: Map<String, SyncDocument>) {
  for ((recordId, arriving) in account) {
    val record = record(space.value, recordId)?.takeIf { it.dirty && !it.local.isDeleted } ?: continue
    val fields = record.local.fields.mapValues { (name, field) ->
      arriving.fields[name]?.takeIf { field.stamp.millis <= UndatedMillis } ?: field
    }
    if (fields == record.local.fields) continue
    putRecord(space.value, SyncStoredRecord(recordId, SyncDocument(fields), record.base, record.baseVersion, dirty = true))
  }
}

// --- Come si leggono nel foglio della scelta ------------------------------------------------------------------------

private val ItalianDay = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALIAN)

/** Il nome dell'elemento: da [document] o, se li' manca, da [other] (una cancellazione puo' non averlo). */
internal fun userLocalTitle(space: SyncSpaceId, document: SyncDocument, other: SyncDocument): String {
  fun text(field: String) = (document.text(field) ?: other.text(field))?.takeIf(String::isNotBlank)
  return when (space) {
    UserLocalSyncSpaces.CustomEvents -> text(FieldTitle) ?: "Evento personale"
    UserLocalSyncSpaces.SubjectGoals -> "Obiettivo di ${text(FieldSubject)?.readable() ?: "una materia"}"
    UserLocalSyncSpaces.SubjectColors -> "Colore di ${
      text(FieldSubjectKey)?.let { SubjectKeys.familyLabel(it) ?: it.substringAfter(':').readable() } ?: "una materia"
    }"
    UserLocalSyncSpaces.AgendaCategoryOverrides -> "Categoria di una voce dell'agenda"
    UserLocalSyncSpaces.HomeworkCompletions -> "Compito svolto"
    else -> UserLocalSyncSpaces.labelOf(space)
  }
}

/** [document] in parole; degli interruttori delle notifiche solo quelli in discussione ([disputed]). */
internal fun userLocalText(space: SyncSpaceId, document: SyncDocument, disputed: Set<String>, json: Json): String {
  if (document.bool(FieldRemoved) == true) return when (space) {
    UserLocalSyncSpaces.SubjectColors -> "Colore predefinito"
    UserLocalSyncSpaces.TimetableOverrides -> "Nessuna correzione"
    else -> "Eliminato"
  }
  fun text(field: String) = document.text(field)?.takeIf(String::isNotBlank)
  val lines = when (space) {
    UserLocalSyncSpaces.CustomEvents -> listOfNotNull(
      text(FieldTitle),
      listOfNotNull(text(FieldDate)?.let(::italianDay), text(FieldTime)).joinToString(", ").ifEmpty { null },
      listOfNotNull(text(FieldSubject)?.readable(), text(FieldCategory)?.let(::categoryLabel)).joinToString(" · ").ifEmpty { null },
      text(FieldDescription),
    )
    UserLocalSyncSpaces.SubjectGoals ->
      listOfNotNull(document.real(FieldTargetAverage)?.let { "Media obiettivo ${it.toString().replace('.', ',')}" })
    UserLocalSyncSpaces.TimetableOverrides -> slotLines(document, json)
    UserLocalSyncSpaces.SubjectColors -> listOfNotNull(document.integer(FieldArgb)?.let { "#%06X".format(it and 0xFFFFFF) })
    UserLocalSyncSpaces.AgendaCategoryOverrides -> listOfNotNull(text(FieldCategory)?.let(::categoryLabel))
    UserLocalSyncSpaces.HomeworkCompletions ->
      listOfNotNull(document.bool(FieldDone)?.let { if (it) "Fatto" else "Da fare" })
    else -> NotificationPreferenceSyncField.entries.mapNotNull { field ->
      val value = document.bool(field.docField())?.takeIf { field.docField() in disputed } ?: return@mapNotNull null
      "${field.label()}: ${if (value) "sì" else "no"}"
    }
  }
  return lines.joinToString("\n").ifEmpty { "(vuoto)" }
}

private fun slotLines(document: SyncDocument, json: Json): List<String> {
  val slot = document.text(FieldSlotJson)
    ?.let { runCatching { json.decodeFromString<TemplateSlot>(it) }.getOrNull() } ?: return emptyList()
  val day = DayOfWeek.of(slot.dayOfWeek.coerceIn(1, 7)).getDisplayName(TextStyle.FULL, Locale.ITALIAN).readable()
  return listOfNotNull(
    "$day, ${slot.time}${slot.endTime?.let { " – $it" }.orEmpty()}",
    slot.subject.readable().ifEmpty { null },
    slot.room?.takeIf(String::isNotBlank)?.let { "Aula: $it" },
    slot.teacher?.takeIf(String::isNotBlank)?.let { "Docente: $it" },
  )
}

private fun String.readable(): String = trim().lowercase(Locale.ITALIAN).replaceFirstChar { it.titlecase(Locale.ITALIAN) }

private fun italianDay(iso: String): String = runCatching { LocalDate.parse(iso).format(ItalianDay) }.getOrDefault(iso)

private fun categoryLabel(raw: String): String = when (AgendaCategory.entries.firstOrNull { it.name == raw }) {
  AgendaCategory.LESSON -> "Lezione"
  AgendaCategory.HOMEWORK -> "Compito"
  AgendaCategory.ASSESSMENT -> "Verifica"
  AgendaCategory.EVENT -> "Evento"
  AgendaCategory.CUSTOM -> "Personalizzato"
  null -> raw
}

private fun NotificationPreferenceSyncField.label(): String = when (this) {
  NotificationPreferenceSyncField.ENABLED -> "Notifiche"
  NotificationPreferenceSyncField.HOMEWORK -> "Compiti"
  NotificationPreferenceSyncField.COMMUNICATIONS -> "Comunicazioni"
  NotificationPreferenceSyncField.ABSENCES -> "Assenze"
  NotificationPreferenceSyncField.GRADES -> "Voti"
  NotificationPreferenceSyncField.AGENDA -> "Verifiche & Agenda"
  NotificationPreferenceSyncField.NOTES -> "Annotazioni"
  NotificationPreferenceSyncField.TEST -> "Test"
  NotificationPreferenceSyncField.LIVE_TIMETABLE -> "Orario live"
  NotificationPreferenceSyncField.PERIODIC_SYNC -> "Sincronizzazione periodica"
}
