package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardAction
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wave 3-A: filtri, etichette d'azione, mittente, allegati in riga e «Aggiungi all'agenda». */
class CommunicationsActionAttachmentFirstTest {

  private val today: LocalDate = LocalDate.of(2026, 12, 8)

  // ─── Filtro «Allegati» ─────────────────────────────────────────────────────

  @Test
  fun attachmentsFilter_keepsOnlyCircularsWithAnAttachment() {
    val withRemote = communication("a", attachments = listOf(RemoteAttachment("r1", "orario.pdf")))
    val withBoard = communication("b", boardAttachments = listOf(NoticeboardAttachment("n1", "modulo.docx")))
    val plain = communication("c")

    assertTrue(matchesBoardFilter(withRemote, FILTER_ATTACHMENTS))
    assertTrue(matchesBoardFilter(withBoard, FILTER_ATTACHMENTS))
    assertFalse(matchesBoardFilter(plain, FILTER_ATTACHMENTS))
    assertTrue(matchesBoardFilter(plain, FILTER_ALL))
  }

  @Test
  fun boardFilterCounts_andLabels_showCountsOnlyWhenNonZero() {
    val list = listOf(
      communication("a", read = false, attachments = listOf(RemoteAttachment("r1", "a.pdf"))),
      communication("b", read = false, needsJoin = true),
      communication("c", read = true),
    )
    val counts = boardFilterCounts(list)

    assertEquals(BoardFilterCounts(unread = 2, todo = 1, attachments = 1), counts)
    assertEquals("Non lette (2)", boardFilterLabel(FILTER_UNREAD, counts))
    assertEquals("Da fare (1)", boardFilterLabel(FILTER_TODO, counts))
    assertEquals("Tutte", boardFilterLabel(FILTER_ALL, counts))
    assertEquals("Non lette", boardFilterLabel(FILTER_UNREAD, counts.copy(unread = 0)))
  }

  @Test
  fun allAttachments_mergesBothListsWithoutDuplicates() {
    val communication = communication(
      "a",
      attachments = listOf(RemoteAttachment("same", "doppio.pdf"), RemoteAttachment("extra", "extra.pdf")),
      boardAttachments = listOf(NoticeboardAttachment("same", "doppio.pdf", url = "https://x.test/1")),
    )

    val merged = communication.allAttachments()

    assertEquals(listOf("same", "extra"), merged.map { it.id })
    assertEquals("https://x.test/1", merged.first().url)
  }

  @Test
  fun attachmentPill_saysTheTypeForOneAndTheCountForMany() {
    assertEquals("PDF", attachmentPillLabel(listOf(RemoteAttachment("1", "Circolare 45.pdf"))))
    assertEquals("PDF", attachmentPillLabel(listOf(RemoteAttachment("1", "documento", mimeType = "application/pdf"))))
    assertEquals("Allegato", attachmentPillLabel(listOf(RemoteAttachment("1", "documento"))))
    assertEquals(
      "2 allegati",
      attachmentPillLabel(listOf(RemoteAttachment("1", "a.pdf"), RemoteAttachment("2", "b.pdf"))),
    )
    assertEquals("application/pdf", attachmentMimeType(RemoteAttachment("1", "Modulo.PDF")))
  }

  // ─── Etichette d'azione ────────────────────────────────────────────────────

  @Test
  fun actionLabels_nameTheConcreteRequest_neverTheReadState() {
    assertEquals("Da firmare", communicationActionLabel(communication("a", read = false, needsAck = true)))
    assertEquals("Rispondi", communicationActionLabel(communication("b", needsReply = true)))
    assertEquals("Adesione", communicationActionLabel(communication("c", needsJoin = true)))
    assertEquals("Carica file", communicationActionLabel(communication("d", needsFile = true)))
    assertEquals(
      "Carica file",
      communicationActionLabel(
        communication("e", actions = listOf(NoticeboardAction(NoticeboardActionType.UPLOAD, "Carica"))),
      ),
    )
    // Gia' letta e risposta mai letta: una vecchia circolare firmata altrove, non si riaccende.
    assertNull(communicationActionLabel(communication("f", read = true, needsAck = true)))
    // Scaricare un allegato non e' una richiesta.
    assertNull(
      communicationActionLabel(
        communication("g", actions = listOf(NoticeboardAction(NoticeboardActionType.DOWNLOAD, "Scarica"))),
      ),
    )
    assertNull(communicationBadgeLabel(communication("h", read = true)))
    assertNull(communicationBadgeLabel(communication("i", read = false)))
  }

  @Test
  fun detailBanner_followsTheSameHeuristicsAsTheButtons() {
    val base = communication("a", read = true)
    assertEquals("Da firmare", detailActionLabel(CommunicationDetail(base.copy(read = false, needsAck = true), "Testo")))
    assertEquals("Rispondi", detailActionLabel(CommunicationDetail(base, "Testo", replyUrl = "https://x.test/reply")))
    assertNull(
      detailActionLabel(CommunicationDetail(base, "Testo", replyUrl = "https://x.test/reply", replyText = "Fatto")),
    )
    val join = CommunicationDetail(base, "Testo", joinUrl = "https://x.test/join")
    assertNull(detailActionLabel(join))
    assertEquals("Adesione", detailActionLabel(join.copy(communication = base.copy(needsJoin = true))))
    assertEquals("Carica file", detailActionLabel(CommunicationDetail(base, "Testo", fileUploadUrl = "https://x.test/up")))
    assertNull(detailActionLabel(CommunicationDetail(base, "Avviso informativo.")))
  }

  @Test
  fun signAndJoin_askUntilTheyHaveAnAnswer() {
    // La firma letta da ClasseViva e ancora senza risposta chiede anche a circolare letta.
    val signOpen = communication("s", read = true, needsAck = true).copy(signReply = NoticeboardReply.PENDING)
    assertEquals("Da firmare", communicationActionLabel(signOpen))
    assertNull(communicationActionLabel(signOpen.copy(signReply = NoticeboardReply.YES)))
    assertNull(communicationActionLabel(signOpen.copy(signReply = NoticeboardReply.NO)))

    // `needJoin` resta vero dopo la risposta: conta la risposta.
    val joinOpen = communication("j", read = true, needsJoin = true)
    assertEquals("Adesione", communicationActionLabel(joinOpen))
    assertEquals("Adesione", communicationActionLabel(joinOpen.copy(joinReply = NoticeboardReply.PENDING)))
    assertNull(communicationActionLabel(joinOpen.copy(joinReply = NoticeboardReply.YES)))
    assertNull(communicationActionLabel(joinOpen.copy(joinReply = NoticeboardReply.NO)))
    // Anche l'azione JOIN del parser, sempre presente con `needJoin`, smette di chiedere.
    val joinAction = communication(
      "k",
      read = true,
      needsJoin = true,
      actions = listOf(NoticeboardAction(NoticeboardActionType.JOIN, "Aderisci")),
    ).copy(joinReply = NoticeboardReply.YES)
    assertNull(communicationActionLabel(joinAction))
  }

  @Test
  fun detail_keepsTheSignAndJoinRequestsVisibleWithTheirAnswer() {
    // Aprire la circolare la segna letta: la firma non deve sparire per questo.
    val read = communication("a", read = true, needsAck = true, needsJoin = true)
    val open = CommunicationDetail(read.copy(signReply = NoticeboardReply.PENDING, joinReply = NoticeboardReply.PENDING), "Testo")
    assertTrue(shouldShowAcknowledgeAction(open))
    assertTrue(shouldShowJoinAction(open))
    assertEquals("Da firmare", detailActionLabel(open))

    val signed = open.copy(communication = open.communication.copy(signReply = NoticeboardReply.YES))
    assertEquals("Adesione", detailActionLabel(signed))

    val answered = signed.copy(communication = signed.communication.copy(joinReply = NoticeboardReply.NO))
    assertTrue(shouldShowAcknowledgeAction(answered))
    assertTrue(shouldShowJoinAction(answered))
    assertEquals(AnsweredLabel, detailActionLabel(answered))

    assertEquals("La scuola chiede la tua firma.", signRequestText(null))
    assertEquals("Hai firmato la circolare.", signRequestText(NoticeboardReply.YES))
    assertEquals("Hai rifiutato la firma.", signRequestText(NoticeboardReply.NO))
    assertEquals("La scuola chiede se aderisci.", joinRequestText(NoticeboardReply.PENDING))
    assertEquals("Hai aderito.", joinRequestText(NoticeboardReply.YES))
    assertEquals("Hai indicato che non aderisci.", joinRequestText(NoticeboardReply.NO))
  }

  // ─── Mittente ──────────────────────────────────────────────────────────────

  @Test
  fun sender_isShownOnlyWhenItDistinguishesTheCircular() {
    val list = listOf(
      communication("a", sender = "IIS Galilei"),
      communication("b", sender = "IIS Galilei"),
      communication("c", sender = "iis galilei"),
      communication("d", sender = "Prof. Rossi"),
    )
    val dominant = dominantSender(list)

    assertEquals("iis galilei", dominant)
    assertNull(distinctiveSender(list[0], dominant))
    assertEquals("Prof. Rossi", distinctiveSender(list[3], dominant))
    assertNull(distinctiveSender(communication("e", sender = "Scuola"), null))
    assertNull(distinctiveSender(communication("f", sender = "Segreteria didattica", category = "Segreteria didattica"), null))
    assertEquals("12 dic 2026 · Prof. Rossi", communicationEyebrow(list[3].copy(date = "2026-12-12"), dominant))
    assertEquals("12 dic 2026", communicationEyebrow(list[0].copy(date = "2026-12-12"), dominant))
  }

  @Test
  fun dominantSender_needsAClearMajority() {
    assertNull(dominantSender(listOf(communication("a", sender = "A"), communication("b", sender = "A"))))
    assertNull(
      dominantSender(
        listOf(
          communication("a", sender = "A"),
          communication("b", sender = "B"),
          communication("c", sender = "C"),
        ),
      ),
    )
  }

  // ─── Note ──────────────────────────────────────────────────────────────────

  @Test
  fun noteSummary_hidesZeroCountsAndDoublesAsFilter() {
    val notes = listOf(
      note("a", read = false, severity = "high"),
      note("b", read = true, severity = "warning"),
      note("c", read = true, severity = ""),
    )
    val summary = noteSummary(notes)

    assertEquals(NoteSummary(total = 3, unread = 1, severe = 1, warning = 1), summary)
    assertEquals(
      listOf("Tutte (3)", "Non lette (1)", "Gravi (1)", "Attenzione (1)"),
      noteFilterOptions(summary).map { it.second },
    )
    assertEquals(
      listOf(NOTE_FILTER_ALL),
      noteFilterOptions(NoteSummary(total = 2, unread = 0, severe = 0, warning = 0)).map { it.first },
    )
    assertEquals(listOf("a"), notes.filter { matchesNoteFilter(it, NOTE_FILTER_SEVERE) }.map { it.id })
    assertEquals(listOf("b"), notes.filter { matchesNoteFilter(it, NOTE_FILTER_WARNING) }.map { it.id })
    assertEquals(listOf("a"), notes.filter { matchesNoteFilter(it, NOTE_FILTER_UNREAD) }.map { it.id })
    assertEquals("GRAVE", noteSeverityLabel(notes[0]))
    assertEquals("ATTENZIONE", noteSeverityLabel(notes[1]))
    assertEquals("INFORMATIVA", noteSeverityLabel(notes[2]))
  }

  @Test
  fun tabs_carryAMicroCounterOnlyWhenSomethingIsUnread() {
    assertEquals("Circolari (3)", tabLabel("Comunicazioni", unreadCommunications = 3, unreadNotes = 0))
    assertEquals("Circolari", tabLabel("Comunicazioni", unreadCommunications = 0, unreadNotes = 2))
    assertEquals("Note (2)", tabLabel("Note", unreadCommunications = 3, unreadNotes = 2))
    assertEquals("Note", tabLabel("Note", unreadCommunications = 3, unreadNotes = 0))
  }

  // ─── Estrazione della data per l'agenda ────────────────────────────────────

  @Test
  fun extractsNumericDatesWithAndWithoutYear() {
    assertEquals(LocalDate.of(2026, 12, 15), extractFutureDate("Consegna entro il 15/12/2026.", today))
    assertEquals(LocalDate.of(2026, 12, 15), extractFutureDate("Consegna entro il 15/12/26.", today))
    assertEquals(LocalDate.of(2026, 12, 15), extractFutureDate("Consegna entro il 15/12.", today))
    assertEquals(LocalDate.of(2026, 12, 15), extractFutureDate("Consegna entro il 15.12.2026.", today))
    assertEquals(LocalDate.of(2026, 12, 18), extractFutureDate("Evento 2026-12-18 in aula magna", today))
  }

  @Test
  fun extractsItalianTextualDates_rollingYearlessOnesToTheNearestYear() {
    assertEquals(LocalDate.of(2027, 1, 12), extractFutureDate("Uscita didattica lunedì 12 gennaio", today))
    assertEquals(LocalDate.of(2026, 12, 20), extractFutureDate("Concerto il 20 dicembre 2026", today))
    assertEquals(LocalDate.of(2026, 12, 1).plusYears(1), extractFutureDate("Assemblea 1° dic 2027", today))
    assertEquals(LocalDate.of(2027, 3, 3), extractFutureDate("Colloqui il 3 mar.", today))
  }

  @Test
  fun skipsPastDates_andKeepsTheFirstFutureOneInTextOrder() {
    val text = "Circolare del 3/12/2026. Rientro dei moduli entro il 12/12, uscita il 20 dicembre."

    assertEquals(LocalDate.of(2026, 12, 12), extractFutureDate(text, today))
  }

  @Test
  fun timesAreNotMistakenForDates() {
    val text = "Ricevimento alle ore 9.15 del 10/12"

    assertEquals(LocalDate.of(2026, 12, 10), extractFutureDate(text, today))
    assertEquals("09:15", extractTime(text))
    assertEquals("15:00", extractTime("Incontro dalle 15 in palestra"))
    assertNull(extractTime("Nessun orario qui"))
    assertNull(extractFutureDate("Ricevimento alle ore 9.15", today))
  }

  @Test
  fun ignoresImpossibleAndFarFutureDates() {
    assertNull(extractFutureDate("Protocollo 45/2026", today))
    assertNull(extractFutureDate("31/02/2027", today))
    assertNull(extractFutureDate("Scadenza 10/10/2031", today))
  }

  @Test
  fun suggestion_prefersTheTitle_thenTheBody_thenTomorrow() {
    val fromTitle = suggestAgendaDate("Sciopero del 15/12", "Il 10/12 alle 8:00 si entra regolarmente.", today)
    assertEquals(AgendaSuggestion(LocalDate.of(2026, 12, 15), null, true), fromTitle)

    val fromBody = suggestAgendaDate("Assemblea di istituto", "Si terrà il 10/12 alle 8:30.", today)
    assertEquals(AgendaSuggestion(LocalDate.of(2026, 12, 10), "08:30", true), fromBody)

    val fallback = suggestAgendaDate("Avviso", "Nessuna data indicata.", today)
    assertEquals(AgendaSuggestion(today.plusDays(1), null, false), fallback)
  }

  @Test
  fun agendaEvent_isDeterministicPerCircular() {
    val detail = CommunicationDetail(
      communication = communication("c42", title = "Uscita al museo", sender = "Prof. Bianchi", category = "Uscite"),
      content = "<p>Uscita al museo</p><p>Partenza alle 8:00 del 15/12.</p>",
    )
    val suggestion = suggestAgendaDate(detail.communication.title, detail.content, today)

    val event = buildAgendaEvent(detail, suggestion, now = LocalDateTime.of(2026, 12, 8, 10, 0))

    assertEquals("communication-agenda:c42", event.id)
    assertEquals(agendaEventId("c42"), buildAgendaEvent(detail, suggestion).id)
    assertEquals("Uscita al museo", event.title)
    assertEquals("2026-12-15", event.date)
    assertEquals("08:00", event.time)
    assertEquals("Uscite", event.subject)
    assertEquals(AgendaCategory.CUSTOM, event.category)
    assertTrue(event.description.startsWith("Prof. Bianchi"))
    assertTrue(event.description.contains("Partenza alle 8:00"))
    assertEquals("2026-12-08T10:00", event.createdAt)
  }

  private fun communication(
    id: String,
    title: String = "Circolare $id",
    read: Boolean = true,
    sender: String = "Scuola",
    category: String? = null,
    needsAck: Boolean = false,
    needsReply: Boolean = false,
    needsJoin: Boolean = false,
    needsFile: Boolean = false,
    actions: List<NoticeboardAction> = emptyList(),
    attachments: List<RemoteAttachment> = emptyList(),
    boardAttachments: List<NoticeboardAttachment> = emptyList(),
  ) = Communication(
    id = id,
    pubId = id,
    evtCode = "CIR",
    title = title,
    contentPreview = "Anteprima",
    sender = sender,
    date = "2026-12-01",
    read = read,
    attachments = attachments,
    category = category,
    needsAck = needsAck,
    needsReply = needsReply,
    needsJoin = needsJoin,
    needsFile = needsFile,
    actions = actions,
    noticeboardAttachments = boardAttachments,
  )

  private fun note(id: String, read: Boolean, severity: String) = Note(
    id = id,
    categoryCode = "NTCL",
    categoryLabel = "Nota disciplinare",
    title = "Nota $id",
    contentPreview = "",
    date = "2026-12-01",
    author = "Prof. Verdi",
    read = read,
    severity = severity,
  )
}
