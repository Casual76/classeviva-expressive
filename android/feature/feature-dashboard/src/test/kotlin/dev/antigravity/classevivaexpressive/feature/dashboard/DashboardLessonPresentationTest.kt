package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import org.junit.Assert.assertEquals
import org.junit.Test
import dev.antigravity.fluidengine.ui.theme.FluidTone

class DashboardLessonPresentationTest {
  @Test
  fun signedLessonWithoutTopic_hasNoPlaceholderAndNoSignedBadge() {
    val lesson = Lesson(
      id = "lesson-1",
      subject = "Matematica",
      date = "2026-05-15",
      time = "08:00",
      durationMinutes = 60,
      topic = "",
      teacher = "Rossi",
      isSigned = true,
    )

    val presentation = lesson.toDashboardPresentation()

    assertEquals("", presentation.subtitle)
    assertEquals(FluidTone.Success, presentation.tone)
    assertEquals("60 min", presentation.badgeLabel)
    assertEquals(FluidTone.Info, presentation.badgeTone)
  }

  @Test
  fun unsignedLessonWithoutTopic_staysNeutral() {
    val lesson = Lesson(
      id = "lesson-2",
      subject = "Italiano",
      date = "2026-05-15",
      time = "09:00",
      durationMinutes = 60,
    )

    val presentation = lesson.toDashboardPresentation()

    assertEquals("", presentation.subtitle)
    assertEquals(FluidTone.Neutral, presentation.tone)
    assertEquals("60 min", presentation.badgeLabel)
    assertEquals(FluidTone.Info, presentation.badgeTone)
  }

  @Test
  fun lessonWithTeacherButUnsigned_staysNeutral() {
    val lesson = Lesson(
      id = "lesson-3",
      subject = "Fisica",
      date = "2026-05-15",
      time = "10:00",
      durationMinutes = 60,
      teacher = "Bianchi",
      isSigned = false,
    )

    val presentation = lesson.toDashboardPresentation()

    assertEquals("", presentation.subtitle)
    assertEquals(FluidTone.Neutral, presentation.tone)
    assertEquals("60 min", presentation.badgeLabel)
    assertEquals(FluidTone.Info, presentation.badgeTone)
  }

  @Test
  fun lessonWithTopic_showsTheTopic() {
    val lesson = Lesson(
      id = "lesson-4",
      subject = "Storia",
      date = "2026-05-15",
      time = "11:00",
      durationMinutes = 60,
      topic = "  La rivoluzione francese ",
      isSigned = true,
    )

    val presentation = lesson.toDashboardPresentation()

    assertEquals("La rivoluzione francese", presentation.subtitle)
    assertEquals(FluidTone.Success, presentation.tone)
  }
}
