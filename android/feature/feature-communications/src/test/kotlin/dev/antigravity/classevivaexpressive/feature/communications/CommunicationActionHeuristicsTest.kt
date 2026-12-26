package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardAction
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.jsoup.Jsoup

class CommunicationActionHeuristicsTest {

  @Test
  fun shouldShowAcknowledgeAction_staysHiddenForSimpleUnreadMessages() {
    val detail = buildDetail(
      communication = buildCommunication(read = false),
      content = "Messaggio informativo senza presa visione.",
    )

    assertFalse(shouldShowAcknowledgeAction(detail))
  }

  @Test
  fun shouldShowAcknowledgeAction_staysVisibleOnceRead() {
    // Aprire la circolare la segna letta: se la firma sparisse per questo, non la si darebbe mai.
    // Data la risposta, la scheda resta per dirla e lasciarla cambiare.
    val detail = buildDetail(
      communication = buildCommunication(read = true, needsAck = true),
      content = "Messaggio con firma richiesta, gia' letto.",
    )

    assertTrue(shouldShowAcknowledgeAction(detail))
    assertEquals("Da firmare", detailActionLabel(detail))
  }

  @Test
  fun aReplyIsAskedOnlyWithAReasonToAsk() {
    val detail = buildDetail(
      content = "Autorizzazione uscita. Conferma adesione entro domani.",
    )

    assertFalse(asksReply(detail))
  }

  @Test
  fun aReplyIsAskedWhenTheTextSaysSoAndThereIsAPage() {
    val detail = buildDetail(
      content = "Rispondere al questionario entro domani.",
      portalDetailUrl = "https://web.spaggiari.eu/sgv/app/default/notice.php?id=7",
    )

    assertTrue(asksReply(detail))
  }

  @Test
  fun participationTextAndPortalLinksDoNotAuthorizeNativeAnswers() {
    val detail = buildDetail(
      content = "Compilare l'adesione all'uscita entro venerdi.",
      portalDetailUrl = "https://web.spaggiari.eu/sgv/app/default/notice.php?id=7",
    )

    assertFalse(shouldShowJoinAction(detail))
    assertFalse(shouldShowJoinAction(detail.copy(joinUrl = detail.portalDetailUrl)))
    assertFalse(shouldShowAcknowledgeAction(detail.copy(acknowledgeUrl = detail.portalDetailUrl)))
    assertNull(detailActionLabel(detail))
  }

  @Test
  fun actionHintsOnlyOfferTheRegisterDetailLink() {
    val page = "https://web.spaggiari.eu/sgv/app/default/notice.php?id=7"
    val detail = buildDetail(portalDetailUrl = page)
    assertNull(portalAnswerUrl(detail))
    assertEquals(page, portalAnswerUrl(detail.copy(content = "Richiesta di adesione.")))
    assertEquals(page, portalAnswerUrl(detail.copy(content = "Si richiede la firma.")))
    val mixedHints = detail.copy(content = "Rispondere con il PDF di adesione.")
    assertEquals(page, portalAnswerUrl(mixedHints))
    assertNull(detailActionLabel(mixedHints))
    assertFalse(asksReply(mixedHints))
    assertFalse(asksFile(mixedHints))
    assertEquals(page, portalAnswerUrl(detail.copy(joinUrl = "https://web.spaggiari.eu/join")))
    assertEquals(page, portalAnswerUrl(detail.copy(acknowledgeUrl = "https://web.spaggiari.eu/sign")))
    val hinted = detail.copy(
      actions = listOf(
        NoticeboardAction(NoticeboardActionType.ACKNOWLEDGE, "Firma"),
        NoticeboardAction(NoticeboardActionType.JOIN, "Aderisci"),
      ),
    )
    assertFalse(shouldShowJoinAction(hinted))
    assertFalse(shouldShowAcknowledgeAction(hinted))
    assertNull(detailActionLabel(hinted))
    assertEquals(page, portalAnswerUrl(hinted))
    assertNull(portalAnswerUrl(hinted.copy(communication = buildCommunication(needsJoin = true, needsAck = true))))
    assertNull(portalAnswerUrl(detail.copy(portalDetailUrl = null, joinUrl = page)))
  }

  @Test
  fun registerShortcutRequiresAnHttpsDetailOnATrustedHost() {
    val hinted = buildDetail(content = "Confermare la partecipazione.")
    val page = "https://WWW.ClasseViva.it:443/notice?id=3"
    assertEquals(page, portalAnswerUrl(hinted.copy(portalDetailUrl = page)))
    for (url in listOf(
      "http://web.spaggiari.eu/notice",
      "https://web.spaggiari.eu.other.test/notice",
      "https://fakeclasseviva.it/notice",
      "https://web.spaggiari.eu@other.test/notice",
      "https://other.test@web.spaggiari.eu/notice",
      "https://web.spaggiari.eu:8443/notice",
      "https://web.spaggiari.eu/",
      "https://web.spaggiari.eu/invalid path",
      "javascript:alert(1)",
      "//web.spaggiari.eu/notice",
    )) {
      assertNull(url, portalAnswerUrl(hinted.copy(portalDetailUrl = url)))
    }
  }

  @Test
  fun aFileIsAskedWhenTheTextSaysSoAndThereIsAPage() {
    val detail = buildDetail(
      content = "Caricare il modulo firmato in pdf nella comunicazione.",
      portalDetailUrl = "https://web.spaggiari.eu/sgv/app/default/notice.php?id=7",
    )

    assertTrue(asksFile(detail))
  }

  @Test
  fun answersAreGivenOnTheSite() {
    val board = "https://web.spaggiari.eu/sif/app/default/bacheca_personale.php"
    val page = "https://web.spaggiari.eu/sgv/app/default/notice.php?id=7"
    val plain = buildDetail(content = "Avviso.")
    assertNull(siteRequestText(plain))
    // Il registro dice che serve, ma non da' la pagina: si apre la Bacheca.
    val asked = plain.copy(communication = plain.communication.copy(needsReply = true, needsFile = true))
    assertEquals("La risposta e il file si mandano dal sito di ClasseViva.", siteRequestText(asked))
    assertEquals(board, siteAnswerUrl(asked))
    assertEquals("Rispondi", detailActionLabel(asked))
    val answered = asked.copy(replyText = "Sì", replyUrl = "$page&a=reply", portalDetailUrl = page)
    assertEquals("Il file si carica dal sito di ClasseViva.", siteRequestText(answered))
    assertEquals(page, siteAnswerUrl(answered))
    assertEquals("$page&a=reply", siteAnswerUrl(answered.copy(replyText = null)))
    assertEquals(board, siteAnswerUrl(asked.copy(replyUrl = "https://example.org/reply")))
    // Quello che dice la riga dell'elenco vale anche se il dettaglio porta solo il testo.
    val listed = plain.copy(communication = plain.communication.copy(
      actions = listOf(NoticeboardAction(NoticeboardActionType.REPLY, "Rispondi", url = "$page&a=reply")),
    ))
    assertEquals(communicationActionLabel(listed.communication), detailActionLabel(listed))
    assertEquals("La risposta si manda dal sito di ClasseViva.", siteRequestText(listed))
    assertEquals("$page&a=reply", siteAnswerUrl(listed))
  }

  @Test
  fun plainCircularBodyWithAngleBracketsKeepsItsLineBreaks() {
    val plain = "2 < 3 e 5 > 4\nRiga successiva"

    assertNull(sanitizedCircularHtml(plain))
    assertEquals(plain, renderCommunicationContent(plain, "Circolare"))
  }

  @Test
  fun richCircularBodyKeepsTextAndHttpsLinksAndFiltersExecutableMarkup() {
    val html = sanitizedCircularHtml(
      """
      <p>Avviso <strong>importante</strong></p>
      <a href="https://example.test/avviso">Dettaglio</a>
      <a href="javascript:alert(1)">Collegamento non valido</a>
      <img src="https://example.test/immagine.png">
      <script>alert(1)</script>
      """.trimIndent(),
    )
    val document = Jsoup.parseBodyFragment(requireNotNull(html))

    assertEquals("importante", document.select("strong").text())
    assertEquals(listOf("https://example.test/avviso"), document.select("a[href]").eachAttr("href"))
    assertTrue(document.select("script, img").isEmpty())
  }

  @Test
  fun boardFilterDaFare_keepsOnlyCircularsThatAskSomething() {
    val toSign = buildCommunication(read = false, needsAck = true)
    val toJoin = buildCommunication(read = true, needsJoin = true)
    val plainUnread = buildCommunication(read = false)
    val plainRead = buildCommunication(read = true)

    assertTrue(matchesBoardFilter(toSign, "Da fare"))
    assertTrue(matchesBoardFilter(toJoin, "Da fare"))
    assertFalse(matchesBoardFilter(plainUnread, "Da fare"))
    assertFalse(matchesBoardFilter(plainRead, "Da fare"))

    assertTrue(matchesBoardFilter(plainUnread, "Non lette"))
    assertFalse(matchesBoardFilter(toJoin, "Non lette"))
    assertTrue(matchesBoardFilter(plainRead, "Tutte"))
  }

  private fun buildCommunication(
    read: Boolean = true,
    needsAck: Boolean = false,
    needsReply: Boolean = false,
    needsJoin: Boolean = false,
    needsFile: Boolean = false,
  ) = Communication(
    id = "c1",
    pubId = "c1",
    evtCode = "CIR",
    title = "Circolare",
    contentPreview = "Preview",
    sender = "Scuola",
    date = "2026-03-20",
    read = read,
    needsAck = needsAck,
    needsReply = needsReply,
    needsJoin = needsJoin,
    needsFile = needsFile,
    capabilityState = CapabilityState(),
  )

  private fun buildDetail(
    communication: Communication = buildCommunication(),
    content: String = "Contenuto",
    portalDetailUrl: String? = null,
    replyUrl: String? = null,
    joinUrl: String? = null,
    fileUploadUrl: String? = null,
    replyText: String? = null,
  ) = CommunicationDetail(
    communication = communication,
    content = content,
    portalDetailUrl = portalDetailUrl,
    replyUrl = replyUrl,
    joinUrl = joinUrl,
    fileUploadUrl = fileUploadUrl,
    replyText = replyText,
  )
}
