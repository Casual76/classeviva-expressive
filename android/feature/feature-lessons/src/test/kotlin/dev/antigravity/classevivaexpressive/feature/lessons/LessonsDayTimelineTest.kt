package dev.antigravity.classevivaexpressive.feature.lessons

import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.slotFingerprint
import java.time.DayOfWeek
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonsDayTimelineTest {

  private fun slot(
    time: String,
    endTime: String? = null,
    durationMinutes: Int = 60,
    subject: String = "STORIA",
    confidence: Float = 0.9f,
    sampleCount: Int = 0,
    confirmed: Boolean = false,
  ) = TemplateSlot(
    dayOfWeek = 1,
    time = time,
    endTime = endTime,
    durationMinutes = durationMinutes,
    subject = subject,
    confidence = confidence,
    sampleCount = sampleCount,
    confirmed = confirmed,
  )

  // 08:00-09:00, un blocco di due ore 09:00-11:00, ricreazione di 10 minuti, 11:10-12:10, pranzo di
  // 90 minuti e un rientro corto 13:40-14:10.
  private val first = SlotBlock(slot("08:00", "09:00", subject = "ITALIANO"))
  private val double = SlotBlock(slot("09:00", "11:00", durationMinutes = 120, subject = "MATEMATICA"))
  private val afterBreak = SlotBlock(slot("11:10", "12:10", subject = "FISICA"))
  private val afternoon = SlotBlock(slot("13:40", "14:10", durationMinutes = 30, subject = "MOTORIE"))
  private val day = listOf(afterBreak, first, afternoon, double)

  @Test
  fun aTwoHourBlockIsTwiceAsTallAsAnHourAndTheBreakKeepsItsSize() {
    val layout = dayTimelineLayout(day)

    assertEquals(listOf("08:00", "09:00", "11:10", "13:40"), layout.entries.map { it.block.primary.time })
    val (one, two, three, four) = layout.entries
    assertEquals(60, one.height)
    assertEquals(2 * one.height, two.height)
    // La ricreazione di dieci minuti resta di dieci, il pranzo si accorcia al massimo stabilito.
    assertEquals(two.bottom + 10, three.top)
    assertEquals(three.bottom + TimelineMaxGapMinutes, four.top)
    // Mezz'ora si allunga fino all'altezza minima leggibile.
    assertEquals(TimelineMinBlockMinutes, four.height)
    assertEquals(four.bottom, layout.totalHeight)
  }

  @Test
  fun theNowLineFollowsTheSameScale_insideLessonsAndBreaks() {
    val layout = dayTimelineLayout(day)
    val (one, two, three, four) = layout.entries

    assertEquals(one.top.toFloat(), layout.offsetOf(8 * 60)!!, 0.001f)
    // A meta' del blocco di due ore, a meta' della sua altezza.
    assertEquals(two.top + two.height / 2f, layout.offsetOf(10 * 60)!!, 0.001f)
    // A meta' della ricreazione, a meta' dello spazio fra i due blocchi.
    assertEquals(two.bottom + 5f, layout.offsetOf(11 * 60 + 5)!!, 0.001f)
    // Nel pranzo accorciato la riga scorre in proporzione allo spazio disegnato.
    val lunch = layout.offsetOf(12 * 60 + 55)!!
    assertTrue(lunch > three.bottom && lunch < four.top)
    // Prima della prima ora e dopo l'ultima non c'e' riga.
    assertNull(layout.offsetOf(7 * 60))
    assertNull(layout.offsetOf(14 * 60 + 10))
  }

  @Test
  fun phasesFadeTheLessonsAlreadyOver() {
    val layout = dayTimelineLayout(day)
    val at = LocalTime.of(10, 0)
    assertEquals(
      listOf(BlockPhase.Past, BlockPhase.Live, BlockPhase.Upcoming, BlockPhase.Upcoming),
      layout.entries.map { it.phaseAt(at) },
    )
  }

  @Test
  fun aSlotWithoutAReadableTimeGoesAtTheBottomInsteadOfDisappearing() {
    val broken = SlotBlock(slot("non-un-orario"))
    val layout = dayTimelineLayout(listOf(broken, first))

    assertEquals(listOf(first, broken), layout.entries.map { it.block })
    assertNull(layout.entries.last().span)
    assertTrue(layout.entries.last().top > layout.entries.first().bottom)
    assertEquals(layout.entries.last().bottom, layout.totalHeight)
  }

  @Test
  fun beforeTheFirstHourTheCardSaysWhatComesNext() {
    val focus = dayFocus(day, LocalTime.of(7, 30)) as DayFocus.Next
    assertSame(first, focus.block)
    assertEquals(30L, focus.minutesUntil)
  }

  @Test
  fun duringALessonTheCardSaysNowAndThen() {
    val focus = dayFocus(day, LocalTime.of(8, 30)) as DayFocus.Now
    assertSame(first, focus.live.block)
    assertEquals(30L, focus.live.minutesRemaining)
    assertSame(double, focus.next)
    assertEquals(LocalTime.of(9, 0), focus.nextStart)
  }

  @Test
  fun duringTheBreakTheCardDoesNotDisappear() {
    val focus = dayFocus(day, LocalTime.of(11, 5)) as DayFocus.Next
    assertSame(afterBreak, focus.block)
    assertEquals(5L, focus.minutesUntil)
  }

  @Test
  fun theLastLessonHasNoThen_andAfterSchoolThereIsNoCard() {
    val last = dayFocus(day, LocalTime.of(13, 50)) as DayFocus.Now
    assertSame(afternoon, last.live.block)
    assertNull(last.next)
    assertNull(dayFocus(day, LocalTime.of(14, 30)))
    assertNull(dayFocus(emptyList(), LocalTime.of(9, 0)))
  }

  @Test
  fun progressAndLabels() {
    assertEquals(0.25f, lessonProgress(LocalTime.of(8, 0), LocalTime.of(9, 0), LocalTime.of(8, 15)), 0.001f)
    assertEquals(0f, lessonProgress(LocalTime.of(8, 0), LocalTime.of(9, 0), LocalTime.of(7, 0)), 0.001f)
    assertEquals(1f, lessonProgress(LocalTime.of(8, 0), LocalTime.of(9, 0), LocalTime.of(9, 30)), 0.001f)
    assertEquals(1f, lessonProgress(LocalTime.of(8, 0), LocalTime.of(8, 0), LocalTime.of(8, 0)), 0.001f)

    assertEquals("tra 5 min", startsInLabel(5, LocalTime.of(11, 10)))
    assertEquals("alle 13:40", startsInLabel(120, LocalTime.of(13, 40)))
    assertEquals("sta iniziando", startsInLabel(0, LocalTime.of(8, 0)))
    assertEquals("ancora 23 min", remainingLabel(23))
    assertEquals("sta finendo", remainingLabel(0))
    assertEquals("08:10", (8 * 60 + 10).asClockLabel())
  }

  @Test
  fun theRecurrenceIsSaidOnlyInTheSheet_andOnlyWhenItMeansSomething() {
    val inferred = SlotBlock(slot("08:00", confidence = 0.83f, sampleCount = 12))
    assertEquals("Vista in 12 settimane · ricorrenza 83%", slotRecurrenceNote(inferred, TimetableTemplate()))

    val confirmed = SlotBlock(slot("08:00", confidence = 0.83f, sampleCount = 12, confirmed = true))
    assertNull(slotRecurrenceNote(confirmed, TimetableTemplate()))

    val noHistory = SlotBlock(slot("08:00", sampleCount = 0))
    assertNull(slotRecurrenceNote(noHistory, TimetableTemplate()))

    val edited = slot("08:00", sampleCount = 4)
    val overridden = TimetableTemplate(manualOverrides = mapOf(edited.slotFingerprint() to edited))
    assertEquals("Modificato da te", slotRecurrenceNote(SlotBlock(edited), overridden))
  }

  @Test
  fun theSheetOpensOnTheWholeBlock_evenFromItsSecondHour() {
    val firstHour = slot("08:00", "09:00")
    val secondHour = slot("09:00", "10:00")
    val merged = SlotBlock(primary = firstHour, extra = listOf(secondHour))
    val sections = listOf(TimetableDaySection(DayOfWeek.MONDAY, listOf(merged)))

    assertEquals(merged, findBlockOf(secondHour, sections))
    val stray = slot("15:00")
    assertEquals(SlotBlock(stray), findBlockOf(stray, sections))

    // Due righe alla stessa ora: si apre quella toccata, non la prima.
    val other = secondHour.copy(subject = "LATINO")
    val twoRows = listOf(TimetableDaySection(sections.first().day, listOf(SlotBlock(secondHour), SlotBlock(other))))
    assertEquals(SlotBlock(other), findBlockOf(other, twoRows))
  }

  @Test
  fun aMissingTopicIsOmittedRatherThanApologisedFor() {
    fun lesson(topic: String?) = Lesson(id = "l", subject = "STORIA", date = "2026-12-01", time = "08:00", durationMinutes = 60, topic = topic)
    assertNull(lesson(null).topicOrNull())
    assertNull(lesson("   ").topicOrNull())
    assertEquals("Napoleone", lesson(" Napoleone ").topicOrNull())
  }
}
