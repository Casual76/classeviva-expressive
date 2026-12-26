package dev.antigravity.classevivaexpressive.core.network.client

import dev.antigravity.classevivaexpressive.core.datastore.SessionStorage
import dev.antigravity.classevivaexpressive.core.datastore.StoredCredentials
import dev.antigravity.classevivaexpressive.core.datastore.AccountSessionLease
import dev.antigravity.classevivaexpressive.core.datastore.PortalSessionSnapshot
import dev.antigravity.classevivaexpressive.core.datastore.StoredPortalCookie
import dev.antigravity.classevivaexpressive.core.domain.model.AuthMethod
import dev.antigravity.classevivaexpressive.core.domain.model.PortalAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.AttachmentPayload
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.PortalCookieDto
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import okio.BufferedSink
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import android.util.Base64

private const val PortalLoginUrl = "https://web.spaggiari.eu/home/app/default/login.php"
private const val PortalNoticeboardPath = "/sif/app/default/bacheca_personale.php"
private const val PortalUserAgent = UserAgent
private const val PortalAuthApiPath = "/auth-p7/app/default/AuthApi4.php"
private const val PortalAuthApiLoginQuery = "a=aLoginPwd"
private val PortalLoggedInPattern = Regex("\"loggedIn\"\\s*:\\s*true")
private val PortalRefusedPattern = Regex("\"loggedIn\"\\s*:\\s*false")

/** Dopo un no il portale non rivede la stessa password per sei ore: al quinto ClasseViva sospende l'accesso per un'ora. */
private const val RefusedPasswordPauseMillis = 6L * 60L * 60L * 1000L

private class PortalPasswordRefusedException : ClassevivaNetworkException("Il portale ha rifiutato l'accesso.")

class PortalSubmissionUnconfirmedException(cause: Throwable? = null) : ClassevivaNetworkException("Invio da verificare. Controlla il registro prima di riprovare.", cause)

/** Il portale non dà una chiave per distinguere una ripetizione da un secondo invio. */
private class SingleSubmission(private val body: RequestBody) : RequestBody() {
  override fun contentType() = body.contentType()
  override fun contentLength() = body.contentLength()
  override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
  override fun isOneShot() = true
}

class NetworkDocumentStream internal constructor(
  private val body: ResponseBody,
  val fileName: String?,
  val mimeType: String?,
) : Closeable {
  fun byteStream(): InputStream = body.byteStream()

  override fun close() = body.close()
}

data class PortalNoticeboardDetail(
  val content: String?,
  val acknowledgeUrl: String? = null,
  val replyUrl: String? = null,
  val joinUrl: String? = null,
  val fileUploadUrl: String? = null,
)

private val JustifyWords = setOf("giustifica", "giustificazione", "justify")
private val ReplyWords = setOf("rispondi", "risposta", "reply")
private val SendWords = setOf("invia", "conferma", "salva", "carica", "allega", "ok", "submit", "send", "upload")

/** Le sole parole che etichette, pulsanti e campi possono avere. Con una in piu' («tutte», «rettifica», «PIN») il modulo fa altro. */
private val PlainWords = JustifyWords + ReplyWords + SendWords + setOf(
  "inserisci", "insert", "aggiungi", "add", "nuova", "motivo", "motivazione", "assenza", "ritardo", "uscita", "testo", "messaggio",
  "nota", "note", "commento", "file", "allegato", "certificato", "scegli", "seleziona", "scrivi",
  "il", "lo", "la", "l", "un", "una", "di", "del", "della", "dell", "per", "e", "o", "con",
)
private val OtherGestures = listOf("annulla", "elimina", "cancella", "revoca", "ritira", "rimuovi", "rifiut", "delete", "cerca", "search",
  "stampa", "scarica", "segnala", "problem", "assistenza", "tutt", "rettific", "ricors", "contest", "richied", "richiest")
private val SessionFields = listOf("token", "csrf", "nonce", "viewstate")

/** A chi e' destinato un invio: una sola assenza, o una sola circolare. */
class SchoolForm(
  val student: String, val year: String, val absenceId: String? = null, val notice: Communication? = null,
  val beforePost: suspend () -> Unit,
)

private data class FormPost(val url: String, val fields: List<Pair<String, String>>, val fileName: String? = null)

private fun HttpUrl.studentInPath(): String? {
  val index = pathSegments.indexOf("students")
  return if (index < 0) null else pathSegments.getOrNull(index + 1).orEmpty()
}

private fun String.parameters(): List<Pair<String, String>> {
  val url = toHttpUrlOrNull() ?: return emptyList()
  val query = MutableList(url.querySize) { url.queryParameterName(it) to url.queryParameterValue(it).orEmpty() }
  url.studentInPath()?.let { query += "studentId" to it }
  val path = url.pathSegments
  val board = path.indexOf("noticeboard")
  if (board >= 0 && path.getOrNull(board + 1) in setOf("read", "reply", "upload") && board + 3 < path.size) {
    query += "evtCode" to path[board + 2]
    query += "pubId" to path[board + 3]
  }
  // Un numero nel percorso, come /giustifica/18, vale quanto id=18.
  path.filter { it.isNotEmpty() && it.all(Char::isDigit) }.forEach { query += "id" to it }
  return query
}

private fun Element.isId() = attr("name").endsWith("id", true)

/** Jsoup da' sempre vuoto per un elenco. Per un id serve la voce scelta: e' il destinatario. */
private fun Element.formValue(): String =
  if (tagName() == "select" && isId()) (selectFirst("option[selected]") ?: selectFirst("option"))?.attr("value").orEmpty() else `val`()

private fun String.isOtherGesture() = OtherGestures.any { contains(it, true) }
private fun String.isNumber() = isNotEmpty() && all(Char::isDigit)
private fun String.words() = lowercase().split(Regex("[^\\p{L}\\d]+")).filter { it.isNotEmpty() }
private fun String.isPlain() = words().all { it in PlainWords }
private fun String.states(gesture: Set<String>) = isPlain() && words().any { it in gesture }

/**
 * Il modulo dice proprio questo gesto, in un pulsante, un'etichetta o un campo che si vede. L'indirizzo e il testo sciolto non bastano.
 * Senza niente di scritto o allegato ([bare]) deve dirlo il pulsante.
 */
private fun Element.isFor(gesture: Set<String>, bare: Boolean): Boolean {
  if (attr("method").equals("get", true) || attr("action").isOtherGesture()) return false
  val texts = select("label, legend, h1, h2, h3, h4, h5, h6").map { it.text() } + select("[placeholder]").map { it.attr("placeholder") }
  val all = select("button, input[type=submit], input[type=button], input[type=image]").map { it.text().ifBlank { it.attr("value") }.trim() }
    .filter { it.isNotEmpty() }
  // «Annulla» o «Cerca» accanto a «Invia» non contano. Da soli dicono che il modulo fa quello.
  val buttons = all.filterNot { it.isOtherGesture() }
  if (all.isNotEmpty() && buttons.isEmpty() || (texts + buttons).any { !it.isPlain() }) return false
  val fields = select("input:not([type=hidden]), textarea, select").flatMap { listOf(it.attr("name"), it.id()) }
  return (if (bare) buttons else buttons + texts + fields).any { it.states(gesture) }
}

/**
 * Riconosce che cosa e' di questa voce. Alla scuola va solo una richiesta che ne porta scritto l'id, e di cui si conosce ogni valore:
 * meglio un modulo buono rifiutato che uno sbagliato mandato. [page] e' l'indirizzo dato dal registro, [location] dove si e' arrivati.
 */
private class Recipient(
  private val item: SchoolForm, page: String, location: String, private val route: String?, private val written: String?,
) {
  private val address = page.parameters()
  private val ids = setOfNotNull(item.absenceId, item.notice?.id, item.notice?.pubId)
  private val known = ids + setOfNotNull(item.student, route, item.notice?.evtCode)
  private val years = item.year.let { setOf(it, it.take(4), it.takeLast(4), it.dropLast(4) + it.takeLast(2)) }
  private val relation = address.firstOrNull { it.first.equals("relazione_id", true) && it.second.isNotBlank() }?.second

  /** L'indirizzo e' di un altro studente, anno o voce. Un rinvio che porta un numero nuovo puo' essere finito su un'altra riga. */
  val elsewhere = location.parameters().let { arrived ->
    identifies(address + arrived) == null || arrived.any { it !in address && it.second.isNumber() && it.second !in known }
  }

  /** Vero se nominano la nostra voce, null se ne nominano un'altra. Un id generico può scegliere, ma non escludere. */
  private fun identifies(entries: List<Pair<String, String>>): Boolean? {
    val notice = item.notice
    var identified = false
    for ((name, value) in entries) {
      if (value.isBlank()) continue
      val matches = when (name.lowercase().removePrefix("data-").removeSuffix("[]").replace("_", "").replace("-", "")) {
        "id" -> if (value in ids) true else continue
        "evtid", "eventoid", "idevento", "comid", "comunicazioneid", "idcomunicazione", "circolareid", "idcircolare" -> value in ids
        "absenceid", "idassenza", "assenzaid", "giustificaid", "idgiustifica" -> value == item.absenceId
        "assenza", "assenze", "circolare", "comunicazione" -> if (value.isNumber()) value in ids else continue
        "pubid", "idpubblicazione", "pubblicazioneid" -> value == notice?.pubId
        "cntid", "commid" -> value == notice?.id
        "relazioneid" -> if (relation == null) continue else relation == value
        "evtcode", "eventcode" -> if (notice == null || notice.evtCode == value) continue else false
        "studentid", "idstudente", "studenteid", "alunnoid", "idalunno", "alunno", "studente", "student", "allievo" ->
          if (value == item.student || value == route || normalizeStudentId(value) == item.student) continue else false
        "year", "schoolyear", "schoolyearid", "annoscolastico", "anno" -> {
          val date = value.replace('/', '-')
          if (date in years || !Regex("""\d{4}(-\d{2}(\d{2})?)?""").matches(date)) continue else false
        }
        else -> continue
      }
      if (!matches) return null
      identified = true
    }
    return identified
  }

  /** Che cos'e' un valore che parte senza che l'abbia scritto la persona. Se non si sa, il modulo puo' essere di altro. */
  private fun understood(name: String, value: String) = value.isBlank() || value == written || value in known ||
    value.replace('/', '-') in years || normalizeStudentId(value) == item.student ||
    !value.isNumber() && SessionFields.any { name.contains(it, true) } ||
    value.trim().lowercase() in SendWords || value.states(JustifyWords + ReplyWords)

  private fun Element.names() = attributes().asList().filter { it.key != "id" }.map { it.key to it.value } +
    absUrl("action").parameters() + absUrl("href").parameters()

  /** Le righe e i riquadri intorno non portano numeri che non conosciamo. */
  private fun surroundings(source: Element) = (listOf(source) + source.parents()).all { element ->
    Regex("\\d+").findAll(element.id()).all { it.value in known } &&
      element.attributes().asList().none { it.key.startsWith("data-") && it.value.isNumber() && it.value !in known }
  }

  /** La richiesta porta scritto l'id della nostra voce, e niente nel modulo o intorno ne nomina un'altra. */
  private fun names(form: Element, post: FormPost): Boolean {
    val around = (listOf(form) + form.parents() + form.select("input, textarea, select")
      .not("[type=checkbox]:not([checked]), [type=radio]:not([checked])")).flatMap { it.names() }
    return identifies(post.url.parameters() + post.fields) == true && identifies(around) != null
  }

  private fun understood(form: Element, post: FormPost) =
    surroundings(form) && (post.url.parameters() + post.fields).all { (name, value) -> understood(name, value) } &&
      // Un elenco parte vuoto se l'app non sa leggerlo: allora non e' la scelta che si vede sul sito.
      form.select("select[name]").all { list ->
        val shown = (list.selectFirst("option[selected]") ?: list.selectFirst("option"))?.attr("value").orEmpty()
        post.fields.any { (name, value) -> name == list.attr("name") && (value == shown || value == written) }
      } &&
      form.select("[type=radio][name]").toList().groupBy { it.attr("name") }.values.all { group -> group.any { it.hasAttr("checked") } } &&
      form.select("[type=checkbox]:not([checked])").none { it.hasAttr("required") || it.attr("value").isNumber() } &&
      form.select("[formaction]").none { !it.text().ifBlank { it.attr("value") }.isOtherGesture() }

  /** Un numero che non e' della nostra voce, dello studente o dell'anno. La relazione la controlla [identifies]. */
  private fun strange(entry: Pair<String, String>) =
    entry.second.isNumber() && !entry.first.equals("relazione_id", true) && !understood(entry.first, entry.second)

  /** Il pulsante della Bacheca manda solo la relazione: o lui nomina la circolare, o la nomina la pagina e nessun'altra ci compare. */
  private fun button(button: Element): Boolean {
    // Un pulsante non porta gli id di quello accanto, anche se stanno nello stesso modulo.
    val controls = button.closest("form")?.select("input, textarea, select")
      ?.not(".rispondi_testo[relazione_id], .rispondi_file[relazione_id]").orEmpty().map { it.attr("name") to it.formValue() }
    val near = identifies((listOf(button) + button.parents()).flatMap { it.names() } + (button.attr("name") to button.`val`()) + controls) ?: return false
    if (!surroundings(button) || (address + controls).any { strange(it) }) return false
    val body = button.ownerDocument()?.body() ?: return false
    val page = body.allElements.flatMap { it.names() }
    return near || identifies(address) == true && identifies(page) != null && page.none { it.first.equals("id", true) && strange(it) } &&
      body.select("[relazione_id]").map { it.attr("relazione_id") }.distinct().size == 1
  }

  /** L'unica richiesta di questa voce, o null. Se un altro modulo la nomina ma non si capisce, non si sa quale dei due sia giusto. */
  fun choose(posts: List<Pair<Element, FormPost>>): FormPost? =
    posts.filter { (source, post) -> if (source.tagName() == "form") names(source, post) else button(source) }
      .distinctBy { it.second }.singleOrNull()
      ?.takeIf { (source, post) -> source.tagName() != "form" || understood(source, post) }?.second

  /** Il collegamento da aprire sul sito: quello di questa voce, o l'unico che non e' di un'altra. */
  fun link(links: List<String>): String? {
    val ours = links.distinct().associateWith { identifies(it.parameters()) }.filterValues { it != null }
    return ours.filterValues { it == true }.keys.singleOrNull() ?: ours.keys.singleOrNull()
  }
}

@Singleton
class PortalClient private constructor(
  private val sessionStorage: SessionStorage,
  private val loggingInterceptor: HttpLoggingInterceptor,
  private val portalLoginUrl: String,
  private val portalOrigin: HttpUrl,
  private val cookieOrigin: HttpUrl,
  private val nowEpochMillis: () -> Long = System::currentTimeMillis,
  private val ticketSource: PortalTicketSource = PortalTicketSource { null },
) {
  /** Built by `NetworkModule.providePortalClient`, which wires the ticket to the REST API. */
  constructor(
    sessionStorage: SessionStorage,
    loggingInterceptor: HttpLoggingInterceptor,
    ticketSource: PortalTicketSource,
  ) : this(
    sessionStorage = sessionStorage,
    loggingInterceptor = loggingInterceptor,
    portalLoginUrl = PortalLoginUrl,
    portalOrigin = PortalLoginUrl.toHttpUrl(),
    cookieOrigin = PortalLoginUrl.toHttpUrl(),
    ticketSource = ticketSource,
  )

  internal constructor(
    sessionStorage: SessionStorage,
    loggingInterceptor: HttpLoggingInterceptor,
    portalLoginUrl: String,
    cookieOrigin: HttpUrl = portalLoginUrl.toHttpUrl(),
    nowEpochMillis: () -> Long = System::currentTimeMillis,
    ticketSource: PortalTicketSource = PortalTicketSource { null },
  ) : this(
    sessionStorage = sessionStorage,
    loggingInterceptor = loggingInterceptor,
    portalLoginUrl = portalLoginUrl,
    portalOrigin = portalLoginUrl.toHttpUrl(),
    cookieOrigin = cookieOrigin,
    nowEpochMillis = nowEpochMillis,
    ticketSource = ticketSource,
  )

  private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()
  private val cookieMetadata = ConcurrentHashMap<String, StoredPortalCookie>()
  private val requestLease = ThreadLocal<AccountSessionLease>()
  private val requestAccount = ThreadLocal<PortalRequestAccount>()
  private val operationLease = ThreadLocal<AccountSessionLease>()
  private class OperationCookies(
    @Volatile var version: Long? = null,
    @Volatile var portal: PortalSessionSnapshot? = null,
  )
  private val operationCookies = ThreadLocal<OperationCookies>()
  private data class PortalRequestAccount(val lease: AccountSessionLease, val cookieVersion: Long)
  @Volatile private var cookieVersion = 0L
  @Volatile private var cookieAccountLease: AccountSessionLease? = null
  @Volatile private var verifiedCieIdent: String? = null
  @Volatile private var publishedPortalSnapshot: PortalSessionSnapshot? = null

  /** A coroutine carries one epoch through discovery, parsing, retries and submission. */
  private suspend fun <T> withPortalOperation(submittedOnReturn: Boolean = false, block: suspend () -> T): T {
    // Prima di tutto: il biglietto che riapre il portale passa dal servizio REST, non dal client di qui.
    ensureRequestsAllowed()
    val enclosing = operationLease.get()
    val expected = expectedAccountLease()
    if (enclosing != null && expected != null && enclosing != expected) {
      throw ClassevivaNetworkException("La sessione è cambiata. Ripeti l'operazione.")
    }
    val lease = enclosing ?: expected ?: sessionStorage.captureAuthSnapshot().lease
    val cookies = operationCookies.get() ?: OperationCookies()
    requireCurrentOperation(lease)
    return withContext(Dispatchers.IO + operationLease.asContextElement(lease) + operationCookies.asContextElement(cookies)) {
      val result = block()
      try {
        requireCurrentOperation(lease)
      } catch (error: ClassevivaNetworkException) {
        if (submittedOnReturn) throw PortalSubmissionUnconfirmedException(error)
        throw error
      }
      result
    }
  }

  private fun requireCurrentOperation(lease: AccountSessionLease = checkNotNull(operationLease.get())) {
    if (!sessionStorage.accountGuard.isCurrent(lease, requireReady = false)) {
      throw ClassevivaNetworkException("La sessione è cambiata. L'operazione precedente è stata annullata.")
    }
    operationCookies.get()?.version?.let { expected ->
      if (expected != cookieVersion) throw ClassevivaNetworkException("L'accesso al portale è cambiato. Ripeti l'operazione.")
      if (operationCookies.get()?.portal != sessionStorage.readAuthSnapshot()?.portal) {
        throw ClassevivaNetworkException("L'accesso al portale è cambiato. Ripeti l'operazione.")
      }
    }
  }

  private fun portalRequest(): Request.Builder {
    val lease = checkNotNull(operationLease.get()) { "Operazione portale assente." }
    requireCurrentOperation(lease)
    val version = synchronized(cookieStore) {
      requireCurrentOperation(lease)
      // Verification uses a private candidate jar. Ordinary operations bind the first session
      // they actually use, and may only advance through their own Set-Cookie responses.
      if (candidateCookies.get() == null && operationCookies.get()?.version == null) {
        checkNotNull(operationCookies.get()).apply {
          version = cookieVersion
          portal = publishedPortalSnapshot
        }
      }
      cookieVersion
    }
    return Request.Builder().tag(PortalRequestAccount::class.java, PortalRequestAccount(lease, version))
  }

  /** Called with cookieStore held; a sibling operation must retain its previous version. */
  private fun advanceCookieVersion() {
    cookieVersion++
    operationCookies.get()?.version = cookieVersion
    operationCookies.get()?.portal = publishedPortalSnapshot
    requestAccount.get()?.let { requestAccount.set(it.copy(cookieVersion = cookieVersion)) }
  }

  // Production uses the same fixed HTTPS origin for transport and cookies. The internal test
  // constructor may route that logical origin through a loopback server without weakening storage.
  private fun cookieUrl(url: HttpUrl): HttpUrl = url.newBuilder()
    .scheme(cookieOrigin.scheme).host(cookieOrigin.host).port(cookieOrigin.port).build()

  private class CookieCandidate(val lease: AccountSessionLease, cookies: List<StoredPortalCookie>) {
    val metadata = cookies.associateBy { "${it.domain.removePrefix(".")}|${it.path}|${it.name}" }.toMutableMap()
  }
  private val candidateCookies = ThreadLocal<CookieCandidate>()

  private val cookieJar = object : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
      val lease = requestLease.get() ?: return
      if (!isPortalOrigin(url) || !sessionStorage.accountGuard.isCurrent(lease, requireReady = false)) return
      val admitted = cookies.mapNotNull { cookie ->
        if (cookie.domain != url.host && !(url.host == "web.spaggiari.eu" && cookie.domain == "spaggiari.eu")) return@mapNotNull null
        cookie.toStoredPortalCookie().let {
          if (cookieOrigin.host != portalOrigin.host && it.domain == portalOrigin.host) it.copy(domain = cookieOrigin.host) else it
        }
      }
      val candidate = candidateCookies.get()
      if (candidate != null && candidate.lease == lease) {
        admitted.forEach { candidate.metadata["${it.domain}|${it.path}|${it.name}"] = it }
        return
      }
      val request = requestAccount.get() ?: return
      val captured: Pair<PortalSessionSnapshot?, Map<String, StoredPortalCookie>> = synchronized(cookieStore) {
        if (cookieAccountLease != lease || cookieVersion != request.cookieVersion) return
        publishedPortalSnapshot to cookieMetadata.toMap()
      }
      if (captured.first != null) {
        val previous = captured.first!!
        val merged = captured.second.toMutableMap().apply {
          admitted.forEach { put("${it.domain}|${it.path}|${it.name}", it) }
        }
        val updated = previous.copy(cookies = merged.values.filter { it.expiresAt?.let { expiry -> expiry > nowEpochMillis() } != false })
        try {
          if (updateCiePortalState(lease, previous.ident, updated, PortalAuthenticationState.READY, previous, enforceExpectedPortal = true)) {
            publishCieCookies(updated, lease, request.cookieVersion)
          } else clearSessionFor(lease, request.cookieVersion)
        } catch (_: Exception) {
          clearSessionFor(lease, request.cookieVersion)
          throw IOException("Impossibile salvare l'accesso protetto al portale.")
        }
        return
      }
      if (sessionStorage.readCurrentSession()?.authMethod == AuthMethod.CIE) return
      synchronized(cookieStore) {
        if (cookieAccountLease != lease || cookieVersion != request.cookieVersion) return
        admitted.forEach { stored -> cookieMetadata["${stored.domain}|${stored.path}|${stored.name}"] = stored }
        cookieStore[cookieOrigin.host] = cookieMetadata.values.mapNotNull { it.toOkHttpCookie(cookieOrigin) }.toMutableList()
        if (admitted.isNotEmpty()) advanceCookieVersion()
      }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
      val lease = requestLease.get() ?: return emptyList()
      if (!sessionStorage.accountGuard.isCurrent(lease, requireReady = false)) return emptyList()
      val target = cookieUrl(url)
      candidateCookies.get()?.takeIf { it.lease == lease }?.let { candidate ->
        return candidate.metadata.values
          .filter { it.expiresAt?.let { expiry -> expiry > nowEpochMillis() } != false }
          .mapNotNull { it.toOkHttpCookie(cookieOrigin) }.filter { it.matches(target) }
      }
      return synchronized(cookieStore) {
        if (requestAccount.get()?.cookieVersion != cookieVersion) throw IOException("L'accesso al portale è cambiato.")
        if (cookieAccountLease != lease) emptyList() else cookieStore[cookieOrigin.host]
          ?.filter { it.expiresAt > nowEpochMillis() && it.matches(target) }.orEmpty()
      }
    }
  }

  private val portalHttpClient = OkHttpClient.Builder()
    .cookieJar(cookieJar)
    .addInterceptor { chain ->
      val account = chain.request().tag(PortalRequestAccount::class.java)
        ?: throw IOException("Contesto dell'operazione portale assente.")
      val lease = account.lease
      if (!sessionStorage.accountGuard.isCurrent(lease, requireReady = false)) throw IOException("La sessione è cambiata.")
      if (candidateCookies.get() == null && account.cookieVersion != cookieVersion) throw IOException("L'accesso al portale è cambiato.")
      val student = chain.request().url.studentInPath()
      val expectedId = portalStudentId ?: sessionStorage.readCurrentSession()?.studentId
      if (student != null && expectedId != null && student != expectedId) {
        throw IOException("Richiesta del portale relativa a un'altra sessione.")
      }
      requestLease.set(lease)
      requestAccount.set(account)
      try { chain.proceed(chain.request()) } finally { requestLease.remove(); requestAccount.remove() }
    }
    .addInterceptor(RequestBrakeInterceptor)
    .addInterceptor(loggingInterceptor)
    .addNetworkInterceptor { chain ->
      val requestUrl = chain.request().url
      val lease = requestLease.get()
      if (lease != null && !sessionStorage.accountGuard.isCurrent(lease, requireReady = false)) throw IOException("La sessione è cambiata.")
      if (!isPortalOrigin(requestUrl)) {
        throw IOException("Redirect del portale verso un'origine non consentita.")
      }
      chain.proceed(chain.request())
    }
    .followRedirects(true)
    .connectTimeout(30, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

  private val portalAssetHttpClient = portalHttpClient.newBuilder()
    .followRedirects(false)
    .followSslRedirects(false)
    .build()

  private fun isPortalOrigin(url: HttpUrl): Boolean =
    url.scheme == portalOrigin.scheme &&
      url.host == portalOrigin.host &&
      url.port == portalOrigin.port

  private fun hasUsablePortalSessionCookie(): Boolean {
    val rootUrl = cookieOrigin.newBuilder().encodedPath("/").query(null).build()
    val now = nowEpochMillis()
    return synchronized(cookieStore) { cookieStore[cookieOrigin.host]?.any { cookie ->
      cookie.expiresAt > now &&
        cookie.matches(rootUrl) &&
        (
          cookie.name.contains("PHPSESSID", ignoreCase = true) ||
            cookie.name.contains("cvv", ignoreCase = true) ||
            cookie.name.contains("sess", ignoreCase = true)
          )
    } == true }
  }

  /**
   * Una sola apertura di sessione alla volta. Con la sezione Compiti letta dalla sincronizzazione in
   * sottofondo, due chiamate contemporanee — il sync e una pagina del portale aperta a mano —
   * facevano due accessi, e il secondo buttava via i cookie del primo mentre questo li usava.
   */
  private val sessionMutex = Mutex()

  /** L'accesso con cui il portale ha detto di no, e quando. Un nuovo accesso ne ha un altro e si riprova. Sotto [sessionMutex]. */
  private var refusedLease: AccountSessionLease? = null
  private var refusedAtEpochMillis = 0L

  /** L'id numerico che le API `w1` del sito vogliono nel percorso, letto da `whoami`. */
  @Volatile
  private var portalStudentId: String? = null

  private suspend fun ensurePortalSession(forceRefresh: Boolean = false) = sessionMutex.withLock {
    val capture = sessionStorage.captureAuthSnapshot()
    val lease = checkNotNull(operationLease.get())
    requireCurrentOperation(lease)
    if (capture.lease != lease) throw ClassevivaNetworkException("La sessione è cambiata.")
    val snapshot = capture.snapshot
    val currentSession = snapshot?.session
    if (currentSession?.authMethod == AuthMethod.CIE) {
      val ident = currentSession.ident ?: throw ClassevivaPortalReauthenticationException()
      if (forceRefresh) {
        val expected = checkNotNull(operationCookies.get())
        if (renewCiePortal(lease, ident, expected.portal)) return@withLock
        if (!updateCiePortalState(lease, ident, null, PortalAuthenticationState.REAUTHENTICATION_REQUIRED,
            expected.portal, enforceExpectedPortal = true)) {
          throw ClassevivaNetworkException("L'accesso al portale è cambiato. Ripeti l'operazione.")
        }
        clearSessionFor(lease, expected.version)
        throw ClassevivaPortalReauthenticationException()
      }
      if (cookieAccountLease == lease && verifiedCieIdent == ident && hasUsablePortalSessionCookie()) return@withLock
      val saved = snapshot.portal?.takeIf { it.ident == ident && it.studentId == currentSession.studentId }
      if (saved == null) {
        if (renewCiePortal(lease, ident, snapshot.portal)) return@withLock
        throw ClassevivaPortalReauthenticationException()
      }
      when (verifyCiePortal(lease, ident, saved.cookies, saved, invalidateRejected = true)) {
        CiePortalVerification.READY -> Unit
        CiePortalVerification.REJECTED -> {
          // The rejection already dropped the saved session: the renewal starts from none.
          if (renewCiePortal(lease, ident, null)) return@withLock
          throw ClassevivaPortalReauthenticationException()
        }
        CiePortalVerification.UNAVAILABLE -> {
          throw ClassevivaNetworkException("Il portale non è al momento raggiungibile. Riprova più tardi.")
        }
      }
      return@withLock
    }
    if (cookieAccountLease != lease) clearSession()
    cookieAccountLease = lease
    if (forceRefresh) {
      synchronized(cookieStore) {
        cookieStore.clear()
        cookieMetadata.clear()
        portalStudentId = null
        publishedPortalSnapshot = null
        advanceCookieVersion()
      }
    }

    if (hasUsablePortalSessionCookie()) return@withLock

    // La password e' la stessa del registro: se li' e' stata rifiutata, qui sarebbero altri due tentativi sbagliati.
    if (snapshot?.authenticationState?.rest == RestAuthenticationState.REAUTHENTICATION_REQUIRED) {
      throw ClassevivaNetworkException("Accesso scaduto. Accedi di nuovo per aggiornare i dati.")
    }
    if (refusedLease == lease && nowEpochMillis() - refusedAtEpochMillis in 0L until RefusedPasswordPauseMillis) {
      throw PortalPasswordRefusedException()
    }
    val credentials = sessionStorage.readStoredCredentials()
      ?: throw ClassevivaNetworkException("Credenziali non disponibili per il portale.")

    withContext(Dispatchers.IO) passwordLogin@ {
      // Due strade, nell'ordine. La prima e' quella che il sito stesso usa dietro al suo form:
      // AuthApi4, che risponde in JSON con `loggedIn` e lascia il cookie. Dal settembre 2026 il
      // portale rimanda chi si presenta come l'app ufficiale all'accesso SPID, su un altro dominio,
      // e il form non arriva mai — il motivo per cui conferme di lettura, giustificazioni e tutto il resto
      // del portale fallivano con "errore di rete".
      // Il form resta come ripiego, ma dopo: il suo successo non si puo' verificare (una password
      // rifiutata risponde 200 con la pagina di login, e il cookie anonimo c'e' gia' dalla GET), e
      // messo prima avrebbe chiuso la porta ad AuthApi con una sessione che non e' di nessuno.
      val api = runCatching { loginWithAuthApi(credentials) }
      requireCurrentOperation(lease)
      if (api.isSuccess && hasUsablePortalSessionCookie()) return@passwordLogin
      // Un no scritto vale per tutte e due le strade: il form manderebbe la stessa password un'altra volta.
      fun stopOnRefusal(error: Throwable?) {
        val refusal = error as? PortalPasswordRefusedException ?: return
        refusedLease = lease
        refusedAtEpochMillis = nowEpochMillis()
        // Il cookie anonimo arrivato con il no non deve sembrare una sessione.
        clearSessionFor(lease)
        throw refusal
      }
      stopOnRefusal(api.exceptionOrNull())
      clearSessionFor(lease)
      requireCurrentOperation(lease)
      cookieAccountLease = lease
      runCatching { loginWithPortalForm(credentials) }.onFailure { formFailure ->
        stopOnRefusal(formFailure)
        // Se falliscono tutte e due, vale il motivo della strada principale quando e' leggibile.
        throw (api.exceptionOrNull() as? ClassevivaNetworkException)
          ?: formFailure
      }
      if (!hasUsablePortalSessionCookie()) {
        throw ClassevivaNetworkException("Il portale non ha creato una sessione valida.")
      }
    }
  }

  /** A failed cookie import leaves the independently verified REST session available. */
  suspend fun importCieCookies(cookieHeader: String, expectedIdent: String): Boolean = withPortalOperation {
    sessionMutex.withLock {
      val capture = sessionStorage.captureAuthSnapshot()
      val names = cookieHeader.split(';').map { it.substringBefore('=').trim() }
      logCieDiag("import: ${names.size} cookie [${names.joinToString(",")}] header=${cookieHeader.length}")
      val snapshot = capture.snapshot ?: return@withLock false.also { logCieDiag("import: no snapshot") }
      val session = snapshot.session ?: return@withLock false.also { logCieDiag("import: no session") }
      if (session.authMethod != AuthMethod.CIE || session.ident != expectedIdent ||
        CieProtocol.studentId(expectedIdent) != session.studentId) {
        logCieDiag("import: session mismatch method=${session.authMethod} identMatch=${session.ident == expectedIdent} " +
          "idMatch=${CieProtocol.studentId(expectedIdent) == session.studentId}")
        return@withLock false
      }
      val lease = checkNotNull(operationLease.get())
      requireCurrentOperation(lease)
      if (capture.lease != lease) return@withLock false.also { logCieDiag("import: lease changed") }
      val cookies = parseCieCookieHeader(cookieHeader, cookieOrigin)
        ?: return@withLock false.also { logCieDiag("import: header rejected duplicates=${names.size - names.distinct().size}") }
      val outcome = verifyCiePortal(lease, expectedIdent, cookies, snapshot.portal, invalidateRejected = false)
      logCieDiag("import: verification $outcome")
      outcome == CiePortalVerification.READY
    }
  }

  /**
   * A CIE account has no password to log in again with, so an expired portal cookie used to mean
   * a new CIE login. The REST session renews itself (spidrf), and from it the portal can be opened
   * again the way the official app does: a one-time ticket from `v1/auth/ticket`, redeemed at
   * `restbridge.php`. The resulting cookies pass the same WHOAMI check as the imported ones.
   */
  private suspend fun renewCiePortal(
    lease: AccountSessionLease,
    ident: String,
    expectedPortal: PortalSessionSnapshot?,
  ): Boolean {
    val ticket = runCatching { ticketSource.ticket() }.getOrNull()
    if (ticket == null) {
      logCieDiag("renew: no ticket")
      return false
    }
    requireCurrentOperation(lease)
    val cookies = redeemPortalTicket(lease, ticket) ?: return false
    val outcome = verifyCiePortal(lease, ident, cookies, expectedPortal, invalidateRejected = false)
    logCieDiag("renew: verification $outcome")
    return outcome == CiePortalVerification.READY
  }

  /** Follows the bridge by hand, inside the portal origin only, into a private cookie jar. */
  private fun redeemPortalTicket(lease: AccountSessionLease, ticket: String): List<StoredPortalCookie>? {
    val candidate = CookieCandidate(lease, emptyList())
    val hops = mutableListOf<String>()
    candidateCookies.set(candidate)
    try {
      // The ticket arrives already percent-encoded (it contains '%'): it travels as issued.
      var url = portalOrigin.newBuilder().encodedPath(PortalRestBridgePath).query(null)
        .addEncodedQueryParameter("t", ticket).build()
      for (hop in 0 until 6) {
        val next = portalAssetHttpClient.newCall(
          portalRequest().url(url).header("User-Agent", PortalUserAgent).build(),
        ).execute().use { response ->
          hops += "${response.code}:${url.encodedPath.take(64)}"
          if (!response.isSuccessful && !response.isRedirect) {
            // The error page's title only (a generic server message, never a value of ours).
            val title = runCatching { response.peekBody(64_000).string() }.getOrDefault("")
              .let { Regex("<title>([^<]{0,80})</title>", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
              ?.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }?.trim()
            if (!title.isNullOrEmpty()) hops += "titolo:$title"
          }
          if (response.isRedirect) response.header("Location")?.let(url::resolve) else null
        } ?: break
        if (!isPortalOrigin(next)) {
          hops += "fuori:" + next.host.filter { it.isLetterOrDigit() || it == '.' || it == '-' }.take(64)
          break
        }
        url = next
      }
    } catch (error: Exception) {
      hops += error.javaClass.simpleName
    } finally {
      candidateCookies.remove()
    }
    val cookies = candidate.metadata.values.filter { it.expiresAt?.let { expiry -> expiry > nowEpochMillis() } != false }
    logCieDiag("bridge: ${hops.joinToString(" > ")} cookies=[${cookies.map { it.name }.distinct().joinToString(",")}]")
    return cookies.takeIf { it.isNotEmpty() }
  }

  /** In-memory cookies become usable only after their complete verified snapshot is durable. */
  private fun publishCieCookies(snapshot: PortalSessionSnapshot, lease: AccountSessionLease, expectedVersion: Long? = null) {
    synchronized(cookieStore) {
      if (!sessionStorage.accountGuard.isCurrent(lease, requireReady = false)) return
      if (expectedVersion != null && cookieVersion != expectedVersion) return
      cookieStore.clear()
      cookieMetadata.clear()
      snapshot.cookies.forEach { stored -> stored.toOkHttpCookie(cookieOrigin)?.let { cookie ->
        cookieMetadata[cookie.storageKey()] = stored
      } }
      cookieStore[cookieOrigin.host] = cookieMetadata.values.mapNotNull { it.toOkHttpCookie(cookieOrigin) }.toMutableList()
      cookieAccountLease = lease
      verifiedCieIdent = snapshot.ident
      portalStudentId = snapshot.portalRouteId
      publishedPortalSnapshot = snapshot
      advanceCookieVersion()
    }
  }

  private enum class CiePortalVerification { READY, REJECTED, UNAVAILABLE }

  private fun verifyCiePortal(
    lease: AccountSessionLease,
    expectedIdent: String,
    cookies: List<StoredPortalCookie>,
    expectedPortal: PortalSessionSnapshot?,
    invalidateRejected: Boolean,
  ): CiePortalVerification {
    val expectedVersion = synchronized(cookieStore) {
      requireCurrentOperation(lease)
      checkNotNull(operationCookies.get()).apply {
        version = cookieVersion
        portal = expectedPortal
      }
      cookieVersion
    }
    requireCurrentOperation(lease)
    fun rejected(): CiePortalVerification {
      if (invalidateRejected) {
        if (!updateCiePortalState(lease, expectedIdent, null, PortalAuthenticationState.REAUTHENTICATION_REQUIRED,
            expectedPortal, enforceExpectedPortal = true)) {
          throw ClassevivaNetworkException("L'accesso al portale è cambiato. Ripeti l'operazione.")
        }
        clearSessionFor(lease, expectedVersion)
      }
      return CiePortalVerification.REJECTED
    }
    val candidate = CookieCandidate(lease, cookies)
    candidateCookies.set(candidate)
    val attempt = try { getPortalRestJson(WhoAmIPath, "portal-whoami") } finally { candidateCookies.remove() }
    // Both the in-memory jar and durable snapshot may have rotated during WHOAMI.
    // A candidate never owns a newer session merely because its account epoch still matches.
    requireCurrentOperation(lease)
    val result = when (attempt) {
      is PortalRestAttempt.Success -> attempt
      is PortalRestAttempt.Failure -> {
        logCieDiag("whoami: failure rejected=${attempt.sessionRejected} ${attempt.error.javaClass.simpleName}: ${attempt.error.message}")
        return if (attempt.sessionRejected) rejected() else CiePortalVerification.UNAVAILABLE
      }
    }
    logCieDiag("whoami: ${result.code} ${result.contentType} shape=${jsonShape(result.payload)}")
    val identity = parseCiePortalIdentity(result.payload, expectedIdent)
      ?: return rejected().also { logCieDiag("whoami: identity not parsed") }
    if (identity.ident != expectedIdent) return rejected().also { logCieDiag("whoami: other identity") }
    if (!sessionStorage.accountGuard.isCurrent(lease, requireReady = false)) return CiePortalVerification.UNAVAILABLE
    val studentId = CieProtocol.studentId(expectedIdent) ?: return rejected()
    val verified = PortalSessionSnapshot(identity.ident, studentId, identity.routeId,
      candidate.metadata.values.filter { it.expiresAt?.let { expiry -> expiry > nowEpochMillis() } != false })
    return try {
      if (!updateCiePortalState(lease, expectedIdent, verified, PortalAuthenticationState.READY,
          expectedPortal, enforceExpectedPortal = true)) return CiePortalVerification.UNAVAILABLE
      publishCieCookies(verified, lease, expectedVersion)
      CiePortalVerification.READY
    } catch (_: Exception) {
      CiePortalVerification.UNAVAILABLE
    }
  }

  private fun updateCiePortalState(
    lease: AccountSessionLease,
    ident: String,
    portal: PortalSessionSnapshot?,
    state: PortalAuthenticationState,
    expectedPortal: PortalSessionSnapshot? = null,
    enforceExpectedPortal: Boolean = false,
  ): Boolean {
    repeat(3) {
      val latest = sessionStorage.readAuthSnapshot() ?: return false
      val session = latest.session
      if (enforceExpectedPortal && latest.portal != expectedPortal) return false
      if (session?.authMethod != AuthMethod.CIE || session.ident != ident) return false
      if (sessionStorage.compareAndSetAuthSnapshot(
          latest,
          latest.copy(portal = portal, authenticationState = latest.authenticationState.copy(portal = state)),
          lease,
        )) return true
    }
    return false
  }

  private fun loginWithPortalForm(credentials: StoredCredentials) {
    val loginHtml = portalHttpClient.newCall(
      portalRequest()
        .url(portalLoginUrl)
        .header("User-Agent", PortalUserAgent)
        .build()
    ).execute().use { loginPageResponse ->
      if (!loginPageResponse.isSuccessful || !isPortalOrigin(loginPageResponse.request.url)) {
        throw ClassevivaNetworkException("Pagina di login portale non raggiungibile.")
      }
      loginPageResponse.body?.string()
        ?: throw ClassevivaNetworkException("Pagina di login portale non raggiungibile.")
    }

    val doc = Jsoup.parse(loginHtml, portalLoginUrl)
    // Il form con la password, non il primo: la pagina di login del browser apre con quello della
    // lingua, e mandare le credenziali li' non autentica niente.
    val form = doc.select("form").firstOrNull { candidate ->
      candidate.selectFirst("input[type=password], input[name=password]") != null
    } ?: throw ClassevivaNetworkException("Form di login portale non trovato.")

    val formAction = form.absUrl("action").takeIf(String::isNotBlank) ?: portalLoginUrl
    val formActionUrl = formAction.toHttpUrlOrNull()
      ?.takeIf(::isPortalOrigin)
      ?: throw ClassevivaNetworkException("Form di login esterno al portale Classeviva.")

    val formBody = FormBody.Builder()
    form.select("input[type=hidden]").forEach { input ->
      val name = input.attr("name").takeIf(String::isNotBlank) ?: return@forEach
      formBody.add(name, input.attr("value"))
    }
    val usernameField = findLoginField(form, listOf("login", "user", "uid")) ?: "login"
    val passwordField = findLoginField(form, listOf("password", "pass")) ?: "password"
    formBody.add(usernameField, credentials.username)
    formBody.add(passwordField, credentials.password)

    portalHttpClient.newCall(
      portalRequest()
        .url(formActionUrl)
        .header("User-Agent", PortalUserAgent)
        .post(formBody.build())
        .build()
    ).execute().use { loginResponse ->
      if (loginResponse.code == 401) throw PortalPasswordRefusedException()
      if (!loginResponse.isSuccessful || !isPortalOrigin(loginResponse.request.url)) {
        throw ClassevivaNetworkException("Accesso al portale non riuscito (${loginResponse.code}).")
      }
    }
  }

  /**
   * L'accesso che fa il sito: `AuthApi4.php?a=aLoginPwd` con codice utente e password, risposta in
   * JSON con `loggedIn`, e il cookie di sessione nel cookie jar del portale.
   */
  private fun loginWithAuthApi(credentials: StoredCredentials) {
    val url = portalOrigin.newBuilder()
      .encodedPath(PortalAuthApiPath)
      .encodedQuery(PortalAuthApiLoginQuery)
      .build()
    val body = FormBody.Builder()
      .add("cid", "")
      .add("uid", credentials.username)
      .add("pwd", credentials.password)
      .add("pin", "")
      .add("target", "")
      .build()
    portalHttpClient.newCall(
      portalRequest()
        .url(url)
        .header("User-Agent", PortalUserAgent)
        .header("X-Requested-With", "XMLHttpRequest")
        .post(body)
        .build()
    ).execute().use { response ->
      if (response.code == 401) throw PortalPasswordRefusedException()
      val payload = response.body?.string().orEmpty()
      if (PortalRefusedPattern.containsMatchIn(payload)) throw PortalPasswordRefusedException()
      if (!response.isSuccessful) {
        throw ClassevivaNetworkException("Accesso al portale non riuscito (${response.code}).")
      }
      if (PortalLoggedInPattern.containsMatchIn(payload)) return
      throw ClassevivaNetworkException("Il portale ha rifiutato l'accesso.")
    }
  }

  suspend fun openSchoolReport(
    viewUrl: String?,
    confirmUrl: String?,
  ): NetworkDocumentStream = withPortalOperation {
    val suppliedCandidates = listOfNotNull(viewUrl, confirmUrl)
      .mapNotNull { value -> value.trim().takeIf(String::isNotBlank) }
      .distinct()
    val candidates = suppliedCandidates.mapNotNull { value ->
      value.toHttpUrlOrNull()
        ?.takeIf(::isPortalOrigin)
    }
    if (candidates.isEmpty()) {
      val message = if (suppliedCandidates.isEmpty()) {
        "URL pagella non disponibile."
      } else {
        "URL pagella esterno o non valido."
      }
      throw ClassevivaNetworkException(message)
    }
    ensurePortalSession()

    var lastFailure: ClassevivaNetworkException? = null
    for (pass in 0..1) {
      var sessionRejected = false
      candidates.forEach { targetUrl ->
        when (val result = tryOpenSchoolReport(targetUrl)) {
          is SchoolReportAttempt.Success -> return@withPortalOperation result.stream
          is SchoolReportAttempt.Failure -> {
            lastFailure = result.error
            sessionRejected = sessionRejected || result.sessionRejected
          }
        }
      }
      if (pass == 0 && sessionRejected) {
        ensurePortalSession(forceRefresh = true)
      } else {
        break
      }
    }
    throw lastFailure ?: ClassevivaNetworkException("Il portale non ha reso disponibile la pagella.")
  }

  private fun tryOpenSchoolReport(targetUrl: HttpUrl): SchoolReportAttempt {
    val response = runCatching {
      portalAssetHttpClient.newCall(
        portalRequest()
          .url(targetUrl)
          .header("User-Agent", PortalUserAgent)
          .build(),
      ).execute()
    }.getOrElse { error ->
      return SchoolReportAttempt.Failure(
        ClassevivaNetworkException("Download pagella non riuscito.", error),
      )
    }

    val redirectLocation = response.header("Location")?.let { location ->
      targetUrl.resolve(location)
    }
    if (response.isRedirect) {
      val sessionRejected = redirectLocation?.encodedPath?.contains("login", ignoreCase = true) == true
      response.close()
      return SchoolReportAttempt.Failure(
        error = ClassevivaNetworkException("Il portale ha restituito un redirect invece della pagella."),
        sessionRejected = sessionRejected,
      )
    }
    if (!response.isSuccessful || !isPortalOrigin(response.request.url)) {
      val code = response.code
      val sessionRejected = code == 401 || code == 403
      response.close()
      return SchoolReportAttempt.Failure(
        error = ClassevivaNetworkException("Il portale non ha reso disponibile la pagella ($code)."),
        sessionRejected = sessionRejected,
      )
    }

    val body = response.body
    if (body == null || body.contentLength() == 0L) {
      response.close()
      return SchoolReportAttempt.Failure(
        ClassevivaNetworkException("Il portale ha restituito una pagella vuota."),
      )
    }
    val mimeType = body.contentType()?.toString()?.substringBefore(';')?.trim()?.lowercase()
    val preview = runCatching { response.peekBody(8_192).string() }.getOrDefault("")
    val htmlResponse = mimeType == "text/html" ||
      mimeType == "application/xhtml+xml" ||
      looksLikeHtml(preview)
    if (htmlResponse) {
      val sessionRejected = looksLikeLoginPage(preview) ||
        response.request.url.encodedPath.contains("login", ignoreCase = true)
      response.close()
      return SchoolReportAttempt.Failure(
        error = ClassevivaNetworkException("Il portale ha restituito una pagina HTML invece della pagella."),
        sessionRejected = sessionRejected,
      )
    }

    return SchoolReportAttempt.Success(
      NetworkDocumentStream(
        body = body,
        fileName = contentDispositionFileName(response.header("Content-Disposition"))
          ?: targetUrl.pathSegments.lastOrNull()?.takeIf(String::isNotBlank),
        mimeType = mimeType,
      ),
    )
  }

  private fun looksLikeHtml(value: String): Boolean {
    val normalized = value.trimStart().lowercase()
    return normalized.startsWith("<!doctype html") ||
      normalized.startsWith("<html") ||
      normalized.startsWith("<head") ||
      normalized.startsWith("<body") ||
      normalized.startsWith("<form")
  }

  private fun looksLikeLoginPage(value: String): Boolean {
    val normalized = value.lowercase()
    return looksLikeHtml(value) &&
      (normalized.contains("type=\"password\"") ||
        normalized.contains("type='password'") ||
        normalized.contains("name=\"password\"") ||
        normalized.contains("name='password'") ||
        normalized.contains("login"))
  }

  private sealed interface SchoolReportAttempt {
    data class Success(val stream: NetworkDocumentStream) : SchoolReportAttempt

    data class Failure(
      val error: ClassevivaNetworkException,
      val sessionRejected: Boolean = false,
    ) : SchoolReportAttempt
  }

  /**
   * La sezione Compiti con la sessione del sito, come la legge l'app ufficiale.
   *
   * Due passaggi come per la pagella: un cookie che il portale ha gia' dimenticato sembra valido
   * finche' non lo si usa, quindi il rifiuto si riconosce dalla risposta e si rientra una volta.
   * L'id da mettere nel percorso viene da `whoami`; se non si legge, vale quello della sessione REST.
   */
  suspend fun getHomeworksIndex(fallbackStudentId: String?): List<Homework> = withPortalOperation {
    ensureHomeworksPortalSession()
    var lastFailure: ClassevivaNetworkException? = null
    for (pass in 0..1) {
      val studentId = portalStudentId ?: resolvePortalStudentId()
        ?: fallbackStudentId.takeUnless { sessionStorage.readCurrentSession()?.authMethod == AuthMethod.CIE }
        ?: throw ClassevivaNetworkException("Studente non identificato per la sezione Compiti.")
      when (val result = getPortalRestJson(homeworksIndexPath(studentId), route = "portal")) {
        is PortalRestAttempt.Success -> {
          val homeworks = normalizeHomeworkIndex(result.payload)
          logHomeworksIndexAttempt("portal", result.code, result.contentType, homeworks.size)
          return@withPortalOperation homeworks
        }
        is PortalRestAttempt.Failure -> {
          lastFailure = result.error
          if (pass == 0 && result.sessionRejected) {
            ensureHomeworksPortalSession(forceRefresh = true)
          } else {
            break
          }
        }
      }
    }
    throw lastFailure ?: ClassevivaNetworkException("La sezione Compiti non è raggiungibile.")
  }

  /**
   * L'accesso al portale per la sezione Compiti, con il motivo nel log quando non riesce: senza, un
   * accesso rifiutato non lasciava traccia e nel log si vedeva solo il ripiego sul token.
   */
  private suspend fun ensureHomeworksPortalSession(forceRefresh: Boolean = false) {
    try {
      ensurePortalSession(forceRefresh)
    } catch (error: Exception) {
      logHomeworksIndexFailure("portal-login", error)
      throw error
    }
  }

  private fun resolvePortalStudentId(): String? {
    val result = getPortalRestJson(WhoAmIPath, route = "portal-whoami") as? PortalRestAttempt.Success
      ?: return null
    requireCurrentOperation()
    if (sessionStorage.readCurrentSession()?.authMethod == AuthMethod.CIE) {
      val ident = sessionStorage.readCurrentSession()?.ident ?: return null
      val identity = parseCiePortalIdentity(result.payload, ident)?.takeIf { it.ident == ident } ?: return null
      return identity.routeId.also { portalStudentId = it }
    }
    return parseWhoAmIStudentId(result.payload)?.also { portalStudentId = it }
  }

  /**
   * Una GET alle API `/rest/w1` del sito, con i cookie del portale.
   *
   * Senza seguire i rimandi: una risposta che porta altrove, qui, e' sempre il login, e seguirla
   * restituirebbe una pagina HTML con codice 200.
   */
  private fun getPortalRestJson(path: String, route: String): PortalRestAttempt {
    val url = portalOrigin.newBuilder().encodedPath(path).query(null).build()
    val response = runCatching {
      portalAssetHttpClient.newCall(
        portalRequest()
          .url(url)
          .header("User-Agent", PortalUserAgent)
          .header("Accept", "application/json")
          .header("X-Requested-With", "XMLHttpRequest")
          .build(),
      ).execute()
    }.getOrElse { error ->
      return PortalRestAttempt.Failure(ClassevivaNetworkException("Errore di rete verso il registro.", error))
    }
    return response.use {
      val code = response.code
      val contentType = response.body?.contentType()?.toString()
      val text = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
      val failure: PortalRestAttempt.Failure? = when {
        response.isRedirect -> PortalRestAttempt.Failure(
          ClassevivaNetworkException("Il registro ha rimandato all'accesso."),
          sessionRejected = true,
        )
        code == 401 || code == 403 -> PortalRestAttempt.Failure(
          ClassevivaNetworkException("Il registro ha rifiutato la sessione del portale ($code)."),
          sessionRejected = true,
        )
        !response.isSuccessful -> PortalRestAttempt.Failure(
          ClassevivaNetworkException("Il registro ha risposto con $code."),
        )
        !looksLikeJsonPayload(text) -> PortalRestAttempt.Failure(
          ClassevivaNetworkException("Il registro ha risposto con una pagina invece che con dati."),
          sessionRejected = looksLikeLoginPage(text),
        )
        else -> null
      }
      if (failure != null) {
        logHomeworksIndexAttempt(route, code, contentType, null)
        return@use failure
      }
      runCatching { Json.parseToJsonElement(text) }
        .map { payload -> PortalRestAttempt.Success(payload, code, contentType) as PortalRestAttempt }
        .getOrElse { cause ->
          logHomeworksIndexAttempt(route, code, contentType, null)
          PortalRestAttempt.Failure(ClassevivaNetworkException("Dati del registro non leggibili.", cause))
        }
    }
  }

  private sealed interface PortalRestAttempt {
    data class Success(val payload: JsonElement, val code: Int, val contentType: String?) : PortalRestAttempt

    data class Failure(
      val error: ClassevivaNetworkException,
      val sessionRejected: Boolean = false,
    ) : PortalRestAttempt
  }

  private suspend fun submitPortalAction(
    pageUrl: String,
    formKeywords: List<String>,
    textValue: String? = null,
    fileAttachment: AttachmentPayload? = null,
    target: SchoolForm?,
  ): Unit = withPortalOperation(submittedOnReturn = target != null) {
    val homework = target == null
    if (homework) ensurePortalSession() else checkingPortalLimit { ensurePortalSession() }

    val page = portalRequest().url(pageUrl).header("User-Agent", PortalUserAgent).build()
    val doc = portalHttpClient.newCall(page).execute().use { response ->
      if (!homework && response.code == TooManyRequestsCode) throw rateLimited({ response.header(it) })
      if (!homework && (!response.isSuccessful || response.request.url.encodedPath.contains("login", true))) {
        throw ClassevivaNetworkException("Non riesco ad aprire il modulo di ClasseViva.")
      }
      Jsoup.parse(response.body?.string().orEmpty(), response.request.url.toString())
    }
    val kind = if (fileAttachment != null || target == null) "file" else "testo"
    val buttons = doc.select(".rispondi_$kind[relazione_id]")
    val links = doc.select("a[href]").toList().filter { link ->
      formKeywords.any { (link.text() + " " + link.attr("href")).contains(it, true) }
    }.map { it.absUrl("href") }.filter { it.isNotBlank() }

    // I Compiti conservano la prima scelta del portale, compreso il ripiego sul collegamento.
    if (target == null) {
      val post = buttons.firstOrNull()?.let { noticeboardPost(it, kind, textValue, fileAttachment) }
        ?: doc.formPosts(matchingForms(doc, formKeywords).take(1), formKeywords, textValue, fileAttachment != null, homework = true).firstOrNull()?.second
      val url = post?.url ?: links.firstOrNull()
        ?: throw ClassevivaNetworkException("Dall'app non è riuscito: prova sul sito di ClasseViva.")
      val request = portalRequest().url(url).header("User-Agent", PortalUserAgent)
      if (post != null) request.post(post.body(fileAttachment, homework = true))
      executePortalRequest(request.build())
      return@withPortalOperation
    }

    val bare = textValue == null && fileAttachment == null
    // «Carica» puo' essere la foto del profilo: anche per un file della Bacheca il modulo deve dire che e' una risposta.
    val forms = doc.select("form").toList().filter { it.isFor(if (target.absenceId != null) JustifyWords else ReplyWords, bare) }
    // Come nella 8.0.1 il pulsante della Bacheca, anche se e' un link, vale piu' dei moduli della pagina.
    val posts = (if (target.absenceId != null) emptyList() else buttons.mapNotNull { button ->
      noticeboardPost(button, kind, textValue, fileAttachment)?.let { button to it }
    }).ifEmpty { doc.formPosts(forms, formKeywords, textValue, fileAttachment != null) }
    val recipient = Recipient(target, pageUrl, doc.location(), portalStudentId, textValue)
    if (recipient.elsewhere) throw CompleteOnSite(portalLoginUrl)
    val post = recipient.choose(posts)
      ?: throw CompleteOnSite(listOfNotNull(if (forms.isEmpty()) recipient.link(links) else null, pageUrl)
        .firstOrNull { it.toHttpUrlOrNull()?.let(::isPortalOrigin) == true } ?: portalLoginUrl)
    val body = post.body(fileAttachment, homework = false)
    target.beforePost()
    submitSchoolForm(post.url, body)
  }

  suspend fun justifyAbsence(
    justifyUrl: String?,
    detailUrl: String?,
    reasonText: String?,
    fileAttachment: AttachmentPayload? = null,
    target: SchoolForm,
  ) {
    val targetUrl = justifyUrl ?: detailUrl
      ?: throw ClassevivaNetworkException("URL giustificazione assenza non disponibile.")
    submitPortalAction(targetUrl, JustifyWords.toList(), reasonText, fileAttachment, target)
  }

  suspend fun replyNoticeboard(replyUrl: String, text: String, target: SchoolForm) =
    submitPortalAction(replyUrl, ReplyWords.toList(), text, target = target)

  suspend fun uploadNoticeboard(uploadUrl: String, attachment: AttachmentPayload, target: SchoolForm) =
    submitPortalAction(uploadUrl, listOf("carica", "upload", "allega", "file"), fileAttachment = attachment, target = target)

  suspend fun submitHomework(submitUrl: String, text: String?, attachment: AttachmentPayload?) =
    submitPortalAction(
      pageUrl = submitUrl,
      formKeywords = listOf("consegna", "restituisci", "invia", "carica", "upload"),
      textValue = text,
      fileAttachment = attachment,
      target = null,
    )

  suspend fun getNoticeboardDetail(pageUrl: String, downloads: Set<String> = emptySet()): PortalNoticeboardDetail? = withPortalOperation {
    checkingPortalLimit { ensurePortalSession() }
    val response = portalHttpClient.newCall(
      portalRequest().url(pageUrl).header("User-Agent", PortalUserAgent).build()
    ).execute()
    val html = response.use {
      if (it.code == TooManyRequestsCode) throw rateLimited({ name -> it.header(name) })
      it.body?.string()
    } ?: return@withPortalOperation null
    val responseUrl = response.request.url.toString()
    val doc = Jsoup.parse(html, responseUrl)
    doc.select("script, style, nav, header, footer").remove()
    val content = listOf(
      ".comunicazione",
      ".notice",
      ".cnt",
      ".content",
      "article",
      "main",
      "body",
    ).firstNotNullOfOrNull { selector ->
      doc.selectFirst(selector)?.text()?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.length > 20 }
    }
    fun hasButton(kind: String) = doc.selectFirst(".rispondi_$kind[relazione_id]") != null
    PortalNoticeboardDetail(
      content = content,
      acknowledgeUrl = findNoticeboardActionUrl(doc, listOf("conferma", "presa", "visione", "sign", "firma", "ack"))
        ?: responseUrl.takeIf { hasButton("conferma") || hasButton("bottone") },
      replyUrl = findNoticeboardActionUrl(doc, listOf("rispondi", "risposta", "reply"), downloads)
        ?: responseUrl.takeIf { hasButton("testo") },
      joinUrl = findNoticeboardActionUrl(doc, listOf("adesione", "aderisci", "join", "partecipa"))
        ?: responseUrl.takeIf { hasButton("bottone") },
      fileUploadUrl = findNoticeboardActionUrl(doc, listOf("carica", "upload", "allega", "file"), downloads)
        ?: responseUrl.takeIf { hasButton("file") },
    )
  }

  fun getSessionCookies(): List<PortalCookieDto> {
    return synchronized(cookieStore) {
      val lease = cookieAccountLease ?: return@synchronized emptyList()
      if (!sessionStorage.accountGuard.isCurrent(lease, requireReady = false)) return@synchronized emptyList()
      cookieStore["web.spaggiari.eu"]?.map { PortalCookieDto(name = it.name, value = it.value) }.orEmpty()
    }
  }

  private fun clearSessionFor(lease: AccountSessionLease, expectedVersion: Long? = null) {
    synchronized(cookieStore) {
      if (cookieAccountLease != lease || (expectedVersion != null && cookieVersion != expectedVersion)) return
      clearSession()
    }
  }

  fun clearSession() {
    synchronized(cookieStore) {
      cookieStore.clear()
      cookieMetadata.clear()
      cookieAccountLease = null
      verifiedCieIdent = null
      portalStudentId = null
      publishedPortalSnapshot = null
      advanceCookieVersion()
    }
  }

  private fun matchingForms(doc: Document, keywords: List<String>): List<Element> = doc.select("form").toList().filter { form ->
      val inputNames = form.select("input, textarea, select, button")
        .joinToString(" ") { "${it.attr("name")} ${it.attr("id")} ${it.attr("value")} ${it.attr("placeholder")}" }
      val text = (form.text() + " " + form.attr("action") + " " + inputNames).lowercase()
      keywords.any { text.contains(it) }
    }

  private fun findNoticeboardActionUrl(doc: Document, keywords: List<String>, skip: Set<String> = emptySet()): String? =
    doc.select("a[href], form[action], button[formaction], input[formaction]").firstNotNullOfOrNull { element ->
      val text = element.text() + " " + listOf("value", "title", "aria-label", "href", "action", "formaction").joinToString(" ") { element.attr(it) }
      if (keywords.none { text.contains(it, true) }) null
      else listOf("href", "action", "formaction").firstNotNullOfOrNull { element.absUrl(it).takeIf { url -> url.isNotBlank() && url !in skip } }
    }

  private fun noticeboardPost(button: Element, kind: String, text: String?, file: AttachmentPayload?): FormPost? {
    val relation = button.attr("relazione_id").takeIf(String::isNotBlank) ?: return null
    val fields = mutableListOf("action" to "insert_risposta_$kind", "relazione_id" to relation)
    if (text != null && file == null) fields += "testo_risposta" to text
    val url = portalOrigin.newBuilder().encodedPath(PortalNoticeboardPath).query(null).build().toString()
    return FormPost(url, fields, if (file == null) null else "file_risposta")
  }

  private fun Document.formPosts(
    forms: List<Element>, keywords: List<String>, text: String?, file: Boolean, homework: Boolean = false,
  ): List<Pair<Element, FormPost>> {
    val selector = if (file) "input:not([type=file]), textarea, select" else "input, textarea, select"
    val controls = forms.associateWith { form ->
      form.select(selector).toList().filter { it.attr("name").isNotBlank() && (homework ||
        !it.`is`("[type=checkbox]:not([checked]), [type=radio]:not([checked])")) }
    }
    fun historical(field: Element) = keywords.any {
      field.attr("name").lowercase().contains(it) || file && field.attr("placeholder").lowercase().contains(it)
    }
    fun filledId(field: Element) = field.isId() && field.formValue().isNotBlank()
    fun writable(field: Element) = !filledId(field) &&
      (field.`is`("textarea, select, input:not([type]), input[type=text], input[type=search]") ||
        field.`is`("input[type=hidden]") && field.`val`().isEmpty())
    return controls.mapNotNull { (form, fields) ->
      val preferred = if (homework || text == null) emptyList() else fields.filter { historical(it) && writable(it) }
      val fileName = if (!file) null else {
        form.selectFirst("input[type=file][name]")?.attr("name")?.takeIf(String::isNotBlank)
          ?: if (homework) "file" else return@mapNotNull null
      }
      val recipients = when {
        text == null -> emptyList()
        homework -> fields.filter(::historical)
        preferred.isNotEmpty() -> preferred
        else -> {
          val inputs = fields.filter { writable(it) && !it.`is`("select, [type=hidden]") }
          val only = inputs.singleOrNull { it.tagName() == "textarea" } ?: inputs.singleOrNull {
            it.attr("name").lowercase() in setOf("motivo", "motivazione", "reason", "testo", "message", "response")
          }
          if (only != null) listOf(only) else fields.filter { historical(it) && !filledId(it) }
        }
      }
      if (!homework && text != null && recipients.isEmpty()) return@mapNotNull null
      val values = fields.map { it.attr("name") to if (text != null && it in recipients) text else if (homework) it.`val`() else it.formValue() }
      form to FormPost(form.absUrl("action").ifBlank { location() }, values, fileName)
    }
  }

  private fun FormPost.body(file: AttachmentPayload?, homework: Boolean): RequestBody {
    if (file == null) return FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
    val bytes = if (homework) Base64.decode(file.base64Content, Base64.DEFAULT) else java.util.Base64.getDecoder().decode(file.base64Content)
    val mediaType = (file.mimeType ?: "application/octet-stream").toMediaType()
    return MultipartBody.Builder().setType(MultipartBody.FORM).apply {
      fields.forEach { (k, v) -> addFormDataPart(k, v) }
      addFormDataPart(checkNotNull(fileName), file.fileName, bytes.toRequestBody(mediaType))
    }.build()
  }

  private fun submitSchoolForm(url: String, body: RequestBody) {
    val request = portalRequest().url(url).header("User-Agent", PortalUserAgent).post(SingleSubmission(body)).build()
    try {
      portalHttpClient.newCall(request).execute().use { response ->
        if (response.code == TooManyRequestsCode) {
          val limit = rateLimited({ response.header(it) })
          if (response.request.method != "POST") throw PortalSubmissionUnconfirmedException(limit)
          throw limit
        }
        if (response.code in 400..499 && response.code != 408 && response.request.method == "POST") {
          throw ClassevivaNetworkException("Il portale Classeviva ha rifiutato l'azione (${response.code}).")
        }
        val finalUrl = response.request.url
        if (!response.isSuccessful || !isPortalOrigin(finalUrl) || finalUrl.encodedPath.contains("login", ignoreCase = true)) {
          throw PortalSubmissionUnconfirmedException()
        }
        val text = response.body?.string().orEmpty().trim()
        if ('<' in text && Jsoup.parse(text).selectFirst("input[type=password], input[name=password]") != null) throw PortalSubmissionUnconfirmedException()
        val result = runCatching { Json.parseToJsonElement(text).obj() }.getOrNull()
        if (text.lowercase() in setOf("false", "ko", "error", "errore") || result?.reportsFailure() == true) {
          if (response.request.method != "POST") throw PortalSubmissionUnconfirmedException()
          throw ClassevivaNetworkException("Il registro ha rifiutato l'invio.")
        }
      }
    } catch (error: ClassevivaNetworkException) {
      throw error
    } catch (error: IOException) {
      throw PortalSubmissionUnconfirmedException(error)
    }
  }

  private fun executePortalRequest(request: Request) {
    portalHttpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        throw ClassevivaNetworkException("Il portale Classeviva ha rifiutato l'azione (${response.code}).")
      }
      val finalUrl = response.request.url
      val finalHost = finalUrl.host.lowercase()
      val finalPath = finalUrl.encodedPath.lowercase()
      if (finalHost != "web.spaggiari.eu" || "login" in finalPath) {
        throw ClassevivaNetworkException("Sessione portale scaduta o non valida.")
      }
    }
  }

private fun findLoginField(form: Element, candidates: List<String>): String? {
    for (candidate in candidates) {
      val input = form.selectFirst("input[name*=$candidate], input[id*=$candidate]")
      if (input != null) return input.attr("name").takeIf(String::isNotBlank) ?: input.attr("id")
    }
    return null
  }
}

private fun contentDispositionFileName(value: String?): String? {
  val header = value?.takeIf(String::isNotBlank) ?: return null
  val encoded = Regex("""filename\*\s*=\s*UTF-8''([^;]+)""", RegexOption.IGNORE_CASE)
    .find(header)
    ?.groupValues
    ?.getOrNull(1)
  if (!encoded.isNullOrBlank()) {
    return runCatching {
      URLDecoder.decode(encoded.trim(), StandardCharsets.UTF_8.name())
    }.getOrNull()?.takeIf(String::isNotBlank)
  }
  return Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE)
    .find(header)
    ?.groupValues
    ?.getOrNull(1)
    ?.trim()
    ?.takeIf(String::isNotBlank)
}
