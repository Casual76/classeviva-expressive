package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncTest.FakeDeviceStorage
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideEntity
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventEntity
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionEntity
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalEntity
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.fluidengine.account.AppKeyResult
import dev.antigravity.fluidengine.sync.InMemorySyncStore
import dev.antigravity.fluidengine.sync.MemorySyncRelay
import dev.antigravity.fluidengine.sync.SyncFailure
import dev.antigravity.fluidengine.sync.SyncPushBatch
import dev.antigravity.fluidengine.sync.SyncPushChange
import dev.antigravity.fluidengine.sync.SyncRelayException
import dev.antigravity.fluidengine.sync.SyncResolution
import dev.antigravity.fluidengine.sync.SyncScheduler
import dev.antigravity.fluidengine.sync.SyncSealedPayload
import dev.antigravity.fluidengine.sync.SyncSpaceId
import dev.antigravity.fluidengine.sync.SyncStore
import dev.antigravity.fluidengine.sync.SyncStoreTransaction
import dev.antigravity.fluidengine.sync.testing.FakeSyncRelay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Il registro su «disco», che muore dopo [transactionsLeft] transazioni: il processo ucciso a metà. */
internal class KillableStore(private val disk: SyncStore) : SyncStore {
  var transactionsLeft = Int.MAX_VALUE

  override fun <T> transaction(block: SyncStoreTransaction.() -> T): T {
    if (transactionsLeft <= 0) throw SyncRelayException(SyncFailure.Rejected("killed"))
    transactionsLeft--
    return disk.transaction(block)
  }
}

/**
 * Il primo collegamento all'Account Pampa con dati già sul telefono: due dispositivi finti davanti allo stesso relay.
 * «Dal lavoro» vuol dire come `FluidSyncWorker`: solo `fluidSync.syncAll()`, senza toccare «Sincronizza ora».
 */
class UserLocalFirstLinkTest {
  private val harness = UserLocalSyncTest()
  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
  private var now = Start
  private var colorReads = 0
  private val account = MemorySyncRelay(now = { now })

  private inner class Device(
    private val node: String,
    relay: MemorySyncRelay = account,
    private val clockSkew: Long = 0L,
    private val scheduler: SyncScheduler = SyncScheduler.None,
    private val key: () -> AppKeyResult = { AppKeyResult.Ok(current = 1, keys = mapOf(1 to ByteArray(32) { (it + 17).toByte() })) },
  ) {
    val storage = FakeDeviceStorage(Student)
    val network = FakeSyncRelay(relay)
    private var disk = InMemorySyncStore()
    lateinit var store: KillableStore
    lateinit var sync: UserLocalSyncController

    init {
      start()
    }

    /** Un processo nuovo sullo stesso registro e sugli stessi dati. */
    fun start() {
      sync = harness.newController(
        device = storage,
        relay = network,
        node = node,
        clock = { now + clockSkew },
        keyResult = { key() },
        scheduler = scheduler,
        storeFactoryOverride = { rotate ->
          if (rotate) disk = InMemorySyncStore()
          KillableStore(disk).also { store = it }
        },
      )
    }

    /** Il registro com'era prima che esistesse il primo collegamento. */
    fun forgetTheLink() = disk.transaction {
      UserLocalSyncSpaces.All.forEach { putMeta(it.value, "app_first_link_v1_$Student", null) }
    }

    suspend fun tap() = assertNull(sync.syncNow().failure)

    suspend fun worker() = assertNull(sync.fluidSync.syncAll().failure)

    suspend fun link(byWorker: Boolean) = if (byWorker) worker() else tap()

    /** Uscita e nuovo accesso a ClasseViva: Room perde eventi e orario, tiene obiettivi e categorie. */
    suspend fun relogin(studentId: String = Student) {
      storage.sessionStore.clear()
      storage.customEvents.clear()
      storage.templates.clear()
      storage.homeworkCompletions.clear()
      sync.onClassevivaAccountCleared()
      storage.sessionStore.writeSession(UserSession("tok", studentId, "student-$studentId", StudentProfile(id = studentId)))
    }

    fun goal(value: Double, at: Long, subject: String = "MATEMATICA", student: String = Student) {
      val id = "$student::$subject::Q1"
      storage.subjectGoals[id] = SubjectGoalEntity(id, student, subject, "Q1", value, at)
    }

    fun category(value: AgendaCategory, at: Long) {
      storage.categoryOverrides["$Student|$Year|ag-1"] = AgendaCategoryOverrideEntity(Student, Year, "ag-1", value.name, at)
    }

    fun done(value: Boolean, at: Long) {
      storage.homeworkCompletions["$Student|$Year|hw-1"] = HomeworkCompletionEntity(Student, Year, "hw-1", value, at)
    }

    fun event(title: String, id: String = "ev-1", description: String = "Capitolo 1", time: String? = "15:30") {
      val event = CustomEvent(id, title, description, "STORIA", "2026-12-10", time, AgendaCategory.EVENT, "2026-11-01T10:00")
      storage.customEvents[id] = CustomEventEntity(id, json.encodeToString(event), event.date, event.time, event.createdAt)
    }

    fun slot(room: String, samples: Int = 3, fingerprint: String = "1:09:00") {
      val slot = TemplateSlot(1, "09:00", "10:00", 60, "FISICA", room = room, sampleCount = samples, confirmed = true)
      val before = storage.templates[Year]?.manualOverrides.orEmpty()
      storage.templates[Year] = TimetableTemplate(manualOverrides = before + (fingerprint to slot))
    }

    fun color(argb: Int, subject: String = "matematica") {
      storage.currentSettings = storage.currentSettings.copy(subjectColors = storage.currentSettings.subjectColors + (subject to argb))
    }

    fun notifications(value: NotificationPreferences, periodic: Boolean = true) {
      storage.currentSettings = storage.currentSettings.copy(notificationPreferences = value, periodicSyncEnabled = periodic)
    }

    fun goalValue(subject: String = "MATEMATICA") = storage.subjectGoals["$Student::$subject::Q1"]?.targetAverage
    fun categoryValue() = storage.categoryOverrides["$Student|$Year|ag-1"]?.category
    fun doneValue() = storage.homeworkCompletions["$Student|$Year|hw-1"]?.done
    fun eventTitles() = storage.customEvents.values.map { json.decodeFromString<CustomEvent>(it.payload).title }.sorted()
    fun room(fingerprint: String = "1:09:00") = storage.templates[Year]?.manualOverrides?.get(fingerprint)?.room
    fun colorValue(subject: String = "matematica") = storage.currentSettings.subjectColors[subject]

    suspend fun conflicts(): List<UserSyncConflictItem> = sync.uiState.first().conflicts

    suspend fun conflict(space: SyncSpaceId): UserSyncConflictItem = conflicts().single { it.spaceId == space }

    /** Sceglie, come il foglio: [local] tiene la versione messa da parte su questo dispositivo, altrimenti quella attuale. */
    suspend fun choose(space: SyncSpaceId, local: Boolean): SyncResolution {
      val conflict = conflict(space)
      return sync.resolveConflict(
        conflict,
        keep = listOf(conflict.versions.single { it.current != local }.revision),
        shown = conflict.versions.map { it.revision },
      )
    }

    /** Una riga per ognuna delle 7 raccolte, tutte con la stessa data dove la data c'è. */
    fun fillEverything(mark: Int, at: Long) {
      goal(mark.toDouble(), at)
      category(if (mark % 2 == 0) AgendaCategory.HOMEWORK else AgendaCategory.ASSESSMENT, at)
      done(mark % 2 == 0, at)
      event("Evento $mark")
      slot("Aula $mark")
      color(mark)
      notifications(NotificationPreferences(grades = false))
    }
  }

  private fun rowsPerSpace(): Map<SyncSpaceId, Int> = UserLocalSyncSpaces.All.associateWith { account.rows(it).size }

  // --- Dati con una data: vince la modifica più nuova, chiunque arrivi prima --------------------------------------

  @Test
  fun olderLocalDataNeverCoversNewerRelayData() = runTest {
    for (byWorker in listOf(true, false)) {
      val first = Device("a$byWorker")
      first.goal(9.0, at = Start + 5_000)
      first.category(AgendaCategory.ASSESSMENT, at = Start + 5_000)
      first.done(true, at = Start + 5_000)
      now = Start + 60_000
      first.link(byWorker)

      val second = Device("b$byWorker")
      second.goal(6.0, at = Start + 1_000)
      second.category(AgendaCategory.HOMEWORK, at = Start + 1_000)
      second.done(false, at = Start + 1_000)
      now = Start + 120_000
      second.link(byWorker)
      first.link(byWorker)

      for (device in listOf(first, second)) {
        assertEquals("lavoro=$byWorker", 9.0, device.goalValue()!!, 0.0)
        assertEquals("lavoro=$byWorker", AgendaCategory.ASSESSMENT.name, device.categoryValue())
        assertEquals("lavoro=$byWorker", true, device.doneValue())
        assertTrue(device.conflicts().isEmpty())
      }
    }
  }

  @Test
  fun newerLocalDataSurvivesEvenWhenTheWorkerRunsFirst() = runTest {
    for (byWorker in listOf(true, false)) {
      val first = Device("c$byWorker")
      first.goal(6.0, at = Start + 1_000)
      first.category(AgendaCategory.HOMEWORK, at = Start + 1_000)
      first.done(false, at = Start + 1_000)
      now = Start + 60_000
      first.link(byWorker)

      // La modifica del secondo è più nuova della prima, ma più vecchia del momento in cui la prima è partita.
      val second = Device("d$byWorker")
      second.goal(9.0, at = Start + 5_000)
      second.category(AgendaCategory.ASSESSMENT, at = Start + 5_000)
      second.done(true, at = Start + 5_000)
      now = Start + 120_000
      second.link(byWorker)
      first.link(byWorker)

      for (device in listOf(first, second)) {
        assertEquals("lavoro=$byWorker", 9.0, device.goalValue()!!, 0.0)
        assertEquals("lavoro=$byWorker", AgendaCategory.ASSESSMENT.name, device.categoryValue())
        assertEquals("lavoro=$byWorker", true, device.doneValue())
      }
    }
  }

  @Test
  fun seededDataKeepsItsOwnDateAgainstAnOfflineEditOfAnotherDevice() = runTest {
    val linked = Device("already_linked")
    linked.goal(7.0, at = Start)
    linked.tap()

    // Un dispositivo già collegato cambia l'obiettivo senza rete.
    linked.network.online = false
    now = Start + 50_000
    linked.goal(9.0, at = now)
    linked.sync.onSubjectGoalSaved(Student, "MATEMATICA", "Q1", 9.0)

    // Intanto si collega un telefono con un obiettivo più vecchio di quello, ma più nuovo di quello sul relay.
    val late = Device("late_link")
    late.goal(6.0, at = Start + 20_000)
    now = Start + 90_000
    late.tap()

    linked.network.online = true
    now = Start + 120_000
    linked.tap()
    late.tap()
    assertEquals(9.0, linked.goalValue()!!, 0.0)
    assertEquals(9.0, late.goalValue()!!, 0.0)
  }

  @Test
  fun newerRemoteDeletionStaysDeletedAndOlderOneDoesNotRemoveANewerEdit() = runTest {
    val first = Device("del_a")
    first.goal(7.0, at = Start, subject = "STORIA")
    first.goal(7.0, at = Start, subject = "FISICA")
    first.done(true, at = Start)
    first.tap()
    now = Start + 50_000
    first.storage.subjectGoals.clear()
    first.storage.homeworkCompletions.clear()
    first.sync.onSubjectGoalDeleted(Student, "STORIA", "Q1")
    first.sync.onSubjectGoalDeleted(Student, "FISICA", "Q1")
    first.sync.onHomeworkCompletionDeleted(Student, Year, "hw-1")
    first.tap()

    val second = Device("del_b")
    second.goal(6.0, at = Start + 10_000, subject = "STORIA")
    second.goal(9.0, at = Start + 80_000, subject = "FISICA")
    second.done(false, at = Start + 10_000)
    now = Start + 100_000
    second.worker()
    first.tap()

    for (device in listOf(first, second)) {
      assertNull(device.goalValue("STORIA"))
      assertEquals(9.0, device.goalValue("FISICA")!!, 0.0)
      assertNull(device.doneValue())
    }
  }

  @Test
  fun reLoginWithOldRoomDataNeverCoversWhatChangedInTheMeantime() = runTest {
    val phone = Device("relogin_a")
    phone.goal(6.0, at = Start)
    phone.category(AgendaCategory.HOMEWORK, at = Start)
    phone.tap()
    val tablet = Device("relogin_b")
    tablet.tap()

    phone.relogin()
    now = Start + 50_000
    tablet.goal(9.0, at = now)
    tablet.sync.onSubjectGoalSaved(Student, "MATEMATICA", "Q1", 9.0)
    tablet.category(AgendaCategory.ASSESSMENT, at = now)
    tablet.sync.onAgendaCategoryOverrideSaved(Student, Year, "ag-1", AgendaCategory.ASSESSMENT)
    tablet.tap()

    now = Start + 100_000
    phone.tap()
    tablet.tap()
    for (device in listOf(phone, tablet)) {
      assertEquals(9.0, device.goalValue()!!, 0.0)
      assertEquals(AgendaCategory.ASSESSMENT.name, device.categoryValue())
    }
  }

  @Test
  fun datesFromAPhoneWithTheClockAheadAreCorrectedWithTheRelayTime() = runTest {
    val good = Device("clock_ok")
    now = Start + 2 * Hour
    good.goal(9.0, at = now)
    good.tap()

    // Tre ore avanti: l'obiettivo è di un'ora fa, ma il telefono ha scritto «fra due ore».
    now = Start + 3 * Hour
    val ahead = Device("clock_ahead", clockSkew = 3 * Hour)
    ahead.goal(6.0, at = Start + Hour + 3 * Hour)
    ahead.goal(8.0, at = Start + Hour + 3 * Hour, subject = "ARTE")
    ahead.worker()
    good.tap()
    assertEquals(9.0, good.goalValue()!!, 0.0)
    assertEquals(9.0, ahead.goalValue()!!, 0.0)

    // E ciò che è partito non porta date del futuro: una modifica fatta dopo vince.
    now += 60_000
    good.goal(5.0, at = now, subject = "ARTE")
    good.sync.onSubjectGoalSaved(Student, "ARTE", "Q1", 5.0)
    good.tap()
    ahead.tap()
    assertEquals(5.0, ahead.goalValue("ARTE")!!, 0.0)
  }

  @Test
  fun datesFromAPhoneWithTheClockBehindAreCorrectedWithTheRelayTime() = runTest {
    // Sei ore indietro: l'obiettivo è di un'ora fa, ma il telefono ha scritto «sette ore fa».
    now = Start + 10 * Hour
    val behind = Device("clock_behind", clockSkew = -6 * Hour)
    behind.goal(9.0, at = now - 7 * Hour)
    behind.worker()

    // Chi si collega dopo con un obiettivo di quattro ore fa non lo copre.
    val late = Device("clock_late")
    late.goal(6.0, at = now - 4 * Hour)
    late.worker()
    behind.tap()
    for (device in listOf(behind, late)) assertEquals(9.0, device.goalValue()!!, 0.0)
  }

  @Test
  fun aChangeMadeBeforeTheFirstSyncWithTheClockBehindIsNotLostInSilence() = runTest {
    now = Start + 10 * Hour
    val other = Device("behind_other")
    other.goal(6.0, at = now - Hour)
    other.tap()

    // Account già collegato, primo giro non ancora fatto: nel registro la modifica porta l'ora sbagliata del telefono.
    val behind = Device("behind_phone", clockSkew = -6 * Hour)
    behind.goal(9.0, at = now - 6 * Hour)
    behind.sync.onSubjectGoalSaved(Student, "MATEMATICA", "Q1", 9.0)
    behind.worker()
    assertTrue(behind.conflict(UserLocalSyncSpaces.SubjectGoals).versions.any { "9,0" in it.text })
    assertTrue(behind.choose(UserLocalSyncSpaces.SubjectGoals, local = true) is SyncResolution.Resolved)
    behind.tap()
    other.tap()
    for (device in listOf(behind, other)) assertEquals(9.0, device.goalValue()!!, 0.0)
  }

  // --- Dati senza data: si chiede, e nessuna delle due versioni si perde ------------------------------------------

  @Test
  fun undatedDifferencesAreAskedAndTheLocalVersionStaysRecoverable() = runTest {
    for (byWorker in listOf(true, false)) for (keepLocal in listOf(true, false)) {
      val label = "lavoro=$byWorker locale=$keepLocal"
      val relay = MemorySyncRelay(now = { now })
      val first = Device("e$byWorker$keepLocal", relay)
      val second = Device("f$byWorker$keepLocal", relay)
      first.event("Ripasso")
      first.slot("Lab 1")
      first.color(0xFF2F6FDE.toInt())
      first.notifications(NotificationPreferences(grades = false))
      first.sync.onNotificationPreferencesChanged(
        Student, NotificationPreferences(notes = true), true, setOf(NotificationPreferenceSyncField.NOTES),
      )
      first.tap()

      second.event("Ripasso di storia")
      second.slot("Lab 2")
      second.color(0xFFD9534F.toInt())
      second.notifications(NotificationPreferences(notes = false))
      now += 60_000
      second.link(byWorker)

      // Intanto vale la versione dell'account, quella di questo telefono è da parte.
      assertEquals(label, listOf("Ripasso"), second.eventTitles())
      assertEquals(label, "Lab 1", second.room())
      assertEquals(label, 0xFF2F6FDE.toInt(), second.colorValue())
      assertTrue(label, second.storage.currentSettings.notificationPreferences.notes)
      assertFalse(label, second.storage.currentSettings.notificationPreferences.grades)
      assertEquals(
        label,
        setOf(
          UserLocalSyncSpaces.CustomEvents, UserLocalSyncSpaces.TimetableOverrides,
          UserLocalSyncSpaces.SubjectColors, UserLocalSyncSpaces.NotificationPreferences,
        ),
        second.conflicts().map { it.spaceId }.toSet(),
      )
      assertTrue(label, second.conflict(UserLocalSyncSpaces.CustomEvents).versions.any { "Ripasso di storia" in it.text })
      assertTrue(label, second.conflict(UserLocalSyncSpaces.TimetableOverrides).versions.any { "Lab 2" in it.text })

      // La domanda resta dopo un riavvio e dopo altri giri.
      second.start()
      second.tap()
      assertEquals(label, 4, second.conflicts().size)

      for (space in second.conflicts().map { it.spaceId }) {
        assertTrue(label, second.choose(space, local = keepLocal) is SyncResolution.Resolved)
      }
      assertTrue(label, second.conflicts().isEmpty())
      now += 60_000
      second.tap()
      first.tap()
      for (device in listOf(first, second)) {
        assertEquals(label, listOf(if (keepLocal) "Ripasso di storia" else "Ripasso"), device.eventTitles())
        assertEquals(label, if (keepLocal) "Lab 2" else "Lab 1", device.room())
        assertEquals(label, if (keepLocal) 0xFFD9534F.toInt() else 0xFF2F6FDE.toInt(), device.colorValue())
        assertEquals(label, !keepLocal, device.storage.currentSettings.notificationPreferences.notes)
        assertFalse(label, device.storage.currentSettings.notificationPreferences.grades)
      }
    }
  }

  @Test
  fun undatedItemsThatAreTheSameOrMissingAreNotAsked() = runTest {
    val first = Device("same_a")
    first.event("Ripasso")
    first.slot("Lab 1", samples = 3)
    first.color(0xFF2F6FDE.toInt())
    first.notifications(NotificationPreferences(grades = false))
    first.tap()

    val second = Device("same_b")
    second.event("Ripasso")
    // La stessa correzione d'orario: cambia solo il conto delle lezioni viste, che nessuno sceglie.
    second.slot("Lab 1", samples = 9)
    second.color(0xFF2F6FDE.toInt())
    second.notifications(NotificationPreferences(notes = false))
    now += 60_000
    second.worker()
    first.tap()

    assertTrue(second.conflicts().isEmpty())
    assertTrue(first.conflicts().isEmpty())
    val both = NotificationPreferences(grades = false, notes = false)
    assertEquals(both, first.storage.currentSettings.notificationPreferences)
    assertEquals(both, second.storage.currentSettings.notificationPreferences)
  }

  @Test
  fun undatedItemDeletedElsewhereIsAskedAndKeepingItBringsItBackEverywhere() = runTest {
    val first = Device("undated_del_a")
    first.event("Ripasso")
    first.color(0xFF2F6FDE.toInt())
    first.tap()
    now += 10_000
    first.storage.customEvents.clear()
    first.sync.onCustomEventDeleted(Student, "ev-1")
    first.tap()

    val second = Device("undated_del_b")
    second.event("Ripasso")
    now += 10_000
    second.worker()
    assertTrue(second.eventTitles().isEmpty())
    assertTrue(second.choose(UserLocalSyncSpaces.CustomEvents, local = true) is SyncResolution.Resolved)
    assertEquals(listOf("Ripasso"), second.eventTitles())
    second.tap()
    first.tap()
    assertEquals(listOf("Ripasso"), first.eventTitles())
  }

  @Test
  fun twoVersionsOfAnEventAreNeverMixed() = runTest {
    for ((mine, others) in listOf("aaa" to "zzz", "zzz" to "aaa")) {
      val relay = MemorySyncRelay(now = { now })
      val phone = Device(mine, relay)
      phone.event("Ripasso di storia", time = "10:00")
      val other = Device(others, relay)
      other.event("Ripasso", time = null)
      // L'evento senza ora arriva fra il confronto e l'invio di questo telefono.
      phone.network.beforeCall = {
        if (phone.store.transaction { isLinked(UserLocalSyncSpaces.CustomEvents, Student) }) {
          phone.network.beforeCall = null
          other.tap()
        }
      }
      phone.worker()
      other.tap()
      for (device in listOf(phone, other)) {
        val event = json.decodeFromString<CustomEvent>(device.storage.customEvents.getValue("ev-1").payload)
        assertEquals(mine, "Ripasso" to null, event.title to event.time)
      }
      assertEquals(mine, 1, phone.conflicts().size)
    }
  }

  @Test
  fun anEventThatDiffersOnlyByItsTimeIsAsked() = runTest {
    val first = Device("time_a")
    first.event("Ripasso", time = null)
    first.tap()
    val second = Device("time_b")
    second.event("Ripasso", time = "10:00")
    second.worker()
    assertEquals(1, second.conflicts().size)
    first.tap()
    assertNull(first.storage.customEvents.getValue("ev-1").time)
  }

  @Test
  fun undatedItemOvertakenBeforeItIsSentIsAskedToo() = runTest {
    // Il confronto è fatto, ma la rete cade prima dell'invio; intanto un altro telefono manda il suo, senza data anche lui.
    for (order in listOf("aaa" to "zzz", "zzz" to "aaa")) {
      val relay = MemorySyncRelay(now = { now })
      val phone = Device("${order.first}_phone", relay)
      phone.color(2)
      phone.goal(6.0, at = Start)
      // Raccolta per raccolta si legge e poi si manda: si perde il primo invio dei colori.
      phone.network.beforeCall = {
        if (phone.sync.fluidSync.space(UserLocalSyncSpaces.SubjectColors).state.value.syncing) {
          phone.network.dropRequests = if (colorReads++ == 0) 0 else 1
        }
      }
      colorReads = 0
      assertNotNull(phone.sync.fluidSync.syncAll().failure)
      phone.network.beforeCall = null
      assertTrue(relay.rows(UserLocalSyncSpaces.SubjectColors).isEmpty())

      val other = Device("${order.second}_other", relay)
      other.color(1)
      other.tap()
      phone.start()
      phone.worker()
      other.tap()
      for (device in listOf(phone, other)) assertEquals("Vale quello arrivato prima", 1, device.colorValue())
      assertTrue(other.conflicts().isEmpty())
      assertTrue(phone.conflict(UserLocalSyncSpaces.SubjectColors).versions.any { it.text == "#000002" && !it.current })

      now += 60_000
      phone.choose(UserLocalSyncSpaces.SubjectColors, local = true)
      phone.tap()
      other.tap()
      for (device in listOf(phone, other)) assertEquals(2, device.colorValue())
      assertTrue(phone.conflicts().isEmpty())
    }
  }

  @Test
  fun undatedItemsSentByTwoPhonesInTheSameMomentAreAskedOnce() = runTest {
    // L'altro telefono manda i suoi fra l'ultima lettura di questo e il suo invio.
    for (order in listOf("aaa" to "zzz", "zzz" to "aaa")) {
      val relay = MemorySyncRelay(now = { now })
      val phone = Device("${order.first}_phone", relay)
      phone.event("Ripasso di storia", description = "Capitolo 2")
      phone.color(2)
      val other = Device("${order.second}_other", relay)
      other.event("Ripasso", description = "Capitolo 1")
      other.color(1)
      phone.network.beforeCall = {
        if (phone.store.transaction { isLinked(UserLocalSyncSpaces.CustomEvents, Student) }) {
          phone.network.beforeCall = null
          other.tap()
        }
      }
      phone.worker()
      other.tap()
      for (device in listOf(phone, other)) {
        assertEquals("Vale quello arrivato prima", listOf("Ripasso"), device.eventTitles())
        assertEquals(1, device.colorValue())
      }
      assertTrue(other.conflicts().isEmpty())
      assertEquals(
        setOf(UserLocalSyncSpaces.CustomEvents, UserLocalSyncSpaces.SubjectColors),
        phone.conflicts().map { it.spaceId }.toSet(),
      )
      assertEquals("Una domanda per dato", 2, phone.conflicts().size)
      assertTrue(phone.conflict(UserLocalSyncSpaces.CustomEvents).versions.any { "Capitolo 2" in it.text && !it.current })
    }
  }

  @Test
  fun switchesTurnedBeforeTheFirstSyncTravelWithTheOthersWithoutQuestions() = runTest {
    val phone = Device("switch_phone")
    phone.notifications(NotificationPreferences(grades = false))
    // Con l'account già collegato, ma prima del primo giro.
    phone.notifications(NotificationPreferences(grades = false, notes = false))
    phone.sync.onNotificationPreferencesChanged(
      Student, NotificationPreferences(grades = false, notes = false), true, setOf(NotificationPreferenceSyncField.NOTES),
    )
    phone.worker()
    assertTrue(phone.conflicts().toString(), phone.conflicts().isEmpty())
    val other = Device("switch_other")
    other.worker()
    assertEquals(NotificationPreferences(grades = false, notes = false), other.storage.currentSettings.notificationPreferences)
  }

  @Test
  fun turningASwitchAgainClosesOnlyItsOwnQuestion() = runTest {
    val first = Device("turn_a")
    first.sync.onNotificationPreferencesChanged(
      Student, NotificationPreferences(), true, setOf(NotificationPreferenceSyncField.NOTES, NotificationPreferenceSyncField.GRADES),
    )
    first.tap()
    val second = Device("turn_b")
    second.notifications(NotificationPreferences(notes = false, grades = false))
    now += 60_000
    second.worker()
    val space = UserLocalSyncSpaces.NotificationPreferences
    assertEquals(listOf("Voti: no", "Annotazioni: no"), second.conflict(space).versions.single { !it.current }.text.lines())

    // Spento e riacceso: vale l'ultima scelta, e «no» non è più da proporre.
    for (notes in listOf(false, true)) {
      now += 60_000
      second.notifications(NotificationPreferences(notes = notes))
      second.sync.onNotificationPreferencesChanged(Student, NotificationPreferences(notes = notes), true, setOf(NotificationPreferenceSyncField.NOTES))
    }
    assertEquals("Voti: no", second.conflict(space).versions.single { !it.current }.text)
    second.tap()
    first.tap()
    for (device in listOf(first, second)) assertEquals(NotificationPreferences(), device.storage.currentSettings.notificationPreferences)
  }

  @Test
  fun aSwitchArrivedButNotYetAppliedSurvivesATurnOfAnotherOne() = runTest {
    val phone = Device("arrived_phone")
    val other = Device("arrived_other")
    phone.tap()
    other.tap()
    other.notifications(NotificationPreferences(grades = false))
    other.sync.onNotificationPreferencesChanged(Student, NotificationPreferences(grades = false), true, setOf(NotificationPreferenceSyncField.GRADES))
    now += 60_000
    other.tap()

    // La riga è nel registro, le altre raccolte devono ancora finire: nelle impostazioni non è ancora arrivata.
    phone.sync.fluidSync.space(UserLocalSyncSpaces.NotificationPreferences).sync()
    assertTrue(phone.storage.currentSettings.notificationPreferences.grades)
    phone.notifications(NotificationPreferences(notes = false))
    phone.sync.onNotificationPreferencesChanged(Student, NotificationPreferences(notes = false), true, setOf(NotificationPreferenceSyncField.NOTES))
    now += 60_000
    phone.tap()
    other.tap()
    for (device in listOf(phone, other)) {
      assertEquals(NotificationPreferences(grades = false, notes = false), device.storage.currentSettings.notificationPreferences)
    }
  }

  @Test
  fun bothVersionsOfAnEventCanStayButOnlyOneColor() = runTest {
    val first = Device("both_a")
    first.event("Ripasso")
    first.color(1)
    first.tap()
    val second = Device("both_b")
    second.event("Ripasso di storia")
    second.color(2)
    now += 60_000
    second.worker()

    val color = second.conflict(UserLocalSyncSpaces.SubjectColors)
    val revisions = color.versions.map { it.revision }
    assertFalse(color.canKeepBoth)
    assertTrue(second.sync.resolveConflict(color, revisions, revisions) is SyncResolution.Stale)
    assertEquals(1, second.colorValue())

    val event = second.conflict(UserLocalSyncSpaces.CustomEvents)
    val both = event.versions.map { it.revision }
    assertTrue(second.sync.resolveConflict(event, both, both) is SyncResolution.Resolved)
    second.tap()
    first.tap()
    for (device in listOf(first, second)) assertEquals(listOf("Ripasso", "Ripasso di storia (copia)"), device.eventTitles())
    assertEquals(listOf(UserLocalSyncSpaces.SubjectColors), second.conflicts().map { it.spaceId })
  }

  @Test
  fun aNewChoiceClosesTheQuestion() = runTest {
    val first = Device("again_a")
    first.color(1)
    first.tap()
    val second = Device("again_b")
    second.color(2)
    now += 60_000
    second.worker()
    assertEquals(1, second.conflicts().size)

    now += 60_000
    second.color(3)
    second.sync.onSubjectColorChanged(Student, "matematica", 3)
    assertTrue(second.conflicts().isEmpty())
    second.tap()
    first.tap()
    assertEquals(3, first.colorValue())
    assertTrue(second.conflicts().isEmpty())
  }

  @Test
  fun aColorChangedWhileThisPhoneWasDisconnectedIsAskedWithTwoDistinctVersions() = runTest {
    val phone = Device("disconnected")
    phone.color(1)
    phone.tap()
    // Uscita dall'Account Pampa: il registro si svuota, i colori restano sul telefono e cambiano lì.
    phone.sync.wipeLocalSyncJournal()
    phone.color(2)
    now += 60_000
    phone.worker()

    val versions = phone.conflict(UserLocalSyncSpaces.SubjectColors).versions
    assertEquals("Le due versioni sono partite dallo stesso telefono, senza data", 2, versions.map { it.revision }.toSet().size)
    assertEquals(listOf("#000001", "#000002"), versions.map { it.text })
    phone.choose(UserLocalSyncSpaces.SubjectColors, local = true)
    phone.tap()
    assertEquals(2, phone.colorValue())
  }

  @Test
  fun aJournalFromBeforeThisStepIsComparedOnceWithoutQuestions() = runTest {
    // Un telefono già collegato con la versione di prima: il registro conosce i suoi dati, tranne quelli mai mandati.
    val phone = Device("upgrade")
    phone.color(1)
    phone.goal(7.0, at = Start)
    phone.tap()
    phone.forgetTheLink()
    now += 60_000
    phone.color(5, subject = "storia")
    phone.goal(8.0, at = Start, subject = "LATINO")
    phone.start()
    phone.worker()

    assertTrue(phone.conflicts().isEmpty())
    assertEquals(2, account.rows(UserLocalSyncSpaces.SubjectColors).size)
    assertEquals(2, account.rows(UserLocalSyncSpaces.SubjectGoals).size)
    assertEquals(1, phone.colorValue())
    assertEquals(5, phone.colorValue("storia"))
  }

  // --- Il passaggio ------------------------------------------------------------------------------------------------

  @Test
  fun everythingAlreadyOnThePhoneReachesTheRelayWithoutPressingTheButton() = runTest {
    val phone = Device("no_button_a")
    phone.fillEverything(8, at = Start)
    phone.worker()
    assertEquals(UserLocalSyncSpaces.All.associateWith { 1 }, rowsPerSpace())
    assertEquals(0, phone.sync.fluidSync.overview.value.pending)

    // Ciò che esiste solo sul relay arriva, ciò che esiste solo sull'altro parte.
    val tablet = Device("no_button_b")
    tablet.goal(7.0, at = Start, subject = "LATINO")
    now += 60_000
    tablet.worker()
    phone.worker()
    assertEquals(listOf("Evento 8"), tablet.eventTitles())
    assertEquals("Aula 8", tablet.room())
    assertEquals(8, tablet.colorValue())
    assertEquals(8.0, tablet.goalValue()!!, 0.0)
    assertEquals(true, tablet.doneValue())
    assertEquals(AgendaCategory.HOMEWORK.name, tablet.categoryValue())
    assertFalse(tablet.storage.currentSettings.notificationPreferences.grades)
    assertEquals(7.0, phone.goalValue("LATINO")!!, 0.0)
  }

  @Test
  fun withoutNetworkNothingMovesAndTheLinkHappensLater() = runTest {
    val other = Device("offline_other")
    other.goal(9.0, at = Start + 5_000)
    other.color(1)
    now = Start + 60_000
    other.tap()

    val phone = Device("offline_phone")
    phone.goal(6.0, at = Start)
    phone.color(2)
    phone.network.online = false
    assertNotNull(phone.sync.syncNow().failure)
    phone.sync.materializeFromSpaces()
    assertEquals(6.0, phone.goalValue()!!, 0.0)
    assertEquals(2, phone.colorValue())

    phone.network.online = true
    phone.worker()
    assertEquals(9.0, phone.goalValue()!!, 0.0)
    assertEquals(1, phone.colorValue())
    assertEquals(1, phone.conflicts().size)
  }

  @Test
  fun killedAtAnyPointTheLinkResumesWithoutLosingOrDoubling() = runTest {
    var killedAfter = 0
    while (true) {
      val label = "ucciso dopo $killedAfter transazioni"
      now = Start
      val relay = MemorySyncRelay(now = { now })
      val other = Device("kill_other", relay)
      other.goal(9.0, at = Start + 5_000)
      other.goal(6.0, at = Start + 1_000, subject = "LATINO")
      other.event("Solo di là", id = "ev-2")
      other.color(1)
      now = Start + 60_000
      other.tap()

      val phone = Device("kill_phone", relay)
      phone.goal(6.0, at = Start + 1_000)
      phone.goal(9.0, at = Start + 5_000, subject = "LATINO")
      phone.event("Solo di qua")
      phone.slot("Lab 2")
      phone.color(2)
      now = Start + 120_000
      phone.store.transactionsLeft = killedAfter
      val completed = runCatching { phone.sync.fluidSync.syncAll().failure == null }.getOrDefault(false)
      val survived = phone.store.transactionsLeft > 0

      phone.start()
      phone.worker()
      other.tap()
      for (device in listOf(phone, other)) {
        assertEquals(label, 9.0, device.goalValue()!!, 0.0)
        assertEquals(label, 9.0, device.goalValue("LATINO")!!, 0.0)
        assertEquals(label, listOf("Solo di là", "Solo di qua"), device.eventTitles())
        assertEquals(label, "Lab 2", device.room())
        assertEquals(label, 1, device.colorValue())
      }
      assertEquals(label, 2, relay.rows(UserLocalSyncSpaces.CustomEvents).size)
      assertEquals(label, listOf(UserLocalSyncSpaces.SubjectColors), phone.conflicts().map { it.spaceId })
      if (completed && survived) break
      killedAfter++
    }
    assertTrue("La prova deve aver ucciso il processo in più punti", killedAfter > 20)
  }

  @Test
  fun whatTheLinkPutsInTheQueueIsAskedToLeaveEvenIfTheNetworkFallsRightAfter() = runTest {
    var requests = 0
    val phone = Device(
      "queue_phone",
      scheduler = object : SyncScheduler {
        override fun requestSync() {
          requests++
        }
      },
    )
    phone.goal(7.0, at = now - Hour)
    phone.network.beforeCall = {
      if (phone.store.transaction { isLinked(UserLocalSyncSpaces.SubjectGoals, Student) }) phone.network.online = false
    }
    phone.sync.fluidSync.space(UserLocalSyncSpaces.SubjectGoals).sync()
    assertEquals("L'invio non è riuscito", 1, phone.sync.fluidSync.overview.value.pending)
    assertTrue("Qualcuno deve riprovare", requests > 0)
  }

  @Test
  fun whatDidNotFitInTheJournalOfAFullPhoneLeavesAtTheNextSync() = runTest {
    val phone = Device("full_phone")
    phone.goal(6.0, at = Start)
    phone.worker()
    // L'app ha salvato, il registro no: telefono pieno, o app chiusa fra le due scritture.
    now += 60_000
    phone.goal(8.0, at = now)
    phone.event("Interrogazione")
    now += 60_000
    phone.worker()
    val other = Device("full_other")
    other.worker()
    assertEquals(listOf("Interrogazione"), other.eventTitles())
    assertEquals(8.0, other.goalValue()!!, 0.0)

    // Una modifica più nuova dell'altro telefono non si confonde con una rimasta qui.
    now += 60_000
    other.goal(9.0, at = now)
    other.sync.onSubjectGoalSaved(Student, "MATEMATICA", "Q1", 9.0)
    other.worker()
    phone.worker()
    assertEquals(9.0, phone.goalValue()!!, 0.0)
    assertTrue(phone.conflicts().isEmpty())
  }

  @Test
  fun aNewItemLeftBehindDoesNotAskAboutTheOthers() = runTest {
    val phone = Device("left_phone")
    val other = Device("left_other")
    phone.event("Verifica")
    phone.event("Gita", id = "ev-2")
    phone.color(1)
    phone.worker()
    other.worker()
    now += 60_000
    other.event("Verifica di storia")
    other.sync.onCustomEventSaved(Student, json.decodeFromString<CustomEvent>(other.storage.customEvents.getValue("ev-1").payload))
    other.storage.customEvents.remove("ev-2")
    other.sync.onCustomEventDeleted(Student, "ev-2")
    other.color(9)
    other.sync.onSubjectColorChanged(Student, "matematica", 9)
    other.worker()
    // Mai entrati nel registro: la raccolta si confronta di nuovo insieme alle modifiche che arrivano.
    phone.event("Interrogazione", id = "ev-3")
    phone.color(5, subject = "fisica")
    now += 60_000
    phone.worker()
    other.worker()
    for (device in listOf(phone, other)) {
      assertEquals(listOf("Interrogazione", "Verifica di storia"), device.eventTitles())
      assertEquals(listOf(9, 5), listOf(device.colorValue(), device.colorValue("fisica")))
      assertTrue(device.conflicts().isEmpty())
    }
  }

  @Test
  fun killedAtAnyPointTheVersionsSetAsideAreTheSame() = runTest {
    val space = UserLocalSyncSpaces.NotificationPreferences
    var killedAfter = 0
    while (true) {
      val relay = MemorySyncRelay(now = { now })
      val other = Device("aside_other", relay)
      other.sync.onNotificationPreferencesChanged(Student, NotificationPreferences(), true, setOf(NotificationPreferenceSyncField.NOTES))
      other.tap()
      val phone = Device("aside_phone", relay)
      phone.notifications(NotificationPreferences(notes = false, grades = false))
      phone.store.transactionsLeft = killedAfter
      runCatching { phone.sync.fluidSync.space(space).sync() }
      val survived = phone.store.transactionsLeft > 0
      phone.start()
      // Il secondo giro arriva al confronto, ma non all'invio.
      phone.network.beforeCall = { phone.network.online = !phone.store.transaction { isLinked(space, Student) } }
      phone.sync.fluidSync.space(space).sync()
      val aside = phone.store.transaction { readLocalVersions(space, Student) }.values.single().fields
      assertEquals("ucciso dopo $killedAfter", setOf(FieldNotifNotes, FieldNotifGrades), aside.keys - FieldStudentId - FieldRemoved)
      if (survived) break
      killedAfter++
    }
    assertTrue("La prova deve aver ucciso il processo in più punti", killedAfter > 5)
  }

  @Test
  fun remoteValuesNeverReachRoomBeforeTheComparison() = runTest {
    val other = Device("gate_other")
    other.color(1)
    now += 10_000
    other.tap()
    // Una riga che questo telefono non sa aprire, dopo quella buona: il confronto dei colori non può concludersi.
    val key = deriveRecordIdKey(AppKeyResult.Ok(current = 1, keys = mapOf(1 to ByteArray(32) { (it + 17).toByte() })))
    val broken = syncRecordId(key, "sc", Student, "storia")
    account.push(
      UserLocalSyncSpaces.SubjectColors,
      SyncPushBatch("broken", listOf(SyncPushChange(broken, 0, deleted = false, payload = SyncSealedPayload(ByteArray(8), 1)))),
    )

    val phone = Device("gate_phone")
    phone.color(2)
    phone.color(3, subject = "storia")
    assertNotNull(phone.sync.fluidSync.syncAll().failure)
    phone.sync.materializeFromSpaces()
    assertEquals("Il colore locale non è ancora stato confrontato", 2, phone.colorValue())
    assertEquals(3, phone.colorValue("storia"))

    // L'engine mette da parte la riga rovinata dopo tre tentativi: da lì il collegamento va avanti.
    repeat(4) { phone.sync.fluidSync.syncAll() }
    assertEquals(1, phone.colorValue())
    assertEquals(3, phone.colorValue("storia"))
    assertEquals(1, phone.conflicts().size)
  }

  @Test
  fun withoutTheAccountKeyNothingIsWrittenAndTheLinkWaits() = runTest {
    val other = Device("nokey_other")
    other.goal(9.0, at = Start + 5_000)
    now += 10_000
    other.tap()
    var result: AppKeyResult = AppKeyResult.Locked
    val phone = Device("nokey_phone") {
      val current = result
      if (current is AppKeyResult.Ok) AppKeyResult.Ok(1, mapOf(1 to ByteArray(32) { (it + 17).toByte() })) else current
    }
    phone.goal(6.0, at = Start)
    phone.color(2)
    assertNotNull(phone.sync.fluidSync.syncAll().failure)
    phone.sync.materializeFromSpaces()
    assertEquals(6.0, phone.goalValue()!!, 0.0)
    assertTrue(account.rows(UserLocalSyncSpaces.SubjectColors).isEmpty())

    result = AppKeyResult.Ok(1, emptyMap())
    phone.worker()
    assertEquals(9.0, phone.goalValue()!!, 0.0)
    assertEquals(1, account.rows(UserLocalSyncSpaces.SubjectColors).size)
  }

  @Test
  fun withoutTheAccountKeyAnEmptyCollectionWaitsToo() = runTest {
    var hasKey = false
    val phone = Device("nokey_empty") {
      if (hasKey) AppKeyResult.Ok(1, mapOf(1 to ByteArray(32) { (it + 17).toByte() })) else AppKeyResult.NoE2e
    }
    phone.worker()

    // Senza la chiave non entra nel registro: deve partire quando la chiave arriva.
    phone.event("Interrogazione")
    phone.sync.onCustomEventSaved(Student, json.decodeFromString<CustomEvent>(phone.storage.customEvents.getValue("ev-1").payload))
    hasKey = true
    now += 60_000
    phone.worker()
    assertEquals(1, account.rows(UserLocalSyncSpaces.CustomEvents).size)
  }

  @Test
  fun changingStudentHalfwayNeverMixesTheTwo() = runTest {
    // Lo studente cambia a ogni chiamata possibile del primo collegamento.
    for (atCall in 1..8) {
      val label = "cambio alla chiamata $atCall"
      val relay = MemorySyncRelay(now = { now })
      val phone = Device("student_$atCall", relay)
      phone.goal(6.0, at = Start)
      phone.event("Di $Student")
      phone.slot("Lab 1")
      var calls = 0
      phone.network.beforeCall = {
        if (++calls == atCall) phone.relogin(OtherStudent)
      }
      runCatching { phone.sync.fluidSync.syncAll() }
      phone.network.beforeCall = null
      assertTrue(label, calls >= atCall)

      phone.goal(8.0, at = Start, student = OtherStudent)
      now += 60_000
      phone.sync.fluidSync.syncAll()
      phone.sync.materializeFromSpaces()
      assertTrue(label, phone.storage.customEvents.isEmpty())
      assertTrue(label, phone.storage.templates.isEmpty())
      assertEquals(label, setOf(6.0, 8.0), phone.storage.subjectGoals.values.map { it.targetAverage }.toSet())

      // Un secondo telefono dell'altro studente riceve solo il suo.
      val tablet = Device("student_tab_$atCall", relay)
      tablet.relogin(OtherStudent)
      tablet.tap()
      assertTrue(label, tablet.storage.customEvents.isEmpty())
      assertEquals(label, listOf(OtherStudent), tablet.storage.subjectGoals.values.map { it.studentId })
    }
  }

  @Test
  fun anItemDeletedBeforeLinkingComesBackFromTheAccount() = runTest {
    // Prima del collegamento l'app non sa che cosa è stato cancellato: l'elemento torna, non si perde. È scritto qui
    // perché resti una scelta e non una sorpresa.
    val other = Device("predelete_other")
    other.event("Ripasso")
    other.tap()
    val phone = Device("predelete_phone")
    phone.worker()
    assertEquals(listOf("Ripasso"), phone.eventTitles())
  }

  private companion object {
    const val Start = 1_766_000_000_000L
    const val Hour = 3_600_000L
    const val Student = "S12345"
    const val OtherStudent = "S99999"
    const val Year = "2025-2026"
  }
}
