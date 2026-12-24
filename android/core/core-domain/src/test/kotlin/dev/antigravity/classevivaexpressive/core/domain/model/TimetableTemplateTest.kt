package dev.antigravity.classevivaexpressive.core.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class TimetableTemplateTest {

  private fun slot(day: Int, time: String, subject: String, confirmed: Boolean = false) = TemplateSlot(
    dayOfWeek = day,
    time = time,
    durationMinutes = 60,
    subject = subject,
    confirmed = confirmed,
  )

  @Test
  fun withoutOverridesReturnsTheSameTemplate() {
    val template = TimetableTemplate(slots = listOf(slot(1, "08:00", "MATEMATICA")))
    assertSame(template, template.withOverridesApplied())
  }

  @Test
  fun secondDeviceWithoutInferredSlotsStillShowsSyncedOverridesSorted() {
    val wednesday = slot(3, "10:00", "FISICA", confirmed = true)
    val mondayLate = slot(1, "09:00", "STORIA", confirmed = true)
    val mondayEarly = slot(1, "08:00", "ITALIANO", confirmed = true)
    val template = TimetableTemplate(
      slots = emptyList(),
      manualOverrides = mapOf(
        wednesday.slotFingerprint() to wednesday,
        mondayLate.slotFingerprint() to mondayLate,
        mondayEarly.slotFingerprint() to mondayEarly,
      ),
    )

    val applied = template.withOverridesApplied()

    assertEquals(listOf(mondayEarly, mondayLate, wednesday), applied.slots)
    assertEquals(template.manualOverrides, applied.manualOverrides)
  }

  @Test
  fun overrideReplacesInferredSlotInPlaceWithoutDuplicates() {
    val inferred = slot(2, "08:00", "INGLESE")
    val other = slot(2, "09:00", "LATINO")
    val corrected = inferred.copy(subject = "INGLESE POTENZIATO", room = "Aula 12", confirmed = true)
    val template = TimetableTemplate(
      slots = listOf(inferred, other),
      manualOverrides = mapOf(inferred.slotFingerprint() to corrected),
    )

    val applied = template.withOverridesApplied()

    assertEquals(listOf(corrected, other), applied.slots)
    assertEquals(applied, applied.withOverridesApplied())
  }

  @Test
  fun movedSlotIsAppliedOnceAndRepeatedCallsAreIdempotent() {
    val inferred = slot(1, "08:00", "SCIENZE")
    val moved = inferred.copy(time = "09:00", confirmed = true)
    val after = slot(1, "10:00", "ARTE")
    val template = TimetableTemplate(
      slots = listOf(inferred, after),
      manualOverrides = mapOf("1:08:00" to moved),
    )

    val once = template.withOverridesApplied()
    val twice = once.withOverridesApplied()

    assertEquals(listOf(moved, after), once.slots)
    assertEquals(once, twice)
    assertEquals(once.withOverridesApplied().withOverridesApplied(), twice)
  }

  /** La 7.17.1 usava come chiave l'ora mostrata: spostare due volte la stessa lezione lasciava due correzioni in fila. */
  @Test
  fun aLessonMovedTwiceByThePublishedVersionIsShownOnceWhereItWasLastMoved() {
    val inferred = slot(1, "08:00", "ARTE")
    val other = slot(1, "11:00", "FISICA")
    val first = inferred.copy(time = "09:00", confirmed = true)
    val last = inferred.copy(time = "10:00", confirmed = true)
    val overrides = mapOf("1:08:00" to first, "1:09:00" to last)

    val applied = TimetableTemplate(slots = listOf(inferred, other), manualOverrides = overrides).withOverridesApplied()

    assertEquals(listOf(last, other), applied.slots)
    assertEquals(applied, applied.withOverridesApplied())
    // Salvata a meta', con la lezione gia' alle 9, e su un secondo dispositivo ancora senza orario.
    assertEquals(listOf(last, other), applied.copy(slots = listOf(first, other)).withOverridesApplied().slots)
    assertEquals(listOf(last), applied.copy(slots = emptyList()).withOverridesApplied().slots)
  }

  @Test
  fun twoLessonsThatSwapPlacesStayTwoLessons() {
    val art = slot(1, "08:00", "ARTE")
    val physics = slot(1, "09:00", "FISICA")
    val template = TimetableTemplate(
      slots = listOf(art, physics),
      manualOverrides = mapOf("1:08:00" to art.copy(time = "09:00"), "1:09:00" to physics.copy(time = "08:00")),
    )

    val applied = template.withOverridesApplied()

    assertEquals(listOf(physics.copy(time = "08:00"), art.copy(time = "09:00")), applied.slots)
    assertEquals(applied, applied.withOverridesApplied())
  }

  @Test
  fun anOldCorrectionOfAnotherSubjectNeverReplacesTheLessonMovedThere() {
    val art = slot(1, "08:00", "ARTE")
    val moved = art.copy(time = "09:00", confirmed = true)
    val stale = slot(1, "10:00", "LATINO", confirmed = true)
    val applied = TimetableTemplate(slots = listOf(art), manualOverrides = mapOf("1:08:00" to moved, "1:09:00" to stale)).withOverridesApplied()
    assertEquals(moved, applied.slots.first())
  }

  @Test
  fun manuallyAddedSlotIsAppendedAndKeptInDayTimeOrder() {
    val tuesday = slot(2, "08:00", "MATEMATICA")
    val friday = slot(5, "11:00", "RELIGIONE")
    val extra = slot(4, "14:00", "LABORATORIO", confirmed = true)
    val template = TimetableTemplate(
      slots = listOf(friday, tuesday),
      manualOverrides = mapOf(extra.slotFingerprint() to extra),
    )

    val applied = template.withOverridesApplied()

    assertEquals(listOf(tuesday, extra, friday), applied.slots)
    assertEquals(applied, applied.withOverridesApplied())
  }

  @Test
  fun overrideCollidingWithExistingSlotFingerprintIsNotDuplicated() {
    val existing = slot(1, "09:00", "STORIA")
    val moved = slot(1, "09:00", "GEOGRAFIA", confirmed = true)
    val template = TimetableTemplate(
      slots = listOf(existing),
      manualOverrides = mapOf("1:08:00" to moved),
    )

    val applied = template.withOverridesApplied()

    assertEquals(1, applied.slots.size)
    assertEquals(listOf(existing), applied.slots)
  }
}
