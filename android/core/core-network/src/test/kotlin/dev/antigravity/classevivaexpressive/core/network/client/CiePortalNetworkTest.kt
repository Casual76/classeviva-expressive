package dev.antigravity.classevivaexpressive.core.network.client

import dev.antigravity.classevivaexpressive.core.domain.model.PortalAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Response

class CiePortalNetworkTest {
  private val noticeForm = SchoolForm("1234567", "2025-2026", notice =
    dev.antigravity.classevivaexpressive.core.domain.model.Communication("21", "22", "CIR", "Gita", "", "Scuola", "2026-03-20", false)
  ) {}

  private lateinit var server: MockWebServer
  private lateinit var storage: SessionStore
  private lateinit var persistence: NetworkMemorySessionPersistence
  private lateinit var portal: PortalClient

  @Before fun setUp() {
    server = MockWebServer().also { it.start() }
    persistence = NetworkMemorySessionPersistence()
    storage = memorySessionStore(cieSnapshot(), persistence)
    portal = client()
  }
  @After fun tearDown() { server.shutdown() }

  @Test fun initialHeaderDoesNotInventCookieAttributesOrAcceptDuplicates() {
    val origin = "https://web.spaggiari.eu/".toHttpUrl()
    val cookie = checkNotNull(parseCieCookieHeader("PHPSESSID=opaque", origin)).single()
    assertTrue(cookie.hostOnly)
    assertTrue(cookie.secure)
    assertEquals("/", cookie.path)
    assertNull(cookie.httpOnly)
    assertNull(cookie.expiresAt)
    assertFalse(cookie.persistent)
    assertNull(parseCieCookieHeader("x=one; x=two", origin))
    assertNull(parseCieCookieHeader("x=one\r\nInjected:value", origin))
    assertNull(parseCieCookieHeader("missingvalue", origin))
  }

  @Test fun identityParserSeparatesRouteIdAndRejectsAmbiguousOrParentIdentities() {
    fun parse(body: String) = parseCiePortalIdentity(Json.parseToJsonElement(body), "S1234567X")
    val identity = parse("""{"id":9123456,"ident":"S1234567X"}""")
    assertEquals("9123456", identity?.routeId)
    assertEquals("S1234567X", identity?.ident)
    assertNull(parse("""{"id":1234567,"ident":"G1234567X"}"""))
    assertNull(parse("""{"id":1234567}"""))
    assertNull(parse("""{"id":1234567,"ident":"S1234567X","user":{"ident":"S7654321X"}}"""))
  }

  /** The shape the real portal returns (values invented): no `ident`, a numeric `id` and a role. */
  @Test fun realWhoamiWithoutIdentIsBoundByStudentRoleAndNumericId() {
    fun parse(body: String) = parseCiePortalIdentity(Json.parseToJsonElement(body), "S1234567X")
    val real = """{"id":"1234567","account_type":"S","sede_codice":"XXXX0000","anno_scol":"2026","cognome":"Rossi","nome":"Mario","login_type":null}"""
    assertEquals(CiePortalIdentity("S1234567X", "1234567"), parse(real))
    assertNull(parse(real.replace("\"1234567\"", "\"7654321\"")))
    assertNull(parse(real.replace("\"S\"", "\"G\"")))
    assertNull(parse("""{"id":"1234567"}"""))
    assertNull(parse("""{"id":"1234567","account_type":"S","user":{"account_type":"G"}}"""))
  }

  @Test fun importAcceptsTheRealWhoamiShapeAndReadsHomeworks() = runBlocking {
    server.enqueue(json("""{"id":"1234567","account_type":"S","cognome":"Rossi","nome":"Mario","login_type":null}"""))
    assertTrue(portal.importCieCookies("PHPSESSID=initial", "S1234567X"))
    assertEquals("/rest/w1/misc/whoami", server.takeRequest().path)
    assertEquals("1234567", storage.readAuthSnapshot()?.portal?.portalRouteId)
    assertEquals(PortalAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.portal)
    server.enqueue(json("""{"homeworks":[]}"""))
    portal.getHomeworksIndex("1234567")
    assertEquals("/rest/w1/students/1234567/homeworks/index", server.takeRequest().path)
  }

  @Test fun aPageWithoutAFormPointsToTheSite() = runBlocking {
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=initial", "S1234567X"))
    server.enqueue(MockResponse().setBody("<p>Niente da consegnare</p>"))
    val failure = runCatching { portal.submitHomework(server.url("/compito").toString(), "Svolto", null) }.exceptionOrNull()
    assertEquals("Dall'app non è riuscito: prova sul sito di ClasseViva.", failure?.message)
  }

  @Test fun importValidatesWhoamiAndUsesPortalRoutingId() = runBlocking {
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=initial", "S1234567X"))
    val importRequest = server.takeRequest()
    assertEquals("/rest/w1/misc/whoami", importRequest.path)
    assertEquals("PHPSESSID=initial", importRequest.getHeader("Cookie"))
    assertEquals("9123456", storage.readAuthSnapshot()?.portal?.portalRouteId)
    assertEquals(PortalAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.portal)
    server.enqueue(json("""{"homeworks":[]}"""))
    portal.getHomeworksIndex("1234567")
    assertEquals("/rest/w1/students/9123456/homeworks/index", server.takeRequest().path)
  }

  @Test fun restoredCookiesAreRevalidatedBeforePortalData() = runBlocking {
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=persisted", "S1234567X"))
    server.takeRequest()
    val restoredClient = client()
    server.enqueue(whoami())
    server.enqueue(json("""{"homeworks":[]}"""))
    restoredClient.getHomeworksIndex("1234567")
    assertEquals("/rest/w1/misc/whoami", server.takeRequest().path)
    assertEquals("PHPSESSID=persisted", server.takeRequest().getHeader("Cookie"))
  }

  @Test fun mismatchedOrUnavailableWhoamiCannotEnableCandidateCookiesOrInvalidateRest() = runBlocking {
    for (response in listOf(whoami("S7654321X"), MockResponse().setResponseCode(503))) {
      server.enqueue(response)
      assertFalse(portal.importCieCookies("PHPSESSID=candidate", "S1234567X"))
      assertNull(storage.readAuthSnapshot()?.portal)
      assertEquals(RestAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.rest)
      assertEquals("stale-token", storage.readCurrentSession()?.token)
    }
  }

  @Test fun failedImportDoesNotErasePreviouslyVerifiedPortalSession() = runBlocking {
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=verified", "S1234567X"))
    val previous = storage.readAuthSnapshot()?.portal
    server.enqueue(whoami("S7654321X"))
    assertFalse(portal.importCieCookies("PHPSESSID=wrong", "S1234567X"))
    assertEquals(previous, storage.readAuthSnapshot()?.portal)
  }

  @Test fun expiredPortalCookieRequiresOnlyPortalReauthentication() = runBlocking {
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=expired-later", "S1234567X"))
    server.enqueue(MockResponse().setResponseCode(401))
    try { portal.getHomeworksIndex("1234567"); fail("Must not fall back to the REST student ID") }
    catch (_: ClassevivaPortalReauthenticationException) { }
    assertEquals(PortalAuthenticationState.REAUTHENTICATION_REQUIRED, storage.readAuthSnapshot()?.authenticationState?.portal)
    assertEquals(RestAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.rest)
    assertEquals("stale-token", storage.readCurrentSession()?.token)
  }

  /** The official app's way back into the portal: a REST ticket redeemed at restbridge.php. */
  @Test fun expiredPortalIsRenewedFromTheRestTicketWithoutANewCieLogin() = runBlocking {
    var tickets = 0
    portal = client(ticket = { tickets++; "opaque%2Bticket%3D" })
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=expired-later", "S1234567X"))
    server.takeRequest()
    server.enqueue(MockResponse().setResponseCode(401))
    server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/home/app/default/menu.php")
      .addHeader("Set-Cookie", "PHPSESSID=renewed; Path=/"))
    server.enqueue(MockResponse().setBody("<html></html>"))
    server.enqueue(whoami())
    server.enqueue(json("""{"homeworks":[]}"""))
    portal.getHomeworksIndex("1234567")
    assertEquals("PHPSESSID=expired-later", server.takeRequest().getHeader("Cookie"))
    val bridge = server.takeRequest()
    assertEquals("/repx/app/default/restbridge.php", bridge.requestUrl?.encodedPath)
    assertEquals("t=opaque%2Bticket%3D", bridge.requestUrl?.encodedQuery)
    assertNull(bridge.getHeader("Cookie"))
    val landing = server.takeRequest()
    assertEquals("/home/app/default/menu.php", landing.path)
    assertEquals("PHPSESSID=renewed", landing.getHeader("Cookie"))
    val check = server.takeRequest()
    assertEquals("/rest/w1/misc/whoami", check.path)
    assertEquals("PHPSESSID=renewed", check.getHeader("Cookie"))
    val homeworks = server.takeRequest()
    assertEquals("/rest/w1/students/9123456/homeworks/index", homeworks.path)
    assertEquals("PHPSESSID=renewed", homeworks.getHeader("Cookie"))
    assertEquals(1, tickets)
    assertEquals(PortalAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.portal)
    assertEquals("renewed", storage.readAuthSnapshot()?.portal?.cookies?.single()?.value)
  }

  @Test fun aTicketThatOpensNoStudentSessionStillAsksForTheCie() = runBlocking {
    portal = client(ticket = { "opaque-ticket" })
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=expired-later", "S1234567X"))
    server.enqueue(MockResponse().setResponseCode(401))
    server.enqueue(MockResponse().setBody("<html></html>").addHeader("Set-Cookie", "PHPSESSID=anonymous; Path=/"))
    server.enqueue(MockResponse().setResponseCode(401))
    try { portal.getHomeworksIndex("1234567"); fail("An anonymous portal session must not be adopted") }
    catch (_: ClassevivaPortalReauthenticationException) { }
    assertEquals(PortalAuthenticationState.REAUTHENTICATION_REQUIRED, storage.readAuthSnapshot()?.authenticationState?.portal)
    assertNull(storage.readAuthSnapshot()?.portal)
    assertEquals(RestAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.rest)
  }

  @Test fun anExpiredStateIsRenewedOnTheNextReadWithoutTheOldCookie() = runBlocking {
    portal = client(ticket = { "opaque-ticket" })
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=expired-later", "S1234567X"))
    server.enqueue(MockResponse().setResponseCode(401))
    server.enqueue(MockResponse().setResponseCode(500))
    try { portal.getHomeworksIndex("1234567"); fail() } catch (_: ClassevivaPortalReauthenticationException) { }
    assertNull(storage.readAuthSnapshot()?.portal)
    repeat(3) { server.takeRequest() }
    val restored = client(ticket = { "opaque-ticket" })
    server.enqueue(MockResponse().setBody("<html></html>").addHeader("Set-Cookie", "PHPSESSID=renewed; Path=/"))
    server.enqueue(whoami())
    server.enqueue(json("""{"homeworks":[]}"""))
    restored.getHomeworksIndex("1234567")
    assertEquals("/repx/app/default/restbridge.php", server.takeRequest().requestUrl?.encodedPath)
    assertEquals("PHPSESSID=renewed", server.takeRequest().getHeader("Cookie"))
    assertEquals(PortalAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.portal)
  }

  /** Il biglietto passa dal servizio REST: un suo 429 ferma il giro, e nel giro fermato non si chiede piu'. */
  @Test fun aRoundToldToSlowDownAsksForNoOtherTicket() = runBlocking {
    var tickets = 0
    val api = mockk<ClassevivaApiService> {
      coEvery { getPortalTicket() } answers {
        tickets++
        Response.error("".toResponseBody(), okhttp3.Response.Builder().code(429).message("Too Many Requests")
          .protocol(Protocol.HTTP_1_1).request(Request.Builder().url(server.url("/")).build()).header("Retry-After", "600").build())
      }
    }
    portal = client(ticket = { fetchPortalTicket(api) })
    withRequestBrake {
      assertTrue(runCatching { portal.getHomeworksIndex("1234567") }.isFailure)
      assertEquals(600_000L, requestsStoppedBy()?.retryAfterMillis)
      assertTrue(runCatching { portal.getHomeworksIndex("1234567") }.exceptionOrNull() is ClassevivaRateLimitedException)
    }
    assertEquals(1, tickets)
    assertEquals(0, server.requestCount)
  }

  @Test fun serverCookieRotationPreservesRealAttributesAndDistinctPaths() = runBlocking {
    server.enqueue(whoami().addHeader("Set-Cookie", "PHPSESSID=rotated; Path=/; HttpOnly; Max-Age=3600")
      .addHeader("Set-Cookie", "PHPSESSID=scoped; Path=/rest; Max-Age=1800"))
    assertTrue(portal.importCieCookies("PHPSESSID=initial", "S1234567X"))
    val cookies = checkNotNull(storage.readAuthSnapshot()?.portal).cookies
    assertEquals(2, cookies.size)
    assertEquals("rotated", cookies.single { it.path == "/" }.value)
    assertEquals(true, cookies.single { it.path == "/" }.httpOnly)
    assertTrue(cookies.all { it.persistent && it.expiresAt != null })
    assertEquals("scoped", cookies.single { it.path == "/rest" }.value)
  }

  @Test fun failedInitialCookieCommitNeverActivatesCandidatesInMemory() = runBlocking {
    persistence.failCommit = true
    server.enqueue(whoami())
    assertFalse(portal.importCieCookies("PHPSESSID=uncommitted", "S1234567X"))
    assertNull(storage.readAuthSnapshot()?.portal)
    assertTrue(portal.getSessionCookies().isEmpty())
    assertEquals(RestAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.rest)
    persistence.failCommit = false
    try { portal.getHomeworksIndex("1234567"); fail("Uncommitted candidates must not be used") }
    catch (_: ClassevivaPortalReauthenticationException) { }
    assertEquals(1, server.requestCount)
  }

  @Test fun failedCookieRotationCommitCannotBeUsedByTheNextRequest() = runBlocking {
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=durable", "S1234567X"))
    server.takeRequest()
    val durable = storage.readAuthSnapshot()?.portal
    persistence.failCommit = true
    server.enqueue(json("""{"homeworks":[]}""").addHeader("Set-Cookie", "PHPSESSID=uncommitted-rotation; Path=/"))
    try { portal.getHomeworksIndex("1234567"); fail("A failed durable rotation must surface") }
    catch (_: ClassevivaNetworkException) { }
    assertEquals(durable, storage.readAuthSnapshot()?.portal)
    assertTrue(portal.getSessionCookies().isEmpty())
    assertEquals("PHPSESSID=durable", server.takeRequest().getHeader("Cookie"))
    persistence.failCommit = false
    server.enqueue(whoami())
    server.enqueue(json("""{"homeworks":[]}"""))
    portal.getHomeworksIndex("1234567")
    assertEquals("PHPSESSID=durable", server.takeRequest().getHeader("Cookie"))
    assertEquals("PHPSESSID=durable", server.takeRequest().getHeader("Cookie"))
  }

  @Test fun lateRejectedOperationCannotInvalidateNewAccountsPortal() = runBlocking {
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=account-A", "S1234567X"))
    server.takeRequest()
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        if (request.path?.contains("homeworks") == true && request.getHeader("Cookie") == "PHPSESSID=account-A") {
          entered.countDown(); check(release.await(5, TimeUnit.SECONDS))
          return MockResponse().setResponseCode(401)
        }
        return whoami("S7654321X")
      }
    }
    val pool = Executors.newSingleThreadExecutor()
    try {
      val old = pool.submit<Boolean> { runBlocking { runCatching { portal.getHomeworksIndex("1234567") }.isFailure } }
      assertTrue(entered.await(5, TimeUnit.SECONDS))
      storage.clear()
      portal.clearSession()
      storage.writeAuthSnapshot(cieSnapshot("B-token", "S7654321X"))
      assertTrue(portal.importCieCookies("PHPSESSID=account-B", "S7654321X"))
      val newPortal = storage.readAuthSnapshot()?.portal
      release.countDown()
      assertTrue(old.get(5, TimeUnit.SECONDS))
      assertEquals(newPortal, storage.readAuthSnapshot()?.portal)
      assertEquals(PortalAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.portal)
      assertEquals("account-B", portal.getSessionCookies().single().value)
      assertEquals(3, server.requestCount)
    } finally { release.countDown(); pool.shutdownNow() }
  }

  @Test fun lateActionHtmlCannotSubmitOldUsersTextWithNewAccountsCookies() = runBlocking {
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=account-A", "S1234567X"))
    server.takeRequest()
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        if (request.path == "/action-page") {
          entered.countDown(); check(release.await(5, TimeUnit.SECONDS))
          return MockResponse().setBody("<button class=rispondi_testo relazione_id=31 data-pub-id=22></button>")
        }
        return whoami("S7654321X")
      }
    }
    val pool = Executors.newSingleThreadExecutor()
    try {
      val old = pool.submit<Boolean> { runBlocking {
        runCatching { portal.replyNoticeboard(server.url("/action-page").toString(), "private-text-A", target = noticeForm) }.isFailure
      } }
      assertTrue(entered.await(5, TimeUnit.SECONDS))
      storage.clear()
      portal.clearSession()
      storage.writeAuthSnapshot(cieSnapshot("B-token", "S7654321X"))
      assertTrue(portal.importCieCookies("PHPSESSID=account-B", "S7654321X"))
      release.countDown()
      assertTrue(old.get(5, TimeUnit.SECONDS))
      assertEquals(3, server.requestCount)
      repeat(2) { assertEquals("GET", server.takeRequest().method) }
      assertEquals("account-B", portal.getSessionCookies().single().value)
      assertEquals("B-token", storage.readCurrentSession()?.token)
    } finally { release.countDown(); pool.shutdownNow() }
  }

  @Test fun lateRejectionCannotInvalidateNewPortalForTheSameStudent() = runBlocking {
    assertPreviousPortalOperationStopsAfterReplacement(action = false)
  }

  @Test fun lateFormCannotSubmitAcrossPortalReplacementForTheSameStudent() = runBlocking {
    assertPreviousPortalOperationStopsAfterReplacement(action = true)
  }

  private suspend fun assertPreviousPortalOperationStopsAfterReplacement(action: Boolean) {
    server.enqueue(whoami())
    assertTrue(portal.importCieCookies("PHPSESSID=session-A", "S1234567X"))
    server.takeRequest()
    val lease = storage.accountGuard.capture()
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        if (request.getHeader("Cookie") == "PHPSESSID=session-A") {
          entered.countDown()
          check(release.await(5, TimeUnit.SECONDS))
          return if (action) MockResponse().setBody("<button class=rispondi_testo relazione_id=31 data-pub-id=22></button>")
            else MockResponse().setResponseCode(401)
        }
        return whoami()
      }
    }
    val pool = Executors.newSingleThreadExecutor()
    try {
      val old = pool.submit<Boolean> { runBlocking {
        runCatching {
          if (action) portal.replyNoticeboard(server.url("/action-page").toString(), "old-private-text", target = noticeForm)
          else portal.getHomeworksIndex("1234567")
        }.isFailure
      } }
      assertTrue(entered.await(5, TimeUnit.SECONDS))
      assertTrue(portal.importCieCookies("PHPSESSID=session-B", "S1234567X"))
      assertEquals(lease, storage.accountGuard.capture())
      val replacement = storage.readAuthSnapshot()?.portal
      release.countDown()
      assertTrue(old.get(5, TimeUnit.SECONDS))
      assertEquals(replacement, storage.readAuthSnapshot()?.portal)
      assertEquals(PortalAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.portal)
      assertEquals("session-B", portal.getSessionCookies().single().value)
      assertEquals(3, server.requestCount)
      repeat(2) { assertEquals("GET", server.takeRequest().method) }
    } finally {
      release.countDown()
      pool.shutdownNow()
    }
  }

  @Test fun rejectedSavedCookieVerificationCannotEraseAConcurrentRotation() = runBlocking {
    assertSavedVerificationCannotReplaceRotation(rejected = true)
  }

  @Test fun successfulSavedCookieVerificationCannotOverwriteAConcurrentRotation() = runBlocking {
    assertSavedVerificationCannotReplaceRotation(rejected = false)
  }

  private suspend fun assertSavedVerificationCannotReplaceRotation(rejected: Boolean) {
    val clock = AtomicLong(System.currentTimeMillis())
    portal = client(clock::get)
    server.enqueue(whoami().addHeader("Set-Cookie", "PHPSESSID=session-A; Path=/; Max-Age=600"))
    assertTrue(portal.importCieCookies("PHPSESSID=session-A", "S1234567X"))
    server.takeRequest()
    val ordinaryEntered = CountDownLatch(1)
    val verificationEntered = CountDownLatch(1)
    val releaseOrdinary = CountDownLatch(1)
    val releaseVerification = CountDownLatch(1)
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        if (request.path?.contains("homeworks") == true) {
          ordinaryEntered.countDown()
          check(releaseOrdinary.await(5, TimeUnit.SECONDS))
          return json("""{"homeworks":[]}""")
            .addHeader("Set-Cookie", "PHPSESSID=rotated-A; Path=/; Max-Age=3600")
        }
        verificationEntered.countDown()
        check(releaseVerification.await(5, TimeUnit.SECONDS))
        return if (rejected) MockResponse().setResponseCode(401) else whoami()
      }
    }
    val pool = Executors.newFixedThreadPool(2)
    try {
      val ordinary = pool.submit { runBlocking { portal.getHomeworksIndex("1234567") } }
      assertTrue(ordinaryEntered.await(5, TimeUnit.SECONDS))
      // Expire the saved cookie deterministically while the first request is already in flight.
      clock.addAndGet(TimeUnit.MINUTES.toMillis(20))
      val verification = pool.submit<Boolean> { runBlocking {
        runCatching { portal.getHomeworksIndex("1234567") }.isFailure
      } }
      assertTrue(verificationEntered.await(5, TimeUnit.SECONDS))
      releaseOrdinary.countDown()
      ordinary.get(5, TimeUnit.SECONDS)
      val rotated = storage.readAuthSnapshot()?.portal
      assertEquals("rotated-A", rotated?.cookies?.single()?.value)
      releaseVerification.countDown()
      assertTrue(verification.get(5, TimeUnit.SECONDS))
      assertEquals(rotated, storage.readAuthSnapshot()?.portal)
      assertEquals("rotated-A", portal.getSessionCookies().single().value)
      assertEquals(PortalAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.portal)
      assertEquals(RestAuthenticationState.READY, storage.readAuthSnapshot()?.authenticationState?.rest)
      assertEquals(3, server.requestCount)
    } finally {
      releaseOrdinary.countDown()
      releaseVerification.countDown()
      pool.shutdownNow()
    }
  }

  @Test fun suspendedDataOperationCannotStartPortalAuthenticationUnderANewAccount() = runBlocking {
    val original = storage.accountGuard.capture()
    storage.clear()
    storage.writeAuthSnapshot(cieSnapshot("B-token", "S7654321X"))
    server.enqueue(whoami("S7654321X"))
    assertTrue(runCatching { withExpectedAccount(original) {
      portal.importCieCookies("PHPSESSID=account-B", "S7654321X")
    } }.isFailure)
    assertEquals(0, server.requestCount)
    assertTrue(portal.importCieCookies("PHPSESSID=account-B", "S7654321X"))
    assertEquals("account-B", portal.getSessionCookies().single().value)
    assertEquals(1, server.requestCount)
  }

  private fun client(
    clock: () -> Long = System::currentTimeMillis,
    ticket: suspend () -> String? = { null },
  ) = PortalClient(
    storage, HttpLoggingInterceptor(), server.url("/home/app/default/login.php").toString(),
    "https://web.spaggiari.eu/".toHttpUrl(), clock, PortalTicketSource { ticket() },
  )
  private fun whoami(ident: String = "S1234567X") = json("""{"id":9123456,"ident":"$ident"}""")
  private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)
}
