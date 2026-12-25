package dev.antigravity.classevivaexpressive.core.network.client

import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.StoredAuthSnapshot
import dev.antigravity.classevivaexpressive.core.datastore.StoredCredentials
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Il rinnovo di chi entra con utente e password, quando la password non vale piu'. */
class PasswordRenewalNetworkTest {
  private lateinit var server: MockWebServer
  private lateinit var storage: SessionStore
  private lateinit var persistence: NetworkMemorySessionPersistence
  private lateinit var manager: ApiSessionManager
  private lateinit var rest: ClassevivaRestClient

  /** Il registro finto: ogni dato e ogni controllo del token rispondono 401, il login quello che dice la prova. */
  private val paths = CopyOnWriteArrayList<String>()
  private var login: () -> MockResponse = { MockResponse().setResponseCode(500) }
  private var data: () -> MockResponse = { MockResponse().setResponseCode(401) }

  @Before fun setUp() {
    server = MockWebServer().also { it.start() }
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        paths += request.path.orEmpty()
        return when (request.path) {
          "/rest/v1/auth/login" -> login()
          "/rest/v1/auth/status" -> MockResponse().setResponseCode(401)
          else -> data()
        }
      }
    }
    persistence = NetworkMemorySessionPersistence()
    storage = memorySessionStore(passwordSnapshot(), persistence)
    val policy = RestOriginPolicy.fromBaseUrl(server.url("/rest/"))
    val headers = ClassevivaHeadersInterceptor(policy)
    val gson = GsonConverterFactory.create()
    val auth = Retrofit.Builder().baseUrl(server.url("/rest/"))
      .client(NetworkModule.provideAuthHttpClient(HttpLoggingInterceptor(), headers))
      .addConverterFactory(gson).build().create(ClassevivaAuthService::class.java)
    manager = ApiSessionManager(storage, auth)
    val apiClient = OkHttpClient.Builder().addInterceptor(RestAccountInterceptor(storage, policy))
      .addNetworkInterceptor(AuthTokenInterceptor(storage, policy))
      .addNetworkInterceptor(headers).authenticator(SessionAuthenticator(manager, policy)).build()
    val api = Retrofit.Builder().baseUrl(server.url("/rest/")).callFactory(ExpectedAccountCallFactory(apiClient))
      .addConverterFactory(gson).build().create(ClassevivaApiService::class.java)
    rest = ClassevivaRestClient(Json { ignoreUnknownKeys = true }, api, auth, manager)
  }

  @After fun tearDown() { server.shutdown() }

  @Test fun rejectedPasswordAsksForANewLoginAndKeepsTheOfflineProfile() {
    for ((code, body) in listOf(401 to "", 403 to "", 422 to "", 422 to """{"statusCode":422,"error":"wrong credentials"}""")) {
      storage.writeAuthSnapshot(passwordSnapshot())
      login = { MockResponse().setResponseCode(code).setBody(body) }

      assertNull(manager.refreshTokenBlocking("stale-token"))

      val snapshot = storage.readAuthSnapshot()
      assertEquals("$code $body", RestAuthenticationState.REAUTHENTICATION_REQUIRED, snapshot?.authenticationState?.rest)
      assertEquals("1234567", snapshot?.session?.studentId)
      assertNotNull(snapshot?.credentials)
    }
  }

  @Test fun severalUnauthorizedSectionsTryARejectedPasswordOnlyOnce() = runBlocking {
    login = { MockResponse().setResponseCode(422) }

    val sections = listOf<suspend () -> Any>(
      { rest.getGrades() }, { rest.getNotes() }, { rest.getCommunications() }, { rest.getMaterials() },
    )
    // Prima tutte insieme, come una sincronizzazione che trova il token scaduto, poi una alla volta.
    coroutineScope { sections.map { read -> async(Dispatchers.IO) { runCatching { read() } } }.awaitAll() }
      .forEach { assertTrue(it.isFailure) }
    sections.forEach { read -> assertTrue(runCatching { read() }.isFailure) }
    manager.restoreValidSession()
    manager.refreshTokenBlocking()

    assertEquals(1, paths.count { it == "/rest/v1/auth/login" })
    assertEquals("1234567", storage.readCurrentSession()?.studentId)
  }

  @Test fun appStartNoticesThatThePasswordNoLongerWorks() = runBlocking {
    login = { MockResponse().setResponseCode(422) }

    assertEquals("1234567", manager.restoreValidSession()?.studentId)

    assertEquals(RestAuthenticationState.REAUTHENTICATION_REQUIRED, storage.readAuthSnapshot()?.authenticationState?.rest)
  }

  /** La password e' giusta, ma riprovarla darebbe sempre l'elenco dei profili: chi rientra trova scritto che cosa fare. */
  @Test fun severalLinkedProfilesAskForANewLoginAfterOneAttempt() = runBlocking {
    val choices = """{"requestedAction":"choiceIdent","choices":[{"ident":"S1234567X"},{"ident":"S7654321X"}]}"""
    for (code in listOf(200, 422)) {
      storage.writeAuthSnapshot(passwordSnapshot())
      paths.clear()
      login = { MockResponse().setResponseCode(code).setBody(choices) }

      repeat(3) {
        runCatching { rest.getGrades() }
        runCatching { rest.getNotes() }
      }

      val snapshot = storage.readAuthSnapshot()
      assertEquals("$code", RestAuthenticationState.REAUTHENTICATION_REQUIRED, snapshot?.authenticationState?.rest)
      assertEquals("$code", 1, paths.count { it == "/rest/v1/auth/login" })
      assertEquals("1234567", snapshot?.session?.studentId)
      val byHand = runCatching { rest.login("studente@example.com", "password") }.exceptionOrNull()
      assertEquals(LoginFailureReason.SEVERAL_PROFILES, (byHand as? ClassevivaLoginException)?.reason)
    }
  }

  @Test fun aFailureThatIsNotAboutThePasswordCanBeRetried() {
    val transient = listOf(
      MockResponse().setResponseCode(429),
      MockResponse().setResponseCode(500),
      MockResponse().setResponseCode(503),
      MockResponse().setResponseCode(422).setBody("""{"statusCode":422,"error":"112:CvvRestApi/school year not started yet"}"""),
      MockResponse().setResponseCode(422).setBody("""{"statusCode":422,"error":"invalid_payload"}"""),
      // La pagina di un filtro di rete o della manutenzione, non il registro.
      MockResponse().setResponseCode(422).setBody("\n <!doctype html><html><body>Torniamo presto</body></html>"),
      MockResponse().setResponseCode(403).setBody("<html><body>Accesso al sito bloccato</body></html>"),
      MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START),
    )
    for (answer in transient) {
      login = { answer }
      assertNull(manager.refreshTokenBlocking("stale-token"))
      assertEquals(answer.toString(), RestAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.rest)
      assertEquals("stale-token", storage.readCurrentSession()?.token)
    }
    login = { MockResponse().setBody("""{"token":"fresh-token","ident":"S1234567X"}""") }
    assertEquals("fresh-token", manager.refreshTokenBlocking("stale-token"))
  }

  /** A telefono pieno il rifiuto non si puo' scrivere, ma la password non si riprova lo stesso: cinque errori sospendono l'account. */
  @Test fun aFullPhoneStillTriesARejectedPasswordOnlyOnce() = runBlocking {
    persistence.failCommit = true
    login = { MockResponse().setResponseCode(422) }

    repeat(5) { assertTrue(runCatching { rest.getGrades() }.isFailure) }

    assertEquals(1, paths.count { it == "/rest/v1/auth/login" })
    assertEquals(RestAuthenticationState.REAUTHENTICATION_REQUIRED, storage.authenticationState.value.rest)
  }

  /** Un «200» con un errore accanto a un elenco vuoto, o con le note in una forma diversa, non vuol dire «niente». */
  @Test fun aSuccessThatDeclaresAnErrorIsNotAnEmptySection() = runBlocking {
    data = { MockResponse().setBody("""{"error":"temporarily unavailable","grades":[]}""") }
    assertTrue(runCatching { rest.getGrades() }.exceptionOrNull() is ClassevivaUnrecognizedPayloadException)
    data = { MockResponse().setBody("""{"error":null,"grades":[]}""") }
    assertEquals(0, rest.getGrades().size)

    data = { MockResponse().setBody("""{"NTCL":{"items":[{"evtId":"1","evtText":"Avviso","evtDate":"2026-12-10"}]}}""") }
    assertTrue(runCatching { rest.getNotes() }.exceptionOrNull() is ClassevivaUnrecognizedPayloadException)
    data = { MockResponse().setBody("""{"NTTE":[{"evtId":"1","evtText":"Avviso","evtDate":"2026-12-10"}],"NTCL":null}""") }
    assertEquals(1, rest.getNotes().size)
    data = { MockResponse().setBody("""{"NTTE":[{"evtId":"1","evtText":"Avviso","evtDate":"2026-12-10"}],"NTCL":{}}""") }
    assertEquals(1, rest.getNotes().size)
  }

  /** La password e' buona e manca solo lo spazio: nessuno deve essere mandato a rientrare. Col posto di nuovo libero si riprende da soli. */
  @Test fun aFullPhoneNeverBlocksAGoodPassword() = runBlocking {
    persistence.failCommit = true
    login = { MockResponse().setBody("""{"token":"fresh-token","ident":"S1234567X"}""") }
    assertTrue(runCatching { rest.getGrades() }.isFailure)
    assertEquals(RestAuthenticationState.READY, storage.authenticationState.value.rest)

    persistence.failCommit = false
    data = { MockResponse().setBody("""{"grades":[]}""") }
    assertEquals(0, rest.getGrades().size)
  }

  /** Il rinnovo gira sul filo di OkHttp: un'eccezione che esce da li' chiude l'app. */
  @Test fun aFullPhoneDoesNotCloseTheAppWhileTheSessionIsRenewed() = runBlocking {
    val uncaught = CopyOnWriteArrayList<Throwable>()
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { _, error -> uncaught += error }
    try {
      for (answer in listOf(MockResponse().setResponseCode(422), MockResponse().setBody("""{"token":"fresh-token","ident":"S1234567X"}"""))) {
        persistence.failCommit = false
        storage.writeAuthSnapshot(passwordSnapshot())
        persistence.failCommit = true
        paths.clear()
        login = { answer }
        assertTrue(runCatching { rest.getGrades() }.exceptionOrNull() is ClassevivaNetworkException)
        assertEquals(1, paths.count { it == "/rest/v1/auth/login" })
        assertEquals("stale-token", storage.readCurrentSession()?.token)
      }
      Thread.sleep(300)
    } finally {
      Thread.setDefaultUncaughtExceptionHandler(previous)
    }
    assertEquals(emptyList<Throwable>(), uncaught.toList())
  }

  /** Sui dati il 422 parla d'altro: l'accesso resta valido e non si prova nessun login. */
  @Test fun a422OnSchoolDataNeverEndsTheSession() = runBlocking {
    data = { MockResponse().setResponseCode(422).setBody("""{"error":"112:CvvRestApi/school year not started yet"}""") }

    assertTrue(runCatching { rest.getGrades() }.exceptionOrNull() is ClassevivaSchoolYearNotStartedException)

    assertEquals(RestAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.rest)
    assertEquals(0, paths.count { it == "/rest/v1/auth/login" })
  }

  @Test fun aWrongPasswordTypedByHandIsTriedOnceAndDoesNotTouchTheSavedAccount() = runBlocking {
    login = { MockResponse().setResponseCode(422) }
    val before = storage.readAuthSnapshot()

    assertTrue(runCatching { rest.login("S1234567X", "sbagliata") }.exceptionOrNull() is ClassevivaNetworkException)

    assertEquals(listOf("/rest/v1/auth/login"), paths.toList())
    assertEquals(before, storage.readAuthSnapshot())
  }

  /** Il portale conta i tentativi sbagliati: con una password gia' rifiutata non se ne fa un altro. */
  @Test fun portalDoesNotTryThePasswordTheRegisterHasRejected() = runBlocking {
    login = { MockResponse().setResponseCode(422) }
    manager.refreshTokenBlocking("stale-token")
    paths.clear()
    val portal = PortalClient(storage, HttpLoggingInterceptor(), server.url("/login").toString())

    val failure = runCatching { portal.getHomeworksIndex("1234567") }.exceptionOrNull()

    assertTrue("$failure", failure is ClassevivaNetworkException)
    assertEquals(emptyList<String>(), paths.toList())
  }

  private fun passwordSnapshot() = StoredAuthSnapshot(
    session = UserSession("stale-token", "1234567", "S1234567X", StudentProfile("1234567", "Example", "Student")),
    credentials = StoredCredentials("S1234567X", "password"),
  )
}
