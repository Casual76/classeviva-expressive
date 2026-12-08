package dev.antigravity.classevivaexpressive.feature.lessons

import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityStatus
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingTeacher
import dev.antigravity.classevivaexpressive.core.domain.model.ProfessorStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfessorsMatchingTest {

  // ── Nomi ──────────────────────────────────────────────────────────────────

  @Test
  fun sameName_differentCaseAndOrder_matches() {
    assertTrue(teacherNamesMatch("ROSSI MARIO", "Mario Rossi"))
    assertTrue(teacherNamesMatch("rossi mario", "ROSSI  MARIO "))
  }

  @Test
  fun honorificsAndAccents_areIgnored() {
    assertTrue(teacherNamesMatch("Prof.ssa NICCOLÒ Anna", "niccolo anna"))
    assertTrue(teacherNamesMatch("Prof. Bianchi Luca", "BIANCHI LUCA"))
    assertTrue(teacherNamesMatch("Dott.ssa D'Amico Sara", "D'AMICO SARA"))
  }

  @Test
  fun initial_matchesFullFirstName() {
    assertTrue(teacherNamesMatch("ROSSI M.", "Rossi Mario"))
  }

  @Test
  fun surnameAlone_matchesFullName() {
    assertTrue(teacherNamesMatch("Rossi", "ROSSI MARIO"))
  }

  @Test
  fun differentFirstName_doesNotMatch() {
    assertFalse(teacherNamesMatch("ROSSI MARIO", "ROSSI ANNA"))
  }

  @Test
  fun onlyInitials_orBlank_doNotMatch() {
    assertFalse(teacherNamesMatch("R. M.", "Rossi Mario"))
    assertFalse(teacherNamesMatch("", "Rossi Mario"))
    assertFalse(teacherNamesMatch(null, "Rossi Mario"))
    assertFalse(teacherNamesMatch("Prof.", "Prof."))
  }

  // ── Materiali ─────────────────────────────────────────────────────────────

  @Test
  fun materials_matchedByNormalizedTeacherName_newestFirst() {
    val materials = listOf(
      material("m1", "Rossi Mario", sharedAt = "2026-10-01"),
      material("m2", "BIANCHI LUCA", sharedAt = "2026-11-01"),
      material("m3", "Prof. ROSSI MARIO", sharedAt = "2026-11-20"),
    )

    val shared = materialsSharedBy("ROSSI MARIO", materials)

    assertEquals(listOf("m3", "m1"), shared.map { it.id })
  }

  @Test
  fun materials_areCapped() {
    val materials = (1..10).map { material("m$it", "ROSSI MARIO", sharedAt = "2026-11-%02d".format(it)) }
    assertEquals(ProfessorMaterialsLimit, materialsSharedBy("ROSSI MARIO", materials).size)
  }

  // ── Colloqui ──────────────────────────────────────────────────────────────

  @Test
  fun meetingTeacher_isFoundBySurnameAndName() {
    val teachers = listOf(
      MeetingTeacher(id = "t1", name = "Bianchi Luca"),
      MeetingTeacher(id = "t2", name = "Rossi Mario", subject = "Matematica"),
    )
    assertEquals("t2", meetingTeacherFor("ROSSI MARIO", teachers)?.id)
  }

  @Test
  fun meetingTeacher_ambiguousSurname_prefersExactName() {
    val teachers = listOf(
      MeetingTeacher(id = "t1", name = "Rossi"),
      MeetingTeacher(id = "t2", name = "Rossi Mario"),
    )
    assertEquals("t2", meetingTeacherFor("ROSSI MARIO", teachers)?.id)
  }

  @Test
  fun meetingTeacher_ambiguousWithoutExactName_isNull() {
    val teachers = listOf(
      MeetingTeacher(id = "t1", name = "Rossi Mario"),
      MeetingTeacher(id = "t2", name = "Rossi Maria"),
    )
    // «Rossi» da solo corrisponde a entrambi: meglio nessun tasto che la persona sbagliata.
    assertNull(meetingTeacherFor("ROSSI", teachers))
  }

  @Test
  fun meetingTeacher_absent_isNull() {
    assertNull(meetingTeacherFor("ROSSI MARIO", listOf(MeetingTeacher(id = "t1", name = "Verdi Giulia"))))
    assertNull(meetingTeacherFor("ROSSI MARIO", emptyList()))
  }

  // ── Lezioni ───────────────────────────────────────────────────────────────

  @Test
  fun recentLessons_signedWithTopic_newestFirst_deduplicated() {
    val lessons = listOf(
      lesson("l1", "2026-11-03", "08:00", topic = "Limiti"),
      lesson("l2", "2026-11-05", "09:00", topic = "Derivate"),
      lesson("l3", "2026-11-05", "10:00", topic = "derivate "),
      lesson("l4", "2026-11-06", "08:00", topic = "   "),
      lesson("l5", "2026-11-07", "08:00", topic = "Integrali", signed = false),
      lesson("l6", "2026-11-08", "08:00", topic = "Vettori", teacher = "BIANCHI LUCA"),
      lesson("l7", "2026-11-09", "08:00", topic = "Integrali", teacher = "Rossi Mario"),
    )

    val topics = recentLessonTopics("ROSSI MARIO", lessons)

    assertEquals(listOf("Integrali", "derivate", "Limiti"), topics.map { it.topic })
    assertEquals("2026-11-09", topics.first().date)
  }

  @Test
  fun recentLessons_areCapped() {
    val lessons = (1..9).map { lesson("l$it", "2026-11-0$it", "08:00", topic = "Argomento $it") }
    val topics = recentLessonTopics("ROSSI MARIO", lessons)
    assertEquals(ProfessorRecentLessonsLimit, topics.size)
    assertEquals("Argomento 9", topics.first().topic)
  }

  @Test
  fun buildLinks_combinesAllSources_perTeacher() {
    val links = buildProfessorLinks(
      teacherNames = listOf("ROSSI MARIO", "VERDI GIULIA"),
      lessons = listOf(lesson("l1", "2026-11-03", "08:00", topic = "Limiti")),
      materials = listOf(material("m1", "Rossi Mario", sharedAt = "2026-11-01")),
      meetingTeachers = listOf(MeetingTeacher(id = "t1", name = "Rossi Mario")),
    )

    val rossi = links.getValue("ROSSI MARIO")
    assertEquals(1, rossi.recentLessons.size)
    assertEquals(1, rossi.materials.size)
    assertEquals("t1", rossi.meetingTeacher?.id)
    assertEquals(ProfessorLinks.Empty, links.getValue("VERDI GIULIA"))
  }

  // ── Assenze probabili ─────────────────────────────────────────────────────

  @Test
  fun absenceChip_isDayAndShortItalianMonth() {
    assertEquals("12 nov", absenceChipLabel("2026-11-12"))
    assertEquals("3 gen", absenceChipLabel("2027-01-03T10:00:00"))
    assertEquals("31 dic", absenceChipLabel("2026-12-31"))
  }

  @Test
  fun absenceChip_invalidDate_isNull() {
    assertNull(absenceChipLabel("ieri"))
    assertNull(absenceChipLabel(""))
  }

  @Test
  fun absenceChips_newestFirst_skipInvalid_capped() {
    val labels = absenceChipLabels(listOf("2026-11-12", "non-una-data", "2026-11-28", "2026-10-02"))
    assertEquals(listOf("28 nov", "12 nov", "2 ott"), labels)
    assertEquals(2, absenceChipLabels(listOf("2026-11-12", "2026-11-28", "2026-10-02"), limit = 2).size)
  }

  // ── Testi ─────────────────────────────────────────────────────────────────

  @Test
  fun summaryMeta_isShortAndItalian() {
    assertEquals("Media 7,3 · Rigore 64", professorSummaryMeta(7.25, 4, 64))
    assertEquals("Nessun voto · Rigore 20", professorSummaryMeta(null, 0, 20))
    assertEquals("1 voto · Rigore 30", professorSummaryMeta(null, 1, 30))
  }

  @Test
  fun ariaPage_carriesTeacherFactsAndLinks() {
    val page = professorAriaPage(
      prof = stats(),
      links = ProfessorLinks(
        recentLessons = listOf(ProfessorLessonTopic("l1", "2026-11-03", "Matematica", "Limiti")),
        meetingTeacher = MeetingTeacher(id = "t1", name = "Rossi Mario"),
      ),
    )

    assertEquals("professor_detail", page.kind)
    assertTrue(page.untrusted)
    assertTrue(page.lines.any { it.startsWith("Presenza stimata: 80%") })
    assertTrue(page.lines.any { it.contains("Limiti") })
    assertTrue(page.lines.any { it == "Probabili assenze recenti: 28 nov, 12 nov" })
    assertTrue("Cosa chiedo al colloquio?" in page.suggestions)
  }

  @Test
  fun profileFacts_haveNoEmoji() {
    val facts = professorProfileFacts(stats())
    assertEquals(
      listOf(
        "Presente per 6 settimane di fila al massimo.",
        "Il giorno in cui firma più lezioni è il martedì.",
      ),
      facts,
    )
  }

  // ── Dati di prova ─────────────────────────────────────────────────────────

  private fun material(id: String, teacher: String, sharedAt: String) = MaterialItem(
    id = id,
    teacherId = "t-$teacher",
    teacherName = teacher,
    folderId = "f1",
    folderName = "Cartella",
    title = "Materiale $id",
    objectId = "o-$id",
    objectType = "file",
    sharedAt = sharedAt,
    capabilityState = CapabilityState(status = CapabilityStatus.AVAILABLE),
  )

  private fun lesson(
    id: String,
    date: String,
    time: String,
    topic: String?,
    teacher: String = "ROSSI MARIO",
    signed: Boolean = true,
  ) = Lesson(
    id = id,
    subject = "MATEMATICA",
    date = date,
    time = time,
    durationMinutes = 60,
    topic = topic,
    teacher = teacher,
    isSigned = signed,
  )

  private fun stats() = ProfessorStats(
    teacherName = "ROSSI MARIO",
    subjects = listOf("MATEMATICA"),
    expectedDays = 20,
    actualDays = 16,
    presenceRate = 0.8f,
    absenceDays = listOf("2026-11-12", "2026-11-28"),
    gradeCount = 4,
    averageGrade = 7.25,
    mostFrequentGradeType = "Scritto",
    strictnessScore = 64,
    strictnessLabel = "Esigente",
    evaluationDensity = 0.2f,
    writtenExamRatio = 0.5f,
    avgGradeWeight = 1f,
    topicCoverageRate = 0.9f,
    longestPresenceStreakWeeks = 6,
    favoriteDayOfWeek = 2,
    funNickname = "Il Metodico",
  )
}
