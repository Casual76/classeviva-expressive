package dev.antigravity.classevivaexpressive.core.network.client

import dev.antigravity.classevivaexpressive.core.datastore.SessionStorage
import dev.antigravity.classevivaexpressive.core.datastore.StoredCredentials
import dev.antigravity.classevivaexpressive.core.domain.model.AttachmentPayload
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import kotlinx.coroutines.runBlocking
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class PortalClientNetworkTest {
  private lateinit var server: MockWebServer
  private lateinit var sessionStorage: TestSessionStorage
  private lateinit var portalClient: PortalClient

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()
    sessionStorage = TestSessionStorage().apply {
      writeCredentials(username = "student-demo", password = "password-demo")
    }
    portalClient = PortalClient(
      sessionStorage = sessionStorage,
      loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.NONE
      },
      portalLoginUrl = server.url("/login").toString(),
    )
  }

  @After
  fun tearDown() {
    server.shutdown()
  }

  @Test
  fun openSchoolReport_logsInCarriesCookieAndPreservesServerMetadata() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/pdf; charset=binary")
        .addHeader("Content-Disposition", "attachment; filename*=UTF-8''Pagella%20Demo.pdf")
        .setBody("sanitized-pdf-placeholder"),
    )

    val download = portalClient.openSchoolReport(
      viewUrl = server.url("/reports/view?id=demo").toString(),
      confirmUrl = server.url("/reports/confirm?id=demo").toString(),
    )
    download.use {
      assertEquals("application/pdf", it.mimeType)
      assertEquals("Pagella Demo.pdf", it.fileName)
      assertEquals("sanitized-pdf-placeholder", it.byteStream().bufferedReader().readText())
    }

    val loginRequest = server.takeRequest()
    val reportRequest = server.takeRequest()
    assertEquals("POST", loginRequest.method)
    assertEquals("/auth-p7/app/default/AuthApi4.php?a=aLoginPwd", loginRequest.path)
    // Il portale vuole la stessa firma del registro.
    assertEquals("CVVS/std/4.1.7 Android/10", loginRequest.getHeader("User-Agent"))
    assertEquals("/reports/view?id=demo", reportRequest.path)
    assertTrue(reportRequest.getHeader("Cookie").orEmpty().contains("PHPSESSID=session-demo"))
  }

  @Test
  fun openSchoolReport_usesConfirmUrlWhenViewUrlIsMissing() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/pdf")
        .setBody("confirm-pdf"),
    )

    portalClient.openSchoolReport(
      viewUrl = null,
      confirmUrl = server.url("/reports/confirm?id=demo").toString(),
    ).use { download ->
      assertEquals("application/pdf", download.mimeType)
      assertEquals("confirm", download.fileName)
      assertEquals("confirm-pdf", download.byteStream().bufferedReader().readText())
    }

    server.takeRequest()
    assertEquals("/reports/confirm?id=demo", server.takeRequest().path)
  }

  @Test
  fun openSchoolReport_rejectsHtmlAssetAndFallsBackFromViewToConfirm() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "text/html; charset=utf-8")
        .setBody("<html><body>Pagina intermedia</body></html>"),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/pdf")
        .setBody("confirmed-pdf"),
    )

    portalClient.openSchoolReport(
      viewUrl = server.url("/reports/view?id=demo").toString(),
      confirmUrl = server.url("/reports/confirm?id=demo").toString(),
    ).use { download ->
      assertEquals("application/pdf", download.mimeType)
      assertEquals("confirmed-pdf", download.byteStream().bufferedReader().readText())
    }

    server.takeRequest()
    assertEquals("/reports/view?id=demo", server.takeRequest().path)
    assertEquals("/reports/confirm?id=demo", server.takeRequest().path)
  }

  @Test
  fun openSchoolReport_doesNotFollowRedirectAndUsesConfirmWithoutContactingRedirectOrigin() = runBlocking {
    val hostileServer = MockWebServer().apply { start() }
    try {
      enqueuePortalLogin()
      server.enqueue(
        MockResponse()
          .setResponseCode(302)
          .addHeader("Location", hostileServer.url("/login")),
      )
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .addHeader("Content-Type", "application/pdf")
          .setBody("safe-confirm-pdf"),
      )

      portalClient.openSchoolReport(
        viewUrl = server.url("/reports/view?id=demo").toString(),
        confirmUrl = server.url("/reports/confirm?id=demo").toString(),
      ).use { download ->
        assertEquals("safe-confirm-pdf", download.byteStream().bufferedReader().readText())
      }

      assertEquals(0, hostileServer.requestCount)
      server.takeRequest()
      assertEquals("/reports/view?id=demo", server.takeRequest().path)
      assertEquals("/reports/confirm?id=demo", server.takeRequest().path)
    } finally {
      hostileServer.shutdown()
    }
  }

  @Test
  fun openSchoolReport_skipsCrossOriginViewAndUsesSameOriginConfirm() = runBlocking {
    val hostileServer = MockWebServer().apply { start() }
    try {
      enqueuePortalLogin()
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .addHeader("Content-Type", "application/pdf")
          .setBody("same-origin-confirm"),
      )

      portalClient.openSchoolReport(
        viewUrl = hostileServer.url("/reports/view?id=demo").toString(),
        confirmUrl = server.url("/reports/confirm?id=demo").toString(),
      ).use { download ->
        assertEquals("same-origin-confirm", download.byteStream().bufferedReader().readText())
      }

      assertEquals(0, hostileServer.requestCount)
      server.takeRequest()
      assertEquals("/reports/confirm?id=demo", server.takeRequest().path)
    } finally {
      hostileServer.shutdown()
    }
  }

  @Test
  fun openSchoolReport_refreshesRejectedSessionOnceBeforeRetryingAsset() = runBlocking {
    enqueuePortalLogin(cookieValue = "session-old")
    server.enqueue(
      MockResponse()
        .setResponseCode(302)
        .addHeader("Location", server.url("/login")),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(302)
        .addHeader("Location", server.url("/login")),
    )
    enqueuePortalLogin(cookieValue = "session-fresh")
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/pdf")
        .setBody("fresh-session-pdf"),
    )

    portalClient.openSchoolReport(
      viewUrl = server.url("/reports/view?id=demo").toString(),
      confirmUrl = server.url("/reports/confirm?id=demo").toString(),
    ).use { download ->
      assertEquals("fresh-session-pdf", download.byteStream().bufferedReader().readText())
    }

    val requests = List(5) { server.takeRequest() }
    assertEquals(
      listOf(PortalLoginApiPath, "/reports/view?id=demo", "/reports/confirm?id=demo", PortalLoginApiPath, "/reports/view?id=demo"),
      requests.map { it.path },
    )
    assertTrue(requests.last().getHeader("Cookie").orEmpty().contains("PHPSESSID=session-fresh"))
  }

  @Test
  fun openSchoolReport_neverReturnsHtmlWhenBothCandidatesAreInvalid() = runBlocking {
    enqueuePortalLogin()
    repeat(2) {
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .addHeader("Content-Type", "application/octet-stream")
          .setBody("<!doctype html><html><body>Contenuto non disponibile</body></html>"),
      )
    }

    try {
      portalClient.openSchoolReport(
        viewUrl = server.url("/reports/view?id=demo").toString(),
        confirmUrl = server.url("/reports/confirm?id=demo").toString(),
      )
      fail("Expected ClassevivaNetworkException")
    } catch (exception: ClassevivaNetworkException) {
      assertTrue(exception.message.orEmpty().contains("HTML"))
    }
  }

  @Test
  fun portalLogin_usesAuthApiWithoutTouchingTheLoginPage() = runBlocking {
    // La pagina di login rimanda all'accesso SPID su un altro dominio: si entra da AuthApi.
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .addHeader("Set-Cookie", "PHPSESSID=api-session; Path=/; HttpOnly")
        .setBody("""{"data":{"auth":{"loggedIn":true,"verified":true}}}"""),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/pdf")
        .setBody("pdf-after-api-login"),
    )

    portalClient.openSchoolReport(
      viewUrl = server.url("/reports/view?id=demo").toString(),
      confirmUrl = null,
    ).use { download ->
      assertEquals("pdf-after-api-login", download.byteStream().bufferedReader().readText())
    }

    val apiRequest = server.takeRequest()
    assertEquals("POST", apiRequest.method)
    assertEquals(PortalLoginApiPath, apiRequest.path)
    val form = apiRequest.body.readUtf8()
    assertTrue(form.contains("uid=student-demo"))
    assertTrue(form.contains("pwd=password-demo"))
    val reportRequest = server.takeRequest()
    assertEquals("/reports/view?id=demo", reportRequest.path)
    assertTrue(reportRequest.getHeader("Cookie").orEmpty().contains("PHPSESSID=api-session"))
  }

  @Test
  fun portalLogin_fallsBackToLoginFormWhenAuthApiIsMissing() = runBlocking {
    server.enqueue(MockResponse().setResponseCode(404))
    enqueueLoginForm(cookieValue = "form-session")
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/pdf")
        .setBody("pdf-after-form-login"),
    )

    portalClient.openSchoolReport(
      viewUrl = server.url("/reports/view?id=demo").toString(),
      confirmUrl = null,
    ).use { download ->
      assertEquals("pdf-after-form-login", download.byteStream().bufferedReader().readText())
    }

    assertEquals(
      listOf(PortalLoginApiPath, "/login", "/session", "/reports/view?id=demo"),
      List(4) { server.takeRequest().path },
    )
  }

  @Test
  fun portalLogin_respectsAnExplicitRefusalEvenOnHttpError() = runBlocking {
    server.enqueue(jsonResponse("""{"data":{"auth":{"loggedIn":false}}}""").setResponseCode(403))
    enqueueLoginForm(cookieValue = "form-session")
    repeat(3) { server.enqueue(MockResponse().setResponseCode(404)) }
    repeat(2) {
      val error = runCatching {
        portalClient.openSchoolReport(server.url("/reports/demo").toString(), null).close()
      }.exceptionOrNull()
      assertEquals("Il portale ha rifiutato l'accesso.", error?.message)
    }
    assertEquals(1, server.requestCount)
  }

  /** ClasseViva sospende l'accesso dopo cinque password sbagliate: un no non si riprova, ne' col form ne' al giro dopo. */
  @Test
  fun portalLogin_sendsARefusedPasswordOnlyOnce() = runBlocking {
    var now = 1_000_000L
    portalClient = PortalClient(
      sessionStorage = sessionStorage,
      loggingInterceptor = HttpLoggingInterceptor(),
      portalLoginUrl = server.url("/login").toString(),
      nowEpochMillis = { now },
    )
    fun refusal() = jsonResponse("""{"data":{"auth":{"loggedIn":false,"errors":["credenziali"]}}}""")
      .addHeader("Set-Cookie", "PHPSESSID=anonima; Path=/; HttpOnly")
    suspend fun open() = runCatching {
      portalClient.openSchoolReport(viewUrl = server.url("/reports/view?id=demo").toString(), confirmUrl = null).close()
    }.exceptionOrNull()

    server.enqueue(refusal())
    enqueueLoginForm(cookieValue = "form-session")
    repeat(3) { assertEquals("Il portale ha rifiutato l'accesso.", open()?.message) }
    assertEquals(1, server.requestCount)
    assertEquals(PortalLoginApiPath, server.takeRequest().path)

    now += 6L * 60L * 60L * 1000L
    open()
    assertTrue("dopo sei ore si puo' riprovare", server.requestCount > 1)
  }

  @Test
  fun homeworksIndex_logsInResolvesWhoAmIAndCarriesCookie() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(jsonResponse("""{ "id": 9123456, "ident": "S7654321X" }"""))
    server.enqueue(jsonResponse("""{ "items": [$HomeworksIndexItem] }"""))

    val homework = portalClient.getHomeworksIndex(fallbackStudentId = "312345").single()

    assertEquals(PortalLoginApiPath, server.takeRequest().path)
    assertEquals("/rest/w1/misc/whoami", server.takeRequest().path)
    val homeworkRequest = server.takeRequest()
    assertEquals("/rest/w1/students/9123456/homeworks/index", homeworkRequest.path)
    assertTrue(homeworkRequest.getHeader("Cookie").orEmpty().contains("PHPSESSID=session-demo"))
    assertEquals("hw-48213", homework.id)
  }

  @Test
  fun homeworksIndex_logsInAgainOnceWhenTheSessionIsRejected() = runBlocking {
    enqueuePortalLogin(cookieValue = "stale")
    server.enqueue(jsonResponse("""{ "id": 9123456 }"""))
    server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/home/app/default/login.php"))
    enqueuePortalLogin(cookieValue = "fresh")
    server.enqueue(jsonResponse("""{ "id": 9123456 }"""))
    server.enqueue(jsonResponse("""{ "items": [$HomeworksIndexItem] }"""))

    val homeworks = portalClient.getHomeworksIndex(fallbackStudentId = null)

    assertEquals(1, homeworks.size)
    assertEquals(6, server.requestCount)
    repeat(5) { server.takeRequest() }
    assertTrue(server.takeRequest().getHeader("Cookie").orEmpty().contains("PHPSESSID=fresh"))
  }

  @Test
  fun homeworksIndex_a429StopsThePortalForTheRestOfTheRound() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(jsonResponse("""{ "id": 9123456 }"""))
    server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "60"))

    withRequestBrake {
      assertTrue(runCatching { portalClient.getHomeworksIndex(fallbackStudentId = null) }.isFailure)
      assertEquals(60_000L, requestsStoppedBy()?.retryAfterMillis)
      val sent = server.requestCount
      assertTrue(runCatching { portalClient.getHomeworksIndex(fallbackStudentId = null) }.isFailure)
      assertEquals(sent, server.requestCount)
    }
  }

  @Test
  fun homeworksIndex_usesFallbackIdWhenWhoAmIFails() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(MockResponse().setResponseCode(404))
    server.enqueue(jsonResponse("""{ "items": [] }"""))

    val homeworks = portalClient.getHomeworksIndex(fallbackStudentId = "312345")

    assertTrue(homeworks.isEmpty())
    server.takeRequest()
    server.takeRequest()
    assertEquals("/rest/w1/students/312345/homeworks/index", server.takeRequest().path)
  }

  @Test
  fun homeworksIndex_failsOnLoginPageInsteadOfReturningNothing() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(jsonResponse("""{ "id": 9123456 }"""))
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "text/html")
        .setBody("<html><body>Pagina</body></html>"),
    )

    try {
      portalClient.getHomeworksIndex(fallbackStudentId = null)
      fail("An HTML page must not be read as an empty list of homework")
    } catch (exception: ClassevivaNetworkException) {
      assertEquals(3, server.requestCount)
    }
  }

  private val absenceForm = SchoolForm("55", "2025-2026", absenceId = "18") {}
  private val boardForm = SchoolForm("55", "2025-2026", notice =
    dev.antigravity.classevivaexpressive.core.domain.model.Communication("21", "22", "CIR", "Gita", "", "Scuola", "2026-03-20", false)
  ) {}

  // La 8.0.1 ha l'indirizzo della Bacheca fisso e controlla l'host anche dopo il POST.
  // Il server locale riceve tutto, la prova confronta la richiesta effettiva.
  private fun legacyPost(html: String, reply: Boolean = false, certificate: Boolean = false): okhttp3.mockwebserver.RecordedRequest = runBlocking {
    val local = server.url("/pagina")
    val interceptor = io.mockk.mockk<HttpLoggingInterceptor>()
    io.mockk.every { interceptor.intercept(any()) } answers {
      val chain = firstArg<okhttp3.Interceptor.Chain>()
      val request = chain.request()
      val url = request.url.newBuilder().scheme(local.scheme).host(local.host).port(local.port).build()
      chain.proceed(request.newBuilder().url(url).build())
    }
    val client = PortalClient(sessionStorage, interceptor, local.toString())
    enqueuePortalLogin()
    server.enqueue(MockResponse().setBody(html))
    server.enqueue(MockResponse().setBody("ok"))
    if (certificate) {
      io.mockk.mockkStatic(android.util.Base64::class)
      io.mockk.every { android.util.Base64.decode("cHJvdmE=", 0) } returns "prova".toByteArray()
    }
    try {
      val pdf = if (certificate) dev.antigravity.classevivaexpressive.core.domain.model.AttachmentPayload(
        "prova.pdf", "application/pdf", "cHJvdmE=",
      ) else null
      runCatching {
        if (reply) client.replyNoticeboard(local.toString(), "Presente", target = boardForm)
        else client.justifyAbsence(local.toString(), null, "Visita", pdf, target = absenceForm)
      }
      assertEquals(3, server.requestCount)
      repeat(2) { server.takeRequest() }
      server.takeRequest().also { assertEquals("POST", it.method) }
    } finally {
      if (certificate) io.mockk.unmockkStatic(android.util.Base64::class)
    }
  }

  @Test fun compat801HistoricForm() {
    val request = legacyPost("<form action='/giustifica'><input name='token' value='18'><input name='giustifica'></form>")
    assertEquals("/giustifica", request.path)
    assertEquals("token=18&giustifica=Visita", request.body.readUtf8())
  }

  @Test fun compat801Giustificazione() {
    val request = legacyPost("<form><textarea name='giustificazione'></textarea></form>")
    assertEquals("giustificazione=Visita", request.body.readUtf8())
  }

  @Test fun compat801MotivoGiustifica() {
    val request = legacyPost("<form><input name='motivo_giustifica'></form>")
    assertEquals("motivo_giustifica=Visita", request.body.readUtf8())
  }

  @Test fun compat801RispostaTesto() {
    val request = legacyPost("<form><input name='risposta_testo'></form>", reply = true)
    assertEquals("risposta_testo=Presente", request.body.readUtf8())
  }

  @Test fun compat801CertificatePlaceholder() {
    val request = legacyPost("""
      <form><textarea name='nota' placeholder='Giustificazione'></textarea><input type='file' name='pdf'></form>
    """, certificate = true)
    val body = request.body.readUtf8()
    assertTrue("name=\"nota\"" in body && "Visita" in body)
    assertTrue("name=\"pdf\"" in body && "prova.pdf" in body && "\r\nprova\r\n" in body)
  }

  @Test fun compat801OptionalCheckbox() {
    val request = legacyPost("<form action='/giustifica'><input name='justify'><input name='opzione' type='checkbox'></form>")
    assertTrue("justify=Visita" in request.body.readUtf8())
  }

  @Test fun compat801AutonomousRelation() {
    val request = legacyPost("<button class='rispondi_testo' relazione_id='31'></button>", reply = true)
    assertEquals("action=insert_risposta_testo&relazione_id=31&testo_risposta=Presente", request.body.readUtf8())
  }

  @Test fun compat801OnlyOneUsableForm() {
    val request = legacyPost("""
      <form action='/reply'><textarea name='reply'></textarea></form>
      <form action='/invia'><input name='cerca'></form>
    """, reply = true)
    assertEquals("/reply", request.path)
    assertEquals("reply=Presente", request.body.readUtf8())
  }

  private val file = AttachmentPayload("prova.pdf", "application/pdf", "cHJvdmE=")

  private fun actionPage(html: String, answer: String = "ok"): String {
    enqueuePortalLogin()
    server.enqueue(MockResponse().setBody(html))
    server.enqueue(MockResponse().setBody(answer))
    return server.url("/pagina").toString()
  }

  @Test
  fun portalDiscoveryKeepsTheFirstActionOfEachKind() = runBlocking {
    val page = actionPage("""
      <a href="/r1">Rispondi</a><a href="/r2">Rispondi</a>
      <a href="/f1">Carica</a><a href="/f2">Carica</a>
    """)
    val detail = checkNotNull(portalClient.getNoticeboardDetail(page))
    assertEquals(server.url("/r1").toString(), detail.replyUrl)
    assertEquals(server.url("/f1").toString(), detail.fileUploadUrl)
  }

  @Test
  fun aLinkIsNotAJustificationPost() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(MockResponse().setBody("<a href='/modulo'>Giustifica</a>"))
    server.enqueue(MockResponse().setBody("<form></form>"))
    val sent = runCatching { portalClient.justifyAbsence(server.url("/pagina").toString(), null, "Visita", target = absenceForm) }
    assertEquals(2, server.requestCount)
    assertTrue(sent.isFailure)
  }

  @Test
  fun aReplyLinkDoesNotSubmitText() = runBlocking {
    val page = actionPage("<a href='/modulo'>Rispondi</a>")
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Presente", target = boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun anUploadLinkDoesNotSubmitAFile() = runBlocking {
    val page = actionPage("<a href='/modulo'>Carica</a>")
    assertTrue(runCatching { portalClient.uploadNoticeboard(page, file, target = boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun hiddenAndDisabledFieldsCannotReceiveAReply() = runBlocking {
    val page = actionPage("""
      <form action='/rispondi'><input type='hidden' name='reply_id' value='17'>
      <textarea disabled name='risposta'></textarea><input type='submit' name='invia'></form>
    """)
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Presente", target = boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aCertificateCannotPickTheFirstOfTwoAbsences() = runBlocking {
    val page = actionPage("""
      <form action='/giustifica?id=17'><input type='file' name='cert'></form>
      <form action='/giustifica?id=19'><input type='file' name='cert'></form>
    """)
    assertTrue(runCatching { portalClient.justifyAbsence(page, null, null, file, target = absenceForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aReplyCannotPickTheFirstOfTwoNotices() = runBlocking {
    val page = actionPage("""
      <button class='rispondi_testo' relazione_id='12'></button>
      <button class='rispondi_testo' relazione_id='13'></button>
    """)
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Presente", target = boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aDifferentIdOrAnUncheckedConfirmationStopsThePost() = runBlocking {
    enqueuePortalLogin()
    val forms = listOf(
      "<form action='/giustifica?id=17'><input name='motivo'></form>",
      "<form action='/giustifica' data-absence-id='17'><input name='motivo'></form>",
      "<form action='/giustifica' studentId='56'><input name='motivo'></form>",
      "<form action='/giustifica'><input name='motivo'><input type='hidden' name='schoolYearId' value='2024-2025'></form>",
      "<form action='/giustifica'><input name='motivo'><button data-student-id='56'>Giustifica</button></form>",
      "<form action='/giustifica'><input name='motivo'><input type='checkbox' required></form>",
      "<form action='/giustifica'><input name='evtId' type='hidden' value='17'><input name='motivo'></form>",
      "<form action='/giustifica'><input name='codice'></form>",
      "<form action='/giustifica'><input name='motivo'><input name='reason'></form>",
      "<form action='/giustifica'><input name='motivo'><input type='checkbox' name='conferma' required></form>",
    )
    forms.forEach { server.enqueue(MockResponse().setBody(it)) }
    server.enqueue(MockResponse().setBody("ok"))
    for ((index, form) in forms.withIndex()) {
      val failure = runCatching { portalClient.justifyAbsence(server.url("/pagina?id=18").toString(), null, "Visita", target = absenceForm) }
      assertTrue(form, failure.isFailure)
      assertEquals(2 + index, server.requestCount)
    }
  }

  @Test
  fun aSubmitButtonCannotChangeTheDestination() = runBlocking {
    val page = actionPage("<form action='/giustifica'><input name='motivo'><button formaction='/giustifica?id=17'>Giustifica</button></form>")
    val result = runCatching { portalClient.justifyAbsence(page, null, "Visita", target = absenceForm) }
    assertTrue(result.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun conflictingEventCodeCannotReceiveAFile() = runBlocking {
    val notice = dev.antigravity.classevivaexpressive.core.domain.model.Communication(
      "12", "13", "CIR", "Gita", "", "Scuola", "2026-03-20", false,
    )
    val page = actionPage("<form action='/carica?pubId=13&amp;evtCode=CF'><input type='file' name='file'></form>")
    assertTrue(runCatching { portalClient.uploadNoticeboard(page, file, SchoolForm("55", "2025-2026", notice = notice) {}) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test fun theMatchingFormAndItsButtonOwnThePost() = runBlocking {
    val page = actionPage("""
      <form action='/giustifica?id=17'><input name='giustifica'></form>
      <form action='/giustifica?id=18'><input name='giustifica'>
        <input type='submit' name='annulla' value='Annulla'>
        <button name='azione' value='ok' formaction='/conferma?id=18'>Giustifica</button>
      </form>
    """)
    portalClient.justifyAbsence(page, null, "Visita", target = absenceForm)
    repeat(2) { server.takeRequest() }
    val post = server.takeRequest()
    assertEquals("/conferma?id=18", post.path)
    assertEquals("giustifica=Visita&azione=ok", post.body.readUtf8())
  }

  @Test fun selectOneOfSeveralRelationsInsideAForm() = runBlocking {
    val page = actionPage("""
      <form action='/rispondi'>
        <button class='rispondi_testo' relazione_id='11'></button>
        <button class='rispondi_testo' relazione_id='12'></button>
      </form>
    """) + "?relazione_id=12"
    portalClient.replyNoticeboard(page, "Presente", target = boardForm)
    repeat(2) { server.takeRequest() }
    assertTrue("relazione_id=12" in server.takeRequest().body.readUtf8())
  }

  @Test fun aDedicatedButtonCannotIgnoreTheStudentOfItsForm() = runBlocking {
    val page = actionPage("""
      <form><input type='hidden' name='studentId' value='99'>
      <button class='rispondi_file' relazione_id='31'>Carica</button></form>
    """)
    assertTrue(runCatching { portalClient.uploadNoticeboard(page, file, boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test fun theRightSiteLinkIsChosenAmongDifferentAbsences() = runBlocking {
    val page = actionPage("<a href='/giustifica?id=17'>Giustifica</a><a href='/giustifica?id=18'>Giustifica</a>")
    val failure = runCatching { portalClient.justifyAbsence(page, null, null, target = absenceForm) }.exceptionOrNull()
    assertEquals(server.url("/giustifica?id=18").toString(), (failure as? dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite)?.url)
    assertEquals(2, server.requestCount)
  }

  @Test fun aKnownNoticeboardPathCannotPointToAnotherPublication() = runBlocking {
    val page = actionPage("<form action='/rest/v1/students/55/noticeboard/reply/CIR/99/101'><textarea name='reply'></textarea></form>")
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Presente", boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test fun aReplyCannotFillAReasonBelongingToAnotherAction() = runBlocking {
    val page = actionPage("<form action='/rispondi'><input name='motivo'></form>")
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Presente", boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test fun anOptionalCheckboxDoesNotSendConsent() = runBlocking {
    val page = actionPage("<form><input name='giustifica'><input type='checkbox' name='consenso' value='si'></form>")
    portalClient.justifyAbsence(page, null, "Visita", target = absenceForm)
    repeat(2) { server.takeRequest() }
    assertEquals("giustifica=Visita", server.takeRequest().body.readUtf8())
  }

  @Test fun theSiteActionOpensTheActualLink() = runBlocking {
    val page = actionPage("<a href='/modulo?id=18'>Giustifica</a>")
    val failure = runCatching { portalClient.justifyAbsence(page, null, null, target = absenceForm) }.exceptionOrNull()
    assertEquals(server.url("/modulo?id=18").toString(), (failure as? dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite)?.url)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aDifferentNoticeRelationStopsTheFile() = runBlocking {
    val page = actionPage("<button class='rispondi_file' relazione_id='12'></button>") + "?relazione_id=13"
    assertTrue(runCatching { portalClient.uploadNoticeboard(page, file, target = boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aDifferentPublicationCannotReceiveTheReplyOrFile() = runBlocking {
    val notice = dev.antigravity.classevivaexpressive.core.domain.model.Communication(
      "12", "13", "CIR", "Gita", "", "Scuola", "2026-03-20", false,
    )
    val target = SchoolForm("55", "2025-2026", notice = notice) {}
    enqueuePortalLogin()
    server.enqueue(MockResponse().setBody("<form action='/rispondi?pubId=14'><input name='risposta'></form>"))
    server.enqueue(MockResponse().setBody("<button class='rispondi_file' relazione_id='12' data-pub-id='14'></button>"))
    server.enqueue(MockResponse().setBody("ok"))
    val page = server.url("/pagina").toString()
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Sì", target) }.isFailure)
    assertTrue(runCatching { portalClient.uploadNoticeboard(page, file, target) }.isFailure)
    assertEquals(3, server.requestCount)
  }

  @Test
  fun aSingleRelationCanBeIndependentOfBothRestIds() = runBlocking {
    val notice = dev.antigravity.classevivaexpressive.core.domain.model.Communication(
      "12", "13", "CIR", "Gita", "", "Scuola", "2026-03-20", false,
    )
    val page = actionPage("<button class='rispondi_testo' relazione_id='14'></button>")
    portalClient.replyNoticeboard(page, "Sì", SchoolForm("55", "2025-2026", notice = notice) {})
    assertEquals(3, server.requestCount)
  }

  @Test
  fun aRelationExplicitlyRequestedByTheLinkCanHaveItsOwnId() = runBlocking {
    val notice = dev.antigravity.classevivaexpressive.core.domain.model.Communication(
      "12", "13", "CIR", "Gita", "", "Scuola", "2026-03-20", false,
    )
    val page = actionPage("<button class='rispondi_testo' relazione_id='14'></button>") + "?relazione_id=14"
    portalClient.replyNoticeboard(page, "Sì", SchoolForm("55", "2025-2026", notice = notice) {})
    assertEquals(3, server.requestCount)
  }

  @Test
  fun aLinkOnlyOffersCompletionOnTheSite() = runBlocking {
    val page = actionPage("<a href='/modulo'>Giustifica</a>")
    val failure = runCatching { portalClient.justifyAbsence(page, null, null, target = absenceForm) }.exceptionOrNull()
    assertEquals("Completa sul sito", failure?.message)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aCertificateNeedsANamedFileInput() = runBlocking {
    val page = actionPage("<form action='/giustifica'><input name='motivo'><input type='file'></form>")
    val failure = runCatching { portalClient.justifyAbsence(page, null, "Visita", file, target = absenceForm) }.exceptionOrNull()
    assertTrue(failure is ClassevivaNetworkException)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aCertificateAloneCannotReplaceTheReason() = runBlocking {
    val page = actionPage("<form action='/giustifica'><input type='file' name='cert'></form>")
    val failure = runCatching { portalClient.justifyAbsence(page, null, "Visita", file, target = absenceForm) }.exceptionOrNull()
    assertTrue(failure is ClassevivaNetworkException)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aJustificationSendsReasonAndCertificateInTheSameForm() = runBlocking {
    val page = actionPage("""
      <form action='/giustifica'><input type='hidden' name='giustifica_id' value='17'>
      <textarea name='motivo'></textarea><input type='file' name='cert'></form>
    """)
    portalClient.justifyAbsence(page, null, "Visita", file, target = SchoolForm("55", "2025-2026", absenceId = "17") {})
    assertEquals(3, server.requestCount)
    repeat(2) { server.takeRequest() }
    val request = server.takeRequest()
    assertEquals("POST", request.method)
    val body = request.body.readUtf8()
    assertTrue(body.contains("name=\"giustifica_id\"") && body.contains("17"))
    assertTrue(body.contains("name=\"motivo\"") && body.contains("Visita"))
    assertTrue(body.contains("name=\"cert\"") && body.contains("prova.pdf") && body.contains("\r\nprova\r\n"))
  }

  @Test
  fun replyKeepsTheOriginalFieldsAndLeavesVerificationToTheRegistry() = runBlocking {
    val form = "<form action='/invia'><input type='hidden' name='reply_id' value='17'><textarea name='reply'></textarea></form>"
    val page = actionPage(form, form)
    portalClient.replyNoticeboard(page, "Presente", target = boardForm)
    assertEquals(3, server.requestCount)
    repeat(2) { server.takeRequest() }
    assertEquals("reply_id=17&reply=Presente", server.takeRequest().body.readUtf8())
  }

  @Test
  fun aReplyFormWithAnUnrelatedFieldCannotSubmitAnEmptyReply() = runBlocking {
    val page = actionPage("<form action='/rispondi'><textarea name='note_interne'></textarea></form>")
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Presente", target = boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun noticeboardActionsStillSendTheirDedicatedFields() = runBlocking {
    val page = actionPage("<button class='rispondi_testo' relazione_id='12'></button>", """{"success":true}""")
    portalClient.replyNoticeboard(page, "Presente", target = boardForm)
    repeat(2) { server.takeRequest() }
    val reply = server.takeRequest()
    assertEquals("/sif/app/default/bacheca_personale.php", reply.path)
    assertEquals("action=insert_risposta_testo&relazione_id=12&testo_risposta=Presente", reply.body.readUtf8())
    server.enqueue(MockResponse().setBody("<button class='rispondi_file' relazione_id='13'></button>"))
    server.enqueue(MockResponse().setBody("ok"))
    portalClient.uploadNoticeboard(page, file, target = boardForm)
    server.takeRequest()
    val body = server.takeRequest().body.readUtf8()
    assertTrue(body.contains("insert_risposta_file") && body.contains("file_risposta") && body.contains("prova.pdf"))
  }

  @Test
  fun aFailedRedirectIsNotARefusalOfTheFile() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(MockResponse().setBody("<form action='/carica'><input type='file' name='file'></form>"))
    server.enqueue(MockResponse().setResponseCode(303).setHeader("Location", "/esito"))
    server.enqueue(MockResponse().setBody("""{"success":false}"""))
    val error = runCatching { portalClient.uploadNoticeboard(server.url("/pagina").toString(), file, target = boardForm) }.exceptionOrNull()
    assertTrue(error is PortalSubmissionUnconfirmedException)
    assertEquals(4, server.requestCount)
  }

  @Test fun aLoginWithOnlyTheFieldNameCannotConfirmAFile() = runBlocking {
    val page = actionPage("<form action='/upload'><input type='file' name='pdf'></form>",
      "<form><input name='password'></form>")
    val failure = runCatching { portalClient.uploadNoticeboard(page, file, boardForm) }.exceptionOrNull()
    assertTrue(failure is PortalSubmissionUnconfirmedException)
    assertEquals(3, server.requestCount)
  }

  @Test
  fun loginHtmlUnderAnOrdinaryAddressCannotConfirmThePost() = runBlocking {
    val page = actionPage("<form action='/giustifica'><input name='motivo'></form>",
      "<form><input type='password'></form>")
    assertTrue(runCatching { portalClient.justifyAbsence(page, null, "Visita", target = absenceForm) }.exceptionOrNull() is PortalSubmissionUnconfirmedException)
    assertEquals(3, server.requestCount)
  }

  @Test
  fun aSessionChangeWhileThePostReturnsCannotOfferARetry() = runBlocking {
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        if (request.path == PortalLoginApiPath) return MockResponse()
          .addHeader("Set-Cookie", "PHPSESSID=session-demo; Path=/; HttpOnly")
          .setBody("""{"data":{"auth":{"loggedIn":true}}}""")
        if (request.method == "GET") return MockResponse().setBody("<form action='/giustifica'><input name='motivo'></form>")
        portalClient.clearSession()
        return MockResponse().setBody("ok")
      }
    }
    val result = runCatching { portalClient.justifyAbsence(server.url("/pagina").toString(), null, "Visita", target = absenceForm) }
    assertTrue(result.exceptionOrNull() is PortalSubmissionUnconfirmedException)
    assertEquals(3, server.requestCount)
  }

  @Test
  fun aTimeoutResponseCannotReplayASchoolForm() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(MockResponse().setBody("<form action='/invia'><textarea name='reply'></textarea></form>"))
    server.enqueue(MockResponse().setResponseCode(408))
    server.enqueue(MockResponse().setBody("ok"))
    val error = runCatching { portalClient.replyNoticeboard(server.url("/pagina").toString(), "Presente", target = boardForm) }.exceptionOrNull()
    assertTrue(error?.message.orEmpty().contains("da verificare"))
    assertEquals(3, server.requestCount)
  }

  @Test
  fun justificationKeepsThePortalWaitEvenOutsideASyncRound() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(MockResponse().setBody("<form action='/giustifica'><input name='motivo'></form>"))
    server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "600"))
    val page = server.url("/pagina").toString()
    val failure = runCatching { portalClient.justifyAbsence(page, null, "Visita", target = absenceForm) }.exceptionOrNull()
    assertEquals(600_000L, (failure as? ClassevivaRateLimitedException)?.retryAfterMillis)
    assertEquals(3, server.requestCount)
  }

  @Test
  fun a429OnThePageCannotSubmitItsForm() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "120")
      .setBody("<form action='/giustifica'><input name='motivo'></form>"))
    server.enqueue(MockResponse().setBody("ok"))
    val failure = runCatching { portalClient.justifyAbsence(server.url("/pagina").toString(), null, "Visita", target = absenceForm) }.exceptionOrNull()
    assertEquals(120_000L, (failure as? ClassevivaRateLimitedException)?.retryAfterMillis)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun a429WhileOpeningThePortalStopsBeforeTheFallbackLogin() = runBlocking {
    server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "120"))
    server.enqueue(MockResponse().setResponseCode(503))
    val failure = runCatching { portalClient.justifyAbsence(server.url("/pagina").toString(), null, "Visita", target = absenceForm) }.exceptionOrNull()
    assertEquals(120_000L, (failure as? ClassevivaRateLimitedException)?.retryAfterMillis)
    assertEquals(1, server.requestCount)
  }

  private fun schoolForms(response: () -> MockResponse, check: (Throwable?) -> Unit) = runBlocking {
    enqueuePortalLogin()
    val forms = listOf(
      "<form action='/giustifica'><input name='motivo'></form>",
      "<form action='/rispondi'><textarea name='reply'></textarea></form>",
      "<form action='/carica'><input type='file' name='file'></form>",
    )
    for ((index, form) in forms.withIndex()) {
      server.enqueue(MockResponse().setBody(form))
      server.enqueue(response())
      val url = server.url("/pagina").toString()
      val failure = runCatching {
        when (index) {
          0 -> portalClient.justifyAbsence(url, null, "Visita", target = absenceForm)
          1 -> portalClient.replyNoticeboard(url, "Presente", target = boardForm)
          else -> portalClient.uploadNoticeboard(url, file, target = boardForm)
        }
      }.exceptionOrNull()
      check(failure)
      assertEquals(1 + 2 * (index + 1), server.requestCount)
      if (index == 0) server.takeRequest()
      assertEquals("GET", server.takeRequest().method)
      val posted = server.takeRequest()
      assertEquals("POST", posted.method)
      assertTrue(posted.bodySize > 0)
    }
  }

  @Test fun explicitReceiptForAllThreeForms() = schoolForms({ MockResponse().setResponseCode(204) }) {
    assertEquals(null, it)
  }

  @Test fun htmlAfterAPostMeansOnlyThatTheFormWasSent() = schoolForms({
    MockResponse().setBody("<main>Ricevuto</main>")
  }) { assertEquals(null, it) }

  @Test fun negative200IsNotAReceiptForAnyForm() = schoolForms({
    MockResponse().setBody("""{"success":false,"message":"Rifiutato"}""")
  }) { assertTrue(it is ClassevivaNetworkException && it !is PortalSubmissionUnconfirmedException) }

  @Test fun timedOutSchoolFormsAreNeverRepeated() = schoolForms({ MockResponse().setResponseCode(408) }) {
    assertTrue(it is PortalSubmissionUnconfirmedException)
  }

  @Test fun lostResponseAfterReceiptNeverRepeatsThePost() = schoolForms({
    MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
  }) { assertTrue(it is PortalSubmissionUnconfirmedException) }

  @Test fun changedPageCannotSubmitAnyForm() = runBlocking {
    enqueuePortalLogin()
    repeat(4) { server.enqueue(MockResponse().setBody("<form action='/altro'><input name='nome'></form>")) }
    val page = server.url("/pagina").toString()
    assertTrue(runCatching { portalClient.justifyAbsence(page, null, "Visita", target = absenceForm) }.isFailure)
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Sì", target = boardForm) }.isFailure)
    assertTrue(runCatching { portalClient.uploadNoticeboard(page, file, target = boardForm) }.isFailure)
    assertEquals(4, server.requestCount)
  }

  private fun jsonResponse(body: String): MockResponse =
    MockResponse()
      .setResponseCode(200)
      .addHeader("Content-Type", "application/json")
      .setBody(body)

  private fun enqueuePortalLogin(cookieValue: String = "session-demo") {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .addHeader("Set-Cookie", "PHPSESSID=$cookieValue; Path=/; HttpOnly")
        .setBody("""{"data":{"auth":{"loggedIn":true}}}"""),
    )
  }

  private fun enqueueLoginForm(cookieValue: String) {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "text/html")
        .setBody(
          """
          <html><body>
            <form action="/session" method="post">
              <input name="login" />
              <input name="password" type="password" />
            </form>
          </body></html>
          """.trimIndent(),
        ),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Set-Cookie", "PHPSESSID=$cookieValue; Path=/; HttpOnly")
        .setBody("ok"),
    )
  }

  private class TestSessionStorage : SessionStorage {
    private var session: UserSession? = null
    private var credentials: StoredCredentials? = null

    override fun readCurrentSession(): UserSession? = session

    override fun writeSession(session: UserSession) {
      this.session = session
    }

    override fun readStoredCredentials(): StoredCredentials? = credentials

    override fun writeCredentials(username: String, password: String) {
      credentials = StoredCredentials(username, password)
    }

    override fun clear() {
      session = null
      credentials = null
    }
  }
}

private const val PortalLoginApiPath = "/auth-p7/app/default/AuthApi4.php?a=aLoginPwd"
