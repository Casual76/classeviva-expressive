package dev.antigravity.classevivaexpressive.core.network.client

import com.google.gson.GsonBuilder
import dev.antigravity.classevivaexpressive.core.datastore.SessionStorage
import dev.antigravity.classevivaexpressive.core.datastore.StoredCredentials
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class RestClientNetworkTest {
  private lateinit var server: MockWebServer
  private lateinit var sessionStorage: TestSessionStorage
  private lateinit var authService: ClassevivaAuthService
  private lateinit var apiService: ClassevivaApiService
  private lateinit var apiSessionManager: ApiSessionManager
  private lateinit var restClient: ClassevivaRestClient

  @Before
  fun setUp() {
    io.mockk.mockkStatic(android.util.Log::class)
    io.mockk.every { android.util.Log.i(any(), any()) } returns 0
    io.mockk.every { android.util.Log.e(any(), any(), any()) } returns 0

    server = MockWebServer()
    server.start()
    sessionStorage = TestSessionStorage()

    val json = Json {
      ignoreUnknownKeys = true
      encodeDefaults = true
    }
    val gson = GsonBuilder().create()
    val testOriginPolicy = RestOriginPolicy.fromBaseUrl(server.url("/rest/"))
    val headersInterceptor = ClassevivaHeadersInterceptor(testOriginPolicy)
    authService = buildAuthService(gson, headersInterceptor)
    apiSessionManager = ApiSessionManager(sessionStorage, authService)
    val authTokenInterceptor = AuthTokenInterceptor(sessionStorage, testOriginPolicy)
    val authenticator = SessionAuthenticator(apiSessionManager, testOriginPolicy)
    apiService = buildApiService(gson, headersInterceptor, authTokenInterceptor, authenticator)
    restClient = ClassevivaRestClient(json, apiService, authService, apiSessionManager)
  }

  @After
  fun tearDown() {
    server.shutdown()
  }

  @Test
  fun login_sendsOfficialHeadersAndPayload() = runBlocking {
    server.enqueue(
      jsonResponse(
        """
        {
          "token": "token-1",
          "ident": "312345",
          "firstName": "Ada",
          "lastName": "Lovelace"
        }
        """.trimIndent(),
      ),
    )

    val result = restClient.login("312345", "secret")
    val request = server.takeRequest()

    assertEquals("token-1", result.token)
    assertEquals("312345", result.studentId)
    assertEquals("/rest/v1/auth/login", request.path)
    assertEquals("POST", request.method)
    // Scritti per intero: confrontati con le costanti, un valore cambiato per sbaglio non si vedrebbe.
    assertEquals("CVVS/std/4.1.7 Android/10", request.getHeader("User-Agent"))
    assertEquals("Tg1NWEwNGIgIC0K", request.getHeader("Z-Dev-ApiKey"))
    val body = request.body.readUtf8()
    assertTrue(body.contains("\"uid\":\"312345\""))
    assertTrue(body.contains("\"pass\":\"secret\""))
    assertTrue(body.contains("\"app\":\"CVVS\""))
    assertTrue(body.contains("\"login\":\"0\""))
    assertTrue(body.contains("\"multipleToken\":\"multiple\""))
  }

  @Test
  fun getAgenda_formatsDatesAndInjectsToken() = runBlocking {
    setActiveSession(token = "token-agenda", studentId = "312345")
    server.enqueue(jsonResponse("""{ "agenda": [] }"""))

    restClient.getAgenda("2026-03-01", "2026-03-07")
    val request = server.takeRequest()

    assertEquals("/rest/v1/students/312345/agenda/all/20260301/20260307", request.path)
    assertEquals("token-agenda", request.getHeader("Z-Auth-Token"))
    assertEquals(UserAgent, request.getHeader("User-Agent"))
    assertEquals(DevApiKey, request.getHeader("Z-Dev-ApiKey"))
  }

  @Test
  fun getMaterials_acceptsLegacyWrapperAndDirectNestedArrays() = runBlocking {
    setActiveSession(token = "token-materials", studentId = "312345")
    server.enqueue(jsonResponse(fixture("didactics_direct_arrays.json")))

    val material = restClient.getMaterials().single()
    val request = server.takeRequest()

    assertEquals("/rest/v1/students/312345/didactics", request.path)
    assertEquals("content-01", material.id)
    assertEquals("Dispensa introduttiva", material.title)
  }

  @Test
  fun openMaterialStream_leavesAuthenticatedBodyForCallerConsumption() = runBlocking {
    setActiveSession(token = "token-material", studentId = "312345")
    server.enqueue(
      MockResponse()
        .addHeader("Content-Type", "application/pdf")
        .setBody("streamed-material"),
    )
    val item = MaterialItem(
      id = "content-01",
      teacherId = "teacher",
      teacherName = "Docente",
      folderId = "folder",
      folderName = "Cartella",
      title = "Dispensa.pdf",
      objectId = "object",
      objectType = "FILE",
      sharedAt = "2026-04-01",
      capabilityState = CapabilityState(),
    )

    val payload = restClient.openMaterialStream(item).use { stream ->
      assertEquals("application/pdf", stream.mimeType)
      stream.byteStream().bufferedReader().readText()
    }
    val request = server.takeRequest()

    assertEquals("streamed-material", payload)
    assertEquals("/rest/v1/students/312345/didactics/item/content-01", request.path)
    assertEquals("token-material", request.getHeader("Z-Auth-Token"))
  }

  @Test
  fun linkMaterial_resolvesOnlySafeExternalHttpsUrlAndNeverStartsAuthenticatedDownload() = runBlocking {
    val linkItem = MaterialItem(
      id = "content-link",
      teacherId = "teacher",
      teacherName = "Docente",
      folderId = "folder",
      folderName = "Cartella",
      title = "Risorsa esterna",
      objectId = "object-link",
      objectType = "LINK",
      sharedAt = "2026-04-02",
      capabilityState = CapabilityState(),
      attachments = listOf(
        RemoteAttachment(
          id = "content-link",
          name = "Risorsa esterna",
          url = "https://example.edu/materiali/risorsa",
        ),
      ),
    )

    assertEquals(
      "https://example.edu/materiali/risorsa",
      restClient.resolveMaterialExternalUrl(linkItem),
    )
    assertNull(
      restClient.resolveMaterialExternalUrl(
        linkItem.copy(
          attachments = listOf(
            RemoteAttachment(
              id = "unsafe",
              name = "URL non sicuro",
              url = "http://example.edu/materiali/risorsa",
            ),
          ),
        ),
      ),
    )

    try {
      restClient.openMaterialStream(linkItem)
      fail("Expected ClassevivaNetworkException")
    } catch (exception: ClassevivaNetworkException) {
      assertTrue(exception.message.orEmpty().contains("URL esterno"))
    }
    assertEquals(0, server.requestCount)
  }

  @Test
  fun getSchoolbooks_acceptsTopLevelBooksArray() = runBlocking {
    setActiveSession(token = "token-books", studentId = "312345")
    server.enqueue(jsonResponse(fixture("schoolbooks_direct_books.json")))

    val course = restClient.getSchoolbooks().single()
    val request = server.takeRequest()

    assertEquals("/rest/v1/students/312345/schoolbooks", request.path)
    assertEquals("GET", request.method)
    assertEquals("9780000000001", course.books.single().isbn)
  }

  @Test
  fun getDocuments_postsWithoutBodyAndCombinesCollectionsUsingRemoteHash() = runBlocking {
    setActiveSession(token = "token-documents", studentId = "312345")
    server.enqueue(jsonResponse(fixture("documents_combined.json")))

    val documents = restClient.getDocuments()
    val request = server.takeRequest()

    assertEquals("/rest/v1/students/312345/documents", request.path)
    assertEquals("POST", request.method)
    assertEquals(0L, request.body.size)
    assertEquals(2, documents.size)
    assertTrue(documents.all { it.restReadUrl?.endsWith(it.remoteHash.orEmpty()) == true })
    assertTrue(documents.all { it.confirmUrl?.endsWith(it.remoteHash.orEmpty()) == true })
  }

  @Test
  fun getDocuments_retriesWithGetOnlyFor400InvalidPayload() = runBlocking {
    setActiveSession(token = "token-documents", studentId = "312345")
    server.enqueue(
      MockResponse()
        .setResponseCode(400)
        .addHeader("Content-Type", "application/json")
        .setBody("""{ "error": "invalid payload" }"""),
    )
    server.enqueue(jsonResponse("""{ "documents": [] }"""))

    assertTrue(restClient.getDocuments().isEmpty())
    val postRequest = server.takeRequest()
    val getRequest = server.takeRequest()

    assertEquals("POST", postRequest.method)
    assertEquals(0L, postRequest.body.size)
    assertEquals("GET", getRequest.method)
    assertEquals(postRequest.path, getRequest.path)
  }

  @Test
  fun getDocuments_doesNotRetryOther400Responses() = runBlocking {
    setActiveSession(token = "token-documents", studentId = "312345")
    server.enqueue(
      MockResponse()
        .setResponseCode(400)
        .addHeader("Content-Type", "application/json")
        .setBody("""{ "error": "student not enabled" }"""),
    )

    try {
      restClient.getDocuments()
      fail("Expected ClassevivaNetworkException")
    } catch (exception: ClassevivaNetworkException) {
      assertTrue(exception.message.orEmpty().contains("400"))
    }

    assertEquals("POST", server.takeRequest().method)
    assertEquals(1, server.requestCount)
  }

  @Test
  fun getDocuments_doesNotSynthesizeRestUrlsWhenHashIsMissing() = runBlocking {
    setActiveSession(token = "token-documents", studentId = "312345")
    server.enqueue(
      jsonResponse(
        """
        {
          "documents": [
            { "id": "document-without-hash", "desc": "Documento senza hash" }
          ]
        }
        """.trimIndent(),
      ),
    )

    val document = restClient.getDocuments().single()

    assertNull(document.remoteHash)
    assertNull(document.restReadUrl)
    assertNull(document.viewUrl)
    assertNull(document.confirmUrl)
  }

  @Test
  fun openDocumentStream_usesRemoteHashWithoutBufferingBody() = runBlocking {
    setActiveSession(token = "token-documents", studentId = "312345")
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/pdf")
        .setBody("sanitized-pdf-placeholder"),
    )
    val document = DocumentItem(
      id = "local-document-id",
      title = "Documento dimostrativo",
      detail = "Documento",
      remoteHash = "remote-hash-01",
    )

    val (mimeType, payload) = restClient.openDocumentStream(document).use { stream ->
      stream.mimeType to stream.byteStream().bufferedReader().readText()
    }
    val request = server.takeRequest()

    assertEquals("/rest/v1/students/312345/documents/read/remote-hash-01", request.path)
    assertEquals("application/pdf", mimeType)
    assertEquals("sanitized-pdf-placeholder", payload)
  }

  @Test
  fun checkDocument_postsRemoteHashInsteadOfLocalDocumentId() = runBlocking {
    setActiveSession(token = "token-documents", studentId = "312345")
    server.enqueue(jsonResponse("""{ "checked": true }"""))
    val document = DocumentItem(
      id = "local-document-id",
      title = "Documento dimostrativo",
      detail = "Documento",
      remoteHash = "remote-hash-02",
    )

    restClient.checkDocument(document)
    val request = server.takeRequest()

    assertEquals("/rest/v1/students/312345/documents/check/remote-hash-02", request.path)
    assertEquals("POST", request.method)
  }

  @Test
  fun checkDocument_rejectsMissingRemoteHashWithoutNetworkCall() = runBlocking {
    setActiveSession(token = "token-documents", studentId = "312345")
    val document = DocumentItem(
      id = "local-document-id",
      title = "Documento senza hash",
      detail = "Documento",
    )

    try {
      restClient.checkDocument(document)
      fail("Expected ClassevivaNetworkException")
    } catch (exception: ClassevivaNetworkException) {
      assertTrue(exception.message.orEmpty().contains("hash remoto"))
    }

    assertEquals(0, server.requestCount)
  }

  @Test
  fun dynamicRestUrl_rejectsHostileOriginWhileOfficialOriginReceivesCredentials() = runBlocking {
    setActiveSession(token = "token-origin-guard", studentId = "312345")
    val hostileServer = MockWebServer().apply { start() }
    try {
      val hostileDocument = DocumentItem(
        id = "hostile-document",
        title = "Documento esterno",
        detail = "Documento",
        restReadUrl = hostileServer.url("/rest/v1/file").toString(),
      )

      try {
        restClient.openDocumentStream(hostileDocument)
        fail("Expected ClassevivaNetworkException")
      } catch (exception: ClassevivaNetworkException) {
        assertTrue(exception.message.orEmpty().isNotBlank())
      }
      assertEquals(0, hostileServer.requestCount)

      server.enqueue(MockResponse().addHeader("Content-Type", "application/pdf").setBody("safe"))
      val officialItem = MaterialItem(
        id = "official-material",
        teacherId = "teacher",
        teacherName = "Docente",
        folderId = "folder",
        folderName = "Cartella",
        title = "Materiale.pdf",
        objectId = "object",
        objectType = "FILE",
        sharedAt = "2026-04-01",
        capabilityState = CapabilityState(),
      )
      restClient.openMaterialStream(officialItem).use { stream ->
        assertEquals("safe", stream.byteStream().bufferedReader().readText())
      }
      val officialRequest = server.takeRequest()
      assertEquals("token-origin-guard", officialRequest.getHeader("Z-Auth-Token"))
      assertEquals(DevApiKey, officialRequest.getHeader("Z-Dev-ApiKey"))

      server.enqueue(
        MockResponse()
          .setResponseCode(302)
          .addHeader("Location", hostileServer.url("/rest/redirect-target")),
      )
      hostileServer.enqueue(MockResponse().setBody("redirected-without-credentials"))
      restClient.openMaterialStream(officialItem.copy(id = "redirect-material")).use { stream ->
        assertEquals("redirected-without-credentials", stream.byteStream().bufferedReader().readText())
      }
      val redirectSourceRequest = server.takeRequest()
      val redirectTargetRequest = hostileServer.takeRequest()
      assertEquals("token-origin-guard", redirectSourceRequest.getHeader("Z-Auth-Token"))
      assertEquals(DevApiKey, redirectSourceRequest.getHeader("Z-Dev-ApiKey"))
      assertNull(redirectTargetRequest.getHeader("Z-Auth-Token"))
      assertNull(redirectTargetRequest.getHeader("Z-Dev-ApiKey"))
      assertNull(redirectTargetRequest.getHeader(SkipAuthHeader))
    } finally {
      hostileServer.shutdown()
    }
  }

  @Test
  fun getCommunicationDetail_postsOfficialPayloadToReadEndpoint() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    server.enqueue(
      jsonResponse(
        """
        {
          "items": [
            {
              "id": "99",
              "pubId": "99",
              "evtCode": "CIR",
              "cntTitle": "Circolare",
              "itemText": "Preview",
              "authorName": "Scuola",
              "evtDate": "20260320"
            }
          ]
        }
        """.trimIndent(),
      ),
    )
    server.enqueue(jsonResponse("""{ "item": { "text": "Dettaglio" } }"""))

    restClient.getCommunicationDetail(pubId = "99", evtCode = "CIR")

    server.takeRequest()
    val readRequest = server.takeRequest()
    assertEquals("/rest/v1/students/312345/noticeboard/read/CIR/99/101", readRequest.path)
    assertEquals("POST", readRequest.method)
    val body = readRequest.body.readUtf8()
    assertTrue(body.contains("\"pubId\":99"))
    assertTrue(body.contains("\"cntId\":99"))
    assertTrue(body.contains("\"evtCode\":\"CIR\""))
  }

  private fun answerableCommunication() = Communication(
    id = "9357479",
    pubId = "24510451",
    evtCode = "CF",
    title = "3B - entrata posticipata",
    contentPreview = "Preview",
    sender = "Scuola",
    date = "2026-05-07",
    read = false,
    needsAck = true,
    needsJoin = true,
  )

  @Test
  fun anEmptyOrRateLimitedDetailCannotVerifyAReplyOrStartAnotherRequest() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    server.enqueue(jsonResponse("{}"))
    server.enqueue(MockResponse().setResponseCode(429))
    server.enqueue(jsonResponse("""{"items":[]}"""))
    val detail = restClient.getCommunicationDetail(answerableCommunication())
    assertEquals("Preview", detail.content)
    assertTrue(!detail.replyChecked)
    assertEquals(1, server.requestCount)
    assertTrue(runCatching { restClient.getCommunicationDetail(answerableCommunication()) }.isFailure)
    assertEquals(2, server.requestCount)
  }

  @Test
  fun aDifferentStudentInTheReadingCannotConfirmAnAction() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    server.enqueue(jsonResponse("""{"item":{"text":"Gita","studentId":"56"},"reply":{"replText":"Sì"}}"""))
    val detail = restClient.getCommunicationDetail(answerableCommunication())
    assertEquals("Gita", detail.content)
    assertEquals("Sì", detail.replyText)
    assertTrue(!detail.replyChecked)
    val row = """"evtId":"a","evtDate":"20260325","evtCode":"ABA0","justified":true"""
    for (body in listOf("""{"studentId":56,"events":[{$row}]}""", """{"events":[{"studentId":56,$row}]}""")) {
      server.enqueue(jsonResponse(body))
      val absence = restClient.getAbsences().single()
      assertTrue(absence.justified && !absence.explicit)
    }
  }

  @Test
  fun informationalNoticeCannotBeDeclinedEvenIfTheServerWouldEchoFalse() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    val informational = answerableCommunication().copy(needsJoin = false, needsAck = false)
    server.enqueue(jsonResponse("""{"reply":{"replJoin":false,"replSign":false}}"""))
    server.enqueue(jsonResponse("""{"reply":{"replJoin":false,"replSign":false}}"""))
    assertTrue(runCatching { restClient.respondNoticeboard(informational, join = false) }.isFailure)
    assertTrue(runCatching { restClient.respondNoticeboard(informational, sign = false) }.isFailure)
    assertEquals(0, server.requestCount)
  }

  @Test
  fun respondNoticeboard_joinPostsOnlyTheAnswerOnTheReadEndpoint() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    server.enqueue(
      jsonResponse(
        """{ "item": { "title": "t", "text": "Testo" }, "reply": { "replJoin": true, "replText": null, "replFile": null, "replSign": null } }""",
      ),
    )

    val detail = restClient.respondNoticeboard(answerableCommunication(), join = true)

    val request = server.takeRequest()
    assertEquals("/rest/v1/students/312345/noticeboard/read/CF/24510451/101", request.path)
    assertEquals("POST", request.method)
    assertEquals("token-notice", request.getHeader("Z-Auth-Token"))
    assertTrue(request.getHeader("Content-Type").orEmpty().startsWith("application/json"))
    assertEquals("""{"join":true}""", request.body.readUtf8())
    assertEquals(NoticeboardReply.YES, detail.communication.joinReply)
    assertTrue(detail.communication.read)
    // Niente indirizzi inventati: la vecchia `noticeboard/join/...` non esiste su ClasseViva.
    assertEquals(1, server.requestCount)
  }

  @Test
  fun respondNoticeboard_declineJoinIsKeptEvenWhenClasseVivaWritesItsDefaultFalse() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" }, "reply": { "replJoin": false, "replSign": null } }"""))

    val detail = restClient.respondNoticeboard(answerableCommunication(), join = false)

    assertEquals("""{"join":false}""", server.takeRequest().body.readUtf8())
    assertEquals(NoticeboardReply.NO, detail.communication.joinReply)
  }

  @Test
  fun respondNoticeboard_signAndRefusal() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" }, "reply": { "replJoin": false, "replSign": true } }"""))
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" }, "reply": { "replJoin": false, "replSign": false } }"""))

    val signed = restClient.respondNoticeboard(answerableCommunication(), sign = true)
    val refused = restClient.respondNoticeboard(answerableCommunication(), sign = false)

    assertEquals("""{"sign":true}""", server.takeRequest().body.readUtf8())
    assertEquals("""{"sign":false}""", server.takeRequest().body.readUtf8())
    assertEquals(NoticeboardReply.YES, signed.communication.signReply)
    assertEquals(NoticeboardReply.NO, refused.communication.signReply)
  }

  @Test
  fun respondNoticeboard_failsWhenClasseVivaDidNotRegisterTheAnswer() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    // Il «si'» non scritto, la firma rimasta senza risposta, e una lettura senza il blocco `reply`.
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" }, "reply": { "replJoin": false, "replSign": null } }"""))
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" }, "reply": { "replJoin": false, "replSign": null } }"""))
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" } }"""))
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" }, "reply": {} }"""))

    val join = runCatching { restClient.respondNoticeboard(answerableCommunication(), join = true) }
    val sign = runCatching { restClient.respondNoticeboard(answerableCommunication(), sign = false) }
    val noReply = runCatching { restClient.respondNoticeboard(answerableCommunication(), join = false) }
    // Il «no» vuole il `false` scritto: un blocco vuoto non prova niente.
    val emptyReply = runCatching { restClient.respondNoticeboard(answerableCommunication(), join = false) }

    assertTrue(join.exceptionOrNull() is ClassevivaNetworkException)
    assertTrue(join.exceptionOrNull()?.message.orEmpty().contains("adesione"))
    assertTrue(sign.exceptionOrNull() is ClassevivaNetworkException)
    assertTrue(sign.exceptionOrNull()?.message.orEmpty().contains("firma"))
    assertTrue(noReply.exceptionOrNull() is ClassevivaNetworkException)
    assertTrue(emptyReply.exceptionOrNull() is ClassevivaNetworkException)
  }

  @Test
  fun markNoticeboardRead_rejectsErrorsInsideHttp200() = runBlocking {
    setActiveSession(token = "fixture", studentId = "312345")
    for (body in listOf("""{"error":"Invalid payload","reply":{}}""", """{"success":false,"item":{}}""", "{}")) {
      server.enqueue(jsonResponse(body))
      val result = runCatching { restClient.markNoticeboardRead(answerableCommunication()) }
      assertTrue(result.exceptionOrNull() is ClassevivaUnrecognizedPayloadException)
    }
  }

  @Test
  fun markNoticeboardRead_returnsTheRepliesSavedOnClasseViva() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    server.enqueue(jsonResponse("""{ "items": [ { "pubId": "24510451", "cntId": "9357479", "evtCode": "CF", "cntTitle": "Gita" } ] }"""))
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" }, "reply": { "replJoin": false, "replSign": true } }"""))
    server.enqueue(jsonResponse("""{ "items": [] }"""))
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" } }"""))

    val withReplies = restClient.markNoticeboardRead(pubId = "24510451", evtCode = "CF")
    val withoutReplies = restClient.markNoticeboardRead(pubId = "24510451", evtCode = "CF")

    assertEquals(NoticeboardServerReplies(joined = false, signed = true), withReplies)
    assertNull(withoutReplies)
  }

  /** Con la riga gia' in mano la bacheca non si riscarica, e a ClasseViva arriva lo stesso `cntId` di prima. */
  @Test
  fun markNoticeboardRead_ofAKnownRowIsASingleRequest() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    server.enqueue(jsonResponse("""{ "items": [ { "pubId": "24510451", "cntId": "9357479", "evtCode": "CF", "cntTitle": "Gita" } ] }"""))
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" }, "reply": { "replJoin": false, "replSign": true } }"""))
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" }, "reply": { "replJoin": false, "replSign": true } }"""))

    val known = restClient.getCommunications().single()
    val replies = restClient.markNoticeboardRead(known)
    server.takeRequest()
    val read = server.takeRequest()

    assertEquals(NoticeboardServerReplies(joined = false, signed = true), replies)
    assertEquals("POST", read.method)
    assertEquals("/rest/v1/students/312345/noticeboard/read/CF/24510451/101", read.path)
    assertEquals("""{"pubId":24510451,"cntId":9357479,"evtCode":"CF"}""", read.body.readUtf8())
    assertEquals(2, server.requestCount)
  }

  @Test
  fun tooManyRequestsIsNotAnyNetworkError() = runBlocking {
    setActiveSession(token = "token-notice", studentId = "312345")
    server.enqueue(MockResponse().setResponseCode(429))

    val error = runCatching { restClient.getCommunications() }.exceptionOrNull()

    assertTrue("$error", error is ClassevivaTooManyRequestsException)
    assertEquals("ClasseViva riceve troppe richieste, riprova tra qualche minuto.", error?.message)
  }

  @Test
  fun getProfile_retriesAfter401WithStatusReloginAndRetry() = runBlocking {
    setActiveSession(token = "stale-token", studentId = "312345", username = "312345", password = "secret")
    server.enqueue(MockResponse().setResponseCode(401))
    server.enqueue(MockResponse().setResponseCode(401))
    server.enqueue(
      jsonResponse(
        """
        {
          "token": "fresh-token",
          "ident": "312345",
          "firstName": "Ada",
          "lastName": "Lovelace"
        }
        """.trimIndent(),
      ),
    )
    server.enqueue(
      jsonResponse(
        """
        {
          "card": {
            "usrId": "312345",
            "firstName": "Ada",
            "lastName": "Lovelace",
            "classDesc": "5A"
          }
        }
        """.trimIndent(),
      ),
    )

    val profile = restClient.getProfile()

    assertEquals("Ada", profile.name)
    assertEquals("fresh-token", sessionStorage.currentSession?.token)

    val initialCardRequest = server.takeRequest()
    val statusRequest = server.takeRequest()
    val loginRequest = server.takeRequest()
    val retriedCardRequest = server.takeRequest()

    assertEquals("/rest/v1/students/312345/card", initialCardRequest.path)
    assertEquals("stale-token", initialCardRequest.getHeader("Z-Auth-Token"))
    assertEquals("/rest/v1/auth/status", statusRequest.path)
    assertEquals("stale-token", statusRequest.getHeader("Z-Auth-Token"))
    assertEquals("/rest/v1/auth/login", loginRequest.path)
    assertEquals("/rest/v1/students/312345/card", retriedCardRequest.path)
    assertEquals("fresh-token", retriedCardRequest.getHeader("Z-Auth-Token"))
  }

  @Test
  fun aDataWrapperAloneIsStillAnUnknownPayload() = runBlocking {
    setActiveSession(token = "token-abs", studentId = "312345")
    for (body in listOf("""{"data":[]}""", """{"data":[{"evtId":"a"}]}""", """{"events":[],"error":"no"}""")) {
      server.enqueue(jsonResponse(body))
      assertTrue(runCatching { restClient.getAbsences() }.exceptionOrNull() is ClassevivaUnrecognizedPayloadException)
    }
  }

  @Test
  fun ambiguousListsKeepTheOriginalRowsWithoutConfirmingThem() = runBlocking {
    setActiveSession(token = "token-abs", studentId = "312345")
    val rows = """[{"evtId":"a","evtDate":"20260325","evtCode":"ABA0","justified":true}]"""
    server.enqueue(jsonResponse("""{"events":[],"absences":$rows}"""))
    assertTrue(restClient.getAbsences().isEmpty())
    for (body in listOf(
      """{"events":$rows,"items":[]}""", """{"success":false,"events":$rows}""",
      """{"events":{"success":false,"items":$rows}}""", """{"events":$rows,"data":{"events":[]}}""",
      """{"status":"errore","events":$rows}""", """{"events":$rows,"result":"ko"}""",
    )) {
      server.enqueue(jsonResponse(body))
      val row = restClient.getAbsences("2026-03-01", "2026-03-31", true).single()
      assertEquals("a", row.id)
      assertTrue(row.justified && !row.explicit)
    }
    server.enqueue(jsonResponse("""{"events":$rows,"absences":$rows}"""))
    assertTrue(restClient.getAbsences().single().explicit)
  }

  @Test
  fun aNegativeEmptyListCannotProveThatAPendingRowDisappeared() = runBlocking {
    setActiveSession(token = "token-abs", studentId = "312345")
    val body = """{"success":false,"events":[]}"""
    server.enqueue(jsonResponse(body))
    assertTrue(restClient.getAbsences().isEmpty())
    server.enqueue(jsonResponse(body))
    server.enqueue(MockResponse().setResponseCode(404))
    server.enqueue(jsonResponse(body))
    repeat(2) {
      val failure = runCatching { restClient.getAbsences("2026-03-01", "2026-03-31", true) }.exceptionOrNull()
      assertTrue(failure is ClassevivaUnrecognizedPayloadException)
    }
  }

  @Test
  fun aBrokenOptionalJustificationDateCannotHideAnotherAbsence() = runBlocking {
    setActiveSession(token = "token-abs", studentId = "312345")
    server.enqueue(jsonResponse("""{"events":[
      {"evtId":"a","evtDate":"20260325","evtCode":"ABA0","justified":true,"justificationDate":"20261340"},
      {"evtId":"b","evtDate":"20260324","evtCode":"ABA0","justified":false,"justifyUrl":"/giustifica"}
    ]}"""))
    val rows = restClient.getAbsences()
    assertEquals(null, rows.single { it.id == "a" }.justificationDate)
    assertEquals(false, rows.single { it.id == "b" }.justified)
  }

  @Test
  fun getAbsencesInRange_404FallsBackToFullListInsideRange() = runBlocking {
    setActiveSession(token = "token-abs", studentId = "312345")
    server.enqueue(MockResponse().setResponseCode(404).setBody("""{ "error": "not found" }"""))
    server.enqueue(
      MockResponse().setResponseCode(200).setBody(
        """{ "events": [
          { "evtId": 1, "evtCode": "ABA0", "evtDate": "2026-09-21" },
          { "evtId": 2, "evtCode": "ABA0", "evtDate": "2025-05-10" }
        ] }""",
      ),
    )

    val absences = restClient.getAbsences("2026-09-01", "2027-08-31")

    assertEquals(listOf("2026-09-21"), absences.map { it.date })
    assertTrue(server.takeRequest().path.orEmpty().contains("/absences/details/20260901/20270831"))
    assertEquals("/rest/v1/students/312345/absences/details", server.takeRequest().path)
  }

  @Test
  fun getAbsencesInRange_404OnBothMeansNoAbsences() = runBlocking {
    setActiveSession(token = "token-abs-empty", studentId = "312345")
    server.enqueue(MockResponse().setResponseCode(404).setBody("""{ "error": "not found" }"""))
    server.enqueue(MockResponse().setResponseCode(404).setBody("""{ "error": "not found" }"""))

    assertEquals(emptyList<Any>(), restClient.getAbsences("2026-09-01", "2027-08-31"))
  }

  @Test
  fun getAbsencesInRange_otherErrorsStillFail() = runBlocking {
    setActiveSession(token = "token-abs-500", studentId = "312345")
    server.enqueue(MockResponse().setResponseCode(500).setBody("""{ "error": "boom" }"""))

    try {
      restClient.getAbsences("2026-09-01", "2027-08-31")
      fail("Expected ClassevivaNetworkException")
    } catch (exception: ClassevivaNetworkException) {
      assertTrue(exception.message.orEmpty().contains("500"))
    }
  }

  @Test
  fun getProfile_maps404ToDomainError() = runBlocking {
    setActiveSession(token = "token-404", studentId = "312345")
    server.enqueue(MockResponse().setResponseCode(404).setBody("""{ "error": "not found" }"""))

    try {
      restClient.getProfile()
      fail("Expected ClassevivaNetworkException")
    } catch (exception: ClassevivaNetworkException) {
      assertEquals("Risorsa Classeviva non trovata.", exception.message)
    }
  }

  @Test
  fun getProfile_maps500ToDomainError() = runBlocking {
    setActiveSession(token = "token-500", studentId = "312345")
    server.enqueue(MockResponse().setResponseCode(500).setBody("""{ "error": "boom" }"""))

    try {
      restClient.getProfile()
      fail("Expected ClassevivaNetworkException")
    } catch (exception: ClassevivaNetworkException) {
      assertEquals("Classeviva ha restituito un errore server (500).", exception.message)
    }
  }

  @Test
  fun getMaterials_mapsClosedSchoolYearToTypedError() = runBlocking {
    setActiveSession(token = "token-422", studentId = "312345")
    server.enqueue(
      MockResponse().setResponseCode(422).setBody(
        """{"statusCode":422,"error":"112:CvvRestApi/school year not started yet",""" +
          """"message":"you can only access from previous school year"}""",
      ),
    )

    try {
      restClient.getMaterials()
      fail("Expected ClassevivaSchoolYearNotStartedException")
    } catch (exception: ClassevivaSchoolYearNotStartedException) {
      assertEquals(
        "L'anno scolastico selezionato non è ancora stato aperto dalla scuola.",
        exception.message,
      )
    }
  }

  @Test
  fun getProfile_keepsUnrecognised422AsAGenericError() = runBlocking {
    setActiveSession(token = "token-422b", studentId = "312345")
    server.enqueue(MockResponse().setResponseCode(422).setBody("""{"error":"something else"}"""))

    try {
      restClient.getProfile()
      fail("Expected ClassevivaNetworkException")
    } catch (exception: ClassevivaSchoolYearNotStartedException) {
      fail("A 422 without the school-year marker must not be treated as a closed year")
    } catch (exception: ClassevivaNetworkException) {
      assertTrue(exception.message.orEmpty().startsWith("Classeviva ha risposto con 422"))
    }
  }

  /** The official app's route: v1 with the token, answering in the shape of the w1 section. */
  @Test
  fun getHomeworksSection_readsV1WithTheTokenInTheSectionShape() = runBlocking {
    setActiveSession(token = "token-hw", studentId = "312345")
    server.enqueue(jsonResponse("""{ "items": [$HomeworksIndexItem] }"""))

    val homework = restClient.getHomeworksSection().single()
    val request = server.takeRequest()

    assertEquals("/rest/v1/students/312345/homeworks", request.path)
    assertEquals("token-hw", request.getHeader("Z-Auth-Token"))
    assertEquals("hw-48213", homework.id)
    assertEquals("BIANCHI ANNA", homework.teacher)
  }

  @Test
  fun getHomeworksSection_rejectsAnotherShapeInsteadOfReadingItAsEmpty() = runBlocking {
    setActiveSession(token = "token-hw", studentId = "312345")
    server.enqueue(jsonResponse("""{ "homeworks": [] }"""))

    try {
      restClient.getHomeworksSection()
      fail("A response without items is not the section")
    } catch (exception: ClassevivaNetworkException) {
      assertTrue(exception.message.orEmpty().contains("Compiti"))
    }
  }

  @Test
  fun getHomeworksIndex_callsW1WithTokenAndParsesItems() = runBlocking {
    setActiveSession(token = "token-hw", studentId = "312345")
    server.enqueue(jsonResponse("""{ "items": [$HomeworksIndexItem] }"""))

    val homework = restClient.getHomeworksIndex().single()
    val request = server.takeRequest()

    assertEquals("/rest/w1/students/312345/homeworks/index", request.path)
    assertEquals("token-hw", request.getHeader("Z-Auth-Token"))
    assertEquals(DevApiKey, request.getHeader("Z-Dev-ApiKey"))
    assertEquals("hw-48213", homework.id)
    assertEquals("BIANCHI ANNA", homework.teacher)
  }

  @Test
  fun getHomeworksIndex_rejectsLoginPageServedAsSuccess() = runBlocking {
    setActiveSession(token = "token-hw", studentId = "312345")
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "text/html")
        .setBody("<html><body><form><input type=\"password\"></form></body></html>"),
    )

    try {
      restClient.getHomeworksIndex()
      fail("A login page must not be read as an empty list of homework")
    } catch (exception: ClassevivaNetworkException) {
      assertTrue(exception.message.orEmpty().contains("Compiti"))
    }
  }

  @Test
  fun getHomeworksIndex_doesNotRefreshTheRestSessionOnRejection() = runBlocking {
    setActiveSession(token = "token-hw", studentId = "312345", password = "secret")
    server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""))

    try {
      restClient.getHomeworksIndex()
      fail("A 401 from the homework section must surface as a failure")
    } catch (exception: ClassevivaNetworkException) {
      assertEquals(1, server.requestCount)
    }
  }

  @Test
  fun aRoundStopsAtTheFirst429AndOneOffRequestsDoNot() = runBlocking {
    setActiveSession(token = "token", studentId = "312345")
    server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "120"))
    server.enqueue(jsonResponse("""{ "agenda": [] }"""))

    withRequestBrake {
      val first = runCatching { restClient.getGrades() }.exceptionOrNull() as ClassevivaRateLimitedException
      assertEquals(120_000L, first.retryAfterMillis)
      assertTrue(runCatching { restClient.getAgenda("2026-03-01", "2026-03-07") }.exceptionOrNull() is ClassevivaRateLimitedException)
      assertTrue(runCatching { restClient.getHomeworksSection() }.exceptionOrNull() is ClassevivaRateLimitedException)
      assertEquals(1, server.requestCount)
    }
    restClient.getAgenda("2026-03-01", "2026-03-07")
    assertEquals(2, server.requestCount)
  }

  private fun buildAuthService(
    gson: com.google.gson.Gson,
    headersInterceptor: Interceptor,
  ): ClassevivaAuthService {
    val client = OkHttpClient.Builder()
      .addNetworkInterceptor(headersInterceptor)
      .build()
    return Retrofit.Builder()
      .baseUrl(server.url("/rest/"))
      .client(client)
      .addConverterFactory(GsonConverterFactory.create(gson))
      .build()
      .create(ClassevivaAuthService::class.java)
  }

  private fun buildApiService(
    gson: com.google.gson.Gson,
    headersInterceptor: Interceptor,
    authTokenInterceptor: Interceptor,
    authenticator: okhttp3.Authenticator,
  ): ClassevivaApiService {
    val client = OkHttpClient.Builder()
      .addInterceptor(RestAccountInterceptor(sessionStorage, RestOriginPolicy.fromBaseUrl(server.url("/rest/"))))
      .addNetworkInterceptor(authTokenInterceptor)
      .addNetworkInterceptor(headersInterceptor)
      .authenticator(authenticator)
      .build()
    return Retrofit.Builder()
      .baseUrl(server.url("/rest/"))
      .client(client)
      .addConverterFactory(GsonConverterFactory.create(gson))
      .build()
      .create(ClassevivaApiService::class.java)
  }

  private fun jsonResponse(body: String): MockResponse {
    return MockResponse()
      .setResponseCode(200)
      .addHeader("Content-Type", "application/json")
      .setBody(body)
  }

  private fun fixture(name: String): String {
    return checkNotNull(javaClass.classLoader?.getResource("fixtures/$name")) {
      "Fixture not found: $name"
    }.readText()
  }

  private fun setActiveSession(
    token: String,
    studentId: String,
    username: String = "studente",
    password: String? = null,
  ) {
    val session = UserSession(
      token = token,
      studentId = studentId,
      username = username,
      profile = StudentProfile(id = studentId, name = "Ada", surname = "Lovelace"),
    )
    sessionStorage.writeSession(session)
    password?.let { sessionStorage.writeCredentials(username = username, password = it) }
    restClient.setSession(session)
  }

  private class TestSessionStorage : SessionStorage {
    var currentSession: UserSession? = null
    private var credentials: StoredCredentials? = null

    override fun readCurrentSession(): UserSession? = currentSession

    override fun writeSession(session: UserSession) {
      currentSession = session
    }

    override fun readStoredCredentials(): StoredCredentials? = credentials

    override fun writeCredentials(username: String, password: String) {
      credentials = StoredCredentials(username = username, password = password)
    }

    override fun clear() {
      currentSession = null
      credentials = null
    }
  }
  @Test fun strictAgendaRejectsInventedRowsAndEveryMalformedSiblingWhileLegacyRemainsCompatible() = runBlocking {
    setActiveSession(token = "fixture", studentId = "312345")
    for (body in listOf(
      """{"agenda":[{}]}""",
      """{"agenda":[],"events":[{}]}""",
      """{"agenda":{"error":[]}}""",
      """{"agenda":[{"id":"1","date":"2026-02-30","title":"x"}]}"""
    )) {
      server.enqueue(jsonResponse(body))
      try { withStrictSchoolRead { restClient.getAgenda("2026-03-01", "2026-03-07") }; fail(body) }
      catch (_: ClassevivaNetworkException) { }
    }
    server.enqueue(jsonResponse("""{"agenda":[]}"""))
    assertTrue(withStrictSchoolRead { restClient.getAgenda("2026-03-01", "2026-03-07") }.isEmpty())
    server.enqueue(jsonResponse("""{"agenda":[{}]}"""))
    assertEquals(1, restClient.getAgenda("2026-03-01", "2026-03-07").size)
  }

  /** «Vuoto» e' una lista vuota sotto la chiave giusta; tutto il resto e' una risposta che non si capisce. */
  @Test fun everySectionTellsAnEmptyListFromAnUnrecognizedAnswer() = runBlocking {
    setActiveSession(token = "fixture", studentId = "312345")
    val sections: Map<String, suspend () -> List<Any>> = mapOf(
      "grades" to { restClient.getGrades() },
      "lessons" to { restClient.getLessons("2026-11-01", "2026-11-07") },
      "agenda" to { restClient.getAgenda("2026-11-01", "2026-11-07") },
      "events" to { restClient.getAbsences("2026-11-01", "2026-11-07") },
      "items" to { restClient.getCommunications() },
      "NTCL" to { restClient.getNotes() },
      "didacticts" to { restClient.getMaterials() },
      "documents" to { restClient.getDocuments() },
      "schoolbooks" to { restClient.getSchoolbooks() },
      "periods" to { restClient.getPeriods() },
      "subjects" to { restClient.getSubjects() },
      "homeworks" to { restClient.getHomeworks() },
    )
    for ((key, read) in sections) {
      for (empty in listOf("""{"$key":[]}""", """{"altro":1,"$key":[]}""")) {
        server.enqueue(jsonResponse(empty))
        assertEquals("$key: $empty", emptyList<Any>(), read())
      }
      for (unknown in listOf("{}", """{"error":"sessione"}""", """{"errors":[]}""", """{"$key":null}""", """{"$key":{}}""")) {
        server.enqueue(jsonResponse(unknown))
        val failure = runCatching { read() }.exceptionOrNull()
        assertTrue("$key: $unknown -> $failure", failure is ClassevivaUnrecognizedPayloadException)
      }
    }
    server.enqueue(jsonResponse("{}"))
    assertTrue(runCatching { restClient.getHomeworksIndex() }.exceptionOrNull() is ClassevivaUnrecognizedPayloadException)
    server.enqueue(jsonResponse("""{"grades":{"items":[]}}"""))
    assertEquals(0, restClient.getGrades().size)
  }

  @Test fun markNoticeboardRead_stillWorksWhenTheListIsNotRecognized() = runBlocking {
    setActiveSession(token = "fixture", studentId = "312345")
    server.enqueue(jsonResponse("{}"))
    server.enqueue(jsonResponse("""{ "item": { "text": "Testo" }, "reply": { "replSign": true } }"""))

    assertEquals(true, restClient.markNoticeboardRead("77", "CF")?.signed)
  }

  @Test fun strictNestedMaterialsAndDocumentSiblingsAreValidatedThroughNetwork() = runBlocking {
    setActiveSession(token = "fixture", studentId = "312345")
    server.enqueue(jsonResponse(javaClass.classLoader!!.getResource("fixtures/didactics_direct_arrays.json")!!.readText()))
    assertEquals(1, withStrictSchoolRead { restClient.getMaterials() }.size)
    server.enqueue(jsonResponse(javaClass.classLoader!!.getResource("fixtures/documents_combined.json")!!.readText()))
    assertEquals(2, withStrictSchoolRead { restClient.getDocuments() }.size)
    for (body in listOf(
      """{"didactics":[{"folders":[{"contents":[{}]}]}]}""",
      """{"didactics":[],"teachers":[{"folders":{}}]}"""
    )) {
      server.enqueue(jsonResponse(body))
      try { withStrictSchoolRead { restClient.getMaterials() }; fail(body) } catch (_: ClassevivaNetworkException) { }
    }
    server.enqueue(jsonResponse("""{"documents":[],"schoolReports":[{}]}"""))
    try { withStrictSchoolRead { restClient.getDocuments() }; fail("malformed report accepted") } catch (_: ClassevivaNetworkException) { }
  }

  @Test fun strictEverySectionRejectsRowsMissingRequiredSemanticFields() = runBlocking {
    setActiveSession(token = "fixture", studentId = "312345")
    val cases: List<Pair<String, suspend () -> Any>> = listOf(
      """{"grades":[{"id":"g","evtDate":"2026-11-07","subjectDesc":"Math"}]}""" to { restClient.getGrades() },
      """{"lessons":[{"id":"l","date":"2026-11-07"}]}""" to { restClient.getLessons("2026-11-01", "2026-11-07") },
      """{"events":[{"id":"a","evtDate":"bad","evtCode":"ABA"}]}""" to { restClient.getAbsences() },
      """{"items":[{"cntId":"c","evtDate":"2026-11-07"}]}""" to { restClient.getCommunications() },
      """{"NTTE":[{"evtId":"n","evtDate":"2026-11-07"}]}""" to { restClient.getNotes() }
    )
    for ((body, read) in cases) {
      server.enqueue(jsonResponse(body))
      try { withStrictSchoolRead { read() }; fail(body) } catch (_: ClassevivaNetworkException) { }
    }
  }

  @Test fun strictCollectionSelectionUsesTheSameRowsAsExtraction() = runBlocking {
    setActiveSession(token = "fixture", studentId = "312345")
    val row = """{"id":"real-1","date":"2026-11-07","title":"Assessment"}"""
    for (body in listOf("""{"data":[$row]}""", """{"agenda":{"data":[$row]}}""",
      """{"agenda":[],"events":[$row]}""", """{"agenda":[$row],"events":[]}""")) {
      server.enqueue(jsonResponse(body))
      val result = withStrictSchoolRead { restClient.getAgenda("2026-11-01", "2026-11-07") }.single()
      assertEquals("real-1", result.id); assertEquals("Assessment", result.title)
    }
    for (body in listOf("""{"agenda":[],"events":[],"data":{"items":[]}}""", """{"data":[]}""")) {
      server.enqueue(jsonResponse(body))
      assertTrue(withStrictSchoolRead { restClient.getAgenda("2026-11-01", "2026-11-07") }.isEmpty())
    }
    for (body in listOf("""{"agenda":[$row],"events":[$row]}""", """{"agenda":[],"data":{"unknown":[]}}""",
      """{"agenda":[],"events":{"error":[]}}""", """{"unknown":[$row]}""")) {
      server.enqueue(jsonResponse(body))
      try { withStrictSchoolRead { restClient.getAgenda("2026-11-01", "2026-11-07") }; fail(body) }
      catch (_: ClassevivaNetworkException) { }
    }
    server.enqueue(jsonResponse("""{"agenda":[],"events":[$row]}"""))
    assertTrue(restClient.getAgenda("2026-11-01", "2026-11-07").isEmpty())
  }

  @Test fun strictAliasTypesRejectMalformedEarlierValuesAndKeepNullFallback() = runBlocking {
    setActiveSession(token = "fixture", studentId = "312345")
    for (bad in listOf("false", "{}", "[]")) {
      for (fields in listOf(""""id":$bad,"evtId":"real-1","date":"2026-11-07","title":"Assessment"""",
        """"id":"real-1","date":$bad,"evtDate":"2026-11-07","title":"Assessment"""",
        """"id":"real-1","date":"2026-11-07","title":$bad,"evtTitle":"Assessment"""",
        """"id":"real-1","date":"2026-11-07","title":"Assessment","subjectDesc":$bad,"subject":"Math"""")) {
        val body = """{"agenda":[{$fields}]}"""
        server.enqueue(jsonResponse(body))
        try { withStrictSchoolRead { restClient.getAgenda("2026-11-01", "2026-11-07") }; fail(body) }
        catch (_: ClassevivaNetworkException) { }
      }
    }
    server.enqueue(jsonResponse("""{"agenda":[{"id":null,"evtId":"real-1","date":null,"evtDate":"2026-11-07","title":null,"evtTitle":"Assessment"}]}"""))
    val row = withStrictSchoolRead { restClient.getAgenda("2026-11-01", "2026-11-07") }.single()
    assertEquals("real-1", row.id); assertEquals("Assessment", row.title); assertEquals("2026-11-07", row.date)
    server.enqueue(jsonResponse("""{"agenda":[{"id":false,"evtId":"real-1","date":"2026-11-07","title":false,"evtTitle":"Assessment"}]}"""))
    val legacy = restClient.getAgenda("2026-11-01", "2026-11-07").single()
    assertEquals("false", legacy.id); assertEquals("false", legacy.title)
  }

  @Test fun strictGradeAliasesKeepTextLabelsButRejectBooleanObjectsAndArrays() = runBlocking {
    setActiveSession(token = "fixture", studentId = "312345")
    for (field in listOf("grade", "displayValue", "decimalValue", "subjectDesc", "id", "evtDate")) {
      for (bad in listOf("true", "{}", "[]")) {
        val values = linkedMapOf("id" to "\"g\"", "grade" to "\"Ottimo\"", "value" to "\"Buono\"", "evtDate" to "\"2026-11-07\"", "subjectDesc" to "\"Math\"")
        values[field] = bad
        val body = "{\"grades\":[{" + values.entries.joinToString(",") { "\"${it.key}\":${it.value}" } + "}]}"
        server.enqueue(jsonResponse(body))
        try { withStrictSchoolRead { restClient.getGrades() }; fail(body) } catch (_: ClassevivaNetworkException) { }
      }
    }
    server.enqueue(jsonResponse("""{"grades":[{"id":null,"evtId":"g","grade":null,"value":"Ottimo","evtDate":null,"date":"2026-11-07","subjectDesc":null,"subject":"Math"}]}"""))
    val grade = withStrictSchoolRead { restClient.getGrades() }.single()
    assertEquals("g", grade.id); assertEquals("Ottimo", grade.valueLabel); assertNull(grade.numericValue)
    assertEquals("Math", grade.subject); assertEquals("2026-11-07", grade.date)
  }

  @Test fun strictMaterialAndDocumentBranchesCannotDropNonemptySiblings() = runBlocking {
    setActiveSession(token = "fixture", studentId = "312345")
    val content = """{"id":"m","contentName":"Lesson","shareDT":"2026-11-07"}"""
    val teacher = """{"teacherId":"t","folders":[],"contents":[$content]}"""
    server.enqueue(jsonResponse("""{"didactics":[],"data":[$teacher]}"""))
    assertEquals("m", withStrictSchoolRead { restClient.getMaterials() }.single().id)
    val folder = """{"folderId":"f","contents":[],"items":[$content]}"""
    server.enqueue(jsonResponse("""{"didactics":[{"teacherId":"t","folders":[$folder]}]}"""))
    assertEquals("m", withStrictSchoolRead { restClient.getMaterials() }.single().id)
    server.enqueue(jsonResponse("""{"didactics":[$teacher],"teachers":[$teacher]}"""))
    try { withStrictSchoolRead { restClient.getMaterials() }; fail("ambiguous teachers") } catch (_: ClassevivaNetworkException) { }
    val doc = """{"id":"d","title":"Document"}"""
    server.enqueue(jsonResponse("""{"data":{"documents":[$doc],"schoolReports":[]}}"""))
    assertEquals("d", withStrictSchoolRead { restClient.getDocuments() }.single().id)
    server.enqueue(jsonResponse("""{"documents":[],"data":[$doc]}"""))
    try { withStrictSchoolRead { restClient.getDocuments() }; fail("unsupported mixed document envelopes") } catch (_: ClassevivaNetworkException) { }
  }

}
