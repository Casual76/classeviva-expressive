package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.MeetingBooking
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingSlot
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingTeacher
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeetingsLogicTest {

  private val zone = ZoneId.of("Europe/Rome")
  private val rossi = MeetingTeacher(id = "t1", name = "ROSSI MARIO", subject = "MATEMATICA")
  private val bianchi = MeetingTeacher(id = "t2", name = "Bianchi Anna", subject = "Inglese")

  @Test
  fun passCarriesTimesQueueStatusAndJoinLink() {
    val booking = MeetingBooking(
      id = "b1",
      teacher = rossi,
      slot = MeetingSlot(
        id = "s1", teacherId = "t1", date = "2026-10-05", startTime = "15:00", endTime = "15:10",
        location = "Aula 3", joinUrl = "https://meet.example.org/abc",
      ),
      status = "confirmed",
      bookingPosition = " 4 ",
    )

    val pass = meetingPass(booking, zone)

    assertEquals("Lunedì 5 ottobre", pass.dayLabel)
    assertEquals("15:00 – 15:10", pass.timeLabel)
    assertEquals("4", pass.queuePosition)
    assertEquals("Aula 3", pass.location)
    assertEquals("Confermato", pass.status.label)
    assertEquals(FluidTone.Success, pass.status.tone)
    assertEquals("https://meet.example.org/abc", pass.joinUrl)
    assertEquals(LocalDateTime.of(2026, 10, 5, 15, 0).atZone(zone).toInstant().toEpochMilli(), pass.startEpochMillis)
    assertEquals(LocalDateTime.of(2026, 10, 5, 15, 10).atZone(zone).toInstant().toEpochMilli(), pass.endEpochMillis)
  }

  @Test
  fun passWithoutEndLastsTheDefaultAndWithoutDateHasNoCalendar() {
    val noEnd = meetingPass(
      MeetingBooking("b", rossi, MeetingSlot("s", "t1", "2026-10-05", "15:00", joinUrl = "javascript:x"), status = ""),
      zone,
    )
    assertEquals(DefaultMeetingMinutes * 60_000, noEnd.endEpochMillis!! - noEnd.startEpochMillis!!)
    assertNull(noEnd.joinUrl)
    assertEquals("Prenotato", noEnd.status.label)

    val noDate = meetingPass(MeetingBooking("b", rossi, MeetingSlot("s", "t1", "da definire", "15:00"), status = "In attesa"), zone)
    assertNull(noDate.startEpochMillis)
    assertEquals(FluidTone.Warning, noDate.status.tone)
  }

  @Test
  fun statusesReadAsWords() {
    assertEquals(FluidTone.Danger, meetingStatus("Annullato dal docente").tone)
    assertEquals("In attesa", meetingStatus("pending").label)
    assertEquals("Particolare", meetingStatus("particolare").label)
  }

  @Test
  fun availableSlotsAreGroupedByTeacherInTimeOrder() {
    val slots = listOf(
      MeetingSlot("a", "t1", "2026-10-06", "16:00"),
      MeetingSlot("b", "t1", "2026-10-06", "15:30"),
      MeetingSlot("c", "t2", "2026-10-05", "09:00"),
      MeetingSlot("d", "t1", "2026-10-07", "10:00", available = false),
      MeetingSlot("e", "t3", "2026-10-08", "11:00"),
    )

    val groups = groupSlotsByTeacher(slots, listOf(rossi, bianchi))

    assertEquals(listOf("t2", "t1", "t3"), groups.map { it.teacherId })
    assertEquals(listOf("b", "a"), groups[1].slots.map { it.id })
    assertEquals("Docente", groups[2].name)
    assertEquals("Lun 5 ott · 09:00", groups[0].slots.single().pillLabel())
  }

  @Test
  fun bookingsAreSortedFromTheClosest() {
    val later = MeetingBooking("late", rossi, MeetingSlot("s1", "t1", "2026-10-09", "10:00"), "ok")
    val sooner = MeetingBooking("soon", bianchi, MeetingSlot("s2", "t2", "2026-10-05", "18:00"), "ok")
    assertEquals(listOf("soon", "late"), sortedBookings(listOf(later, sooner)).map { it.id })
  }

  @Test
  fun meetingTeacherIsFoundByNameInAnyOrderOrBySubject() {
    val teachers = listOf(rossi, bianchi)
    assertEquals(rossi, findMeetingTeacher(teachers, "fisica", listOf("Prof. Mario Rossi")))
    assertEquals(bianchi, findMeetingTeacher(teachers, "inglese", emptyList()))
    assertNull(findMeetingTeacher(teachers, "storia", listOf("Verdi Luca")))
  }
}
