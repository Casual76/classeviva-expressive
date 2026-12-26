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

  // Ogni riga riporta numero, versione, gesto, pagina, eventuale 302, richiesta attesa e HTML.
  @Test fun schoolSubmissions() = runBlocking {
    val cases = checkNotNull(PortalClientNetworkTest::class.java.getResource("/fixtures/invii.tsv")).readText().lines()
      .filter { it.isNotBlank() }.map { it.split('\t') }
    assertEquals((1..142).toList(), cases.map { it.first().toInt() })
    for (case in cases) {
      val (number, _, gesture, path, redirect) = case
      val expected = case[5]
      val html = case[6]
      val before = server.requestCount
      server.dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = when {
          request.path == PortalLoginApiPath -> jsonResponse("""{"data":{"auth":{"loggedIn":true}}}""")
            .addHeader("Set-Cookie", "PHPSESSID=session-demo; Path=/; HttpOnly")
          request.method == "POST" && number == "47" -> MockResponse().setResponseCode(303).setHeader("Location", "/fine")
          request.method == "POST" -> MockResponse().setBody("ok")
          request.path == "/fine" -> jsonResponse("""{"success":false}""")
          request.path == path && redirect != "-" -> MockResponse().setResponseCode(302).setHeader("Location", redirect)
          else -> MockResponse().setBody(html)
        }
      }
      val page = server.url(path).toString()
      val failure = runCatching {
        when (gesture) {
          "F" -> portalClient.uploadNoticeboard(page, file, boardForm)
          "T" -> portalClient.replyNoticeboard(page, "Sì+A", boardForm)
          else -> portalClient.justifyAbsence(page, null, "Visita".takeUnless { gesture == "G0" }, file.takeIf { gesture == "GC" }, absenceForm)
        }
      }.exceptionOrNull()
      val requests = List(server.requestCount - before) { server.takeRequest() }
      val calls = buildList {
        if (before == 0) add("POST $PortalLoginApiPath")
        add("GET $path")
        if (redirect != "-") add("GET $redirect")
        if (expected.startsWith('/')) add("POST " + expected.substringBefore(' '))
        if (number == "47") add("GET /fine")
      }
      assertEquals(number, calls, requests.map { "${it.method} ${it.path}" })
      if (expected.startsWith('/')) assertEquals(number, expected, requests.single { it.method == "POST" && it.path != PortalLoginApiPath }.submission())
      when {
        expected == "STOP" -> assertTrue("$number: $failure", failure is dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite)
        expected.startsWith("SITO ") -> assertEquals(number, server.url(expected.substringAfter(' ')).toString(),
          (failure as? dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite)?.url)
        number == "47" -> assertTrue(number, failure is PortalSubmissionUnconfirmedException)
        else -> assertEquals(number, null, failure)
      }
    }
  }

  private fun RecordedRequest.submission(): String {
    val type = checkNotNull(getHeader("Content-Type"))
    val content = body.readUtf8()
    if (type == "application/x-www-form-urlencoded") return "$path U" + if (content.isEmpty()) "" else " $content"
    assertTrue(type, type.startsWith("multipart/form-data; boundary="))
    val boundary = type.substringAfter("boundary=")
    val parts = content.split("--$boundary")
    assertEquals("--\r\n", parts.last())
    return "$path M " + parts.drop(1).dropLast(1).joinToString(", ") { part ->
      val headers = part.substringBefore("\r\n\r\n")
      val name = headers.substringAfter("name=\"").substringBefore('"')
      val value = part.substringAfter("\r\n\r\n").removeSuffix("\r\n")
      if ("filename=" !in headers) "$name=$value" else {
        val filename = headers.substringAfter("filename=\"").substringBefore('"')
        val mime = headers.substringAfter("Content-Type: ").substringBefore("\r\n")
        "$name=@$filename($mime)=$value"
      }
    }
  }

  @Test fun homeworkKeepsTheFirstFormAndItsOriginalControls() = runBlocking {
    val page = actionPage("""
      <button class=rispondi_file relazione_id=""></button><button class=rispondi_file relazione_id=31></button>
      <form action='/consegna'><input name=invia><input type=checkbox name=opzione value=si></form>
      <form action='/altra'><input name=invia></form>
    """)
    // Il controllo finale dei Compiti riconosce solo il dominio ufficiale. Qui conta la richiesta.
    runCatching { portalClient.submitHomework(page, "Svolto", null) }
    assertEquals(3, server.requestCount)
    repeat(2) { server.takeRequest() }
    assertEquals("/consegna U invia=Svolto&opzione=si", server.takeRequest().submission())
  }

  @Test fun aDedicatedLinkWithTheRightPublicationPostsOnce() = runBlocking {
    val page = actionPage("<a class=rispondi_testo relazione_id=31 href='/reply?pubId=22'>Rispondi</a>")
    portalClient.replyNoticeboard(page, "Sì", boardForm)
    assertEquals(3, server.requestCount)
    repeat(2) { server.takeRequest() }
    assertEquals("/sif/app/default/bacheca_personale.php U action=insert_risposta_testo&relazione_id=31&testo_risposta=S%C3%AC",
      server.takeRequest().submission())
  }

  @Test fun theHistoricalFieldIsTheLastResortWhenThereIsNoTextControl() = runBlocking {
    val page = actionPage("<form action='/reply?pubId=22'><input type=hidden name=risposta_testo value=precedente><button>Rispondi</button></form>") + "?pubId=22"
    portalClient.replyNoticeboard(page, "Presente", boardForm)
    repeat(2) { server.takeRequest() }
    assertEquals("/reply?pubId=22 U risposta_testo=Presente", server.takeRequest().submission())
  }

  @Test fun aRedirectToAnotherStudentCannotReachThePost() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/students/56/dest"))
    server.enqueue(MockResponse().setBody("<form action='/reply'><textarea name='reply'></textarea></form>"))
    server.enqueue(MockResponse().setBody("ok"))
    assertTrue(runCatching { portalClient.replyNoticeboard(server.url("/p").toString(), "Sì", boardForm) }.isFailure)
    assertEquals(3, server.requestCount)
  }

  @Test fun onlyAnExplicitDifferentSchoolYearStopsTheAction() = runBlocking {
    enqueuePortalLogin()
    for (year in listOf("2025", "2026", "2025/26", "2025-2026")) {
      server.enqueue(MockResponse().setBody("<form action='/g?evtId=18&anno=$year'><input name=giustifica></form>"))
      server.enqueue(MockResponse().setBody("ok"))
      portalClient.justifyAbsence(server.url("/p").toString(), null, "Visita", target = absenceForm)
    }
    assertEquals(9, server.requestCount)
  }

  @Test fun aFormOfAnotherPublicationLeavesTheOneOfThis() = runBlocking {
    val page = actionPage("""
      <form action='/a?pubId=23'><textarea name=reply></textarea></form>
      <form action='/b?pubId=22'><textarea name=reply></textarea></form>
    """) + "?pubId=22"
    portalClient.replyNoticeboard(page, "Sì", boardForm)
    repeat(2) { server.takeRequest() }
    assertEquals("/b?pubId=22", server.takeRequest().path)
  }

  @Test fun theRequestItselfMustNameThisAbsence() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(MockResponse().setBody("<form action='/giustifica'><textarea name=motivo></textarea><button>Giustifica</button></form>"))
    server.enqueue(MockResponse().setBody("<form action='/giustifica'><input type=hidden name=evtId value=18><textarea name=motivo></textarea><button>Giustifica</button></form>"))
    server.enqueue(MockResponse().setBody("ok"))
    val page = server.url("/libretto").toString()
    val refused = runCatching { portalClient.justifyAbsence(page, null, "Visita", target = absenceForm) }.exceptionOrNull()
    assertEquals(page, (refused as? dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite)?.url)
    assertEquals(2, server.requestCount)
    portalClient.justifyAbsence(page, null, "Visita", target = absenceForm)
    assertEquals(4, server.requestCount)
  }

  @Test fun theLinkOfThisAbsenceWinsOverTheConfirmationOfSomethingElse() = runBlocking {
    val page = actionPage("""
      <form action='/cerca'><input name=q></form>
      <form action='/profilo'><input type=hidden name=op value=conferma_email><button>Conferma email</button></form>
      <a href='/giustifica?evtId=18'>Giustifica</a>
    """)
    val error = runCatching { portalClient.justifyAbsence(page, null, null, target = absenceForm) }.exceptionOrNull()
    assertEquals(2, server.requestCount)
    assertEquals(server.url("/giustifica?evtId=18").toString(),
      (error as? dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite)?.url)
  }

  @Test fun aStyledReplyFieldStillBelongsToItsOwnPublication() = runBlocking {
    val page = actionPage("""
      <form action='/reply?pubId=22'><textarea class=rispondi_testo name=reply data-pub-id=23></textarea></form>
    """) + "?pubId=22"
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Sì", boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test fun siblingActionDoesNotChangeThePublicationOfAnInputButton() = runBlocking {
    val page = actionPage("""
      <form><input type=button class=rispondi_testo data-pub-id=22 relazione_id=31>
      <input type=button class=rispondi_testo data-pub-id=23 relazione_id=32></form>
    """)
    portalClient.replyNoticeboard(page, "Sì", boardForm)
    repeat(2) { server.takeRequest() }
    assertEquals("/sif/app/default/bacheca_personale.php U action=insert_risposta_testo&relazione_id=31&testo_risposta=S%C3%AC",
      server.takeRequest().submission())
  }

  @Test fun aBlankJustificationPrefersTheSpecificForm() = runBlocking {
    val page = actionPage("<form action='/altro'>Conferma</form><form action='/g?evtId=18'><button>Giustifica</button></form>")
    portalClient.justifyAbsence(page, null, null, target = absenceForm)
    repeat(2) { server.takeRequest() }
    assertEquals("/g?evtId=18", server.takeRequest().path)
  }

  @Test fun theChosenReasonDoesNotEndUpInTheNotesInsteadOfTheList() = runBlocking {
    val page = actionPage("""
      <form action='/g?evtId=18'><select name=giustificazione><option value=Malattia selected>Malattia</option>
      <option value=Visita>Visita</option></select><textarea name=note></textarea></form>
    """)
    portalClient.justifyAbsence(page, null, "Visita", target = absenceForm)
    repeat(2) { server.takeRequest() }
    assertEquals("/g?evtId=18 U giustificazione=Visita&note=", server.takeRequest().submission())
  }

  @Test fun aSelectedAbsenceIdCannotReceiveTheReason() = runBlocking {
    val page = actionPage("""
      <form action='/g'><select name=giustifica_id><option value=17 selected>17 novembre</option>
      <option value=18>18 novembre</option></select><textarea name=giustifica></textarea></form>
    """)
    assertTrue(runCatching { portalClient.justifyAbsence(page, null, "Visita", target = absenceForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test fun theChosenAbsenceInAListIsSentAsItIs() = runBlocking {
    val page = actionPage("""
      <form action='/g'><select name=giustifica_id><option value=17>17 novembre</option>
      <option value=18 selected>18 novembre</option></select><textarea name=giustifica></textarea></form>
    """)
    portalClient.justifyAbsence(page, null, "Visita", target = absenceForm)
    repeat(2) { server.takeRequest() }
    assertEquals("/g U giustifica_id=18&giustifica=Visita", server.takeRequest().submission())
  }

  @Test fun theReasonMustNotReplaceTheOnlyAbsenceId() = runBlocking {
    val page = actionPage("<form action='/g'><input type=hidden name=giustifica_id value=18><button>Conferma</button></form>")
    assertTrue(runCatching { portalClient.justifyAbsence(page, null, "Visita", target = absenceForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test fun anUnrelatedMessageIsNotAFallbackForAnotherPublication() = runBlocking {
    val page = actionPage("""
      <form action='/reply?pubId=23'><textarea name=reply></textarea></form>
      <form action='/invia'><input name=message></form>
    """) + "?pubId=22"
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Presente", boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test fun anotherPublicationCannotHideTheHistoricalFieldOfThisOne() = runBlocking {
    val page = actionPage("""
      <form action='/reply?pubId=22'><input type=hidden name=risposta_testo value=precedente><button>Rispondi</button></form>
      <form action='/reply?pubId=23'><textarea name=reply></textarea></form>
    """)
    portalClient.replyNoticeboard(page, "Presente", boardForm)
    repeat(2) { server.takeRequest() }
    assertEquals("/reply?pubId=22 U risposta_testo=Presente", server.takeRequest().submission())
  }

  @Test fun theOnlyTextareaTakesPrecedenceOverTechnicalValues() = runBlocking {
    val page = actionPage("""
      <form action='/rispondi?pubId=22'><input type=hidden name=reply_token value=x><textarea name=note></textarea>
      <input type=submit name=invia value=rispondi></form>
    """) + "?pubId=22"
    portalClient.replyNoticeboard(page, "Presente", boardForm)
    repeat(2) { server.takeRequest() }
    assertEquals("reply_token=x&note=Presente&invia=rispondi", server.takeRequest().body.readUtf8())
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
      <a href="/vecchio.pdf">File allegato</a>
      <a href="/r1">Rispondi</a><a href="/r2">Rispondi</a>
      <a href="/f1">Carica</a><a href="/f2">Carica</a>
    """)
    val detail = checkNotNull(portalClient.getNoticeboardDetail(page, setOf(server.url("/vecchio.pdf").toString())))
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
  fun anUploadLinkDoesNotSubmitAFile() = runBlocking {
    val page = actionPage("<a href='/modulo'>Carica</a>") + "?pubId=22"
    assertTrue(runCatching { portalClient.uploadNoticeboard(page, file, target = boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aCertificateCannotPickTheFirstOfTwoAbsences() = runBlocking {
    val page = actionPage("""
      <form action='/giustifica?id=17'><input type='file' name='cert'><button>Giustifica</button></form>
      <form action='/giustifica?id=19'><input type='file' name='cert'><button>Giustifica</button></form>
    """)
    assertTrue(runCatching { portalClient.justifyAbsence(page, null, null, file, target = absenceForm) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aDifferentIdOrAnUncheckedConfirmationStopsThePost() = runBlocking {
    enqueuePortalLogin()
    val forms = listOf(
      "<form action='/giustifica?evtId=18' data-absence-id='17'><input name='motivo'><button>Giustifica</button></form>",
      "<form action='/giustifica?evtId=18' studentId='56'><input name='motivo'><button>Giustifica</button></form>",
      "<form action='/giustifica?evtId=18'><input name='motivo'><input type='hidden' name='schoolYearId' value='2024-2025'><button>Giustifica</button></form>",
      "<form action='/giustifica?evtId=18'><input name='motivo'><input type='checkbox' required><button>Giustifica</button></form>",
      "<form action='/giustifica?evtId=18'><input name='evtId' type='hidden' value='17'><input name='motivo'><button>Giustifica</button></form>",
      "<form action='/giustifica?evtId=18'><input name='codice'><button>Giustifica</button></form>",
      "<form action='/giustifica?evtId=18'><input name='motivo'><input name='reason'><button>Giustifica</button></form>",
      "<form action='/giustifica?evtId=18'><input name='motivo'><input type='checkbox' name='conferma' required><button>Giustifica</button></form>",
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
  fun conflictingEventCodeCannotReceiveAFile() = runBlocking {
    val notice = dev.antigravity.classevivaexpressive.core.domain.model.Communication(
      "12", "13", "CIR", "Gita", "", "Scuola", "2026-03-20", false,
    )
    val page = actionPage("<form action='/risposta/carica?pubId=13&amp;evtCode=CF'><input type='file' name='file'><button>Carica la risposta</button></form>")
    assertTrue(runCatching { portalClient.uploadNoticeboard(page, file, SchoolForm("55", "2025-2026", notice = notice) {}) }.isFailure)
    assertEquals(2, server.requestCount)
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
    """) + "?pubId=22"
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
    val page = actionPage("<form action='/rest/v1/students/55/noticeboard/reply/CIR/99/101'><textarea name='reply'></textarea></form>") + "?pubId=22"
    assertTrue(runCatching { portalClient.replyNoticeboard(page, "Presente", boardForm) }.isFailure)
    assertEquals(2, server.requestCount)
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
  fun aLinkOnlyOffersCompletionOnTheSite() = runBlocking {
    val page = actionPage("<a href='/modulo'>Giustifica</a>")
    val failure = runCatching { portalClient.justifyAbsence(page, null, null, target = absenceForm) }.exceptionOrNull()
    assertTrue(failure is dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite)
    assertTrue(failure?.message.orEmpty().startsWith("Questo modulo non è partito"))
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aCertificateNeedsANamedFileInput() = runBlocking {
    val page = actionPage("<form action='/giustifica?evtId=18'><input name='motivo'><input type='file'><button>Giustifica</button></form>")
    val failure = runCatching { portalClient.justifyAbsence(page, null, "Visita", file, target = absenceForm) }.exceptionOrNull()
    assertEquals(page, (failure as? dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite)?.url)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aJustificationSendsReasonAndCertificateInTheSameForm() = runBlocking {
    val page = actionPage("""
      <form action='/giustifica'><input type='hidden' name='giustifica_id' value='17'>
      <textarea name='motivo'></textarea><input type='file' name='cert'><button>Giustifica</button></form>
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

  @Test fun aLoginWithOnlyTheFieldNameCannotConfirmAFile() = runBlocking {
    val page = actionPage("<form action='/risposta/upload?pubId=22'><input type='file' name='pdf'><button>Carica la risposta</button></form>",
      "<form><input name='password'></form>") + "?pubId=22"
    val failure = runCatching { portalClient.uploadNoticeboard(page, file, boardForm) }.exceptionOrNull()
    assertTrue(failure is PortalSubmissionUnconfirmedException)
    assertEquals(3, server.requestCount)
  }

  @Test
  fun loginHtmlUnderAnOrdinaryAddressCannotConfirmThePost() = runBlocking {
    val page = actionPage("<form action='/giustifica?evtId=18'><input name='motivo'><button>Giustifica</button></form>",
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
        if (request.method == "GET") return MockResponse().setBody("<form action='/giustifica?evtId=18'><input name='motivo'><button>Giustifica</button></form>")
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
    server.enqueue(MockResponse().setBody("<form action='/invia?pubId=22'><textarea name='reply'></textarea></form>"))
    server.enqueue(MockResponse().setResponseCode(408))
    server.enqueue(MockResponse().setBody("ok"))
    val error = runCatching { portalClient.replyNoticeboard(server.url("/pagina?pubId=22").toString(), "Presente", target = boardForm) }.exceptionOrNull()
    assertTrue(error?.message.orEmpty().contains("da verificare"))
    assertEquals(3, server.requestCount)
  }

  @Test
  fun justificationKeepsThePortalWaitEvenOutsideASyncRound() = runBlocking {
    enqueuePortalLogin()
    server.enqueue(MockResponse().setBody("<form action='/giustifica?evtId=18'><input name='motivo'><button>Giustifica</button></form>"))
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
      .setBody("<form action='/giustifica?evtId=18'><input name='motivo'><button>Giustifica</button></form>"))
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
      "<form action='/giustifica?evtId=18'><input name='motivo'><button>Giustifica</button></form>",
      "<form action='/rispondi?pubId=22'><textarea name='reply'></textarea></form>",
      "<form action='/risposta/carica?pubId=22'><input type='file' name='file'><button>Carica la risposta</button></form>",
    )
    for ((index, form) in forms.withIndex()) {
      server.enqueue(MockResponse().setBody(form))
      server.enqueue(response())
      val url = server.url(if (index == 0) "/pagina" else "/pagina?pubId=22").toString()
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
