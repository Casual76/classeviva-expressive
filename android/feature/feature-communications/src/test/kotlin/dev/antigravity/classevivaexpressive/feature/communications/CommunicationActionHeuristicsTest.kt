package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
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
  fun shouldShowReplyComposer_requiresAnActionableEndpoint() {
    val detail = buildDetail(
      content = "Autorizzazione uscita. Conferma adesione entro domani.",
    )

    assertFalse(shouldShowReplyComposer(detail))
  }

  @Test
  fun shouldShowReplyComposer_usesPortalDetailFallbackWhenReplyIntentIsDetected() {
    val detail = buildDetail(
      content = "Rispondere al questionario entro domani.",
      portalDetailUrl = "https://web.spaggiari.eu/sgv/app/default/notice.php?id=7",
    )

    assertTrue(shouldShowReplyComposer(detail))
  }

  @Test
  fun shouldShowJoinAction_usesPortalDetailFallbackWhenJoinIntentIsDetected() {
    val detail = buildDetail(
      content = "Compilare l'adesione all'uscita entro venerdi.",
      portalDetailUrl = "https://web.spaggiari.eu/sgv/app/default/notice.php?id=7",
    )

    assertTrue(shouldShowJoinAction(detail))
  }

  @Test
  fun shouldShowUploadAction_usesPortalDetailFallbackWhenUploadIntentIsDetected() {
    val detail = buildDetail(
      content = "Caricare il modulo firmato in pdf nella comunicazione.",
      portalDetailUrl = "https://web.spaggiari.eu/sgv/app/default/notice.php?id=7",
    )

    assertTrue(shouldShowUploadAction(detail))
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
