package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapability
import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapabilityMode
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkDetail
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.RegistroFeature
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeworkLogicTest {

  private val today = LocalDate.of(2026, 3, 10)

  @Test
  fun groupsByDueInBucketOrderWithOverdueNewestFirst() {
    val list = listOf(
      hw("later", due = today.plusDays(20)),
      hw("old-overdue", due = today.minusDays(9)),
      hw("tomorrow", due = today.plusDays(1)),
      hw("today", due = today),
      hw("week", due = today.plusDays(4)),
      hw("recent-overdue", due = today.minusDays(1)),
      hw("no-date", due = null),
    )

    val groups = groupHomeworkByDue(list, today)

    assertEquals(
      listOf(HomeworkBucket.Today, HomeworkBucket.Tomorrow, HomeworkBucket.ThisWeek, HomeworkBucket.Later, HomeworkBucket.Overdue),
      groups.map { it.first },
    )
    assertEquals(listOf("later", "no-date"), groups.first { it.first == HomeworkBucket.Later }.second.map { it.id })
    assertEquals(listOf("recent-overdue", "old-overdue"), groups.first { it.first == HomeworkBucket.Overdue }.second.map { it.id })
  }

  @Test
  fun heroCountsOnlyWhatIsStillInTime() {
    val list = listOf(
      hw("a", due = today.plusDays(1)),
      hw("b", due = today.plusDays(1), done = true),
      hw("c", due = today.plusDays(3)),
      hw("late", due = today.minusDays(2)),
      hw("late-done", due = today.minusDays(2), done = true),
    )

    val counts = homeworkHeroCounts(list, today)

    assertEquals(2, counts.active)
    assertEquals(1, counts.done)
    assertEquals(3, counts.inTime)
    assertEquals(1, counts.dueTomorrow)
    assertEquals(1f / 3f, counts.doneFraction, 0.001f)
  }

  @Test
  fun filtersTodoAllAndSubject() {
    val list = listOf(
      hw("math", subject = "MATEMATICA"),
      hw("math-done", subject = "Matematica", done = true),
      hw("eng", subject = "LINGUA E CULTURA STRANIERA INGLESE"),
      hw("untagged", subject = "", description = "Chimica: studiare pag. 4"),
    )

    assertEquals(listOf("math", "eng", "untagged"), filterHomework(list, HomeworkFilterTodo, "").map { it.id })
    assertEquals(4, filterHomework(list, HomeworkFilterAll, "").size)
    assertEquals(listOf("math"), filterHomework(list, "${HomeworkFilterSubjectPrefix}matematica", "").map { it.id })
    assertEquals(listOf("untagged"), filterHomework(list, "${HomeworkFilterSubjectPrefix}scienze", "").map { it.id })
    assertEquals(listOf("eng"), filterHomework(list, HomeworkFilterAll, "inglese").map { it.id })
  }

  @Test
  fun subjectChipsOnlyForSubjectsWithOpenHomework() {
    val chips = homeworkSubjectChips(
      listOf(
        hw("1", subject = "MATEMATICA"),
        hw("2", subject = "matematica"),
        hw("3", subject = "FISICA", done = true),
        hw("4", subject = "ITALIANO"),
      ),
    )

    assertEquals(listOf("Italiano", "Matematica"), chips.map { it.label })
    assertEquals("${HomeworkFilterSubjectPrefix}matematica", chips.last().id)
  }

  @Test
  fun doneOverridesWinUntilTheRepositoryCatchesUp() {
    val stored = listOf(hw("a"), hw("b"))
    val overrides = mapOf("a" to true)

    assertTrue(applyDoneOverrides(stored, overrides).first { it.id == "a" }.done)
    assertEquals(overrides, pruneDoneOverrides(stored, overrides))

    val caughtUp = listOf(hw("a", done = true), hw("b"))
    assertTrue(pruneDoneOverrides(caughtUp, overrides).isEmpty())
  }

  @Test
  fun submitButtonOnlyWithAnAddressOtherwiseTheSite() {
    val homework = hw("a")
    val address = "https://web.spaggiari.eu/consegna"
    // La capacità è sempre dichiarata attiva: da sola non basta, la consegna non saprebbe dove andare.
    val enabled = detail(homework, FeatureCapability(RegistroFeature.HOMEWORKS, FeatureCapabilityMode.DIRECT_PORTAL, enabled = true))
    val disabled = detail(homework, FeatureCapability(RegistroFeature.HOMEWORKS, FeatureCapabilityMode.DIRECT_PORTAL, enabled = false))
      .copy(submitUrl = address)
    val unsupported = detail(homework, FeatureCapability(RegistroFeature.HOMEWORKS, FeatureCapabilityMode.UNSUPPORTED, enabled = true))
      .copy(submitUrl = address)
    val section = enabled.copy(homework = homework.copy(source = HomeworkSource.DEDICATED))
    val portal = detail(
      homework.copy(attachments = listOf(RemoteAttachment(id = "p", name = "Consegna", url = "https://web.spaggiari.eu/x", portalOnly = true))),
      capability = null,
    )

    assertEquals(HomeworkSubmitMode.None, enabled.submitMode())
    assertEquals(HomeworkSubmitMode.Portal, section.submitMode())
    assertNull(section.portalSubmitUrl())
    assertEquals(HomeworkSubmitMode.InApp, section.copy(submitUrl = address).submitMode())
    assertEquals(HomeworkSubmitMode.None, disabled.submitMode())
    assertEquals(HomeworkSubmitMode.None, unsupported.submitMode())
    assertEquals(HomeworkSubmitMode.None, (null as HomeworkDetail?).submitMode())
    assertEquals(HomeworkSubmitMode.Portal, portal.submitMode())
    assertEquals("https://web.spaggiari.eu/x", portal.portalSubmitUrl())
  }

  @Test
  fun submissionAttachmentLimitIsFiveMegabytes() {
    assertFalse(submissionAttachmentTooLarge(null))
    assertFalse(submissionAttachmentTooLarge(5L * 1024 * 1024))
    assertTrue(submissionAttachmentTooLarge(5L * 1024 * 1024 + 1))
  }

  @Test
  fun externalLinksGoToTheBrowserAndFilesToTheViewer() {
    assertTrue(RemoteAttachment(id = "1", name = "Video lezione", url = "https://youtube.com/watch?v=x").isExternalLink())
    assertFalse(RemoteAttachment(id = "2", name = "esercizi.pdf", url = "https://example.org/esercizi.pdf").isExternalLink())
    assertFalse(RemoteAttachment(id = "3", name = "Scheda", url = "https://web.spaggiari.eu/file/3").isExternalLink())
    assertFalse(RemoteAttachment(id = "4", name = "Scheda", url = "https://example.org/a", mimeType = "application/pdf").isExternalLink())
    assertFalse(RemoteAttachment(id = "5", name = "Allegato", url = null).isExternalLink())
    assertFalse(RemoteAttachment(id = "6", name = "Portale", url = "https://example.org/a", portalOnly = true).isExternalLink())
  }

  private fun hw(
    id: String,
    due: LocalDate? = today.plusDays(2),
    done: Boolean = false,
    subject: String = "MATEMATICA",
    description: String = "Esercizi $id",
  ) = Homework(
    id = id,
    subject = subject,
    description = description,
    dueDate = due?.toString().orEmpty(),
    done = done,
  )

  private fun detail(homework: Homework, capability: FeatureCapability?) =
    HomeworkDetail(homework = homework, fullText = homework.description, capability = capability)
}
