package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.data.repository.SchoolAuthRepository
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideDao
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideEntity
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventDao
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventEntity
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionDao
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionEntity
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalDao
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalEntity
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.fluidengine.account.AccountProfile
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.AppKeyResult
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.TokenResult
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.sync.InMemorySyncStore
import dev.antigravity.fluidengine.sync.MemorySyncRelay
import dev.antigravity.fluidengine.sync.SyncFailure
import dev.antigravity.fluidengine.sync.SyncPullResult
import dev.antigravity.fluidengine.sync.SyncPushBatch
import dev.antigravity.fluidengine.sync.SyncPushChange
import dev.antigravity.fluidengine.sync.SyncPushResult
import dev.antigravity.fluidengine.sync.SyncRelay
import dev.antigravity.fluidengine.sync.SyncRelayException
import dev.antigravity.fluidengine.sync.SyncResolution
import dev.antigravity.fluidengine.sync.SyncScheduler
import dev.antigravity.fluidengine.sync.SyncSealContext
import dev.antigravity.fluidengine.sync.SyncSealException
import dev.antigravity.fluidengine.sync.SyncSealedPayload
import dev.antigravity.fluidengine.sync.SyncSpaceId
import dev.antigravity.fluidengine.sync.SyncStore
import dev.antigravity.fluidengine.sync.SyncStoreTransaction
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserLocalSyncTest {
  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
  private val pampaAccountId = "acct_demo_001"
  private val pampaSignedIn = AccountState.SignedIn(
    AccountProfile(id = pampaAccountId, displayName = "Studente Demo", initials = "SD", recovery = true),
  )
  private val pampaSignedInB = AccountState.SignedIn(
    AccountProfile(id = "acct_demo_002", displayName = "Secondo Account", initials = "SA", recovery = true),
  )
  private val appKeyEpoch1 = ByteArray(32) { index -> (index + 17).toByte() }
  private val otherAccountKey = ByteArray(32) { index -> (index + 91).toByte() }

  internal class FakeDeviceStorage(
    studentId: String = "S12345",
  ) {
    val sessionStore = testSessionStore(
      session = UserSession(
        token = "demo-tok-123",
        studentId = studentId,
        username = "student-$studentId",
        profile = StudentProfile(id = studentId),
      ),
    )
    val customEvents = LinkedHashMap<String, CustomEventEntity>()
    val subjectGoals = LinkedHashMap<String, SubjectGoalEntity>()
    val categoryOverrides = LinkedHashMap<String, AgendaCategoryOverrideEntity>()
    val homeworkCompletions = LinkedHashMap<String, HomeworkCompletionEntity>()
    val templates = LinkedHashMap<String, TimetableTemplate>()
    var currentSettings = AppSettings()

    val customEventDao: CustomEventDao = mockk {
      coEvery { getAll() } answers { customEvents.values.toList() }
      coEvery { getById(any()) } answers { customEvents[firstArg()] }
      coEvery { upsert(any()) } answers { firstArg<CustomEventEntity>().let { customEvents[it.id] = it } }
      coEvery { deleteById(any()) } answers { customEvents.remove(firstArg()) }
    }

    val subjectGoalDao: SubjectGoalDao = mockk {
      coEvery { getAll() } answers { subjectGoals.values.toList() }
      coEvery { upsert(any()) } answers { firstArg<SubjectGoalEntity>().let { subjectGoals[it.id] = it } }
      coEvery { delete(any(), any(), any()) } answers {
        val sid = firstArg<String>()
        val subject = secondArg<String>()
        val period = thirdArg<String?>()
        subjectGoals.remove("$sid::$subject::${period.orEmpty()}")
      }
    }

    val agendaCategoryOverrideDao: AgendaCategoryOverrideDao = mockk {
      coEvery { getByStudent(any()) } answers {
        val sid = firstArg<String>()
        categoryOverrides.values.filter { it.studentId == sid }
      }
      coEvery { upsert(any()) } answers {
        val e = firstArg<AgendaCategoryOverrideEntity>()
        categoryOverrides["${e.studentId}|${e.schoolYearId}|${e.agendaItemId}"] = e
      }
    }

    val homeworkCompletionDao: HomeworkCompletionDao = mockk {
      coEvery { getByStudent(any()) } answers {
        val sid = firstArg<String>()
        homeworkCompletions.values.filter { it.studentId == sid }
      }
      coEvery { upsert(any()) } answers {
        val e = firstArg<HomeworkCompletionEntity>()
        homeworkCompletions["${e.studentId}|${e.schoolYearId}|${e.homeworkId}"] = e
      }
      coEvery { delete(any(), any(), any()) } answers {
        homeworkCompletions.remove("${firstArg<String>()}|${secondArg<String>()}|${thirdArg<String>()}")
      }
    }

    val timetableTemplateStore: TimetableTemplateStore = mockk {
      coEvery { readAllTemplates() } answers { templates.toMap() }
      coEvery { writeOverride(any(), any(), any()) } answers {
        val year = firstArg<String>()
        val fp = secondArg<String>()
        val slot = thirdArg<TemplateSlot>()
        val existing = templates[year] ?: TimetableTemplate()
        templates[year] = existing.copy(manualOverrides = existing.manualOverrides + (fp to slot))
      }
      coEvery { deleteOverride(any(), any()) } answers {
        val year = firstArg<String>()
        val fp = secondArg<String>()
        val existing = templates[year] ?: return@answers
        templates[year] = existing.copy(manualOverrides = existing.manualOverrides - fp)
      }
    }

    val settingsStore: SettingsStore = mockk {
      coEvery { readSettings() } answers { currentSettings }
      coEvery { update(any()) } answers {
        val transform = firstArg<(AppSettings) -> AppSettings>()
        currentSettings = transform(currentSettings)
      }
      every { settings } answers { flowOf(currentSettings) }
    }
  }

  private fun fakeJwtFor(subject: String): String {
    val header = PampaBase64.encode("""{"alg":"EdDSA","typ":"JWT"}""".toByteArray())
    val payload = PampaBase64.encode("""{"sub":"$subject","aud":"sync"}""".toByteArray())
    return "$header.$payload.sig"
  }

  private fun newSealer(
    accountState: () -> AccountState = { pampaSignedIn },
    keyResult: suspend () -> AppKeyResult = { AppKeyResult.Ok(current = 1, keys = mapOf(1 to appKeyEpoch1.copyOf())) },
    liveAccountState: suspend () -> AccountState? = { accountState() },
    onKeysVerified: (suspend (String, ByteArray) -> Unit)? = null,
  ): PampaUserSyncSealer = PampaUserSyncSealer(
    packageName = "dev.antigravity.classevivaexpressive",
    accountStateProvider = accountState,
    liveAccountStateProvider = liveAccountState,
    appKeyProvider = keyResult,
    onKeysVerified = onKeysVerified,
  )

  internal fun newController(
    device: FakeDeviceStorage,
    relay: SyncRelay,
    node: String,
    accountFlow: MutableStateFlow<AccountState> = MutableStateFlow(pampaSignedIn),
    keyResult: suspend () -> AppKeyResult = { AppKeyResult.Ok(current = 1, keys = mapOf(1 to appKeyEpoch1.copyOf())) },
    clock: () -> Long = { 1_760_000_000_000L },
    relayFactoryOverride: ((suspend (String) -> Unit) -> SyncRelay)? = null,
    liveAccountRefresher: (suspend () -> AccountState?)? = null,
    storeFactoryOverride: ((Boolean) -> SyncStore)? = null,
    onWipeExternalStore: (SyncStore) -> Unit = {},
    onNotificationPreferencesMaterialized: suspend (NotificationPreferences, Boolean) -> Unit = { _, _ -> },
    scheduler: SyncScheduler = SyncScheduler.None,
  ): UserLocalSyncController = UserLocalSyncController(
    appContext = null,
    customEventDao = device.customEventDao,
    subjectGoalDao = device.subjectGoalDao,
    agendaCategoryOverrideDao = device.agendaCategoryOverrideDao,
    homeworkCompletionDao = device.homeworkCompletionDao,
    timetableTemplateStore = device.timetableTemplateStore,
    settingsStore = device.settingsStore,
    sessionStore = device.sessionStore,
    json = json,
    accountStateFlow = accountFlow,
    appKeyProvider = keyResult,
    storeFactory = storeFactoryOverride ?: { _ -> InMemorySyncStore() },
    relayFactory = relayFactoryOverride ?: { _ -> relay },
    sealerFactory = { onKeysVerified ->
      newSealer(
        accountState = { accountFlow.value },
        keyResult = keyResult,
        liveAccountState = { if (liveAccountRefresher != null) liveAccountRefresher.invoke() else accountFlow.value },
        onKeysVerified = onKeysVerified,
      )
    },
    nodeProvider = { node },
    scheduler = scheduler,
    dispatcher = Dispatchers.Unconfined,
    wall = clock,
    onWipeExternalStore = onWipeExternalStore,
    liveAccountRefresher = liveAccountRefresher,
    onNotificationPreferencesMaterialized = onNotificationPreferencesMaterialized,
  )

  @Test
  fun twoDevicesConvergeAllFiveUserLocalSpacesAndPropagateDeletionsWithCiphertextOnlyRelay() = runTest {
    val backingRelay = MemorySyncRelay()
    val capturedPushes = mutableListOf<String>()
    val auditingRelay = object : SyncRelay by backingRelay {
      override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch) = backingRelay.push(space, batch).also {
        batch.changes.forEach { change ->
          capturedPushes += change.recordId
          change.payload?.bytes?.let { capturedPushes += it.decodeToString() }
        }
      }
    }

    val devA = FakeDeviceStorage(studentId = "S12345")
    val devB = FakeDeviceStorage(studentId = "S12345")
    var now = 1_760_000_000_000L
    val syncA = newController(devA, auditingRelay, node = "device_a_0000001", clock = { now += 1_000L; now })
    val syncB = newController(devB, auditingRelay, node = "device_b_0000002", clock = { now += 1_000L; now })

    val customEvent = CustomEvent(
      id = "ev-1",
      title = "Ripasso Matematica",
      description = "Equazioni di secondo grado e sistemi lineari",
      date = "2026-12-10",
      time = "15:30",
      subject = "MATEMATICA",
      category = AgendaCategory.ASSESSMENT,
      createdAt = "2026-12-08T10:00:00Z",
    )
    devA.customEvents[customEvent.id] = CustomEventEntity(
      id = customEvent.id,
      payload = json.encodeToString(customEvent),
      date = customEvent.date,
      time = customEvent.time,
      createdAt = customEvent.createdAt,
    )
    syncA.onCustomEventSaved("S12345", customEvent)

    devA.subjectGoals["S12345::MATEMATICA::Q1"] = SubjectGoalEntity("S12345::MATEMATICA::Q1", "S12345", "MATEMATICA", "Q1", 8.5, 100L)
    syncA.onSubjectGoalSaved("S12345", "MATEMATICA", "Q1", 8.5)

    val slot = TemplateSlot(dayOfWeek = 1, time = "09:00", endTime = "10:00", durationMinutes = 60, subject = "FISICA", room = "Lab 2")
    devA.templates["2025-2026"] = TimetableTemplate(manualOverrides = mapOf("mon-2" to slot))
    syncA.onTimetableOverrideSaved("S12345", "2025-2026", "mon-2", slot)

    devA.currentSettings = devA.currentSettings.copy(subjectColors = mapOf("matematica" to 0xFF3366FF.toInt()))
    syncA.onSubjectColorChanged("S12345", "matematica", 0xFF3366FF.toInt())

    devA.categoryOverrides["S12345|2025-2026|ag-99"] = AgendaCategoryOverrideEntity("S12345", "2025-2026", "ag-99", AgendaCategory.HOMEWORK.name, 100L)
    syncA.onAgendaCategoryOverrideSaved("S12345", "2025-2026", "ag-99", AgendaCategory.HOMEWORK)

    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)

    assertEquals(1, devB.customEvents.size)
    assertEquals(customEvent, json.decodeFromString<CustomEvent>(devB.customEvents.getValue("ev-1").payload))
    assertEquals(8.5, devB.subjectGoals.getValue("S12345::MATEMATICA::Q1").targetAverage, 0.001)
    assertEquals(slot, devB.templates.getValue("2025-2026").manualOverrides.getValue("mon-2"))
    assertEquals(0xFF3366FF.toInt(), devB.currentSettings.subjectColors.getValue("matematica"))
    assertEquals(AgendaCategory.HOMEWORK.name, devB.categoryOverrides.getValue("S12345|2025-2026|ag-99").category)

    val wireDump = capturedPushes.joinToString("\n")
    for (forbidden in listOf("S12345", "Ripasso Matematica", "Equazioni", "MATEMATICA", "FISICA", "demo-tok-123", "Lab 2")) {
      assertFalse("Relay payload leaked plaintext '$forbidden'", wireDump.contains(forbidden))
    }

    devB.customEvents.remove("ev-1")
    syncB.onCustomEventDeleted("S12345", "ev-1")
    devB.subjectGoals.remove("S12345::MATEMATICA::Q1")
    syncB.onSubjectGoalDeleted("S12345", "MATEMATICA", "Q1")
    devB.currentSettings = devB.currentSettings.copy(subjectColors = emptyMap())
    syncB.onSubjectColorChanged("S12345", "matematica", null)
    devB.templates["2025-2026"] = TimetableTemplate()
    syncB.onTimetableOverrideDeleted("S12345", "2025-2026", "mon-2")

    assertNull(syncB.syncNow().failure)
    assertNull(syncA.syncNow().failure)

    assertTrue(devA.customEvents.isEmpty())
    assertTrue(devA.subjectGoals.isEmpty())
    assertTrue(devA.currentSettings.subjectColors.isEmpty())
    assertTrue(devA.templates["2025-2026"]?.manualOverrides.orEmpty().isEmpty())

    // Re-creating previously deleted goal, color, and timetable override must converge cleanly.
    val recreatedSlot = slot.copy(room = "Lab 5")
    devA.subjectGoals["S12345::MATEMATICA::Q1"] = SubjectGoalEntity("S12345::MATEMATICA::Q1", "S12345", "MATEMATICA", "Q1", 9.25, 200L)
    syncA.onSubjectGoalSaved("S12345", "MATEMATICA", "Q1", 9.25)
    devA.currentSettings = devA.currentSettings.copy(subjectColors = mapOf("matematica" to 0xFF00AA55.toInt()))
    syncA.onSubjectColorChanged("S12345", "matematica", 0xFF00AA55.toInt())
    devA.templates["2025-2026"] = TimetableTemplate(manualOverrides = mapOf("mon-2" to recreatedSlot))
    syncA.onTimetableOverrideSaved("S12345", "2025-2026", "mon-2", recreatedSlot)

    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)

    assertEquals(9.25, devB.subjectGoals.getValue("S12345::MATEMATICA::Q1").targetAverage, 0.001)
    assertEquals(0xFF00AA55.toInt(), devB.currentSettings.subjectColors.getValue("matematica"))
    assertEquals(recreatedSlot, devB.templates.getValue("2025-2026").manualOverrides.getValue("mon-2"))
  }

  @Test
  fun homeworkCompletionIsTheSixthSpaceAndConvergesDoneUndoneAndRemovalWithCiphertextOnlyRelay() = runTest {
    assertEquals(7, UserLocalSyncSpaces.All.size)
    assertTrue(UserLocalSyncSpaces.HomeworkCompletions in UserLocalSyncSpaces.All)
    assertEquals("homework_completions", UserLocalSyncSpaces.HomeworkCompletions.value)
    assertEquals("Compiti svolti", UserLocalSyncSpaces.labelOf(UserLocalSyncSpaces.HomeworkCompletions))

    val backingRelay = MemorySyncRelay()
    val capturedPushes = mutableListOf<String>()
    val auditingRelay = object : SyncRelay by backingRelay {
      override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch) = backingRelay.push(space, batch).also {
        batch.changes.forEach { change ->
          capturedPushes += change.recordId
          change.payload?.bytes?.let { capturedPushes += it.decodeToString() }
        }
      }
    }
    val devA = FakeDeviceStorage(studentId = "S12345")
    val devB = FakeDeviceStorage(studentId = "S12345")
    var now = 1_760_000_000_000L
    val syncA = newController(devA, auditingRelay, node = "device_a_0000001", clock = { now += 1_000L; now })
    val syncB = newController(devB, auditingRelay, node = "device_b_0000002", clock = { now += 1_000L; now })

    // «Fatto» su A -> B.
    devA.homeworkCompletions["S12345|2025-2026|hw-secret-42"] = HomeworkCompletionEntity("S12345", "2025-2026", "hw-secret-42", true, 100L)
    syncA.onHomeworkCompletionSaved("S12345", "2025-2026", "hw-secret-42", true)
    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)
    val onB = devB.homeworkCompletions.getValue("S12345|2025-2026|hw-secret-42")
    assertTrue(onB.done)
    assertEquals("S12345", onB.studentId)

    // Il relay vede solo id HMAC e byte sigillati: mai studente, anno o id del compito in chiaro.
    val wireDump = capturedPushes.joinToString("\n")
    for (forbidden in listOf("S12345", "hw-secret-42", "2025-2026", "demo-tok-123")) {
      assertFalse("Relay payload leaked plaintext '$forbidden'", wireDump.contains(forbidden))
    }

    // «Da fare» su B (LWW: l'ultima scrittura vince) -> A.
    devB.homeworkCompletions["S12345|2025-2026|hw-secret-42"] = onB.copy(done = false)
    syncB.onHomeworkCompletionSaved("S12345", "2025-2026", "hw-secret-42", false)
    assertNull(syncB.syncNow().failure)
    assertNull(syncA.syncNow().failure)
    assertFalse(devA.homeworkCompletions.getValue("S12345|2025-2026|hw-secret-42").done)

    // Soft-delete (FieldRemoved) su A -> la riga sparisce su B, senza resurrezioni.
    devA.homeworkCompletions.remove("S12345|2025-2026|hw-secret-42")
    syncA.onHomeworkCompletionDeleted("S12345", "2025-2026", "hw-secret-42")
    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)
    assertTrue(devB.homeworkCompletions.isEmpty())
    assertNull(syncB.syncNow().failure)
    assertTrue(devB.homeworkCompletions.isEmpty())
  }

  @Test
  fun preExistingHomeworkCompletionsAreSeededAndNeverCrossStudents() = runTest {
    val relay = MemorySyncRelay()
    val devA = FakeDeviceStorage(studentId = "STU_A")
    val devA2 = FakeDeviceStorage(studentId = "STU_A")
    val devOther = FakeDeviceStorage(studentId = "STU_B")
    // Riga gia' presente in Room prima di attivare il sync (nessun hook chiamato).
    devA.homeworkCompletions["STU_A|2025-2026|hw-1"] = HomeworkCompletionEntity("STU_A", "2025-2026", "hw-1", true, 10L)
    // Una riga di un altro studente nello stesso DB non deve mai essere seminata sotto STU_A.
    devA.homeworkCompletions["STU_B|2025-2026|hw-9"] = HomeworkCompletionEntity("STU_B", "2025-2026", "hw-9", true, 10L)
    val syncA = newController(devA, relay, node = "device_a_0000001")
    val syncA2 = newController(devA2, relay, node = "device_a_0000002")
    val syncOther = newController(devOther, relay, node = "device_b_0000003")

    assertNull(syncA.syncNow().failure)
    assertNull(syncA2.syncNow().failure)
    assertNull(syncOther.syncNow().failure)

    assertEquals(listOf("STU_A|2025-2026|hw-1"), devA2.homeworkCompletions.keys.toList())
    assertTrue(devA2.homeworkCompletions.getValue("STU_A|2025-2026|hw-1").done)
    assertTrue("Lo studente B non deve vedere le spunte dello studente A", devOther.homeworkCompletions.isEmpty())

    // Gli id record sono HMAC distinti per studente, anno e compito e non contengono dati in chiaro.
    val key = deriveRecordIdKey(AppKeyResult.Ok(current = 1, keys = mapOf(1 to appKeyEpoch1.copyOf())))
    val idA = syncRecordId(key, "hc", "STU_A", "2025-2026", "hw-1")
    assertNotEquals(idA, syncRecordId(key, "hc", "STU_B", "2025-2026", "hw-1"))
    assertNotEquals(idA, syncRecordId(key, "hc", "STU_A", "2026-2027", "hw-1"))
    assertFalse(idA.contains("STU_A") || idA.contains("hw-1") || idA.contains('|'))
  }

  @Test
  fun backupSnapshotWithoutHomeworkCompletionsStaysSourceCompatibleAndForeignRowsAreSkipped() = runTest {
    val legacy = UserLocalBackupSnapshot(
      customEvents = emptyList(),
      subjectGoals = emptyList(),
      timetableTemplates = emptyMap(),
      subjectColors = emptyMap(),
    )
    assertTrue(legacy.homeworkCompletions.isEmpty())

    val relay = MemorySyncRelay()
    val dev = FakeDeviceStorage(studentId = "STU_A")
    val peer = FakeDeviceStorage(studentId = "STU_A")
    val controller = newController(dev, relay, node = "device_backup_hc")
    val peerSync = newController(peer, relay, node = "device_peer_hc")
    assertNull(controller.syncNow().failure)
    controller.onBackupImported(
      "STU_A",
      dev.sessionStore.dataEpoch.value,
      legacy.copy(
        homeworkCompletions = listOf(
          HomeworkCompletionEntity("STU_A", "2025-2026", "hw-ok", false, 1L),
          HomeworkCompletionEntity("STU_OTHER", "2025-2026", "hw-foreign", true, 1L),
        ),
      ),
    )
    assertNull(controller.syncNow().failure)
    assertNull(peerSync.syncNow().failure)

    assertEquals(listOf("STU_A|2025-2026|hw-ok"), peer.homeworkCompletions.keys.toList())
    assertFalse(peer.homeworkCompletions.getValue("STU_A|2025-2026|hw-ok").done)
  }

  @Test
  fun fieldLevelMergeWithOlderRemoteDescriptionAndNewerLocalTitleUpdatesRoom() = runTest {
    val relay = MemorySyncRelay()
    val devA = FakeDeviceStorage(studentId = "S12345")
    val devB = FakeDeviceStorage(studentId = "S12345")
    var clockA = 1_760_000_000_000L
    var clockB = 1_760_000_000_000L
    val syncA = newController(devA, relay, node = "device_a_0000001", clock = { clockA })
    val syncB = newController(devB, relay, node = "device_b_0000002", clock = { clockB })

    val base = CustomEvent(
      id = "ev-merge",
      title = "Titolo iniziale",
      description = "Descrizione iniziale",
      date = "2026-12-12",
      subject = "STORIA",
      category = AgendaCategory.EVENT,
    )
    devA.customEvents[base.id] = CustomEventEntity(base.id, json.encodeToString(base), base.date, null, null)
    syncA.onCustomEventSaved("S12345", base)
    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)

    // Device B edits ONLY description at T2 = base + 5_000 ms (OLDER than A's edit!).
    clockB = 1_760_000_005_000L
    val editB = base.copy(description = "Descrizione aggiornata da B")
    devB.customEvents[base.id] = CustomEventEntity(base.id, json.encodeToString(editB), base.date, null, null)
    syncB.onCustomEventSaved("S12345", editB)
    assertNull(syncB.syncNow().failure)

    // Device A edits ONLY title at T3 = base + 20_000 ms (NEWER than B's description edit!).
    // After pull, doc.latestStamp on A is STILL T3, but description changed at T2 < T3.
    clockA = 1_760_000_020_000L
    val editA = base.copy(title = "Titolo aggiornato da A")
    devA.customEvents[base.id] = CustomEventEntity(base.id, json.encodeToString(editA), base.date, null, null)
    syncA.onCustomEventSaved("S12345", editA)
    assertNull(syncA.syncNow().failure)

    val mergedOnA = json.decodeFromString<CustomEvent>(devA.customEvents.getValue("ev-merge").payload)
    assertEquals("Titolo aggiornato da A", mergedOnA.title)
    assertEquals("Descrizione aggiornata da B", mergedOnA.description)
  }

  @Test
  fun concurrentLongTextEditsSurfaceConflictAndKeepBothCreatesUniqueCopyWithStudentIsolation() = runTest {
    val relay = MemorySyncRelay()
    val devA = FakeDeviceStorage(studentId = "S12345")
    val devB = FakeDeviceStorage(studentId = "S12345")
    var now = 1_760_000_000_000L
    val syncA = newController(devA, relay, node = "device_a_0000001", clock = { now += 1_000L; now })
    val syncB = newController(devB, relay, node = "device_b_0000002", clock = { now += 1_000L; now })

    val base = CustomEvent(
      id = "ev-conflict",
      title = "Interrogazione Storia",
      description = "Studiare capitolo 1",
      date = "2026-12-12",
      subject = "STORIA",
      category = AgendaCategory.ASSESSMENT,
    )
    devA.customEvents[base.id] = CustomEventEntity(base.id, json.encodeToString(base), base.date, null, null)
    syncA.onCustomEventSaved("S12345", base)
    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)

    val editA = base.copy(description = "Studiare capitolo 2 con mappe")
    val editB = base.copy(description = "Studiare capitolo 3 con esercizi")
    syncA.onCustomEventSaved("S12345", editA)
    syncB.onCustomEventSaved("S12345", editB)

    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)

    val uiStateB = syncB.uiState.first { it.conflicts.isNotEmpty() }
    assertEquals(1, uiStateB.conflicts.size)
    val conflict = uiStateB.conflicts.single()
    assertEquals("Interrogazione Storia", conflict.title)
    assertEquals(2, conflict.versions.size)

    val devOtherStudent = FakeDeviceStorage(studentId = "S99999")
    val syncOther = newController(devOtherStudent, relay, node = "device_c_0000003", clock = { now += 1_000L; now })
    assertNull(syncOther.syncNow().failure)
    assertTrue("Other student must never see S12345 conflicts", syncOther.uiState.first().conflicts.isEmpty())
    assertEquals(
      SyncResolution.NotFound,
      syncOther.resolveConflict(conflict, keep = listOf(conflict.versions.first().revision), shown = conflict.versions.map { it.revision }),
    )

    val shown = conflict.versions.map { it.revision }
    val resolution = syncB.resolveConflict(conflict, keep = shown, shown = shown)
    assertTrue("Expected Resolved, got $resolution", resolution is SyncResolution.Resolved)
    val resolved = resolution as SyncResolution.Resolved
    assertEquals(1, resolved.copies.size)
    assertEquals(2, devB.customEvents.size)
    assertTrue(devB.customEvents.keys.any { it == "ev-conflict" })
    assertTrue(devB.customEvents.keys.any { it.startsWith("ev-conflict_copy_") })
    val descriptions = devB.customEvents.values.map { json.decodeFromString<CustomEvent>(it.payload).description }.toSet()
    assertEquals(setOf("Studiare capitolo 2 con mappe", "Studiare capitolo 3 con esercizi"), descriptions)

    assertNull(syncB.syncNow().failure)
    assertNull(syncA.syncNow().failure)
    assertEquals(2, devA.customEvents.size)
    assertTrue(syncA.uiState.first().conflicts.isEmpty())
    assertTrue(syncB.uiState.first().conflicts.isEmpty())
  }

  @Test
  fun workerCannotPushOldAccountRecordsWhenPampaSwitchesMidPushTokenAndDoesNotReopenOrWipeNewBundle() = runTest {
    val server = MockWebServer()
    server.start()
    try {
      // FluidSync iterates spaces alphabetically:
      // 1) GET /v1/sync/agenda_category_overrides -> 200 OK (no dirty records)
      // 2) GET /v1/sync/custom_events -> 200 OK
      // 3) POST /v1/sync/custom_events -> token switches Account A -> B mid-token -> MUST NEVER HIT SERVER!
      repeat(2) {
        server.enqueue(
          MockResponse()
            .setResponseCode(200)
            .addHeader("Date", "Tue, 08 Dec 2026 06:00:00 GMT")
            .setBody("""{"records":[],"next":null,"checkpoint":0}"""),
        )
      }
      // Decoy POST response that must NEVER be consumed!
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .addHeader("Date", "Tue, 08 Dec 2026 06:00:01 GMT")
          .setBody("""{"seq":1,"accepted":[],"applied":[],"conflicts":[]}"""),
      )

      val accountFlow = MutableStateFlow<AccountState>(pampaSignedIn)
      val dev = FakeDeviceStorage(studentId = "S12345")
      var tokenCalls = 0
      var activeController: UserLocalSyncController? = null
      val firstStoreWiped = AtomicBoolean(false)
      val postWipeFirstStoreTransactions = AtomicInteger(0)
      var createdStores = 0
      var firstRawStore: SyncStore? = null

      val controller = newController(
        device = dev,
        relay = MemorySyncRelay(),
        node = "device_worker_mid_push",
        accountFlow = accountFlow,
        storeFactoryOverride = { _ ->
          val backing = InMemorySyncStore()
          if (createdStores++ == 0) {
            val tracked = object : SyncStore {
              override fun <T> transaction(block: SyncStoreTransaction.() -> T): T {
                if (firstStoreWiped.get()) {
                  postWipeFirstStoreTransactions.incrementAndGet()
                }
                return backing.transaction(block)
              }
            }
            firstRawStore = tracked
            tracked
          } else {
            backing
          }
        },
        onWipeExternalStore = { store ->
          if (store === firstRawStore) {
            firstStoreWiped.set(true)
          }
        },
        relayFactoryOverride = { beforeSendCheck ->
          PampaUserSyncRelay(
            baseUrl = server.url("/").toString(),
            tokenProvider = {
              tokenCalls++
              if (tokenCalls <= 2) {
                // 1st token = GET agenda_category_overrides; 2nd token = GET custom_events.
                TokenResult.Ok(token = fakeJwtFor("acct_demo_001"), expiresAtElapsed = 999_999L)
              } else {
                // 3rd token = ACTUAL POST /v1/sync/custom_events push of A's sealed batch!
                // Simulate Pampa Store switching to Account B mid-token AND rotating the active bundle to B,
                // plus Account B queuing a brand-new local edit on B's bundle.
                accountFlow.value = pampaSignedInB
                activeController?.onSubjectGoalSaved("S12345", "STORIA", null, 9.5)
                TokenResult.Ok(token = fakeJwtFor("acct_demo_002"), expiresAtElapsed = 999_999L)
              }
            },
            epochProvider = { 1 },
            onBeforeSend = beforeSendCheck,
            ioDispatcher = Dispatchers.Unconfined,
          )
        },
      )
      activeController = controller

      val ev = CustomEvent(id = "ev-mid", title = "Account A", description = "Privato", date = "2026-12-20", subject = "ARTE", category = AgendaCategory.EVENT)
      dev.customEvents[ev.id] = CustomEventEntity(ev.id, json.encodeToString(ev), ev.date, null, null)
      controller.onCustomEventSaved("S12345", ev)
      assertEquals(1, controller.fluidSync.overview.value.pending)

      val staleWorkerEngine = controller.fluidSync
      val workerOutcome = runCatching { staleWorkerEngine.syncAll() }
      assertTrue(
        "Mid-push Pampa switch must fail closed",
        workerOutcome.isFailure || workerOutcome.getOrNull()?.failure != null,
      )

      // Prove we reached the 3rd token call (POST /v1/sync/custom_events), NOT just GET!
      assertEquals("Must reach POST push token call after both GET pulls", 3, tokenCalls)
      assertEquals("Only the two initial GET pulls may hit the server (ZERO POSTs)", 2, server.requestCount)
      val req1 = server.takeRequest()
      val req2 = server.takeRequest()
      assertEquals("GET", req1.method)
      assertTrue("1st GET must be agenda_category_overrides, got ${req1.path}", req1.path!!.startsWith("/v1/sync/agenda_category_overrides"))
      assertEquals("GET", req2.method)
      assertTrue("2nd GET must be custom_events, got ${req2.path}", req2.path!!.startsWith("/v1/sync/custom_events"))

      // Prove GuardedSyncStore prevented subsequent spaces in syncAll() from EVER reopening the wiped store!
      assertTrue("Account A's store must have been wiped on rotation", firstStoreWiped.get())
      assertEquals(
        "Stale worker continuing syncAll() across remaining spaces must NEVER reopen wiped SQLite store",
        0,
        postWipeFirstStoreTransactions.get(),
      )
      // Prove the stale worker's failure did NOT wipe Account B's newly queued change!
      assertEquals("Stale A worker must NEVER wipe B's new bundle pending change", 1, controller.fluidSync.overview.value.pending)
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun sealerDoesNotInvokeOnKeysVerifiedWhenGcmOpenFailsAndBackupImportAbortsOnSameStudentReloginEpoch() = runTest {
    var verifiedCalled = false
    val sealerA = newSealer(
      accountState = { pampaSignedIn },
      keyResult = { AppKeyResult.Ok(current = 1, keys = mapOf(1 to appKeyEpoch1.copyOf())) },
    )
    val sealedByA = sealerA.seal(SyncSealContext(UserLocalSyncSpaces.CustomEvents, "ce_1", 1L), "secret".toByteArray())

    // Opening A's ciphertext with B's key must fail GCM/K4 AND never fire onKeysVerified.
    val sealerWrongKey = newSealer(
      accountState = { pampaSignedIn },
      keyResult = { AppKeyResult.Ok(current = 1, keys = mapOf(1 to otherAccountKey.copyOf())) },
      onKeysVerified = { _, _ -> verifiedCalled = true },
    )
    val err = runCatching { sealerWrongKey.open(SyncSealContext(UserLocalSyncSpaces.CustomEvents, "ce_1", 1L), sealedByA) }.exceptionOrNull()
    assertTrue(err is SyncSealException)
    assertFalse("onKeysVerified must NOT fire when GCM/K4 open fails", verifiedCalled)

    // Backup import snapshot captured under STU_A must be rejected strictly by dataEpoch
    // even if the EXACT SAME student STU_A logs out and logs back in!
    val dev = FakeDeviceStorage(studentId = "STU_A")
    val controller = newController(dev, MemorySyncRelay(), node = "device_backup_epoch")
    val oldEpoch = dev.sessionStore.dataEpoch.value
    val ev = CustomEvent(id = "ev-bk", title = "Backup A", description = "Nota", date = "2026-12-25", subject = "ARTE", category = AgendaCategory.EVENT)
    val snapshot = UserLocalBackupSnapshot(
      customEvents = listOf(CustomEventEntity(ev.id, json.encodeToString(ev), ev.date, null, null)),
      subjectGoals = emptyList(),
      timetableTemplates = emptyMap(),
      subjectColors = mapOf("arte" to 0xFF112233.toInt()),
    )
    // Logout and re-login as the SAME student STU_A: studentId stays identical, ONLY dataEpoch changes!
    dev.sessionStore.clear()
    dev.sessionStore.writeSession(
      UserSession(token = "tok-a-relogin", studentId = "STU_A", username = "student-STU_A", profile = StudentProfile(id = "STU_A")),
    )
    assertEquals("STU_A", dev.sessionStore.session.value?.studentId)
    assertNotEquals("Same-student re-login must bump dataEpoch", oldEpoch, dev.sessionStore.dataEpoch.value)
    controller.onBackupImported("STU_A", oldEpoch, snapshot)
    assertEquals(
      "Stale backup import after same-student re-login must be rejected strictly by dataEpoch",
      0,
      controller.fluidSync.overview.value.pending,
    )
  }

  @Test
  fun accountSwitchDuringAppKeyInSyncNowAndLocalWriteNeverWipesNewAccountsJournal() = runBlocking {
    // Part 1: syncNow() started under Account A, Pampa switches to B during appKey() and B queues an edit.
    val accountFlow1 = MutableStateFlow<AccountState>(pampaSignedIn)
    val dev1 = FakeDeviceStorage(studentId = "S12345")
    val enteredAppKey1 = CompletableDeferred<Unit>()
    val releaseAppKey1 = CompletableDeferred<Unit>()
    val firstAppKeyCall1 = AtomicBoolean(true)
    val controller1 = newController(
      device = dev1,
      relay = MemorySyncRelay(),
      node = "device_race_syncnow",
      accountFlow = accountFlow1,
      keyResult = {
        if (firstAppKeyCall1.compareAndSet(true, false)) {
          enteredAppKey1.complete(Unit)
          releaseAppKey1.await()
          AppKeyResult.Ok(current = 1, keys = mapOf(1 to otherAccountKey.copyOf()))
        } else {
          AppKeyResult.Ok(current = 1, keys = mapOf(1 to otherAccountKey.copyOf()))
        }
      },
    )

    val staleSyncJob = async(Dispatchers.IO) { controller1.syncNow() }
    withTimeout(5_000L) { enteredAppKey1.await() }
    // Switch to Account B and activate B's journal with a pending edit while A is suspended inside appKey().
    accountFlow1.value = pampaSignedInB
    controller1.onSubjectGoalSaved("S12345", "STORIA", null, 9.0)
    assertEquals(1, controller1.fluidSync.overview.value.pending)

    releaseAppKey1.complete(Unit)
    val syncReport = withTimeout(5_000L) { staleSyncJob.await() }
    assertNotNull("Stale A syncNow must abort after account switch", syncReport.failure)
    assertEquals(
      "Stale A syncNow resuming after appKey() must NEVER wipe B's active journal",
      1,
      controller1.fluidSync.overview.value.pending,
    )

    // Part 1b: syncNow() where appKey() returns Locked (Unavailable) after switching A -> B,
    // exercising the inside-lifecycleMutex live account check directly.
    val accountFlow1b = MutableStateFlow<AccountState>(pampaSignedIn)
    val dev1b = FakeDeviceStorage(studentId = "S12345")
    val enteredAppKey1b = CompletableDeferred<Unit>()
    val releaseAppKey1b = CompletableDeferred<Unit>()
    val firstAppKeyCall1b = AtomicBoolean(true)
    val controller1b = newController(
      device = dev1b,
      relay = MemorySyncRelay(),
      node = "device_race_syncnow_locked",
      accountFlow = accountFlow1b,
      keyResult = {
        if (firstAppKeyCall1b.compareAndSet(true, false)) {
          enteredAppKey1b.complete(Unit)
          releaseAppKey1b.await()
          AppKeyResult.Locked
        } else {
          AppKeyResult.Ok(current = 1, keys = mapOf(1 to otherAccountKey.copyOf()))
        }
      },
    )
    val staleSyncJob1b = async(Dispatchers.IO) { controller1b.syncNow() }
    withTimeout(5_000L) { enteredAppKey1b.await() }
    accountFlow1b.value = pampaSignedInB
    controller1b.onSubjectGoalSaved("S12345", "STORIA", null, 9.25)
    assertEquals(1, controller1b.fluidSync.overview.value.pending)
    releaseAppKey1b.complete(Unit)
    val syncReport1b = withTimeout(5_000L) { staleSyncJob1b.await() }
    assertNotNull("Stale A syncNow (Unavailable key) must abort inside lifecycleMutex after switch", syncReport1b.failure)
    assertEquals(
      "Stale A syncNow (Unavailable key) must NEVER wipe B's active journal",
      1,
      controller1b.fluidSync.overview.value.pending,
    )

    // Part 2: onCustomEventSaved() (runSyncWriteSafely) started under Account A, switches to B during appKey().
    val accountFlow2 = MutableStateFlow<AccountState>(pampaSignedIn)
    val dev2 = FakeDeviceStorage(studentId = "S12345")
    val enteredAppKey2 = CompletableDeferred<Unit>()
    val releaseAppKey2 = CompletableDeferred<Unit>()
    val firstAppKeyCall2 = AtomicBoolean(true)
    val controller2 = newController(
      device = dev2,
      relay = MemorySyncRelay(),
      node = "device_race_write",
      accountFlow = accountFlow2,
      keyResult = {
        if (firstAppKeyCall2.compareAndSet(true, false)) {
          enteredAppKey2.complete(Unit)
          releaseAppKey2.await()
          AppKeyResult.Locked // Even when appKey returns Unavailable (not AccountChanged), live check inside lock must abort!
        } else {
          AppKeyResult.Ok(current = 1, keys = mapOf(1 to otherAccountKey.copyOf()))
        }
      },
    )

    val evA = CustomEvent(id = "ev-race", title = "A", description = "", date = "2026-12-20", subject = "FISICA", category = AgendaCategory.EVENT)
    val staleWriteJob = async(Dispatchers.IO) { controller2.onCustomEventSaved("S12345", evA) }
    withTimeout(5_000L) { enteredAppKey2.await() }
    accountFlow2.value = pampaSignedInB
    controller2.onSubjectGoalSaved("S12345", "FISICA", null, 8.5)
    assertEquals(1, controller2.fluidSync.overview.value.pending)

    releaseAppKey2.complete(Unit)
    withTimeout(5_000L) { staleWriteJob.await() }
    assertEquals(
      "Stale A local write resuming after appKey() must NEVER wipe B's active journal",
      1,
      controller2.fluidSync.overview.value.pending,
    )
  }

  @Test
  fun unreadableStoreResponseFailsClosedAndNeverAcceptsBKeyForCachedAccountA() = runTest {
    // 1. Authoritative Store parser must fail closed (null) on missing/failed/malformed replies.
    assertNull(parseAuthoritativeStateCall(CallResult.Failed("timeout")))
    assertNull(parseAuthoritativeStateCall(CallResult.Missing))
    assertNull(parseAuthoritativeStateCall(CallResult.Denied))
    assertNull(parseAuthoritativeStateCall(CallResult.Ok(buildJsonObject { put("ok", false); put("reason", "unavailable") })))
    assertNull(parseAuthoritativeStateCall(CallResult.Ok(buildJsonObject { put("ok", "false"); put("signedIn", true); put("accountId", "acct_1") })))
    assertNull(parseAuthoritativeStateCall(CallResult.Ok(buildJsonObject { put("ok", "true"); put("signedIn", true); put("accountId", "acct_1") })))
    assertNull(parseAuthoritativeStateCall(CallResult.Ok(buildJsonObject { put("ok", 1); put("signedIn", true); put("accountId", "acct_1") })))
    assertNull(parseAuthoritativeStateCall(CallResult.Ok(buildJsonObject { put("ok", JsonNull); put("signedIn", true); put("accountId", "acct_1") })))
    assertNull(parseAuthoritativeStateCall(CallResult.Ok(buildJsonObject { })))
    assertNull(parseAuthoritativeStateCall(CallResult.Ok(buildJsonObject { put("signedIn", "true"); put("accountId", "acct_1") })))
    assertNull(parseAuthoritativeStateCall(CallResult.Ok(buildJsonObject { put("signedIn", true) })))
    assertNull(parseAuthoritativeStateCall(CallResult.Ok(buildJsonObject { put("signedIn", true); put("accountId", "") })))
    assertEquals(
      AccountState.SignedOut,
      parseAuthoritativeStateCall(CallResult.Ok(buildJsonObject { put("signedIn", false) })),
    )
    val validParsed = parseAuthoritativeStateCall(
      CallResult.Ok(buildJsonObject { put("ok", true); put("signedIn", true); put("accountId", "acct_demo_001"); put("displayName", "Mario Rossi") }),
    )
    assertTrue(validParsed is AccountState.SignedIn && validParsed.profile.id == "acct_demo_001")

    // 2. Sealer must fail closed when live Store check returns null (even if cached state still says SignedIn(A) and appKey returned B's key).
    var verifiedCalled = false
    val sealer = newSealer(
      accountState = { pampaSignedIn },
      keyResult = { AppKeyResult.Ok(current = 1, keys = mapOf(1 to otherAccountKey.copyOf())) },
      liveAccountState = { null },
      onKeysVerified = { _, _ -> verifiedCalled = true },
    )
    val sealErr = runCatching {
      sealer.seal(SyncSealContext(UserLocalSyncSpaces.CustomEvents, "ce_unreadable", 1L), "data".toByteArray())
    }.exceptionOrNull()
    assertTrue("Sealer must fail closed when live Store check is null/unreadable", sealErr is SyncSealException)
    assertFalse("Sealer must never persist HMAC key on unreadable Store reply", verifiedCalled)

    // 3. Controller fetchRecordIdKeyOutsideLockIfMissing must NOT accept B's key when live Store check is null.
    val dev = FakeDeviceStorage(studentId = "S12345")
    dev.subjectGoals["S12345::ARTE::Q1"] = SubjectGoalEntity("S12345::ARTE::Q1", "S12345", "ARTE", "Q1", 8.0, 100L)
    val relay = MemorySyncRelay()
    val controller = newController(
      device = dev,
      relay = relay,
      node = "device_unreadable_store",
      accountFlow = MutableStateFlow(pampaSignedIn),
      keyResult = { AppKeyResult.Ok(current = 1, keys = mapOf(1 to otherAccountKey.copyOf())) },
      liveAccountRefresher = { null },
    )
    controller.syncNow()
    assertEquals("Unreadable Store reply must NOT derive/store B's key under cached A or seed/push records", 0, relay.rows(UserLocalSyncSpaces.SubjectGoals).size)
    assertEquals(0, controller.fluidSync.overview.value.pending)

    // 4. Malformed accountId published in PampaAccount.state while authoritative live check rejects it (null)
    // must NOT wipe Account A's active journal or pending edits via init collector, syncNow(), or local writes.
    val flow4 = MutableStateFlow<AccountState>(pampaSignedIn)
    var live4: AccountState? = pampaSignedIn
    val dev4 = FakeDeviceStorage(studentId = "S12345")
    val ctrl4 = newController(
      device = dev4,
      relay = MemorySyncRelay(),
      node = "device_malformed_id",
      accountFlow = flow4,
      liveAccountRefresher = { live4 },
    )
    ctrl4.onSubjectGoalSaved("S12345", "LATINO", null, 8.5)
    assertEquals(1, ctrl4.fluidSync.overview.value.pending)

    // Simulate PampaAccount.refresh() publishing a malformed numeric accountId "123" while authoritative parser returns null!
    live4 = null
    flow4.value = AccountState.SignedIn(AccountProfile(id = "123", displayName = "", initials = "", recovery = false))
    assertEquals("init collector must NOT wipe A's pending edits on unconfirmed malformed accountId", 1, ctrl4.fluidSync.overview.value.pending)

    val report4 = ctrl4.syncNow()
    assertNotNull("syncNow must refuse to rotate A's journal on unconfirmed malformed accountId", report4.failure)
    assertEquals("syncNow must NOT wipe A's pending edits on unconfirmed malformed accountId", 1, ctrl4.fluidSync.overview.value.pending)

    val ev4 = CustomEvent(id = "ev-4", title = "Nuovo", description = "", date = "2026-12-21", subject = "LATINO", category = AgendaCategory.EVENT)
    ctrl4.onCustomEventSaved("S12345", ev4)
    assertEquals("Local write must NOT wipe A's pending edits on unconfirmed malformed accountId", 1, ctrl4.fluidSync.overview.value.pending)

    // Even a background FluidSyncWorker calling fluidSync.syncAll() directly must fail closed
    // WITHOUT wiping Account A's journal when the authoritative Store reply is null/unreadable!
    val workerReport4 = ctrl4.fluidSync.syncAll()
    assertNotNull("Background worker must fail closed when live Store is unreadable", workerReport4.failure)
    assertEquals("Background worker must NOT wipe A's pending edits on unconfirmed malformed accountId", 1, ctrl4.fluidSync.overview.value.pending)

    // 5. Mismatched JWT subject (B) while Store still confirms Account A must block HTTP WITHOUT wiping A's journal!
    val server5 = MockWebServer()
    server5.start()
    try {
      val dev5 = FakeDeviceStorage(studentId = "S12345")
      val ctrl5 = newController(
        device = dev5,
        relay = MemorySyncRelay(),
        node = "device_jwt_mismatch_no_wipe",
        accountFlow = MutableStateFlow(pampaSignedIn),
        liveAccountRefresher = { pampaSignedIn },
        relayFactoryOverride = { beforeSendCheck ->
          PampaUserSyncRelay(
            baseUrl = server5.url("/").toString(),
            tokenProvider = { TokenResult.Ok(token = fakeJwtFor("acct_demo_002"), expiresAtElapsed = 999_999L) },
            epochProvider = { 1 },
            onBeforeSend = beforeSendCheck,
            ioDispatcher = Dispatchers.Unconfined,
          )
        },
      )
      ctrl5.onSubjectGoalSaved("S12345", "GRECO", null, 8.0)
      assertEquals(1, ctrl5.fluidSync.overview.value.pending)

      val report5 = ctrl5.fluidSync.syncAll()
      assertNotNull("Mismatched JWT subject must fail closed", report5.failure)
      assertEquals("Mismatched JWT subject must send 0 HTTP requests", 0, server5.requestCount)
      assertEquals(
        "Mismatched JWT subject when Store still confirms A must NOT wipe A's pending edits",
        1,
        ctrl5.fluidSync.overview.value.pending,
      )
    } finally {
      server5.shutdown()
    }
  }

  @Test
  fun staleWorkerReadingAccountADuringFirstBindOfAccountBNeverWipesBJournalAndRollbackNeverDiverges() = runBlocking {
    // 1. Stale worker reads A on an unbound generation (0, 0), suspends; B does first-bind on the SAME
    // generation (0, 0) and queues a pending edit. When worker resumes with stale A, it must fail
    // closed WITHOUT wiping B's journal or pending edits!
    val accountFlow = MutableStateFlow<AccountState>(AccountState.SignedOut)
    val dev = FakeDeviceStorage(studentId = "S12345")
    val enteredWorkerRead = CompletableDeferred<Unit>()
    val releaseWorkerRead = CompletableDeferred<Unit>()
    val firstWorkerRead = AtomicBoolean(true)
    val wipes = AtomicInteger(0)
    val offlinePushRelay = object : SyncRelay {
      override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult =
        SyncPullResult.Rows(emptyList(), next = since, hasMore = false)
      override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch): SyncPushResult =
        throw SyncRelayException(SyncFailure.Offline)
    }
    val controller = newController(
      device = dev,
      relay = offlinePushRelay,
      node = "device_stale_first_bind",
      accountFlow = accountFlow,
      liveAccountRefresher = {
        if (firstWorkerRead.compareAndSet(true, false)) {
          enteredWorkerRead.complete(Unit)
          releaseWorkerRead.await()
          pampaSignedIn // Stale reading of Account A!
        } else {
          accountFlow.value
        }
      },
      onWipeExternalStore = { wipes.incrementAndGet() },
    )
    val initialEngine = controller.fluidSync
    val workerJob = async(Dispatchers.IO) { initialEngine.syncAll() }
    withTimeout(5_000L) { enteredWorkerRead.await() }

    // Account B performs first-bind on the exact same generation (0, 0) and queues a pending edit.
    accountFlow.value = pampaSignedInB
    controller.onSubjectGoalSaved("S12345", "FILOSOFIA", null, 9.0)
    assertEquals(1, controller.fluidSync.overview.value.pending)
    assertEquals("First bind of B on unbound bundle must not rotate", 0, wipes.get())

    // Resume stale worker with stale reading A -> sees stored==B!=A -> must abort WITHOUT wiping B!
    releaseWorkerRead.complete(Unit)
    val workerReport = withTimeout(5_000L) { workerJob.await() }
    assertNotNull("Stale worker must fail closed on owner mismatch", workerReport.failure)
    assertEquals("Stale worker reading A must NEVER wipe B's journal on same generation", 0, wipes.get())
    assertEquals("B's pending edit must remain intact", 1, controller.fluidSync.overview.value.pending)

    // 2. Simulated SQLite rollback during first bind must NOT leave divergent in-memory owner
    // or trigger a spurious rotation on retry for the same Account A.
    val flowRollback = MutableStateFlow<AccountState>(pampaSignedIn)
    val failFirstWrite = AtomicBoolean(true)
    val rollbackWipes = AtomicInteger(0)
    val ctrlRollback = newController(
      device = FakeDeviceStorage(studentId = "S12345"),
      relay = MemorySyncRelay(),
      node = "device_rollback_bind",
      accountFlow = flowRollback,
      storeFactoryOverride = { _ ->
        val backing = InMemorySyncStore()
        object : SyncStore {
          override fun <T> transaction(block: SyncStoreTransaction.() -> T): T = backing.transaction {
            val result = block()
            if (meta("", "pampa_account_id") != null && failFirstWrite.compareAndSet(true, false)) {
              throw IllegalStateException("Simulated SQLite commit rollback")
            }
            result
          }
        }
      },
      onWipeExternalStore = { rollbackWipes.incrementAndGet() },
    )
    // First bind in init rolled back; subsequent write for the SAME Account A must bind cleanly with 0 wipes!
    assertFalse("Simulated SQLite rollback must have been triggered on first bind", failFirstWrite.get())
    ctrlRollback.onSubjectGoalSaved("S12345", "CHIMICA", null, 8.75)
    assertEquals("SQLite rollback on first bind must NEVER leave divergent state or rotate same account", 0, rollbackWipes.get())
    assertEquals(1, ctrlRollback.fluidSync.overview.value.pending)
  }

  @Test
  fun switchingPampaAccountDerivesNewAccountsHmacKeyInsteadOfReusingOldAccountKey() = runTest {
    val relayA = MemorySyncRelay()
    val relayB = MemorySyncRelay()
    val accountFlow = MutableStateFlow<AccountState>(pampaSignedIn)
    val dev = FakeDeviceStorage(studentId = "S12345")
    val controller = newController(
      device = dev,
      relay = relayA,
      node = "device_switch_key",
      accountFlow = accountFlow,
      keyResult = {
        if ((accountFlow.value as? AccountState.SignedIn)?.profile?.id == "acct_demo_002") {
          AppKeyResult.Ok(current = 1, keys = mapOf(1 to otherAccountKey.copyOf()))
        } else {
          AppKeyResult.Ok(current = 1, keys = mapOf(1 to appKeyEpoch1.copyOf()))
        }
      },
      relayFactoryOverride = { _ ->
        if ((accountFlow.value as? AccountState.SignedIn)?.profile?.id == "acct_demo_002") relayB else relayA
      },
    )

    // Sync under Account A -> stores Account A's HMAC key & pushes A's ID.
    dev.subjectGoals["S12345::MATEMATICA::Q1"] = SubjectGoalEntity("S12345::MATEMATICA::Q1", "S12345", "MATEMATICA", "Q1", 8.0, 100L)
    assertNull(controller.syncNow().failure)
    val idUnderA = relayA.rows(UserLocalSyncSpaces.SubjectGoals).single().recordId

    // Switch to Account B and sync -> MUST derive Account B's HMAC key and match another Device B!
    accountFlow.value = pampaSignedInB
    assertNull(controller.syncNow().failure)
    val idUnderB = relayB.rows(UserLocalSyncSpaces.SubjectGoals).single().recordId

    val expectedIdB = syncRecordId(
      deriveRecordIdKey(AppKeyResult.Ok(current = 1, keys = mapOf(1 to otherAccountKey.copyOf()))),
      "sg", "S12345", "MATEMATICA", "Q1",
    )
    assertNotEquals("Account B must not reuse Account A's HMAC key", idUnderA, idUnderB)
    assertEquals("Account B's record ID must match independent derivation on other devices of B", expectedIdB, idUnderB)
  }

  @Test
  fun coldWorkerPullPersistsRecordIdKeySoSubsequentOfflineDeleteStillRecords() = runTest {
    val relay = MemorySyncRelay()
    val devA = FakeDeviceStorage(studentId = "S12345")
    val devB = FakeDeviceStorage(studentId = "S12345")
    val accountFlowB = MutableStateFlow<AccountState>(pampaSignedIn)
    var now = 1_760_000_000_000L
    val syncA = newController(devA, relay, node = "device_a_cold", clock = { now += 1_000L; now })
    val syncB = newController(devB, relay, node = "device_b_cold", accountFlow = accountFlowB, clock = { now += 1_000L; now })

    val ev = CustomEvent(id = "ev-cold", title = "Da A", description = "Test", date = "2026-12-23", subject = "FISICA", category = AgendaCategory.EVENT)
    devA.customEvents[ev.id] = CustomEventEntity(ev.id, json.encodeToString(ev), ev.date, null, null)
    syncA.onCustomEventSaved("S12345", ev)
    assertNull(syncA.syncNow().failure)

    // Cold worker on Device B pulls directly via fluidSync.syncAll() (never calling syncNow()).
    assertNull(syncB.fluidSync.syncAll().failure)
    syncB.materializeFromSpaces()
    assertEquals(1, devB.customEvents.size)

    // Pampa Store now becomes unavailable; user deletes the event on Device B -> must STILL record in journal!
    accountFlowB.value = AccountState.NoStore
    devB.customEvents.remove(ev.id)
    syncB.onCustomEventDeleted("S12345", ev.id)
    assertEquals("Offline delete after cold worker pull must be queued in journal", 1, syncB.fluidSync.overview.value.pending)
  }

  @Test
  fun remotePampaWipeDuringSyncNowDoesNotDeadlockAndAbortsStaleMaterialization() = runBlocking {
    val enteredPull = CompletableDeferred<Unit>()
    val releasePull = CompletableDeferred<Unit>()
    val backingRelay = MemorySyncRelay()
    val blockingRelay = object : SyncRelay by backingRelay {
      override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult {
        enteredPull.complete(Unit)
        releasePull.await()
        return backingRelay.pull(space, since, limit)
      }
    }
    val dev = FakeDeviceStorage(studentId = "S12345")
    val controller = newController(dev, blockingRelay, node = "device_wipe_race")

    val syncJob = async(Dispatchers.IO) { controller.syncNow() }
    withTimeout(5_000L) { enteredPull.await() }

    withTimeout(5_000L) { controller.wipeLocalSyncJournal() }
    releasePull.complete(Unit)
    val report = withTimeout(5_000L) { syncJob.await() }
    assertNotNull("In-flight sync must see generation wipe", report.failure)
  }

  @Test
  fun bulkWriteBarrierBlocksMaterializationDuringBackupImport() = runTest {
    val relay = MemorySyncRelay()
    val devA = FakeDeviceStorage(studentId = "S12345")
    val devB = FakeDeviceStorage(studentId = "S12345")
    val syncA = newController(devA, relay, node = "device_a_bulk")
    val syncB = newController(devB, relay, node = "device_b_bulk")

    val evRemote = CustomEvent(id = "ev-remote", title = "Remoto", description = "Vecchio", date = "2026-12-20", subject = "ARTE", category = AgendaCategory.EVENT)
    devA.customEvents[evRemote.id] = CustomEventEntity(evRemote.id, json.encodeToString(evRemote), evRemote.date, null, null)
    syncA.onCustomEventSaved("S12345", evRemote)
    assertNull(syncA.syncNow().failure)

    // Pull on B without materializing, then open bulk-write barrier -> materializeFromSpaces must skip!
    assertNull(syncB.fluidSync.syncAll().failure)
    syncB.beginLocalBulkWrite()
    try {
      devB.customEvents.clear()
      syncB.materializeFromSpaces()
      assertTrue("Materialization must not overwrite local state during backup bulk-write barrier", devB.customEvents.isEmpty())
    } finally {
      syncB.endLocalBulkWrite()
    }
  }

  @Test
  fun deltaMaterializationNeverResurrectsLocallyDeletedItemWhenPampaTemporarilyUnavailable() = runTest {
    val relay = MemorySyncRelay()
    val accountFlow = MutableStateFlow<AccountState>(pampaSignedIn)
    val dev = FakeDeviceStorage(studentId = "S12345")
    var now = 1_760_000_000_000L
    val controller = newController(dev, relay, node = "device_offline_1", accountFlow = accountFlow, clock = { now += 1_000L; now })

    val ev = CustomEvent(id = "ev-stay-gone", title = "Da cancellare", description = "Test", date = "2026-12-22", subject = "INGLESE", category = AgendaCategory.EVENT)
    dev.customEvents[ev.id] = CustomEventEntity(ev.id, json.encodeToString(ev), ev.date, null, null)
    controller.onCustomEventSaved("S12345", ev)
    assertNull(controller.syncNow().failure)

    accountFlow.value = AccountState.NoStore
    dev.customEvents.remove(ev.id)
    controller.onCustomEventDeleted("S12345", ev.id)
    controller.materializeFromSpaces()
    assertTrue("Locally deleted event must NEVER be resurrected by materialization", dev.customEvents.isEmpty())
  }

  @Test
  fun hmacRecordIdsAreKeyedPerPampaAccountAndUnlinkableAcrossAccounts() {
    val keyA = deriveRecordIdKey(AppKeyResult.Ok(current = 1, keys = mapOf(1 to appKeyEpoch1.copyOf())))
    val keyA2 = deriveRecordIdKey(AppKeyResult.Ok(current = 2, keys = mapOf(1 to appKeyEpoch1.copyOf(), 2 to otherAccountKey.copyOf())))
    val keyB = deriveRecordIdKey(AppKeyResult.Ok(current = 1, keys = mapOf(1 to otherAccountKey.copyOf())))

    val idA1 = syncRecordId(keyA, "sg", "S12345", "MATEMATICA", "Q1")
    val idA2 = syncRecordId(keyA2, "sg", "S12345", "MATEMATICA", "Q1")
    val idB = syncRecordId(keyB, "sg", "S12345", "MATEMATICA", "Q1")

    assertEquals("Same account across epoch rotation must keep identical deterministic ID", idA1, idA2)
    assertNotEquals("Different Pampa accounts must yield unlinkable IDs for identical student/subject", idA1, idB)
    assertFalse("K4 forbids '|' in record IDs", idA1.contains('|'))
  }

  @Test
  fun sealerRejectsCrossRecordTamperingK4() = runTest {
    val sealer = newSealer()
    val ctx1 = SyncSealContext(UserLocalSyncSpaces.CustomEvents, "ce_record_one", version = 1L)
    val ctxMoved = SyncSealContext(UserLocalSyncSpaces.CustomEvents, "ce_record_two", version = 1L)
    val ctxDowngraded = SyncSealContext(UserLocalSyncSpaces.CustomEvents, "ce_record_one", version = 2L)

    val sealed = sealer.seal(ctx1, "payload-data".toByteArray())
    assertEquals("payload-data", sealer.open(ctx1, sealed).decodeToString())

    val movedFailure = runCatching { sealer.open(ctxMoved, sealed) }.exceptionOrNull()
    assertTrue("Moved record must fail K4 AAD check", movedFailure is SyncSealException)

    val versionFailure = runCatching { sealer.open(ctxDowngraded, sealed) }.exceptionOrNull()
    assertTrue("Version mismatch must fail K4 AAD check", versionFailure is SyncSealException)
  }

  @Test
  fun httpRelayFollowsPampaContractAndMapsNotAllowedAndRetryLater() = runTest {
    val server = MockWebServer()
    server.start()
    try {
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .addHeader("Date", "Tue, 08 Dec 2026 06:00:00 GMT")
          .setBody("""{"records":[],"next":null,"checkpoint":0}"""),
      )
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .addHeader("Date", "Tue, 08 Dec 2026 06:00:01 GMT")
          .setBody("""{"seq":1,"accepted":[{"recordId":"ce_abc","version":1}],"applied":[],"conflicts":[]}"""),
      )

      val relay = PampaUserSyncRelay(
        baseUrl = server.url("/").toString(),
        tokenProvider = { TokenResult.Ok(token = "pampa-demo-tok-123", expiresAtElapsed = 999_999L) },
        epochProvider = { 1 },
        ioDispatcher = Dispatchers.Unconfined,
      )
      val pullResult = relay.pull(UserLocalSyncSpaces.CustomEvents, since = 0L, limit = 50)
      assertTrue(pullResult is SyncPullResult.Rows)
      assertTrue(pullResult.serverTimeMillis > 0L)

      val pushResult = relay.push(
        UserLocalSyncSpaces.CustomEvents,
        SyncPushBatch(
          idempotencyKey = "idem-001",
          changes = listOf(SyncPushChange("ce_abc", 0L, false, SyncSealedPayload(byteArrayOf(1, 2, 3), keyVersion = 1))),
        ),
      )
      assertEquals(1, pushResult.accepted.size)
      assertEquals(1L, pushResult.accepted.single().version)

      val getReq = server.takeRequest()
      assertEquals("GET", getReq.method)
      assertEquals("/v1/sync/custom_events?since=0&limit=50", getReq.path)
      assertEquals("Bearer pampa-demo-tok-123", getReq.getHeader("authorization"))

      val postReq = server.takeRequest()
      assertEquals("POST", postReq.method)
      assertEquals("/v1/sync/custom_events", postReq.path)
      assertEquals("idem-001", postReq.getHeader("idempotency-key"))

      server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":"rate_limited","retryAfter":12}"""))
      val retryErr = runCatching { relay.pull(UserLocalSyncSpaces.CustomEvents, 0L, 10) }.exceptionOrNull()
      assertTrue(retryErr is SyncRelayException)
      assertEquals(SyncFailure.RetryLater(12_000L), (retryErr as SyncRelayException).failure)

      val notAllowedRelay = PampaUserSyncRelay(
        baseUrl = server.url("/").toString(),
        tokenProvider = { TokenResult.NotAllowed },
        epochProvider = { 1 },
        ioDispatcher = Dispatchers.Unconfined,
      )
      val notAllowedErr = runCatching { notAllowedRelay.pull(UserLocalSyncSpaces.CustomEvents, 0L, 10) }.exceptionOrNull()
      assertTrue(notAllowedErr is SyncRelayException)
      assertEquals("not_allowed", ((notAllowedErr as SyncRelayException).failure as SyncFailure.Rejected).code)
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun wipeLocalSyncJournalClearsJournalWithoutTouchingClasseVivaDataAndIsolatesStudents() = runTest {
    val relay = MemorySyncRelay()
    val devStudentA = FakeDeviceStorage(studentId = "STU_A")
    val devStudentB = FakeDeviceStorage(studentId = "STU_B")
    val syncA = newController(devStudentA, relay, node = "device_a_0000001")
    val syncB = newController(devStudentB, relay, node = "device_b_0000002")

    val eventA = CustomEvent(id = "ev-a", title = "Esame A", description = "Nota A", date = "2026-12-15", subject = "FISICA", category = AgendaCategory.EVENT)
    devStudentA.customEvents[eventA.id] = CustomEventEntity(eventA.id, json.encodeToString(eventA), eventA.date, null, null)
    syncA.onCustomEventSaved("STU_A", eventA)
    assertNull(syncA.syncNow().failure)

    assertNull(syncB.syncNow().failure)
    assertTrue("Student B must not see Student A's custom events", devStudentB.customEvents.isEmpty())

    syncA.onSubjectGoalSaved("STU_A", "MATEMATICA", null, 9.0)
    syncA.wipeLocalSyncJournal()
    assertNotNull("ClasseViva session must stay intact after Pampa wipe", devStudentA.sessionStore.session.value)
    assertEquals(1, devStudentA.customEvents.size)
    assertEquals(0, syncA.fluidSync.overview.value.pending)
  }

  @Test
  fun notAllowedErrorShowsInformationalSyncDataNoticeInsteadOfScaryFailure() = runTest {
    val notAllowedRelay = object : SyncRelay {
      override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult =
        throw SyncRelayException(SyncFailure.Rejected("not_allowed", "sync.data not enabled"))
      override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch) =
        throw SyncRelayException(SyncFailure.Rejected("not_allowed", "sync.data not enabled"))
    }
    val dev = FakeDeviceStorage(studentId = "S12345")
    val controller = newController(dev, notAllowedRelay, node = "device_a_0000001")
    val report = controller.syncNow()
    assertNotNull(report.failure)
    val state = controller.uiState.first { it.status.notice != null }
    assertTrue(state.status.notice!!.contains("sync.data"))
    assertEquals(SyncState.IDLE, state.status.state)
  }

  @Test
  fun signedOutAccountSkipsLocalJournalWritesAndClassevivaLogoutWipesLocalJournalOnly() = runTest {
    val relay = MemorySyncRelay()
    val signedOutDev = FakeDeviceStorage(studentId = "S12345")
    val signedOutController = newController(
      signedOutDev,
      relay,
      node = "device_signed_out",
      accountFlow = MutableStateFlow(AccountState.SignedOut),
    )
    val ev = CustomEvent(id = "ev-local", title = "Solo locale", description = "Nota", date = "2026-12-18", subject = "ITALIANO", category = AgendaCategory.EVENT)
    signedOutController.onCustomEventSaved("S12345", ev)
    assertEquals(0, signedOutController.fluidSync.overview.value.pending)

    val devA = FakeDeviceStorage(studentId = "S12345")
    val syncA = newController(devA, relay, node = "device_a_0000001")
    devA.customEvents[ev.id] = CustomEventEntity(ev.id, json.encodeToString(ev), ev.date, null, null)
    syncA.onCustomEventSaved("S12345", ev)
    assertNull(syncA.syncNow().failure)
    assertEquals(1, relay.rows(UserLocalSyncSpaces.CustomEvents).size)

    syncA.onClassevivaAccountCleared()
    assertEquals(0, syncA.fluidSync.overview.value.pending)
    assertEquals("Remote relay record must remain untouched after local Classeviva logout", 1, relay.rows(UserLocalSyncSpaces.CustomEvents).size)
  }

  /** Lo stesso telefono, uno studente dopo l'altro: i colori di chi esce non diventano di chi entra, e non si perdono. */
  @Test
  fun subjectColorsLeaveWithTheirStudentWithoutBeingDeletedFromTheirPampaAccount() = runTest {
    val relay = MemorySyncRelay()
    val phone = FakeDeviceStorage(studentId = "S12345")
    val sync = newController(phone, relay, node = "device_a_0000001")
    val coordinator = SchoolSyncCoordinator(
      json = json, restClient = mockk(relaxed = true), portalClient = mockk(relaxed = true), sessionStore = phone.sessionStore,
      schoolYearStore = mockk(relaxed = true), timetableTemplateStore = mockk(relaxed = true),
      snapshotCacheDao = mockk(relaxed = true), syncMetadataDao = mockk(relaxed = true),
      gradeDao = mockk(relaxed = true), agendaDao = mockk(relaxed = true), changeHistoryDao = mockk(relaxed = true),
      absenceDao = mockk(relaxed = true), communicationDao = mockk(relaxed = true),
      materialDao = mockk(relaxed = true), documentDao = mockk(relaxed = true),
      privateAssetStore = mockk(relaxed = true), predictiveTimetableUseCase = mockk(relaxed = true),
      customEventDao = mockk(relaxed = true), studentScoreDao = mockk(relaxed = true),
      settingsStore = phone.settingsStore, userLocalSync = sync,
    )
    val auth = SchoolAuthRepository(phone.sessionStore, coordinator, mockk(relaxed = true), mockk(relaxed = true))
    val firstStudent = phone.sessionStore.session.value!!
    val blue = mapOf("matematica" to 0xFF3366FF.toInt())
    phone.currentSettings = AppSettings(amoledEnabled = true, subjectColors = blue)
    sync.onSubjectColorChanged("S12345", "matematica", blue.getValue("matematica"))
    assertNull(sync.syncNow().failure)

    auth.logout()

    // Le altre impostazioni sono del telefono e restano.
    assertEquals(AppSettings(amoledEnabled = true), phone.currentSettings)

    phone.sessionStore.writeSession(firstStudent.copy(studentId = "S67890", profile = StudentProfile(id = "S67890")))
    assertNull(sync.syncNow().failure)
    assertEquals("chi entra dopo ha mandato colori non suoi", 1, relay.rows(UserLocalSyncSpaces.SubjectColors).size)
    assertTrue(phone.currentSettings.subjectColors.isEmpty())

    auth.logout()
    phone.sessionStore.writeSession(firstStudent)
    assertNull(sync.syncNow().failure)
    assertEquals("i colori del primo studente sono tornati dal suo account", blue, phone.currentSettings.subjectColors)
  }

  // --- 7° spazio: notification_preferences ------------------------------------------------------------------------

  private fun FakeDeviceStorage.setNotificationSettings(
    preferences: NotificationPreferences,
    periodicSyncEnabled: Boolean = currentSettings.periodicSyncEnabled,
  ) {
    currentSettings = currentSettings.copy(notificationPreferences = preferences, periodicSyncEnabled = periodicSyncEnabled)
  }

  @Test
  fun notificationPreferencesAreTheSeventhSpaceAndSyncBothWaysIncludingPeriodicSync() = runTest {
    assertTrue(UserLocalSyncSpaces.NotificationPreferences in UserLocalSyncSpaces.All)
    assertEquals("notification_preferences", UserLocalSyncSpaces.NotificationPreferences.value)
    assertEquals("Notifiche e sync", UserLocalSyncSpaces.labelOf(UserLocalSyncSpaces.NotificationPreferences))

    val backingRelay = MemorySyncRelay()
    val capturedPushes = mutableListOf<String>()
    val auditingRelay = object : SyncRelay by backingRelay {
      override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch) = backingRelay.push(space, batch).also {
        batch.changes.forEach { change ->
          capturedPushes += change.recordId
          change.payload?.bytes?.let { capturedPushes += it.decodeToString() }
        }
      }
    }
    val devA = FakeDeviceStorage(studentId = "S12345")
    val devB = FakeDeviceStorage(studentId = "S12345")
    var now = 1_760_000_000_000L
    val syncA = newController(devA, auditingRelay, node = "device_a_0000001", clock = { now += 1_000L; now })
    val syncB = newController(devB, auditingRelay, node = "device_b_0000002", clock = { now += 1_000L; now })
    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)

    // A spegne i voti e il sync periodico -> B.
    devA.setNotificationSettings(NotificationPreferences(grades = false), periodicSyncEnabled = false)
    syncA.onNotificationPreferencesChanged(
      "S12345",
      devA.currentSettings.notificationPreferences,
      devA.currentSettings.periodicSyncEnabled,
      setOf(NotificationPreferenceSyncField.GRADES, NotificationPreferenceSyncField.PERIODIC_SYNC),
    )
    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)
    assertEquals(NotificationPreferences(grades = false), devB.currentSettings.notificationPreferences)
    assertFalse(devB.currentSettings.periodicSyncEnabled)

    // Un solo record per studente, con id HMAC: mai studente o token in chiaro sul relay.
    assertEquals(1, backingRelay.rows(UserLocalSyncSpaces.NotificationPreferences).size)
    val wireDump = capturedPushes.joinToString("\n")
    for (forbidden in listOf("S12345", "demo-tok-123", "notif_grades", "periodic_sync_enabled")) {
      assertFalse("Relay payload leaked plaintext '$forbidden'", wireDump.contains(forbidden))
    }

    // B riaccende i voti (ritorno esplicito al default): si propaga comunque ad A, il sync periodico resta spento.
    devB.setNotificationSettings(devB.currentSettings.notificationPreferences.copy(grades = true))
    syncB.onNotificationPreferencesChanged(
      "S12345",
      devB.currentSettings.notificationPreferences,
      devB.currentSettings.periodicSyncEnabled,
      setOf(NotificationPreferenceSyncField.GRADES),
    )
    assertNull(syncB.syncNow().failure)
    assertNull(syncA.syncNow().failure)
    assertEquals(NotificationPreferences(), devA.currentSettings.notificationPreferences)
    assertFalse(devA.currentSettings.periodicSyncEnabled)

    // B riaccende il sync periodico e spegne del tutto le notifiche -> A.
    devB.setNotificationSettings(devB.currentSettings.notificationPreferences.copy(enabled = false), periodicSyncEnabled = true)
    syncB.onNotificationPreferencesChanged(
      "S12345",
      devB.currentSettings.notificationPreferences,
      devB.currentSettings.periodicSyncEnabled,
      setOf(NotificationPreferenceSyncField.ENABLED, NotificationPreferenceSyncField.PERIODIC_SYNC),
    )
    assertNull(syncB.syncNow().failure)
    assertNull(syncA.syncNow().failure)
    assertFalse(devA.currentSettings.notificationPreferences.enabled)
    assertTrue(devA.currentSettings.periodicSyncEnabled)
    assertTrue(devA.currentSettings.notificationPreferences.grades)
  }

  @Test
  fun freshSecondDeviceWithDefaultsNeverOverwritesCustomChoicesAndReceivesThem() = runTest {
    val relay = MemorySyncRelay()
    val devA = FakeDeviceStorage(studentId = "S12345")
    val devB = FakeDeviceStorage(studentId = "S12345")
    var now = 1_760_000_000_000L
    // Scelte personalizzate già presenti su A prima di collegare l'Account Pampa (nessun hook chiamato).
    val customized = NotificationPreferences(notes = false, liveTimetable = false)
    devA.setNotificationSettings(customized, periodicSyncEnabled = false)
    val syncA = newController(devA, relay, node = "device_a_0000001", clock = { now += 1_000L; now })
    assertNull(syncA.syncNow().failure)

    // B arriva dopo (stamp più recenti) con i default di fabbrica: non deve seminarli.
    val syncB = newController(devB, relay, node = "device_b_0000002", clock = { now += 1_000L; now })
    assertNull(syncB.syncNow().failure)
    assertEquals(customized, devB.currentSettings.notificationPreferences)
    assertFalse(devB.currentSettings.periodicSyncEnabled)

    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)
    assertEquals(customized, devA.currentSettings.notificationPreferences)
    assertFalse(devA.currentSettings.periodicSyncEnabled)
    assertEquals(customized, devB.currentSettings.notificationPreferences)

    // Un dispositivo vergine che si collega da solo non scrive nulla sul relay.
    val lonelyRelay = MemorySyncRelay()
    val lonely = FakeDeviceStorage(studentId = "S12345")
    val lonelySync = newController(lonely, lonelyRelay, node = "device_c_0000003", clock = { now += 1_000L; now })
    assertNull(lonelySync.syncNow().failure)
    assertTrue(lonelyRelay.rows(UserLocalSyncSpaces.NotificationPreferences).isEmpty())
  }

  @Test
  fun offlineEditsOfDifferentCategoriesMergePerFieldAndKeepBothChoices() = runTest {
    val relay = MemorySyncRelay()
    val devA = FakeDeviceStorage(studentId = "S12345")
    val devB = FakeDeviceStorage(studentId = "S12345")
    var now = 1_760_000_000_000L
    val syncA = newController(devA, relay, node = "device_a_0000001", clock = { now += 1_000L; now })
    val syncB = newController(devB, relay, node = "device_b_0000002", clock = { now += 1_000L; now })

    // Offline: il telefono spegne le annotazioni, il tablet spegne le assenze.
    devA.setNotificationSettings(NotificationPreferences(notes = false))
    syncA.onNotificationPreferencesChanged(
      "S12345",
      devA.currentSettings.notificationPreferences,
      devA.currentSettings.periodicSyncEnabled,
      setOf(NotificationPreferenceSyncField.NOTES),
    )
    devB.setNotificationSettings(NotificationPreferences(absences = false))
    syncB.onNotificationPreferencesChanged(
      "S12345",
      devB.currentSettings.notificationPreferences,
      devB.currentSettings.periodicSyncEnabled,
      setOf(NotificationPreferenceSyncField.ABSENCES),
    )

    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)
    assertNull(syncA.syncNow().failure)

    val expected = NotificationPreferences(notes = false, absences = false)
    assertEquals(expected, devA.currentSettings.notificationPreferences)
    assertEquals(expected, devB.currentSettings.notificationPreferences)
    assertTrue(devA.currentSettings.periodicSyncEnabled)
    assertTrue(devB.currentSettings.periodicSyncEnabled)
  }

  @Test
  fun remoteNotificationPreferencesInvokeMaterializedCallbackOnlyOnReceivingDevice() = runTest {
    val relay = MemorySyncRelay()
    val devA = FakeDeviceStorage(studentId = "S12345")
    val devB = FakeDeviceStorage(studentId = "S12345")
    var now = 1_760_000_000_000L
    val callsA = mutableListOf<Pair<NotificationPreferences, Boolean>>()
    val callsB = mutableListOf<Pair<NotificationPreferences, Boolean>>()
    val syncA = newController(
      devA, relay, node = "device_a_0000001", clock = { now += 1_000L; now },
      onNotificationPreferencesMaterialized = { prefs, periodic -> callsA += prefs to periodic },
    )
    val syncB = newController(
      devB, relay, node = "device_b_0000002", clock = { now += 1_000L; now },
      onNotificationPreferencesMaterialized = { prefs, periodic -> callsB += prefs to periodic },
    )

    devA.setNotificationSettings(NotificationPreferences(homework = false, test = false), periodicSyncEnabled = false)
    syncA.onNotificationPreferencesChanged(
      "S12345",
      devA.currentSettings.notificationPreferences,
      devA.currentSettings.periodicSyncEnabled,
    )
    assertNull(syncA.syncNow().failure)
    assertNull(syncB.syncNow().failure)

    assertTrue("Il dispositivo ricevente deve riallineare i canali FluidNotify", callsB.isNotEmpty())
    assertEquals(NotificationPreferences(homework = false, test = false) to false, callsB.last())
    assertEquals(NotificationPreferences(homework = false, test = false), devB.currentSettings.notificationPreferences)
    assertTrue("Una modifica locale non rimaterializza se stessa", callsA.isEmpty())

    // Nessun nuovo delta -> nessuna nuova chiamata.
    val before = callsB.size
    assertNull(syncB.syncNow().failure)
    assertEquals(before, callsB.size)
  }

  @Test
  fun backupImportPropagatesNotificationPreferencesAndPeriodicSync() = runTest {
    val legacy = UserLocalBackupSnapshot(
      customEvents = emptyList(),
      subjectGoals = emptyList(),
      timetableTemplates = emptyMap(),
      subjectColors = emptyMap(),
    )
    assertNull(legacy.notificationPreferences)
    assertNull(legacy.periodicSyncEnabled)

    val relay = MemorySyncRelay()
    val dev = FakeDeviceStorage(studentId = "STU_A")
    val peer = FakeDeviceStorage(studentId = "STU_A")
    var now = 1_760_000_000_000L
    val controller = newController(dev, relay, node = "device_backup_np", clock = { now += 1_000L; now })
    val peerSync = newController(peer, relay, node = "device_peer_np", clock = { now += 1_000L; now })
    assertNull(controller.syncNow().failure)
    assertNull(peerSync.syncNow().failure)

    // Il repository ha già scritto le impostazioni importate in DataStore prima di `onBackupImported`.
    val imported = NotificationPreferences(communications = false, agenda = false)
    dev.setNotificationSettings(imported, periodicSyncEnabled = false)
    controller.onBackupImported(
      "STU_A",
      dev.sessionStore.dataEpoch.value,
      legacy.copy(notificationPreferences = imported, periodicSyncEnabled = false),
    )
    assertNull(controller.syncNow().failure)
    assertNull(peerSync.syncNow().failure)

    assertEquals(imported, peer.currentSettings.notificationPreferences)
    assertFalse(peer.currentSettings.periodicSyncEnabled)
  }
}
