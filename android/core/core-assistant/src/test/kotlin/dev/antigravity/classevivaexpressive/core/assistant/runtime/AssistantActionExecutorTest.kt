package dev.antigravity.classevivaexpressive.core.assistant.runtime

import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionOutcome
import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionResult
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantAction
import dev.antigravity.classevivaexpressive.core.assistant.actions.RefreshSection
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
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

  /** I repository riescono anche senza rete, coi dati salvati: senza guardare lo stato l'assistente diceva «dati aggiornati». */
  @Test fun aRefreshThatReadNothingIsNotReportedAsDone() = runTest {
    val status = MutableStateFlow(SyncStatus(lastSuccessfulSyncEpochMillis = 123L))
    val grades = mockk<GradesRepository> { coEvery { refreshGrades(any()) } returns Result.success(emptyList()) }
    val dashboard = mockk<DashboardRepository> {
      every { observeSyncStatus() } returns MutableStateFlow(SyncStatus())
      coEvery { refreshWithStatus(any()) } answers { status.value }
      coEvery { refreshWithStatus(null) } answers { status.value }
    }
    val executor = AssistantActionExecutor(
      settings = mockk(), communications = mockk(), agenda = mockk(), grades = grades,
      homework = mockk(), lessons = mockk(), absences = mockk(), materials = mockk(),
      documents = mockk(), dashboard = dashboard, schoolYear = mockk(),
    )
    suspend fun refresh() = executor.perform(AssistantAction.Refresh(RefreshSection.VOTI))

    assertEquals(ActionResult(ActionOutcome.DONE, "dati aggiornati (voti)"), refresh())
    status.value = SyncStatus(state = SyncState.PARTIAL, message = "Nessuna connessione a Internet: voti.", failedSections = listOf("grades"))
    assertEquals(ActionResult(ActionOutcome.FAILED, "non aggiornati: voti (Nessuna connessione a Internet: voti)"), refresh())
    status.value = SyncStatus(message = "Il registro non pubblica voti per l'anno scolastico selezionato.")
    assertEquals("Il registro non pubblica voti per l'anno scolastico selezionato", refresh().message)
    status.value = SyncStatus(state = SyncState.SYNCING)
    assertEquals(ActionOutcome.FAILED, refresh().outcome)
    status.value = SyncStatus(state = SyncState.PARTIAL, tooManyRequests = true)
    assertEquals(ActionOutcome.FAILED, executor.perform(AssistantAction.Refresh(RefreshSection.TUTTO)).outcome)
    coVerify(exactly = 1) { dashboard.refreshWithStatus(null) }
    coVerify(exactly = 0) { grades.refreshGrades(any()) }
  }
}
