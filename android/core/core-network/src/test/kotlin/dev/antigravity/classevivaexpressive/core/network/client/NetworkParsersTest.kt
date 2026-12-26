package dev.antigravity.classevivaexpressive.core.network.client

import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityStatus
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.effectiveWeight
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkParsersTest {
  @Test
  fun normalizeMaterialsPayload_parsesLegacyWrapperWithDirectFolderAndContentArrays() {
    val materials = normalizeMaterialsPayload(fixture("didactics_direct_arrays.json"))

    assertEquals(1, materials.size)
    assertEquals("content-01", materials.single().id)
    assertEquals("Dispensa introduttiva", materials.single().title)
    assertEquals("folder-01", materials.single().folderId)
    assertEquals("Docente Demo", materials.single().teacherName)
  }

  @Test
  fun normalizeMaterialsPayload_preservesValidatedExternalLinkWithoutTreatingItAsPortalAsset() {
    val material = normalizeMaterialsPayload(fixture("didactics_external_link.json")).single()

    assertEquals("link", material.objectType)
    assertEquals(CapabilityStatus.EXTERNAL_ONLY, material.capabilityState.status)
    assertEquals("https://example.edu/materiali/approfondimento", material.attachments.single().url)
    assertFalse(material.attachments.single().portalOnly)
  }

  @Test
  fun normalizeMaterialsPayload_acceptsDirectRootArray() {
    val payload = Json.parseToJsonElement(
      """
      [
        {
          "teacherId": "teacher-02",
          "teacherName": "Docente Direct",
          "folders": [
            {
              "folderId": "folder-02",
              "folderName": "Cartella diretta",
              "contents": [
                { "contentId": "content-02", "contentName": "Contenuto diretto" }
              ]
            }
          ]
        }
      ]
      """.trimIndent(),
    )

    val material = normalizeMaterialsPayload(payload).single()

    assertEquals("content-02", material.id)
    assertEquals("Contenuto diretto", material.title)
  }

  @Test
  fun normalizeMaterialsPayload_generatesStableNonBlankIdWhenRemoteIdIsMissing() {
    val payload = Json.parseToJsonElement(
      """
      {
        "teacherId": "teacher-02",
        "contents": [
          {
            "contentName": "Contenuto senza id",
            "objectId": "object-02",
            "shareDT": "2026-05-12"
          }
        ]
      }
      """.trimIndent(),
    )

    val first = normalizeMaterialsPayload(payload).single().id
    val second = normalizeMaterialsPayload(payload).single().id

    assertTrue(first.startsWith("material-"))
    assertEquals(first, second)
  }

  @Test
  fun normalizeSchoolbooksPayload_parsesDirectBooksWithMetadataAndFlags() {
    val courses = normalizeSchoolbooksPayload(fixture("schoolbooks_direct_books.json"))
    val book = courses.single().books.single()

    assertEquals("course-01", courses.single().id)
    assertEquals("9780000000001", book.isbn)
    assertEquals(24.5, book.price)
    assertEquals("https://cdn.example.test/covers/book-01.jpg", book.coverUrl)
    assertTrue(book.toBuy)
    assertFalse(book.alreadyOwned)
    assertTrue(book.alreadyInUse)
    assertTrue(book.recommended)
    assertFalse(book.newAdoption)
  }

  @Test
  fun normalizeSchoolbooksPayload_generatesStableNonBlankBookIdWhenRemoteIdAndIsbnAreMissing() {
    val payload = Json.parseToJsonElement(
      """
      {
        "books": [
          {
            "title": "Libro senza id",
            "author": "Autore",
            "publisher": "Editore",
            "subject": "Storia"
          }
        ]
      }
      """.trimIndent(),
    )

    val first = normalizeSchoolbooksPayload(payload).single().books.single().id
    val second = normalizeSchoolbooksPayload(payload).single().books.single().id

    assertTrue(first.startsWith("book-"))
    assertEquals(first, second)
  }

  @Test
  fun normalizeDocumentsPayload_combinesDocumentsAndSchoolReports() {
    val documents = normalizeDocumentsPayload(fixture("documents_combined.json"))

    assertEquals(2, documents.size)
    val document = documents.single { it.kind == DocumentKind.DOCUMENT }
    val report = documents.single { it.kind == DocumentKind.SCHOOL_REPORT }
    assertEquals("hash-document-01", document.remoteHash)
    assertEquals("hash-report-01", report.remoteHash)
    assertEquals(
      "https://web.spaggiari.eu/sgv/app/default/report.php?id=demo",
      report.portalViewUrl,
    )
    assertEquals(
      "https://web.spaggiari.eu/sgv/app/default/report-confirm.php?id=demo",
      report.portalConfirmUrl,
    )
  }

  @Test
  fun normalizeCommunicationDetail_preservesPortalUrlsForGateway() {
    val payload = Json.parseToJsonElement(
      """
      {
        "item": { "text": "Dettaglio completo della circolare" },
        "detailLink": "/sgv/app/default/notice.php?id=99",
        "confirmAction": { "href": "/sgv/app/default/sign.php?id=99" },
        "replyAction": { "url": "/sgv/app/default/reply.php?id=99" },
        "joinAction": { "link": "/sgv/app/default/join.php?id=99" },
        "uploadAction": { "path": "home/app/default/upload.php?id=99" },
        "attachments": [
          { "id": "pdf", "name": "circolare.pdf", "link": "/files/circolare.pdf", "mimeType": "application/pdf" }
        ]
      }
      """.trimIndent(),
    ).obj()

    val base = Communication(
      id = "99",
      pubId = "99",
      evtCode = "CIR",
      title = "Circolare",
      contentPreview = "Preview",
      sender = "Scuola",
      date = "2026-03-20",
      read = false,
      needsAck = true,
      needsReply = true,
      needsJoin = true,
      needsFile = true,
    )

    val detail = normalizeCommunicationDetail(payload, base)

    assertEquals("Dettaglio completo della circolare", detail.content)
    assertEquals("https://web.spaggiari.eu/sgv/app/default/notice.php?id=99", detail.portalDetailUrl)
    assertEquals("https://web.spaggiari.eu/sgv/app/default/sign.php?id=99", detail.acknowledgeUrl)
    assertEquals("https://web.spaggiari.eu/sgv/app/default/reply.php?id=99", detail.replyUrl)
    assertEquals("https://web.spaggiari.eu/sgv/app/default/join.php?id=99", detail.joinUrl)
    assertEquals("https://web.spaggiari.eu/home/app/default/upload.php?id=99", detail.fileUploadUrl)
    assertEquals(1, detail.communication.attachments.size)
    assertNull(detail.communication.attachments.first().url)
    assertTrue(detail.communication.attachments.first().portalOnly)
    assertEquals(CapabilityStatus.AVAILABLE, detail.communication.capabilityState.status)
  }

  @Test
  fun aSavedReplyFileAndAnAttachmentAreNotSubmissionAddresses() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    val detail = normalizeCommunicationDetail(Json.parseToJsonElement("""
      {"item":{"text":"Gita"},"reply":{"replText":"Presente","replFile":{"url":"/file.php"}},
       "attachments":[{"name":"PDF","link":"/vecchio.pdf"}],"replyAction":{"url":"/rispondi"},
       "uploadAction":{"path":"/carica"}}
    """).obj(), base)
    assertEquals("https://web.spaggiari.eu/rispondi", detail.replyUrl)
    assertEquals("https://web.spaggiari.eu/carica", detail.fileUploadUrl)
    assertNull(detail.portalDetailUrl)
  }

  @Test fun actionsNextToTheListAreNotDownloads() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    val detail = normalizeCommunicationDetail(Json.parseToJsonElement("""
      {"files":{"items":[],"uploadUrl":"/carica.php","replyAction":{"url":"/rispondi.php"}}}
    """).obj(), base)
    assertEquals("https://web.spaggiari.eu/carica.php", detail.fileUploadUrl)
    assertEquals("https://web.spaggiari.eu/rispondi.php", detail.replyUrl)
    assertTrue(detail.downloadUrls.isEmpty())
  }

  @Test fun falseIsNotAReplyWrittenByTheFamily() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    val detail = normalizeCommunicationDetail(Json.parseToJsonElement("""
      {"reply":{"replText":false},"replyUrl":"/rispondi.php"}
    """).obj(), base)
    assertNull(detail.replyText)
    assertFalse(detail.replyChecked)
    assertEquals("https://web.spaggiari.eu/rispondi.php", detail.replyUrl)
  }

  @Test
  fun aReplyTextCannotRemoveAnActionWithTheSameAddress() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    val detail = normalizeCommunicationDetail(Json.parseToJsonElement("""
      {"uploadAction":{"form":{"href":"/carica"}},"reply":{"replText":"/carica"}}
    """).obj(), base)
    assertEquals("https://web.spaggiari.eu/carica", detail.fileUploadUrl)
  }

  @Test
  fun anAttachmentInTheItemCannotBecomeTheFileAction() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    val detail = normalizeCommunicationDetail(Json.parseToJsonElement("""
      {"item":{"text":"Gita","attachments":[{"link":"/vecchio.pdf"}]},
       "uploadAction":{"path":"/carica"}}
    """).obj(), base)
    assertEquals("https://web.spaggiari.eu/carica", detail.fileUploadUrl)
  }

  @Test
  fun nestedFormsSkipDownloadsEvenWhenTheSameAddressIsRepeated() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    val detail = normalizeCommunicationDetail(Json.parseToJsonElement("""
      {"files":[{"url":"/vecchio.pdf"}],"reply":{"replFile":{"url":"/inviato.pdf"}},
       "replyAction":[{"href":"/inviato.pdf"},{"form":{"href":"/rispondi"}}],
       "uploadAction":[{"href":"/vecchio.pdf"},{"form":{"href":"/carica"}}]}
    """).obj(), base)
    assertEquals("https://web.spaggiari.eu/rispondi", detail.replyUrl)
    assertEquals("https://web.spaggiari.eu/carica", detail.fileUploadUrl)
  }

  @Test
  fun nestedActionsRetainTheHistoricalReplyAndDetailLinks() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    val detail = normalizeCommunicationDetail(Json.parseToJsonElement("""
      {"item":{"text":"Gita","link":"/avviso"},"actions":{"reply":{"url":"/rispondi"}}}
    """).obj(), base)
    assertEquals("https://web.spaggiari.eu/avviso", detail.portalDetailUrl)
    assertEquals("https://web.spaggiari.eu/rispondi", detail.replyUrl)
  }

  @Test
  fun theFirstActionIsStillTheOneOpened() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    val detail = normalizeCommunicationDetail(Json.parseToJsonElement("""
      {"item":{"text":"Gita"},"replyAction":[{"url":"/a?relazione_id=7"},{"url":"/b?relazione_id=8"}],
       "uploadAction":[{"url":"/c?pubId=3"},{"url":"/d?pubId=2"}]}
    """).obj(), base)
    assertEquals("https://web.spaggiari.eu/a?relazione_id=7", detail.replyUrl)
    assertEquals("https://web.spaggiari.eu/c?pubId=3", detail.fileUploadUrl)
  }

  @Test
  fun normalizeCommunicationDetail_keepsOfficialRestUrls() {
    val payload = Json.parseToJsonElement(
      """
      {
        "item": { "text": "Dettaglio completo della circolare" },
        "confirmAction": { "href": "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/read/CIR/99/101" },
        "replyAction": { "url": "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/reply/CIR/99/101" },
        "attachments": [
          {
            "id": "pdf",
            "name": "circolare.pdf",
            "link": "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/attach/CIR/99/101",
            "mimeType": "application/pdf"
          }
        ]
      }
      """.trimIndent(),
    ).obj()

    val base = Communication(
      id = "99",
      pubId = "99",
      evtCode = "CIR",
      title = "Circolare",
      contentPreview = "Preview",
      sender = "Scuola",
      date = "2026-03-20",
      read = false,
      needsAck = true,
      needsReply = true,
    )

    val detail = normalizeCommunicationDetail(payload, base)

    assertEquals(
      "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/read/CIR/99/101",
      detail.acknowledgeUrl,
    )
    assertEquals(
      "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/reply/CIR/99/101",
      detail.replyUrl,
    )
    assertEquals(
      "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/attach/CIR/99/101",
      detail.communication.attachments.first().url,
    )
    assertFalse(detail.communication.attachments.first().portalOnly)
    assertEquals(CapabilityStatus.AVAILABLE, detail.communication.capabilityState.status)
  }

  @Test
  fun noticeboardAttachmentUrls_useFileIndexForDownloads() {
    assertEquals(
      "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/attach/CF/99/1",
      buildNoticeboardAttachmentUrl("55", "CF", "99", 1),
    )
    assertEquals(
      "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/attach/CF/99/1",
      normalizeNoticeboardAttachmentUrl("https://web.spaggiari.eu/rest/v1/students/55/noticeboard/attach/CF/99/101"),
    )
    assertEquals(
      listOf(
        "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/attach/CF/99/1",
        "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/attach/CF/99/101",
        "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/attach/CF/99/0",
      ),
      noticeboardAttachmentDownloadCandidates("https://web.spaggiari.eu/rest/v1/students/55/noticeboard/attach/CF/99/101"),
    )
  }

  @Test
  fun normalizeCommunication_readsClassevivaReadStatusLabelsAndActionFlags() {
    val unread = normalizeCommunication(
      Json.parseToJsonElement(
        """
        {
          "pubId": "2690",
          "evtCode": "CIR",
          "cntTitle": "3B - entrata posticipata l'8/5",
          "readStatus": "Da Leggere",
          "cntValidInJoin": "S"
        }
        """.trimIndent(),
      ),
    )
    val read = normalizeCommunication(
      Json.parseToJsonElement(
        """
        {
          "pubId": "2675",
          "evtCode": "CIR",
          "cntTitle": "Comunicato",
          "readStatus": "Letta",
          "cntValidInJoin": "N"
        }
        """.trimIndent(),
      ),
    )

    assertFalse(unread.read)
    assertTrue(unread.needsJoin)
    assertEquals(NoticeboardActionType.JOIN, unread.actions.single().type)
    assertTrue(read.read)
    assertFalse(read.needsJoin)
  }

  @Test
  fun normalizeCommunicationDetail_readsNestedClassevivaContentAndJoinFlag() {
    val payload = Json.parseToJsonElement(
      """
      {
        "communication": {
          "cntHtml": "<p>La classe 3B entrerà alle ore 9:10 il giorno 8/5 per assenza della prof.ssa Bianchi.</p><p>L'adesione alla presente vale come presa visione della famiglia.</p>",
          "cntValidInJoin": "1"
        }
      }
      """.trimIndent(),
    ).obj()
    val base = Communication(
      id = "2690",
      pubId = "2690",
      evtCode = "CIR",
      title = "3B - entrata posticipata l'8/5",
      contentPreview = "",
      sender = "Scuola",
      date = "2026-05-07",
      read = false,
    )

    val detail = normalizeCommunicationDetail(payload, base)

    assertTrue(detail.content.contains("La classe 3B entrerà alle ore 9:10"))
    assertTrue(detail.content.contains("presa visione della famiglia"))
    assertEquals(NoticeboardActionType.JOIN, detail.actions.single().type)
    assertTrue(detail.communication.needsJoin)
  }

  @Test
  fun normalizeCommunicationDetail_readsOfficialReadPayloadText() {
    val payload = Json.parseToJsonElement(
      """
      {
        "item": {
          "title": "2690 - 3B - entrata posticipata l'8/5",
          "text": "La classe 3B entrerà alle ore 9:10 il giorno 8/5 per assenza della prof.ssa Bianchi.\r\n\r\nL'adesione alla presente vale come presa visione della famiglia.\r\n\r\nper la vicepresidenza\r\nprof.ssa Paola Neri"
        },
        "reply": {
          "replJoin": false,
          "replText": null,
          "replFile": null,
          "replSign": null
        }
      }
      """.trimIndent(),
    ).obj()
    val base = Communication(
      id = "9357479",
      pubId = "24510451",
      evtCode = "CF",
      title = "2690 - 3B - entrata posticipata l'8/5",
      contentPreview = "",
      sender = "Scuola",
      date = "2026-05-07",
      read = true,
      needsJoin = true,
    )

    val detail = normalizeCommunicationDetail(payload, base)

    assertTrue(detail.content.contains("La classe 3B entrerà alle ore 9:10"))
    assertTrue(detail.content.contains("prof.ssa Paola Neri"))
    assertEquals(NoticeboardActionType.JOIN, detail.actions.single().type)
  }

  @Test
  fun normalizeCommunicationDetail_readsTheSavedAnswersFromTheReplyBlock() {
    val base = Communication(
      id = "9357479",
      pubId = "24510451",
      evtCode = "CF",
      title = "Gita",
      contentPreview = "",
      sender = "Scuola",
      date = "2026-05-07",
      read = true,
      needsAck = true,
      needsJoin = true,
    )
    fun detail(reply: String, local: Communication = base) = normalizeCommunicationDetail(
      Json.parseToJsonElement("""{ "item": { "text": "Testo" }, "reply": $reply }""").obj(),
      local,
    ).communication

    for (payload in listOf(
      """{"status":"error","reply":{"replText":"Sì"}}""",
      """{"ok":false,"reply":{"replText":"Sì"}}""",
      """{"status":"errore","reply":{"replText":"Sì"}}""",
      """{"result":"ko","reply":{"replText":null}}""",
      """{"reply":{"replText":null,"text":"No"}}""",
      """{"reply":{"replText":"Sì","replyText":"No"}}""",
      """{"reply":{"replText":1}}""",
      """{"item":{"pubId":"99"},"reply":{"replText":"Sì"}}""",
      """{"item":{"commId":"99"},"reply":{"replText":"Sì"}}""",
      """{"item":{"id":"99"},"reply":{"replText":"Sì"}}""",
      """{"item":{"code":"ALTRO"},"reply":{"replText":"Sì"}}""",
      """{"item":{"cntId":"9357479"},"event":{"pubId":"99"},"reply":{"replText":"Sì"}}""",
      """{}""",
    )) {
      assertFalse(normalizeCommunicationDetail(Json.parseToJsonElement(payload).obj(), base).replyChecked)
    }
    val written = Json.parseToJsonElement("""{"reply":{"replText":"No"}}""").obj()
    assertEquals("No", normalizeCommunicationDetail(written, base).replyText)
    assertTrue(normalizeCommunicationDetail(written, base).replyChecked)
    // A capo e date iniziali spariscono dal testo mostrato: non e' una risposta diversa.
    val long = Json.parseToJsonElement("""{"reply":{"replText":"2026-12-20 va bene\nGrazie &amp; saluti"}}""").obj()
    assertTrue(normalizeCommunicationDetail(long, base).replyChecked)
    assertFalse(normalizeCommunicationDetail(Json.parseToJsonElement("""{"reply":{"replText":"-"}}""").obj(), base).replyChecked)
    val old = Json.parseToJsonElement("""{"reply":{"description":"<b>Sì</b>"}}""").obj()
    assertEquals("Sì", normalizeCommunicationDetail(old, base).replyText)
    val conflict = Json.parseToJsonElement("""{"item":{"text":"Gita"},"reply":{"text":"No","replText":"Sì"}}""").obj()
    val shown = normalizeCommunicationDetail(conflict, base)
    assertEquals("Gita", shown.content)
    assertEquals("No", shown.replyText)
    assertFalse(shown.replyChecked)

    // Nessuna risposta: `replJoin` e' il suo `false` di serie, `replSign` e' null.
    val open = detail("""{ "replJoin": false, "replSign": null }""")
    assertEquals(NoticeboardReply.PENDING, open.joinReply)
    assertEquals(NoticeboardReply.PENDING, open.signReply)

    val invalid = """{"replJoin":"read","replSign":"letto"}"""
    assertEquals(open, detail(invalid, open))
    assertFalse(noticeboardReplyRegistered(Json.parseToJsonElement(invalid).obj(), null, true))

    val answered = detail("""{ "replJoin": true, "replSign": false }""")
    assertEquals(NoticeboardReply.YES, answered.joinReply)
    assertEquals(NoticeboardReply.NO, answered.signReply)

    // Un «no» dato dall'app resta, perche' ClasseViva lo scrive come il suo valore di serie.
    val declined = detail(
      """{ "replJoin": false, "replSign": null }""",
      base.copy(joinReply = NoticeboardReply.NO, signReply = NoticeboardReply.NO),
    )
    assertEquals(NoticeboardReply.NO, declined.joinReply)
    assertEquals(NoticeboardReply.NO, declined.signReply)

    // Senza il blocco `reply` (portale, cache) non si inventa niente.
    val noReply = normalizeCommunicationDetail(
      Json.parseToJsonElement("""{ "item": { "text": "Testo" } }""").obj(),
      base.copy(joinReply = NoticeboardReply.YES),
    ).communication
    assertEquals(NoticeboardReply.YES, noReply.joinReply)
    assertNull(noReply.signReply)
  }

  @Test fun theWrittenContactAddressIsPlainText() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    val registered = Json.parseToJsonElement("""{"reply":{"replText":"Contatto Anna"}}""").obj()
    val detail = normalizeCommunicationDetail(registered, base)
    assertTrue(detail.replyChecked)
    assertFalse(isSameReply(detail, "Contatto Anna <anna@example.org>"))
    val complete = Json.parseToJsonElement("""{"reply":{"replText":"Contatto Anna &lt;anna@example.org&gt;"}}""").obj()
    assertTrue(isSameReply(normalizeCommunicationDetail(complete, base), "Contatto Anna <anna@example.org>"))
    val asWritten = Json.parseToJsonElement("""{"reply":{"replText":"Contatto Anna <anna@example.org>"}}""").obj()
    val full = normalizeCommunicationDetail(asWritten, base)
    assertTrue(full.replyChecked)
    assertTrue(isSameReply(full, "Contatto Anna <anna@example.org>"))
    assertFalse(isSameReply(full, "Contatto Anna"))
    val conflict = Json.parseToJsonElement("""{"reply":{"text":"Contatto Anna","replText":"Contatto Anna <anna@example.org>"}}""").obj()
    assertFalse(normalizeCommunicationDetail(conflict, base).replyChecked)
  }

  @Test fun changingTheDateChangesTheReply() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    val detail = normalizeCommunicationDetail(Json.parseToJsonElement("""
      {"reply":{"replText":"2026-12-20 ore 15"}}
    """).obj(), base)
    assertTrue(detail.replyChecked)
    assertTrue(isSameReply(detail, "2026-12-20\nore 15"))
    assertFalse(isSameReply(detail, "2026-12-21 ore 15"))
    assertFalse(isSameReply(detail, "ore 15"))
    val conflict = Json.parseToJsonElement("""{"reply":{"replText":"2026-12-20 ore 15","text":"2026-12-21 ore 15"}}""")
    assertFalse(normalizeCommunicationDetail(conflict.obj(), base).replyChecked)
  }

  @Test
  fun partialAnswersOnlyAffectPresentFieldsOfRequestedActions() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","needSign":true,"needJoin":true}"""))
      .copy(joinReply = NoticeboardReply.YES, signReply = NoticeboardReply.YES)
    val signOnly = Json.parseToJsonElement("""{"reply":{"replSign":null}}""").obj()
    val joinOnly = Json.parseToJsonElement("""{"reply":{"replJoin":false}}""").obj()
    val partial = normalizeCommunicationDetail(signOnly, base).communication
    assertTrue(normalizeCommunicationDetail(signOnly, base).canSignFromList)
    assertFalse(normalizeCommunicationDetail(joinOnly, base.copy(signReply = NoticeboardReply.PENDING)).canSignFromList)
    val refused = Json.parseToJsonElement("""{"reply":{"replSign":false}}""").obj()
    assertFalse(normalizeCommunicationDetail(refused, base).canSignFromList)
    assertEquals(NoticeboardReply.YES, partial.joinReply)
    assertEquals(NoticeboardReply.PENDING, partial.signReply)
    assertEquals(NoticeboardReply.YES, normalizeCommunicationDetail(joinOnly, base).communication.signReply)
    val fileOnly = base.copy(needsJoin = false, needsAck = false, needsFile = true, signReply = null, joinReply = null)
    assertNull(normalizeCommunicationDetail(signOnly, fileOnly).communication.signReply)
    assertNull(normalizeCommunicationDetail(joinOnly, fileOnly).communication.joinReply)
  }

  @Test
  fun normalizeCommunication_prefersCntIdAsStableIdAndKeepsPubId() {
    val communication = normalizeCommunication(
      Json.parseToJsonElement(
        """
        {
          "pubId": 24510451,
          "cntId": 9357479,
          "evento_id": "9357479",
          "evtCode": "CF",
          "cntTitle": "2690 - 3B - entrata posticipata l'8/5"
        }
        """.trimIndent(),
      ),
    )

    assertEquals("9357479", communication.id)
    assertEquals("24510451", communication.pubId)
  }

  @Test fun additionalChecksCannotBreakAnOtherwiseReadablePayload() = kotlinx.coroutines.runBlocking {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"1","pubId":"2","evtCode":"CIR"}"""))
    withStrictSchoolRead {
      val row = normalizeAbsence(Json.parseToJsonElement(
        """{"evtId":"a","evtDate":"2026-03-25","evtCode":"ABA0","data":{},"justified":true}""",
      ))
      assertEquals("2026-03-25", row.date)
      val payload = Json.parseToJsonElement("""{"item":{"text":"Gita"},"reply":{"replText":{}}}""").obj()
      val detail = normalizeCommunicationDetail(payload, base)
      assertEquals("Gita", detail.content)
      assertFalse(detail.replyChecked)
    }
  }

  @Test
  fun aReplyOfSomeoneOrSomethingElseCannotConfirmMine() {
    val base = normalizeCommunication(Json.parseToJsonElement("""{"cntId":"21","pubId":"22","evtCode":"CIR"}"""))
    fun checked(extra: String) = normalizeCommunicationDetail(
      Json.parseToJsonElement("""{"item":{"pubId":"22"},"reply":{$extra,"replText":"Sì"}}""").obj(), base, "55",
    ).replyChecked
    for (other in listOf(
      """"student_id":"56"""", """"student":{"id":56}""", """"idComunicazione":23""", """"circolare":23""", """"comunicazione_id":"23"""",
      """"evtCode":"CF"""", """"communication":{"pubId":23}""", """"communication":{"id":23}""", """"communication":[{"pubId":23}]""", """"pubId":21""", """"cntId":22""",
    )) assertFalse(other, checked(other))
    for (ours in listOf(
      """"student_id":"S55A"""", """"student":{"id":55,"name":"Anna"}""", """"idComunicazione":21""", """"circolare":"Gita"""", """"id":901""", """"communication":{"pubId":22,"title":"Gita"}""",
      """"replFile":{"url":"/file.php?id=7"}""",
    )) assertTrue(ours, checked(ours))
  }

  @Test
  fun anotherStudentsJustificationCannotConfirmMine() {
    val event = """{"evtId":"18","evtDate":"2026-03-25","evtCode":"ABA0","student_id":"56","justified":true}"""
    assertFalse(normalizeAbsence(Json.parseToJsonElement(event), "55").explicit)
    assertTrue(normalizeAbsence(Json.parseToJsonElement(event), "56").explicit)
  }

  @Test(expected = java.time.format.DateTimeParseException::class)
  fun anInvalidMainDateStillFailsLikeTheOriginalReading() {
    normalizeAbsence(Json.parseToJsonElement("""{"evtId":"a","evtDate":"20261340"}"""))
  }

  @Test
  fun aReadStatusIsDisplayedAsBeforeButCannotConfirmAJustification() {
    for (value in listOf("-1", "2", "\"read\"", "\"unread\"", "\"done\"", "true,\"giustificata\":false")) {
      val row = normalizeAbsence(Json.parseToJsonElement(
        """{"evtId":"a","evtDate":"20260325","evtCode":"ABA0","justified":$value,"justifyUrl":"/giustifica"}""",
      ))
      assertFalse(row.explicit)
      assertEquals(value in listOf("-1", "\"read\"", "\"done\""), row.justified)
      assertTrue(row.canJustify)
    }
  }

  @Test
  fun missingIdentityDoesNotDisableTheOriginalActionOrConfirmIt() {
    for (fields in listOf(
      """"evtId":"a","evtCode":"ABA0" """,
      """"evtId":"a","evtDate":"20260325" """,
      """"evtCode":"ABA0","evtDate":"20260325" """,
      """"evtId":"a","evtCode":"ABA0","evtDate":"2026-02-31" """,
    )) {
      val row = normalizeAbsence(Json.parseToJsonElement("""{$fields,"justified":false,"justifyUrl":"/giustifica"}"""))
      assertTrue(row.canJustify)
      assertFalse(row.explicit)
    }
    val row = normalizeAbsence(Json.parseToJsonElement(
      """{"id":"a","evtDate":"20260325","type":"EXIT","justifyUrl":"/giustifica"}""",
    ))
    assertEquals(AbsenceType.ABSENCE, row.type)
    assertTrue(row.canJustify)
    assertFalse(row.explicit)
  }

  @Test
  fun normalizeAbsence_preservesPortalJustificationUrlsForGateway() {
    val absence = normalizeAbsence(
      Json.parseToJsonElement(
        """
        {
          "evtId": "44",
          "evtDate": "20260325",
          "tipo": "assenza",
          "giustificata": false,
          "justificationLink": { "href": "/sgv/app/default/justify.php?id=44" },
          "detailUrl": "/sgv/app/default/absence.php?id=44"
        }
        """.trimIndent(),
      ),
    )

    assertFalse(absence.justified)
    assertEquals("2026-03-25", absence.date)
    assertTrue(absence.canJustify)
    assertEquals("https://web.spaggiari.eu/sgv/app/default/justify.php?id=44", absence.justifyUrl)
    assertEquals("https://web.spaggiari.eu/sgv/app/default/absence.php?id=44", absence.detailUrl)
  }

  @Test
  fun normalizeCommunication_marksAckActionsAsAvailableWhenHandledInApp() {
    val communication = normalizeCommunication(
      Json.parseToJsonElement(
        """
        {
          "id": "7",
          "pubId": "7",
          "evtCode": "AVV",
          "cntTitle": "Avviso",
          "itemText": "Serve una conferma",
          "authorName": "Segreteria",
          "evtDate": "2026-03-10",
          "needSign": true
        }
        """.trimIndent(),
      ),
    )

    assertTrue(communication.needsAck)
    assertEquals(NoticeboardActionType.ACKNOWLEDGE, communication.actions.first().type)
    assertNull(communication.actions.first().url)
    assertEquals(CapabilityStatus.AVAILABLE, communication.capabilityState.status)
  }

  @Test
  fun normalizeAgendaItem_stripsIsoPrefixAndDuplicateDetail() {
    val agenda = normalizeAgendaItem(
      Json.parseToJsonElement(
        """
        {
          "evtId": "a1",
          "title": "2026-03-31T00:00:00+02:00 Verifica scritta di chimica",
          "description": "2026-03-31T00:00:00+02:00 Verifica scritta di chimica",
          "evtDatetimeBegin": "2026-03-31T09:00:00+02:00",
          "subjectDesc": "Chimica"
        }
        """.trimIndent(),
      ),
    )

    assertEquals("Verifica scritta di chimica", agenda.title)
    assertEquals("2026-03-31", agenda.date)
    assertEquals("09:00", agenda.time)
    assertNull(agenda.detail)
  }

  /** I codici veri del registro (open-viva/endpoints): prima ABR0, ABR1 e ABU0 finivano tutti fra le assenze. */
  @Test
  fun normalizeAbsence_readsTheRegisterCodes() {
    fun type(code: String) =
      normalizeAbsence(Json.parseToJsonElement("""{ "evtId": 1, "evtCode": "$code", "evtDate": "2026-10-11" }""")).type

    assertEquals(
      mapOf(
        "ABA0" to AbsenceType.ABSENCE,
        "ABR0" to AbsenceType.LATE,
        "ABR1" to AbsenceType.LATE,
        "ABU0" to AbsenceType.EXIT,
        // I codici di prima restano come ripiego.
        "RTD" to AbsenceType.LATE,
        "UXC" to AbsenceType.EXIT,
        "USC" to AbsenceType.EXIT,
        "ABA" to AbsenceType.ABSENCE,
        "AB0" to AbsenceType.ABSENCE,
      ),
      listOf("ABA0", "ABR0", "ABR1", "ABU0", "RTD", "UXC", "USC", "ABA", "AB0").associateWith(::type),
    )
  }

  @Test
  fun normalizeAbsence_readsTheMissedHoursOnlyFromTheList() {
    fun absence(fields: String) = normalizeAbsence(
      Json.parseToJsonElement("""{ "evtId": 1, "evtCode": "ABA0", "evtDate": "2026-10-11", $fields }"""),
    )

    // L'elenco delle ore perse: cinque lezioni, non «la quinta ora».
    assertEquals(
      5,
      absence(
        """"evtHPos": null, "hoursAbsence": [
          {"hPos": 2, "subject": "ARTE"}, {"hPos": 3, "subject": "SCIENZE"}, {"hPos": 4, "subject": "FILOSOFIA"},
          {"hPos": 5, "subject": "MATEMATICA"}, {"hPos": 6, "subject": "INGLESE"}
        ]""",
      ).hours,
    )
    // La stessa ora scritta due volte e' un'ora sola.
    assertEquals(1, absence(""""hoursAbsence": [{"hPos": 2, "subject": "ARTE"}, {"hPos": 2, "subject": "STORIA"}]""").hours)
    // Un elenco vuoto e' un'assenza di tutto il giorno: le ore le dice l'orario tipico.
    assertNull(absence(""""evtHPos": null, "hoursAbsence": []""").hours)
    // Un elemento senza ora non vale un'ora: resta un'assenza di tutto il giorno.
    for (empty in listOf("[null]", """[{"hPos": null}]""", "[0]")) assertNull(empty, absence(""""hoursAbsence": $empty""").hours)
    assertEquals(2, absence(""""hoursAbsence": [2, 3, 3]""").hours)
    // Il posto dell'ora nella giornata non e' un numero di ore perse.
    assertNull(absence(""""evtHPos": 3, "hoursAbsence": []""").hours)
    // La forma a numero resta letta.
    assertEquals(4, absence(""""hoursAbsence": 4""").hours)
  }

  @Test
  fun normalizeAbsence_keepsTheLessonHourOfLateEntriesAndExits() {
    fun hours(code: String, position: String) = normalizeAbsence(
      Json.parseToJsonElement(
        """{ "evtId": 1, "evtCode": "$code", "evtDate": "2026-10-11", "evtHPos": $position, "evtValue": 1, "hoursAbsence": [] }""",
      ),
    ).hours

    assertEquals(3, hours("ABR0", "3"))
    assertNull(hours("ABR0", "null"))
    assertEquals(5, hours("ABU0", "5"))
    assertNull(hours("ABU0", "null"))
    // Un ritardo breve non fa perdere un'ora, a meno che il registro dica che si e' entrati dopo la prima.
    assertEquals(0, hours("ABR1", "null"))
    assertEquals(0, hours("ABR1", "1"))
    assertEquals(2, hours("ABR1", "2"))
  }

  @Test
  fun normalizeAbsence_mapsLateAndExitSeparately() {
    val late = normalizeAbsence(
      Json.parseToJsonElement(
        """
        {
          "evtId": "1",
          "evtDate": "2026-03-25",
          "tipo": "ritardo"
        }
        """.trimIndent(),
      ),
    )
    val exit = normalizeAbsence(
      Json.parseToJsonElement(
        """
        {
          "evtId": "2",
          "evtDate": "2026-03-26",
          "tipo": "uscita anticipata"
        }
        """.trimIndent(),
      ),
    )

    assertEquals(AbsenceType.LATE, late.type)
    assertEquals(AbsenceType.EXIT, exit.type)
  }

  @Test
  fun normalizeAbsence_prefersEvtCodeMappingOverText() {
    val late = normalizeAbsence(
      Json.parseToJsonElement(
        """
        {
          "evtId": "1",
          "evtDate": "20260325",
          "evtCode": "RTD",
          "tipo": "assenza"
        }
        """.trimIndent(),
      ),
    )
    val exit = normalizeAbsence(
      Json.parseToJsonElement(
        """
        {
          "evtId": "2",
          "evtDate": "20260326",
          "evtCode": "USC",
          "tipo": "assenza"
        }
        """.trimIndent(),
      ),
    )

    assertEquals(AbsenceType.LATE, late.type)
    assertEquals(AbsenceType.EXIT, exit.type)
  }

  /** NTCL e' la nota disciplinare e NTTE un'annotazione, non il contrario (open-viva/endpoints). */
  @Test
  fun normalizeNote_mapsCategoryCodesToProductLabels() {
    val event = Json.parseToJsonElement(
      """
      {
        "evtId": "n1",
        "evtDate": "2026-03-20",
        "evtText": "Testo della nota"
      }
      """.trimIndent(),
    ).obj()

    val labels = listOf("NTTE", "NTWN", "NTCL", "NTST", "NTXX").associateWith { code ->
      normalizeNote(event, code).let { it.categoryLabel to it.severity }
    }

    assertEquals(
      mapOf(
        "NTTE" to ("Annotazione del docente" to "info"),
        "NTWN" to ("Richiamo" to "warning"),
        "NTCL" to ("Nota disciplinare" to "warning"),
        "NTST" to ("Sanzione disciplinare" to "high"),
        "NTXX" to ("Nota" to "info"),
      ),
      labels,
    )
  }

  @Test
  fun normalizeMaterialAsset_exposesValidatedExternalSourceForLink() {
    val asset = normalizeMaterialAsset(
      item = dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem(
        id = "m1",
        teacherId = "t1",
        teacherName = "Docente",
        folderId = "f1",
        folderName = "Cartella",
        title = "Link esterno",
        objectId = "obj",
        objectType = "link",
        sharedAt = "2026-03-20",
        capabilityState = dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState(),
      ),
      mimeType = null,
      base64Content = null,
      textPreview = null,
      sourceUrl = "https://example.com/materiale",
    )

    assertEquals(CapabilityStatus.EXTERNAL_ONLY, asset.capabilityState.status)
    assertEquals("https://example.com/materiale", asset.externalUrl)
  }

  @Test
  fun normalizeMaterialAsset_keepsOfficialSourceWhenPreviewIsMissing() {
    val asset = normalizeMaterialAsset(
      item = dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem(
        id = "m1",
        teacherId = "t1",
        teacherName = "Docente",
        folderId = "f1",
        folderName = "Cartella",
        title = "Download ufficiale",
        objectId = "obj",
        objectType = "link",
        sharedAt = "2026-03-20",
        capabilityState = dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState(),
      ),
      mimeType = null,
      base64Content = null,
      textPreview = null,
      sourceUrl = "https://web.spaggiari.eu/rest/v1/students/55/didactics/item/10",
    )

    assertEquals(CapabilityStatus.EXTERNAL_ONLY, asset.capabilityState.status)
    assertEquals("https://web.spaggiari.eu/rest/v1/students/55/didactics/item/10", asset.externalUrl)
  }

  // ─── normalizeGrade ───────────────────────────────────────────────────────

  @Test
  fun normalizeGrade_neverSuppliesTodayForAnUnknownDate() {
    fun date(fields: String) = normalizeGrade(Json.parseToJsonElement("""{"grade":8$fields}""")).date
    assertEquals("", date(""))
    assertEquals("", date(""","date":"oggi" """))
    assertEquals("", date(""","evtDate":"2026-02-29" """))
    assertEquals("", date(""","dataRegistrazione":"20260229" """))
    assertEquals("2026-02-28", date(""","evtDate":"20260228" """))
    assertEquals("2026-02-28", date(""","date":"2026-02-28T15:40:00+01:00" """))
  }

  @Test
  fun normalizeGrade_parsesNumericGrade() {
    val grade = normalizeGrade(
      Json.parseToJsonElement(
        """
        {
          "evtId": "g1",
          "subjectDesc": "Matematica",
          "decimalValue": 7.5,
          "evtDate": "2026-03-20",
          "componentDesc": "Scritto"
        }
        """.trimIndent(),
      ),
    )

    assertEquals("g1", grade.id)
    assertEquals("Matematica", grade.subject)
    assertEquals(7.5, grade.numericValue)
    assertEquals("2026-03-20", grade.date)
    assertEquals("Scritto", grade.type)
  }

  @Test
  fun normalizeGrade_keepsTheGradeAsTheTeacherWroteIt() {
    fun read(display: String?, decimal: Double) = normalizeGrade(
      Json.parseToJsonElement(
        """{"evtId": "g", "subjectDesc": "Fisica", "evtDate": "2026-10-24", "decimalValue": $decimal${display?.let { ", \"displayValue\": \"$it\"" }.orEmpty()}}""",
      ),
    ).let { it.valueLabel to it.numericValue }

    assertEquals("8-" to 7.75, read("8-", 7.75))
    assertEquals("8½" to 8.5, read("8½", 8.5))
    assertEquals("7" to 7.0, read("7", 7.0))
    // Senza la forma scritta dal docente resta il decimale, con la virgola.
    assertEquals("7,75" to 7.75, read("", 7.75))
    assertEquals("7,75" to 7.75, read(null, 7.75))
    assertEquals("7,75" to 7.75, read("7.75", 7.75))
    assertEquals("8" to 8.0, read(null, 8.0))
  }

  /** Senza numero l'etichetta com'e' arrivata e' tutto quello che distingue due voti senza codice: qui non si ritocca. */
  @Test
  fun normalizeGrade_keepsATextualGradeExactlyAsItArrived() {
    fun read(fields: String) = normalizeGrade(Json.parseToJsonElement("""{"subjectDesc": "Fisica", "evtDate": "2026-10-24", $fields}""")).valueLabel

    assertEquals(listOf("7.5", "7,5", "NC"), listOf("7.5", "7,5", "NC").map { read("\"displayValue\": \"$it\", \"decimalValue\": null") })
    // Un campo che non e' un testo non copre il voto.
    assertEquals("8", read("\"displayValue\": false, \"decimalValue\": 8.0"))
  }

  /** «canceled» e «noAverage» tengono il voto fuori dalla media; peso ed etichetta restano quelli arrivati. */
  @Test
  fun normalizeGrade_excludedGradesKeepEveryFieldAsItArrived() {
    fun read(fields: String) = normalizeGrade(
      Json.parseToJsonElement("""{"subjectDesc": "Fisica", "evtDate": "2026-10-24", "decimalValue": 4.0, "displayValue": "4", "weightFactor": 100, $fields}"""),
    )

    val plain = read("\"color\": \"red\"")
    assertEquals("red", plain.color)
    // Un segnale falso, vuoto o che non si capisce non toglie niente.
    listOf("false", "null", "\"\"", "\"forse\"", "{}").forEach {
      assertEquals(plain, read("\"color\": \"red\", \"canceled\": $it, \"noAverage\": $it"))
    }
    assertEquals(1.0, plain.effectiveWeight(), 0.0)
    listOf("\"color\": \"blue\"", "\"color\": \"red\", \"canceled\": true", "\"color\": \"red\", \"noAverage\": true", "\"canceled\": true").forEach {
      val excluded = read(it)
      assertEquals(it, 0.0, excluded.effectiveWeight(), 0.0)
      assertEquals(it, plain, excluded.copy(color = "red"))
    }
  }

  @Test
  fun normalizeGrade_handlesTextualGradeWithNullNumericValue() {
    val grade = normalizeGrade(
      Json.parseToJsonElement(
        """
        {
          "evtId": "g2",
          "subjectDesc": "Ed. Fisica",
          "displayValue": "NC",
          "evtDate": "2026-03-21",
          "componentDesc": "Pratico"
        }
        """.trimIndent(),
      ),
    )

    assertNull(grade.numericValue)
    assertEquals("NC", grade.valueLabel)
  }

  @Test
  fun normalizeGrade_parsesWeightFactor() {
    val grade = normalizeGrade(
      Json.parseToJsonElement(
        """
        {
          "evtId": "g3",
          "subjectDesc": "Fisica",
          "decimalValue": 8.0,
          "weightFactor": 2.0,
          "evtDate": "2026-03-22"
        }
        """.trimIndent(),
      ),
    )

    assertEquals(2.0, grade.weight)
  }

  @Test
  fun normalizeGrade_hasPeriodCodeNullWhenMissing() {
    val grade = normalizeGrade(
      Json.parseToJsonElement(
        """
        {
          "evtId": "g4",
          "subjectDesc": "Storia",
          "decimalValue": 6.0,
          "evtDate": "2026-03-20"
        }
        """.trimIndent(),
      ),
    )

    assertNull(grade.periodCode)
  }

  // ─── normalizeLesson ──────────────────────────────────────────────────────

  @Test
  fun normalizeLesson_parsesStandardLesson() {
    val lesson = normalizeLesson(
      Json.parseToJsonElement(
        """
        {
          "lessonId": "l1",
          "subjectDesc": "Matematica",
          "data": "2026-03-20",
          "lessonHour": "2",
          "duration": 60,
          "argomento": "Equazioni di secondo grado"
        }
        """.trimIndent(),
      ),
    )

    assertEquals("l1", lesson.id)
    assertEquals("Matematica", lesson.subject)
    assertEquals("2026-03-20", lesson.date)
    assertEquals(60, lesson.durationMinutes)
    assertEquals("Equazioni di secondo grado", lesson.topic)
  }

  @Test
  fun normalizeLesson_fallsBackToDefaultDurationWhenMissing() {
    val lesson = normalizeLesson(
      Json.parseToJsonElement(
        """
        {
          "lessonId": "l2",
          "subjectDesc": "Storia",
          "data": "2026-03-20"
        }
        """.trimIndent(),
      ),
    )

    assertEquals(60, lesson.durationMinutes)
  }

  @Test
  fun normalizeLesson_handlesDateTimeBeginAsDate() {
    val lesson = normalizeLesson(
      Json.parseToJsonElement(
        """
        {
          "evtId": "l3",
          "subjectDesc": "Fisica",
          "evtDatetimeBegin": "2026-03-21T08:00:00+02:00"
        }
        """.trimIndent(),
      ),
    )

    assertEquals("2026-03-21", lesson.date)
    assertEquals("08:00", lesson.time)
  }

  @Test
  fun normalizeLesson_derivesClockTimeFromClassevivaHourPosition() {
    val lesson = normalizeLesson(
      Json.parseToJsonElement(
        """
        {
          "evtId": "206408",
          "evtDate": "2026-05-07",
          "evtHPos": 3,
          "evtDuration": 1,
          "subjectDesc": "LINGUA E CULTURA STRANIERA INGLESE",
          "authorName": "GALLI SARA"
        }
        """.trimIndent(),
      ),
    )

    assertEquals("10:00", lesson.time)
    assertEquals("11:00", lesson.endTime)
    assertEquals(60, lesson.durationMinutes)
  }

  // ─── normalizeHomework ────────────────────────────────────────────────────

  @Test
  fun normalizeLesson_marksClassevivaSignedLessonEvenWithoutTopic() {
    val lesson = normalizeLesson(
      Json.parseToJsonElement(
        """
        {
          "evtId": "1715771",
          "evtDate": "2026-05-07",
          "evtCode": "LSF0",
          "evtHPos": 3,
          "evtDuration": 1,
          "subjectDesc": "DISEGNO E STORIA DELL'ARTE",
          "authorName": "COSTA PAOLA",
          "lessonArg": ""
        }
        """.trimIndent(),
      ),
    )

    assertTrue(lesson.isSigned)
    assertNull(lesson.topic)
  }

  @Test
  fun normalizeLesson_keepsPlannedLessonUnsignedEvenWithTeacher() {
    val lesson = normalizeLesson(
      Json.parseToJsonElement(
        """
        {
          "evtId": "planned-1",
          "evtDate": "2026-05-07",
          "evtCode": "AGD",
          "evtHPos": 4,
          "evtDuration": 1,
          "subjectDesc": "Matematica",
          "authorName": "ROSSI MARIO",
          "lessonArg": ""
        }
        """.trimIndent(),
      ),
    )

    assertFalse(lesson.isSigned)
    assertEquals("ROSSI MARIO", lesson.teacher)
  }

  @Test
  fun normalizeHomework_parsesDueDateAndDescription() {
    val hw = normalizeHomework(
      Json.parseToJsonElement(
        """
        {
          "hwId": "hw1",
          "subjectDesc": "Matematica",
          "contenuto": "Esercizi pag. 45-47",
          "dataConsegna": "2026-03-25",
          "evtInsDatetime": "2026-03-20T18:45:00+01:00"
        }
        """.trimIndent(),
      ),
    )

    assertEquals("hw1", hw.id)
    assertEquals("Matematica", hw.subject)
    assertEquals("Esercizi pag. 45-47", hw.description)
    assertEquals("2026-03-25", hw.dueDate)
    assertEquals("2026-03-20T18:45", hw.createdAt)
  }

  @Test
  fun normalizeHomework_readsHomeworksIndexItem() {
    val hw = normalizeHomework(Json.parseToJsonElement(HomeworksIndexItem))

    assertEquals("48213", hw.id)
    assertEquals("MATEMATICA", hw.subject)
    assertEquals("Pag 1371 es 282, 283, 311", hw.description)
    assertEquals("2026-09-30", hw.dueDate)
    assertEquals("2026-09-26", hw.assignedDate)
    assertEquals("BIANCHI ANNA", hw.teacher)
    assertTrue(hw.done)
    // Una data sola non e' un momento: non deve diventare "aggiunto alle 00:00".
    assertNull(hw.createdAt)
    val link = hw.attachments.single()
    assertEquals("https://example.org/esercizi", link.url)
    assertEquals("Esercizi extra", link.name)
  }

  @Test
  fun normalizeHomework_isDoneAlsoWhenTheStudentMarkedItInTheRegister() {
    fun done(fields: String) = normalizeHomework(
      Json.parseToJsonElement("""{ "evtId": 7, "homeworkDesc": "Leggere", "expiryDate": "2026-09-30", $fields }"""),
    ).done

    assertTrue(done(""""homeworkDone": false, "homeworkMarkedDone": true"""))
    assertTrue(done(""""homeworkDone": true, "homeworkMarkedDone": false"""))
    assertFalse(done(""""homeworkDone": false, "homeworkMarkedDone": false"""))
    assertFalse(done(""""homeworkDone": false, "homeworkMarkedDone": null"""))
  }

  @Test
  fun normalizeHomework_withoutDueDateDoesNotDefaultToToday() {
    val hw = normalizeHomework(
      Json.parseToJsonElement("""{ "evtId": 7, "homeworkDesc": "Leggere il capitolo" }"""),
    )

    assertEquals("", hw.dueDate)
  }

  @Test
  fun normalizeHomeworkIndex_prefixesIdsAndMarksDedicated() {
    val homeworks = normalizeHomeworkIndex(Json.parseToJsonElement("""{ "items": [$HomeworksIndexItem] }"""))

    val hw = homeworks.single()
    assertEquals("hw-48213", hw.id)
    assertEquals(HomeworkSource.DEDICATED, hw.source)
  }

  @Test
  fun parseWhoAmIStudentId_readsNumericIdOrIdentity() {
    assertEquals("9123456", parseWhoAmIStudentId(Json.parseToJsonElement("""{ "id": 9123456, "ident": "S7654321X" }""")))
    assertEquals("7654321", parseWhoAmIStudentId(Json.parseToJsonElement("""{ "data": { "ident": "S7654321X" } }""")))
    assertNull(parseWhoAmIStudentId(Json.parseToJsonElement("""{ "name": "Mario" }""")))
  }

  @Test
  fun normalizeHomework_hasEmptyAttachmentsByDefault() {
    val hw = normalizeHomework(
      Json.parseToJsonElement(
        """
        {
          "hwId": "hw2",
          "subjectDesc": "Fisica",
          "contenuto": "Studio teoria",
          "dataConsegna": "2026-03-26"
        }
        """.trimIndent(),
      ),
    )

    assertTrue(hw.attachments.isEmpty())
  }

  @Test
  fun normalizeAgendaItem_classifiesOfficialHomeworkRows() {
    val first = normalizeAgendaItem(
      Json.parseToJsonElement(
        """
        {
          "evtId": "a1",
          "evtDate": "20260507",
          "subjectDesc": "MATEMATICA",
          "evtTitle": "Portare matematica -- Studiare la dimostrazione ... pag 1274",
          "evtCode": "Compiti"
        }
        """.trimIndent(),
      ),
    )
    val second = normalizeAgendaItem(
      Json.parseToJsonElement(
        """
        {
          "evtId": "a2",
          "evtDate": "20260507",
          "subjectDesc": "FILOSOFIA",
          "evtTitle": "Rousseau pp. 518-521",
          "eventTypeDesc": "homework"
        }
        """.trimIndent(),
      ),
    )

    assertEquals(AgendaCategory.HOMEWORK, first.category)
    assertEquals("MATEMATICA", first.subject)
    assertEquals("Portare matematica -- Studiare la dimostrazione ... pag 1274", first.title)
    assertEquals(AgendaCategory.HOMEWORK, second.category)
    assertEquals("Rousseau pp. 518-521", second.title)
  }

  // ─── normalizeAbsence (additional cases) ─────────────────────────────────

  @Test
  fun normalizeAbsence_parsesJustifiedAbsence() {
    val absence = normalizeAbsence(
      Json.parseToJsonElement(
        """
        {
          "evtId": "a1",
          "evtDate": "20260310",
          "tipo": "assenza",
          "giustificata": true
        }
        """.trimIndent(),
      ),
    )

    assertEquals(AbsenceType.ABSENCE, absence.type)
    assertTrue(absence.justified)
  }

  @Test
  fun normalizeAbsence_parsesExitWithHour() {
    val exit = normalizeAbsence(
      Json.parseToJsonElement(
        """
        {
          "evtId": "a2",
          "evtDate": "20260311",
          "tipo": "uscita anticipata",
          "evtHPos": 5,
          "giustificata": false
        }
        """.trimIndent(),
      ),
    )

    assertEquals(AbsenceType.EXIT, exit.type)
    assertEquals(5, exit.hours)
    assertFalse(exit.justified)
  }

  @Test
  fun normalizeAbsence_parsesLateEntryNotJustified() {
    val late = normalizeAbsence(
      Json.parseToJsonElement(
        """
        {
          "evtId": "a3",
          "evtDate": "20260312",
          "tipo": "ritardo",
          "giustificata": false
        }
        """.trimIndent(),
      ),
    )

    assertEquals(AbsenceType.LATE, late.type)
    assertFalse(late.justified)
  }

  // ─── normalizeAgendaItem (additional cases) ───────────────────────────────

  @Test
  fun normalizeAgendaItem_detectsHomeworkCategoryFromTitle() {
    val item = normalizeAgendaItem(
      Json.parseToJsonElement(
        """
        {
          "evtId": "ag1",
          "title": "Compito in classe di algebra",
          "evtDatetimeBegin": "2026-03-20T09:00:00+02:00",
          "subjectDesc": "Matematica"
        }
        """.trimIndent(),
      ),
    )

    assertEquals(AgendaCategory.HOMEWORK, item.category)
    assertEquals("2026-03-20", item.date)
  }

  @Test
  fun normalizeAgendaItem_detectsAssessmentCategoryFromTitle() {
    val item = normalizeAgendaItem(
      Json.parseToJsonElement(
        """
        {
          "evtId": "ag2",
          "title": "Verifica scritta di chimica organica",
          "evtDatetimeBegin": "2026-03-25T10:00:00+02:00"
        }
        """.trimIndent(),
      ),
    )

    assertEquals(AgendaCategory.ASSESSMENT, item.category)
  }

  @Test
  fun normalizeAgendaItem_defaultsToEventCategoryForUnknownTitle() {
    val item = normalizeAgendaItem(
      Json.parseToJsonElement(
        """
        {
          "evtId": "ag3",
          "title": "Uscita didattica al museo",
          "evtDatetimeBegin": "2026-04-01T08:30:00+02:00"
        }
        """.trimIndent(),
      ),
    )

    assertEquals(AgendaCategory.EVENT, item.category)
  }

  @Test
  fun normalizeAgendaItem_usesCreatedAtAndTeacherWhenAvailable() {
    val item = normalizeAgendaItem(
      Json.parseToJsonElement(
        """
        {
          "evtId": "ag4",
          "title": "Sportello pomeridiano",
          "evtDatetimeBegin": "2026-04-01T14:30:00+02:00",
          "teacherName": "Prof.ssa Rossi",
          "evtInsDatetime": "2026-03-28T18:45:00+02:00"
        }
        """.trimIndent(),
      ),
    )

    assertEquals("Prof.ssa Rossi", item.teacher)
    assertEquals("2026-03-28T18:45", item.createdAt)
  }

  @Test
  fun normalizeAgendaItem_fallsBackToFriendlySubjectWhenMateriaIsClassLabel() {
    val item = normalizeAgendaItem(
      Json.parseToJsonElement(
        """
        {
          "evtId": "ag5",
          "title": "Laboratorio guidato",
          "evtDatetimeBegin": "2026-04-02T08:00:00+02:00",
          "categoryDesc": "Scienze naturali",
          "materia": { "desc": "3B scienze applicate" }
        }
        """.trimIndent(),
      ),
    )

    assertEquals("Scienze naturali", item.subject)
  }

  // ─── normalizeDocument ───────────────────────────────────────────────────

  @Test
  fun normalizeDocument_marksAvailableWhenOfficialViewUrlPresent() {
    val doc = normalizeDocument(
      Json.parseToJsonElement(
        """
        {
          "desc": "Pagella digitale",
          "viewLink": "https://web.spaggiari.eu/rest/v1/students/55/documents/read/123"
        }
        """.trimIndent(),
      ),
    )

    assertEquals(CapabilityStatus.AVAILABLE, doc.capabilityState.status)
    assertNotNull(doc.viewUrl)
  }

  @Test
  fun normalizeDocument_marksUnavailableWhenNoOfficialUrl() {
    val doc = normalizeDocument(
      Json.parseToJsonElement(
        """
        {
          "desc": "Documento esterno",
          "viewLink": "https://example.com/doc.pdf"
        }
        """.trimIndent(),
      ),
    )

    assertEquals(CapabilityStatus.UNAVAILABLE, doc.capabilityState.status)
    assertNull(doc.viewUrl)
  }

  @Test
  fun restOriginPolicy_rejectsLookalikeHostsHttpAndUnexpectedPorts() {
    val hostileDoc = normalizeDocument(
      Json.parseToJsonElement(
        """
        {
          "desc": "Documento ostile",
          "viewLink": "https://evil.test/rest/v1/students/55/documents/read/123"
        }
        """.trimIndent(),
      ),
    )

    assertNull(hostileDoc.restReadUrl)
    assertEquals(CapabilityStatus.UNAVAILABLE, hostileDoc.capabilityState.status)
    assertTrue(isOfficialRestUrl("https://web.spaggiari.eu/rest/v1/students/55/card"))
    assertFalse(isOfficialRestUrl("https://web.spaggiari.eu.evil.test/rest/v1/students/55/card"))
    assertFalse(isOfficialRestUrl("http://web.spaggiari.eu/rest/v1/students/55/card"))
    assertFalse(isOfficialRestUrl("https://web.spaggiari.eu:444/rest/v1/students/55/card"))
    assertFalse(isOfficialRestUrl("https://web.spaggiari.eu/sgv/rest/fake"))
  }

  @Test
  fun externalMaterialUrlPolicy_acceptsOnlyCredentialFreeHttpsOutsideAuthenticatedRest() {
    assertTrue(isSafeExternalMaterialUrl("https://example.edu/materiale"))
    assertTrue(isSafeExternalMaterialUrl("https://web.spaggiari.eu/sgv/materiale-pubblico"))
    assertFalse(isSafeExternalMaterialUrl("http://example.edu/materiale"))
    assertFalse(isSafeExternalMaterialUrl("https://user:password@example.edu/materiale"))
    assertFalse(isSafeExternalMaterialUrl("https://web.spaggiari.eu/rest/v1/students/55/didactics/item/10"))
    assertFalse(isSafeExternalMaterialUrl("javascript:alert(1)"))
  }

  // ─── normalizeSchoolbookCourse ────────────────────────────────────────────

  @Test
  fun normalizeSchoolbookCourse_parsesMultipleBooks() {
    val course = normalizeSchoolbookCourse(
      Json.parseToJsonElement(
        """
        {
          "courseId": "c1",
          "courseDesc": "Corso di Matematica",
          "books": {
            "books": [
              {
                "bookId": "b1",
                "isbnCode": "978-0-00-000000-1",
                "title": "Matematica.blu",
                "subjectDesc": "Matematica",
                "price": 22.50,
                "toBuy": true
              },
              {
                "bookId": "b2",
                "isbnCode": "978-0-00-000000-2",
                "title": "Quaderno di esercizi",
                "subjectDesc": "Matematica",
                "price": 8.90,
                "toBuy": false
              }
            ]
          }
        }
        """.trimIndent(),
      ),
    )

    assertEquals("c1", course.id)
    assertEquals(2, course.books.size)
    assertEquals("Matematica.blu", course.books[0].title)
    assertEquals("978-0-00-000000-1", course.books[0].isbn)
    assertTrue(course.books[0].toBuy)
    assertFalse(course.books[1].toBuy)
  }

  @Test
  fun normalizeSchoolbookCourse_returnsEmptyBooksListWhenNoBooksPresent() {
    val course = normalizeSchoolbookCourse(
      Json.parseToJsonElement(
        """
        {
          "courseId": "c2",
          "courseDesc": "Corso vuoto"
        }
        """.trimIndent(),
      ),
    )

    assertTrue(course.books.isEmpty())
  }

  // ─── normalizeDocumentAsset ───────────────────────────────────────────────

  @Test
  fun normalizeDocumentAsset_marksHtmlPreviewAsAvailable() {
    val asset = normalizeDocumentAsset(
      item = DocumentItem(
        id = "doc-1",
        title = "Pagella online",
        detail = "Documento",
      ),
      fileName = "pagella.html",
      mimeType = "text/html",
      base64Content = "PGgxPk9rPC9oMT4=",
      textPreview = "<h1>Ok</h1>",
      sourceUrl = "https://web.spaggiari.eu/sgv/app/default/report.php",
    )

    assertEquals(CapabilityStatus.AVAILABLE, asset.capabilityState.status)
    assertEquals("Anteprima web", asset.capabilityState.label)
    assertEquals("pagella.html", asset.fileName)
  }

  @Test
  fun normalizeSubject_readsTheTeacherArrayThatClassevivaActuallySends() {
    val subject = normalizeSubject(
      Json.parseToJsonElement(
        """{"id":"12","description":"MATEMATICA","teachers":[{"teacherName":"Rossi Mario"},{"name":"Bianchi Anna"}]}""",
      ),
    )

    assertEquals(listOf("Rossi Mario", "Bianchi Anna"), subject.teachers)
  }

  @Test
  fun normalizeStudentId_keepsRealIdsAndRefusesEverythingElse() {
    assertEquals("1234567", normalizeStudentId("S1234567A"))
    assertEquals("1234567", normalizeStudentId("G1234567"))
    assertEquals("1234567", normalizeStudentId("1234567"))
    // Un'email non e' un id: chi chiama deve poter passare alla sorgente successiva.
    assertNull(normalizeStudentId("mario.rossi@liceo.it"))
    assertNull(normalizeStudentId("mario2rossi"))
    assertNull(normalizeStudentId("   "))
    assertNull(normalizeStudentId(null))
  }

  private fun fixture(name: String) = Json.parseToJsonElement(
    checkNotNull(javaClass.classLoader?.getResource("fixtures/$name")) {
      "Fixture not found: $name"
    }.readText(),
  )
}

/** Un elemento della sezione Compiti nella forma di `w1/.../homeworks/index`, con dati inventati. */
internal const val HomeworksIndexItem = """
{
  "evtId": 48213,
  "evtCode": "NEWDC",
  "teacherId": 11,
  "teacherName": "BIANCHI ANNA",
  "homeworkDesc": "Pag 1371 es 282, 283, 311",
  "homeworkDone": true,
  "assignmentDate": "2026-09-26",
  "expiryDate": "2026-09-30",
  "subjectId": 3,
  "subjectDesc": "MATEMATICA",
  "lastStudentMsg": null,
  "lastTeacherMsg": null,
  "newMessages": false,
  "teacherFiles": [],
  "teacherLinks": [{ "title": "Esercizi extra", "url": "https://example.org/esercizi" }],
  "studentFiles": [],
  "correctedFiles": []
}
"""
