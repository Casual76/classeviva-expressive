package dev.antigravity.classevivaexpressive.core.domain.usecase

import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class PredictiveTimetableUseCaseTest {

  private val useCase = PredictiveTimetableUseCase()

  @Test
  fun generateTimetableTemplate_prefersRecentRecurringPattern() {
    val lessons = listOf(
      lesson("old-1", "Matematica", "2025-09-01"),
      lesson("old-2", "Matematica", "2025-11-03"),
      lesson("old-3", "Matematica", "2026-01-05"),
      lesson("recent-1", "Fisica", "2026-04-06"),
      lesson("recent-2", "Fisica", "2026-04-13"),
    )

    val template = useCase.generateTimetableTemplate(lessons)
    val mondaySlot = template.slots.first { it.dayOfWeek == DayOfWeek.MONDAY.value }

    assertEquals("Fisica", mondaySlot.subject)
    assertEquals("08:00", mondaySlot.time)
    assertEquals(5, template.sampledWeeks)
    assertTrue(mondaySlot.confidence >= 0.4f)
  }

  @Test
  fun getScheduleForDate_keepsActualLessonOverPredictedDuplicate() {
    val targetDate = LocalDate.of(2026, 4, 14)
    val history = listOf(
      lesson("p1", "Matematica", "2026-03-31"),
      lesson("p2", "Matematica", "2026-04-07"),
      lesson("actual", "Chimica", targetDate.toString(), topic = "Titolazioni"),
    )

    val schedule = useCase.getScheduleForDate(targetDate, history)

    assertEquals(1, schedule.count { it.time.toString() == "08:00" })
    assertEquals("Chimica", schedule.first().subject)
    assertFalse(schedule.first().isPredicted)
  }

  @Test
  fun substituteTeacher_doesNotOverrideRegularTeacher() {
    // 6 settimane di Matematica con prof Rossi, 1 settimana con supplente Bianchi.
    val lessons = (0 until 6).map { week ->
      val date = LocalDate.of(2026, 3, 2).plusWeeks(week.toLong()).toString()
      lesson("reg-$week", "Matematica", date, teacher = "Rossi")
    } + listOf(
      // Supplenza isolata in una settimana
      lesson("sub-1", "Matematica", "2026-04-13", teacher = "Bianchi"),
    )

    val template = useCase.generateTimetableTemplate(lessons)
    val mondaySlot = template.slots.first { it.dayOfWeek == DayOfWeek.MONDAY.value }

    assertEquals("Rossi", mondaySlot.teacher)
    assertEquals("Matematica", mondaySlot.subject)
  }

  @Test
  fun bellGridDiscovery_findsMultipleSlotsAndSnaps() {
    // Creo 4 settimane di lezioni con campanelle 8:00, 9:00, 10:00 — alcune
    // logged a 8:02 (rumore dentro la tolleranza).
    val lessons = mutableListOf<Lesson>()
    val baseDates = listOf("2026-03-23", "2026-03-30", "2026-04-06", "2026-04-13")
    baseDates.forEachIndexed { idx, date ->
      lessons += lesson("a-$idx", "Italiano", date, time = if (idx == 1) "08:02" else "08:00", endTime = "09:00", teacher = "Verdi")
      lessons += lesson("b-$idx", "Storia", date, time = "09:00", endTime = "10:00", teacher = "Neri")
      lessons += lesson("c-$idx", "Geografia", date, time = "10:00", endTime = "11:00", teacher = "Bruni")
    }

    val template = useCase.generateTimetableTemplate(lessons)
    val mondaySlots = template.slots.filter { it.dayOfWeek == DayOfWeek.MONDAY.value }.sortedBy { it.time }

    // Mi aspetto 3 ore canoniche, tutte snap-pate alla griglia 08:00/09:00/10:00.
    assertEquals(3, mondaySlots.size)
    assertEquals(listOf("08:00", "09:00", "10:00"), mondaySlots.map { it.time })
    assertEquals(listOf("Italiano", "Storia", "Geografia"), mondaySlots.map { it.subject })
  }

  @Test
  fun changeDetection_recentTeacherChangeBeatsHistory() {
    // 8 settimane di prof Vecchio, poi 3 settimane di prof Nuovo nella stessa cella.
    val lessons = (0 until 8).map { week ->
      val date = LocalDate.of(2026, 1, 5).plusWeeks(week.toLong()).toString()
      lesson("hist-$week", "Inglese", date, teacher = "Vecchio")
    } + (0 until 3).map { week ->
      val date = LocalDate.of(2026, 4, 6).plusWeeks(week.toLong()).toString()
      lesson("new-$week", "Inglese", date, teacher = "Nuovo")
    }

    val template = useCase.generateTimetableTemplate(lessons)
    val mondaySlot = template.slots.first { it.dayOfWeek == DayOfWeek.MONDAY.value }

    assertEquals("Nuovo", mondaySlot.teacher)
  }

  @Test
  fun emptyOrInvalidLessons_returnEmptyTemplate() {
    val template = useCase.generateTimetableTemplate(emptyList())
    assertEquals(0, template.slots.size)
    assertEquals(0, template.sampledWeeks)
  }

  @Test
  fun isolatedSpecialEvent_doesNotPolluteTemplate() {
    // 6 settimane normali, 1 evento speciale isolato a 14:30 il martedi'.
    val lessons = (0 until 6).map { week ->
      val date = LocalDate.of(2026, 3, 3).plusWeeks(week.toLong()).toString() // martedi'
      lesson("reg-$week", "Matematica", date, teacher = "Rossi")
    } + listOf(
      lesson("special", "Conferenza", "2026-04-21", time = "14:30", endTime = "15:30", teacher = "Ospite"),
    )

    val template = useCase.generateTimetableTemplate(lessons)
    val tuesdaySlots = template.slots.filter { it.dayOfWeek == DayOfWeek.TUESDAY.value }

    // Solo lo slot regolare delle 08:00, niente conferenza isolata.
    assertEquals(1, tuesdaySlots.size)
    assertEquals("08:00", tuesdaySlots.first().time)
    assertEquals("Matematica", tuesdaySlots.first().subject)
  }

  @Test
  fun multiHourLesson_spreadsAcrossBellSlots() {
    // Una lezione "spalmata" 2 ore (08:00-10:00) per 4 settimane, piu' altri
    // record orari per definire la griglia 9-10.
    val lessons = mutableListOf<Lesson>()
    val baseDates = listOf("2026-03-23", "2026-03-30", "2026-04-06", "2026-04-13")
    baseDates.forEachIndexed { idx, date ->
      // Lezione singola 2 ore
      lessons += lesson("lab-$idx", "Laboratorio", date, time = "08:00", endTime = "10:00", teacher = "Lab")
      // Riferimento per la campanella 9:00-10:00 (es: prof aggiuntivo a meta')
      lessons += lesson("ref-$idx", "Laboratorio", date, time = "09:00", endTime = "10:00", teacher = "Lab")
    }

    val template = useCase.generateTimetableTemplate(lessons)
    val mondaySlots = template.slots.filter { it.dayOfWeek == DayOfWeek.MONDAY.value }.sortedBy { it.time }

    // Mi aspetto 2 slot — uno a 08:00 e uno a 09:00, entrambi del Laboratorio.
    assertTrue(mondaySlots.size >= 2)
    assertEquals("08:00", mondaySlots[0].time)
    assertEquals("Laboratorio", mondaySlots[0].subject)
    assertEquals("09:00", mondaySlots[1].time)
  }

  @Test
  fun crossSubjectTeacher_normalizesEducazioneCivica() {
    // Prof Mancini insegna Italiano per 5 settimane, Educazione civica per 2.
    val lessons = (0 until 5).map { week ->
      val date = LocalDate.of(2026, 3, 2).plusWeeks(week.toLong()).toString()
      lesson("ita-$week", "Italiano", date, teacher = "Mancini")
    } + (0 until 2).map { week ->
      val date = LocalDate.of(2026, 4, 6).plusWeeks(week.toLong()).toString()
      lesson("civ-$week", "Educazione civica", date, teacher = "Mancini")
    }

    val template = useCase.generateTimetableTemplate(lessons)
    val mondaySlot = template.slots.first { it.dayOfWeek == DayOfWeek.MONDAY.value }

    // Anche le settimane di Educazione civica vengono normalizzate a Italiano,
    // quindi il profilo dominante e' uniforme.
    assertEquals("Italiano", mondaySlot.subject)
    assertEquals("Mancini", mondaySlot.teacher)
  }

  @Test
  fun roomMode_picksMostFrequentRoom() {
    val lessons = (0 until 4).map { week ->
      val date = LocalDate.of(2026, 3, 2).plusWeeks(week.toLong()).toString()
      lesson("a-$week", "Matematica", date, teacher = "Rossi", room = "12A")
    } + listOf(
      lesson("alt", "Matematica", "2026-04-06", teacher = "Rossi", room = "Aula magna"),
    )

    val template = useCase.generateTimetableTemplate(lessons)
    val mondaySlot = template.slots.first { it.dayOfWeek == DayOfWeek.MONDAY.value }

    assertEquals("12A", mondaySlot.room)
  }

  @Test
  fun getScheduleForDate_returnsEmpty_whenNoData() {
    val schedule = useCase.getScheduleForDate(LocalDate.of(2026, 5, 4), emptyList())
    assertTrue(schedule.isEmpty())
  }

  @Test
  fun confidence_reflectsBothFrequencyAndShare() {
    // 5 settimane di Matematica con Rossi → frequenza 1.0, share 1.0.
    val lessons = (0 until 5).map { week ->
      val date = LocalDate.of(2026, 3, 2).plusWeeks(week.toLong()).toString()
      lesson("a-$week", "Matematica", date, teacher = "Rossi")
    }

    val template = useCase.generateTimetableTemplate(lessons)
    val mondaySlot = template.slots.first { it.dayOfWeek == DayOfWeek.MONDAY.value }

    assertTrue("Confidence dovrebbe essere alta: ${mondaySlot.confidence}", mondaySlot.confidence >= 0.95f)
  }

  /** Il registro conosce solo la posizione, e la prima ora vale sempre le 8: chi ha scritto le 8:10 non ne vede due. */
  @Test
  fun aLessonMovedByHandAndThenSignedStaysOneAtTheCorrectedHour() {
    val corrected = correctedMonday("1:08:00" to slot("08:10", "Latino"), "1:10:00" to slot("12:00", "Greco"))

    assertEquals(listOf("08:10 Latino", "09:00 Arte", "12:00 Greco"), shownOn(corrected))
    assertEquals(
      listOf("08:10 LATINO*", "09:00 Arte", "12:00 Greco*"),
      shownOn(corrected, signed("08:00", "LATINO"), signed("10:00", "Greco")),
    )
    // L'orario e' cambiato davvero, e la firma e' gia' all'ora nuova.
    assertEquals(listOf("08:10 Latino", "09:00 Arte", "12:00 Greco*"), shownOn(corrected, signed("12:00", "Greco")))
    // Una riga da due ore resta lunga due ore anche all'ora corretta.
    val twoHours = signed("08:00", "Latino").copy(durationMinutes = 120)
    assertEquals(LocalTime.of(10, 10), useCase.getScheduleForDate(monday, listOf(twoHours), corrected).first().endTime)

    // Un'ora aggiunta dove prima c'era Latino, e poi ritoccata: la sua chiave e' «1:08:00+1».
    val added = correctedMonday("1:08:00" to slot("12:00", "Latino"), "1:08:00+1" to slot("08:10", "Musica"))
    assertEquals(listOf("08:10 Musica*", "09:00 Arte", "10:00 Greco", "12:00 Latino"), shownOn(added, signed("08:00", "Musica")))
  }

  /** Lo studente l'ha spostata alle 9, e intanto l'app ha imparato che e' alle 9. */
  @Test
  fun theSameLessonAtTheSameHourIsShownOnce() {
    val corrected = correctedMonday("1:08:00" to slot("09:00", "ARTE"))

    assertEquals(listOf("09:00 Arte", "10:00 Greco"), shownOn(corrected))
    assertEquals(listOf("09:00 Arte*", "10:00 Greco"), shownOn(corrected, signed("09:00", "Arte")))
  }

  /** Educazione civica la firma il docente nella sua ora: con l'ora vera scritta a mano non diventano due lezioni. */
  @Test
  fun civicsSignedByTheTeacherIsTheirOwnMovedHour() {
    val corrected = correctedMonday("1:10:00" to slot("09:40", "Greco").copy(teacher = "Rossi"))
    fun civics(time: String, teacher: String?) = signed(time, "EDUCAZIONE CIVICA").copy(teacher = teacher)

    assertEquals(listOf("08:00 Latino", "09:00 Arte", "09:40 EDUCAZIONE CIVICA*"), shownOn(corrected, civics("10:00", "ROSSI ")))
    // Di un altro docente, di chi non si sa, o alla prima ora: Greco deve ancora venire.
    val beside = listOf("08:00 Latino", "09:00 Arte", "09:40 Greco", "10:00 EDUCAZIONE CIVICA*")
    assertEquals(beside, shownOn(corrected, civics("10:00", "Verdi")))
    assertEquals(beside, shownOn(corrected, civics("10:00", null)))
    assertEquals(listOf("08:00 EDUCAZIONE CIVICA*", "09:00 Arte", "09:40 Greco"), shownOn(corrected, civics("08:00", "Rossi")))
    // Ha scavalcato Arte: alle 10 non e' lei. E se in orario c'e' proprio Educazione civica, la riga e' quella.
    val apart = correctedMonday("1:10:00" to slot("08:30", "Greco").copy(teacher = "Rossi"))
    assertEquals(listOf("08:00 Latino", "08:30 Greco", "09:00 Arte", "10:00 EDUCAZIONE CIVICA*"), shownOn(apart, civics("10:00", "Rossi")))
    val planned = correctedMonday("1:10:00" to slot("09:40", "Greco").copy(teacher = "Rossi"), "1:10:00+1" to slot("10:00", "Educazione civica"))
    assertEquals(listOf("08:00 Latino", "09:00 Arte", "09:40 Greco", "10:00 EDUCAZIONE CIVICA*"), shownOn(planned, civics("10:00", "Rossi")))
  }

  /** Meglio una lezione in piu': dov'era l'ora spostata puo' firmare chiunque, e quella spostata deve ancora venire. */
  @Test
  fun aLessonMovedByHandIsHiddenOnlyByItsOwnSubject() {
    val corrected = correctedMonday("1:08:00" to slot("09:00", "Latino"), "1:10:00" to slot("10:50", "Greco"))

    assertEquals(
      listOf("08:00 Storia*", "09:00 Latino", "09:00 Arte", "10:00 Storia*", "10:50 Greco"),
      shownOn(corrected, signed("08:00", "Storia"), signed("10:00", "Storia")),
    )
    // Due ore previste alla stessa ora: la riga ne copre una, la sua.
    assertEquals(listOf("09:00 Arte*", "09:00 Latino", "10:50 Greco"), shownOn(corrected, signed("09:00", "Arte")))
    assertEquals(listOf("09:00 Latino*", "09:00 Arte", "10:50 Greco"), shownOn(corrected, signed("09:00", "Latino")))
  }

  /** Il docente di un'ora spostata puo' firmare anche altrove, e la sua ora deve ancora venire. */
  @Test
  fun theTeacherOfAMovedLessonCanAlsoSignSomewhereElse() {
    // Ha scavalcato Arte e Greco: alle 8 non e' lei.
    val apart = correctedMonday("1:08:00" to slot("12:00", "Latino"))
    assertEquals(listOf("08:00 Latino*", "09:00 Arte", "10:00 Greco", "12:00 Latino"), shownOn(apart, signed("08:00", "Latino")))
    assertEquals(listOf("09:00 Arte", "10:00 Greco", "12:00 Latino*"), shownOn(apart, signed("12:00", "Latino")))

    // Arriva da martedi' alle 8: il lunedi' alle 8 non c'entra, e la supplenza e' di Latino.
    val fromTuesday = correctedMonday("2:08:00" to slot("12:00", "Musica"))
    assertEquals(listOf("08:00 Supplenza*", "09:00 Arte", "10:00 Greco", "12:00 Musica"), shownOn(fromTuesday, signed("08:00", "Supplenza")))

    // Spostata di un'ora, e il registro la scrive gia' li'.
    val learned = TimetableTemplate(
      slots = listOf(slot("08:00", "Latino"), slot("09:00", "Arte"), slot("10:00", "Arte")),
      manualOverrides = mapOf("1:09:00" to slot("10:00", "Arte").copy(room = "12")),
    ).withOverridesApplied()
    assertEquals(listOf("08:00 Latino", "09:00 Arte*", "10:00 Arte"), shownOn(learned, signed("09:00", "Arte")))

    // Con le campanelle da 45 minuti la terza ora e' alle 9:40, e la riga delle 10 e' la terza: Arte viene dopo.
    val short = correctedMonday("1:09:00" to slot("09:00", "Latino"), "1:10:00" to slot("09:40", "Greco"), "1:11:00" to slot("10:05", "Arte"))
    assertEquals(listOf("08:00 Latino", "09:00 Latino", "09:40 Greco", "10:00 Arte*", "10:05 Arte"), shownOn(short, signed("10:00", "Arte")))
  }

  /** Greco alle 9:40 e' rimasta la terza ora, qualunque cosa sia successa alle altre: la riga delle 10 e' la sua. */
  @Test
  fun aLessonIsShownOnceWhateverHappenedToTheOthers() {
    val real = "1:10:00" to slot("09:40", "Greco")
    val jumped = correctedMonday(real, "1:08:00" to slot("12:00", "Latino"))
    assertEquals(listOf("09:00 Arte", "09:40 Greco*", "12:00 Latino"), shownOn(jumped, signed("10:00", "Greco")))
    val added = correctedMonday(real, "1:09:55" to slot("09:55", "Musica").copy(sampleCount = 0))
    assertEquals(listOf("08:00 Latino", "09:00 Arte", "09:40 Greco*", "09:55 Musica"), shownOn(added, signed("10:00", "Greco")))

    // Senza correzioni la riga resta all'ora che dice il registro.
    val learned = TimetableTemplate(slots = listOf(slot("08:05", "Latino")))
    assertEquals(listOf("08:00 Latino*"), shownOn(learned, signed("08:00", "Latino")))
  }

  /** Due ore di fila della stessa materia, e lo studente ha scritto l'ora vera solo della seconda: sono sempre due. */
  @Test
  fun twoHoursOfTheSameSubjectStayTwo() {
    val corrected = correctedMonday("1:09:00" to slot("08:55", "Greco"))
    assertEquals(listOf("08:00 Latino", "08:55 Greco*", "10:00 Greco"), shownOn(corrected, signed("09:00", "Greco")))
    val near = correctedMonday("1:10:00" to slot("09:05", "Arte"))
    assertEquals(listOf("08:00 Latino", "09:00 Arte*", "09:05 Arte"), shownOn(near, signed("09:00", "Arte")))
  }

  /** Due ore firmate con una riga sola: la seconda non resta prevista, se e' proprio la sua. */
  @Test
  fun aTwoHourRowAlsoCoversTheNextHourOfTheSameSubject() {
    fun twoHours(time: String, subject: String) = signed(time, subject).copy(durationMinutes = 120)
    val twoOfLatin = correctedMonday("1:09:00" to slot("09:00", "Latino"))
    assertEquals(listOf("08:00 LATINO*", "10:00 Greco"), shownOn(twoOfLatin, twoHours("08:00", "LATINO")))
    assertEquals(listOf("08:00 Latino*", "09:00 Latino", "10:00 Greco"), shownOn(twoOfLatin, signed("08:00", "Latino")))
    // La riga dice una materia e l'orario un'altra: non si sa chi abbia ragione, e la seconda ora resta.
    assertEquals(listOf("08:00 Latino", "09:00 Latino*", "10:00 Greco"), shownOn(twoOfLatin, twoHours("09:00", "Latino")))
    assertEquals(listOf("08:00 Supplenza*", "09:00 Latino", "10:00 Greco"), shownOn(twoOfLatin, twoHours("08:00", "Supplenza")))

    // Con le campanelle vere da 45 minuti la riga finisce con la seconda ora, e Greco comincia prima delle sue due ore.
    fun real(time: String, end: String, subject: String) = slot(time, subject).copy(endTime = end, durationMinutes = 45)
    val short = correctedMonday(
      "1:08:00" to real("08:10", "08:55", "Latino"), "1:09:00" to real("08:55", "09:40", "Latino"), "1:10:00" to real("09:40", "10:25", "Greco"),
    )
    assertEquals(listOf("08:10 Latino*", "09:40 Greco"), shownOn(short, twoHours("08:00", "Latino")))
    assertEquals(LocalTime.of(9, 40), useCase.getScheduleForDate(monday, listOf(twoHours("08:00", "Latino")), short).first().endTime)

    // Greco e' un'ora sola, prima alle 10 e ora alle 9: la riga dalle 9 alle 11 resta di due ore.
    val earlier = correctedMonday("1:09:00" to slot("12:00", "Arte"), "1:10:00" to slot("09:00", "Greco"))
    assertEquals(listOf("08:00 Latino", "09:00 Greco*", "12:00 Arte"), shownOn(earlier, twoHours("09:00", "Greco")))
    assertEquals(LocalTime.of(11, 0), useCase.getScheduleForDate(monday, listOf(twoHours("09:00", "Greco")), earlier).first { !it.isPredicted }.endTime)

    // La seconda ora spostata a fine mattina non e' piu' di fila: deve ancora venire.
    val apart = correctedMonday("1:09:00" to slot("12:00", "Latino"))
    assertEquals(listOf("08:00 Latino*", "10:00 Greco", "12:00 Latino"), shownOn(apart, twoHours("08:00", "Latino")))

    // Una durata senza senso non fa il giro della mezzanotte fino alla prima ora.
    val endless = signed("09:00", "Latino").copy(durationMinutes = 1_440)
    assertEquals(listOf("08:00 Latino", "09:00 Latino*", "10:00 Greco"), shownOn(twoOfLatin, endless))
  }

  @Test
  fun aTwoHourRowDoesNotCoverASeparateLessonOrTheRestOfALongerBlock() {
    val row = signed("08:00", "Arte").copy(durationMinutes = 120, isSigned = true)
    val first = slot("08:00", "Arte")
    val next = slot("09:00", "Arte")
    val later = next.copy(time = "12:00", endTime = "13:00")
    val moved = TimetableTemplate(slots = listOf(first, next), manualOverrides = mapOf("1:09:00" to later)).withOverridesApplied()
    val block = TimetableTemplate(slots = listOf(first, next.copy(endTime = "11:00", durationMinutes = 120)))
    for (template in listOf(moved, block)) {
      val shown = useCase.getScheduleForDate(monday, listOf(row), template)
      assertEquals(LocalTime.of(10, 0), shown.single { !it.isPredicted }.endTime)
      assertEquals(template.slots.last().time, shown.single { it.isPredicted }.time.toString())
    }
  }

  // --- Helpers ----------------------------------------------------------

  private val monday = LocalDate.of(2026, 10, 12)

  private fun slot(time: String, subject: String) =
    TemplateSlot(dayOfWeek = 1, time = time, durationMinutes = 60, subject = subject, sampleCount = 6)

  private fun correctedMonday(vararg overrides: Pair<String, TemplateSlot>) = TimetableTemplate(
    slots = listOf(slot("08:00", "Latino"), slot("09:00", "Arte"), slot("10:00", "Greco")),
    manualOverrides = mapOf(*overrides),
  ).withOverridesApplied()

  private fun signed(time: String, subject: String) = lesson("$time-$subject", subject, monday.toString(), time = time, endTime = null)

  /** Ora e materia di ogni riga; con l'asterisco se viene dal registro. */
  private fun shownOn(template: TimetableTemplate, vararg signed: Lesson): List<String> =
    useCase.getScheduleForDate(monday, signed.toList(), template)
      .map { "${it.time} ${it.subject}" + if (it.isPredicted) "" else "*" }

  private fun lesson(
    id: String,
    subject: String,
    date: String,
    topic: String? = null,
    time: String = "08:00",
    endTime: String? = "09:00",
    teacher: String? = null,
    room: String? = null,
  ): Lesson {
    return Lesson(
      id = id,
      subject = subject,
      date = date,
      time = time,
      durationMinutes = 60,
      topic = topic,
      teacher = teacher,
      room = room,
      endTime = endTime,
    )
  }

}
