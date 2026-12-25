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

  @Test
  fun aConfirmedHourSurvivesAlongsideANewSubjectEvenWithoutTheOldHistory() {
    val now = slot(1, "09:00", "Fisica").copy(teacher = "Rossi", sampleCount = 4)
    val old = now.copy(subject = "Matematica", confirmed = true)
    val t = TimetableTemplate(slots = listOf(now), manualOverrides = mapOf("1:09:00" to old))
    val rows = listOf(Lesson("1", "Fisica", "2026-10-12", "09:00", 60, teacher = "Rossi"))
    assertEquals(listOf(old, now), t.withOverridesBesideNewLessons(rows).slots)
    val unknown = t.copy(slots = listOf(now.copy(teacher = null)),
      manualOverrides = mapOf("1:09:00" to old.copy(teacher = null, confirmed = false)))
    assertEquals(2, unknown.withOverridesBesideNewLessons(emptyList()).slots.size)
  }

  /** Le correzioni dell'orario provvisorio restano sotto la loro ora: quella materia non deve coprire la nuova. */
  @Test
  fun aCorrectionDoesNotHideTheLessonThatCameAfter() {
    fun lesson(date: String, time: String, subject: String) =
      Lesson(id = date + time, subject = subject, date = date, time = time, durationMinutes = 60)
    val latin = slot(1, "08:00", "LATINO").copy(teacher = "ROSSI")
    val confirmed = latin.copy(confirmed = true)
    fun shown(now: TemplateSlot, correction: TemplateSlot, vararg lessons: Lesson) =
      TimetableTemplate(slots = listOf(now), manualOverrides = mapOf("1:08:00" to correction))
        .withOverridesBesideNewLessons(lessons.toList()).slots

    val art = slot(1, "08:00", "ARTE").copy(teacher = "BIANCHI")
    assertEquals(listOf(confirmed, art), shown(art, confirmed))
    // Stesso docente: e' un'altra lezione se a quell'ora il registro aveva scritto Latino, altrimenti l'ha rinominata lo studente.
    val greek = latin.copy(subject = "GRECO")
    assertEquals(listOf(confirmed, greek), shown(greek, confirmed, lesson("2026-10-05", "08:00", "Latino")))
    assertEquals(
      listOf(confirmed),
      shown(greek, confirmed, lesson("2026-10-05", "09:00", "Latino"), lesson("2026-10-06", "08:00", "Latino"), lesson("", "08:00", "Latino")),
    )
    // Anche se a quell'ora c'era come seconda ora di una riga da due.
    val twoHours = lesson("2026-10-05", "07:00", "Latino").copy(durationMinutes = 120, endTime = "09:00")
    assertEquals(listOf(confirmed, greek), shown(greek, confirmed, twoHours))
    assertEquals(listOf(confirmed), shown(greek, confirmed, twoHours.copy(durationMinutes = 60, endTime = "08:00")))
    // Un nome che il registro non ha mai scritto: se il docente aveva cominciato con un'altra materia, puo' essere quella.
    val nickname = latin.copy(subject = "Lat")
    val greekFromTheStart = arrayOf(lesson("2026-10-12", "08:00", "Greco").copy(teacher = "Rossi"), lesson("2026-10-19", "08:00", "Latino").copy(teacher = "Rossi"))
    assertEquals(listOf(nickname), shown(greek, nickname, *greekFromTheStart))
    val latinBefore = lesson("2026-10-05", "08:00", "Latino").copy(teacher = "Rossi")
    assertEquals(listOf(nickname, greek), shown(greek, nickname, *greekFromTheStart, latinBefore))
    assertEquals(listOf(nickname), shown(greek, nickname, *greekFromTheStart, latinBefore.copy(teacher = "VERDI")))
    // La stessa materia, anche con un altro docente o scritta in un altro modo, resta corretta.
    assertEquals(listOf(confirmed), shown(latin.copy(subject = " Latino", teacher = "VERDI"), confirmed))
    // Se il docente non si sa, si vedono tutte e due.
    assertEquals(listOf(confirmed.copy(teacher = null), greek), shown(greek, confirmed.copy(teacher = null)))
  }

  /** La 7.17.1 usava come chiave l'ora mostrata: spostare due volte la stessa lezione lasciava due correzioni in fila. */
  @Test
  fun aLessonMovedTwiceByThePublishedVersionIsOneCorrection() {
    val inferred = slot(1, "08:00", "ARTE")
    val other = slot(1, "11:00", "FISICA")
    val last = inferred.copy(time = "10:00", confirmed = true)
    val published = TimetableTemplate(
      slots = listOf(inferred, other),
      manualOverrides = mapOf("1:08:00" to inferred.copy(time = "09:00", confirmed = true), "1:09:00" to last),
    )

    val folded = published.withPublishedMovesFolded()

    assertEquals(mapOf("1:08:00" to last), folded.manualOverrides)
    assertEquals(listOf(last, other), folded.withOverridesApplied().slots)
    assertEquals(folded, folded.withPublishedMovesFolded())
    // Una chiave sola: correggerne la materia non fa ricomparire l'ora di prima.
    val renamed = last.copy(subject = "STORIA DELL'ARTE")
    val fixed = folded.copy(manualOverrides = folded.manualOverrides + ("1:08:00" to renamed))
    assertEquals(listOf(renamed, other), fixed.withOverridesApplied().slots)
  }

  @Test
  fun onlyTheSameLessonIsFollowed() {
    val art = slot(1, "08:00", "ARTE")
    // Alle 9 c'e' davvero un'altra ora di arte, spostata anche lei.
    val twoHours = TimetableTemplate(
      slots = listOf(art, art.copy(time = "09:00")),
      manualOverrides = mapOf("1:08:00" to art.copy(time = "09:00"), "1:09:00" to art.copy(time = "10:00")),
    )
    assertEquals(twoHours, twoHours.withPublishedMovesFolded())
    // Una correzione rimasta da un'altra materia.
    val stale = TimetableTemplate(
      slots = listOf(art),
      manualOverrides = mapOf("1:08:00" to art.copy(time = "09:00"), "1:09:00" to slot(1, "10:00", "LATINO")),
    )
    assertEquals(stale, stale.withPublishedMovesFolded())
  }

  /**
   * Quattro correzioni incrociate nella 7.17.1: matematica 9 → 8 e poi 8 → 10, fisica 11 → 10 e poi 10 → 12 dicendo che e'
   * matematica. Quella salvata sotto le 10 e' della seconda lezione: seguendola, la prima finiva alle 12 con l'aula
   * dell'altra, e la sua spariva.
   */
  @Test
  fun aLessonDoesNotTakeTheRoomOfAnotherOne() {
    val maths = slot(1, "09:00", "MATEMATICA").copy(room = "A1")
    val physics = slot(1, "11:00", "FISICA").copy(room = "B2")
    val mathsAtTen = maths.copy(time = "10:00")
    val physicsAtTen = physics.copy(time = "10:00")
    val renamed = physics.copy(time = "12:00", subject = "MATEMATICA")
    val published = TimetableTemplate(
      slots = listOf(maths, physics),
      manualOverrides = mapOf(
        "1:09:00" to maths.copy(time = "08:00"),
        "1:08:00" to mathsAtTen,
        "1:11:00" to physicsAtTen,
        "1:10:00" to renamed,
      ),
    )

    val folded = published.withPublishedMovesFolded()

    assertEquals(mapOf("1:09:00" to mathsAtTen, "1:11:00" to physicsAtTen, "1:10:00" to renamed), folded.manualOverrides)
    assertEquals(setOf(mathsAtTen, physicsAtTen, renamed), folded.withOverridesApplied().slots.toSet())
  }

  /** Due ore di arte messe tutte e due alle 9, e poi una spostata alle 10: si sposta quella giusta, in qualunque ordine siano. */
  @Test
  fun ofTwoLessonsAtTheSameHourTheOneThatWasMovedIsFollowed() {
    val first = slot(1, "08:00", "ARTE").copy(room = "A1")
    val second = slot(1, "11:00", "ARTE").copy(room = "B2")
    val shown = mapOf("1:08:00" to first.copy(time = "09:00"), "1:11:00" to second.copy(time = "09:00"))
    for ((key, moved) in listOf("1:08:00" to first.copy(time = "10:00"), "1:11:00" to second.copy(time = "10:00"))) {
      val published = TimetableTemplate(slots = listOf(first, second), manualOverrides = shown + ("1:09:00" to moved))
      assertEquals(shown + (key to moved), published.withPublishedMovesFolded().manualOverrides)
    }
  }

  /** L'aula cambiata insieme all'ora non e' di nessun'altra lezione: la correzione resta di chi si e' spostato. */
  @Test
  fun aLessonMovedAgainWithANewRoomIsStillFollowed() {
    val art = slot(1, "08:00", "ARTE").copy(room = "A1")
    val last = art.copy(time = "10:00", room = "PALESTRA")
    val published = TimetableTemplate(
      slots = listOf(art),
      manualOverrides = mapOf("1:08:00" to art.copy(time = "09:00"), "1:09:00" to last),
    )
    assertEquals(mapOf("1:08:00" to last), published.withPublishedMovesFolded().manualOverrides)
  }

  @Test
  fun changingRoomDoesNotStealTheOtherTeachersHour() {
    val a = slot(1, "08:00", "ARTE").copy(teacher = "Rossi", room = "A")
    val b = slot(1, "11:00", "ARTE").copy(teacher = "Verdi", room = "B")
    val both = mapOf("1:08:00" to a.copy(time = "09:00"), "1:11:00" to b.copy(time = "09:00"))
    val last = b.copy(time = "10:00", room = "C")
    for (order in listOf(listOf(a, b), listOf(b, a))) {
      val old = TimetableTemplate(slots = order, manualOverrides = both + ("1:09:00" to last))
      assertEquals(both + ("1:11:00" to last), old.withPublishedMovesFolded().manualOverrides)
      val ambiguous = old.copy(manualOverrides = both + ("1:09:00" to last.copy(teacher = null)))
      assertEquals(ambiguous, ambiguous.withPublishedMovesFolded())
    }
  }

  /**
   * Storie a caso della 7.17.1, fino a tre correzioni in un giorno spostando solo in ore libere: ogni lezione che si vedeva
   * si vede ancora, con la sua aula, e riunire due volte non cambia niente. Dalla quarta correzione in poi i dati di allora
   * possono non bastare per capire di chi e' una correzione.
   */
  @Test
  fun everyLessonThePublishedVersionShowedIsStillThere() {
    val random = kotlin.random.Random(11)
    fun hour(value: Int) = "%02d:00".format(value)
    repeat(20_000) { story ->
      val slots = (8..13).shuffled(random).take(1 + random.nextInt(5)).sorted()
        .mapIndexed { index, value -> slot(1, hour(value), listOf("ARTE", "FISICA").random(random)).copy(room = "aula $index") }
      var overrides = emptyMap<String, TemplateSlot>()
      fun shown() = slots.map { overrides[it.slotFingerprint()] ?: it }
      repeat(1 + random.nextInt(3)) {
        val lesson = shown().random(random)
        val free = (8..14).map(::hour).filter { time -> shown().none { it !== lesson && it.time == time } }
        val subject = if (random.nextInt(5) == 0) "LATINO" else lesson.subject
        overrides = overrides + (lesson.slotFingerprint() to lesson.copy(time = free.random(random), subject = subject))
      }
      val published = TimetableTemplate(slots = slots, manualOverrides = overrides)
      val folded = published.withPublishedMovesFolded()

      assertEquals("storia $story", emptySet<String?>(), shown().map { it.room }.toSet() - folded.withOverridesApplied().slots.map { it.room }.toSet())
      assertEquals("storia $story", folded, folded.withPublishedMovesFolded())
    }
  }

  /**
   * Una correzione su un'ora che il registro non ha piu'. La 7.17.1 non la mostrava; la 8.0 la mostra, perche' e' una scelta
   * scritta a mano: meglio una lezione in piu', che si toglie con «Ripristina», che una in meno.
   */
  @Test
  fun aCorrectionOfAnHourTheRegisterNoLongerHasIsShown() {
    val art = slot(1, "08:00", "ARTE")
    val history = slot(1, "13:00", "STORIA", confirmed = true)
    val published = TimetableTemplate(slots = listOf(art), manualOverrides = mapOf("1:13:00" to history, "1:08:00" to art.copy(room = "A1")))
    assertEquals(listOf(art.copy(room = "A1"), history), published.withPublishedMovesFolded().withOverridesApplied().slots)
  }

  /** Due ore spostate avanti di una: l'ora nuova della prima e' la chiave della seconda, e non deve confonderle nessuno. */
  @Test
  fun lessonsPushedForwardByOneHourStayTwoHoweverManyTimesTheyAreRead() {
    val art = slot(1, "08:00", "ARTE")
    val physics = slot(1, "09:00", "FISICA")
    val moved = listOf(art.copy(time = "09:00", confirmed = true), physics.copy(time = "10:00", confirmed = true))
    val template = TimetableTemplate(
      slots = listOf(art, physics),
      manualOverrides = mapOf("1:08:00" to moved[0], "1:09:00" to moved[1]),
    )

    assertEquals(moved, template.withOverridesApplied().slots)
    assertEquals(moved, template.withOverridesApplied().withOverridesApplied().slots)
    // Un secondo dispositivo che non ha ancora un orario, anche se sono due ore della stessa materia.
    val block = moved.map { it.copy(subject = "MATEMATICA") }
    val alone = TimetableTemplate(manualOverrides = mapOf("1:08:00" to block[0], "1:09:00" to block[1]))
    assertEquals(block, alone.withOverridesApplied().slots)
  }

  /** Un'ora aggiunta dove c'era una lezione spostata: se la lezione torna li' si vedono tutte e due, non ne sparisce una. */
  @Test
  fun anHourAddedWhereALessonUsedToBeSurvivesItsReturn() {
    val art = slot(1, "08:00", "ARTE")
    val moved = TimetableTemplate(slots = listOf(art), manualOverrides = mapOf("1:08:00" to art.copy(time = "09:00")))
    val latin = slot(1, "08:00", "LATINO")
    val both = moved.copy(manualOverrides = moved.manualOverrides + (moved.newSlotFingerprint(latin) to latin))
    assertEquals(listOf(latin, art.copy(time = "09:00")), both.withOverridesApplied().slots)
    val back = both.copy(manualOverrides = both.manualOverrides - "1:08:00")
    assertEquals(setOf(latin, art), back.withOverridesApplied().slots.toSet())
    // Lo stesso se il latino era alle 11 ed e' stato spostato li' dopo.
    val late = moved.copy(manualOverrides = moved.manualOverrides + ("1:11:00" to latin))
    assertEquals(setOf(latin, art), late.copy(manualOverrides = late.manualOverrides - "1:08:00").withOverridesApplied().slots.toSet())
  }

  /**
   * Storie di correzioni a caso: spostamenti, conferme, scambi, ore aggiunte e «Ripristina», come le salvano la pagina
   * Orario e l'assistente. La settimana mostrata deve essere quella che la persona ha lasciato, e rileggerla non deve
   * cambiarla. La stessa materia due volte alla stessa ora conta per una.
   */
  @Test
  fun whateverThePersonDoesTheWeekIsTheOneTheyLeft() {
    val random = kotlin.random.Random(7)
    fun time(hour: Int) = "%02d:00".format(hour)
    fun shown(slots: List<TemplateSlot>) = slots.sortedWith(compareBy({ it.time }, { it.subject }))
      .distinctBy { it.time to it.subject }.map { "${it.time} ${it.subject}" }
    repeat(20_000) { story ->
      var room = 0
      val inferred = (8..13).shuffled(random).take(1 + random.nextInt(4)).sorted()
        .map { slot(1, time(it), "ABC"[random.nextInt(3)].toString()).copy(room = "${room++}") }
      var overrides = emptyMap<String, TemplateSlot>()
      val week = inferred.toMutableList()
      fun change(old: TemplateSlot, new: TemplateSlot) {
        val key = TimetableTemplate(slots = inferred, manualOverrides = overrides).overrideFingerprint(old)
        overrides = overrides + (key to new)
        week[week.indexOf(old)] = new
      }
      repeat(1 + random.nextInt(4)) {
        val free = (8..14).map(::time).filter { hour -> week.none { it.time == hour } }
        when (random.nextInt(7)) {
          0, 1, 2 -> if (free.isNotEmpty()) week.random(random).let { change(it, it.copy(time = free.random(random), confirmed = true)) }
          3 -> week.random(random).let { if (!it.confirmed) change(it, it.copy(confirmed = true)) }
          4 -> if (week.size > 1) {
            val (one, two) = week.shuffled(random)
            change(one, one.copy(time = two.time, confirmed = true))
            change(two, two.copy(time = one.time, confirmed = true))
          }
          5 -> TimetableTemplate(slots = inferred, manualOverrides = overrides).withOverridesApplied().slots.random(random).let { reset ->
            val key = TimetableTemplate(slots = inferred, manualOverrides = overrides).overrideFingerprint(reset)
            if (key in overrides) {
              overrides = overrides - key
              val original = inferred.firstOrNull { it.slotFingerprint() == key }
              if (original != null) week[week.indexOf(reset)] = original else week -= reset
            }
          }
          // Anche nell'ora lasciata libera da una lezione spostata.
          else -> free.randomOrNull(random)?.let { hour ->
            val added = slot(1, hour, "ABC"[random.nextInt(3)].toString(), confirmed = true).copy(room = "${room++}")
            overrides = overrides + (TimetableTemplate(slots = inferred, manualOverrides = overrides).newSlotFingerprint(added) to added)
            week += added
          }
        }
      }
      val applied = TimetableTemplate(slots = inferred, manualOverrides = overrides).withOverridesApplied()
      assertEquals("storia $story", shown(week), shown(applied.slots))
      assertEquals("storia $story, riletta", shown(week), shown(applied.withOverridesApplied().slots))
    }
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
  fun aMovedLessonTheRegisterHasLearnedIsNotRepeatedButAnotherSubjectStays() {
    val existing = slot(1, "09:00", "GEOGRAFIA")
    val moved = slot(1, "09:00", "GEOGRAFIA", confirmed = true)
    val template = TimetableTemplate(
      slots = listOf(existing),
      manualOverrides = mapOf("1:08:00" to moved),
    )

    val applied = template.withOverridesApplied()

    assertEquals(listOf(existing), applied.slots)
    // A quell'ora il registro ha un'altra materia: si vedono tutte e due.
    val history = slot(1, "09:00", "STORIA")
    assertEquals(setOf(history, moved), template.copy(slots = listOf(history)).withOverridesApplied().slots.toSet())
  }
}
