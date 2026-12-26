package dev.antigravity.classevivaexpressive.core.data.repository

import androidx.room.Room
import dev.antigravity.classevivaexpressive.core.data.external.ExternalDashboardInvalidator
import dev.antigravity.classevivaexpressive.core.data.sync.NoticeboardServer
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationEntity
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.domain.model.AuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** «Segna lette» sulle circolari scelte e «Segna letta» su una: dal repository al registro finto, col database vero. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class MarkChosenNoticesReadTest {
  private val app = RuntimeEnvironment.getApplication()
  private val db = Room.inMemoryDatabaseBuilder(app, SchoolDatabase::class.java).build()
  private val year = SchoolYearRef(2026, 2027)
  private val store = testSessionStore()
  private val session = checkNotNull(store.session.value)
  private var widgetUpdates = 0

  @After fun close() = db.close()

  @Test fun theChosenOnesAreOneRequestEachAndTheOthersStayUnread() = runBlocking {
    seed(20)
    NoticeboardServer(session).use { server ->
      val result = repository(server).markCommunicationsRead(ids(1..12))

      assertTrue("${result.exceptionOrNull()}", result.isSuccess)
      assertEquals("elenchi scaricati", 0, server.lists.get())
      assertEquals("circolari segnate", 12, server.reads.get())
    }
    assertEquals(ids(13..20), unread())
    // La lettura non spegne la firma ancora da dare.
    assertEquals("PENDING", notice("c1")?.signReply)
  }

  @Test fun atTheFirstTooManyRequestsItStopsAndSaysHowManyAreLeft() = runBlocking {
    seed(50)
    NoticeboardServer(session, acceptedReads = 5).use { server ->
      val result = repository(server).markCommunicationsRead(ids(1..40))

      assertEquals(
        "Troppe richieste a Classeviva: restano 35 comunicazioni da segnare. Riprova tra qualche minuto.",
        result.exceptionOrNull()?.message,
      )
      assertTrue("richieste: ${server.reads.get()}", server.reads.get() in 6..9)
      assertEquals(ids(1..50) - server.accepted.map { "c$it" }.toSet(), unread())
    }
    assertEquals("le 5 accettate cambiano i widget", 1, widgetUpdates)
  }

  /** Cambiando scheda la Bacheca si chiude e l'operazione si interrompe a meta'. */
  @Test fun leavingTheBoardStillUpdatesTheWidgetForTheOnesAlreadyRead() = runBlocking {
    seed(12)
    NoticeboardServer(session, acceptedReads = 5, refusal = null).use { server ->
      val leaving = launch(Dispatchers.IO) { repository(server).markCommunicationsRead(ids(1..12)) }
      withTimeout(10_000) { while (unread().size > 7) delay(10) }
      leaving.cancelAndJoin()
    }
    assertEquals(7, unread().size)
    assertEquals(1, widgetUpdates)
  }

  @Test fun selectionStopsAfterOneRefusal() = runBlocking {
    seed(8)
    NoticeboardServer(session, acceptedReads = 0).use { server ->
      assertTrue(repository(server).markCommunicationsRead(ids(1..8)).isFailure)
      assertEquals(1, server.reads.get())
    }
  }

  @Test fun explicitRefusalIsNotAFilterPageAndMissingRowsAreNotSuccess() = runBlocking {
    seed(2)
    for (code in listOf(403, 200)) {
      NoticeboardServer(session, acceptedReads = 0, refusal = code, errorJson = true).use { server ->
        val repo = repository(server)
        assertTrue(repo.markCommunicationsRead(setOf("c1", "missing")).isFailure)
        assertEquals(0, server.reads.get())
        assertTrue(repo.markCommunicationRead("c1").isFailure)
        assertEquals(ids(1..2), unread())
      }
    }
  }

  @Test fun anEmptyHttp200DoesNotConfirmTheRead() = runBlocking {
    seed(1)
    NoticeboardServer(session, acceptedReads = 0, refusal = 200).use { server ->
      assertTrue(repository(server).markCommunicationRead("c1").isFailure)
      assertEquals(1, server.reads.get())
      assertEquals(ids(1..1), unread())
    }
  }

  @Test fun partiallyReadBoardUpdatesWidgetsToo() = runBlocking {
    seed(4)
    NoticeboardServer(session, acceptedReads = 1).use { server ->
      assertTrue(repository(server).markAllAsRead().isFailure)
    }
    assertEquals(3, unread().size)
    assertEquals(1, widgetUpdates)
  }

  @Test fun aNoticeTheRegisterRefusesStaysUnread() = runBlocking {
    seed(2)
    for (refusal in listOf(429, 403, 500)) {
      NoticeboardServer(session, acceptedReads = 0, refusal = refusal).use { server ->
        val result = repository(server).markCommunicationRead("c1")

        assertTrue("$refusal", result.isFailure)
        assertEquals("$refusal", ids(1..2), unread())
      }
    }
  }

  /** Voluto: chi legge senza rete tiene la lettura sul telefono. */
  @Test fun withoutNetworkTheyAreReadOnThePhone() = runBlocking {
    seed(4)
    val server = NoticeboardServer(session).apply { close() }

    assertTrue(repository(server).markCommunicationRead("c1").isSuccess)
    assertTrue(repository(server).markCommunicationsRead(ids(2..3)).isSuccess)
    assertEquals(ids(4..4), unread())
    assertEquals("PENDING", notice("c1")?.signReply)
  }

  /** Una pagina web di un filtro non e' il registro che dice di no, qualunque codice porti: vale come senza rete. */
  @Test fun aWebPageInsteadOfTheRegisterIsLikeNoNetwork() = runBlocking {
    seed(5)
    listOf(200, 403, 422, 503).forEachIndexed { index, code ->
      NoticeboardServer(session, acceptedReads = 0, refusal = code, webPage = true).use { server ->
        assertTrue("$code", repository(server).markCommunicationRead("c${index + 1}").isSuccess)
      }
    }
    assertEquals(ids(5..5), unread())
    NoticeboardServer(session, acceptedReads = 0, refusal = 429, webPage = true).use { server ->
      assertTrue(repository(server).markCommunicationRead("c5").isFailure)
    }
    assertEquals(ids(5..5), unread())
  }

  @Test fun withAnAccessToRenewTheyAreReadOnThePhone() = runBlocking {
    seed(4)
    val expired = AuthenticationState(rest = RestAuthenticationState.REAUTHENTICATION_REQUIRED)
    store.writeAuthSnapshot(checkNotNull(store.readAuthSnapshot()).copy(authenticationState = expired))
    NoticeboardServer(session, accessReady = false).use { server ->
      assertTrue(repository(server).markCommunicationsRead(ids(1..3)).isSuccess)
      assertEquals(0, server.reads.get())
    }
    assertEquals(ids(4..4), unread())
  }

  /** Token scaduto e rinnovo che in quel momento non riesce: il 401 vuol dire accesso da rinnovare, non un no alla circolare. */
  @Test fun withAnAccessThatCannotBeRenewedNowTheyAreReadOnThePhone() = runBlocking {
    seed(4)
    NoticeboardServer(session, acceptedReads = 0, refusal = 401).use { server ->
      val result = repository(server).markCommunicationsRead(ids(1..3))
      assertTrue("${result.exceptionOrNull()}", result.isSuccess)
    }
    assertEquals(ids(4..4), unread())
  }

  /** Aprire una circolare la segna letta da se': se il registro frena si legge la copia salvata, senza errori. */
  @Test fun openingANoticeIsNotAnErrorWhenTheRegisterRefuses() = runBlocking {
    seed(1)
    NoticeboardServer(session, acceptedReads = 0).use { server ->
      val detail = repository(server).getCommunicationDetail("1", "CF")

      assertNull(detail.exceptionOrNull())
      assertEquals("Anteprima", detail.getOrThrow().content)
      assertTrue(unread().isEmpty())
      assertEquals(1, widgetUpdates)
    }
  }

  private fun ids(range: IntRange) = range.map { "c$it" }.toSet()

  private suspend fun unread() = db.communicationDao().getUnread(session.studentId, year.id).map { it.id }.toSet()

  private suspend fun notice(id: String) = db.communicationDao().getById(session.studentId, year.id, id)

  private suspend fun seed(count: Int) = db.communicationDao().upsertAll(
    (1..count).map {
      CommunicationEntity(
        id = "c$it", studentId = session.studentId, schoolYearId = year.id, pubId = "$it", evtCode = "CF",
        title = "Circolare $it", contentPreview = "Anteprima", sender = "Scuola", date = "2026-10-20", read = false,
        attachments = "[]", category = null, needsAck = it == 1, needsReply = false, needsJoin = false, needsFile = false,
        actions = "[]", noticeboardAttachments = "[]", capabilityState = """{"status":"AVAILABLE","label":"Dettaglio"}""",
      )
    },
  )

  private fun repository(server: NoticeboardServer): SchoolDataRepository {
    val years = mockk<SchoolYearStore> {
      every { observeSelectedSchoolYear() } returns flowOf(year)
      every { currentSchoolYearRef() } returns year
    }
    // Quello che qui non conta e' finto, qualunque cosa sia: la prova non dipende dall'elenco delle dipendenze.
    val parts = listOf(Json, server.client, store, years, db.communicationDao())
    val constructor = SchoolSyncCoordinator::class.java.constructors.single { !it.isSynthetic }
    val arguments = constructor.parameterTypes.map { type ->
      parts.firstOrNull(type::isInstance) ?: mockkClass(type.kotlin, relaxed = true)
    }
    val coordinator = constructor.newInstance(*arguments.toTypedArray()) as SchoolSyncCoordinator
    return SchoolDataRepository(
      json = Json, snapshotCacheDao = db.snapshotCacheDao(), syncMetadataDao = db.syncMetadataDao(),
      customEventDao = db.customEventDao(), studentScoreDao = db.studentScoreDao(),
      downloadRecordDao = db.downloadRecordDao(), seenGradeDao = db.seenGradeDao(), subjectGoalDao = db.subjectGoalDao(),
      changeHistoryDao = db.changeHistoryDao(), gradeDao = db.gradeDao(), agendaDao = db.agendaDao(),
      agendaCategoryOverrideDao = db.agendaCategoryOverrideDao(), homeworkCompletionDao = db.homeworkCompletionDao(),
      absenceDao = db.absenceDao(), communicationDao = db.communicationDao(), attachmentCacheDao = db.attachmentCacheDao(),
      materialDao = db.materialDao(), documentDao = db.documentDao(), syncCoordinator = coordinator, downloadManager = mockk(),
      sessionStore = store, schoolYearStore = years, timetableTemplateStore = mockk(), capabilityResolver = mockk(),
      predictiveTimetableUseCase = mockk(),
      externalDashboardInvalidators = setOf(object : ExternalDashboardInvalidator {
        override suspend fun invalidateDashboard() { widgetUpdates++ }
      }),
      context = app, reminderRefresher = SchoolReminderRefresher.NoOp,
    )
  }
}
