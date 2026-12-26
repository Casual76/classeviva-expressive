package dev.antigravity.classevivaexpressive.core.network.client

import dev.antigravity.classevivaexpressive.core.domain.util.parseDecimal

import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityStatus
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentAsset
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialAsset
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardAction
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.mergeServerSign
import dev.antigravity.classevivaexpressive.core.domain.model.mergeServerJoin
import dev.antigravity.classevivaexpressive.core.domain.model.markedGradeColor
import dev.antigravity.classevivaexpressive.core.domain.model.readableGradeLabel
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.Schoolbook
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolbookCourse
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.security.MessageDigest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

private val IsoDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
private const val PortalBaseUrl = "https://web.spaggiari.eu"

internal fun extractArray(payload: JsonObject, vararg keys: String): List<JsonElement> {
  keys.forEach { key ->
    when (val candidate = payload[key]) {
      is JsonArray -> return candidate
      is JsonObject -> {
        val nestedKeys = (keys.toList() + listOf("items", "events", "data")).distinct().toTypedArray()
        val nested = extractArray(candidate, *nestedKeys)
        if (nested.isNotEmpty()) return nested
      }
      else -> Unit
    }
  }
  return emptyList()
}

internal fun extractArray(payload: JsonElement, vararg keys: String): List<JsonElement> {
  return when (payload) {
    is JsonArray -> payload
    is JsonObject -> extractArray(payload, *keys)
    else -> emptyList()
  }
}

/** Se fra le chiavi attese ce n'e' una con un elenco, anche vuoto: e' cio' che distingue «niente» da «non si capisce». */
private fun hasExpectedArray(payload: JsonElement, vararg keys: String): Boolean = when (payload) {
  is JsonArray -> true
  is JsonObject -> keys.any { key ->
    when (val candidate = payload[key]) {
      is JsonArray -> true
      is JsonObject -> hasExpectedArray(candidate, *(keys.toList() + listOf("items", "events", "data")).distinct().toTypedArray())
      else -> false
    }
  }
  else -> false
}

/** Una risposta che dichiara un errore, anche se accanto porta un elenco vuoto. */
internal fun declaresError(payload: JsonElement): Boolean = payload is JsonObject && payload.any { (key, value) ->
  key.lowercase() in setOf("error", "errors", "exception") && when (value) {
    JsonNull -> false
    is JsonArray -> value.isNotEmpty()
    is JsonObject -> value.isNotEmpty()
    is JsonPrimitive -> value.content.isNotBlank() && value.content !in setOf("false", "0")
  }
}

/** Rifiuta un «200» che dichiara un errore o senza nessuna delle [keys], e ne lascia la forma, senza valori, nel log. */
internal fun requireExpectedArray(payload: JsonElement, vararg keys: String) {
  if (!declaresError(payload) && hasExpectedArray(payload, *keys)) return
  logCieDiag("payload ${keys.first()}: shape=${jsonShape(payload)}")
  throw ClassevivaUnrecognizedPayloadException()
}

/** [extractArray] per la risposta di una sezione intera, che non puo' sembrare vuota perche' non si capisce. */
internal fun extractExpectedArray(payload: JsonElement, vararg keys: String): List<JsonElement> {
  requireExpectedArray(payload, *keys)
  return extractArray(payload, *keys)
}

/**
 * Normalizes the different didactics payloads returned by Classeviva.
 * Older responses wrap teachers in the misspelled `didacticts` field, while
 * newer payloads may expose `didactics` or even a direct array. Folders and
 * contents are arrays in the official response and must not be coerced to
 * objects before parsing.
 */
internal fun normalizeMaterialsPayload(payload: JsonElement): List<MaterialItem> {
  val root = payload.obj()
  val teachers = when {
    payload is JsonArray -> payload.toList()
    root["folders"] is JsonArray || root["contents"] is JsonArray -> listOf(root)
    else -> extractArray(payload, "didacticts", "didactics", "teachers", "items", "data")
  }

  return teachers.flatMap { teacherElement ->
    val teacher = teacherElement.obj()
    val teacherId = teacher.string("teacherId", "idDocente", "teacherCode").orEmpty()
    val teacherName = sanitizeRegisterText(
      teacher.string("teacherName", "teacherFullName", "teacherLastName", "docente"),
    ) ?: "Docente"
    val folders = when {
      teacher["folders"] is JsonArray -> extractArray(teacher, "folders")
      teacher["contents"] is JsonArray -> listOf(teacher)
      else -> emptyList()
    }
    folders.flatMap { folderElement ->
      normalizeMaterialFolder(folderElement.obj(), teacherId, teacherName)
    }
  }.distinctBy { material ->
    listOf(material.teacherId, material.folderId, material.id).joinToString(":")
  }.sortedByDescending { it.sharedAt }
}

/** Combines regular documents and report cards instead of taking the first non-empty list. */
internal fun normalizeDocumentsPayload(payload: JsonElement): List<DocumentItem> {
  if (payload is JsonArray) return payload.map(::normalizeDocument)
  val root = payload.obj()
  val documents = extractArray(root, "documents").map { normalizeDocument(it, DocumentKind.DOCUMENT) }
  val reports = extractArray(root, "schoolReports").map { normalizeDocument(it, DocumentKind.SCHOOL_REPORT) }
  val combined = documents + reports
  if (combined.isNotEmpty()) {
    return combined.distinctBy { document -> "${document.kind}:${document.id}:${document.title}" }
  }

  val nested = root["data"] ?: root["items"] ?: root["result"]
  return nested?.let(::normalizeDocumentsPayload).orEmpty()
}

/** Accepts both course wrappers and the newer top-level `books` array. */
internal fun normalizeSchoolbooksPayload(payload: JsonElement): List<SchoolbookCourse> {
  if (payload is JsonArray) return normalizeSchoolbookEntries(payload, JsonObject(emptyMap()))
  val root = payload.obj()

  val courseContainer = root["schoolbooks"] ?: root["courses"]
  if (courseContainer != null) {
    if (courseContainer is JsonObject && courseContainer["books"] != null) {
      return normalizeSchoolbooksPayload(courseContainer)
    }
    val entries = extractArray(courseContainer, "schoolbooks", "courses", "items", "data")
    if (entries.isNotEmpty()) return normalizeSchoolbookEntries(entries, root)
  }

  val books = extractArray(root, "books")
  if (books.isNotEmpty()) return normalizeDirectSchoolbooks(books, root)

  val nested = root["data"] ?: root["items"] ?: root["result"]
  return nested?.let(::normalizeSchoolbooksPayload).orEmpty()
}

private fun normalizeSchoolbookEntries(
  entries: List<JsonElement>,
  parent: JsonObject,
): List<SchoolbookCourse> {
  return if (entries.any { entry -> entry.obj()["books"] != null }) {
    entries.map(::normalizeSchoolbookCourse)
  } else {
    normalizeDirectSchoolbooks(entries, parent)
  }
}

private fun normalizeDirectSchoolbooks(
  entries: List<JsonElement>,
  parent: JsonObject,
): List<SchoolbookCourse> {
  return entries.groupBy { entry ->
    val book = entry.obj()
    book.string("courseId", "courseCode", "subjectCode")
      ?: book.string("courseDesc", "subjectDesc", "subject")
      ?: parent.string("courseId", "courseDesc")
      ?: "books"
  }.map { (groupKey, groupEntries) ->
    val first = groupEntries.first().obj()
    val title = sanitizeRegisterText(
      first.string("courseDesc", "subjectDesc", "subject")
        ?: parent.string("courseDesc", "description", "subjectDesc"),
    ) ?: "Libri di testo"
    SchoolbookCourse(
      id = first.string("courseId", "courseCode", "subjectCode") ?: groupKey,
      title = title,
      books = groupEntries.map(::normalizeSchoolbook),
    )
  }
}

internal fun normalizeProfile(root: JsonObject, fallbackId: String): StudentProfile {
  val data = (root["card"] as? JsonObject) ?: root
  val school = listOf(
    data.string("schName"),
    data.string("schDedication"),
    data["scuola"].obj().string("desc"),
    data.string("school"),
  ).filterNotNull().joinToString(" ").replace(Regex("\\s+"), " ").trim()

  return StudentProfile(
    id = normalizeStudentId(data.string("usrId")) ?: normalizeStudentId(data.string("id")) ?: fallbackId,
    name = sanitizeRegisterText(data.string("firstName", "name")).orEmpty(),
    surname = sanitizeRegisterText(data.string("lastName", "surname")).orEmpty(),
    email = data.string("email").orEmpty(),
    schoolClass = sanitizeRegisterText(data.string("classDesc", "class"))
      ?: sanitizeRegisterText(data["classe"].obj().string("desc")).orEmpty(),
    section = sanitizeRegisterText(data["classe"].obj().string("sezione"))
      ?: sanitizeRegisterText(data.string("section")).orEmpty(),
    school = school,
    schoolYear = sanitizeRegisterText(data.string("anno", "schoolYear")) ?: schoolYearNow(),
  )
}

internal fun normalizeGrade(data: JsonElement): Grade {
  val obj = data.obj()
  val numeric = obj.double("decimalValue", "votoDecimale", "grade", "value")
  return Grade(
    id = obj.string("id", "evtId", "gradeId").orEmpty(),
    subject = sanitizeRegisterText(obj.string("subjectDesc", "subject"))
      ?: sanitizeRegisterText(obj["materia"].obj().string("desc")).orEmpty(),
    // Il voto come l'ha scritto il docente («8-»); il decimale serve ai conti, e da etichetta se manca quello.
    valueLabel = if (numeric == null) {
      // Senza numero, l'etichetta originale distingue due voti senza id. La virgola si mette in lettura.
      obj.string("displayValue", "grade", "value", "voto").orEmpty()
    } else {
      val display = (obj["displayValue"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
      readableGradeLabel(display?.takeIf { it.isNotBlank() } ?: trimZero(numeric))
    },
    numericValue = numeric,
    description = sanitizeRegisterText(obj.string("descrVoto", "description")),
    date = obj.string("evtDate", "dataRegistrazione", "date")?.let { raw ->
      runCatching { LocalDate.parse(normalizeDate(raw)).toString() }.getOrNull()
    }.orEmpty(),
    type = sanitizeRegisterText(
      obj.string("componentDesc", "type", "tipoVoto")
        ?: obj["tipo"].obj().string("desc").orEmpty().ifBlank { "Valutazione" },
    ).orEmpty(),
    weight = obj.double("weightFactor", "peso", "weight"),
    notes = sanitizeRegisterText(obj.string("notesForFamily", "note", "notes")),
    period = sanitizeRegisterText(obj.string("periodDesc", "periodLabel", "period")),
    periodCode = obj.string("periodCode", "periodCd", "periodId"),
    teacher = sanitizeRegisterText(obj.string("teacherName", "teacher")),
    color = markedGradeColor(obj.string("color"), canceled = obj.bool("canceled") == true, noAverage = obj.bool("noAverage") == true),
  )
}

internal fun normalizeLesson(data: JsonElement): Lesson {
  val obj = data.obj()
  val beginStr = obj.string("evtDatetimeBegin")
  val endStr = obj.string("evtDatetimeEnd")
  val durationMinutes = run {
    val fromDatetime = if (beginStr != null && endStr != null) {
      runCatching {
        val begin = OffsetDateTime.parse(beginStr)
        val end = OffsetDateTime.parse(endStr)
        val diff = java.time.Duration.between(begin, end).toMinutes().toInt()
        if (diff > 0) diff else null
      }.getOrNull()
    } else null
    fromDatetime ?: run {
      val raw = obj.int("duration", "durata", "evtDuration") ?: 60
      if (raw in 1..10) raw * 60 else raw
    }
  }
  val hourPosition = obj.int("evtHPos", "hPos", "hourPos", "lessonHour", "ora")
  val startTime = normalizeTime(obj.string("time", "startTime", "evtDatetimeBegin", "lessonHour", "ora"))
    ?: hourPosition?.let(::lessonHourPositionToTime)
    ?: ""
  val endTime = normalizeTime(endStr)
    ?: startTime.takeIf(String::isNotBlank)?.let { start ->
      runCatching { LocalTime.parse(start).plusMinutes(durationMinutes.toLong()).format(TimeFormatter) }.getOrNull()
    }
  val topic = sanitizeRegisterText(obj.string("argomento", "topic", "lessonArg"))
  return Lesson(
    id = obj.string("id", "lessonId", "evtId").orEmpty(),
    subject = resolveSubject(obj).orEmpty(),
    date = normalizeDate(obj.string("data", "date", "evtDate", "evtDatetimeBegin")),
    time = startTime,
    durationMinutes = durationMinutes,
    topic = topic,
    teacher = sanitizeRegisterText(obj.string("teacherName", "authorName", "teacher")),
    room = sanitizeRegisterText(obj.string("classroom", "room")),
    endTime = endTime,
    isSigned = resolveLessonSignedState(obj, topic),
  )
}

private fun resolveLessonSignedState(obj: JsonObject, topic: String?): Boolean {
  obj.bool("isSigned", "signed", "firmata", "firma", "hasSignature", "lessonSigned")?.let { return it }
  val eventCode = obj.string("evtCode", "eventCode", "code").orEmpty().uppercase()
  return eventCode.startsWith("LSF") || !topic.isNullOrBlank()
}

/**
 * Un compito, da qualunque delle due forme in cui il registro lo scrive.
 *
 * Le chiavi della sezione Compiti (`homeworkDesc`, `expiryDate`, `assignmentDate`, `teacherName`)
 * vengono prima: senza, la descrizione usciva vuota e il compito veniva scartato, e la scadenza
 * mancante diventava *oggi* — un compito per venerdi' mostrato come in scadenza stamattina.
 */
internal fun normalizeHomework(data: JsonElement): Homework {
  val obj = data.obj()
  return Homework(
    id = obj.string("id", "hwId", "evtId", "homeworkId").orEmpty(),
    subject = resolveSubject(obj).orEmpty(),
    description = sanitizeRegisterText(obj.string("homeworkDesc", "contenuto", "description", "notes", "title")).orEmpty(),
    // Senza scadenza resta vuota: e' chi unisce le fonti a scartarla, invece di metterla a oggi.
    dueDate = normalizeDateOrNull(
      obj.string("expiryDate", "dataConsegna", "dueDate", "date", "evtDate", "evtDatetimeEnd"),
    ).orEmpty(),
    createdAt = normalizeDateTimeOrNull(obj.string("evtInsDatetime", "mdtPubl", "crtDT", "insertDate")),
    notes = sanitizeRegisterText(obj.string("note", "notesForFamily", "notes")),
    attachments = normalizeAttachments(obj["allegati"] ?: obj["attachments"]) +
      normalizeAttachments(obj["teacherFiles"]) +
      normalizeHomeworkLinks(obj["teacherLinks"]),
    teacher = sanitizeRegisterText(obj.string("teacherName", "authorName", "docente")),
    assignedDate = normalizeDateOrNull(obj.string("assignmentDate", "assignedDate")),
    // Il registro tiene separati «svolto» e «segnato come fatto» dallo studente: qui basta uno dei due.
    done = obj.bool("homeworkDone", "done") == true || obj.bool("homeworkMarkedDone") == true,
  )
}

/**
 * La risposta di `w1/students/{id}/homeworks/index`, cioe' la sezione Compiti.
 *
 * Gli id prendono il prefisso `hw-`: sono gli `evtId` del registro, e nella stessa lista finiscono
 * anche compiti ricavati dall'agenda, i cui id vengono da un'altra numerazione.
 */
internal fun normalizeHomeworkIndex(payload: JsonElement): List<Homework> {
  return extractExpectedArray(payload, "items", "homeworks").map { element ->
    val homework = normalizeHomework(element)
    val rawId = homework.id.takeIf(String::isNotBlank)
      ?: stableFallbackId("raw", homework.dueDate, homework.subject, homework.description)
    homework.copy(id = "hw-$rawId", source = HomeworkSource.DEDICATED)
  }
}

/** I link che il docente allega a un compito: stringhe nude o oggetti con un titolo. */
private fun normalizeHomeworkLinks(data: JsonElement?): List<RemoteAttachment> {
  return data.array().mapNotNull { item ->
    val url: String?
    val name: String?
    when (item) {
      is JsonPrimitive -> {
        url = normalizeUrlCandidate(item.contentOrNull)
        name = url
      }
      is JsonObject -> {
        url = normalizeUrlCandidate(item.string("url", "link", "href", "linkUrl"))
        name = sanitizeRegisterText(item.string("title", "desc", "description", "name")) ?: url
      }
      else -> return@mapNotNull null
    }
    val safeUrl = url?.takeIf(::isSafeExternalMaterialUrl) ?: return@mapNotNull null
    RemoteAttachment(id = safeUrl, name = name ?: safeUrl, url = safeUrl, portalOnly = false)
  }
}

private fun JsonObject.scalar(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

internal fun JsonObject.reportsFailure(): Boolean =
  declaresError(this) || listOf("success", "ok", "result").any { bool(it) == false } ||
    listOf("status", "result").any {
      scalar(it)?.lowercase() in setOf("ko", "error", "errore", "failed", "failure", "false", "rejected")
    }

internal fun JsonObject.matchesStudent(student: String?): Boolean {
  if (student == null) return true
  return entries.none { (key, value) -> key.plainKey() in StudentKeys && value.numbers().any { it != student && normalizeStudentId(it) != student } }
}

private val StudentKeys = setOf("studentid", "idstudente", "studenteid", "alunnoid", "idalunno", "student", "studente", "alunno")
private val NoticeKeys = setOf("comunicazione", "circolare", "pubblicazione", "communication", "publication", "notice", "event", "item")
private fun String.plainKey() = lowercase().replace("_", "").replace("-", "")

/** I numeri e i codici studente dentro un valore, anche se e' un oggetto. */
private fun JsonElement.numbers(): List<String> = when (this) {
  is JsonObject -> values.flatMap { it.numbers() }
  is JsonArray -> flatMap { it.numbers() }
  is JsonPrimitive -> listOfNotNull(contentOrNull?.trim()?.takeIf { normalizeStudentId(it) != null })
}

/** Falso se qualcosa che ha il nome di un id non e' di questa circolare. L'«id» dentro la risposta ([reply]) puo' essere della risposta. */
private fun JsonObject.isAbout(notice: Communication, student: String?, reply: Boolean): Boolean = entries.all { (key, value) ->
  val name = key.plainKey()
  when {
    name in setOf("evtcode", "eventcode") -> scalar(key).let { it == null || it == notice.evtCode }
    name == "code" -> scalar(key).let { it == null || it.none(Char::isLetter) || it == notice.evtCode }
    name in StudentKeys || reply && name == "id" -> true
    name == "pubid" -> value.numbers().all { it == notice.pubId }
    name == "cntid" -> value.numbers().all { it == notice.id }
    name in NoticeKeys && value !is JsonPrimitive -> (if (value is JsonArray) value.toList() else listOf(value)).filterIsInstance<JsonObject>()
      .all { it.isAbout(notice, student, reply = false) && it.matchesStudent(student) }
    name.startsWith("id") || name.endsWith("id") || value is JsonPrimitive && name in NoticeKeys ->
      value.numbers().all { it == notice.id || it == notice.pubId || student != null && normalizeStudentId(it) == student }
    else -> true
  }
}

internal fun normalizeAbsence(data: JsonElement, student: String? = null): AbsenceRecord {
  val obj = data.obj()
  val evtCode = obj.string("evtCode", "code", "eventCode", "type").orEmpty().uppercase()
  val typeSource = listOfNotNull(
    obj.string("tipo", "eventType"),
    obj.string("title", "description", "evtText", "notes"),
    obj["tipo"].obj().string("desc"),
  ).joinToString(" ").lowercase()
  val type = when {
    // ABA0 assenza, ABR0 ritardo, ABR1 ritardo breve, ABU0 uscita; gli altri codici sono un ripiego.
    evtCode.startsWith("ABR") || evtCode == "RTD" -> AbsenceType.LATE
    evtCode.startsWith("ABU") || evtCode in setOf("UXC", "USC") -> AbsenceType.EXIT
    evtCode.startsWith("ABA") || evtCode == "AB0" -> AbsenceType.ABSENCE
    typeSource.contains("ritard") || typeSource.contains("late") || typeSource.contains("ingresso post") -> AbsenceType.LATE
    typeSource.contains("uscita") || typeSource.contains("exit") || typeSource.contains("permesso") -> AbsenceType.EXIT
    else -> AbsenceType.ABSENCE
  }
  val justifyUrl = findActionUrl(data, "justify", "giust", "justif")
  val detailUrl = (
    normalizeUrlCandidate(obj.string("detailUrl", "detailLink", "detailHref"))
      ?: findActionUrl(data, "detail", "event", "scheda", "notice")
    )
  val rawDate = normalizeDate(obj.string("evtDate", "data", "date"))
  val rawId = obj.string("id", "evtId", "absenceId")?.takeIf(String::isNotBlank)
    ?: "${rawDate}_${evtCode}_${obj.int("evtHPos", "hours", "ore") ?: 0}"
  val justified = obj.bool("isJustified", "giustificata", "justified")
  // Le altre chiavi servono soltanto a verificare la risposta, mai a scegliere la riga.
  fun codeType(code: String): AbsenceType? = when {
    code.startsWith("ABR") || code in setOf("RTD", "LATE", "RITARDO") -> AbsenceType.LATE
    code.startsWith("ABU") || code in setOf("UXC", "USC", "EXIT", "USCITA") -> AbsenceType.EXIT
    code.startsWith("ABA") || code in setOf("AB0", "ABSENCE", "ASSENZA") -> AbsenceType.ABSENCE
    else -> null
  }
  val types = listOf("evtCode", "code", "eventCode", "type", "tipo", "eventType")
    .mapNotNull { obj.scalar(it)?.uppercase()?.let(::codeType) }
  val dates = listOf("evtDate", "data", "date").mapNotNull(obj::scalar).map { runCatching { normalizeDate(it) }.getOrNull() }
  val ids = listOf("id", "evtId", "absenceId").mapNotNull(obj::scalar)
  val states = listOf("isJustified", "giustificata", "justified").filter { it in obj }
  val explicit = justified != null && states.all {
    obj.bool(it) == justified && obj.scalar(it)?.lowercase() in setOf("true", "1", "s", "si", "yes", "y", "false", "0", "no", "n")
  } && ids.distinct().singleOrNull() == rawId && dates.distinct().singleOrNull() == rawDate &&
    types.distinct().singleOrNull() == type && runCatching { LocalDate.parse(rawDate) }.isSuccess &&
    obj.matchesStudent(student) && !obj.reportsFailure()
  return AbsenceRecord(
    id = rawId,
    date = rawDate,
    type = type,
    hours = absenceHours(obj, type, evtCode),
    justified = justified ?: false,
    canJustify = justifyUrl != null,
    explicit = explicit,
    justificationDate = runCatching { normalizeDateOrNull(obj.string("dataGiustificazione", "justificationDate")) }.getOrNull(),
    justificationReason = sanitizeRegisterText(obj.string("justifReasonDesc", "motivoGiustificazione", "justificationReason")),
    justifyUrl = justifyUrl,
    detailUrl = detailUrl,
  )
}

/**
 * Le ore di una registrazione, con il significato che hanno per il suo tipo.
 *
 * Di un'assenza sono le ore perse: il registro le elenca in `hoursAbsence` (`[{hPos, subject}]`), e un elenco vuoto
 * e' un'assenza di tutto il giorno. Di un ritardo e di un'uscita e' l'ora di lezione, `evtHPos`: contarla come ore
 * perse darebbe un'altra cosa. Un ritardo breve (ABR1) non dice l'ora, perche' si entra comunque alla prima: vale
 * zero, non l'ora intera che si suppone per un ritardo senza ora.
 */
private fun absenceHours(obj: JsonObject, type: AbsenceType, evtCode: String): Int? {
  if (type == AbsenceType.ABSENCE) {
    // Un elemento vuoto o zero non dice un'ora: senza ore vale tutto il giorno, non una sola.
    val lost = obj["hoursAbsence"].array().mapNotNull { it.obj().int("hPos") ?: (it as? JsonPrimitive)?.intOrNull }.filter { it > 0 }
    return lost.distinct().size.takeIf { it > 0 }
      ?: obj.int("hoursAbsence", "ore", "hours", "hour")?.takeIf { it > 0 }
  }
  val lessonHour = obj.int("evtHPos", "ore", "hours", "hour")?.takeIf { it > 0 }
  return if (evtCode == "ABR1") lessonHour?.takeIf { it > 1 } ?: 0 else lessonHour
}

// Anche un link ripetuto fuori dall'elenco degli allegati resta un download.
private fun JsonElement.downloadUrls(): Set<String> = buildSet {
  fun visit(value: JsonElement, file: Boolean) {
    when (value) {
      is JsonArray -> value.forEach { visit(it, file) }
      is JsonObject -> value.forEach { (key, child) ->
        // Il contenitore può avere sia l'elenco dei file sia le azioni accanto.
        val name = key.lowercase()
        val action = name.startsWith("upload") || name.startsWith("reply") || name.startsWith("risposta")
        visit(child, (file && !action) || name in setOf("attachments", "allegati", "files", "replfile"))
      }
      is JsonPrimitive -> if (file) normalizeUrlCandidate(value.contentOrNull)?.let { add(it) }
    }
  }
  visit(this@downloadUrls, false)
}

internal fun normalizeCommunication(data: JsonElement): Communication {
  val obj = data.obj()
  val needsAck = obj.bool("needSign", "needsAck", "cntValidInSign", "cntValidSign") ?: false
  val needsReply = obj.bool("needReply", "needsReply", "cntValidInReply", "cntValidReply") ?: false
  val needsJoin = obj.bool("needJoin", "needsJoin", "cntValidInJoin", "cntValidJoin") ?: false
  val needsFile = obj.bool("needFile", "needsFile", "cntValidInFile", "cntValidFile") ?: false
  val noticeboardAttachments = normalizeNoticeboardAttachments(obj["attachments"] ?: obj["allegati"])
  val attachments = (
    noticeboardAttachments.map(::toRemoteAttachment) +
      normalizeAttachments(obj["attachments"] ?: obj["allegati"])
    ).distinctBy { "${it.id}:${it.url.orEmpty()}" }
  val downloads = data.downloadUrls()
  val actions = buildNoticeboardActions(
    needsAck = needsAck,
    needsReply = needsReply,
    needsJoin = needsJoin,
    needsFile = needsFile,
    acknowledgeUrl = findActionUrl(data, "sign", "ack", "presa", "visione", "confirm"),
    replyUrl = findActionUrl(data, "reply", "response", "risposta", skip = downloads),
    joinUrl = findActionUrl(data, "join", "ades", "particip"),
    fileUploadUrl = findActionUrl(data, "upload", "file", "attach", "alleg", skip = downloads),
  )
  return Communication(
    id = obj.string("cntId", "evento_id", "id", "commId", "pubId").orEmpty(),
    pubId = obj.string("pubId", "id", "commId", "evento_id").orEmpty(),
    evtCode = obj.string("evtCode", "code").orEmpty(),
    title = sanitizeRegisterText(obj.string("cntTitle", "title", "titolo", "evtTitle")) ?: "Comunicazione",
    contentPreview = preview(
      sanitizeRegisterText(obj.string("cntText", "itemText", "texto", "content", "description", "notes")).orEmpty(),
      "",
    ),
    sender = sanitizeRegisterText(obj.string("authorName", "mittente", "sender")) ?: "Scuola",
    date = normalizeDate(obj.string("evtDate", "data", "date", "pubDT")),
    read = obj.bool("read", "letto", "isRead", "readStatus", "cntStatus", "status") ?: false,
    attachments = attachments,
    category = sanitizeRegisterText(obj.string("cntCategory", "category")),
    needsAck = needsAck,
    needsReply = needsReply,
    needsJoin = needsJoin,
    needsFile = needsFile,
    actions = actions,
    noticeboardAttachments = noticeboardAttachments,
    capabilityState = communicationCapability(
      actions = actions,
      noticeboardAttachments = noticeboardAttachments,
      attachments = attachments,
    ),
  )
}

internal fun normalizeCommunicationDetail(root: JsonObject, base: Communication, student: String? = null): CommunicationDetail {
  val item = firstNoticeboardDetailObject(root)
  val reply = root["reply"].obj()
  val replyText = sanitizeRegisterText(reply.string("text", "replyText", "description") ?: (reply["replText"] as? JsonPrimitive)?.takeIf { it.isString }?.content)
  val texts = listOf("text", "replyText", "replText").mapNotNull { reply[it] }
  val registered = (texts.firstOrNull() as? JsonPrimitive)?.contentOrNull
  val replyChecked = texts.isNotEmpty() && (texts + listOfNotNull(reply["description"])).all {
    val text = (it as? JsonPrimitive)?.contentOrNull
    (it is JsonNull || it is JsonPrimitive && it.isString) && text.isNullOrBlank() == (replyText == null) &&
      (text.isNullOrBlank() || text.plainReply() == registered?.plainReply())
  } && (listOf(root, reply) + NoticeObjects.map { root[it].obj() }).all {
    !it.reportsFailure() && it.matchesStudent(student) && it.isAbout(base, student, reply = it === reply)
  }
  val downloads = root.downloadUrls() + base.attachments.mapNotNull { it.url } + base.noticeboardAttachments.mapNotNull { it.url }
  val portalDetailUrl = findActionUrl(root, "detail", "notice", "view", "href", "link", skip = downloads)
  val acknowledgeUrl = findActionUrl(root, "sign", "ack", "presa", "visione", "confirm")
  val replyUrl = findActionUrl(root, "reply", "response", "risposta", skip = downloads)
  val joinUrl = findActionUrl(root, "join", "ades", "particip")
  val fileUploadUrl = findActionUrl(root, "upload", "file", "attach", "alleg", skip = downloads)
  val detailText = noticeboardText(item) ?: noticeboardText(root)
  val needsAck = item.bool("needSign", "needsAck", "cntValidInSign", "cntValidSign") ?: base.needsAck
  val needsReply = base.needsReply || item.bool("needReply", "needsReply", "cntValidInReply", "cntValidReply") == true
  val needsJoin = item.bool("needJoin", "needsJoin", "cntValidInJoin", "cntValidJoin") ?: base.needsJoin
  val needsFile = base.needsFile || item.bool("needFile", "needsFile", "cntValidInFile", "cntValidFile") == true
  val actions = buildNoticeboardActions(
    needsAck = needsAck,
    needsReply = needsReply || replyUrl != null,
    needsJoin = needsJoin || joinUrl != null,
    needsFile = needsFile || fileUploadUrl != null,
    acknowledgeUrl = acknowledgeUrl,
    replyUrl = replyUrl,
    joinUrl = joinUrl,
    fileUploadUrl = fileUploadUrl,
  )
  val detailAttachments = normalizeNoticeboardAttachments(root["attachments"] ?: root["allegati"])
  val mergedAttachments = (detailAttachments.map(::toRemoteAttachment) + base.attachments)
    .distinctBy { "${it.id}:${it.url.orEmpty()}" }
  val mergedNoticeboardAttachments = detailAttachments.ifEmpty { base.noticeboardAttachments }
  val mergedActions = actions.ifEmpty { base.actions }
  val communication = base.copy(
    contentPreview = preview(
      detailText ?: base.contentPreview,
      base.contentPreview,
    ),
    attachments = mergedAttachments,
    joinReply = if (needsJoin) mergeJoinReply(reply, base.joinReply) else base.joinReply,
    signReply = if (needsAck) mergeSignReply(reply, base.signReply) else base.signReply,
    needsAck = needsAck,
    needsReply = needsReply,
    needsJoin = needsJoin,
    needsFile = needsFile,
    actions = mergedActions,
    noticeboardAttachments = mergedNoticeboardAttachments,
    capabilityState = communicationCapability(
      actions = mergedActions,
      noticeboardAttachments = mergedNoticeboardAttachments,
      attachments = mergedAttachments,
    ),
  )
  return CommunicationDetail(
    communication = communication,
    content = detailText ?: base.contentPreview,
    replyText = replyText,
    replyForComparison = registered,
    replyChecked = replyChecked,
    downloadUrls = downloads,
    portalDetailUrl = portalDetailUrl,
    acknowledgeUrl = acknowledgeUrl,
    replyUrl = replyUrl,
    joinUrl = joinUrl,
    fileUploadUrl = fileUploadUrl,
    actions = communication.actions,
    signatureChecked = reply.hasAnswerField("replSign"),
  )
}

// Lo stato di lettura ("read", "letto"…) non è una risposta alla firma o all'adesione.
internal fun JsonObject.hasAnswerField(key: String) =
  this[key] is JsonNull || (this[key] as? JsonPrimitive)?.booleanOrNull != null

/**
 * L'adesione salvata su ClasseViva, dal blocco `reply` della lettura dell'avviso.
 *
 * `replJoin` arriva sempre come booleano, anche sugli avvisi che non chiedono l'adesione (`false`):
 * `false` vuol dire «non ha aderito», che sia una risposta o nessuna risposta. Per questo solo `true`
 * e' una risposta certa; un «Non aderire» dato dall'app ([local] [NoticeboardReply.NO]) resta finche'
 * ClasseViva non dice `true`. Senza il blocco `reply` (lettura dal portale, cache) resta [local].
 */
internal fun mergeJoinReply(reply: JsonObject, local: NoticeboardReply?): NoticeboardReply? =
  if (reply.hasAnswerField("replJoin")) local.mergeServerJoin(reply.bool("replJoin")) else local

/**
 * La firma salvata su ClasseViva: `replSign` e' `true` (firmato), `false` (rifiutato) o `null` (nessuna
 * risposta). Con `null` resta un rifiuto dato dall'app ([local]), come per l'adesione.
 */
internal fun mergeSignReply(reply: JsonObject, local: NoticeboardReply?): NoticeboardReply? =
  if (reply.hasAnswerField("replSign")) local.mergeServerSign(reply.bool("replSign")) else local

/**
 * Se il blocco `reply` di ClasseViva porta la risposta appena mandata, scritta: `true` per il «si'»,
 * `false` per il «no» (come verifica il client web). Per l'adesione il `false` e' anche il valore di
 * serie di ClasseViva, quindi un «no» ignorato non si distingue da uno registrato: e' il limite del
 * protocollo, non dell'app. Per la firma `null` e' «nessuna risposta».
 */
internal fun noticeboardReplyRegistered(reply: JsonObject?, join: Boolean?, sign: Boolean?): Boolean {
  if (reply == null) return false
  // Il «no» all'adesione vuole il `false` scritto: un blocco vuoto o senza `replJoin` non prova niente.
  if (join != null) return reply.hasAnswerField("replJoin") && reply.bool("replJoin") == join
  if (sign != null) return reply.hasAnswerField("replSign") && reply.bool("replSign") == sign
  return false
}

private val NoticeObjects = listOf("item", "event", "communication", "notice", "content")

private fun firstNoticeboardDetailObject(root: JsonObject): JsonObject {
  return NoticeObjects
    .firstNotNullOfOrNull { key -> root[key].obj().takeIf { it.isNotEmpty() } }
    ?: root
}

private fun noticeboardText(obj: JsonObject): String? {
  return sanitizeRegisterText(
    obj.string(
      "cntText",
      "cntTxt",
      "cntHtml",
      "cntBody",
      "itemText",
      "evtText",
      "eventText",
      "text",
      "content",
      "description",
      "notes",
    ),
  )
}

internal fun normalizeAgendaItem(data: JsonElement): AgendaItem {
  val obj = data.obj()
  val rawTitle = obj.string("title", "evtTitle", "notes", "description", "content")
    ?: obj.string("subjectDesc", "subject")
    ?: obj["materia"].obj().string("desc")
    ?: "Evento"
  val title = sanitizeRegisterText(rawTitle) ?: "Evento"
  val subject = resolveSubject(obj)
  val typeSource = listOfNotNull(
    obj.string("type", "eventTypeDesc", "evtCode", "eventCode"),
    obj.string("category", "cntCategory"),
    title,
  ).joinToString(" ").lowercase()
  val eventCode = obj.string("evtCode", "eventCode").orEmpty().uppercase()
  val textSource = listOfNotNull(
    obj.string("notes", "description", "content", "title", "evtTitle"),
    obj.string("authorName", "teacherName", "teacher"),
  ).joinToString(" ").lowercase()
  val category = when {
    eventCode == "AGHW" || typeSource.contains("compit") || typeSource.contains("homework") -> AgendaCategory.HOMEWORK
    typeSource.contains("verific") || typeSource.contains("test") || typeSource.contains("interrog") -> AgendaCategory.ASSESSMENT
    eventCode == "AGNT" && looksLikeAgendaHomework(textSource) -> AgendaCategory.HOMEWORK
    typeSource.contains("lezion") || typeSource.contains("lesson") -> AgendaCategory.LESSON
    else -> AgendaCategory.EVENT
  }
  val detail = sanitizeRegisterText(obj.string("description", "notes", "content"))
    ?.takeUnless { it.equals(title, ignoreCase = true) }
  val date = normalizeDate(obj.string("date", "evtDate", "data", "evtDatetimeBegin"))
  val time = normalizeTime(obj.string("time", "startTime", "lessonHour", "ora", "evtDatetimeBegin"))
  return AgendaItem(
    id = obj.string("id", "evtId").orEmpty(),
    title = title,
    subtitle = subject.orEmpty(),
    date = date,
    time = time,
    detail = detail,
    subject = subject,
    teacher = sanitizeRegisterText(obj.string("teacherName", "authorName", "teacher")),
    category = category,
    sharePayload = listOf(title, subject, date, time, detail).filterNotNull().joinToString(" - "),
    createdAt = normalizeDateTimeOrNull(obj.string("evtInsDatetime", "mdtPubl", "crtDT", "insertDate")),
  )
}

private fun looksLikeAgendaHomework(text: String): Boolean {
  if (text.isBlank()) return false
  val assessmentMarkers = listOf(
    "verifica",
    "interrog",
    "test",
    "prova scritta",
    "orale",
    "assemblea",
    "uscita",
    "entrata",
    "recupero",
  )
  if (assessmentMarkers.any { text.contains(it) }) return false

  val homeworkMarkers = listOf(
    "studiare",
    "study",
    "svolgere",
    "eserciz",
    "portare",
    "bring",
    "leggere",
    "read ",
    "copy",
    "ripassare",
    "pag.",
    "pag ",
    "pagina",
    "page ",
    "pp.",
    "classroom",
    "notebook",
    "quaderno",
  )
  return homeworkMarkers.any { text.contains(it) }
}

internal fun normalizeNote(data: JsonObject, categoryCode: String): Note {
  val content = sanitizeRegisterText(data.string("evtText", "content", "description")).orEmpty()
  val label = when (categoryCode) {
    "NTTE" -> "Annotazione del docente"
    "NTCL" -> "Nota disciplinare"
    "NTWN" -> "Richiamo"
    "NTST" -> "Sanzione disciplinare"
    else -> "Nota"
  }
  return Note(
    id = data.string("evtId", "id").orEmpty(),
    categoryCode = categoryCode,
    categoryLabel = label,
    title = preview(content, label),
    contentPreview = preview(content, "Nessun dettaglio disponibile"),
    date = normalizeDate(data.string("evtDate", "date")),
    author = sanitizeRegisterText(data.string("authorName", "author")) ?: "Docente",
    read = data.bool("readStatus", "read") ?: false,
    severity = when (categoryCode) {
      "NTST" -> "high"
      "NTCL", "NTWN" -> "warning"
      // NTTE sono avvisi alla classe («oggi si esce alle 11.50»): si leggono, non preoccupano.
      else -> "info"
    },
  )
}

internal fun normalizeMaterialFolder(folder: JsonObject, teacherId: String, teacherName: String): List<MaterialItem> {
  val folderId = folder.string("folderId", "id").orEmpty()
  val folderName = sanitizeRegisterText(folder.string("folderName", "title", "name")) ?: "Materiali"
  return extractArray(folder, "contents", "items").map { contentElement ->
    val content = contentElement.obj()
    val objectType = content.string("objectType", "type").orEmpty().trim().lowercase()
    val sourceUrl = normalizeUrlCandidate(content.string("url", "link", "href", "path"))
    val isExternalLink = objectType == "link" && isSafeExternalMaterialUrl(sourceUrl)
    val title = sanitizeRegisterText(content.string("contentName", "title", "name")) ?: "Materiale"
    val objectId = content.string("objectId", "oid").orEmpty()
    val sharedAt = normalizeDate(content.string("shareDT", "sharedAt", "lastShareDT"))
    val materialId = content.string("id", "contentId", "itemId")
      ?.takeIf(String::isNotBlank)
      ?: stableFallbackId(
        "material",
        teacherId,
        folderId,
        objectId,
        title,
        sharedAt,
        sourceUrl.orEmpty(),
      )
    val attachments = buildList {
      addAll(
        normalizeAttachments(
          content["attachments"] ?: content["allegati"],
          allowExternalWebUrls = objectType == "link",
        ),
      )
      if (!sourceUrl.isNullOrBlank()) {
        add(
          RemoteAttachment(
            id = materialId,
            name = title,
            url = sourceUrl.takeIf { isOfficialRestUrl(it) || isExternalLink },
            mimeType = content.string("mimeType", "contentType"),
            portalOnly = !isOfficialRestUrl(sourceUrl) && !isExternalLink,
          ),
        )
      }
    }.distinctBy { "${it.id}:${it.url.orEmpty()}" }
    val capability = when {
      isExternalLink || attachments.any { attachment -> isSafeExternalMaterialUrl(attachment.url) } ->
        CapabilityState(
          status = CapabilityStatus.EXTERNAL_ONLY,
          label = "Apri link",
          detail = "Il materiale è disponibile come link web esterno sicuro.",
        )
      !sourceUrl.isNullOrBlank() && !isOfficialRestUrl(sourceUrl) ->
        CapabilityState(
          status = CapabilityStatus.UNAVAILABLE,
          label = "Endpoint non ufficiale",
          detail = "Questa risorsa richiede ancora un URL non REST e viene esclusa dal flusso nativo.",
        )
      attachments.any { !it.portalOnly } ->
        CapabilityState(
          status = CapabilityStatus.AVAILABLE,
          label = "Contenuto disponibile",
          detail = "Il materiale contiene file o link recuperabili.",
        )
      else ->
        CapabilityState(
          status = CapabilityStatus.AVAILABLE,
          label = "Contenuto disponibile",
          detail = "Il materiale può essere aperto con il dettaglio nativo.",
        )
    }
    MaterialItem(
      id = materialId,
      teacherId = teacherId,
      teacherName = teacherName,
      folderId = folderId,
      folderName = folderName,
      title = title,
      objectId = objectId,
      objectType = objectType,
      sharedAt = sharedAt,
      capabilityState = capability,
      attachments = attachments,
    )
  }.sortedByDescending { it.sharedAt }
}

internal fun normalizeMaterialAsset(
  item: MaterialItem,
  mimeType: String?,
  base64Content: String?,
  textPreview: String?,
  sourceUrl: String?,
): MaterialAsset {
  val effectiveSourceUrl = sourceUrl ?: item.attachments.firstOrNull { !it.url.isNullOrBlank() }?.url
  val externalLinkUrl = effectiveSourceUrl?.takeIf {
    item.objectType.equals("link", ignoreCase = true) && isSafeExternalMaterialUrl(it)
  }
  val capability = when {
    !base64Content.isNullOrBlank() || !textPreview.isNullOrBlank() -> CapabilityState(
      status = CapabilityStatus.AVAILABLE,
      label = when {
        mimeType == "text/html" -> "Anteprima web"
        mimeType?.startsWith("text/") == true -> "Anteprima testuale"
        mimeType?.startsWith("image/") == true -> "Anteprima immagine"
        else -> "File pronto"
      },
      detail = "Il contenuto è disponibile per anteprima o apertura locale.",
    )
    !externalLinkUrl.isNullOrBlank() -> CapabilityState(
      status = CapabilityStatus.EXTERNAL_ONLY,
      label = "Apri link",
      detail = "Il materiale è disponibile come link web esterno sicuro.",
    )
    !effectiveSourceUrl.isNullOrBlank() && isOfficialRestUrl(effectiveSourceUrl) -> CapabilityState(
      status = CapabilityStatus.EXTERNAL_ONLY,
      label = "Download disponibile",
      detail = "Il materiale è disponibile tramite endpoint REST ufficiale.",
    )
    !effectiveSourceUrl.isNullOrBlank() -> CapabilityState(
      status = CapabilityStatus.UNAVAILABLE,
      label = "Endpoint non ufficiale",
      detail = "La preview via endpoint non ufficiale non viene usata nel flusso nativo.",
    )
    else -> CapabilityState(
      status = CapabilityStatus.UNAVAILABLE,
      label = "Preview non disponibile",
      detail = "L'API ufficiale non ha restituito un contenuto apribile.",
    )
  }
  return MaterialAsset(
    id = item.id,
    title = item.title,
    objectType = item.objectType,
    fileName = item.title,
    mimeType = mimeType,
    base64Content = base64Content,
    textPreview = textPreview,
    externalUrl = effectiveSourceUrl
      ?.takeIf { candidate ->
        isOfficialRestUrl(candidate) ||
          (item.objectType.equals("link", ignoreCase = true) && isSafeExternalMaterialUrl(candidate))
      }
      ?.takeIf { base64Content.isNullOrBlank() && textPreview.isNullOrBlank() },
    sourceUrl = effectiveSourceUrl,
    capabilityState = capability,
  )
}

fun normalizeDocumentAsset(
  item: DocumentItem,
  fileName: String?,
  mimeType: String?,
  base64Content: String?,
  textPreview: String?,
  sourceUrl: String?,
): DocumentAsset {
  return DocumentAsset(
    id = item.id,
    title = item.title,
    fileName = fileName ?: item.title,
    mimeType = mimeType,
    base64Content = base64Content,
    textPreview = textPreview,
    sourceUrl = sourceUrl,
    capabilityState = when {
      mimeType?.startsWith("image/") == true ->
        CapabilityState(CapabilityStatus.AVAILABLE, "Anteprima immagine", "Apri, visualizza o esporta direttamente.")
      mimeType == "text/html" ->
        CapabilityState(CapabilityStatus.AVAILABLE, "Anteprima web", "Il contenuto può essere letto nel viewer autenticato.")
      mimeType?.startsWith("text/") == true ->
        CapabilityState(CapabilityStatus.AVAILABLE, "Anteprima testuale", "Il contenuto testuale è disponibile in app.")
      mimeType == "application/pdf" ->
        CapabilityState(CapabilityStatus.EXTERNAL_ONLY, "PDF pronto", "Apribile tramite app esterna o download locale.")
      else ->
        CapabilityState(CapabilityStatus.EXTERNAL_ONLY, "File pronto", "Usa apertura file o download locale.")
    },
  )
}

internal fun normalizeDocument(data: JsonElement): DocumentItem =
  normalizeDocument(data, DocumentKind.DOCUMENT)

private fun normalizeDocument(data: JsonElement, kind: DocumentKind): DocumentItem {
  val obj = data.obj()
  val remoteHash = obj.string("hash", "documentHash", "docHash", "fileHash")
  val rawViewUrl = normalizeUrlCandidate(obj.string("viewLink", "viewUrl", "readUrl", "url"))
  val rawConfirmUrl = normalizeUrlCandidate(
    obj.string("confirmLink", "confirmUrl", "confirmHref", "checkUrl"),
  )
  val restReadUrl = rawViewUrl.takeIf(::isOfficialRestUrl)
  val portalViewUrl = rawViewUrl.takeIf(::isClassevivaPortalUrl)
  val portalConfirmUrl = rawConfirmUrl.takeIf(::isClassevivaPortalUrl)
  return DocumentItem(
    id = obj.string("id", "documentId", "docId", "reportId").orEmpty().ifBlank {
      remoteHash ?: obj.string("desc", "description", "title").orEmpty()
    },
    title = sanitizeRegisterText(obj.string("desc", "description", "title", "name")) ?: "Documento",
    kind = kind,
    remoteHash = remoteHash,
    restReadUrl = restReadUrl,
    portalViewUrl = portalViewUrl,
    portalConfirmUrl = portalConfirmUrl,
    detail = when {
      restReadUrl != null || remoteHash != null -> "Documento disponibile tramite endpoint REST ufficiale."
      portalViewUrl != null -> "Documento disponibile tramite sessione portale autenticata."
      portalConfirmUrl != null -> "Documento verificabile tramite sessione portale autenticata."
      else -> "Nessun link REST diretto esposto nella lista documenti."
    },
    viewUrl = restReadUrl,
    confirmUrl = rawConfirmUrl,
    capabilityState = when {
      restReadUrl != null || remoteHash != null || portalViewUrl != null || rawConfirmUrl != null -> CapabilityState(
        CapabilityStatus.AVAILABLE,
        "Apri documento",
        if (portalViewUrl != null || portalConfirmUrl != null) {
          "Apertura gestita tramite sessione portale autenticata."
        } else {
          "Apertura e download gestiti dal client nativo."
        },
      )
      else -> CapabilityState(
        CapabilityStatus.UNAVAILABLE,
        "Documento non disponibile",
        "Il link diretto non è disponibile.",
      )
    },
  )
}

internal fun normalizeSchoolbookCourse(data: JsonElement): SchoolbookCourse {
  val obj = data.obj()
  val books = extractArray(obj, "books", "items").map(::normalizeSchoolbook)
  val title = sanitizeRegisterText(obj.string("courseDesc", "description")) ?: "Corso"
  return SchoolbookCourse(
    id = obj.string("courseId", "id")?.takeIf(String::isNotBlank)
      ?: stableFallbackId("course", title, books.joinToString("|") { it.id }),
    title = title,
    books = books,
  )
}

private fun normalizeSchoolbook(data: JsonElement): Schoolbook {
  val book = data.obj()
  val isbn = book.string("isbnCode", "isbn", "isbn13").orEmpty()
  val title = sanitizeRegisterText(book.string("title", "bookTitle")) ?: "Libro"
  val author = sanitizeRegisterText(book.string("author", "authors"))
  val publisher = sanitizeRegisterText(book.string("publisher", "publisherName"))
  val subject = sanitizeRegisterText(book.string("subjectDesc", "subject", "courseDesc")) ?: "Materia"
  return Schoolbook(
    id = book.string("bookId", "id")?.takeIf(String::isNotBlank)
      ?: isbn.takeIf(String::isNotBlank)
      ?: stableFallbackId("book", title, author.orEmpty(), publisher.orEmpty(), subject),
    isbn = isbn,
    title = title,
    subtitle = sanitizeRegisterText(book.string("subheading", "subtitle")),
    volume = sanitizeRegisterText(book.string("volume", "volumeDesc")),
    author = author,
    publisher = publisher,
    subject = subject,
    price = book.double("price", "coverPrice"),
    coverUrl = normalizeUrlCandidate(book.string("coverUrl", "cover", "coverImageUrl", "imageUrl")),
    toBuy = book.bool("toBuy", "buy", "purchaseRequired") ?: false,
    alreadyOwned = book.bool("alreadyOwned", "owned") ?: false,
    alreadyInUse = book.bool("alreadyInUse", "inUse") ?: false,
    recommended = book.bool("recommended", "isRecommended") ?: false,
    recommendedFor = sanitizeRegisterText(book.string("recommendedFor", "recommendation")),
    newAdoption = book.bool("newAdoption", "isNewAdoption") ?: false,
  )
}

internal fun normalizePeriod(data: JsonElement): Period {
  val obj = data.obj()
  return Period(
    code = obj.string("periodCode", "code").orEmpty(),
    order = obj.int("periodPos", "order") ?: 0,
    description = sanitizeRegisterText(obj.string("periodDesc", "description")) ?: "Periodo",
    label = sanitizeRegisterText(obj.string("periodLabel", "label", "periodDesc")) ?: "Periodo",
    isFinal = obj.bool("isFinal") ?: false,
    startDate = normalizeDate(obj.string("dateStart", "startDate")),
    endDate = normalizeDate(obj.string("dateEnd", "endDate")),
  )
}

internal fun normalizeSubject(data: JsonElement): Subject {
  val obj = data.obj()
  // `teachers` arriva come array: passarlo da `.obj()` lo trasformava in un oggetto vuoto e la
  // lista dei docenti usciva sempre vuota. La chiave si cerca nell'oggetto della materia.
  val teachers = extractArray(obj, "teachers").mapNotNull { teacher ->
    sanitizeRegisterText(teacher.obj().string("teacherName", "name"))
  }
  return Subject(
    id = obj.string("id", "subjectId").orEmpty(),
    description = sanitizeRegisterText(obj.string("description", "subjectDesc")) ?: "Materia",
    order = obj.int("order", "ord") ?: 0,
    teachers = teachers,
  )
}

internal fun normalizeAttachments(
  data: JsonElement?,
  allowExternalWebUrls: Boolean = false,
): List<RemoteAttachment> {
  val items = when (data) {
    is JsonArray -> data
    is JsonObject -> extractArray(data, "attachments", "allegati", "files", "items")
    else -> emptyList()
  }
  return items.mapNotNull { item ->
    when (item) {
      is JsonPrimitive -> item.contentOrNull?.takeIf { it.isNotBlank() }?.let {
        RemoteAttachment(id = it, name = it, portalOnly = true)
      }
      is JsonObject -> {
        val name = sanitizeRegisterText(item.string("name", "fileName", "attachName", "title", "desc"))
          ?: return@mapNotNull null
        val url = normalizeUrlCandidate(item.string("url", "link", "href", "path"))
          ?: findActionUrl(item, "download", "attach", "alleg", "file")
        RemoteAttachment(
          id = item.string("id", "attachId", "uuid") ?: name,
          name = name,
          url = url?.takeIf { candidate ->
            isOfficialRestUrl(candidate) ||
              (allowExternalWebUrls && isSafeExternalMaterialUrl(candidate))
          },
          mimeType = item.string("mimeType", "contentType"),
          portalOnly = item.bool("portalOnly")
            ?: (!isOfficialRestUrl(url) && !(allowExternalWebUrls && isSafeExternalMaterialUrl(url))),
        )
      }
      else -> null
    }
  }
}

internal fun JsonObject.string(vararg keys: String): String? {
  keys.forEach { key ->
    val primitive = (if (isStrictSchoolRead()) strictTextPrimitive(this[key]) else this[key] as? JsonPrimitive) ?: return@forEach
    val candidate = primitive.contentOrNull?.trim()
    if (!candidate.isNullOrBlank()) return candidate
  }
  return null
}

internal fun JsonObject.double(vararg keys: String): Double? {
  keys.forEach { key ->
    val primitive = (if (isStrictSchoolRead()) strictTextPrimitive(this[key]) else this[key] as? JsonPrimitive) ?: return@forEach
    primitive.doubleOrNull?.let { return it }
    primitive.contentOrNull?.parseDecimal()?.let { return it }
  }
  return null
}

internal fun JsonObject.int(vararg keys: String): Int? {
  keys.forEach { key ->
    val primitive = this[key] as? JsonPrimitive ?: return@forEach
    primitive.intOrNull?.let { return it }
    primitive.contentOrNull?.toIntOrNull()?.let { return it }
  }
  return null
}

internal fun JsonObject.bool(vararg keys: String): Boolean? {
  keys.forEach { key ->
    val primitive = this[key] as? JsonPrimitive ?: return@forEach
    primitive.booleanOrNull?.let { return it }
    val normalized = primitive.contentOrNull
      ?.lowercase()
      ?.replace(Regex("\\s+"), "")
      ?.replace("-", "")
      ?.replace("_", "")
    when (normalized) {
      "1", "true", "yes", "y", "s", "si", "read", "letto", "letta", "done" -> return true
      "0", "false", "no", "n", "unread", "nonletto", "nonletta", "daleggere" -> return false
    }
  }
  return null
}

internal fun JsonElement?.obj(): JsonObject = this as? JsonObject ?: JsonObject(emptyMap())

internal fun JsonElement?.array(): List<JsonElement> = this as? JsonArray ?: emptyList()

private fun normalizeNoticeboardAttachments(data: JsonElement?): List<NoticeboardAttachment> {
  val items = when (data) {
    is JsonArray -> data
    is JsonObject -> extractArray(data, "attachments", "allegati", "files", "items")
    else -> emptyList()
  }
  return items.mapNotNull { element ->
    when (element) {
      is JsonPrimitive -> {
        val name = sanitizeRegisterText(element.contentOrNull) ?: return@mapNotNull null
        NoticeboardAttachment(
          id = name,
          name = name,
          portalOnly = true,
        )
      }
      is JsonObject -> {
        val name = sanitizeRegisterText(element.string("name", "fileName", "attachName", "title", "desc"))
          ?: return@mapNotNull null
        val url = normalizeUrlCandidate(element.string("url", "link", "href", "path"))
          ?: findActionUrl(element, "download", "attach", "alleg", "file")
        val action = url?.takeIf(::isOfficialRestUrl)?.let {
          NoticeboardAction(
            type = NoticeboardActionType.DOWNLOAD,
            label = "Scarica allegato",
            url = it,
          )
        }
        NoticeboardAttachment(
          id = element.string("id", "attachId", "uuid") ?: name,
          name = name,
          url = url?.takeIf(::isOfficialRestUrl),
          mimeType = element.string("mimeType", "contentType"),
          portalOnly = element.bool("portalOnly") ?: !isOfficialRestUrl(url),
          action = action,
        )
      }
      else -> null
    }
  }
}

private fun toRemoteAttachment(attachment: NoticeboardAttachment): RemoteAttachment {
  return RemoteAttachment(
    id = attachment.id,
    name = attachment.name,
    url = attachment.url,
    mimeType = attachment.mimeType,
    portalOnly = attachment.portalOnly,
  )
}

private fun buildNoticeboardActions(
  needsAck: Boolean = false,
  needsReply: Boolean = false,
  needsJoin: Boolean = false,
  needsFile: Boolean = false,
  acknowledgeUrl: String? = null,
  replyUrl: String? = null,
  joinUrl: String? = null,
  fileUploadUrl: String? = null,
): List<NoticeboardAction> {
  return buildList {
    if (needsAck || acknowledgeUrl != null) {
      add(
        NoticeboardAction(
          type = NoticeboardActionType.ACKNOWLEDGE,
          label = "Conferma",
          url = acknowledgeUrl,
        ),
      )
    }
    if (needsReply || !replyUrl.isNullOrBlank()) {
      add(NoticeboardAction(type = NoticeboardActionType.REPLY, label = "Rispondi", url = replyUrl))
    }
    if (needsJoin || !joinUrl.isNullOrBlank()) {
      add(NoticeboardAction(type = NoticeboardActionType.JOIN, label = "Aderisci", url = joinUrl))
    }
    if (needsFile || !fileUploadUrl.isNullOrBlank()) {
      add(NoticeboardAction(type = NoticeboardActionType.UPLOAD, label = "Carica file", url = fileUploadUrl))
    }
  }
}

private fun communicationCapability(
  actions: List<NoticeboardAction>,
  noticeboardAttachments: List<NoticeboardAttachment>,
  attachments: List<RemoteAttachment>,
): CapabilityState {
  return when {
    actions.any { requiresGatewayUrl(it.url) } -> CapabilityState(
      CapabilityStatus.AVAILABLE,
      "Gateway richiesto",
      "Le azioni avanzate della comunicazione passano dal gateway controllato.",
    )
    noticeboardAttachments.any { it.portalOnly } || attachments.any { it.portalOnly } -> CapabilityState(
      CapabilityStatus.UNAVAILABLE,
      "Endpoint non ufficiale",
      "Alcuni allegati richiedono ancora URL non REST e vengono esclusi dal flusso nativo.",
    )
    actions.isNotEmpty() -> CapabilityState(
      CapabilityStatus.AVAILABLE,
      "Azioni disponibili",
      "La comunicazione espone azioni gestibili dal client nativo.",
    )
    noticeboardAttachments.isNotEmpty() || attachments.isNotEmpty() -> CapabilityState(
      CapabilityStatus.AVAILABLE,
      "Allegati disponibili",
      "Il dettaglio e gli allegati ufficiali sono disponibili in app.",
    )
    else -> CapabilityState(
      CapabilityStatus.AVAILABLE,
      "Dettaglio disponibile",
      "Contenuto testuale leggibile in app.",
    )
  }
}

private fun requiresGatewayUrl(value: String?): Boolean {
  return !value.isNullOrBlank() && !isOfficialRestUrl(value)
}

private fun findActionUrl(root: JsonElement?, vararg keywords: String, skip: Set<String> = emptySet()): String? {
  val loweredKeywords = keywords.map(String::lowercase)

  fun visit(element: JsonElement?): String? {
    return when (element) {
      is JsonObject -> {
        element.entries.forEach { (key, value) ->
          val loweredKey = key.lowercase()
          if (loweredKeywords.any { loweredKey.contains(it) }) {
            extractNestedUrl(value, skip)?.let { return it }
          }
          visit(value)?.let { return it }
        }
        null
      }
      is JsonArray -> element.firstNotNullOfOrNull(::visit)
      else -> null
    }
  }

  return visit(root)
}

private fun extractNestedUrl(element: JsonElement?, skip: Set<String>): String? = when (element) {
  is JsonPrimitive -> normalizeUrlCandidate(element.contentOrNull)?.takeUnless { it in skip }
  is JsonObject -> element.string("url", "href", "link", "action", "path")?.let(::normalizeUrlCandidate)?.takeUnless { it in skip }
    ?: element.values.firstNotNullOfOrNull { extractNestedUrl(it, skip) }
  is JsonArray -> element.firstNotNullOfOrNull { extractNestedUrl(it, skip) }
  else -> null
}

private fun normalizeUrlCandidate(value: String?): String? {
  val raw = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
  return when {
    raw.startsWith("http://") || raw.startsWith("https://") -> raw
    raw.startsWith("//") -> "https:$raw"
    raw.startsWith("/") -> "$PortalBaseUrl$raw"
    raw.startsWith("home/") || raw.startsWith("sgv/") || raw.contains(".php") -> "$PortalBaseUrl/$raw"
    else -> null
  }
}

private fun isClassevivaPortalUrl(value: String?): Boolean {
  return value?.startsWith("https://web.spaggiari.eu/", ignoreCase = true) == true &&
    !isOfficialRestUrl(value)
}

/**
 * L'id numerico dello studente dalle forme che Classeviva usa: "S1234567A", "G1234567", "1234567".
 *
 * Torna null per tutto il resto - un'email, un nome utente della scuola - invece di inventarsi un
 * id con le cifre che trova dentro: chi chiama ha una catena di sorgenti alternative (`ident`,
 * `userId`) e la prima vinceva sempre, mandando ogni richiesta a
 * `/students/mario.rossi@liceo.it/...` per poi prendere 404 ovunque.
 */
internal fun normalizeStudentId(value: String?): String? {
  val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  Regex("^[SG](\\d+)[A-Z]*$", RegexOption.IGNORE_CASE).find(raw)?.let { return it.groupValues[1] }
  return raw.takeIf { it.all(Char::isDigit) }
}

internal fun normalizeDate(value: String?): String {
  val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return LocalDate.now().format(IsoDateFormatter)
  return when {
    Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(raw) -> raw
    Regex("^\\d{8}$").matches(raw) -> LocalDate.parse(raw, DateTimeFormatter.BASIC_ISO_DATE).format(IsoDateFormatter)
    Regex("^\\d{4}-\\d{2}-\\d{2}T").containsMatchIn(raw) -> raw.take(10)
    else -> runCatching { OffsetDateTime.parse(raw).toLocalDate().format(IsoDateFormatter) }.getOrElse { raw }
  }
}

private fun normalizeDateOrNull(value: String?): String? {
  val raw = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
  return normalizeDate(raw)
}

private fun normalizeDateTimeOrNull(value: String?): String? {
  val raw = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
  return when {
    Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}").containsMatchIn(raw) -> raw.take(16)
    Regex("^\\d{4}-\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}").containsMatchIn(raw) -> raw.replace(" ", "T").take(16)
    Regex("^\\d{8}$").matches(raw) -> "${normalizeDate(raw)}T00:00"
    else -> runCatching {
      OffsetDateTime.parse(raw).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
    }.getOrElse {
      normalizeDateOrNull(raw)?.let { normalized -> "${normalized}T00:00" }
    }
  }
}

internal fun normalizeTime(value: String?): String? {
  val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  return when {
    Regex("^\\d{2}:\\d{2}$").matches(raw) -> raw
    Regex("^\\d{1,2}:\\d{2}$").matches(raw) -> raw.padStart(5, '0')
    Regex("^\\d{1,2}$").matches(raw) -> null
    Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}").containsMatchIn(raw) -> raw.substring(11, 16)
    else -> raw
  }
}

private fun lessonHourPositionToTime(position: Int): String? {
  if (position !in 1..12) return null
  val hour = 8 + position - 1
  if (hour !in 0..23) return null
  return "%02d:00".format(hour)
}

internal fun toApiDateParam(value: String): String = value.replace("-", "")

internal fun preview(value: String, fallback: String): String {
  val source = value.ifBlank { fallback }
  return if (source.length > 150) "${source.take(147)}..." else source
}

private fun String.replySpacing() = replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
private fun String.plainReply(): String {
  val doc = Jsoup.parse(this)
  // «Anna <anna@example.org>» non e' HTML: un elemento sconosciuto e' testo, e toglierlo cambierebbe la risposta.
  val html = doc.body().allElements.all { it.tag().isKnownTag }
  return (if (html) doc.text() else Parser.unescapeEntities(this, false)).replySpacing()
}

/** A capo e spazi non contano. Date e «<…>» si': possono essere la risposta, anche se a schermo si tolgono. */
fun isSameReply(detail: CommunicationDetail, written: String): Boolean =
  (detail.replyForComparison ?: detail.replyText)?.let { written.replySpacing() in setOf(it.replySpacing(), it.plainReply()) } == true

internal fun sanitizeRegisterText(value: String?): String? {
  val raw = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
  val withoutHtml = Jsoup.parse(raw).text()
    .replace('\u00A0', ' ')
    .replace(Regex("\\s+"), " ")
    .trim()
  val withoutIsoPrefix = withoutHtml
    .replace(
      Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d+)?(?:Z|[+-]\\d{2}:\\d{2})?\\s*"),
      "",
    )
    .replace(Regex("^\\d{4}-\\d{2}-\\d{2}\\s+"), "")
    .trimStart('-', ':', '|', ' ')
    .trim()
  return withoutIsoPrefix.takeIf { it.isNotBlank() }
}

private val classCodePrefixRegex = Regex("""^\d+[A-Z]\s+""")
private val genericSubjectLabels = setOf(
  "agenda",
  "evento",
  "lezione",
  "compito",
  "compiti",
  "verifica",
  "verifiche",
  "assessment",
  "lesson",
  "homework",
)

private fun cleanSubject(raw: String?): String? {
  if (raw.isNullOrBlank()) return null
  val cleaned = raw.replace(classCodePrefixRegex, "").trim()
  return if (cleaned.length < 3) null else cleaned
}

private fun resolveSubject(obj: JsonObject): String? {
  val subject = cleanSubject(sanitizeRegisterText(obj.string("subjectDesc", "subject")))
  if (subject != null) return subject

  val categoryFallback = sanitizeRegisterText(
    obj.string("cntCategory", "eventType", "eventTypeDesc", "categoryDesc", "type"),
  )?.let(::cleanSubject)?.takeUnless(::isGenericSubjectLabel)
  if (categoryFallback != null) return categoryFallback

  val materiaRaw = sanitizeRegisterText(obj["materia"].obj().string("desc"))
  val materia = cleanSubject(materiaRaw)
  return materia ?: materiaRaw?.let { "Materia non specificata" }
}

private fun isGenericSubjectLabel(value: String?): Boolean {
  val normalized = value?.trim()?.lowercase() ?: return true
  return normalized in genericSubjectLabels
}

private fun stableFallbackId(prefix: String, vararg parts: String): String {
  val source = parts.joinToString(separator = "\u001f") { it.trim() }
  val digest = MessageDigest.getInstance("SHA-256").digest(source.encodeToByteArray())
  val suffix = digest.take(12).joinToString(separator = "") { byte -> "%02x".format(byte) }
  return "$prefix-$suffix"
}

private fun trimZero(value: Double): String = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
private val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun schoolYearNow(): String {
  val now = LocalDate.now()
  val startYear = if (now.monthValue >= 8) now.year else now.year - 1
  return "$startYear-${startYear + 1}"
}
