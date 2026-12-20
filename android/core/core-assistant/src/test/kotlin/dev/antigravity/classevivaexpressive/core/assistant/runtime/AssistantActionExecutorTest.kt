package dev.antigravity.classevivaexpressive.core.assistant.runtime

import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionOutcome
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantAction
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantActionExecutorTest {
  @Test fun confirmationCannotReverseAPreviousRefusal() = runTest {
    val communications = mockk<CommunicationsRepository>()
    val executor = AssistantActionExecutor(
      settings = mockk(), communications = communications, agenda = mockk(), grades = mockk(),
      homework = mockk(), lessons = mockk(), absences = mockk(), materials = mockk(),
      documents = mockk(), dashboard = mockk(), schoolYear = mockk(),
    )
    val refused = Communication(
      id = "1", pubId = "10", evtCode = "CF", title = "Gita", contentPreview = "", sender = "Scuola",
      date = "2026-03-19", read = true, needsAck = true, needsJoin = true,
      signReply = NoticeboardReply.NO, joinReply = NoticeboardReply.NO,
    )
    coEvery { communications.getCommunicationDetail("10", "CF") } returns
      Result.success(CommunicationDetail(refused, "Gita", signatureChecked = true))
    val sign = executor.performPreConfirmed(AssistantAction.Acknowledge("10", "CF", "Gita"))
    val join = executor.performPreConfirmed(AssistantAction.Join("10", "CF", "Gita"))
    assertEquals(ActionOutcome.FAILED, sign.outcome)
    assertEquals(ActionOutcome.FAILED, join.outcome)
    coVerify(exactly = 0) { communications.acknowledgeCommunication(any(), any()) }
    coVerify(exactly = 0) { communications.joinCommunication(any(), any()) }
  }
}
