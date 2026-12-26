package dev.antigravity.classevivaexpressive.feature.widgets

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.RegistroFeature
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolWidgetMapperTest {
  private val today = LocalDate.parse("2026-06-23")

  @Test
  fun map_filtersHomeworkAndAssessmentsWithSeparateWindows() {
    val snapshot = DashboardSnapshot(
      upcomingItems = listOf(
        agenda("hw1", AgendaCategory.HOMEWORK, "2026-06-24", "Compito domani"),
        agenda("hw2", AgendaCategory.HOMEWORK, "2026-06-28", "Compito fuori finestra"),
        agenda("a1", AgendaCategory.ASSESSMENT, "2026-07-06", "Verifica entro 14"),
        agenda("a2", AgendaCategory.ASSESSMENT, "2026-07-12", "Verifica fuori finestra"),
      ),
      syncStatus = SyncStatus(lastSuccessfulSyncEpochMillis = 1_772_000_000_000L),
    )

    val model = SchoolWidgetMapper.map(
      snapshot = snapshot,
      preferences = SchoolWidgetPreferences(homeworkDays = 3, assessmentDays = 14),
      hasSession = true,
      today = today,
      nowEpochMillis = 1_772_000_100_000L,
    )

    assertEquals(WidgetStatus.CONTENT, model.status)
    assertEquals(listOf("hw1", "a1"), model.upcoming.map { it.id })
  }

  @Test
  fun map_privacyDiscreetMasksSensitiveLabelsButKeepsCounts() {
    val snapshot = DashboardSnapshot(
      upcomingItems = listOf(agenda("hw1", AgendaCategory.HOMEWORK, "2026-06-24", "Leggere capitolo 4")),
      unseenGrades = listOf(grade(id = "g1", subject = "Matematica", value = "8")),
      unreadCommunications = listOf(communication(id = "c1", title = "Circolare privacy", sender = "Segreteria")),
      syncStatus = SyncStatus(lastSuccessfulSyncEpochMillis = 1_772_000_000_000L),
    )

    val model = SchoolWidgetMapper.map(
      snapshot = snapshot,
      preferences = SchoolWidgetPreferences(privacyMode = WidgetPrivacyMode.DISCREET),
      hasSession = true,
      today = today,
      nowEpochMillis = 1_772_000_100_000L,
    )

    assertEquals("Compito in arrivo", model.upcoming.single().title)
    assertEquals("Voto da aprire", model.unseenGrades.single().subject)
    assertEquals("--", model.unseenGrades.single().valueLabel)
    assertEquals("Comunicazione da leggere", model.unreadCommunications.single().title)
    assertEquals(1, model.unseenGradeCount)
    assertEquals(1, model.unreadCommunicationCount)
  }

  @Test
  fun map_loggedOutShowsLoginState() {
    val model = SchoolWidgetMapper.map(
      snapshot = DashboardSnapshot(upcomingItems = listOf(agenda("hw1", AgendaCategory.HOMEWORK, "2026-06-24", "Compito"))),
      preferences = SchoolWidgetPreferences(),
      hasSession = false,
      today = today,
    )

    assertEquals(WidgetStatus.LOGGED_OUT, model.status)
    assertTrue(model.upcoming.isEmpty())
    assertTrue(model.emptyMessage.contains("Accedi"))
  }

  @Test
  fun map_beforeFirstSuccessShowsUnavailableUnlessThereAreRows() {
    val failed = DashboardSnapshot(syncStatus = SyncStatus(state = SyncState.ERROR))
    fun model(snapshot: DashboardSnapshot) =
      SchoolWidgetMapper.map(snapshot, SchoolWidgetPreferences(), hasSession = true, today = today)

    assertEquals(WidgetStatus.EMPTY, model(failed).status)
    assertEquals("Dati non ancora disponibili.", model(failed).emptyMessage)
    assertEquals("Dati non ancora disponibili.", model(DashboardSnapshot()).emptyMessage)

    val local = agenda("e1", AgendaCategory.CUSTOM, "2026-06-24", "Allenamento")
    val withEvent = model(failed.copy(upcomingItems = listOf(local)))
    assertEquals(WidgetStatus.CONTENT, withEvent.status)
    assertEquals("Allenamento", withEvent.upcoming.single().title)
  }

  @Test
  fun aProfileSyncAloneCannotConfirmAnEmptyAgenda() {
    val profileOnly = DashboardSnapshot(syncStatus = SyncStatus(lastSuccessfulSyncEpochMillis = 123L))
    val model = SchoolWidgetMapper.map(profileOnly, SchoolWidgetPreferences(), hasSession = true, today = today)
    assertEquals("Dati non ancora disponibili.", model.emptyMessage)
  }

  @Test
  fun onlyEnabledSectionsAreNeededForAnEmptyWidget() {
    val snapshot = DashboardSnapshot(
      syncStatus = SyncStatus(lastSuccessfulSyncEpochMillis = 123L),
      cachedFeatures = setOf(RegistroFeature.AGENDA),
    )
    val agendaOnly = SchoolWidgetPreferences(showHomework = false, showGrades = false, showCommunications = false)
    fun message(options: SchoolWidgetPreferences) =
      SchoolWidgetMapper.map(snapshot, options, hasSession = true, today = today).emptyMessage

    assertTrue(message(agendaOnly).contains("Nessun impegno"))
    assertEquals("Dati non ancora disponibili.", message(agendaOnly.copy(showHomework = true)))
    assertEquals("Dati non ancora disponibili.", message(agendaOnly.copy(showGrades = true)))
    assertEquals("Dati non ancora disponibili.", message(agendaOnly.copy(showCommunications = true)))
  }

  @Test
  fun map_emptyCacheShowsEmptyState() {
    val model = SchoolWidgetMapper.map(
      snapshot = DashboardSnapshot(
        syncStatus = SyncStatus(lastSuccessfulSyncEpochMillis = 1_772_000_000_000L),
        cachedFeatures = setOf(RegistroFeature.AGENDA, RegistroFeature.HOMEWORKS, RegistroFeature.GRADES, RegistroFeature.NOTICEBOARD),
      ),
      preferences = SchoolWidgetPreferences(),
      hasSession = true,
      today = today,
      nowEpochMillis = 1_772_000_100_000L,
    )

    assertEquals(WidgetStatus.EMPTY, model.status)
    assertTrue(model.emptyMessage.contains("Nessun impegno"))
    assertFalse(model.syncWarning)
  }

  /** Nel formato piccolo la riga «Aggiornato …» non c'è: dopo un giorno «Nessun impegno» non si può più dire. */
  @Test
  fun aSmallEmptyWidgetSaysWhenItsDataIsOlderThanADay() {
    val lastSync = 1_772_000_000_000L
    val day = 24L * 60L * 60L * 1000L
    val snapshot = DashboardSnapshot(
      syncStatus = SyncStatus(lastSuccessfulSyncEpochMillis = lastSync),
      cachedFeatures = setOf(RegistroFeature.AGENDA, RegistroFeature.HOMEWORKS, RegistroFeature.GRADES, RegistroFeature.NOTICEBOARD),
    )
    fun at(now: Long, shown: DashboardSnapshot = snapshot) =
      SchoolWidgetMapper.map(shown, SchoolWidgetPreferences(), hasSession = true, today = today, nowEpochMillis = now)

    assertTrue(at(lastSync + day).emptyMessageFor(compact = true).contains("Nessun impegno"))
    assertEquals("Dati non aggiornati", at(lastSync + day + 1).emptyMessageFor(compact = true))
    // Più grande lo dice già la riga sotto il titolo, col colore di avviso.
    assertTrue(at(lastSync + day + 1).emptyMessageFor(compact = false).contains("Nessun impegno"))
    assertTrue(at(lastSync + day + 1).syncWarning)
    // Mai letti è un'altra cosa, e uscito dall'accesso pure.
    assertEquals("Dati non ancora disponibili.", at(lastSync + day + 1, snapshot.copy(cachedFeatures = emptySet())).emptyMessageFor(compact = true))
    val signedOut = SchoolWidgetMapper.map(snapshot, SchoolWidgetPreferences(), hasSession = false, today = today, nowEpochMillis = lastSync + day + 1)
    assertTrue(signedOut.emptyMessageFor(compact = true).contains("Accedi"))
  }

  @Test
  fun map_offlineAndStaleSnapshotShowsNonBlockingWarning() {
    val model = SchoolWidgetMapper.map(
      snapshot = DashboardSnapshot(
        upcomingItems = listOf(agenda("hw1", AgendaCategory.HOMEWORK, "2026-06-24", "Compito")),
        syncStatus = SyncStatus(
          state = SyncState.OFFLINE,
          lastSuccessfulSyncEpochMillis = 1_771_000_000_000L,
        ),
      ),
      preferences = SchoolWidgetPreferences(),
      hasSession = true,
      today = today,
      nowEpochMillis = 1_772_000_100_000L,
    )

    assertEquals(WidgetStatus.CONTENT, model.status)
    assertEquals("Offline", model.syncLabel)
    assertTrue(model.syncWarning)
  }

  @Test
  fun map_syncLabelSaysTheDayWhenItIsNotToday() {
    // Oggi e' martedi' 23 giugno.
    fun label(lastSync: String): String {
      val millis = LocalDateTime.parse(lastSync).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
      return SchoolWidgetMapper.map(
        snapshot = DashboardSnapshot(syncStatus = SyncStatus(lastSuccessfulSyncEpochMillis = millis)),
        preferences = SchoolWidgetPreferences(),
        hasSession = true,
        today = today,
      ).syncLabel
    }

    assertEquals("Aggiornato 14:05", label("2026-06-23T14:05"))
    assertEquals("Aggiornato 00:00", label("2026-06-23T00:00"))
    val otherDays = listOf(
      "2026-06-22T23:59" to "Aggiornato ieri",
      "2026-06-21T14:05" to "Aggiornato dom",
      "2026-06-17T09:05" to "Aggiornato mer",
      // Un martedi' non e' quello di oggi.
      "2026-06-16T14:05" to "Aggiornato 16/06",
      "2025-12-31T14:05" to "Aggiornato 31/12",
    )
    otherDays.forEach { (lastSync, expected) ->
      assertEquals(expected, label(lastSync))
      // La riga e' una sola: piu' lunga di quella di oggi, col carattere grande perderebbe un pezzo.
      assertTrue(expected.length <= "Aggiornato 14:05".length)
    }
  }

  @Test
  fun map_sortsUpcomingItemsByDateThenTitle() {
    val snapshot = DashboardSnapshot(
      upcomingItems = listOf(
        agenda("later", AgendaCategory.ASSESSMENT, "2026-06-25", "Verifica"),
        agenda("beta", AgendaCategory.HOMEWORK, "2026-06-24", "Zaino"),
        agenda("alpha", AgendaCategory.HOMEWORK, "2026-06-24", "Analisi"),
      ),
      syncStatus = SyncStatus(lastSuccessfulSyncEpochMillis = 1_772_000_000_000L),
    )

    val model = SchoolWidgetMapper.map(
      snapshot = snapshot,
      preferences = SchoolWidgetPreferences(homeworkDays = 3, assessmentDays = 7),
      hasSession = true,
      today = today,
      nowEpochMillis = 1_772_000_100_000L,
    )

    assertEquals(listOf("alpha", "beta", "later"), model.upcoming.map { it.id })
  }

  @Test
  fun map_buildsDeepLinksForRowsAndCounters() {
    val snapshot = DashboardSnapshot(
      upcomingItems = listOf(agenda("agenda-1", AgendaCategory.ASSESSMENT, "2026-06-24", "Verifica")),
      unseenGrades = listOf(grade(id = "grade 1", subject = "Matematica", value = "8")),
      unreadCommunications = listOf(communication(id = "c1", title = "Circolare", sender = "Segreteria")),
      syncStatus = SyncStatus(lastSuccessfulSyncEpochMillis = 1_772_000_000_000L),
    )

    val model = SchoolWidgetMapper.map(
      snapshot = snapshot,
      preferences = SchoolWidgetPreferences(),
      hasSession = true,
      today = today,
      nowEpochMillis = 1_772_000_100_000L,
    )

    assertEquals(
      "classevivaexpressive://open/agenda?agendaId=agenda-1&date=2026-06-24",
      model.upcoming.single().deepLink,
    )
    assertEquals(
      "classevivaexpressive://open/grades?gradeId=grade%201",
      model.unseenGrades.single().deepLink,
    )
    assertEquals(
      "classevivaexpressive://open/communications?tab=board&pubId=c1&evtCode=CIR",
      model.unreadCommunications.single().deepLink,
    )
  }

  @Test
  fun map_sectionTogglesHideCountsAndLists() {
    val snapshot = DashboardSnapshot(
      unseenGrades = listOf(grade(id = "g1", subject = "Matematica", value = "8")),
      unreadCommunications = listOf(communication(id = "c1", title = "Circolare", sender = "Segreteria")),
    )

    val model = SchoolWidgetMapper.map(
      snapshot = snapshot,
      preferences = SchoolWidgetPreferences(showGrades = false, showCommunications = false),
      hasSession = true,
      today = today,
    )

    assertFalse(model.unseenGrades.isNotEmpty())
    assertFalse(model.unreadCommunications.isNotEmpty())
    assertEquals(0, model.unseenGradeCount)
    assertEquals(0, model.unreadCommunicationCount)
  }

  @Test
  fun map_disabledHomeworkDoesNotHideLaterAssessments() {
    val snapshot = DashboardSnapshot(upcomingItems = (1..8).map {
      agenda("homework-$it", AgendaCategory.HOMEWORK, today.toString(), "Compito")
    } + agenda("assessment", AgendaCategory.ASSESSMENT, today.plusDays(1).toString(), "Verifica"))
    val model = SchoolWidgetMapper.map(
      snapshot = snapshot,
      preferences = SchoolWidgetPreferences(showHomework = false),
      hasSession = true,
      today = today,
    )
    assertEquals(listOf("assessment"), model.upcoming.map { it.id })
  }

  @Test
  fun map_repaintingAfterMidnightRemovesExpiredItemsAndUpdatesRelativeDates() {
    val snapshot = DashboardSnapshot(upcomingItems = listOf(
      agenda("expired", AgendaCategory.HOMEWORK, today.toString(), "Compito"),
      agenda("next", AgendaCategory.ASSESSMENT, today.plusDays(1).toString(), "Verifica"),
    ))
    val model = SchoolWidgetMapper.map(snapshot, SchoolWidgetPreferences(), hasSession = true, today = today.plusDays(1))
    assertEquals(listOf("next"), model.upcoming.map { it.id })
    assertEquals("Oggi", model.upcoming.single().dateLabel)
  }

  @Test
  fun map_hidesHomeworkAlreadyMarkedDone() {
    val snapshot = DashboardSnapshot(
      upcomingItems = listOf(
        agenda("open", AgendaCategory.HOMEWORK, "2026-06-24", "Compito aperto"),
        agenda("done", AgendaCategory.HOMEWORK, "2026-06-24", "Compito svolto").copy(done = true),
      ),
    )

    val model = SchoolWidgetMapper.map(snapshot, SchoolWidgetPreferences(), hasSession = true, today = today)

    assertEquals(listOf("open"), model.upcoming.map { it.id })
  }

  @Test
  fun map_onlyGradesAndCircularsWithoutUpcomingStillProducesActionableSignals() {
    val snapshot = DashboardSnapshot(
      unseenGrades = listOf(grade(id = "g1", subject = "MATEMATICA", value = "8.5")),
      unreadCommunications = listOf(communication(id = "c1", title = "Uscita anticipata", sender = "Dirigenza")),
      pendingAbsenceJustificationsCount = 2,
    )

    val model = SchoolWidgetMapper.map(snapshot, SchoolWidgetPreferences(), hasSession = true, today = today, now = LocalTime.of(18, 0))

    assertEquals(WidgetStatus.CONTENT, model.status)
    assertTrue(model.upcoming.isEmpty())
    assertEquals(
      listOf(WidgetSignalKind.GRADE, WidgetSignalKind.COMMUNICATION, WidgetSignalKind.ABSENCE),
      model.signals.map { it.kind },
    )
    assertEquals("Matematica · 8,5", model.signals[0].headline)
    assertEquals("Matematica", model.signals[0].title)
    assertEquals("8,5", model.signals[0].trailing)
    assertEquals("classevivaexpressive://open/grades?gradeId=g1", model.signals[0].deepLink)
    assertEquals("Uscita anticipata", model.signals[1].headline)
    assertEquals("2 giustificazioni da fare", model.signals[2].headline)
    assertEquals(2, model.signals[2].count)
    assertEquals("classevivaexpressive://open/absences", model.signals[2].deepLink)
  }

  @Test
  fun map_pendingJustificationsAloneAreContent() {
    val model = SchoolWidgetMapper.map(
      DashboardSnapshot(pendingAbsenceJustificationsCount = 1),
      SchoolWidgetPreferences(),
      hasSession = true,
      today = today,
      now = LocalTime.of(18, 0),
    )

    assertEquals(WidgetStatus.CONTENT, model.status)
    assertEquals("1 giustificazione da fare", model.signals.single().headline)
  }

  @Test
  fun map_discreetSignalsHideSubjectValueAndTitle() {
    val snapshot = DashboardSnapshot(
      unseenGrades = listOf(grade(id = "g1", subject = "Matematica", value = "4")),
      unreadCommunications = listOf(communication(id = "c1", title = "Provvedimento", sender = "Dirigenza")),
    )

    val model = SchoolWidgetMapper.map(
      snapshot,
      SchoolWidgetPreferences(privacyMode = WidgetPrivacyMode.DISCREET),
      hasSession = true,
      today = today,
    )

    assertEquals(listOf("Voto da aprire", "Comunicazione da leggere"), model.signals.map { it.headline })
    assertFalse(model.signals.any { "4" == it.trailing || it.subtitle.contains("Dirigenza") })
  }

  @Test
  fun map_signalTogglesAreRespected() {
    val snapshot = DashboardSnapshot(
      unseenGrades = listOf(grade(id = "g1", subject = "Matematica", value = "8")),
      unreadCommunications = listOf(communication(id = "c1", title = "Circolare", sender = "Segreteria")),
    )

    val model = SchoolWidgetMapper.map(
      snapshot,
      SchoolWidgetPreferences(showGrades = false, showCommunications = false),
      hasSession = true,
      today = today,
      now = LocalTime.of(18, 0),
    )

    assertTrue(model.signals.isEmpty())
    assertEquals(WidgetStatus.EMPTY, model.status)
  }

  @Test
  fun lessonLine_currentLessonShowsSubjectAndEndTime() {
    val model = SchoolWidgetMapper.map(
      DashboardSnapshot(todayLessons = timetable()),
      SchoolWidgetPreferences(),
      hasSession = true,
      today = today,
      now = LocalTime.of(8, 30),
    )

    val line = model.currentLessonLine!!
    assertTrue(line.isCurrent)
    assertEquals("Ora: Matematica · fino 09:00", line.text)
    assertEquals("Ora: Matematica", line.label)
    assertEquals("fino 09:00", line.timeLabel)
    assertEquals(LocalTime.of(9, 0), line.validUntil)
    assertEquals("classevivaexpressive://open/lessons", line.deepLink)
    assertEquals("a lesson alone is something to show", WidgetStatus.CONTENT, model.status)
  }

  @Test
  fun lessonLine_saysMaybeWhenTheSchoolMayBeClosed() {
    val lessons = timetable()
    fun line(now: LocalTime, privacy: WidgetPrivacyMode) = SchoolWidgetMapper.map(
      DashboardSnapshot(todayLessons = lessons, lessonsToConfirm = lessons.map { it.id }.toSet()),
      SchoolWidgetPreferences(privacyMode = privacy),
      hasSession = true,
      today = today,
      now = now,
    ).currentLessonLine!!.label

    assertEquals("Ora: forse Matematica", line(LocalTime.of(8, 30), WidgetPrivacyMode.FULL))
    assertEquals("Prossima: forse Fisica", line(LocalTime.of(9, 30), WidgetPrivacyMode.FULL))
    assertEquals("Ora: forse lezione in corso", line(LocalTime.of(8, 30), WidgetPrivacyMode.DISCREET))
    assertEquals("Forse lezione", line(LocalTime.of(9, 30), WidgetPrivacyMode.DISCREET))
  }

  @Test
  fun lessonLine_betweenLessonsShowsTheNextOne() {
    val line = SchoolWidgetMapper.lessonLine(timetable(), today, LocalTime.of(9, 30))!!

    assertFalse(line.isCurrent)
    assertEquals("Prossima: Fisica · 10:05", line.text)
    assertEquals(LocalTime.of(10, 5), line.validUntil)
  }

  @Test
  fun lessonLine_lessonStartingNowIsCurrentAndEndsByDuration() {
    val line = SchoolWidgetMapper.lessonLine(timetable(), today, LocalTime.of(10, 5))!!

    assertTrue(line.isCurrent)
    assertEquals("Ora: Fisica · fino 11:05", line.text)
  }

  @Test
  fun lessonLine_beforeSchoolShowsFirstLessonAndAfterSchoolNothing() {
    assertEquals(
      "Prossima: Matematica · 08:00",
      SchoolWidgetMapper.lessonLine(timetable(), today, LocalTime.of(7, 10))?.text,
    )
    assertNull(SchoolWidgetMapper.lessonLine(timetable(), today, LocalTime.of(11, 5)))
  }

  @Test
  fun lessonLine_ignoresOtherDaysAndUnparseableTimes() {
    val lessons = listOf(
      lesson("old", "Storia", "2026-06-22", "08:00", endTime = "09:00"),
      lesson("broken", "Arte", today.toString(), "", endTime = null),
    )

    assertNull(SchoolWidgetMapper.lessonLine(lessons, today, LocalTime.of(8, 30)))
  }

  @Test
  fun lessonLine_discreetHidesSubjectAndTeacher() {
    val line = SchoolWidgetMapper.lessonLine(timetable(), today, LocalTime.of(8, 30), WidgetPrivacyMode.DISCREET)!!

    assertEquals("Ora: lezione in corso · fino 09:00", line.text)
    assertEquals("", line.subtitle)
  }

  @Test
  fun readableLabels_lowercaseShoutedSubjectsAndUseDecimalComma() {
    assertEquals("Lingua e letteratura italiana", readableSubject("LINGUA E LETTERATURA ITALIANA"))
    assertEquals("Fisica", readableSubject("Fisica"))
    assertEquals("8,5", readableGradeValue("8.5"))
    assertEquals("7½", readableGradeValue("7½"))
    assertEquals("6+", readableGradeValue("6+"))
    assertEquals("8-", readableGradeValue("8-"))
  }

  private fun timetable(): List<Lesson> = listOf(
    lesson("l1", "MATEMATICA", today.toString(), "08:00", endTime = "09:00", teacher = "Rossi"),
    lesson("l2", "Fisica", today.toString(), "10:05", endTime = null),
  )

  private fun lesson(
    id: String,
    subject: String,
    date: String,
    time: String,
    endTime: String?,
    teacher: String? = null,
  ): Lesson = Lesson(
    id = id,
    subject = subject,
    date = date,
    time = time,
    durationMinutes = 60,
    teacher = teacher,
    endTime = endTime,
  )

  private fun agenda(
    id: String,
    category: AgendaCategory,
    date: String,
    title: String,
  ): AgendaItem = AgendaItem(
    id = id,
    title = title,
    subtitle = "Matematica",
    date = date,
    subject = "Matematica",
    category = category,
  )

  private fun grade(
    id: String,
    subject: String,
    value: String,
  ): Grade = Grade(
    id = id,
    subject = subject,
    valueLabel = value,
    date = "2026-06-20",
    type = "Scritto",
  )

  private fun communication(
    id: String,
    title: String,
    sender: String,
  ): Communication = Communication(
    id = id,
    pubId = id,
    evtCode = "CIR",
    title = title,
    contentPreview = "Preview",
    sender = sender,
    date = "2026-06-22",
    read = false,
  )
}
