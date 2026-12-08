package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    assertNull(presentation.durationLabel)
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
    assertNull(presentation.durationLabel)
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
    assertNull(presentation.durationLabel)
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

  @Test
  fun standardDuration_isHidden_nonStandardIsShown() {
    val day = listOf(
      Lesson(id = "a", subject = "Storia", date = "2026-05-15", time = "08:00", durationMinutes = 60),
      Lesson(id = "b", subject = "Fisica", date = "2026-05-15", time = "09:00", durationMinutes = 60),
      Lesson(id = "c", subject = "Arte", date = "2026-05-15", time = "10:00", durationMinutes = 120),
    )
    val standard = day.standardDurationMinutes()

    assertEquals(60, standard)
    assertNull(day[0].toDashboardPresentation(standard).durationLabel)
    assertEquals("120 min", day[2].toDashboardPresentation(standard).durationLabel)
    assertEquals("8:00", day[0].toDashboardPresentation(standard).startLabel)
  }

  @Test
  fun signedFlag_isCarriedForTheCheckMark() {
    val lesson = Lesson(id = "s", subject = "Storia", date = "2026-05-15", time = "08:00", durationMinutes = 60, isSigned = true)
    assertTrue(lesson.toDashboardPresentation().signed)
  }

  @Test
  fun timelineState_pastLiveUpcoming() {
    val lesson = Lesson(id = "t", subject = "Storia", date = "2026-05-15", time = "09:00", durationMinutes = 60)
    assertEquals(LessonTimelineState.Upcoming, lessonTimelineState(lesson, java.time.LocalTime.of(8, 59)))
    assertEquals(LessonTimelineState.Live, lessonTimelineState(lesson, java.time.LocalTime.of(9, 0)))
    assertEquals(LessonTimelineState.Past, lessonTimelineState(lesson, java.time.LocalTime.of(10, 0)))
  }
}
