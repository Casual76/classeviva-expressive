package dev.antigravity.classevivaexpressive.feature.dashboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.fluidengine.ui.fluid.FluidVividColors
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardHomeTest {

  // Martedi' 8 dicembre 2026.
  private val today = LocalDate.of(2026, 12, 8)
  private val tomorrow = today.plusDays(1)

  private fun agenda(
    id: String,
    date: String,
    category: AgendaCategory,
    subject: String? = null,
    time: String? = null,
    done: Boolean = false,
  ) = AgendaItem(id = id, title = "Titolo $id", subtitle = "", date = date, time = time, subject = subject, category = category, done = done)

  private fun communication(
    id: String,
    ack: Boolean = false,
    reply: Boolean = false,
    join: Boolean = false,
    file: Boolean = false,
  ) = Communication(
    id = id, pubId = id, evtCode = "CF", title = "Circolare $id", contentPreview = "", sender = "Preside",
    date = "2026-12-07", read = false, needsAck = ack, needsReply = reply, needsJoin = join, needsFile = file,
  )

  private fun note(id: String, read: Boolean) = Note(
    id = id, categoryCode = "NTCL", categoryLabel = "Nota", title = id, contentPreview = "", date = "2026-12-01",
    author = "Prof", read = read, severity = "",
  )

  // ─── Da fare ──────────────────────────────────────────────────────────────

  @Test
  fun todos_areEmptyWhenNothingNeedsAnAction() {
    val snapshot = DashboardSnapshot(
      unreadCommunications = listOf(communication("plain")),
      upcomingItems = listOf(agenda("far", "2026-12-15", AgendaCategory.ASSESSMENT, "STORIA")),
      highlightedNotes = listOf(note("letta", read = true)),
    )
    assertTrue(buildDashboardTodos(snapshot, today).isEmpty())
  }

  @Test
  fun todos_listEveryRealActionInOrder() {
    val verifica = agenda("v", tomorrow.toString(), AgendaCategory.ASSESSMENT, "STORIA")
    val compito = agenda("c", tomorrow.toString(), AgendaCategory.HOMEWORK, "MATEMATICA")
    val firma = communication("firma", ack = true)
    val snapshot = DashboardSnapshot(
      upcomingItems = listOf(
        verifica,
        compito,
        agenda("fatto", tomorrow.toString(), AgendaCategory.HOMEWORK, "FISICA", done = true),
      ),
      unreadCommunications = listOf(firma, communication("plain")),
      pendingAbsenceJustificationsCount = 2,
      highlightedNotes = listOf(note("n1", read = false)),
    )

    val todos = buildDashboardTodos(snapshot, today)

    assertEquals(
      listOf(
        "Verifica domani: Storia",
        "Compito per domani: Matematica",
        "1 circolare da firmare",
        "2 giustificazioni da inviare",
        "1 nota da leggere",
      ),
      todos.map { it.label },
    )
    assertEquals(DashboardTarget.AgendaEntry(verifica), todos[0].target)
    assertEquals(DashboardTarget.AgendaEntry(compito), todos[1].target)
    assertEquals(DashboardTarget.CommunicationEntry(firma), todos[2].target)
    assertEquals(DashboardTarget.Absences, todos[3].target)
    assertEquals(DashboardTarget.Notes, todos[4].target)
  }

  @Test
  fun todos_groupManyOfAKindAndOpenTheList() {
    val snapshot = DashboardSnapshot(
      upcomingItems = listOf(
        agenda("c1", tomorrow.toString(), AgendaCategory.HOMEWORK),
        agenda("c2", tomorrow.toString(), AgendaCategory.HOMEWORK),
        agenda("c3", tomorrow.toString(), AgendaCategory.HOMEWORK),
      ),
      unreadCommunications = listOf(
        communication("a", ack = true),
        communication("b", ack = true),
        // Chiede file e firma: conta una volta sola, per l'azione piu' impegnativa.
        communication("c", ack = true, file = true),
        communication("d", reply = true),
        communication("e", join = true),
      ),
      pendingAbsenceJustificationsCount = 1,
    )

    val todos = buildDashboardTodos(snapshot, today)

    assertEquals(
      listOf(
        "3 compiti per domani",
        "1 file da caricare",
        "1 circolare a cui rispondere",
        "1 adesione a cui rispondere",
        "2 circolari da firmare",
        "1 giustificazione da inviare",
      ),
      todos.map { it.label },
    )
    assertEquals(DashboardTarget.Agenda, todos[0].target)
    assertEquals(DashboardTarget.Communications, todos[4].target)
  }

  @Test
  fun todos_keepReadNoticesWhoseSignatureOrJoinIsStillOpen() {
    // Aprire una circolare non risponde alla scuola: resta nel «Da fare» finche' non c'e' una risposta.
    val signOpen = communication("s", ack = true).copy(read = true, signReply = NoticeboardReply.PENDING)
    val joinOpen = communication("j", join = true).copy(read = true, joinReply = NoticeboardReply.PENDING)
    val joinAnswered = communication("k", join = true).copy(read = true, joinReply = NoticeboardReply.YES)
    val snapshot = DashboardSnapshot(openRequestCommunications = listOf(signOpen, joinOpen, joinAnswered))

    val todos = buildDashboardTodos(snapshot, today)

    assertEquals(listOf("1 adesione a cui rispondere", "1 circolare da firmare"), todos.map { it.label })
    assertEquals(DashboardTarget.CommunicationEntry(joinOpen), todos[0].target)
    assertEquals(DashboardTarget.CommunicationEntry(signOpen), todos[1].target)
  }

  @Test
  fun todos_useTheNextSchoolDayName() {
    val friday = LocalDate.of(2026, 12, 11)
    val monday = LocalDate.of(2026, 12, 14)
    val snapshot = DashboardSnapshot(
      upcomingItems = listOf(agenda("v", monday.toString(), AgendaCategory.ASSESSMENT, "INGLESE")),
    )
    assertEquals(listOf("Verifica lunedì: Inglese"), buildDashboardTodos(snapshot, friday, monday).map { it.label })
  }

  @Test
  fun todos_capAssessmentRows() {
    val snapshot = DashboardSnapshot(
      upcomingItems = (1..4).map { agenda("v$it", tomorrow.toString(), AgendaCategory.ASSESSMENT, "MATERIA $it") },
    )
    val labels = buildDashboardTodos(snapshot, today).map { it.label }
    assertEquals(3, labels.size)
    assertEquals("Altre 2 verifiche domani", labels.last())
  }

  // ─── Bento ────────────────────────────────────────────────────────────────

  @Test
  fun kpis_averageWithNewGradesBadgeAndNextDeadline() {
    val grade = Grade(id = "g", subject = "STORIA", valueLabel = "8", numericValue = 8.0, date = "2026-12-07", type = "Orale")
    val deadline = agenda("v", tomorrow.toString(), AgendaCategory.ASSESSMENT, "STORIA")
    val snapshot = DashboardSnapshot(
      averageLabel = "7,46",
      averageNumeric = 7.46,
      unseenGrades = listOf(grade, grade.copy(id = "h")),
      upcomingItems = listOf(agenda("evento", today.toString(), AgendaCategory.EVENT), deadline),
    )

    val (average, next) = buildDashboardKpis(snapshot, today)

    assertEquals("7,46", average.value)
    // In Voti la media e' del periodo: qui si dice che e' di tutto l'anno.
    assertEquals("tutto l'anno, tutte le materie", average.detail)
    assertEquals("2 nuovi", average.badge)
    assertEquals("Prossima scadenza", next.label)
    assertEquals("Domani", next.value)
    assertEquals("Verifica · Storia", next.detail)
    assertEquals(DashboardTarget.AgendaEntry(deadline), next.target)
  }

  @Test
  fun kpis_neverShowAZeroBadgeAndFallBackToAbsences() {
    val snapshot = DashboardSnapshot(
      recentAbsences = listOf(AbsenceRecord(id = "a", date = "2026-11-30", type = AbsenceType.ABSENCE, justified = true)),
    )

    val (average, second) = buildDashboardKpis(snapshot, today)

    assertEquals("--", average.value)
    // Un voto può esserci e non fare media (un blu, un giudizio): «nessun voto ancora» sarebbe falso.
    assertEquals("nessun voto che fa media", average.detail)
    assertNull(average.badge)
    assertEquals("Assenze", second.label)
    assertEquals("30 nov", second.value)
    assertEquals(DashboardTarget.Absences, second.target)

    val pending = buildDashboardKpis(DashboardSnapshot(pendingAbsenceJustificationsCount = 3), today)[1]
    assertEquals("3", pending.value)
    assertEquals("da giustificare", pending.detail)
  }

  // ─── In arrivo ────────────────────────────────────────────────────────────

  @Test
  fun upcoming_saysTheDayOnceAndHidesFakeMidnight() {
    val rows = upcomingRowPresentations(
      listOf(
        agenda("a", tomorrow.toString(), AgendaCategory.ASSESSMENT, time = "00:00"),
        agenda("b", tomorrow.toString(), AgendaCategory.HOMEWORK, time = "10:30"),
        agenda("c", "2026-12-11", AgendaCategory.EVENT, time = null),
        agenda("d", "2026-12-11", AgendaCategory.EVENT, time = ""),
      ),
      today,
    )

    assertEquals(listOf("Domani", "10:30", "Ven 11 dic", null), rows.map { it.eyebrow })
  }

  @Test
  fun meaningfulClock_dropsMidnightAndJunk() {
    assertNull(meaningfulClock("00:00"))
    assertNull(meaningfulClock("0:00:00"))
    assertNull(meaningfulClock(null))
    assertEquals("8:15", meaningfulClock("08:15"))
  }

  // ─── Testata ──────────────────────────────────────────────────────────────

  @Test
  fun headerSubtitle_isJustTheDateAtRest() {
    val now = 1_000_000_000_000L
    val fresh = SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = now - 60_000L)
    assertEquals("Mar 8 dic", dashboardHeaderSubtitle(today, fresh, "Aggiornato 1 min fa", now))
  }

  @Test
  fun headerSubtitle_speaksOnlyWhenSyncHasSomethingToSay() {
    val now = 1_000_000_000_000L
    assertEquals("Mar 8 dic · Aggiornamento…", dashboardHeaderSubtitle(today, SyncStatus(state = SyncState.SYNCING), "", now))
    assertEquals("Mar 8 dic · Offline", dashboardHeaderSubtitle(today, SyncStatus(state = SyncState.OFFLINE), "", now))
    assertEquals(
      "Mar 8 dic · Aggiornamento non riuscito",
      dashboardHeaderSubtitle(today, SyncStatus(state = SyncState.ERROR), "", now),
    )
    val stale = SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = now - StaleSyncMillis - 1)
    assertEquals("Mar 8 dic · Aggiornato 7 ore fa", dashboardHeaderSubtitle(today, stale, "Aggiornato 7 ore fa", now))
  }

  // ─── Voti ─────────────────────────────────────────────────────────────────

  @Test
  fun shortGradeType_keepsTheFirstWord() {
    assertEquals("Scritto", shortGradeType("Scritto/Grafico"))
    assertEquals("Orale", shortGradeType("orale"))
    assertEquals("Voto", shortGradeType(" "))
  }

  // ─── Contrasto della card vivida ──────────────────────────────────────────

  private fun secondaryContrast(colors: FluidVividColors, background: Color): Float =
    vividContrast(colors.content.copy(alpha = VividSecondaryAlpha).compositeOver(background), background)

  @Test
  fun vividCard_secondaryTextReachesAA() {
    // Il blu medio del Tab S9: con il secondario a 0,78 faceva 3,4:1.
    val blues = listOf(Color(0xFF3B82F6), Color(0xFF4F7FE0), Color(0xFF2F6FDB), Color(0xFF6C8EF5))
    blues.forEach { blue ->
      val colors = legibleVividColors(FluidVividColors.from(blue))
      assertTrue("start ${secondaryContrast(colors, colors.start)}", secondaryContrast(colors, colors.start) >= VividMinContrast)
      assertTrue("end ${secondaryContrast(colors, colors.end)}", secondaryContrast(colors, colors.end) >= VividMinContrast)
    }
  }

  @Test
  fun vividCard_alreadyLegibleColorsAreUntouched() {
    val navy = FluidVividColors.from(Color(0xFF0B1F4D))
    assertEquals(navy, legibleVividColors(navy))
  }
}
