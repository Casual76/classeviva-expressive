package dev.antigravity.classevivaexpressive.core.data.notifications

import android.content.Context
import android.content.SharedPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyChannelInfo
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyCheck
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyHealth
import dev.antigravity.fluidengine.foundation.notify.FluidNotifySettings
import dev.antigravity.fluidengine.foundation.notify.FluidReminderDelivery
import dev.antigravity.fluidengine.foundation.notify.FluidReminderInfo
import dev.antigravity.fluidengine.notify.FluidNotifyChannel
import dev.antigravity.fluidengine.notify.FluidNotifyImportance
import dev.antigravity.fluidengine.notify.FluidNotifyMessage
import dev.antigravity.fluidengine.notify.FluidNotifyResult
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolNotifyConfigTest {

  private val scope = NotificationScope(studentId = "S12345", schoolYearId = "2026-2027")

  @Test fun registersAllEightSchoolChannelsWithStableIdsNoChannelGroupAndItalianSummaries() {
    val byId = SchoolNotifyChannels.associateBy { it.id }
    assertEquals(
      setOf(
        GradesChannelId,
        HomeworkChannelId,
        AgendaChannelId,
        CommunicationsChannelId,
        AbsencesChannelId,
        NotesChannelId,
        TestChannelId,
        LiveTimetableChannelId,
      ),
      byId.keys,
    )
    // Nessun NotificationChannelGroup Android che possa bloccare i canali all'insaputa di importance.
    assertTrue(SchoolNotifyChannels.all { it.group == null })
    assertEquals(FluidNotifyImportance.Urgent, byId[GradesChannelId]?.importance)
    assertFalse(byId.getValue(GradesChannelId).digestible)
    assertEquals("3 nuovi voti", byId.getValue(GradesChannelId).summary(3))
    assertTrue(byId.getValue(HomeworkChannelId).digestible)
    assertTrue(byId.getValue(CommunicationsChannelId).digestible)
    assertTrue(byId.getValue(NotesChannelId).digestible)
    assertFalse(byId.getValue(LiveTimetableChannelId).badge)
    assertFalse(byId.getValue(TestChannelId).badge)
    assertEquals(listOf(AssessmentsThread, AgendaHomeworkThread), threadsForChannel(AgendaChannelId))
    assertEquals(listOf(HomeworkThread), threadsForChannel(HomeworkChannelId))
    assertEquals(listOf(CommunicationsThread), threadsForChannel(CommunicationsChannelId))
    assertEquals(listOf(NotesThread), threadsForChannel(NotesChannelId))
  }

  @Test fun gradeMessagesAreSensitiveUrgentAndIndividuallyLinkedUpToThreeItems() {
    val g1 = Grade(
      id = "g1", subject = "Matematica", valueLabel = "8", numericValue = 8.0,
      date = "2026-12-08", type = "Scritto", description = "Limiti",
    )
    val g2 = Grade(
      id = "g2", subject = "Fisica", valueLabel = "6.5", numericValue = 6.5,
      date = "2026-12-08", type = "Orale",
    )
    val individual = buildGradeNotificationMessages(
      changes = GradeNotificationChanges(newItems = listOf(g1), updatedItems = listOf(g2)),
      scope = scope,
    )
    assertEquals(2, individual.size)
    assertTrue(individual.all { it.sensitive })
    assertTrue(individual.all { it.urgent == true })
    assertTrue(individual.all { it.thread == GradesThread })
    assertTrue(individual.all { it.channel == GradesChannelId })
    assertTrue(individual[0].open.orEmpty().contains("gradeId=g1"))
    assertTrue(individual[0].open.orEmpty().contains("studentId=S12345"))
    assertTrue(individual[1].title.contains("aggiornato", ignoreCase = true))

    val many = (1..5).map { idx ->
      Grade(id = "g$idx", subject = "Materia $idx", valueLabel = "7", numericValue = 7.0, date = "2026-12-08", type = "Scritto")
    }
    val batched = buildGradeNotificationMessages(
      changes = GradeNotificationChanges(newItems = many, updatedItems = emptyList()),
      scope = scope,
    )
    assertEquals(1, batched.size)
    assertTrue(batched.single().sensitive)
    assertEquals("5 nuovi voti", batched.single().title)
    assertEquals(GradesThread, batched.single().thread)
  }

  @Test fun noteAndAbsenceMessagesAreAlwaysMarkedSensitiveWhileHomeworkAllowsDigest() {
    val note = Note(
      id = "n1", categoryCode = "NTCL", categoryLabel = "Disciplinare",
      title = "Nota in classe", contentPreview = "Parlava durante la spiegazione",
      author = "Prof. Bianchi", date = "2026-12-08", read = false, severity = "warning",
    )
    val noteMessages = buildNoteNotificationMessages(listOf(note), scope)
    assertEquals(1, noteMessages.size)
    assertTrue(noteMessages.single().sensitive)
    assertEquals(NotesThread, noteMessages.single().thread)
    assertEquals(false, noteMessages.single().urgent)
    assertTrue(noteMessages.single().open.orEmpty().contains("noteId=n1"))

    val absence = AbsenceRecord(
      id = "a1", date = "2026-12-07", type = AbsenceType.ABSENCE,
      justified = false, canJustify = true,
    )
    val absenceMessages = buildAbsenceNotificationMessages(listOf(absence), scope)
    assertEquals(1, absenceMessages.size)
    assertTrue(absenceMessages.single().sensitive)
    assertEquals(true, absenceMessages.single().urgent)
    assertEquals(AbsencesThread, absenceMessages.single().thread)

    val hw = Homework(
      id = "hw1", subject = "Storia", description = "Studiare cap. 4",
      dueDate = "2026-12-10", done = false,
    )
    val hwMessages = buildHomeworkNotificationMessages(listOf(hw), scope)
    assertEquals(1, hwMessages.size)
    assertFalse(hwMessages.single().sensitive)
    assertEquals(false, hwMessages.single().urgent)
    assertEquals(HomeworkThread, hwMessages.single().thread)
    assertTrue(hwMessages.single().open.orEmpty().contains("homeworkId=hw1"))
  }

  /** Il primo aggiornamento che legge ABR0 come ritardo non deve riannunciare i ritardi di tutto l'anno. */
  @Test fun anAbsenceReadAgainAsLateOrExitIsNotANewOne() {
    fun record(id: String, type: AbsenceType, date: String = "2026-11-10") =
      AbsenceRecord(id = id, date = date, type = type, justified = false)
    val before = listOf(record("1", AbsenceType.ABSENCE), record("2", AbsenceType.ABSENCE), record("3", AbsenceType.ABSENCE))

    val reread = listOf(record("1", AbsenceType.LATE), record("2", AbsenceType.EXIT), record("3", AbsenceType.ABSENCE))
    assertEquals(emptyList<AbsenceRecord>(), absencesToNotify(before, reread))

    val fresh = record("4", AbsenceType.LATE)
    val moved = record("3", AbsenceType.ABSENCE, date = "2026-11-11")
    assertEquals(listOf(moved, fresh), absencesToNotify(before, reread.dropLast(1) + moved + fresh))
  }

  @Test fun absenceWordsAgreeWithTheKindOfEvent() {
    val messages = AbsenceType.entries.map { type ->
      buildAbsenceNotificationMessages(
        listOf(AbsenceRecord(id = "a1", date = "2026-12-07", type = type, justified = true)), scope,
      ).single()
    }
    assertEquals(listOf("Assenza registrata", "Ritardo registrato", "Uscita anticipata registrata"), messages.map { it.title })
    assertEquals(listOf("Giustificata", "Giustificato", "Giustificata"), messages.map { it.text.orEmpty().substringAfter(" · ") })
  }

  @Test fun agendaSeparatesUrgentAssessmentsFromDigestibleAgendaHomeworks() {
    val testItem = AgendaItem(
      id = "ag1", title = "Verifica", subtitle = "Derivate", date = "2026-12-11",
      subject = "Matematica", category = AgendaCategory.ASSESSMENT,
    )
    val hwItem = AgendaItem(
      id = "ag2", title = "Compito", subtitle = "Pag. 88", date = "2026-12-10",
      subject = "Latino", category = AgendaCategory.HOMEWORK,
    )
    val messages = buildAgendaNotificationMessages(listOf(testItem), listOf(hwItem), scope)
    assertEquals(2, messages.size)
    assertEquals(true, messages[0].urgent)
    assertEquals(AssessmentsThread, messages[0].thread)
    assertEquals(false, messages[1].urgent)
    assertEquals(AgendaHomeworkThread, messages[1].thread)
  }

  @Test fun testNotificationMessagesAreAlwaysUrgentAndPreserveSensitivityOnPrivateChannels() {
    val today = LocalDate.of(2026, 12, 8)
    val channels = listOf(
      GradesChannelId, HomeworkChannelId, AgendaChannelId,
      CommunicationsChannelId, AbsencesChannelId, NotesChannelId, TestChannelId,
    )
    channels.forEach { channelId ->
      val msg = buildTestNotificationMessage(channelId, today)
      assertEquals(channelId, msg.channel)
      assertEquals(true, msg.urgent)
    }
    assertTrue(buildTestNotificationMessage(GradesChannelId, today).sensitive)
    assertTrue(buildTestNotificationMessage(NotesChannelId, today).sensitive)
    assertTrue(buildTestNotificationMessage(AbsencesChannelId, today).sensitive)
    assertFalse(buildTestNotificationMessage(HomeworkChannelId, today).sensitive)
  }

  /** Le note salvate con la vecchia etichetta non tornano nella tendina quando il registro le rilegge. */
  @Test fun aNoteReadAgainWithAnotherLabelIsNotANewOne() {
    val saved = Note(
      id = "n1", categoryCode = "NTCL", categoryLabel = "Annotazione", title = "Nota", contentPreview = "Testo",
      author = "Docente", date = "2026-12-08", read = false, severity = "info",
    )
    val reread = saved.copy(categoryLabel = "Nota disciplinare", severity = "warning")
    assertEquals(emptyList<Note>(), notesToNotify(listOf(saved), listOf(reread)))
    assertEquals(listOf("n2"), notesToNotify(listOf(saved), listOf(reread, reread.copy(id = "n2"))).map { it.id })
  }

  @Test fun checkpointAcceptanceTreatsPostedAndInDigestAsDeliveredAndBlocksOffStates() {
    assertTrue(FluidNotifyResult.Posted.isAcceptedForCheckpoint())
    assertTrue(FluidNotifyResult.InDigest.isAcceptedForCheckpoint())
    assertFalse(FluidNotifyResult.NotificationsOff.isAcceptedForCheckpoint())
    assertFalse(FluidNotifyResult.ChannelOff.isAcceptedForCheckpoint())
  }

  @Test fun planSchoolRemindersSchedulesFutureEveningRemindersRetainsInFlightGraceAndRespectsPreferences() {
    val now = LocalDateTime.of(2026, 12, 8, 17, 30)
    val agenda = listOf(
      // Domani -> trigger oggi alle 18:00 (futuro rispetto alle 17:30 -> pianificato!)
      AgendaItem(
        id = "v-domani", title = "Verifica", subtitle = "Equazioni", date = "2026-12-09",
        subject = "Matematica", category = AgendaCategory.ASSESSMENT,
      ),
      // Oggi -> passato -> ignorato e non trattenuto
      AgendaItem(
        id = "v-oggi", title = "Verifica", subtitle = "Passata", date = "2026-12-08",
        subject = "Storia", category = AgendaCategory.ASSESSMENT,
      ),
      // Fra 20 giorni -> oltre orizzonte 14 giorni -> ignorato
      AgendaItem(
        id = "v-lontana", title = "Verifica", subtitle = "Lontana", date = "2026-12-28",
        subject = "Inglese", category = AgendaCategory.ASSESSMENT,
      ),
      // Non verifica -> ignorato
      AgendaItem(
        id = "e-evento", title = "Assemblea", subtitle = "Istituto", date = "2026-12-10",
        subject = null, category = AgendaCategory.EVENT,
      ),
    )
    val homeworks = listOf(
      // Scadenza domani -> trigger oggi alle 17:00, gia' passato alle 17:30:
      // NON entra in toSchedule (niente nuovi allarmi tardivi), MA resta in retainExistingIds
      // per non cancellare un allarme inesatto gia' armato in coda in Android!
      Homework(
        id = "hw-domani-in-volo", subject = "Latino", description = "Versione",
        dueDate = "2026-12-09", done = false,
      ),
      // Scadenza dopodomani -> trigger domani alle 17:00 -> pianificato!
      Homework(
        id = "hw-dopodomani", subject = "Fisica", description = "Problemi 1-5",
        dueDate = "2026-12-10", done = false,
      ),
      // Gia' completato -> ignorato e NON trattenuto!
      Homework(
        id = "hw-fatto", subject = "Arte", description = "Tavola",
        dueDate = "2026-12-09", done = true,
      ),
    )

    val allOn = planSchoolReminders(
      scope = scope,
      agenda = agenda,
      homeworks = homeworks,
      preferences = NotificationPreferences(enabled = true, agenda = true, homework = true),
      now = now,
    )
    assertEquals(2, allOn.toSchedule.size)
    assertEquals("${SchoolAssessmentReminderPrefix}S12345:v-domani:2026-12-09", allOn.toSchedule[0].id)
    assertEquals(LocalDateTime.of(2026, 12, 8, 18, 0), allOn.toSchedule[0].at)
    assertEquals(AgendaChannelId, allOn.toSchedule[0].content.channel)
    assertTrue(allOn.toSchedule[0].content.open.orEmpty().contains("studentId=S12345"))

    assertEquals("${SchoolHomeworkReminderPrefix}S12345:hw-dopodomani:2026-12-10", allOn.toSchedule[1].id)
    assertEquals(LocalDateTime.of(2026, 12, 9, 17, 0), allOn.toSchedule[1].at)
    assertEquals(HomeworkChannelId, allOn.toSchedule[1].content.channel)

    // Verifica finestra di grazia per l'allarme inesatto in corso e cancellazione del compito svolto.
    assertTrue("${SchoolHomeworkReminderPrefix}S12345:hw-domani-in-volo:2026-12-09" in allOn.retainExistingIds)
    assertFalse("${SchoolHomeworkReminderPrefix}S12345:hw-fatto:2026-12-09" in allOn.retainExistingIds)
    assertFalse("${SchoolAssessmentReminderPrefix}S12345:v-oggi:2026-12-08" in allOn.retainExistingIds)

    // Interruttore generale spento -> nessun promemoria ne' trattenuto
    val disabledAll = planSchoolReminders(
      scope = scope, agenda = agenda, homeworks = homeworks,
      preferences = NotificationPreferences(enabled = false, agenda = true, homework = true),
      now = now,
    )
    assertTrue(disabledAll.toSchedule.isEmpty())
    assertTrue(disabledAll.retainExistingIds.isEmpty())

    // Solo agenda spenta -> rimane solo il compito (e la sua finestra di grazia)
    val onlyHomework = planSchoolReminders(
      scope = scope, agenda = agenda, homeworks = homeworks,
      preferences = NotificationPreferences(enabled = true, agenda = false, homework = true),
      now = now,
    )
    assertEquals(
      listOf("${SchoolHomeworkReminderPrefix}S12345:hw-dopodomani:2026-12-10"),
      onlyHomework.toSchedule.map { it.id },
    )
    assertFalse("${SchoolAssessmentReminderPrefix}S12345:v-domani:2026-12-09" in onlyHomework.retainExistingIds)
  }

  @Test fun dismissedRemindersAreExcludedBeforeCapAndEmbedTimezoneInvariantDate() {
    val now = LocalDateTime.of(2026, 12, 8, 10, 0)
    val agenda = (1..4).map { idx ->
      AgendaItem(
        id = "a:$idx", title = "Verifica $idx", subtitle = "Argomento $idx",
        date = LocalDate.of(2026, 12, 9).plusDays(idx.toLong() - 1).toString(),
        subject = "Materia $idx", category = AgendaCategory.ASSESSMENT,
      )
    }
    val dismissedFirst = "${SchoolAssessmentReminderPrefix}S12345:a:1:2026-12-09"
    assertEquals(LocalDate.of(2026, 12, 9), parseDismissedReminderDate(dismissedFirst))

    // Con tetto 2 e il primo elemento rimosso dall'utente, devono entrare #2 e #3 (il rimosso non brucia posti).
    val plan = planSchoolReminders(
      scope = scope,
      agenda = agenda,
      homeworks = emptyList(),
      preferences = NotificationPreferences(enabled = true, agenda = true, homework = true),
      now = now,
      dismissedIds = setOf(dismissedFirst),
      maxReminders = 2,
    )
    assertEquals(
      listOf(
        "${SchoolAssessmentReminderPrefix}S12345:a:2:2026-12-10",
        "${SchoolAssessmentReminderPrefix}S12345:a:3:2026-12-11",
      ),
      plan.toSchedule.map { it.id },
    )
    assertFalse(dismissedFirst in plan.retainExistingIds)

    // Se il docente sposta la verifica a:1 dal 2026-12-09 al 2026-12-12, l'id cambia e rientra nel piano.
    val moved = agenda.map { if (it.id == "a:1") it.copy(date = "2026-12-12") else it }
    val planMoved = planSchoolReminders(
      scope = scope,
      agenda = moved,
      homeworks = emptyList(),
      preferences = NotificationPreferences(enabled = true, agenda = true, homework = true),
      now = now,
      dismissedIds = setOf(dismissedFirst),
      maxReminders = 4,
    )
    assertTrue(planMoved.toSchedule.any { it.id == "${SchoolAssessmentReminderPrefix}S12345:a:1:2026-12-12" })
  }

  @Test fun studentScopingIsolatesRemindersAndDeliveriesAcrossAccountsAndLogoutCutoff() {
    val reminders = listOf(
      FluidReminderInfo("${SchoolAssessmentReminderPrefix}S1:v1:2026-12-10", "Verifica S1", null, 5_000L, true),
      FluidReminderInfo("${SchoolHomeworkReminderPrefix}S2:h1:2026-12-10", "Compito S2", null, 6_000L, false),
    )
    assertEquals(listOf("Verifica S1"), filterRemindersForStudent(reminders, "S1").map { it.title })
    assertEquals(listOf("Compito S2"), filterRemindersForStudent(reminders, "S2").map { it.title })
    assertTrue(filterRemindersForStudent(reminders, null).isEmpty())

    val deliveries = listOf(
      FluidReminderDelivery("${SchoolAssessmentReminderPrefix}S1:old:2026-12-07", "Vecchia S1", 1_000L, 1_000L, null, true),
      FluidReminderDelivery("${SchoolAssessmentReminderPrefix}S1:new:2026-12-09", "Nuova S1", 3_000L, 3_000L, null, true),
      FluidReminderDelivery("${SchoolHomeworkReminderPrefix}S2:h1:2026-12-09", "Compito S2", 4_000L, 4_000L, null, true),
    )
    // Stesso account dopo logout a t=2000: vede solo le consegne >= 2000; mai quelle di S2.
    assertEquals(
      listOf("Nuova S1"),
      filterDeliveriesForStudentSession(deliveries, "S1", clearedAtMillis = 2_000L).map { it.title },
    )
    // Cambio account verso S2: mai titoli di S1.
    assertEquals(
      listOf("Compito S2"),
      filterDeliveriesForStudentSession(deliveries, "S2", clearedAtMillis = 2_000L).map { it.title },
    )
  }

  @Test fun scrubFluidNotifyJsonForPurgeClearsPrivateDataWhilePreservingDigestPreferences() {
    val raw = """
      {
        "v": 1,
        "reminders": [
          {"id": "${SchoolAssessmentReminderPrefix}S1:v1:2026-12-10", "wall": "2026-12-09T18:00", "content": {"title": "Verifica S1"}},
          {"id": "${SchoolAssessmentReminderPrefix}S2:v2:2026-12-10", "wall": "2026-12-09T18:00", "content": {"title": "Verifica S2"}}
        ],
        "deliveries": [
          {"id": "${SchoolAssessmentReminderPrefix}S1:old:2026-12-08", "title": "Vecchia S1", "scheduled": 1000, "delivered": 1000},
          {"id": "${SchoolAssessmentReminderPrefix}S2:new:2026-12-09", "title": "Nuova S2", "scheduled": 5000, "delivered": 5000}
        ],
        "digestEnabled": true,
        "digestTimes": [480, 1080],
        "digestChannels": ["compiti", "comunicazioni"],
        "digestQueue": [
          {"id": "homework:S1:h1", "channel": "compiti", "title": "Compito S1", "thread": "$HomeworkThread", "time": 1500, "sensitive": false},
          {"id": "homework:S2:h2", "channel": "compiti", "title": "Compito S2", "thread": "$HomeworkThread", "time": 5500, "sensitive": false}
        ]
      }
    """.trimIndent()

    // Caso 1: logout ancora attivo -> rimuove TUTTI gli elementi scolastici e conserva preferenze riepilogo.
    val purgedLoggedOut = scrubFluidNotifyJsonForPurge(
      rawJson = raw,
      loggedOut = true,
      clearedAtMillis = 2_000L,
      purgedStudents = setOf("S1"),
    )
    assertNotNull(purgedLoggedOut)
    assertFalse(purgedLoggedOut!!.contains("Verifica S1"))
    assertFalse(purgedLoggedOut.contains("Verifica S2"))
    assertFalse(purgedLoggedOut.contains("Compito S1"))
    assertFalse(purgedLoggedOut.contains("Vecchia S1"))
    assertTrue(purgedLoggedOut.contains("\"digestEnabled\":true"))
    assertTrue(purgedLoggedOut.contains("\"compiti\""))

    // Caso 2: S2 ha gia' fatto accesso dopo logout di S1 a t=2000 -> elimina tutto cio' di S1, mantiene S2.
    val purgedSwitch = scrubFluidNotifyJsonForPurge(
      rawJson = raw,
      loggedOut = false,
      clearedAtMillis = 2_000L,
      purgedStudents = setOf("S1"),
    )
    assertNotNull(purgedSwitch)
    assertFalse(purgedSwitch!!.contains("Verifica S1"))
    assertFalse(purgedSwitch.contains("Compito S1"))
    assertFalse(purgedSwitch.contains("Vecchia S1"))
    assertTrue(purgedSwitch.contains("Verifica S2"))
    assertTrue(purgedSwitch.contains("Compito S2"))
    assertTrue(purgedSwitch.contains("Nuova S2"))

    // Schema sconosciuto -> nessuna riscrittura distruttiva.
    assertNull(scrubFluidNotifyJsonForPurge("""{"v":99}""", loggedOut = true, clearedAtMillis = 1L, purgedStudents = setOf("*")))
  }

  @Test fun communicationsBatchingCreatesSingleSummaryAboveThreeItems() {
    val comms = (1..4).map { idx ->
      Communication(
        id = "c$idx", pubId = "p$idx", evtCode = "CF",
        title = "Circolare $idx", contentPreview = "Testo $idx",
        sender = "Presidenza", date = "2026-12-08", read = false,
      )
    }
    val batched = buildCommunicationNotificationMessages(comms, scope)
    assertEquals(1, batched.size)
    assertEquals("4 nuove comunicazioni", batched.single().title)
    assertEquals(CommunicationsThread, batched.single().thread)
    assertEquals(false, batched.single().urgent)
  }

  @Test fun notifyCenterUiFiltersExcludeOptionalTestAndLiveChannelsFromSettingsAndHealth() {
    val rawSettings = FluidNotifySettings(
      notificationsAllowed = true,
      channels = SchoolNotifyChannels.map { channel ->
        FluidNotifyChannelInfo(
          id = channel.id,
          name = channel.name,
          description = channel.description,
          enabled = channel.id !in OptionalNotifyChannelIds,
          urgent = !channel.digestible,
          inDigest = false,
        )
      },
    )
    val filteredSettings = filterNotifySettingsForUi(rawSettings)
    assertEquals(6, filteredSettings.channels.size)
    assertFalse(filteredSettings.channels.any { it.id == TestChannelId || it.id == LiveTimetableChannelId })

    val rawHealth = FluidNotifyHealth(
      checks = listOf(
        FluidNotifyCheck("channel:$TestChannelId", "Test", "Spento", ok = false),
        FluidNotifyCheck("channel:$LiveTimetableChannelId", "Orario live", "Spento", ok = false),
        FluidNotifyCheck("channel:$GradesChannelId", "Voti", "Spento", ok = false),
        FluidNotifyCheck("permission", "Permesso", "Attivo", ok = true),
      ),
    )
    val filteredHealth = filterNotifyHealthForUi(rawHealth)
    assertEquals(listOf("channel:$GradesChannelId", "permission"), filteredHealth.checks.map { it.id })
  }

  @Test fun disabledPreferencesScrubMatchingRemindersAndDigestItemsAndCoverLegacyIds() {
    val raw = """
      {
        "v": 1,
        "reminders": [
          {"id": "${SchoolAssessmentReminderPrefix}S1:v1:2026-12-10", "wall": "2026-12-09T18:00", "content": {"channel": "$AgendaChannelId", "title": "Verifica S1"}},
          {"id": "${SchoolHomeworkReminderPrefix}S1:h1:2026-12-10", "wall": "2026-12-09T17:00", "content": {"channel": "$HomeworkChannelId", "title": "Compito S1"}}
        ],
        "deliveries": [],
        "digestEnabled": true,
        "digestTimes": [480],
        "digestChannels": ["compiti", "comunicazioni"],
        "digestQueue": [
          {"id": "homework:S1:h1", "channel": "$HomeworkChannelId", "title": "Compito S1", "thread": "$HomeworkThread", "time": 1500, "sensitive": false},
          {"id": "comm:S1:c1", "channel": "$CommunicationsChannelId", "title": "Circolare S1", "thread": "$CommunicationsThread", "time": 1600, "sensitive": false}
        ]
      }
    """.trimIndent()

    // Solo Compiti spento: rimuove promemoria e riepilogo Compiti, mantiene Verifiche e Comunicazioni.
    val disabledHomework = disabledChannelIdsFor(NotificationPreferences(enabled = true, homework = false))
    assertEquals(setOf(HomeworkChannelId), disabledHomework)
    val scrubbedHomework = scrubFluidNotifyJsonForPurge(
      rawJson = raw,
      loggedOut = false,
      clearedAtMillis = 0L,
      purgedStudents = emptySet(),
      disabledChannels = disabledHomework,
    )
    assertNotNull(scrubbedHomework)
    assertFalse(scrubbedHomework!!.contains("Compito S1"))
    assertTrue(scrubbedHomework.contains("Verifica S1"))
    assertTrue(scrubbedHomework.contains("Circolare S1"))

    // Interruttore generale spento: rimuove tutti i promemoria e riepiloghi scolastici, conserva digestEnabled.
    val allDisabled = disabledChannelIdsFor(NotificationPreferences(enabled = false))
    val scrubbedAll = scrubFluidNotifyJsonForPurge(
      rawJson = raw,
      loggedOut = false,
      clearedAtMillis = 0L,
      purgedStudents = emptySet(),
      disabledChannels = allDisabled,
    )
    assertNotNull(scrubbedAll)
    assertFalse(scrubbedAll!!.contains("Compito S1"))
    assertFalse(scrubbedAll.contains("Verifica S1"))
    assertFalse(scrubbedAll.contains("Circolare S1"))
    assertTrue(scrubbedAll.contains("\"digestEnabled\":true"))

    // ID storici pre-4.0 (incluso 4100 Compiti, 4200 Comunicazioni, 4300 Assenze, 4400 Voti, 4500/4501 Agenda, 4600 Note, 4700 Orario live).
    assertEquals(listOf(4100), LegacyNotificationIdsByChannel[HomeworkChannelId])
    assertEquals(listOf(4200), LegacyNotificationIdsByChannel[CommunicationsChannelId])
    assertEquals(listOf(4300), LegacyNotificationIdsByChannel[AbsencesChannelId])
    assertEquals(listOf(4400), LegacyNotificationIdsByChannel[GradesChannelId])
    assertEquals(listOf(4500, 4501), LegacyNotificationIdsByChannel[AgendaChannelId])
    assertEquals(listOf(4600), LegacyNotificationIdsByChannel[NotesChannelId])
    assertEquals(listOf(4700), LegacyNotificationIdsByChannel[LiveTimetableChannelId])
  }

  @Test fun shadeCleanupRebuildsMixedDigestInPlaceWithoutCascadeCancellingEnabledChannels() {
    val digestSummary = ShadeNotificationSnapshot(
      tag = "digest", id = 2, channelId = FluidNotifyChannel.DigestId,
      group = FluidNotifyChannel.DigestId, isGroupSummary = true, postTime = 5_000L, whenMillis = 5_000L,
    )
    val homeworkChild = ShadeNotificationSnapshot(
      tag = "msg:hw1", id = 1, channelId = HomeworkChannelId,
      group = FluidNotifyChannel.DigestId, isGroupSummary = false, postTime = 4_000L, whenMillis = 4_000L,
    )
    val commChild = ShadeNotificationSnapshot(
      tag = "msg:c1", id = 1, channelId = CommunicationsChannelId,
      group = FluidNotifyChannel.DigestId, isGroupSummary = false, postTime = 4_500L, whenMillis = 4_500L,
    )

    // Caso 1: Compiti spento con Compiti + Comunicazioni nel riepilogo -> cancella solo Compiti,
    // preserva Comunicazioni e riscrive `fluid.digest` in-place (MAI cancel sul summary!).
    val mixed = planShadeCleanup(
      active = listOf(digestSummary, homeworkChild, commChild),
      disabledChannels = setOf(HomeworkChannelId),
      clearedAtMillis = 0L,
    )
    assertEquals(listOf(homeworkChild), mixed.notificationsToCancel)
    assertTrue(mixed.digestSummariesToCancel.isEmpty())
    assertEquals(1, mixed.digestSummariesToRebuild.size)
    assertEquals(digestSummary, mixed.digestSummariesToRebuild.single().first)
    assertEquals(listOf(commChild), mixed.digestSummariesToRebuild.single().second)

    // Caso 2: l'utente aveva gia' rimosso il figlio Compiti ma il summary misto e' ancora visibile
    // insieme a Comunicazioni -> riscrive comunque il summary in-place con la sola Comunicazione.
    val alreadySwipedChild = planShadeCleanup(
      active = listOf(digestSummary, commChild),
      disabledChannels = setOf(HomeworkChannelId),
      clearedAtMillis = 0L,
    )
    assertTrue(alreadySwipedChild.notificationsToCancel.isEmpty())
    assertTrue(alreadySwipedChild.digestSummariesToCancel.isEmpty())
    assertEquals(listOf(commChild), alreadySwipedChild.digestSummariesToRebuild.single().second)

    // Caso 3: nel riepilogo c'era solo Compiti:
    // - al cold start (`allowCancelEmptyDigestSummary = true`) cancella figlio e summary (nessun post in volo);
    // - a caldo (`allowCancelEmptyDigestSummary = false`) cancella solo il figlio e NON cancella il
    //   summary per evitare qualsiasi cancellazione a cascata di un nuovo figlio abilitato in coda in NMS.
    val onlyDisabledColdStart = planShadeCleanup(
      active = listOf(digestSummary, homeworkChild),
      disabledChannels = setOf(HomeworkChannelId),
      clearedAtMillis = 0L,
      allowCancelEmptyDigestSummary = true,
    )
    assertEquals(listOf(homeworkChild), onlyDisabledColdStart.notificationsToCancel)
    assertEquals(listOf(digestSummary), onlyDisabledColdStart.digestSummariesToCancel)
    assertTrue(onlyDisabledColdStart.digestSummariesToRebuild.isEmpty())

    val onlyDisabledHot = planShadeCleanup(
      active = listOf(digestSummary, homeworkChild),
      disabledChannels = setOf(HomeworkChannelId),
      clearedAtMillis = 0L,
      allowCancelEmptyDigestSummary = false,
    )
    assertEquals(listOf(homeworkChild), onlyDisabledHot.notificationsToCancel)
    assertTrue(onlyDisabledHot.digestSummariesToCancel.isEmpty())
    assertTrue(onlyDisabledHot.digestSummariesToRebuild.isEmpty())

    // Fallback su timeout del main thread: cancella subito notifiche standalone/thread del canale
    // spento, ma lascia intatti i figli in `fluid.digest` cosi' `notify.cancelThread()` sul main
    // thread trova `fromDigest` non vuoto e ripulisce anche il riepilogo `fluid.digest`.
    val standaloneHomework = homeworkChild.copy(tag = "msg:hw2", group = "fluid.thread.$HomeworkThread")
    assertTrue(shouldCancelInTimeoutFallback(standaloneHomework, HomeworkChannelId))
    assertFalse(shouldCancelInTimeoutFallback(homeworkChild, HomeworkChannelId))
    assertFalse(shouldCancelInTimeoutFallback(digestSummary, HomeworkChannelId))
    assertFalse(shouldCancelInTimeoutFallback(commChild, HomeworkChannelId))

    // Caso 4: spegnere Orario live non tocca il riepilogo `fluid.digest`.
    val liveOnly = planShadeCleanup(
      active = listOf(digestSummary, commChild),
      disabledChannels = setOf(LiveTimetableChannelId),
      clearedAtMillis = 0L,
    )
    assertTrue(liveOnly.notificationsToCancel.isEmpty())
    assertTrue(liveOnly.digestSummariesToCancel.isEmpty())
    assertTrue(liveOnly.digestSummariesToRebuild.isEmpty())

    // Caso 5: notifica pre-logout cancellata, notifica post-logout conservata nel summary ricostruito.
    val preLogoutChild = homeworkChild.copy(channelId = CommunicationsChannelId, postTime = 1_000L, whenMillis = 1_000L)
    val postLogoutPlan = planShadeCleanup(
      active = listOf(digestSummary, preLogoutChild, commChild),
      disabledChannels = emptySet(),
      clearedAtMillis = 2_000L,
    )
    assertEquals(listOf(preLogoutChild), postLogoutPlan.notificationsToCancel)
    assertTrue(postLogoutPlan.digestSummariesToCancel.isEmpty())
    assertEquals(listOf(commChild), postLogoutPlan.digestSummariesToRebuild.single().second)

    // Sensibilita' nella ricostruzione in-place: Compiti e Comunicazioni non sensibili mantengono
    // le anteprime (anche col valore predefinito Android `VISIBILITY_PRIVATE`), mentre Voti/Note/
    // Assenze o flag esplicito `fluid.notify.sensitive`/`publicVersion` restano oscurati.
    assertFalse(isSensitiveShadeNotification(extraSensitive = false, hasPublicVersion = false, channelId = HomeworkChannelId))
    assertFalse(isSensitiveShadeNotification(extraSensitive = false, hasPublicVersion = false, channelId = CommunicationsChannelId))
    assertTrue(isSensitiveShadeNotification(extraSensitive = false, hasPublicVersion = false, channelId = GradesChannelId))
    assertTrue(isSensitiveShadeNotification(extraSensitive = false, hasPublicVersion = false, channelId = NotesChannelId))
    assertTrue(isSensitiveShadeNotification(extraSensitive = true, hasPublicVersion = false, channelId = CommunicationsChannelId))
    assertTrue(isSensitiveShadeNotification(extraSensitive = false, hasPublicVersion = true, channelId = HomeworkChannelId))

    // Guardia di ricostruzione contro logout / clearAll concorrenti: mai ripubblicare se `loggedOut`
    // o se la generazione di pulizia e' avanzata rispetto all'inizio dello spegnimento categoria.
    assertTrue(shouldAllowDigestSummaryRebuild(loggedOut = false, currentClearGeneration = 3L, expectedClearGeneration = 3L))
    assertFalse(shouldAllowDigestSummaryRebuild(loggedOut = true, currentClearGeneration = 3L, expectedClearGeneration = 3L))
    assertFalse(shouldAllowDigestSummaryRebuild(loggedOut = false, currentClearGeneration = 4L, expectedClearGeneration = 3L))

    // Sweep post-cancelAll: deve superare la finestra del rate-gate (`RateWindowMs = 1_000 ms`).
    assertTrue(DigestGateSweepDelaysMs.max() > 1_000L)

    // Generazione di canale e sessione:
    // - una sync su sessione gia' attiva (`logged_out = false`) NON invalida uno sweep pendente;
    // - un nuovo accesso da `logged_out = true` o `markSchoolNotificationsEnabled()` / `markSchoolChannelEnabled()`
    //   avanzano la generazione invalidando vecchie lambda o sweep rimasti accodati dopo timeout.
    val activePrefs = mockk<SharedPreferences>(relaxed = true)
    every { activePrefs.getBoolean("logged_out", false) } returns false
    every { activePrefs.getStringSet("purged_students", emptySet()) } returns emptySet()
    val loggedOutPrefs = mockk<SharedPreferences>(relaxed = true)
    every { loggedOutPrefs.getBoolean("logged_out", false) } returns true
    every { loggedOutPrefs.getStringSet("purged_students", emptySet()) } returns emptySet()
    val activeCtx = mockk<Context>(relaxed = true)
    every { activeCtx.applicationContext } returns activeCtx
    every { activeCtx.getSharedPreferences(any(), any()) } returns activePrefs
    val loggedOutCtx = mockk<Context>(relaxed = true)
    every { loggedOutCtx.applicationContext } returns loggedOutCtx
    every { loggedOutCtx.getSharedPreferences(any(), any()) } returns loggedOutPrefs

    val genBeforeSync = currentShadeClearGenerationForTest()
    val chGenBefore = currentChannelGenerationForTest(HomeworkChannelId)
    markSchoolNotificationSessionActive(activeCtx, "S1")
    assertEquals(genBeforeSync, currentShadeClearGenerationForTest())
    assertTrue(isGlobalClearStillValid(genBeforeSync))
    assertTrue(isChannelCancelStillValid(HomeworkChannelId, chGenBefore))

    markSchoolNotificationSessionActive(loggedOutCtx, "S1")
    assertFalse(isGlobalClearStillValid(genBeforeSync))
    // L'avanzamento di `shadeClearGeneration` (es. invio di Voti o login) NON fa mai saltare il
    // `cancelThread` in coda di Compiti: solo una riattivazione o invio di Compiti lo invalida.
    assertTrue(isChannelCancelStillValid(HomeworkChannelId, chGenBefore))

    val genAfterLogin = currentShadeClearGenerationForTest()
    val chGenAfterLogin = currentChannelGenerationForTest(HomeworkChannelId)
    // Riattivare un altro canale (Voti) non invalida il `cancelThread` di Compiti.
    markSchoolChannelEnabled(GradesChannelId)
    assertTrue(isChannelCancelStillValid(HomeworkChannelId, chGenAfterLogin))
    assertTrue(isGlobalClearStillValid(genAfterLogin))
    // Riattivare Compiti invalida la pulizia di Compiti senza invalidare uno sweep globale.
    markSchoolChannelEnabled(HomeworkChannelId)
    assertFalse(isChannelCancelStillValid(HomeworkChannelId, chGenAfterLogin))
    assertTrue(isGlobalClearStillValid(genAfterLogin))
    // Riattivare il master switch invalida anche lo sweep globale.
    markSchoolNotificationsEnabled()
    assertFalse(isGlobalClearStillValid(genAfterLogin))
  }

  @Test fun deliveryLockIsReentrantWithinSameCoroutineAndSerializesConcurrentCallers() = runBlocking {
    val enteredOuter = CompletableDeferred<Unit>()
    val releaseOuter = CompletableDeferred<Unit>()
    val events = mutableListOf<String>()

    val first = async {
      withSchoolNotificationDeliveryLock {
        events += "outer-start"
        withSchoolNotificationDeliveryLock {
          events += "nested-reentrant"
        }
        enteredOuter.complete(Unit)
        releaseOuter.await()
        events += "outer-end"
      }
    }
    enteredOuter.await()
    val second = async {
      withSchoolNotificationDeliveryLock {
        events += "second-after-outer"
      }
    }
    // Libera il primo chiamante: il secondo non deve essersi inserito prima della fine.
    releaseOuter.complete(Unit)
    first.await()
    second.await()
    assertEquals(listOf("outer-start", "nested-reentrant", "outer-end", "second-after-outer"), events)
  }

  @Test fun installFailsClosedWhenPurgeCannotDeleteUnreadableStoreAndProductionRetryScrubsNewlyDisabledChannels() {
    val tempDir = Files.createTempDirectory("cv-notify-purge-test").toFile()
    val prefs = mockk<SharedPreferences>(relaxed = true)
    every { prefs.getBoolean(any(), any()) } returns false
    every { prefs.getLong(any(), any()) } returns 0L
    every { prefs.getStringSet(any(), any()) } returns emptySet()
    val context = mockk<Context>(relaxed = true)
    every { context.applicationContext } returns context
    every { context.noBackupFilesDir } returns tempDir
    every { context.getSharedPreferences(any(), any()) } returns prefs

    try {
      // Caso 1: `fluid_notify.json` non eliminabile ne' sovrascrivibile (directory non vuota) ->
      // fail-closed: installSchoolNotifications ritorna null senza installare FluidNotify,
      // schoolNotifyCenter resta null e postSchoolMessages fallisce.
      val blockerDir = File(tempDir, "fluid_notify.json").apply { mkdirs() }
      val blockerChild = File(blockerDir, "keep").apply { writeText("locked") }
      assertNull(installSchoolNotifications(context = context, signedOutOnDisk = true))
      assertNull(schoolNotifyCenter(context = context, studentId = "S1"))
      val postResult = postSchoolMessages(
        context = context,
        messages = listOf(FluidNotifyMessage(id = "m1", channel = GradesChannelId, title = "Voto", text = "8")),
      )
      assertTrue(postResult.isFailure)

      // Disabilitare una categoria o tutte le categorie mentre la guardia e' attiva aggiorna
      // `disabledChannels` PRIMA del retry.
      cancelSchoolChannelNotifications(context = context, channelId = HomeworkChannelId)
      assertTrue(HomeworkChannelId in pendingUnpurgedDisabledChannelsForTest())
      cancelAllSchoolNotifications(context = context)
      assertTrue(GradesChannelId in pendingUnpurgedDisabledChannelsForTest())
      assertTrue(AgendaChannelId in pendingUnpurgedDisabledChannelsForTest())
      assertTrue(shouldCancelDigestSummaryForChannel(HomeworkChannelId))
      assertFalse(shouldCancelDigestSummaryForChannel(LiveTimetableChannelId))
      assertFalse(shouldCancelDigestSummaryForChannel(TestChannelId))

      // Ripulisci la directory di blocco e verifica il caso 2: schema sconosciuto eliminabile ->
      // il file stantio viene rimosso e purgeStaleFluidNotifyFileBeforeInstall ritorna true.
      blockerChild.delete()
      blockerDir.delete()
      val unknownSchema = File(tempDir, "fluid_notify.json").apply { writeText("""{"v":99}""") }
      assertTrue(purgeStaleFluidNotifyFileBeforeInstall(context = context, signedOutOnDisk = true))
      assertFalse(unknownSchema.exists())

      // Caso 3: percorso di retry reale (`ensureSchoolNotificationsInstalled`) dopo fallimento
      // iniziale + `cancelSchoolChannelNotifications(HomeworkChannelId)` mentre il disco si sblocca:
      // il purge serializzato dentro `ensureSchoolNotificationsInstalled` deve usare il set aggiornato
      // `{voti, compiti}` e riscrivere il file rimuovendo Compiti PRIMA di `FluidNotify.install()`.
      resetUnpurgedStartupContextForTest()
      val blockerDir2 = File(tempDir, "fluid_notify.json").apply { mkdirs() }
      val blockerChild2 = File(blockerDir2, "keep").apply { writeText("locked") }
      assertNull(installSchoolNotifications(context = context, disabledChannels = setOf(GradesChannelId)))
      blockerChild2.delete()
      blockerDir2.delete()
      val liveStoreFile = File(tempDir, "fluid_notify.json").apply {
        writeText(
          """
            {
              "v": 1,
              "reminders": [
                {"id": "${SchoolHomeworkReminderPrefix}S1:h1:2026-12-10", "wall": "2026-12-09T17:00", "content": {"channel": "$HomeworkChannelId", "title": "Compito S1"}},
                {"id": "${SchoolAssessmentReminderPrefix}S1:v1:2026-12-10", "wall": "2026-12-09T18:00", "content": {"channel": "$AgendaChannelId", "title": "Verifica S1"}}
              ],
              "deliveries": [],
              "digestEnabled": true,
              "digestTimes": [480],
              "digestChannels": ["compiti"],
              "digestQueue": [
                {"id": "hw:S1:h1", "channel": "$HomeworkChannelId", "title": "Compito S1", "thread": "$HomeworkThread", "time": 1000, "sensitive": false}
              ]
            }
          """.trimIndent(),
        )
      }
      cancelSchoolChannelNotifications(context = context, channelId = HomeworkChannelId)
      // Invoca il percorso di produzione reale `ensureSchoolNotificationsInstalled(context)`:
      // in JVM pura `FluidNotify.install` puo' fallire dopo il purge per assenza di Looper Android,
      // ma il file su disco e' gia' stato riscritto e ripulito atomicamente sotto `StartupGuardLock`
      // PRIMA che `FluidNotify.install()` venga chiamato.
      runCatching { ensureSchoolNotificationsInstalled(context) }
      val rewritten = liveStoreFile.readText()
      assertFalse(rewritten.contains("Compito S1"))
      assertTrue(rewritten.contains("Verifica S1"))
      assertTrue(pendingUnpurgedDisabledChannelsForTest().isEmpty())
    } finally {
      resetUnpurgedStartupContextForTest()
      tempDir.deleteRecursively()
    }
  }
}
