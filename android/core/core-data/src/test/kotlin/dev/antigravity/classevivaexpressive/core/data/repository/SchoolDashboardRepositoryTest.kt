package dev.antigravity.classevivaexpressive.core.data.repository

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import dev.antigravity.classevivaexpressive.core.data.external.ExternalDashboardInvalidator
import dev.antigravity.classevivaexpressive.core.data.notifications.AgendaChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.NotificationScope
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncNotificationDispatcher
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncSnapshotPayloads
import dev.antigravity.classevivaexpressive.core.data.notifications.markSchoolNotificationSessionActive
import dev.antigravity.classevivaexpressive.core.data.notifications.postSchoolMessages
import dev.antigravity.classevivaexpressive.core.data.notifications.readNotificationRuntimeState
import dev.antigravity.classevivaexpressive.core.data.notifications.tryEnsureSchoolNotifications
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.data.sync.fullRefreshFreshnessCacheKey
import dev.antigravity.classevivaexpressive.core.data.sync.syncStatusCacheKey
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncRecorder
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.data.testTimetableStore
import dev.antigravity.classevivaexpressive.core.database.database.*
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationChannelStatus
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationRuntimeState
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDay
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.RegistroFeature
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.domain.model.newSlotFingerprint
import dev.antigravity.classevivaexpressive.core.domain.model.overrideFingerprint
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import dev.antigravity.fluidengine.foundation.notify.FluidReminderInfo
import dev.antigravity.fluidengine.notify.FluidNotify
import dev.antigravity.fluidengine.notify.FluidNotifyMessage
import dev.antigravity.fluidengine.notify.FluidReminderTime
import dev.antigravity.fluidengine.notify.FluidReminders
import io.mockk.Called
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Uses the real repository/DAO mapping boundary; presentation must not truncate source data. */
class SchoolDashboardRepositoryTest {
  @get:Rule val folder = TemporaryFolder()
  private val store = testSessionStore()
  private val currentYear = SchoolYearRef(2026, 2027)
  private val schoolYears = mockk<SchoolYearStore>()
  private val cache = mockk<SnapshotCacheDao>()
  private val grades = mockk<GradeDao>()
  private val agenda = mockk<AgendaDao>()
  private val absences = mockk<AbsenceDao>()
  private val communications = mockk<CommunicationDao>()
  private val documents = mockk<DocumentDao>()
  private val history = mockk<ChangeHistoryDao>()
  private val seen = mockk<SeenGradeDao>()
  private val customEvents = mockk<CustomEventDao>()
  private val overrides = mockk<AgendaCategoryOverrideDao>()
  private val completions = mockk<HomeworkCompletionDao>()
  private val widget = mockk<ExternalDashboardInvalidator>(relaxed = true)
  private val sync = mockk<SchoolSyncCoordinator>()
  private val templates = mockk<TimetableTemplateStore>()
  private val timetable = mockk<PredictiveTimetableUseCase>()

  init {
    every { schoolYears.observeSelectedSchoolYear() } returns flowOf(currentYear)
    every { schoolYears.lastSelectedSchoolYear } returns currentYear
    every { cache.observeByKey(any()) } returns flowOf(null)
    every { grades.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { agenda.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { absences.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { communications.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { documents.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { history.observeByYearAndKind(any(), any(), any()) } returns flowOf(emptyList())
    every { seen.observeByStudent(any()) } returns flowOf(emptyList())
    every { customEvents.observeAll() } returns flowOf(emptyList())
    every { overrides.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { completions.observeForScope(any(), any()) } returns flowOf(emptyList())
    every { sync.syncStatus } returns MutableStateFlow(SyncStatus())
    every { templates.observeTemplate(any()) } returns flowOf(TimetableTemplate())
    every { timetable.generateTimetableTemplate(any()) } returns TimetableTemplate()
    every { timetable.getScheduleForDate(any(), any(), any()) } returns emptyList()
  }

  private fun repository(
    reminderRefresher: SchoolReminderRefresher = SchoolReminderRefresher.NoOp,
    timetableUseCase: PredictiveTimetableUseCase = timetable,
    timetableStore: TimetableTemplateStore = templates,
    recorder: UserLocalSyncRecorder = UserLocalSyncRecorder.NoOp,
  ) = SchoolDataRepository(
    json = Json, snapshotCacheDao = cache, syncMetadataDao = mockk(), customEventDao = customEvents,
    studentScoreDao = mockk(), downloadRecordDao = mockk(), seenGradeDao = seen, subjectGoalDao = mockk(),
    changeHistoryDao = history, gradeDao = grades, agendaDao = agenda, agendaCategoryOverrideDao = overrides, homeworkCompletionDao = completions,
    absenceDao = absences, communicationDao = communications, attachmentCacheDao = mockk(), materialDao = mockk(),
    documentDao = documents, syncCoordinator = sync, downloadManager = mockk(), sessionStore = store,
    schoolYearStore = schoolYears, timetableTemplateStore = timetableStore, userLocalSync = recorder, capabilityResolver = mockk(),
    predictiveTimetableUseCase = timetableUseCase, externalDashboardInvalidators = setOf(widget), context = mockk(),
    reminderRefresher = reminderRefresher,
  )

  @Test
  fun unreadableHomeworkDoesNotCertifyAnEmptyWidget() = runTest {
    val key = yearScopedCacheKey("student-1", HomeworkSection, currentYear)
    every { cache.observeByKey(key) } returns flowOf(SnapshotCacheEntity(key, "[", 123L))
    val snapshot = repository().observeDashboard().first()
    assertTrue(RegistroFeature.HOMEWORKS !in snapshot.cachedFeatures)
  }

  @Test
  fun aPartialOrUndecodableCopyCannotConfirmAnEmptySection() = runTest {
    val sections = listOf(AgendaSection, HomeworkSection, GradesSection, CommunicationsSection)
    val copies = mutableMapOf<String, String>()
    every { cache.observeByKey(any()) } answers {
      val key = firstArg<String>()
      flowOf(copies[key]?.let { SnapshotCacheEntity(key, it, 10L) })
    }
    val repo = repository()
    for (section in sections) copies[yearScopedCacheKey("student-1", section, currentYear)] = "[{}]"
    assertTrue(repo.observeDashboard().first().cachedFeatures.isEmpty())
    for (section in sections) copies[yearScopedCacheKey("student-1", section, currentYear)] = "[]"
    val all = setOf(RegistroFeature.AGENDA, RegistroFeature.HOMEWORKS, RegistroFeature.GRADES, RegistroFeature.NOTICEBOARD)
    assertEquals(all, repo.observeDashboard().first().cachedFeatures)
    copies[fullRefreshFreshnessCacheKey("student-1", HomeworkSection, currentYear)] = "partial"
    copies[fullRefreshFreshnessCacheKey("student-1", AgendaSection, currentYear)] = "unknown"
    assertEquals(setOf(RegistroFeature.GRADES, RegistroFeature.NOTICEBOARD), repo.observeDashboard().first().cachedFeatures)
  }

  @Test
  fun onlyCopiesForThisYearCountEvenWithoutTheGlobalMarker() = runTest {
    val other = yearScopedCacheKey("student-1", AgendaSection, SchoolYearRef.previousOf(currentYear))
    val profile = "student-1::$ProfileSection"
    val saved = mutableSetOf(other, profile)
    every { cache.observeByKey(any()) } answers {
      val key = firstArg<String>()
      flowOf(if (key in saved) SnapshotCacheEntity(key, if (key == profile) "{}" else "[]", 123L) else null)
    }
    val repo = repository()
    assertTrue(repo.observeDashboard().first().cachedFeatures.isEmpty())
    saved += yearScopedCacheKey("student-1", AgendaSection, currentYear)
    assertEquals(setOf(RegistroFeature.AGENDA), repo.observeDashboard().first().cachedFeatures)
  }

  @Test
  fun personalEventWritesRedrawTheWidgetWithoutObserversOrSync() = runTest {
    val event = CustomEvent("custom-1", "Allenamento", "", "", "2026-10-12")
    coEvery { customEvents.getById(event.id) } returns null
    coEvery { customEvents.upsert(any()) } returns Unit
    coEvery { customEvents.deleteById(event.id) } returns Unit
    val repo = repository()

    repo.addCustomEvent(event)
    repo.updateCustomEvent(event.copy(title = "Partita"))
    repo.removeCustomEvent(event.id)

    coVerifyOrder {
      customEvents.upsert(any())
      widget.invalidateDashboard()
      customEvents.upsert(any())
      widget.invalidateDashboard()
      customEvents.deleteById(event.id)
      widget.invalidateDashboard()
    }
    coVerify(exactly = 3) { widget.invalidateDashboard() }
    verify { sync wasNot Called }
  }

  @Test
  fun aCategoryPickerCannotChangeTheReplacementRowOrAnotherSchoolScope() = runTest {
    val exam = agendaItem("A", AgendaCategory.ASSESSMENT, LocalDate.now().plusDays(2))
    val rows = MutableStateFlow(listOf(exam))
    val selected = MutableStateFlow(currentYear)
    every { schoolYears.observeSelectedSchoolYear() } returns selected
    coEvery { schoolYears.selectedSchoolYear() } answers { selected.value }
    every { schoolYears.lastSelectedSchoolYear } answers { selected.value }
    every { agenda.observeByYear(any(), any()) } returns rows
    coEvery { overrides.upsert(any()) } returns Unit
    val repo = repository()
    val edit = checkNotNull(repo.beginCategoryEdit(repo.observeAgenda().first().single()))
    suspend fun save() {
      assertTrue(!repo.setCategoryOverride(edit, AgendaCategory.EVENT))
    }
    rows.value = listOf(exam.copy(subject = "Fisica"))
    save()
    rows.value = listOf(exam.copy(title = "Altra verifica"))
    save()
    rows.value = emptyList()
    save()
    rows.value = listOf(exam)
    selected.value = SchoolYearRef.previousOf(currentYear)
    save()
    selected.value = currentYear
    store.clear()
    store.writeSession(UserSession("token-2", "student-2", "student-2", StudentProfile(id = "student-2")))
    save()
    coVerify(exactly = 0) { overrides.upsert(any()) }
    coVerify(exactly = 0) { widget.invalidateDashboard() }
  }

  @Test
  fun aCategoryPickerCannotWriteAfterTheHomeworkCopyBecomesUnreadable() = runTest {
    val key = yearScopedCacheKey("student-1", HomeworkSection, currentYear)
    val task = Homework("42", "Fisica", "Dinamica", "2026-10-10")
    val saved = SnapshotCacheEntity(key, Json.encodeToString(listOf(task)), 1L)
    val copy = MutableStateFlow(saved)
    every { cache.observeByKey(key) } returns copy
    coEvery { schoolYears.selectedSchoolYear() } returns currentYear
    coEvery { overrides.upsert(any()) } returns Unit
    val repo = repository()
    val edit = checkNotNull(repo.beginCategoryEdit(repo.observeAgenda().first().single()))
    copy.value = saved.copy(payload = "[")
    assertTrue(!repo.setCategoryOverride(edit, AgendaCategory.EVENT))
    coVerify(exactly = 0) { overrides.upsert(any()) }
  }

  private fun SchoolDataRepository.openExam() = agendaItem("a1", AgendaCategory.ASSESSMENT, LocalDate.now()).let { row ->
    every { agenda.observeByYear(any(), any()) } returns flowOf(listOf(row))
    checkNotNull(beginCategoryEdit(row.toAgendaItem()))
  }

  @Test
  fun correctingACategoryReplansBeforeTheWidgetAndReleasesTheAccount() = runBlocking {
    coEvery { schoolYears.selectedSchoolYear() } returns currentYear
    val order = mutableListOf<String>()
    coEvery { overrides.upsert(any()) } answers { order += "salvato" }
    val repo = repository(reminderRefresher = object : SchoolReminderRefresher {
      override suspend fun refreshFromCache() { order += "promemoria" }
    })
    val gate = store.accountGuard
    coEvery { widget.invalidateDashboard() } coAnswers {
      order += "widget"
      gate.withCurrentAccount(gate.capture(), requireReady = false) { order += "libero" }
      error("Glance non disponibile")
    }

    val edit = repo.openExam()
    val finished = kotlinx.coroutines.withTimeoutOrNull(5_000) {
      repo.setCategoryOverride(edit, AgendaCategory.EVENT)
    }
    assertEquals(listOf("salvato", "promemoria", "widget", "libero"), order)
    assertEquals(true, finished)
  }

  @Test
  fun leavingAfterTheCategoryWriteStillReplansAndRequestsTheWidget() = runTest {
    coEvery { schoolYears.selectedSchoolYear() } returns currentYear
    coEvery { overrides.upsert(any()) } returns Unit
    val saved = CompletableDeferred<Unit>()
    val recorder = object : UserLocalSyncRecorder by UserLocalSyncRecorder.NoOp {
      override suspend fun onAgendaCategoryOverrideSaved(
        studentId: String, schoolYearId: String, agendaItemId: String, category: AgendaCategory,
      ) {
        saved.complete(Unit)
        awaitCancellation()
      }
    }
    val refresher = mockk<SchoolReminderRefresher>(relaxed = true)
    val repo = repository(reminderRefresher = refresher, recorder = recorder)
    val save = launch { repo.setCategoryOverride(repo.openExam(), AgendaCategory.EVENT) }
    saved.await()
    save.cancel()
    save.join()
    coVerifyOrder {
      overrides.upsert(any())
      refresher.refreshFromCache()
      widget.invalidateDashboard()
    }
  }

  @Test
  fun categoryAndTimetableEditsRedrawTheWidgetLocally() = runTest {
    coEvery { schoolYears.selectedSchoolYear() } returns currentYear
    coEvery { overrides.upsert(any()) } returns Unit
    coEvery { templates.writeOverride(any(), any(), any()) } returns Unit
    coEvery { templates.deleteOverride(any(), any()) } returns Unit
    val repo = repository()
    val key = "${currentYear.id}/3:08:00"

    repo.setCategoryOverride(repo.openExam(), AgendaCategory.EVENT)
    repo.saveSlotOverride(key, slot("08:00", "Storia"))
    repo.deleteSlotOverride(key)

    coVerifyOrder {
      overrides.upsert(any())
      widget.invalidateDashboard()
      templates.writeOverride(currentYear.id, "3:08:00", any())
      widget.invalidateDashboard()
      templates.deleteOverride(currentYear.id, "3:08:00")
      widget.invalidateDashboard()
    }
    coVerify(exactly = 3) { widget.invalidateDashboard() }
    verify { sync wasNot Called }
  }

  @Test fun oneRefreshReturnsItsOwnLimitEvenIfTheGlobalStatusIsIdle() = runTest {
    val limited = SyncStatus(state = SyncState.PARTIAL, tooManyRequests = true)
    val sections = setOf(GradesSection, PeriodsSection, SubjectsSection, AgendaSection, HomeworkSection,
      LessonsSection, CommunicationsSection, NotesSection, AbsencesSection)
    coEvery { sync.refreshSections(true, sections, true) } returns limited
    assertEquals(limited, repository().refreshWithStatus(null))
    coVerify(exactly = 1) { sync.refreshSections(any(), any(), any()) }
  }

  @Test
  fun readNoticesAppearInTasksOnlyForUnansweredRequests() = runTest {
    val notice = CommunicationEntity(
      id = "file", studentId = "student-1", schoolYearId = currentYear.id, pubId = "101", evtCode = "CF",
      title = "Circolare", contentPreview = "", sender = "Scuola", date = "2026-10-19", read = true,
      attachments = "[]", category = null, needsAck = false, needsReply = false, needsJoin = false,
      needsFile = true, actions = "[]", noticeboardAttachments = "[]", capabilityState = "{}",
      joinReply = "PENDING", signReply = "PENDING",
    )
    every { communications.observeByYear(any(), currentYear.id) } returns flowOf(listOf(
      notice,
      notice.copy(id = "declined", needsJoin = true, joinReply = "NO"),
      notice.copy(id = "open", needsJoin = true, joinReply = "PENDING"),
      // Letta con la 7.17.1, che non salvava la risposta: non si sa, e chiederla di nuovo riaccenderebbe tutto l'anno.
      notice.copy(id = "unknown", needsJoin = true, joinReply = null),
      notice.copy(id = "signature", needsAck = true),
    ))
    val open = repository().observeDashboard().first().openRequestCommunications
    assertEquals(setOf("open", "signature"), open.map { it.id }.toSet())
  }

  /** Il registro non manda l'indirizzo per giustificare dall'app: contavano zero in Home e tutte in «Altro». */
  @Test
  fun homeCountsWhatIsToJustifyEvenIfOnlyOnTheSite() = runTest {
    fun row(id: String, type: String, justified: Boolean, canJustify: Boolean) =
      AbsenceEntity(id, "student-1", currentYear.id, "2026-11-03", type, null, justified, canJustify, null, null, null, null)
    every { absences.observeByYear(any(), any()) } returns flowOf(listOf(
      row("app", "ABSENCE", justified = false, canJustify = true),
      row("sito", "ABSENCE", justified = false, canJustify = false),
      row("ritardo", "LATE", justified = false, canJustify = false),
      row("fatta", "ABSENCE", justified = true, canJustify = false),
    ))
    val repository = repository()

    assertEquals(3, repository.observeDashboard().first().pendingAbsenceJustificationsCount)
    // Quante ne mostra, non giustificate, la pagina che si apre da li'.
    assertEquals(3, repository.observeAbsences().first().count { !it.justified })
  }

  @Test
  fun theLatestDashboardIsReadyForTheNextPage() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf((1..3).map { grade("grade-$it") })
    val repository = repository()
    assertNull("prima del primo calcolo non c'e' niente da mostrare", repository.latestDashboard())
    val snapshot = repository.observeDashboard().first()
    assertEquals(snapshot, repository.latestDashboard())
  }

  @Test
  fun theLatestDashboardIsOnlyOfToday() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf(listOf(grade("grade-1")))
    val repository = repository()
    val clock = "dev.antigravity.classevivaexpressive.core.data.repository.SchoolDateClockKt"
    mockkStatic(clock)
    try {
      every { observeSchoolDate(any(), any()) } returns flowOf(LocalDate.now().minusDays(1))
      repository.observeDashboard().first()
      assertNull("le lezioni di ieri non sono quelle di oggi", repository.latestDashboard())
    } finally {
      unmockkStatic(clock)
    }
  }

  /**
   * Le correzioni sull'orario ricavato dalle lezioni di adesso: a quello salvato, rimasto indietro, manca Storia. La conferma
   * di Greco e' dell'orario provvisorio, e non la nasconde.
   */
  @Test
  fun todayFollowsTheCorrectionsWithoutLosingAnHour() = runTest {
    every { templates.observeTemplate(currentYear.id) } returns flowOf(
      TimetableTemplate(
        slots = listOf(slot("08:00", "Latino"), slot("09:00", "Arte"), slot("11:00", "Fisica")),
        manualOverrides = mapOf(
          "3:08:00" to slot("08:10", "Latino"),
          "3:09:00" to slot("09:10", "Disegno"),
          "3:10:00" to slot("10:00", "Greco").copy(teacher = "Un altro docente", confirmed = true),
        ),
      ),
    )
    val lessonsKey = lessonsOfTheWeeksBefore(lesson(wednesday, "08:00", "Latino"))

    val expected = listOf("08:10" to "Latino", "09:10" to "Disegno", "10:00" to "Greco", "10:00" to "Storia")
    assertEquals(expected, lessonsShownOn(wednesday))
    // Una lettura per le lezioni e una, che c'era gia', per la data dell'ultimo aggiornamento: l'orario non ne aggiunge.
    verify(exactly = 2) { cache.observeByKey(lessonsKey) }

    // Senza lezioni salvate resta l'orario che c'e', intero: non solo le ore corrette.
    every { cache.observeByKey(lessonsKey) } returns flowOf(null)
    assertEquals(listOf("08:10" to "Latino", "09:10" to "Disegno", "10:00" to "Greco", "11:00" to "Fisica"), lessonsShownOn(wednesday))
  }

  @Test
  fun archivedTimetableStaysOnItsPageAndOutOfHomeAndWidget() = runTest {
    val past = SchoolYearRef.previousOf(currentYear)
    every { schoolYears.observeSelectedSchoolYear() } returns flowOf(past)
    every { schoolYears.lastSelectedSchoolYear } returns past
    val before = (1L..4L).map { lesson(LocalDate.of(2025, 12, 15).minusWeeks(it), "08:00", "Storia") }
    val key = yearScopedCacheKey("student-1", LessonsSection, past)
    every { cache.observeByKey(key) } returns flowOf(SnapshotCacheEntity(key, Json.encodeToString(before), 1L))
    val added = slot("09:00", "Greco").copy(dayOfWeek = 1)
    every { templates.observeTemplate(past.id) } returns flowOf(TimetableTemplate(manualOverrides = mapOf("1:09:00" to added)))
    val repo = repository(timetableUseCase = PredictiveTimetableUseCase())
    assertEquals(listOf("Storia", "Greco"), repo.observeTimetableTemplate().first().slots.map { it.subject })

    val monday = LocalDate.of(2026, 12, 14)
    assertTrue(lessonsShownOn(monday).isEmpty())
    // Anche senza le correzioni, l'orario che si impara dallo storico è di un altro anno.
    every { templates.observeTemplate(past.id) } returns flowOf(TimetableTemplate())
    assertTrue(lessonsShownOn(monday).isEmpty())
  }

  @Test
  fun septemberFallbackKeepsDatedRowsWithoutReusingTheAugustWeek() = runTest {
    val past = SchoolYearRef.previousOf(currentYear)
    every { schoolYears.observeSelectedSchoolYear() } returns flowOf(past)
    every { schoolYears.lastSelectedSchoolYear } returns past
    val day = LocalDate.of(2026, 9, 1)
    val key = yearScopedCacheKey("student-1", LessonsSection, past)
    val rows = listOf(lesson(day.minusDays(1), "08:00", "Esame"), lesson(day, "09:00", "Recupero"))
    every { cache.observeByKey(key) } returns flowOf(SnapshotCacheEntity(key, Json.encodeToString(rows), 1L))
    val old = slot("08:00", "Greco").copy(dayOfWeek = 2)
    every { templates.observeTemplate(past.id) } returns flowOf(TimetableTemplate(manualOverrides = mapOf("2:08:00" to old)))
    assertEquals(listOf("08:00" to "Esame"), lessonsShownOn(day.minusDays(1)))
    assertEquals(listOf("09:00" to "Recupero"), lessonsShownOn(day))
  }

  @Test
  fun homeKeepsItsLessonsEvenIfTheSavedTimetableCannotBeRead() = runTest {
    every { templates.observeTemplate(any()) } returns flow { throw java.io.IOException("disco") }
    lessonsOfTheWeeksBefore()

    assertEquals(listOf("08:00" to "Latino", "09:00" to "Arte", "10:00" to "Storia"), lessonsShownOn(wednesday))
  }

  /** L'orario salvato e' di chi e' uscito: fra «Disconnetti» e la pulizia, o se la pulizia non riesce, non deve vedersi. */
  @Test
  fun withoutAccessTheSavedTimetableIsNotShown() = runTest {
    val saved = TimetableTemplate(slots = listOf(slot("08:00", "Latino")), manualOverrides = mapOf("3:09:00" to slot("09:10", "Arte")))
    every { templates.observeTemplate(any()) } returns flowOf(saved)
    assertEquals(listOf("08:00" to "Latino", "09:10" to "Arte"), lessonsShownOn(wednesday))

    store.clear()
    assertEquals(emptyList<Pair<String, String>>(), lessonsShownOn(wednesday))
  }

  @Test
  fun aPredictionWithTheSameSubjectAndTimeDoesNotHideARealLesson() = runTest {
    val closed = LocalDate.of(2026, 12, 25)
    val actual = PredictiveTimetableUseCase.TimetableSlot(
      time = LocalTime.of(8, 0), durationMinutes = 60, subject = "Arte", confidence = 1f, isPredicted = false, isSigned = true,
    )
    every { timetable.getScheduleForDate(any(), any(), any()) } returns listOf(actual, actual.copy(isPredicted = true, isSigned = false))
    val clock = "dev.antigravity.classevivaexpressive.core.data.repository.SchoolDateClockKt"
    mockkStatic(clock)
    try {
      every { observeSchoolDate(any(), any()) } returns flowOf(closed)
      assertTrue(repository().observeDashboard().first().todayLessons.single().isSigned)
    } finally {
      unmockkStatic(clock)
    }
  }

  @Test
  fun aStaleTemplateAloneDoesNotCreateLessonsWithoutEdits() = runTest {
    every { templates.observeTemplate(any()) } returns flowOf(TimetableTemplate(slots = listOf(slot("08:00", "Latino"))))
    assertTrue(lessonsShownOn(wednesday).isEmpty())
  }

  private val wednesday = LocalDate.of(2026, 10, 14)

  private fun lessonsOfTheWeeksBefore(vararg signedToday: Lesson): String {
    val before = (1L..4L).flatMap { week ->
      listOf("08:00" to "Latino", "09:00" to "Arte", "10:00" to "Storia").map { (time, subject) -> lesson(wednesday.minusWeeks(week), time, subject) }
    }
    val key = yearScopedCacheKey("student-1", LessonsSection, currentYear)
    every { cache.observeByKey(key) } returns flowOf(SnapshotCacheEntity(key, Json.encodeToString(before + signedToday), 1L))
    return key
  }

  /** Le ore di oggi che Home e widget mostrano in quel giorno, con le regole vere dell'orario. */
  private suspend fun lessonsShownOn(day: LocalDate): List<Pair<String, String>> {
    val clock = "dev.antigravity.classevivaexpressive.core.data.repository.SchoolDateClockKt"
    mockkStatic(clock)
    try {
      every { observeSchoolDate(any(), any()) } returns flowOf(day)
      return repository(timetableUseCase = PredictiveTimetableUseCase()).observeDashboard().first()
        .todayLessons.map { it.time to it.subject }
    } finally {
      unmockkStatic(clock)
    }
  }

  private fun slot(time: String, subject: String) =
    TemplateSlot(dayOfWeek = 3, time = time, durationMinutes = 60, subject = subject, teacher = "Docente", sampleCount = 4)

  private fun lesson(date: LocalDate, time: String, subject: String) =
    Lesson(id = "$date-$time", subject = subject, date = date.toString(), time = time, durationMinutes = 60, teacher = "Docente")

  @Test
  fun archivedTimetableActionsLeaveTheCurrentYearIntact() = runBlocking<Unit> {
    val past = SchoolYearRef.previousOf(currentYear)
    every { schoolYears.currentSchoolYearRef() } returns currentYear
    every { schoolYears.observeSelectedSchoolYear() } returns flowOf(past)
    val file = testTimetableStore(folder.newFolder())
    val recorder = mockk<UserLocalSyncRecorder>(relaxed = true)
    val repo = repository(timetableStore = file, recorder = recorder)
    val key = "3:08:00"
    val current = TimetableTemplate(slots = listOf(slot("08:00", "Arte")), manualOverrides = mapOf(key to slot("08:00", "Disegno")))
    val moved = slot("09:00", "Storia")
    val old = TimetableTemplate(slots = listOf(slot("08:00", "Storia")), manualOverrides = mapOf(key to moved))
    file.writeAllTemplates(mapOf(currentYear.id to current, past.id to old))
    val lessonsKey = yearScopedCacheKey("student-1", LessonsSection, past)
    val lessons = listOf(lesson(LocalDate.of(2025, 10, 15), "08:00", "Storia"))
    every { cache.observeByKey(lessonsKey) } returns flowOf(SnapshotCacheEntity(lessonsKey, Json.encodeToString(lessons), 1L))
    every { timetable.generateTimetableTemplate(match { it.singleOrNull()?.subject == "Storia" }) } returns old.copy(
      sampledWeeks = 1, manualOverrides = emptyMap(),
    )

    val shown = repo.observeTimetableTemplate().first()
    val edited = moved.copy(room = "A1")
    repo.saveSlotOverride(shown.overrideFingerprint(shown.slots.single()), edited)
    assertEquals(mapOf(key to edited), file.observeTemplate(past.id).first().manualOverrides)
    assertEquals(current, file.observeTemplate(currentYear.id).first())
    coVerify { recorder.onTimetableOverrideSaved("student-1", past.id, key, edited) }

    val computed = repo.regenerateTimetableTemplate(past).getOrThrow()
    assertEquals(listOf(edited), computed.slots)
    assertEquals(1, file.observeTemplate(past.id).first().sampledWeeks)
    assertEquals(current, file.observeTemplate(currentYear.id).first())

    repo.deleteSlotOverride(repo.observeTimetableTemplate().first().overrideFingerprint(edited))
    assertTrue(file.observeTemplate(past.id).first().manualOverrides.isEmpty())
    assertEquals(current, file.observeTemplate(currentYear.id).first())
    coVerify { recorder.onTimetableOverrideDeleted("student-1", past.id, key) }
  }

  @Test
  fun automaticRecalculationNeverUsesAnOpenArchive() = runBlocking<Unit> {
    val past = SchoolYearRef.previousOf(currentYear)
    every { schoolYears.currentSchoolYearRef() } returns currentYear
    every { schoolYears.observeSelectedSchoolYear() } returns flowOf(past)
    val file = testTimetableStore(folder.newFolder())
    val before = mapOf(
      currentYear.id to TimetableTemplate(slots = listOf(slot("08:00", "Arte"))),
      past.id to TimetableTemplate(slots = listOf(slot("08:00", "Storia"))),
    )
    file.writeAllTemplates(before)

    val result = repository(timetableStore = file).regenerateTimetableTemplate()
    assertTrue(result.exceptionOrNull() is IllegalStateException)
    verify(exactly = 1) { cache.observeByKey(yearScopedCacheKey("student-1", LessonsSection, currentYear)) }
    verify(exactly = 0) { cache.observeByKey(yearScopedCacheKey("student-1", LessonsSection, past)) }

    assertEquals(before, file.readAllTemplates())
  }

  @Test
  fun aSlotFromAnotherYearCannotBeSavedOrReset() = runBlocking<Unit> {
    val past = SchoolYearRef.previousOf(currentYear)
    val selected = MutableStateFlow(past)
    every { schoolYears.currentSchoolYearRef() } returns currentYear
    every { schoolYears.observeSelectedSchoolYear() } returns selected
    val file = testTimetableStore(folder.newFolder())
    val repo = repository(timetableStore = file)
    val slot = slot("08:00", "Storia")
    file.writeOverride(past.id, "3:08:00", slot)
    file.writeOverride(currentYear.id, "3:08:00", slot.copy(subject = "Arte"))
    val before = file.readAllTemplates()
    val shown = repo.observeTimetableTemplate().first()
    val existing = shown.overrideFingerprint(slot)
    val added = slot.copy(time = "10:00")
    val newKey = shown.newSlotFingerprint(added)

    selected.value = currentYear
    assertTrue(runCatching { repo.saveSlotOverride(existing, slot.copy(room = "A1")) }.isFailure)
    assertTrue(runCatching { repo.saveSlotOverride(newKey, added) }.isFailure)
    assertTrue(runCatching { repo.deleteSlotOverride(existing) }.isFailure)
    assertEquals(before, file.readAllTemplates())
  }

  @Test
  fun aChangeOfYearDuringRecalculationDiscardsTheResult() = runBlocking<Unit> {
    val selected = MutableStateFlow(SchoolYearRef.previousOf(currentYear))
    every { schoolYears.currentSchoolYearRef() } returns currentYear
    every { schoolYears.observeSelectedSchoolYear() } returns selected
    val file = testTimetableStore(folder.newFolder())
    every { timetable.generateTimetableTemplate(any()) } answers {
      selected.value = currentYear
      TimetableTemplate(slots = listOf(slot("08:00", "Storia")))
    }

    assertTrue(repository(timetableStore = file).regenerateTimetableTemplate(selected.value).isFailure)
    assertTrue(file.readAllTemplates().isEmpty())
  }

  /** Le voci di «Altro» e la sezione da cui ognuna prende il numero: [MoreHubSources] in `app`. */
  @Test
  fun refreshingAltroAsksForEverySectionItShows() = runTest {
    val asked = mutableListOf<Set<String>>()
    coEvery { sync.refreshSections(any(), any(), any()) } answers {
      asked += secondArg<Set<String>>()
      SyncStatus()
    }
    val repository = repository()

    assertTrue(repository.refreshMoreHub(force = true).isSuccess)
    val shown = setOf(
      AbsencesSection, HomeworkSection, AgendaSection, LessonsSection, NotesSection, MaterialsSection, DocumentsSection, GradesSection,
    )
    assertEquals("una richiesta sola, cosi' «completata» vale per tutte", 1, asked.size)
    assertEquals("mancano", emptySet<String>(), shown - asked.single())
    coVerify { sync.refreshSections(force = true, sections = any(), refreshProfile = true) }

    // Home resta leggera com'era: la chiedono anche i widget, piu' volte al giorno.
    assertTrue(repository.refreshDashboard(force = true).isSuccess)
    assertEquals(setOf(AbsencesSection, MaterialsSection, DocumentsSection), asked[0] - asked[1])
  }

  /** Voti, Agenda e Bacheca prendono solo lo stato: deve essere quello che scriverebbe la Home, passo per passo. */
  @Test
  fun theSyncStatusAloneIsTheOneShownByHome() = runTest {
    val runtime = MutableStateFlow(SyncStatus())
    val selected = MutableStateFlow(currentYear)
    val nextYear = SchoolYearRef(2027, 2028)
    every { sync.syncStatus } returns runtime
    every { schoolYears.observeSelectedSchoolYear() } returns selected
    every { schoolYears.lastSelectedSchoolYear } answers { selected.value }
    // Anna e' stata sincronizzata per intero, poi solo nei voti; Bruno una volta, l'anno dopo.
    val saved = MutableStateFlow(mapOf(
      syncStatusCacheKey("student-1") to SnapshotCacheEntity(syncStatusCacheKey("student-1"), "1000", 1L),
      yearScopedCacheKey("student-1", GradesSection, currentYear).let { it to SnapshotCacheEntity(it, "[]", 2_000L) },
      yearScopedCacheKey("student-2", GradesSection, nextYear).let { it to SnapshotCacheEntity(it, "[]", 500L) },
    ))
    every { cache.observeByKey(any()) } answers { firstArg<String>().let { key -> saved.map { it[key] } } }
    val repository = repository()

    suspend fun bothSay(step: String, expected: SyncStatus) {
      assertEquals(step, expected, repository.observeSyncStatus().first())
      assertEquals("$step, sulla Home", expected, repository.observeDashboard().first().syncStatus)
    }

    bothSay("il piu' recente fra le sezioni", SyncStatus(lastSuccessfulSyncEpochMillis = 2_000L))

    val running = SyncStatus(state = SyncState.SYNCING, message = "Sincronizzazione in corso", lastSuccessfulSyncEpochMillis = 1_500L)
    runtime.value = running
    bothSay("mentre sincronizza", running.copy(lastSuccessfulSyncEpochMillis = 2_000L))
    runtime.value = SyncStatus()

    val access = checkNotNull(store.readAuthSnapshot())
    store.writeAuthSnapshot(access.copy(authenticationState = access.authenticationState.copy(rest = RestAuthenticationState.REAUTHENTICATION_REQUIRED)))
    bothSay(
      "da rientrare",
      SyncStatus(SyncState.ERROR, 2_000L, "Accedi di nuovo per aggiornare. I dati salvati restano disponibili."),
    )

    store.clear()
    bothSay("uscito dall'account", SyncStatus())

    store.writeSession(UserSession("token-2", "student-2", "student-2", StudentProfile(id = "student-2")))
    bothSay("un altro studente non eredita l'ora di prima", SyncStatus())
    selected.value = nextYear
    bothSay("un altro anno", SyncStatus(lastSuccessfulSyncEpochMillis = 500L))
  }

  /** A pagina aperta: chi esce e chi entra non passano mai dall'ora di un altro. */
  @Test
  fun theOpenSyncStatusFollowsTheAccountWithoutMixingStudents() = runTest {
    every { cache.observeByKey(any()) } answers {
      val key = firstArg<String>()
      val at = mapOf(syncStatusCacheKey("student-1") to 1_000L, syncStatusCacheKey("student-2") to 2_000L)[key]
      flowOf(at?.let { SnapshotCacheEntity(key, it.toString(), it) })
    }
    val repository = repository()
    val shown = Channel<Long?>(Channel.UNLIMITED)
    val page = launch { repository.observeSyncStatus().collect { shown.send(it.lastSuccessfulSyncEpochMillis) } }

    assertEquals(1_000L, shown.receive())
    store.clear()
    assertNull(shown.receive())
    store.writeSession(UserSession("token-2", "student-2", "student-2", StudentProfile(id = "student-2")))
    assertEquals(2_000L, shown.receive())
    page.cancel()
  }

  /** Il motivo per cui esiste: nessun voto, impegno, assenza o circolare letto per un segno nella barra. */
  @Test
  fun theSyncStatusAloneReadsNothingElseOfHome() = runTest {
    val read = mutableListOf<String>()
    every { cache.observeByKey(any()) } answers { read += firstArg<String>(); flowOf(null) }

    assertEquals(SyncStatus(), repository().observeSyncStatus().first())

    verify(exactly = 0) {
      grades.observeByYear(any(), any())
      agenda.observeByYear(any(), any())
      absences.observeByYear(any(), any())
      communications.observeByYear(any(), any())
      documents.observeByYear(any(), any())
      history.observeByYearAndKind(any(), any(), any())
      seen.observeByStudent(any())
      customEvents.observeAll()
      overrides.observeByYear(any(), any())
      completions.observeForScope(any(), any())
    }
    verify { timetable wasNot Called }
    assertEquals("ogni riga dello stato una volta sola", read.distinct(), read)
  }

  @Test
  fun theLatestDashboardNeverCrossesAccounts() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf(listOf(grade("grade-1")))
    val repository = repository()
    repository.observeDashboard().first()

    store.clear()
    assertNull("uscito dall'account", repository.latestDashboard())

    store.writeSession(UserSession("token-2", "student-2", "student-2", StudentProfile(id = "student-2")))
    assertNull("un altro studente", repository.latestDashboard())
  }

  @Test
  fun theLatestDashboardIsForgottenWhenTheSchoolYearChanges() = runTest {
    val selected = MutableStateFlow(currentYear)
    val previousYearRead = CompletableDeferred<Unit>()
    every { schoolYears.observeSelectedSchoolYear() } returns selected
    every { schoolYears.lastSelectedSchoolYear } answers { selected.value }
    every { grades.observeByYear(any(), currentYear.id) } returns flowOf(listOf(grade("grade-1")))
    // I voti dell'anno nuovo non arrivano ancora: quello che si vede non deve essere il quadro dell'anno prima.
    every { grades.observeByYear(any(), SchoolYearRef(2025, 2026).id) } returns flow {
      previousYearRead.complete(Unit)
      awaitCancellation()
    }
    val repository = repository()
    val collecting = launch { repository.observeDashboard().collect {} }
    repository.observeDashboard().first()
    assertNotNull(repository.latestDashboard())

    selected.value = SchoolYearRef(2025, 2026)
    previousYearRead.await()
    assertNull(repository.latestDashboard())
    collecting.cancel()
  }

  @Test
  fun aSnapshotOfThePreviousYearIsNotShownEvenIfNobodyWasWatching() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf(listOf(grade("grade-1")))
    val repository = repository()
    repository.observeDashboard().first()
    assertNotNull(repository.latestDashboard())

    every { schoolYears.lastSelectedSchoolYear } returns SchoolYearRef(2025, 2026)
    assertNull(repository.latestDashboard())
  }

  @Test
  fun aSnapshotFinishedAfterTheAccountChangedIsNotKept() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf(listOf(grade("grade-1")))
    val student = checkNotNull(store.session.value)
    val repository = repository()
    // L'altro account entra mentre il quadro del primo si sta ancora calcolando.
    every { timetable.getScheduleForDate(any(), any(), any()) } answers {
      runBlocking { store.writeSession(UserSession("token-2", "student-2", "student-2", StudentProfile(id = "student-2"))) }
      emptyList()
    }
    repository.observeDashboard().first()
    store.writeSession(student)
    assertNull(repository.latestDashboard())
  }

  @Test
  fun aSnapshotFinishedAfterTheYearChangedIsNotKept() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf(listOf(grade("grade-1")))
    var selected = currentYear
    every { schoolYears.lastSelectedSchoolYear } answers { selected }
    val repository = repository()
    every { timetable.getScheduleForDate(any(), any(), any()) } answers {
      selected = SchoolYearRef(2025, 2026)
      emptyList()
    }
    repository.observeDashboard().first()
    selected = currentYear
    assertNull(repository.latestDashboard())
  }

  @Test
  fun snapshotKeepsEveryUnseenGradeForHomeAndWidgetCounters() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf((1..11).map { grade("grade-$it") })
    val snapshot = repository().observeDashboard().first()
    assertEquals(11, snapshot.unseenGrades.size)
    assertEquals("11", snapshot.stats.single { it.id == "grades" }.value)
    assertEquals(6, snapshot.recentGrades.size)
  }

  @Test
  fun decimalsSavedByAnOlderVersionAreShownWithTheComma() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf(listOf(grade("g1").copy(valueLabel = "7.75", numericValue = 7.75)))
    every { history.observeByYearAndKind(any(), any(), any()) } returns flowOf(listOf(
      ChangeHistoryEntity(
        id = "h1", studentId = "student-1", schoolYearId = currentYear.id, itemKind = "grade", itemId = "g1", recordedAtEpochMillis = 5L,
        payload = """{"recordedAtEpochMillis":5,"subject":"Matematica","valueLabel":"6.5","numericValue":6.5,"date":"${LocalDate.now()}","type":"Scritto"}""",
      ),
    ))
    val shown = repository().observeGrades().first().single()
    assertEquals("7,75", shown.valueLabel)
    assertEquals(listOf("6,5"), shown.history.map { it.valueLabel })
  }

  @Test
  fun snapshotKeepsLaterCategoriesAfterEightEarlierHomeworkItems() = runTest {
    val today = LocalDate.now()
    val items = (1..8).map { agendaItem("homework-$it", AgendaCategory.HOMEWORK, today) } +
      agendaItem("assessment", AgendaCategory.ASSESSMENT, today.plusDays(1))
    every { agenda.observeByYear(any(), any()) } returns flowOf(items)

    val snapshot = repository().observeDashboard().first()
    assertEquals(9, snapshot.upcomingItems.size)
    assertTrue(snapshot.upcomingItems.any { it.id == "assessment" })
  }

  @Test
  fun closedDaysShowOnlyTheLessonsOfTheRegister() = runTest {
    fun slot(subject: String, hour: Int, predicted: Boolean) = PredictiveTimetableUseCase.TimetableSlot(
      time = LocalTime.of(hour, 0), durationMinutes = 60, subject = subject, confidence = 1f, isPredicted = predicted,
    )
    every { timetable.getScheduleForDate(any(), any(), any()) } returns listOf(slot("Storia", 8, true), slot("Recupero", 9, false))
    val clock = "dev.antigravity.classevivaexpressive.core.data.repository.SchoolDateClockKt"
    mockkStatic(clock)
    try {
      suspend fun on(day: LocalDate) = repository()
        .also { every { observeSchoolDate(any(), any()) } returns flowOf(day) }
        .observeDashboard().first()
      val thursday = on(LocalDate.of(2026, 12, 10))
      assertEquals(listOf("Storia", "Recupero"), thursday.todayLessons.map { it.subject })
      assertEquals(emptySet<String>(), thursday.lessonsToConfirm)

      // 24 dicembre senza date delle vacanze: l'ora prevista resta, da confermare.
      val eve = on(LocalDate.of(2026, 12, 24))
      assertEquals(listOf("Storia", "Recupero"), eve.todayLessons.map { it.subject })
      assertEquals(setOf(eve.todayLessons.first().id), eve.lessonsToConfirm)

      for (closed in listOf(LocalDate.of(2026, 12, 25), LocalDate.of(2027, 1, 10), LocalDate.of(2027, 7, 5))) {
        val snapshot = on(closed)
        assertEquals("$closed", listOf("Recupero"), snapshot.todayLessons.map { it.subject })
        assertEquals("1", snapshot.stats.single { it.id == "lessons" }.value)
        assertEquals(emptySet<String>(), snapshot.lessonsToConfirm)
      }

      // Le vacanze scritte in agenda e la fine dell'ultimo periodo chiudono anche i giorni feriali.
      every { agenda.observeByYear(any(), any()) } returns flowOf(listOf(
        agendaItem("Vacanze di Natale", AgendaCategory.EVENT, LocalDate.of(2026, 12, 23)),
        agendaItem("Rientro", AgendaCategory.EVENT, LocalDate.of(2027, 1, 7)),
      ))
      assertEquals(listOf("Recupero"), on(LocalDate.of(2026, 12, 24)).todayLessons.map { it.subject })
      val periodsKey = yearScopedCacheKey("student-1", PeriodsSection, currentYear)
      val year = Period("p", 1, "", "", true, "2026-09-14", "2027-06-08")
      every { cache.observeByKey(periodsKey) } returns flowOf(SnapshotCacheEntity(periodsKey, Json.encodeToString(listOf(year)), 1L))
      assertEquals(listOf("Recupero"), on(LocalDate.of(2027, 6, 9)).todayLessons.map { it.subject })
      assertEquals(2, on(LocalDate.of(2027, 6, 8)).todayLessons.size)

      // Orario e la settimana dell'Agenda leggono le stesse chiusure della Home, senza rileggere voti, circolari e versioni.
      val fromHome = on(LocalDate.of(2026, 12, 24)).calendar
      clearMocks(grades, communications, history, answers = false)
      val alone = repository().observeSchoolCalendar().first()
      assertEquals(fromHome, alone)
      assertEquals(SchoolDay.Closed, alone.on(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 24)))
      verify(exactly = 0) {
        grades.observeByYear(any(), any())
        communications.observeByYear(any(), any())
        history.observeByYearAndKind(any(), any(), any())
      }

      // I periodi dell'anno prima, salvati sotto quello nuovo a inizio settembre, non nascondono l'orario.
      val lastYear = year.copy(startDate = "2025-09-15", endDate = "2026-06-10")
      every { cache.observeByKey(periodsKey) } returns flowOf(SnapshotCacheEntity(periodsKey, Json.encodeToString(listOf(lastYear)), 1L))
      assertEquals(2, on(LocalDate.of(2026, 9, 14)).todayLessons.size)
    } finally {
      unmockkStatic(clock)
    }
  }

  @Test
  fun homeAverageUsesTheSameWeightedSubjectPolicyAsGrades() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf(listOf(
      grade("math-1").copy(subject = "Matematica", numericValue = 4.0, weight = 100.0),
      grade("math-2").copy(subject = "Matematica", numericValue = 10.0, weight = 50.0),
      grade("history").copy(subject = "Storia", numericValue = 8.0, weight = 1.0),
    ))
    assertEquals(7.0, repository().observeDashboard().first().averageNumeric!!, 0.0001)
  }

  @Test
  fun gradesSavedBlueByAnOlderVersionLeaveHomeAndStatsRightAway() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf(listOf(
      grade("ok").copy(numericValue = 8.0, weight = 100.0, color = "green"),
      grade("blue").copy(numericValue = 4.0, weight = 100.0, color = "blue"),
      grade("zero").copy(numericValue = 2.0, weight = 0.0, color = "red"),
    ))
    assertEquals(8.0, repository().observeDashboard().first().averageNumeric!!, 0.0001)

    val stats = repository().observeStats().first()
    assertEquals(8.0, stats.overallAverage!!, 0.0001)
    assertEquals(0, stats.gradeDistribution.insufficient)
    assertEquals(1, stats.gradeDistribution.veryGood)
    assertEquals(listOf(8.0), stats.gradeTrend.map { it.value })
    assertEquals(listOf(8.0), stats.subjectSummaries.single().recentValues)
  }

  private suspend fun withReminders(
    check: suspend (SchoolReminderRefresher, SyncNotificationDispatcher, FluidReminders) -> Unit,
  ) {
    val context = mockk<Context>(relaxed = true)
    val settingsStore = mockk<SettingsStore> { every { settings } returns flowOf(AppSettings()) }
    every { schoolYears.currentSchoolYearRef() } returns currentYear
    coEvery { schoolYears.selectedSchoolYear() } returns currentYear
    coEvery { completions.getForScope("student-1", currentYear.id) } returns emptyList()
    val refresher = DefaultSchoolReminderRefresher(context, settingsStore, cache, store, schoolYears, completions, Json, overrides)
    val dispatcher = SyncNotificationDispatcher(context, Json, settingsStore, completions, overrides)
    val alarms = mockk<FluidReminders>(relaxUnitFun = true)
    val engine = mockk<FluidNotify> { every { reminders } returns alarms }
    every { alarms.upcoming() } returns emptyList()
    val config = "dev.antigravity.classevivaexpressive.core.data.notifications.SchoolNotifyConfigKt"
    val support = "dev.antigravity.classevivaexpressive.core.data.notifications.NotificationSupportKt"
    mockkStatic(config, support)
    mockkStatic(NotificationManagerCompat::class)
    try {
      every { NotificationManagerCompat.from(any()) } returns mockk(relaxed = true)
      every { markSchoolNotificationSessionActive(any(), any()) } returns Unit
      every { tryEnsureSchoolNotifications(any()) } returns engine
      every { readNotificationRuntimeState(any()) } returns NotificationRuntimeState(
        permissionGranted = true, appNotificationsEnabled = true,
        channels = listOf(NotificationChannelStatus(id = AgendaChannelId, enabled = true)),
      )
      check(refresher, dispatcher, alarms)
    } finally {
      unmockkStatic(NotificationManagerCompat::class)
      unmockkStatic(config, support)
    }
  }

  @Test
  fun afterAnEmptyCheckpointOnlyTheFutureAssessmentIsAnnounced() = runTest {
    val today = LocalDate.now()
    val past = AgendaItem("ieri", "Storia", "", today.minusDays(1).toString(), category = AgendaCategory.ASSESSMENT)
    val future = past.copy(id = "domani", title = "Fisica", date = today.plusDays(1).toString())
    val previous = SyncSnapshotPayloads(scope = NotificationScope("student-1", currentYear.id), agenda = "[]")
    val current = previous.copy(agenda = Json.encodeToString(listOf(past, future)))
    withReminders { _, dispatcher, _ ->
      val posted = mutableListOf<List<FluidNotifyMessage>>()
      every { postSchoolMessages(any(), capture(posted)) } returns Result.success(Unit)

      assertEquals(current.agenda, dispatcher.dispatch(previous, current).agenda)
      assertEquals(listOf("agenda-assessment:student-1:domani"), posted.flatten().map { it.id })
      assertEquals("Verifica — Fisica", posted.single().single().title)
    }
  }

  @Test
  fun unreadableCopiesKeepOnlyTheirOwnAlarmsAndAnEmptyListClearsThem() = runTest {
    val scope = NotificationScope("student-1", currentYear.id)
    val day = LocalDate.now().plusDays(2)
    val exam = "school:assessment:student-1:42:$day"
    val task = "school:homework:student-1:42:$day"
    val promoted = "school:assessment:student-1:homework-7:$day"
    val demoted = "school:homework:student-1:agenda:8:$day"
    val agendaKey = yearScopedCacheKey(scope.studentId, AgendaSection, currentYear)
    val homeworkKey = yearScopedCacheKey(scope.studentId, HomeworkSection, currentYear)
    var current = SyncSnapshotPayloads(scope = scope, agenda = "[]", homeworks = "[")
    coEvery { cache.getByKey(agendaKey) } answers { current.agenda?.let { SnapshotCacheEntity(agendaKey, it, 1L) } }
    coEvery { cache.getByKey(homeworkKey) } answers { current.homeworks?.let { SnapshotCacheEntity(homeworkKey, it, 1L) } }

    withReminders { refresher, dispatcher, alarms ->
      val ids = listOf(exam, task, promoted, demoted)
      every { alarms.upcoming() } returns ids.map { FluidReminderInfo(it, "Titolo", null, 1L, true) }
      val cancelled = mutableListOf<String>()
      every { alarms.cancel(capture(cancelled)) } returns Unit
      suspend fun checkBoth(expected: Set<String>) {
        cancelled.clear()
        refresher.refreshFromCache()
        assertEquals(expected, cancelled.toSet())
        cancelled.clear()
        dispatcher.dispatch(current, current)
        assertEquals(expected, cancelled.toSet())
      }

      checkBoth(setOf(exam, demoted))
      current = current.copy(agenda = "{", homeworks = "[]")
      checkBoth(setOf(task, promoted))
      current = current.copy(agenda = null, homeworks = null)
      checkBoth(emptySet())
      current = current.copy(agenda = "[]", homeworks = "[]")
      checkBoth(ids.toSet())
    }
  }

  @Test
  fun restoringTheTypeOfAnAgendaTaskDoesNotRequireTheUnreadableHomeworkCopy() = runTest {
    val scope = NotificationScope("student-1", currentYear.id)
    val date = LocalDate.now().plusDays(2).toString()
    val task = AgendaItem("9", "Compito", "", date, category = AgendaCategory.HOMEWORK)
    val current = SyncSnapshotPayloads(scope = scope, agenda = Json.encodeToString(listOf(task)), homeworks = "[")
    val id = "school:homework:student-1:agenda:9:$date"
    val choice = AgendaCategoryOverrideEntity(scope.studentId, scope.schoolYearId, "9", "EVENT", 1L)
    val choices = MutableStateFlow(listOf(choice))
    every { overrides.observeByYear(scope.studentId, scope.schoolYearId) } returns choices
    withReminders { _, dispatcher, alarms ->
      every { alarms.upcoming() } returns listOf(FluidReminderInfo(id, "Compito", null, 1L, true))
      dispatcher.dispatch(current, current)
      verify(exactly = 1) { alarms.cancel(id) }
      every { alarms.upcoming() } returns emptyList()
      choices.value = listOf(choice.copy(category = "HOMEWORK"))
      dispatcher.dispatch(current, current)
      verify(exactly = 1) { alarms.schedule(id, any(), any(), exact = true) }
    }
  }

  @Test
  fun unreadableHomeworkDoesNotEraseAnAlreadyScheduledStandaloneAgendaTask() = runTest {
    val scope = NotificationScope("student-1", currentYear.id)
    val day = LocalDate.now().plusDays(2)
    val item = AgendaItem("9", "Compito", "", day.toString(), category = AgendaCategory.HOMEWORK)
    val current = SyncSnapshotPayloads(scope = scope, agenda = Json.encodeToString(listOf(item)), homeworks = "[")
    val id = "school:homework:student-1:agenda:9:$day"
    withReminders { _, dispatcher, alarms ->
      every { alarms.upcoming() } returns listOf(FluidReminderInfo(id, "Compito", null, 1L, true))
      dispatcher.dispatch(current, current)
      verify(exactly = 0) { alarms.cancel(id) }
      val empty = current.copy(agenda = "[]")
      dispatcher.dispatch(empty, empty)
      verify(exactly = 1) { alarms.cancel(id) }
    }
  }

  @Test
  fun alarmsKeptForAnUnreadableHomeworkCopyDoNotPushOutTheExams() = runTest {
    val scope = NotificationScope("student-1", currentYear.id)
    val date = LocalDate.now().plusDays(3).toString()
    val twin = AgendaItem("9", "Compito", "", date, category = AgendaCategory.HOMEWORK)
    val exams = (1..15).map { twin.copy(id = "v$it", category = AgendaCategory.ASSESSMENT) }
    val current = SyncSnapshotPayloads(scope = scope, agenda = Json.encodeToString(exams + twin), homeworks = "{")
    val kept = (1..15).map { "school:homework:student-1:$it:$date" }
    withReminders { _, dispatcher, alarms ->
      every { alarms.upcoming() } returns kept.map { FluidReminderInfo(it, "Compito", null, 1L, true) }
      dispatcher.dispatch(current, current)
      verify(exactly = 0) { alarms.cancel(any()) }
      verify(exactly = 15) { alarms.schedule(any(), any(), any(), exact = true) }
      verify(exactly = 15) { alarms.schedule(match { it.startsWith("school:assessment:") }, any(), any(), exact = true) }
    }
  }

  @Test
  fun eveningAlarmsFollowMergedAgendaCategoriesAndCompletionsInBothPaths() = runTest {
    val scope = NotificationScope("student-1", currentYear.id)
    val day = LocalDate.now().plusDays(2)
    val exam = AgendaItem("42", "Storia", "", day.toString(), category = AgendaCategory.ASSESSMENT)
    val twin = exam.copy(id = "9", title = "Esercizi", category = AgendaCategory.HOMEWORK)
    val task = Homework("42", "Fisica", "Esercizi", day.toString(), linkedAgendaIds = listOf("9"))
    val current = SyncSnapshotPayloads(
      scope = scope, agenda = Json.encodeToString(listOf(exam, twin)), homeworks = Json.encodeToString(listOf(task)),
    )
    val agendaKey = yearScopedCacheKey(scope.studentId, AgendaSection, currentYear)
    val homeworkKey = yearScopedCacheKey(scope.studentId, HomeworkSection, currentYear)
    coEvery { cache.getByKey(agendaKey) } returns SnapshotCacheEntity(agendaKey, checkNotNull(current.agenda), 1L)
    coEvery { cache.getByKey(homeworkKey) } returns SnapshotCacheEntity(homeworkKey, checkNotNull(current.homeworks), 1L)
    val choices = MutableStateFlow(emptyList<AgendaCategoryOverrideEntity>())
    every { overrides.observeByYear(scope.studentId, scope.schoolYearId) } returns choices
    fun choose(id: String, category: AgendaCategory) =
      AgendaCategoryOverrideEntity(scope.studentId, scope.schoolYearId, id, category.name, 1L)
    val examId = "school:assessment:student-1:42:$day"
    val taskId = "school:homework:student-1:42:$day"
    val promotedId = "school:assessment:student-1:homework-42:$day"
    val evening = FluidReminderTime.local(day.minusDays(1).atTime(18, 0))

    withReminders { refresher, dispatcher, alarms ->
      every { alarms.upcoming() } returns listOf(FluidReminderInfo(taskId, "Fisica", null, 1L, true))
      choices.value = listOf(choose("homework-42", AgendaCategory.EVENT))
      refresher.refreshFromCache()
      dispatcher.dispatch(current, current)
      verify(exactly = 2) { alarms.cancel(taskId) }
      verify(exactly = 2) { alarms.schedule(examId, evening, any(), exact = true) }
      verify(exactly = 2) { alarms.schedule(any(), any(), any(), exact = true) }

      choices.value = listOf(choose("homework-42", AgendaCategory.ASSESSMENT))
      refresher.refreshFromCache()
      dispatcher.dispatch(current, current)
      verify(exactly = 2) { alarms.schedule(promotedId, evening, any(), exact = true) }
      verify(exactly = 4) { alarms.schedule(examId, evening, any(), exact = true) }
      verify(exactly = 6) { alarms.schedule(any(), any(), any(), exact = true) }

      coEvery { completions.getForScope(scope.studentId, scope.schoolYearId) } returns listOf(
        HomeworkCompletionEntity(scope.studentId, scope.schoolYearId, task.id, true, 1L),
      )
      choices.value = choices.value + choose("42", AgendaCategory.HOMEWORK)
      val afternoon = FluidReminderTime.local(day.minusDays(1).atTime(17, 0))
      refresher.refreshFromCache()
      dispatcher.dispatch(current, current)
      verify(exactly = 2) {
        alarms.schedule("school:homework:student-1:agenda:42:$day", afternoon, match {
          it.open.orEmpty().contains("agendaId=42")
        }, exact = true)
      }
      verify(exactly = 8) { alarms.schedule(any(), any(), any(), exact = true) }
      verify(exactly = 0) { postSchoolMessages(any(), any()) }
    }
  }

  @Test
  fun changingAssessmentCategoryCancelsTheAlarmAndTheWorkerRespectsIt() = runTest {
    val scope = NotificationScope("student-1", currentYear.id)
    val day = LocalDate.now().plusDays(2)
    val item = agendaItem("v1", AgendaCategory.ASSESSMENT, day).copy(subject = "Storia")
    val old = agendaItem("v2", AgendaCategory.EVENT, day.minusDays(3))
    every { agenda.observeByYear(any(), any()) } returns flowOf(listOf(item, old))
    val payload = Json.encodeToString(listOf(item.toAgendaItem(), old.toAgendaItem()))
    val current = SyncSnapshotPayloads(scope = scope, agenda = payload)
    val key = yearScopedCacheKey(scope.studentId, AgendaSection, currentYear)
    val choices = MutableStateFlow(emptyList<AgendaCategoryOverrideEntity>())
    every { overrides.observeByYear(scope.studentId, scope.schoolYearId) } returns choices
    coEvery { overrides.upsert(any()) } answers {
      val row = firstArg<AgendaCategoryOverrideEntity>()
      choices.value = choices.value.filterNot { it.agendaItemId == row.agendaItemId } + row
    }
    coEvery { cache.getByKey(any()) } returns null
    coEvery { cache.getByKey(key) } returns SnapshotCacheEntity(key, payload, 1L)
    val id = "school:assessment:student-1:v1:$day"
    withReminders { refresher, dispatcher, alarms ->
      val repo = repository(reminderRefresher = refresher)
      every { alarms.upcoming() } returns listOf(FluidReminderInfo(id, "Storia", null, 1L, true))
      suspend fun edit(id: String) = checkNotNull(repo.beginCategoryEdit(repo.observeAgenda().first().single { it.id == id }))
      assertTrue(repo.setCategoryOverride(edit(item.id), AgendaCategory.EVENT))
      verify(exactly = 1) { alarms.cancel(id) }
      every { alarms.upcoming() } returns emptyList()
      refresher.refreshFromCache()
      val checkpoint = dispatcher.dispatch(current, current)
      assertEquals(payload, checkpoint.agenda)
      verify(exactly = 3) { alarms.upcoming() }

      assertTrue(repo.setCategoryOverride(edit(old.id), AgendaCategory.ASSESSMENT))
      assertEquals(payload, dispatcher.dispatch(checkpoint, current).agenda)
      verify(exactly = 0) { alarms.schedule(any(), any(), any(), exact = true) }

      assertTrue(repo.setCategoryOverride(edit(item.id), AgendaCategory.ASSESSMENT))
      val evening = FluidReminderTime.local(day.minusDays(1).atTime(18, 0))
      verify(exactly = 1) { alarms.schedule(id, evening, any(), exact = true) }
      assertEquals(payload, dispatcher.dispatch(checkpoint, current).agenda)
      verify(exactly = 0) { postSchoolMessages(any(), any()) }
      coVerify(exactly = 0) { cache.upsert(any()) }
      verify { sync wasNot Called }
    }
  }

  @Test
  fun manualAgendaAndHomeworkRefreshesReconcileSchoolRemindersFromCache() = runTest {
    io.mockk.coEvery { sync.refreshSections(any(), any(), any()) } returns SyncStatus()
    io.mockk.coEvery { sync.refreshHomeworks(any()) } returns emptyList()
    var refreshes = 0
    val repo = repository(
      reminderRefresher = object : SchoolReminderRefresher {
        override suspend fun refreshFromCache() { refreshes++ }
      },
    )
    assertTrue(repo.refreshAgenda(force = true).isSuccess)
    assertTrue(repo.refreshHomeworks(force = true).isSuccess)
    assertEquals(2, refreshes)
  }

  @Test
  fun theHomeAverageIsWrittenLikeTheGradesPageInAnyPhoneLanguage() = runTest {
    every { grades.observeByYear(any(), any()) } returns flowOf(listOf(
      grade("a").copy(numericValue = 7.42), grade("b").copy(numericValue = 7.5),
    ))
    val phone = java.util.Locale.getDefault()
    try {
      java.util.Locale.setDefault(java.util.Locale.US)
      assertEquals("7,46", repository().observeDashboard().first().averageLabel)
    } finally {
      java.util.Locale.setDefault(phone)
    }
  }

  private fun grade(id: String) = GradeEntity(
    id = id, studentId = "student-1", schoolYearId = currentYear.id, subject = "Matematica", valueLabel = "8",
    numericValue = 8.0, description = null, date = LocalDate.now().toString(), type = "Scritto", weight = null,
    notes = null, period = null, periodCode = null, teacher = null, color = null,
  )

  private fun agendaItem(id: String, category: AgendaCategory, date: LocalDate) = AgendaItemEntity(
    id = id, studentId = "student-1", schoolYearId = currentYear.id, title = id, subtitle = "Matematica",
    date = date.toString(), time = null, detail = null, subject = "Matematica", category = category.name,
    sharePayload = null,
  )
}
