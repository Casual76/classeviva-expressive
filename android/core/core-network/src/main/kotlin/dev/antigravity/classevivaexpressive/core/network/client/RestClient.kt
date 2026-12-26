package dev.antigravity.classevivaexpressive.core.network.client

import com.google.gson.JsonElement as GsonJsonElement
import com.google.gson.JsonObject as GsonJsonObject
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityStatus
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoteDetail
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardAction
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolbookCourse
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import retrofit2.HttpException

private val NoticeboardAttachmentIndexedUrl = Regex("""(.*/noticeboard/attach/[^/]+/[^/?#]+)/(\d+)([?#].*)?$""")

open class ClassevivaNetworkException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Se l'errore e' un 404 del registro, e non un altro guasto con lo stesso tipo.
 *
 * Risale la catena delle cause: attraversando un confine di coroutine l'eccezione puo' arrivare
 * ricopiata, con l'originale — quello che porta l'`HttpException` — come causa.
 */
internal fun ClassevivaNetworkException.isHttpNotFound(): Boolean =
  generateSequence<Throwable>(this) { it.cause }.take(8).any { it is HttpException && it.code() == 404 }

/** ClasseViva ha risposto 429. Tipato a parte: chi sta mandando una serie di richieste deve fermarsi, non insistere. */
open class ClassevivaTooManyRequestsException(
  message: String,
  cause: Throwable? = null,
) : ClassevivaNetworkException(message, cause)

/**
 * Se ClasseViva ha risposto di no, e non e' la richiesta che non le e' arrivata: rete assente, accesso da rinnovare, o
 * la pagina web di un filtro al posto del registro. Risale la catena delle cause come [isHttpNotFound].
 */
fun ClassevivaNetworkException.isServerRefusal(): Boolean =
  this is ClassevivaTooManyRequestsException || this is ClassevivaUnrecognizedPayloadException ||
    (this !is FilterPageException &&
      generateSequence<Throwable>(this) { it.cause }.take(8).any { it is HttpException && it.code() != 401 })

private class FilterPageException(message: String, cause: Throwable) : ClassevivaNetworkException(message, cause)

/**
 * Classeviva refuses every request for a school year the school has not opened yet, answering 422
 * with `school year not started yet`. It is not a failure so much as an instruction: read last year
 * instead. Typed separately so the sync layer can act on it rather than just reporting it.
 */
class ClassevivaSchoolYearNotStartedException(
  message: String,
  cause: Throwable? = null,
) : ClassevivaNetworkException(message, cause)

/**
 * Un «200» senza nessuna delle chiavi attese. Non dice che la sezione e' vuota, non dice niente: se si leggesse
 * come vuota, cancellerebbe i voti salvati. Tipato a parte perche' decida chi sa se c'e' gia' qualcosa da perdere.
 */
class ClassevivaUnrecognizedPayloadException(
  message: String = "Risposta di ClasseViva non riconosciuta, restano i dati salvati.",
  cause: Throwable? = null,
) : ClassevivaNetworkException(message, cause)

private const val MaxErrorPayloadChars = 160

private const val SchoolYearNotStartedCode = 422
private const val SchoolYearNotStartedMarker = "school year not started"

data class LoginResult(
  val token: String,
  val studentId: String,
  val profileHint: StudentProfile,
  val ident: String? = null,
) {
  override fun toString(): String = "LoginResult(redacted)"
}

@Singleton
class ClassevivaRestClient @Inject constructor(
  private val json: Json,
  private val apiService: ClassevivaApiService,
  @param:Named("authService") private val authService: ClassevivaAuthService,
  private val apiSessionManager: ApiSessionManager,
) {
  private var activeSession: UserSession? = null

  fun currentToken(): String? = apiSessionManager.currentSession()?.token

  fun setSession(session: UserSession?) {
    activeSession = session
  }

  suspend fun restoreValidSession(): UserSession? = withContext(Dispatchers.IO) {
    apiSessionManager.restoreValidSession()?.also { activeSession = it }
  }

  suspend fun login(username: String, password: String): LoginResult = withContext(Dispatchers.IO) {
    val response = runCatching {
      authService.login(LoginRequestDto(uid = username, password = password)).execute()
    }.getOrElse { throwable -> throw ClassevivaLoginException(loginFailureReason(throwable), throwable) }

    if (!response.isSuccessful) {
      val payload = response.errorBody()?.string().orEmpty()
      throw loginFailureReason(response.code(), payload)?.let(::ClassevivaLoginException)
        ?: httpError(response.code(), payload)
    }

    val body = response.body() ?: throw ClassevivaNetworkException("Classeviva non ha restituito un payload di login valido.")
    val token = body.token?.takeIf(String::isNotBlank)
      ?: throw if (body.choices?.isJsonArray == true) ClassevivaLoginException(LoginFailureReason.SEVERAL_PROFILES)
      else ClassevivaNetworkException("Classeviva non ha restituito un token valido.")
    val serverIdentity = listOf(body.ident, body.userId, body.alternateUserId).firstOrNull { !it.isNullOrBlank() }
    val studentId = (if (serverIdentity != null) normalizeStudentId(serverIdentity) else normalizeStudentId(username))
      ?: throw ClassevivaNetworkException("Studente non identificato dopo il login.")

    LoginResult(
      token = token,
      studentId = studentId,
      profileHint = StudentProfile(
        id = studentId,
        name = body.firstName.orEmpty(),
        surname = body.lastName.orEmpty(),
      ),
      ident = body.ident?.takeIf(String::isNotBlank),
    )
  }

  /** Exchanges a short-lived portal token without publishing a partial authenticated state. */
  suspend fun loginWithCie(pa: String): CieLoginResult = withContext(Dispatchers.IO) {
    if (pa.isBlank() || pa.length > 16_384 || pa.any(Char::isWhitespace)) {
      throw ClassevivaNetworkException("Gettone CIE non valido. Ripeti l'accesso.")
    }
    val response = runCatching { authService.spidLogin(CieProtocol.loginBody(pa)).execute() }.getOrNull()
      ?: throw ClassevivaNetworkException("Accesso CIE non raggiungibile. Riprova.")
    CieProtocol.loginResult(response, pa)
  }

  suspend fun getProfile(): StudentProfile = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      normalizeProfile(apiService.getStudentCard(session.studentId).toPayload(), session.studentId)
    }
  }

  suspend fun getGrades(): List<Grade> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      extractExpectedArray(apiService.getGrades(session.studentId).toPayload().let { validatedSchoolPayload(it, "grades", "events", "items") }, "grades", "events", "items")
        .map(::normalizeGrade)
    }
  }

  suspend fun getLessons(startDate: String, endDate: String): List<Lesson> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      extractExpectedArray(
        apiService.getLessonsInRange(
          studentId = session.studentId,
          start = toApiDateParam(startDate),
          end = toApiDateParam(endDate),
        ).toPayload().let { validatedSchoolPayload(it, "lessons", "agenda", "items") },
        "lessons",
        "agenda",
        "items",
      ).map(::normalizeLesson)
    }
  }

  suspend fun getHomeworks(): List<Homework> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      extractExpectedArray(apiService.getHomeworks(session.studentId).toPayload(), "homeworks", "items", "agenda")
        .map(::normalizeHomework)
    }
  }

  /**
   * La sezione Compiti col token REST, la strada dell'app ufficiale (5.12.4).
   *
   * `v1/students/{id}/homeworks` risponde con la stessa forma di `w1/.../homeworks/index`
   * (`items[]` con `evtId`, `homeworkDesc`, `expiryDate`, … — visto il 21 nov 2026 su un account
   * CIE, 25 voci). Col token non scade come la sessione del portale, che con la CIE non ha una
   * password per rientrare. Una risposta senza `items` non e' la sezione: si passa alle altre strade.
   */
  suspend fun getHomeworksSection(): List<Homework> = withContext(Dispatchers.IO) {
    val session = requireSession()
    try {
      // Validated outside apiCall, which would turn this app error into a network one.
      val payload = apiCall { apiService.getHomeworks(session.studentId).toPayload() }
      if (payload["items"] !is kotlinx.serialization.json.JsonArray) {
        logCieDiag("v1-homeworks: shape=${jsonShape(payload)}")
        throw ClassevivaNetworkException("La sezione Compiti non ha risposto nella forma attesa.")
      }
      normalizeHomeworkIndex(payload).also { logHomeworksIndexAttempt("rest-v1", 200, null, it.size) }
    } catch (error: Exception) {
      logHomeworksIndexFailure("rest-v1", error)
      throw error
    }
  }

  /** L'id dello studente della sessione REST, per chi deve chiamare il registro da un'altra strada. */
  suspend fun currentStudentId(): String? = runCatching { requireSession().studentId }.getOrNull()

  /** La sezione Compiti con il token della sessione REST. Vedi [ClassevivaApiService.getHomeworksIndex]. */
  suspend fun getHomeworksIndex(): List<Homework> = withContext(Dispatchers.IO) {
    val session = requireSession()
    val response = apiCall { apiService.getHomeworksIndex(session.studentId) }
    val contentType = (response.body() ?: response.errorBody())?.contentType()?.toString()
    val text = try {
      (response.body() ?: response.errorBody())?.string().orEmpty()
    } catch (exception: IOException) {
      throw ClassevivaNetworkException("Errore di rete durante la lettura dei compiti.", exception)
    }
    if (!response.isSuccessful) {
      logHomeworksIndexAttempt("rest", response.code(), contentType, null)
      throw httpError(response.code(), text, HttpException(response))
    }
    if (!looksLikeJsonPayload(text)) {
      logHomeworksIndexAttempt("rest", response.code(), contentType, null)
      throw ClassevivaNetworkException("La sezione Compiti non ha risposto con dati leggibili.")
    }
    val payload = runCatching { json.parseToJsonElement(text) }.getOrElse { cause ->
      throw ClassevivaNetworkException("La sezione Compiti non ha risposto con dati leggibili.", cause)
    }
    normalizeHomeworkIndex(payload).also { homeworks ->
      logHomeworksIndexAttempt("rest", response.code(), contentType, homeworks.size)
    }
  }

  private fun JsonObject.absences(student: String, requireResponse: Boolean): List<dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord> {
    val keys = arrayOf("events", "absences", "items")
    val rows = extractExpectedArray(validatedSchoolPayload(this, *keys), *keys)
    // La scelta dell'elenco non cambia. Per confermare devono concordare anche gli altri.
    fun agrees(value: JsonElement): Boolean = when (value) {
      is JsonArray -> value == rows
      is JsonObject -> value.matchesStudent(student) && !value.reportsFailure() && (keys + "data").mapNotNull { value[it] }.all(::agrees)
      else -> false
    }
    val clear = agrees(this)
    if (requireResponse && !clear && rows.isEmpty()) throw ClassevivaUnrecognizedPayloadException()
    return rows.map { normalizeAbsence(it, student).let { row -> if (clear) row else row.copy(explicit = false) } }
  }

  suspend fun getAbsences(requireResponse: Boolean = false) = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall { apiService.getAbsences(session.studentId).toPayload().absences(session.studentId, requireResponse) }
  }

  suspend fun getAbsences(startDate: String, endDate: String, requireResponse: Boolean = false): List<dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord> = withContext(Dispatchers.IO) {
    val session = requireSession()
    try {
      apiCall {
        apiService.getAbsencesInRange(session.studentId, toApiDateParam(startDate), toApiDateParam(endDate))
          .toPayload().absences(session.studentId, requireResponse)
      }
    } catch (exception: ClassevivaNetworkException) {
      // Il registro risponde 404 all'intervallo quando nell'anno non c'e' ancora nessun evento — a
      // settembre, cioe' per settimane — invece di una lista vuota. L'elenco completo e' l'unico
      // modo di distinguere "niente da mostrare" da "risorsa davvero sparita": se anche quello e'
      // 404, non ci sono assenze; se risponde, si tiene la parte dentro l'intervallo.
      if (!exception.isHttpNotFound() || isStrictSchoolRead()) throw exception
      try {
        getAbsences(requireResponse).filter { absence -> absence.date.take(10) in startDate.take(10)..endDate.take(10) }
      } catch (fallback: ClassevivaNetworkException) {
        if (fallback.isHttpNotFound() && !requireResponse && !isStrictSchoolRead()) emptyList() else throw fallback
      }
    }
  }

  suspend fun getCommunications(): List<Communication> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      extractExpectedArray(apiService.getNoticeboard(session.studentId).toPayload().let { validatedSchoolPayload(it, "items", "noticeboard", "communications") }, "items", "noticeboard", "communications")
        .map(::normalizeCommunication)
        .map { communication -> communication.withOfficialAttachmentUrls(session.studentId) }
    }
  }

  /** Chi cerca un avviso solo ha gia' un ripiego: un elenco che non si capisce vale «non c'e'». */
  private suspend fun findCommunication(pubId: String, evtCode: String): Communication? = try {
    getCommunications().firstOrNull { it.pubId == pubId && it.evtCode == evtCode }
  } catch (_: ClassevivaUnrecognizedPayloadException) {
    null
  }

  suspend fun getCommunicationDetail(base: Communication): CommunicationDetail = withContext(Dispatchers.IO) {
    val session = requireSession()
    runCatching {
      readCommunicationDetail(session, base)
    }.getOrElse { firstError ->
      if (firstError is ClassevivaUnrecognizedPayloadException || firstError is ClassevivaRateLimitedException) throw firstError
      val refreshed = findCommunication(base.pubId, base.evtCode)
      if (refreshed == null || refreshed.id == base.id) throw firstError
      // L'elenco non porta le risposte: quelle note all'app (un «no» dato qui) restano.
      readCommunicationDetail(session, refreshed.copy(joinReply = base.joinReply, signReply = base.signReply))
    }
  }

  suspend fun getCommunicationDetail(pubId: String, evtCode: String): CommunicationDetail = withContext(Dispatchers.IO) {
    val base = findCommunication(pubId, evtCode)
      ?: throw ClassevivaNetworkException("Comunicazione non trovata.")
    getCommunicationDetail(base)
  }

  /**
   * Segna come letta una comunicazione di bacheca. Lancia eccezione quando
   * ClasseViva rifiuta la chiamata, tollerando solo risposte esplicite da
   * operazione gia' completata.
   *
   * Restituisce le risposte che ClasseViva ha salvato per l'avviso (il blocco `reply` della lettura),
   * o null se la risposta non le porta: chi segna letta una circolare che chiede una firma o
   * un'adesione deve sapere se la richiesta e' ancora aperta.
   */
  suspend fun markNoticeboardRead(pubId: String, evtCode: String): NoticeboardServerReplies? = withContext(Dispatchers.IO) {
    val session = requireSession()
    val base = findCommunication(pubId, evtCode)
      ?: fallbackCommunication(pubId = pubId, evtCode = evtCode)
    markNoticeboardRead(session, base)
  }

  /** Come sopra, per chi ha gia' la riga dell'elenco: una richiesta sola, senza riscaricare tutta la bacheca. */
  suspend fun markNoticeboardRead(communication: Communication): NoticeboardServerReplies? = withContext(Dispatchers.IO) {
    markNoticeboardRead(requireSession(), communication)
  }

  private suspend fun markNoticeboardRead(session: UserSession, communication: Communication): NoticeboardServerReplies? =
    try {
      apiCall {
        val root = apiService.readNoticeboard(
          studentId = session.studentId,
          evtCode = communication.evtCode,
          pubId = communication.pubId,
          body = noticeboardDetailPayload(communication),
        ).toPayload()
        // Un 200 che dichiara un errore, o vuoto, non ha segnato niente.
        if (root.isEmpty() || declaresError(root) || root.bool("success") == false) throw ClassevivaUnrecognizedPayloadException()
        (root["reply"] as? kotlinx.serialization.json.JsonObject)?.takeIf { it.isNotEmpty() }?.let { reply ->
          NoticeboardServerReplies(
            joined = reply.bool("replJoin"),
            signed = reply.bool("replSign"),
            hasJoin = reply.hasAnswerField("replJoin"),
            hasSign = reply.hasAnswerField("replSign"),
          )
        }
      }
    } catch (e: ClassevivaNetworkException) {
      // Gson legge un 200 senza corpo come fine del flusso prima di costruire il JsonObject.
      if (generateSequence<Throwable>(e) { it.cause }.take(8).any { it is java.io.EOFException }) {
        throw ClassevivaUnrecognizedPayloadException(cause = e)
      }
      // Solo gli errori espliciti "gia' letta" sono idempotenti; un payload invalido deve restare
      // visibile per non sporcare lo stato locale. Cercare le sottostringhe "gia" e "read" faceva
      // il contrario di quel che dice questa riga: "gia" sta dentro "spaggiari" e "read" dentro
      // l'URL /noticeboard/read/..., cosi' qualunque errore passava per una conferma. E la frase
      // italiana vera, "gia' letta", non conteneva nessuna delle due.
      if (!isAlreadyReadError(e.message)) throw e
      null
    }

  /**
   * Risponde a una richiesta di bacheca che si accetta o si rifiuta: l'adesione ([join]) o la firma
   * ([sign]). Uno dei due, non entrambi.
   *
   * ClasseViva non ha un indirizzo per l'adesione: la risposta va sulla stessa lettura dell'avviso
   * (`noticeboard/read/{evtCode}/{pubId}/101`) con un corpo JSON che porta solo il campo della risposta
   * (`{"join": true}`, `{"sign": false}`). E' il gesto del client web, documentato da open-viva e usato
   * da ClassevivaPCTO e BetterViva. La lettura restituisce il blocco `reply` aggiornato: se non porta la
   * risposta mandata, ClasseViva non l'ha registrata e l'app lo dice invece di dare per fatto.
   */
  suspend fun respondNoticeboard(
    communication: Communication,
    join: Boolean? = null,
    sign: Boolean? = null,
  ): CommunicationDetail = withContext(Dispatchers.IO) {
    require((join == null) != (sign == null)) { "Una risposta alla volta: adesione o firma." }
    if ((join != null && !communication.needsJoin) || (sign != null && !communication.needsAck)) {
      throw ClassevivaNetworkException("Questa circolare non richiede la risposta selezionata. Controlla sul registro.")
    }
    val session = requireSession()
    val body = GsonJsonObject().apply {
      join?.let { addProperty("join", it) }
      sign?.let { addProperty("sign", it) }
    }
    val root = apiCall {
      apiService.readNoticeboard(
        studentId = session.studentId,
        evtCode = communication.evtCode,
        pubId = communication.pubId,
        body = body,
      ).toPayload()
    }
    val reply = root["reply"] as? kotlinx.serialization.json.JsonObject
    if (!noticeboardReplyRegistered(reply, join = join, sign = sign)) {
      throw ClassevivaNetworkException(
        if (join != null) {
          "ClasseViva non ha registrato la risposta all'adesione. Riprova o controlla su ClasseViva."
        } else {
          "ClasseViva non ha registrato la risposta alla firma. Riprova o controlla su ClasseViva."
        },
      )
    }
    // La risposta data e' certa anche quando ClasseViva la scrive come il suo valore di serie
    // (`replJoin = false`): la si mette sul modello prima di leggere il blocco `reply`.
    val answered = communication.copy(
      read = true,
      joinReply = join?.let { if (it) NoticeboardReply.YES else NoticeboardReply.NO } ?: communication.joinReply,
      signReply = sign?.let { if (it) NoticeboardReply.YES else NoticeboardReply.NO } ?: communication.signReply,
    )
    normalizeCommunicationDetail(root, answered, session.studentId).withOfficialAttachmentUrls(session.studentId)
  }

  suspend fun downloadAttachmentBytes(
    url: String,
    maxBytes: Long = MAX_ATTACHMENT_DOWNLOAD_BYTES,
  ): ByteArray = withContext(Dispatchers.IO) {
    apiCall { apiService.downloadByUrl(requireOfficialDownloadUrl(url)) }.use { body ->
      val contentLength = body.contentLength()
      if (contentLength > maxBytes) {
        throw ClassevivaNetworkException("Allegato troppo grande per il download (limite ${maxBytes / (1024 * 1024)} MB).")
      }
      val out = java.io.ByteArrayOutputStream(
        if (contentLength in 1..maxBytes) contentLength.toInt() else 16 * 1024,
      )
      val buffer = ByteArray(16 * 1024)
      var total = 0L
      body.byteStream().use { input ->
        while (true) {
          val read = input.read(buffer)
          if (read < 0) break
          total += read
          if (total > maxBytes) {
            throw ClassevivaNetworkException("Allegato troppo grande per il download (limite ${maxBytes / (1024 * 1024)} MB).")
          }
          out.write(buffer, 0, read)
        }
      }
      out.toByteArray()
    }
  }

  suspend fun downloadAttachmentToFile(
    url: String,
    destination: java.io.File,
    maxBytes: Long = MAX_ATTACHMENT_DOWNLOAD_BYTES,
  ): Unit = withContext(Dispatchers.IO) {
    apiCall { apiService.downloadByUrl(requireOfficialDownloadUrl(url)) }.use { body ->
      val contentLength = body.contentLength()
      if (contentLength > maxBytes) {
        throw ClassevivaNetworkException("Allegato troppo grande per il download (limite ${maxBytes / (1024 * 1024)} MB).")
      }
      val buffer = ByteArray(16 * 1024)
      var total = 0L
      try {
        destination.parentFile?.mkdirs()
        java.io.FileOutputStream(destination).use { output ->
          body.byteStream().use { input ->
            while (true) {
              val read = input.read(buffer)
              if (read < 0) break
              total += read
              if (total > maxBytes) {
                throw ClassevivaNetworkException("Allegato troppo grande per il download (limite ${maxBytes / (1024 * 1024)} MB).")
              }
              output.write(buffer, 0, read)
            }
          }
          output.flush()
        }
      } catch (error: Throwable) {
        destination.delete()
        throw error
      }
    }
  }

  suspend fun getAgenda(startDate: String, endDate: String): List<dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      extractExpectedArray(
        apiService.getAgenda(
          studentId = session.studentId,
          begin = toApiDateParam(startDate),
          end = toApiDateParam(endDate),
        ).toPayload().let { validatedSchoolPayload(it, "agenda", "events", "items") },
        "agenda",
        "events",
        "items",
      ).map(::normalizeAgendaItem)
    }
  }

  suspend fun getNotes(): List<Note> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      val root = apiService.getNotes(session.studentId).toPayload().also { validateSchoolNotes(it) }
      val categories = arrayOf("NTTE", "NTCL", "NTWN", "NTST")
      requireExpectedArray(root, *categories)
      // Le categorie si leggono direttamente: un oggetto al posto dell'elenco sparirebbe. Una categoria nulla o «{}» e' vuota.
      if (categories.any { (root[it] as? JsonObject)?.isNotEmpty() == true }) throw ClassevivaUnrecognizedPayloadException()
      root.entries
        .flatMap { (categoryCode, items) ->
          items.array().map { normalizeNote(it.obj(), categoryCode) }
        }
        .sortedByDescending { it.date }
    }
  }

  suspend fun getNoteDetail(id: String, categoryCode: String): NoteDetail = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      val base = getNotes().firstOrNull { it.id == id && it.categoryCode == categoryCode }
        ?: throw ClassevivaNetworkException("Nota non trovata.")
      val root = apiService.readNote(
        studentId = session.studentId,
        type = categoryCode,
        noteId = id,
      ).toPayload()
      val event = root["event"].obj().takeIf { it.isNotEmpty() } ?: root
      val content = event.string("evtText", "text", "content") ?: base.contentPreview
      NoteDetail(note = base.copy(contentPreview = preview(content, base.contentPreview)), content = content)
    }
  }

  suspend fun getMaterials(): List<MaterialItem> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      val keys = arrayOf("didacticts", "didactics", "teachers", "items", "data", "folders", "contents")
      val payload = validatedSchoolPayload(apiService.getDidactics(session.studentId).toPayloadElement(), *keys)
      normalizeMaterialsPayload(payload.also { requireExpectedArray(it, *keys) })
    }
  }

  suspend fun openMaterialStream(item: MaterialItem): NetworkDocumentStream = withContext(Dispatchers.IO) {
    if (item.objectType.equals("link", ignoreCase = true)) {
      throw ClassevivaNetworkException("Il link didattico deve essere aperto come URL esterno.")
    }
    val session = requireSession()
    val responseBody = runCatching {
      apiCall { apiService.getDidacticsItem(session.studentId, item.id) }
    }.getOrElse {
      val fallbackUrl = item.attachments.firstNotNullOfOrNull { attachment -> attachment.url }
      if (fallbackUrl.isNullOrBlank()) {
        throw it
      }
      apiCall { apiService.downloadByUrl(requireOfficialDownloadUrl(fallbackUrl)) }
    }
    NetworkDocumentStream(
      body = responseBody,
      fileName = item.attachments.firstOrNull()?.name ?: item.title,
      mimeType = responseBody.contentType()?.toString()?.substringBefore(";"),
    )
  }

  fun resolveMaterialExternalUrl(item: MaterialItem): String? {
    if (!item.objectType.equals("link", ignoreCase = true)) return null
    return item.attachments.firstNotNullOfOrNull { attachment ->
      attachment.url?.takeIf(::isSafeExternalMaterialUrl)
    }
  }

  suspend fun getDocuments(): List<DocumentItem> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      val keys = arrayOf("documents", "schoolReports", "data", "items", "result")
      val payload = validatedSchoolPayload(fetchDocumentsPayload(session.studentId).toPayloadElement(), *keys)
      normalizeDocumentsPayload(payload.also { requireExpectedArray(it, *keys) })
        .map { document ->
          val remoteHash = document.remoteHash?.takeIf(String::isNotBlank)
          document.copy(
            restReadUrl = document.restReadUrl
              ?: remoteHash?.let { buildDocumentReadUrl(session.studentId, it) },
            viewUrl = document.viewUrl
              ?: remoteHash?.let { buildDocumentReadUrl(session.studentId, it) },
            confirmUrl = remoteHash?.let { buildDocumentCheckUrl(session.studentId, it) }
              ?: document.confirmUrl,
          )
        }
    }
  }

  suspend fun openDocumentStream(document: DocumentItem): NetworkDocumentStream = withContext(Dispatchers.IO) {
    val session = requireSession()
    val responseBody = when {
      !document.remoteHash.isNullOrBlank() -> apiCall {
        apiService.readDocument(session.studentId, document.remoteHash!!)
      }
      !document.restReadUrl.isNullOrBlank() -> apiCall {
        apiService.downloadByUrl(requireOfficialDownloadUrl(document.restReadUrl!!))
      }
      !document.viewUrl.isNullOrBlank() -> apiCall {
        apiService.downloadByUrl(requireOfficialDownloadUrl(document.viewUrl!!))
      }
      else -> throw ClassevivaNetworkException("Documento non leggibile tramite API ufficiali.")
    }
    NetworkDocumentStream(
      body = responseBody,
      fileName = document.title.takeIf(String::isNotBlank),
      mimeType = responseBody.contentType()?.toString()?.substringBefore(";"),
    )
  }

  suspend fun checkDocument(document: DocumentItem): Unit = withContext(Dispatchers.IO) {
    val session = requireSession()
    val remoteHash = document.remoteHash?.takeIf(String::isNotBlank)
      ?: throw ClassevivaNetworkException("Documento non verificabile senza hash remoto.")
    apiCall {
      apiService.checkDocument(session.studentId, remoteHash)
      Unit
    }
  }

  suspend fun getSchoolbooks(): List<SchoolbookCourse> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      val payload = apiService.getSchoolbooks(session.studentId).toPayloadElement()
      requireExpectedArray(payload, "schoolbooks", "courses", "books", "data", "items", "result")
      normalizeSchoolbooksPayload(payload)
    }
  }

  suspend fun getPeriods(): List<Period> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      extractExpectedArray(apiService.getPeriods(session.studentId).toPayload(), "periods")
        .map(::normalizePeriod)
    }
  }

  suspend fun getSubjects(): List<Subject> = withContext(Dispatchers.IO) {
    val session = requireSession()
    apiCall {
      extractExpectedArray(apiService.getSubjects(session.studentId).toPayload(), "subjects")
        .map(::normalizeSubject)
    }
  }

  private suspend fun requireSession(): UserSession {
    val session = apiSessionManager.currentSession()
    if (session == null) {
      throw ClassevivaNetworkException("Sessione assente. Effettua di nuovo il login.")
    }
    if (!apiSessionManager.canUseRest()) {
      throw ClassevivaNetworkException("Accesso scaduto. Accedi di nuovo per aggiornare i dati.")
    }
    activeSession = session
    return session
  }

  private suspend fun <T> apiCall(block: suspend () -> T): T {
    ensureRequestsAllowed()
    return try {
      block()
    } catch (exception: HttpException) {
      val payload = runCatching { exception.response()?.errorBody()?.string().orEmpty() }.getOrDefault("")
      throw httpError(exception.code(), payload, exception)
    } catch (exception: ClassevivaRateLimitedException) {
      throw rememberLimit(exception)
    } catch (exception: ClassevivaUnrecognizedPayloadException) {
      // La rete ha funzionato: e' un IOException solo per parentela.
      throw exception
    } catch (exception: IOException) {
      throw ClassevivaNetworkException("Errore di rete durante la chiamata a Classeviva.", exception)
    }
  }

  private fun httpError(
    code: Int,
    payload: String,
    cause: Throwable? = null,
  ): ClassevivaNetworkException {
    if (code == SchoolYearNotStartedCode && payload.contains(SchoolYearNotStartedMarker, ignoreCase = true)) {
      return ClassevivaSchoolYearNotStartedException(
        "L'anno scolastico selezionato non è ancora stato aperto dalla scuola.",
        cause,
      )
    }
    if (code == TooManyRequestsCode) {
      return rateLimited({ name -> (cause as? HttpException)?.response()?.headers()?.get(name) }, cause)
    }
    val message = when (code) {
      401 -> "Sessione scaduta o credenziali non più valide."
      403 -> "Questa sezione non è abilitata per il tuo profilo Classeviva."
      404 -> "Risorsa Classeviva non trovata."
      500, 502, 503 -> "Classeviva ha restituito un errore server ($code)."
      // The body is Classeviva's own error text and is worth showing, but it is unbounded and
      // occasionally a whole HTML page — truncate it so a failure never turns into a wall of markup.
      else -> "Classeviva ha risposto con $code" +
        (payload.trim().takeIf(String::isNotBlank)?.take(MaxErrorPayloadChars)?.let { ": $it" } ?: "")
    }
    if (cause is HttpException && cause.response()?.errorBody()?.contentType()?.subtype.equals("html", ignoreCase = true) &&
      payload.trimStart().startsWith("<")
    ) return FilterPageException(message, cause)
    return ClassevivaNetworkException(message, cause)
  }

  private fun GsonJsonObject.toPayload(): kotlinx.serialization.json.JsonObject {
    return json.parseToJsonElement(toString()).obj()
  }

  private fun GsonJsonElement.toPayloadElement(): kotlinx.serialization.json.JsonElement {
    return json.parseToJsonElement(toString())
  }

  private suspend fun fetchDocumentsPayload(studentId: String): GsonJsonElement {
    return try {
      apiService.getDocumentsPost(studentId)
    } catch (exception: HttpException) {
      val errorPayload = runCatching {
        exception.response()?.errorBody()?.string().orEmpty()
      }.getOrDefault("")
      if (exception.code() == 400 && errorPayload.isInvalidPayloadError()) {
        apiService.getDocumentsGet(studentId)
      } else {
        throw exception
      }
    }
  }

  private fun buildDocumentReadUrl(studentId: String, documentId: String): String? {
    return documentId.takeIf(String::isNotBlank)?.let {
      "${ClassevivaRestBaseUrl}v1/students/$studentId/documents/read/$it"
    }
  }

  private fun buildDocumentCheckUrl(studentId: String, documentId: String): String? {
    return documentId.takeIf(String::isNotBlank)?.let {
      "${ClassevivaRestBaseUrl}v1/students/$studentId/documents/check/$it"
    }
  }

  private suspend fun readCommunicationDetail(
    session: UserSession,
    communication: Communication,
  ): CommunicationDetail {
    return apiCall {
      val root = apiService.readNoticeboard(
        studentId = session.studentId,
        evtCode = communication.evtCode,
        pubId = communication.pubId,
        body = noticeboardDetailPayload(communication),
      ).toPayload()
      normalizeCommunicationDetail(root, communication, session.studentId).withOfficialAttachmentUrls(session.studentId)
    }
  }

  private fun noticeboardDetailPayload(communication: Communication): GsonJsonObject {
    return GsonJsonObject().apply {
      addNumberOrString("pubId", communication.pubId)
      addNumberOrString("cntId", communication.id)
      addProperty("evtCode", communication.evtCode)
    }
  }

  private fun fallbackCommunication(pubId: String, evtCode: String): Communication {
    return Communication(
      id = pubId,
      pubId = pubId,
      evtCode = evtCode,
      title = "",
      contentPreview = "",
      sender = "",
      date = "",
      read = false,
    )
  }

  private fun GsonJsonObject.addNumberOrString(name: String, value: String) {
    val trimmed = value.trim()
    val numeric = trimmed.toLongOrNull()
    if (numeric != null) {
      addProperty(name, numeric)
    } else {
      addProperty(name, trimmed)
    }
  }

  companion object {
    const val MAX_ATTACHMENT_DOWNLOAD_BYTES: Long = 25L * 1024 * 1024
  }
}

private fun Communication.withOfficialAttachmentUrls(studentId: String): Communication {
  if (attachments.isEmpty() && noticeboardAttachments.isEmpty()) return this

  val updatedAttachments = attachments.mapIndexed { index, attachment ->
    val officialUrl = buildNoticeboardAttachmentUrl(studentId, evtCode, pubId, index + 1)
    when {
      attachment.url.isNullOrBlank() -> attachment.copy(url = officialUrl, portalOnly = false)
      attachment.url.isLegacyNoticeboardAttachmentUrl() -> attachment.copy(
        url = normalizeNoticeboardAttachmentUrl(attachment.url.orEmpty()),
        portalOnly = false,
      )
      else -> attachment
    }
  }
  val updatedNoticeboardAttachments = noticeboardAttachments.mapIndexed { index, attachment ->
    val officialUrl = buildNoticeboardAttachmentUrl(studentId, evtCode, pubId, index + 1)
    when {
      attachment.url.isNullOrBlank() -> {
        attachment.copy(
          url = officialUrl,
          portalOnly = false,
          action = attachment.action?.copy(url = officialUrl) ?: NoticeboardAction(
            type = NoticeboardActionType.DOWNLOAD,
            label = "Scarica allegato",
            url = officialUrl,
          ),
        )
      }
      attachment.url.isLegacyNoticeboardAttachmentUrl() -> {
        val normalizedUrl = normalizeNoticeboardAttachmentUrl(attachment.url.orEmpty())
        attachment.copy(
          url = normalizedUrl,
          portalOnly = false,
          action = attachment.action?.copy(url = normalizedUrl) ?: NoticeboardAction(
            type = NoticeboardActionType.DOWNLOAD,
            label = "Scarica allegato",
            url = normalizedUrl,
          ),
        )
      }
      else -> attachment
    }
  }
  return copy(
    attachments = updatedAttachments,
    noticeboardAttachments = updatedNoticeboardAttachments,
    capabilityState = when {
      actions.isNotEmpty() -> CapabilityState(
        status = CapabilityStatus.AVAILABLE,
        label = "Azioni disponibili",
        detail = "La comunicazione espone azioni gestibili dal client nativo.",
      )
      updatedNoticeboardAttachments.isNotEmpty() || updatedAttachments.isNotEmpty() -> CapabilityState(
        status = CapabilityStatus.AVAILABLE,
        label = "Allegati disponibili",
        detail = "Il dettaglio e gli allegati ufficiali sono disponibili in app.",
      )
      else -> capabilityState
    }
  )
}

private fun CommunicationDetail.withOfficialAttachmentUrls(studentId: String): CommunicationDetail {
  val updatedCommunication = communication.withOfficialAttachmentUrls(studentId)
  return copy(communication = updatedCommunication)
}

fun buildNoticeboardAttachmentUrl(
  studentId: String,
  evtCode: String,
  pubId: String,
  oneBasedAttachmentIndex: Int,
): String {
  val safeIndex = oneBasedAttachmentIndex.coerceAtLeast(1)
  return "${ClassevivaRestBaseUrl}v1/students/$studentId/noticeboard/attach/$evtCode/$pubId/$safeIndex"
}

private fun requireOfficialDownloadUrl(url: String): String {
  if (!isOfficialRestUrl(url)) {
    throw ClassevivaNetworkException("URL di download esterno all'API REST ufficiale.")
  }
  return url
}

fun normalizeNoticeboardAttachmentUrl(url: String): String {
  val match = NoticeboardAttachmentIndexedUrl.matchEntire(url) ?: return url
  return if (match.groupValues[2] == "101") {
    "${match.groupValues[1]}/1${match.groupValues[3]}"
  } else {
    url
  }
}

fun noticeboardAttachmentDownloadCandidates(url: String): List<String> {
  val normalized = normalizeNoticeboardAttachmentUrl(url)
  val zeroBased = NoticeboardAttachmentIndexedUrl.matchEntire(url)
    ?.takeIf { it.groupValues[2] == "101" }
    ?.let { "${it.groupValues[1]}/0${it.groupValues[3]}" }
  return listOfNotNull(normalized, url, zeroBased).distinct()
}

private fun String?.isLegacyNoticeboardAttachmentUrl(): Boolean {
  if (this.isNullOrBlank()) return false
  val match = NoticeboardAttachmentIndexedUrl.matchEntire(this) ?: return false
  return match.groupValues[2] == "101"
}

private fun String.isInvalidPayloadError(): Boolean {
  val normalized = lowercase().replace('_', ' ').replace('-', ' ')
  return normalized.contains("invalid") && normalized.contains("payload")
}

/** Le frasi con cui Classeviva dice che la comunicazione era gia' stata letta, senza accenti. */
private fun isAlreadyReadError(message: String?): Boolean {
  val normalized = message.orEmpty().lowercase()
    .replace('à', 'a').replace('è', 'e').replace('é', 'e')
    .replace('ì', 'i').replace('ò', 'o').replace('ù', 'u')
    .replace("'", "")
  return listOf("already read", "alreadyread", "already been read", "gia letta", "gia letto", "gia confermata")
    .any { normalized.contains(it) }
}

/** Le risposte che ClasseViva ha salvato per un avviso: `replJoin` e `replSign` del blocco `reply`. */
data class NoticeboardServerReplies(
  val joined: Boolean?,
  val signed: Boolean?,
  val hasJoin: Boolean = true,
  val hasSign: Boolean = true,
)
