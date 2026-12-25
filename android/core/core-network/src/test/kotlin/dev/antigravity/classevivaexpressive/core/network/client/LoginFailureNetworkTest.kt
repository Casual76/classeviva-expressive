package dev.antigravity.classevivaexpressive.core.network.client

import dev.antigravity.classevivaexpressive.core.datastore.StoredAuthSnapshot
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Il login a mano che non riesce: ogni risposta del registro porta al suo motivo, e basta un tentativo per saperlo. */
class LoginFailureNetworkTest {
  private lateinit var server: MockWebServer
  private lateinit var rest: ClassevivaRestClient

  @Before fun setUp() {
    server = MockWebServer().also { it.start() }
    val policy = RestOriginPolicy.fromBaseUrl(server.url("/rest/"))
    val retrofit = Retrofit.Builder().baseUrl(server.url("/rest/"))
      .client(NetworkModule.provideAuthHttpClient(HttpLoggingInterceptor(), ClassevivaHeadersInterceptor(policy)))
      .addConverterFactory(GsonConverterFactory.create()).build()
    val auth = retrofit.create(ClassevivaAuthService::class.java)
    val manager = ApiSessionManager(memorySessionStore(StoredAuthSnapshot()), auth)
    rest = ClassevivaRestClient(Json { ignoreUnknownKeys = true }, retrofit.create(ClassevivaApiService::class.java), auth, manager)
  }

  @After fun tearDown() { server.shutdown() }

  @Test fun rejectedCredentials() {
    for (code in listOf(401, 403, 422)) assertReason(LoginFailureReason.CREDENTIALS_REJECTED, answer(code))
  }

  @Test fun unavailableService() {
    for (code in listOf(429, 500, 502, 503, 504)) assertReason(LoginFailureReason.SERVICE_UNAVAILABLE, answer(code))
    assertReason(LoginFailureReason.SERVICE_UNAVAILABLE, answer(200, "<html><body>Manutenzione in corso</body></html>"))
  }

  @Test fun noConnection() {
    assertReason(LoginFailureReason.UNREACHABLE, MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
  }

  /** «200» senza token, con l'elenco dei profili: le credenziali sono giuste. */
  @Test fun severalLinkedProfiles() {
    val choices = """{"requestedAction":"choiceIdent","choices":[{"cid":"XXIT0001","ident":"S1234567X","name":"Example Student","school":"Example"},""" +
      """{"cid":"XXIT0001","ident":"S7654321X","name":"Other Student","school":"Example"}],"message":"you must provide a value for the \"ident\" field of payload"}"""
    for (code in listOf(200, 422)) {
      val failure = assertReason(LoginFailureReason.SEVERAL_PROFILES, answer(code, choices))
      assertFalse(generateSequence<Throwable>(failure) { it.cause }.any { "Student" in it.toString() })
    }
  }

  /** Un errore che nessuno dei quattro motivi spiega non da' la colpa alle credenziali. */
  @Test fun anythingElseHasNoReason() {
    val others = listOf(
      answer(404), answer(200, "{}"), answer(422, """{"error":"112:CvvRestApi/school year not started yet"}"""),
    )
    for (other in others) assertReason(null, other)
  }

  private fun answer(code: Int, body: String = "") = MockResponse().setResponseCode(code).setBody(body)

  private fun assertReason(expected: LoginFailureReason?, answer: MockResponse): Throwable {
    server.enqueue(answer)
    val before = server.requestCount
    val failure = checkNotNull(runBlocking { runCatching { rest.login("S1234567X", "password") } }.exceptionOrNull())
    assertEquals("$answer: $failure", expected, (failure as? ClassevivaLoginException)?.reason)
    if (expected != LoginFailureReason.UNREACHABLE) assertEquals(before + 1, server.requestCount)
    return failure
  }
}
