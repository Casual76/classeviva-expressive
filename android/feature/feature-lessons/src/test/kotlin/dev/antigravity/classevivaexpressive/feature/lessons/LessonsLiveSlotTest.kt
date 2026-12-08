package dev.antigravity.classevivaexpressive.feature.lessons

import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.slotFingerprint
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonsLiveSlotTest {

  private fun slot(
    time: String,
    endTime: String? = null,
    durationMinutes: Int = 60,
    subject: String = "STORIA",
    confidence: Float = 0.9f,
    confirmed: Boolean = false,
  ) = TemplateSlot(
    dayOfWeek = 1,
    time = time,
    endTime = endTime,
    durationMinutes = durationMinutes,
    subject = subject,
    confidence = confidence,
    confirmed = confirmed,
  )

  private fun blocks(vararg slots: TemplateSlot) = slots.map { SlotBlock(primary = it) }

  @Test
  fun theLessonIsLiveFromItsFirstInstant() {
    val found = liveSlot(blocks(slot("08:00", "09:00")), LocalTime.of(8, 0))
    assertEquals("08:00", found?.block?.primary?.time)
  }

  @Test
  fun theLessonIsOverAtItsLastInstant() {
    // Intervallo chiuso a sinistra e aperto a destra: alle 9 in punto la lezione delle 8 e' finita
    // e quella delle 9 e' cominciata. Senza questa regola, per un minuto ne risultano due in corso.
    assertNull(liveSlot(blocks(slot("08:00", "09:00")), LocalTime.of(9, 0)))
  }

  @Test
  fun aMinuteBeforeTheEndItIsStillLive() {
    val found = liveSlot(blocks(slot("08:00", "09:00")), LocalTime.of(8, 59))
    assertEquals(1L, found?.minutesRemaining)
  }

  @Test
  fun betweenTwoLessonsThereIsNothing() {
    val timetable = blocks(slot("08:00", "09:00"), slot("10:00", "11:00"))
    assertNull(liveSlot(timetable, LocalTime.of(9, 30)))
  }

  @Test
  fun withoutAnEndTimeTheDurationsAreSummed() {
    val block = SlotBlock(
      primary = slot("08:00", endTime = null, durationMinutes = 55),
      extra = listOf(slot("09:00", endTime = null, durationMinutes = 55)),
    )
    val found = liveSlot(listOf(block), LocalTime.of(9, 30))
    assertEquals(20L, found?.minutesRemaining)
  }

  @Test
  fun aBrokenTimeDoesNotBlowUp() {
    assertNull(liveSlot(blocks(slot("non-un-orario")), LocalTime.of(9, 0)))
  }

  @Test
  fun onlyUncertainUntouchedSlotsNeedReview() {
    // Il tratteggio sostituisce i badge STABILE/DINAMICO: sotto la soglia si', da li' in su no.
    val timetable = TimetableTemplate()
    listOf(0.0f, 0.5f, 0.74f, 0.75f, 0.78f, 1.0f).forEach { confidence ->
      val block = SlotBlock(primary = slot("08:00", confidence = confidence))
      assertEquals(
        "confidenza $confidence",
        confidence < SlotStableConfidence,
        block.needsReview(timetable),
      )
      assertEquals(
        "confidenza $confidence",
        if (confidence < SlotStableConfidence) SlotKind.Dynamic else SlotKind.Stable,
        slotKind(block, timetable),
      )
    }
  }

  @Test
  fun confirmedOrHandEditedSlotsNeverNeedReview() {
    val confirmed = SlotBlock(primary = slot("08:00", confidence = 0.1f, confirmed = true))
    assertFalse(confirmed.needsReview(TimetableTemplate()))

    val edited = slot("09:00", confidence = 0.1f)
    val overridden = TimetableTemplate(manualOverrides = mapOf(edited.slotFingerprint() to edited))
    assertFalse(SlotBlock(primary = edited).needsReview(overridden))
  }

  @Test
  fun aBlockIsAsUncertainAsItsLeastCertainHour() {
    val block = SlotBlock(
      primary = slot("08:00", "09:00", confidence = 0.9f),
      extra = listOf(slot("09:00", "10:00", confidence = 0.4f)),
    )
    assertTrue(block.needsReview(TimetableTemplate()))
  }

  @Test
  fun confirmedWinsOverEverythingElse() {
    val block = SlotBlock(primary = slot("08:00", confidence = 0.1f, confirmed = true))
    val overridden = TimetableTemplate(manualOverrides = mapOf(block.primary.slotFingerprint() to block.primary))
    assertEquals(SlotKind.Confirmed, slotKind(block, overridden))
  }

  @Test
  fun weekGrid_placesEachBlockInItsDayColumn_untilItsLastSlotEnds() {
    val merged = SlotBlock(primary = slot("08:00", "09:00"), extra = listOf(slot("09:00", "10:00")))
    val events = timetableGridEvents(
      listOf(
        TimetableDaySection(java.time.DayOfWeek.MONDAY, emptyList()),
        TimetableDaySection(java.time.DayOfWeek.TUESDAY, listOf(merged)),
      ),
    )
    assertEquals(1, events.size)
    assertEquals(1, events.single().day)
    assertEquals(8 * 60, events.single().span.start)
    assertEquals(10 * 60, events.single().span.end)
  }

  @Test
  fun span_withoutEndTime_usesTheDuration() {
    val span = SlotBlock(primary = slot("11:10", durationMinutes = 50)).span()
    assertEquals(11 * 60 + 10, span?.start)
    assertEquals(12 * 60, span?.end)
  }
}
