package dev.antigravity.classevivaexpressive.feature.absences

import dev.antigravity.classevivaexpressive.core.designsystem.theme.PickedAttachment
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AttachmentTooLargeException
import dev.antigravity.classevivaexpressive.core.data.sync.JustificationPausedException
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceJustificationRequest
import dev.antigravity.classevivaexpressive.core.domain.model.SubmissionUncertain
import dev.antigravity.classevivaexpressive.core.domain.model.UnknownJustification
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceCheck
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AbsencesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.time.LocalDate
import java.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AbsencesViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher()
  private val absencesRepository = mockk<AbsencesRepository>(relaxed = true)
  private val lessonsRepository = mockk<LessonsRepository>(relaxed = true)
  private val homeworkRepository = mockk<HomeworkRepository>(relaxed = true)
  private val materialsRepository = mockk<MaterialsRepository>(relaxed = true)
  private val absencesFlow = MutableStateFlow<List<AbsenceRecord>>(emptyList())

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    every { absencesRepository.observeAbsences() } returns absencesFlow
    coEvery { absencesRepository.refreshAbsences(any()) } returns Result.success(emptyList())
    stubContext()
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun stubContext(
    lessons: List<Lesson> = emptyList(),
    homeworks: List<Homework> = emptyList(),
    materials: List<MaterialItem> = emptyList(),
    template: TimetableTemplate? = TimetableTemplate(),
  ) {
    every { lessonsRepository.observeLessons() } returns flowOf(lessons)
    every { homeworkRepository.observeHomeworks() } returns flowOf(homeworks)
    every { materialsRepository.observeMaterials() } returns flowOf(materials)
    every { lessonsRepository.observeTimetableTemplate() } returns (template?.let { flowOf(it) } ?: emptyFlow())
  }

  /** Lo stato si legge da `state.value`: un collettore in background tiene viva la condivisione. */
  private fun TestScope.buildViewModel(): AbsencesViewModel {
    val vm = AbsencesViewModel(absencesRepository, lessonsRepository, homeworkRepository, materialsRepository)
    backgroundScope.launch(testDispatcher) { vm.state.collect {} }
    advanceUntilIdle()
    return vm
  }

  private fun absence(
    id: String,
    date: String,
    type: AbsenceType = AbsenceType.ABSENCE,
    justified: Boolean = false,
    canJustify: Boolean = true,
  ) = AbsenceRecord(id = id, date = date, type = type, justified = justified, canJustify = canJustify)

  // ─── Caricamento ─────────────────────────────────────────────────────────

  @Test
  fun absencesFromRepository_areSplitIntoPendingAndHistory() = runTest(testDispatcher) {
    absencesFlow.value = listOf(
      absence("p1", "2026-11-03"),
      absence("h1", "2026-11-04", justified = true),
      absence("h2", "2026-11-05", AbsenceType.LATE, canJustify = false),
    )
    val vm = buildViewModel()

    val state = vm.state.value
    assertEquals(3, state.absences.size)
    assertEquals(listOf("p1"), state.pending.map { it.id })
    assertEquals(listOf("h2", "h1"), state.history.map { it.id })
    assertTrue(state.hasPortalOnly)
    assertEquals(2, state.typeCounts[AbsenceType.ABSENCE])
    assertEquals(1, state.typeCounts[AbsenceType.LATE])
  }

  @Test
  fun initialState_hasEmptyLists() = runTest(testDispatcher) {
    val vm = buildViewModel()
    assertTrue(vm.state.value.absences.isEmpty())
    assertTrue(vm.state.value.pending.isEmpty())
    assertTrue(vm.state.value.batchJustifiable.isEmpty())
  }

  @Test
  fun budget_isComputedFromTheTimetableTemplate() = runTest(testDispatcher) {
    val template = TimetableTemplate(
      slots = (1..5).flatMap { day ->
        (0 until 6).map { hour -> TemplateSlot(dayOfWeek = day, time = "%02d:00".format(8 + hour), durationMinutes = 60, subject = "S") }
      },
    )
    stubContext(template = template)
    absencesFlow.value = listOf(absence("a", "2026-11-02"), absence("b", "2026-11-09"))
    val vm = buildViewModel()

    val budget = vm.state.value.budget
    assertNotNull(budget)
    // Due lunedi' da 6 ore su 30 ore a settimana per 33 settimane.
    assertEquals(12.0, budget!!.estimatedHoursMissed, 0.001)
    assertEquals(247.5, budget.estimatedAnnualHoursLimit, 0.001)
    assertFalse(budget.isWarning)
  }

  @Test
  fun budget_waitsForTheTemplateButTheListDoesNot() = runTest(testDispatcher) {
    stubContext(template = null)
    absencesFlow.value = listOf(absence("a", "2026-11-02"))
    val vm = buildViewModel()

    assertNull(vm.state.value.budget)
    assertEquals(1, vm.state.value.absences.size)
  }

  // ─── Filtri e calendario ─────────────────────────────────────────────────

  @Test
  fun typeFilter_filtersPendingHistoryAndCalendar() = runTest(testDispatcher) {
    absencesFlow.value = listOf(
      absence("p-abs", "2026-11-03"),
      absence("p-late", "2026-11-04", AbsenceType.LATE),
      absence("h-abs", "2026-10-03", justified = true),
      absence("h-exit", "2026-10-04", AbsenceType.EXIT, justified = true),
    )
    val vm = buildViewModel()

    vm.setTypeFilter(setOf(AbsenceType.LATE, AbsenceType.EXIT))
    advanceUntilIdle()

    val state = vm.state.value
    assertEquals(listOf("p-late"), state.pending.map { it.id })
    assertEquals(listOf("h-exit"), state.history.map { it.id })
    assertEquals(setOf(LocalDate.of(2026, 10, 4)), state.calendarDays.keys)
    // Le pillole contano sempre tutto l'anno, non il filtro.
    assertEquals(2, state.typeCounts[AbsenceType.ABSENCE])

    vm.setTypeFilter(emptySet())
    advanceUntilIdle()
    assertEquals(2, vm.state.value.history.size)
  }

  @Test
  fun calendar_marksHistoryDaysAndShowsTheTappedDay() = runTest(testDispatcher) {
    absencesFlow.value = listOf(
      absence("pending", "2026-11-03"),
      absence("late", "2026-10-06", AbsenceType.LATE, justified = true),
      absence("exit", "2026-10-06", AbsenceType.EXIT, justified = true),
      absence("abs", "2026-10-07", justified = true),
    )
    val vm = buildViewModel()

    vm.setViewMode(AbsencesViewMode.Calendar)
    vm.selectCalendarDate("2026-10-06")
    advanceUntilIdle()

    val state = vm.state.value
    assertEquals(AbsencesViewMode.Calendar, state.viewMode)
    // Lo storico non ripete le pendenti: il 3 novembre sta in «Da giustificare».
    assertFalse(LocalDate.of(2026, 11, 3) in state.calendarDays)
    assertEquals(AbsenceType.EXIT, state.calendarDays.getValue(LocalDate.of(2026, 10, 6)).dominant)
    assertEquals(AbsenceType.ABSENCE, state.calendarDays.getValue(LocalDate.of(2026, 10, 7)).dominant)
    assertEquals(setOf("late", "exit"), state.selectedDayAbsences.map { it.id }.toSet())

    vm.selectCalendarDate(null)
    advanceUntilIdle()
    assertTrue(vm.state.value.selectedDayAbsences.isEmpty())
  }

  // ─── «Cosa ho perso» ─────────────────────────────────────────────────────

  @Test
  fun openDetail_correlatesWhatWasMissedThatDay() = runTest(testDispatcher) {
    stubContext(
      lessons = listOf(
        Lesson(id = "l1", subject = "MATEMATICA", date = "2026-11-03", time = "08:00", durationMinutes = 60, topic = "Derivate"),
        Lesson(id = "l2", subject = "STORIA", date = "2026-11-04", time = "08:00", durationMinutes = 60),
      ),
      homeworks = listOf(
        Homework(id = "h1", subject = "MATEMATICA", description = "Es. 3", dueDate = "2026-11-06", assignedDate = "2026-11-03"),
      ),
      materials = listOf(
        MaterialItem(
          id = "m1", teacherId = "t", teacherName = "Rossi", folderId = "f", folderName = "Dispense", title = "Slide",
          objectId = "o", objectType = "file", sharedAt = "2026-11-03", capabilityState = CapabilityState(),
        ),
      ),
    )
    val target = absence("a1", "2026-11-03", justified = true)
    absencesFlow.value = listOf(target)
    val vm = buildViewModel()

    vm.openDetail(target)
    advanceUntilIdle()

    val state = vm.state.value
    assertEquals("a1", state.detailAbsence?.id)
    val missed = state.missedDay!!
    assertEquals(listOf("MATEMATICA"), missed.lessons.map { it.subject })
    assertEquals(listOf("h1"), missed.homeworks.map { it.id })
    assertEquals(listOf("m1"), missed.materials.map { it.id })

    vm.dismissDetail()
    advanceUntilIdle()
    assertNull(vm.state.value.detailAbsence)
    assertNull(vm.state.value.missedDay)
  }

  // ─── Giustificazione singola ─────────────────────────────────────────────

  @Test
  fun requestAndDismissJustification() = runTest(testDispatcher) {
    val target = absence("a2", "2026-03-21")
    absencesFlow.value = listOf(target)
    val vm = buildViewModel()

    vm.openDetail(target)
    vm.requestJustification(target)
    advanceUntilIdle()
    assertEquals(target, vm.state.value.selectedAbsence)
    // Aprire la giustificazione chiude il dettaglio: un foglio alla volta.
    assertNull(vm.state.value.detailAbsence)

    vm.dismissJustification()
    advanceUntilIdle()
    assertNull(vm.state.value.selectedAbsence)
    assertNull(vm.state.value.justification)
  }

  @Test
  fun aLinkAndAnUnchangedListCannotSayJustificationSent() = runTest(testDispatcher) {
    val a = absence("a", "2026-03-23").copy(justifyUrl = "/pagina")
    absencesFlow.value = listOf(a)
    // Dopo il GET del solo collegamento la vecchia strada restituiva l'elenco invariato come successo.
    coEvery { absencesRepository.justifyAbsence(a, any(), any()) } returns Result.success(listOf(a))
    val vm = buildViewModel()
    vm.requestJustification(a)
    vm.justify("Visita")
    advanceUntilIdle()
    assertFalse(vm.state.value.justificationSent)
    assertFalse(vm.state.value.lastMessage == "Giustificazione inviata.")
    coVerify(exactly = 1) { absencesRepository.justifyAbsence(a, "Visita", any()) }
  }

  @Test
  fun anUnrecognisedFormSaysNothingWasSentAndKeepsTheReason() = runTest(testDispatcher) {
    val (a, b) = listOf("a", "b").map { absence(it, "2026-03-23") }
    absencesFlow.value = listOf(a, b)
    coEvery { absencesRepository.justifyAbsence(a, any(), any()) } returns
      Result.failure(dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite("https://web.spaggiari.eu/libretto"))
    val vm = buildViewModel()
    vm.requestBatchJustification()
    vm.justify("Visita")
    advanceUntilIdle()
    assertEquals("https://web.spaggiari.eu/libretto", vm.state.value.justification?.site)
    assertEquals(listOf("a", "b"), vm.state.value.justification?.absences?.map { it.id })
    assertEquals("Non ho mandato niente: questo modulo si completa sul sito.", vm.state.value.lastMessage)
    assertFalse(vm.state.value.justificationSent)
    vm.justify("Visita")
    advanceUntilIdle()
    coVerify(exactly = 1) { absencesRepository.justifyAbsence(any(), any(), any()) }
  }

  @Test
  fun anOpenSheetCannotSendARemovedOrJustifiedRow() = runTest(testDispatcher) {
    val a = absence("a", "2026-03-23")
    absencesFlow.value = listOf(a)
    val vm = buildViewModel()
    vm.requestJustification(a)
    absencesFlow.value = listOf(a.copy(justified = true))
    vm.justify("Visita")
    absencesFlow.value = emptyList()
    vm.justify("Visita")
    coVerify(exactly = 0) { absencesRepository.justifyAbsence(any(), any(), any()) }
  }

  @Test
  fun justify_callsRepositoryWithReasonAndClearsSelection() = runTest(testDispatcher) {
    val target = absence("a4", "2026-03-23")
    absencesFlow.value = listOf(target)
    coEvery { absencesRepository.justifyAbsence(target, any(), any()) } returns Result.success(listOf(target.copy(justified = true)))
    val vm = buildViewModel()

    vm.requestJustification(target)
    vm.justify("Malattia")
    advanceUntilIdle()

    val state = vm.state.value
    assertNull(state.selectedAbsence)
    assertEquals("Risulta giustificata.", state.lastMessage)
    assertTrue(state.justificationSent)
    assertNull(state.justificationErrorAbsenceId)
    assertFalse(state.isSubmitting)
    coVerify { absencesRepository.justifyAbsence(target, "Malattia", any()) }
  }

  @Test
  fun justify_setsErrorMessageOnFailure_andDismissClearsIt() = runTest(testDispatcher) {
    val target = absence("a5", "2026-03-24")
    absencesFlow.value = listOf(target)
    coEvery { absencesRepository.justifyAbsence(target, any(), any()) } returns Result.failure(Exception("Errore server"))
    val vm = buildViewModel()

    vm.requestJustification(target)
    vm.justify("Motivo")
    advanceUntilIdle()

    assertEquals("Errore server", vm.state.value.lastMessage)
    assertEquals(target.id, vm.state.value.justificationErrorAbsenceId)
    assertFalse(vm.state.value.justificationSent)
    assertEquals(target, vm.state.value.selectedAbsence)

    vm.dismissJustification()
    advanceUntilIdle()
    assertNull(vm.state.value.selectedAbsence)
    assertNull(vm.state.value.lastMessage)
    assertNull(vm.state.value.justificationErrorAbsenceId)
  }

  @Test
  fun unconfirmedIsNeitherSuccessNorRetryEvenAfterReopening() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-17")
    val b = absence("b", "2026-11-18")
    absencesFlow.value = listOf(a, b)
    coEvery { absencesRepository.justifyAbsence(a, any(), any()) } coAnswers {
      absencesFlow.value = listOf(a.copy(check = AbsenceCheck.UNKNOWN), b)
      Result.failure(SubmissionUncertain(UnknownJustification))
    }
    val vm = buildViewModel()
    vm.requestJustification(a)
    vm.justify("Visita")
    advanceUntilIdle()
    assertFalse(vm.state.value.justificationSent)
    assertEquals("Visita", vm.state.value.justification?.reason)
    assertEquals(2, vm.state.value.pending.size)
    assertTrue(vm.state.value.batchJustifiable.isEmpty())
    vm.justify()
    val reopened = buildViewModel()
    reopened.requestJustification(a)
    reopened.requestBatchJustification()
    reopened.justify()
    assertNull(reopened.state.value.justification)
    absencesFlow.value = listOf(a.copy(justified = true), b)
    advanceUntilIdle()
    assertEquals(listOf(b), reopened.state.value.pending)
    coVerify(exactly = 1) { absencesRepository.justifyAbsence(any(), any(), any()) }
  }

  @Test
  fun verificationBelongsToTheRowEvenWhenTheSheetMessageWasDismissed() = runTest(testDispatcher) {
    val a = absence("a", "2026-03-23")
    absencesFlow.value = listOf(a)
    val vm = buildViewModel()
    vm.requestJustification(a)
    vm.updateReason("Visita")
    absencesFlow.value = listOf(a.copy(check = AbsenceCheck.UNKNOWN))
    vm.clearMessage()
    assertEquals(a.id, vm.state.value.justificationErrorAbsenceId)
    assertEquals(UnknownJustification, vm.state.value.lastMessage)
    absencesFlow.value = listOf(a.copy(check = AbsenceCheck.NOT_FOUND))
    assertEquals("L'ultimo invio non risulta ancora sul registro.", vm.state.value.lastMessage)
    assertEquals("Visita", vm.state.value.justification?.reason)
    coVerify(exactly = 0) { absencesRepository.justifyAbsence(any(), any(), any()) }
  }

  @Test
  fun repeatedSubmitSendsOnceAndDoesNotCloseAnotherSelectedAbsence() = runTest(testDispatcher) {
    val first = absence("a1", "2026-11-17")
    val second = first.copy(id = "a2")
    absencesFlow.value = listOf(first, second)
    val reply = CompletableDeferred<Result<List<AbsenceRecord>>>()
    coEvery { absencesRepository.justifyAbsence(first, any(), any()) } coAnswers { reply.await() }
    val vm = buildViewModel()

    vm.requestJustification(first)
    vm.justify("Malattia")
    vm.justify("Malattia")
    coVerify(exactly = 1) { absencesRepository.justifyAbsence(first, "Malattia", any()) }
    vm.requestJustification(second)
    reply.complete(Result.success(listOf(first.copy(justified = true), second)))
    advanceUntilIdle()

    assertEquals("a2", vm.state.value.selectedAbsence?.id)
    assertFalse(vm.state.value.isSubmitting)
  }

  @Test
  fun cancelledSubmissionClearsBusyStateWithoutAnErrorNotice() = runTest(testDispatcher) {
    val target = absence("a1", "2026-11-17")
    absencesFlow.value = listOf(target)
    coEvery { absencesRepository.justifyAbsence(any(), any(), any()) } returns
      Result.failure(kotlinx.coroutines.CancellationException("cancelled"))
    val vm = buildViewModel()

    vm.requestJustification(target)
    vm.justify("Motivo")
    advanceUntilIdle()

    assertFalse(vm.state.value.isSubmitting)
    assertNull(vm.state.value.lastMessage)
    assertEquals(target, vm.state.value.selectedAbsence)
  }

  // ─── Allegato ────────────────────────────────────────────────────────────

  private fun TestScope.pickCertificate(vm: AbsencesViewModel, read: suspend () -> Result<PickedAttachment>) {
    assertTrue(vm.beginAttachmentPick())
    vm.onAttachmentPicked(checkNotNull(vm.pickerId.value)) { read().getOrThrow() }
  }

  @Test
  fun aLateCertificateCannotMoveToAnotherSheetEvenForTheSameAbsence() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-17")
    val b = absence("b", "2026-11-18")
    absencesFlow.value = listOf(a, b)
    val vm = buildViewModel()
    for (next in listOf(b, a)) {
      val release = CompletableDeferred<Unit>()
      vm.requestJustification(a)
      pickCertificate(vm) {
        release.await()
        Result.success(PickedAttachment("a.pdf", "application/pdf", byteArrayOf(1)))
      }
      vm.dismissJustification()
      vm.requestJustification(next)
      release.complete(Unit)
      advanceUntilIdle()
      assertNull(vm.state.value.attachment)
      assertNull(vm.state.value.attachmentError)
      vm.dismissJustification()
    }
  }

  @Test
  fun aCancelledChoiceCannotSupplyTheNextCertificate() = runTest(testDispatcher) {
    val a = absence("a", "2026-03-23")
    absencesFlow.value = listOf(a)
    val vm = buildViewModel()
    vm.requestJustification(a)
    assertTrue(vm.beginAttachmentPick())
    val old = checkNotNull(vm.pickerId.value)
    vm.onAttachmentPicked(old, null)
    assertTrue(vm.beginAttachmentPick())
    vm.onAttachmentPicked(old) { error("Scelta annullata") }
    assertTrue(vm.state.value.isReadingAttachment)
    vm.onAttachmentPicked(checkNotNull(vm.pickerId.value)) { PickedAttachment("nuovo.pdf", null, byteArrayOf(2)) }
    assertEquals("nuovo.pdf", vm.state.value.attachment?.fileName)
  }

  @Test
  fun readingACertificateBlocksSubmissionUntilItArrives() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-17")
    absencesFlow.value = listOf(a)
    coEvery { absencesRepository.justifyAbsence(any(), any(), any()) } returns Result.success(listOf(a.copy(justified = true)))
    val vm = buildViewModel()
    val release = CompletableDeferred<Unit>()
    vm.requestJustification(a)
    pickCertificate(vm) {
      release.await()
      Result.success(PickedAttachment("a.pdf", "application/pdf", byteArrayOf(1)))
    }
    vm.justify("Visita")
    coVerify(exactly = 0) { absencesRepository.justifyAbsence(any(), any(), any()) }
    release.complete(Unit)
    advanceUntilIdle()
    vm.justify("Visita")
    coVerify(exactly = 1) { absencesRepository.justifyAbsence(a, "Visita", match { it.attachment?.fileName == "a.pdf" }) }
  }

  @Test
  fun theFirstJustificationOnlyNeedsTheOriginalAction() = runTest(testDispatcher) {
    val row = absence("a", "2026-11-17").copy(explicit = false, justifyUrl = "/pagina")
    absencesFlow.value = listOf(row)
    coEvery { absencesRepository.justifyAbsence(row, any(), any()) } returns
      Result.success(listOf(row.copy(justified = true)))
    val vm = buildViewModel()
    vm.requestJustification(row)
    vm.justify("Visita")
    advanceUntilIdle()
    coVerify(exactly = 1) { absencesRepository.justifyAbsence(row, "Visita", any()) }
    assertFalse(vm.state.value.justificationSent)
  }

  @Test
  fun justify_sendsThePickedCertificate() = runTest(testDispatcher) {
    val target = absence("a1", "2026-11-17")
    absencesFlow.value = listOf(target)
    val request = slot<AbsenceJustificationRequest>()
    coEvery { absencesRepository.justifyAbsence(target, any(), capture(request)) } returns Result.success(listOf(target.copy(justified = true)))
    val vm = buildViewModel()
    val bytes = "pdf-bytes".toByteArray()

    vm.requestJustification(target)
    pickCertificate(vm) { Result.success(PickedAttachment("cert.pdf", "application/pdf", bytes)) }
    advanceUntilIdle()
    assertEquals("cert.pdf", vm.state.value.attachment?.fileName)

    vm.justify("Visita medica")
    advanceUntilIdle()

    assertEquals("a1", request.captured.absenceId)
    assertEquals("Visita medica", request.captured.reasonText)
    val payload = request.captured.attachment!!
    assertEquals("cert.pdf", payload.fileName)
    assertArrayEquals(bytes, Base64.getDecoder().decode(payload.base64Content))
    // Inviato: l'allegato non resta in giro per la prossima giustificazione.
    assertNull(vm.state.value.attachment)
  }

  @Test
  fun attachmentTooLarge_isReportedAndRemovable() = runTest(testDispatcher) {
    val target = absence("a1", "2026-11-17")
    absencesFlow.value = listOf(target)
    val vm = buildViewModel()

    vm.requestJustification(target)
    pickCertificate(vm) { Result.failure(AttachmentTooLargeException()) }
    advanceUntilIdle()
    assertNull(vm.state.value.attachment)
    assertTrue(vm.state.value.attachmentError!!.contains("5 MB"))

    pickCertificate(vm) { Result.success(PickedAttachment("ok.jpg", "image/jpeg", ByteArray(4))) }
    advanceUntilIdle()
    assertNull(vm.state.value.attachmentError)
    vm.removeAttachment()
    advanceUntilIdle()
    assertNull(vm.state.value.attachment)
  }

  // ─── Giustificazione multipla ────────────────────────────────────────────

  @Test
  fun justifyAll_sendsEveryJustifiableInSequence() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-03")
    val b = absence("b", "2026-11-04", AbsenceType.LATE)
    val c = absence("c", "2026-11-05")
    val portal = absence("p", "2026-11-06", canJustify = false)
    absencesFlow.value = listOf(a, b, c, portal)
    coEvery { absencesRepository.justifyAbsence(any(), any(), any()) } answers {
      val posted = firstArg<AbsenceRecord>()
      absencesFlow.value = absencesFlow.value.map { if (it.id == posted.id) posted.copy(justified = true) else it }
      Result.success(absencesFlow.value)
    }
    val vm = buildViewModel()

    assertEquals(setOf("a", "b", "c"), vm.state.value.batchJustifiable.map { it.id }.toSet())
    vm.requestBatchJustification()
    advanceUntilIdle()
    assertTrue(vm.state.value.justification!!.isBatch)
    assertNull(vm.state.value.selectedAbsence)

    vm.justify("Malattia")
    advanceUntilIdle()

    coVerifyOrder {
      absencesRepository.justifyAbsence(c, "Malattia", any())
      absencesRepository.justifyAbsence(b, "Malattia", any())
      absencesRepository.justifyAbsence(a, "Malattia", any())
    }
    coVerify(exactly = 0) { absencesRepository.justifyAbsence(portal, any(), any()) }
    val state = vm.state.value
    assertEquals("3 giustificate", state.lastMessage)
    assertTrue(state.justificationSent)
    assertNull(state.justification)
  }

  @Test
  fun onlyTheLastReadingCountsIfTheGroupContradictsItself() = runTest(testDispatcher) {
    val rows = listOf(absence("a", "2026-11-03"), absence("b", "2026-11-04"), absence("c", "2026-11-05"))
    absencesFlow.value = rows
    val sent = mutableSetOf<String>()
    coEvery { absencesRepository.justifyAbsence(any(), any(), any()) } answers {
      val posted = firstArg<AbsenceRecord>()
      sent += posted.id
      val latest = rows.map { it.copy(justified = it.id == posted.id) }
      absencesFlow.value = latest.map { if (it.id in sent && !it.justified) it.copy(check = AbsenceCheck.UNKNOWN) else it }
      Result.success(latest)
    }
    val vm = buildViewModel()
    vm.requestBatchJustification()
    vm.justify("Visita")
    advanceUntilIdle()
    assertEquals("1 giustificata · 2 da ricontrollare", vm.state.value.lastMessage)
    assertFalse(vm.state.value.justificationSent)
    assertEquals(setOf("b", "c"), vm.state.value.justification?.ids)
    vm.justify()
    coVerify(exactly = 3) { absencesRepository.justifyAbsence(any(), any(), any()) }
  }

  @Test
  fun justifyAll_keepsOnlyTheFailedOnesInTheSheet() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-03")
    val b = absence("b", "2026-11-04")
    val c = absence("c", "2026-11-05")
    absencesFlow.value = listOf(a, b, c)
    coEvery { absencesRepository.justifyAbsence(any(), any(), any()) } answers {
      val posted = firstArg<AbsenceRecord>()
      absencesFlow.value = absencesFlow.value.map { if (it.id == posted.id) posted.copy(justified = true) else it }
      Result.success(absencesFlow.value)
    }
    coEvery { absencesRepository.justifyAbsence(b, any(), any()) } returns Result.failure(Exception("Errore server"))
    val vm = buildViewModel()

    vm.requestBatchJustification()
    vm.justify("Trasporti")
    advanceUntilIdle()

    val state = vm.state.value
    assertEquals("2 giustificate · 1 non riuscita: Errore server", state.lastMessage)
    assertFalse(state.justificationSent)
    assertEquals(listOf("b"), state.justification?.absences?.map { it.id })
    assertEquals("b", state.justificationErrorAbsenceId)
    coVerify(exactly = 3) { absencesRepository.justifyAbsence(any(), "Trasporti", any()) }
  }

  @Test
  fun aPauseStopsTheBatchAndLeavesTheOthersUntouched() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-17")
    val b = absence("b", "2026-11-16")
    val c = absence("c", "2026-11-15")
    absencesFlow.value = listOf(a, b, c)
    val vm = buildViewModel()
    coEvery { absencesRepository.justifyAbsence(any(), any(), any()) } returns
      Result.failure(JustificationPausedException("Attendi")) andThen
      Result.failure(SubmissionUncertain(UnknownJustification))
    vm.requestBatchJustification()
    vm.justify("Visita")
    advanceUntilIdle()
    coVerify(exactly = 1) { absencesRepository.justifyAbsence(any(), any(), any()) }
    assertEquals(setOf("a", "b", "c"), vm.state.value.justification?.ids)
    assertEquals("Attendi", vm.state.value.lastMessage)
    assertFalse(vm.state.value.justificationSent)
    // Dopo la pausa l'invio parte, ma questa volta si ferma la rilettura.
    vm.justify()
    advanceUntilIdle()
    coVerify(exactly = 2) { absencesRepository.justifyAbsence(a, "Visita", any()) }
    coVerify(exactly = 2) { absencesRepository.justifyAbsence(any(), any(), any()) }
    assertEquals(setOf("a", "b", "c"), vm.state.value.justification?.ids)
    assertEquals("Visita", vm.state.value.justification?.reason)
    assertEquals(UnknownJustification, vm.state.value.lastMessage)
    assertFalse(vm.state.value.justificationSent)
  }

  @Test
  fun theFirstReadBackCanAlreadyExcludeTheSecondAbsence() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-04")
    val b = absence("b", "2026-11-03")
    absencesFlow.value = listOf(a, b)
    val updated = listOf(a.copy(justified = true), b.copy(justified = true))
    coEvery { absencesRepository.justifyAbsence(a, any(), any()) } coAnswers {
      absencesFlow.value = updated
      Result.success(updated)
    }
    coEvery { absencesRepository.justifyAbsence(b, any(), any()) } returns Result.success(updated)
    val vm = buildViewModel()
    vm.requestBatchJustification()
    vm.updateReason("Visita")
    vm.justify()
    advanceUntilIdle()
    coVerify(exactly = 1) { absencesRepository.justifyAbsence(a, "Visita", any()) }
    coVerify(exactly = 0) { absencesRepository.justifyAbsence(b, any(), any()) }
  }

  @Test
  fun aPartialReadingCannotSendTheMissingSecondAbsence() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-04")
    val b = absence("b", "2026-11-03")
    absencesFlow.value = listOf(a, b)
    coEvery { absencesRepository.justifyAbsence(a, any(), any()) } returns Result.success(listOf(a.copy(justified = true)))
    coEvery { absencesRepository.justifyAbsence(b, any(), any()) } returns Result.success(listOf(b.copy(justified = true)))
    val vm = buildViewModel()
    vm.requestBatchJustification()
    vm.justify("Visita")
    advanceUntilIdle()
    assertFalse(vm.state.value.justificationSent)
    coVerify(exactly = 0) { absencesRepository.justifyAbsence(b, any(), any()) }
  }

  @Test
  fun aChangedAddressInTheReadingStopsTheGroup() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-04")
    val b = absence("b", "2026-11-03").copy(justifyUrl = "/vecchio")
    absencesFlow.value = listOf(a, b)
    coEvery { absencesRepository.justifyAbsence(a, any(), any()) } returns
      Result.success(listOf(a.copy(justified = true), b.copy(justifyUrl = "/nuovo")))
    val vm = buildViewModel()
    vm.requestBatchJustification()
    vm.justify("Visita")
    advanceUntilIdle()
    assertFalse(vm.state.value.justificationSent)
    coVerify(exactly = 0) { absencesRepository.justifyAbsence(b, any(), any()) }
  }

  @Test
  fun aGroupStopsAtAnAlreadyJustifiedRowBeforeContinuingWithC() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-04")
    val b = absence("b", "2026-11-03")
    val c = absence("c", "2026-11-02")
    absencesFlow.value = listOf(a, b, c)
    coEvery { absencesRepository.justifyAbsence(a, any(), any()) } returns
      Result.success(listOf(a.copy(justified = true), b.copy(justified = true), c))
    val vm = buildViewModel()
    vm.requestBatchJustification()
    vm.justify("Visita")
    advanceUntilIdle()
    assertEquals(setOf("c"), vm.state.value.justification?.ids)
    assertFalse(vm.state.value.justificationSent)
    coVerify(exactly = 1) { absencesRepository.justifyAbsence(any(), any(), any()) }
  }

  @Test
  fun aPartialSuccessKeepsTheWrittenReasonOnlyForThisSheet() = runTest(testDispatcher) {
    val a = absence("a", "2026-11-04")
    val b = absence("b", "2026-11-03")
    val c = absence("c", "2026-11-05")
    absencesFlow.value = listOf(a, b)
    coEvery { absencesRepository.justifyAbsence(a, any(), any()) } returns Result.success(listOf(a.copy(justified = true), b))
    coEvery { absencesRepository.justifyAbsence(b, any(), any()) } returns Result.failure(Exception("Errore"))
    val vm = buildViewModel()
    vm.requestBatchJustification()
    vm.updateReason("Visita di controllo")
    vm.justify()
    advanceUntilIdle()

    val remaining = checkNotNull(vm.state.value.justification)
    assertEquals(setOf("b"), remaining.ids)
    vm.justify()
    advanceUntilIdle()
    coVerify(exactly = 1) { absencesRepository.justifyAbsence(a, any(), any()) }
    coVerify(exactly = 2) { absencesRepository.justifyAbsence(b, "Visita di controllo", any()) }
    vm.dismissJustification()
    absencesFlow.value = listOf(b, c)
    vm.requestJustification(c)
    advanceUntilIdle()
    assertEquals("", vm.state.value.justification?.reason)
  }

  @Test
  fun justifyAll_isNotOfferedForASingleAbsence() = runTest(testDispatcher) {
    absencesFlow.value = listOf(absence("a", "2026-11-03"), absence("b", "2026-11-04", justified = true))
    val vm = buildViewModel()

    assertTrue(vm.state.value.batchJustifiable.isEmpty())
    vm.requestBatchJustification()
    advanceUntilIdle()
    assertNull(vm.state.value.justification)
  }

  // ─── Refresh ─────────────────────────────────────────────────────────────

  @Test
  fun refresh_callsRepositoryRefresh() = runTest(testDispatcher) {
    val vm = buildViewModel()
    vm.refresh()
    advanceUntilIdle()

    coVerify { absencesRepository.refreshAbsences(force = true) }
    assertFalse(vm.state.value.isRefreshing)
  }

  @Test
  fun refreshFailure_isShownAsAnInlineNotice() = runTest(testDispatcher) {
    coEvery { absencesRepository.refreshAbsences(any()) } returns Result.failure(Exception("Offline"))
    val vm = buildViewModel()

    assertEquals("Offline", vm.state.value.lastMessage)
    assertFalse(vm.state.value.justificationSent)
    assertNull(vm.state.value.justificationErrorAbsenceId)
  }
}
