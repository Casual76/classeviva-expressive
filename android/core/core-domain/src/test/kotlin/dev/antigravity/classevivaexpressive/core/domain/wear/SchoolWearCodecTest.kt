package dev.antigravity.classevivaexpressive.core.domain.wear

import org.junit.Assert.*
import org.junit.Test

class SchoolWearCodecTest {
  @Test fun oldPayloadsAndFutureFields() {
    val schedule = SchoolWearCodec.decodeSchedule("""{"dayLabel":"Oggi","future":1}""")
    assertEquals(WearSchedulePayload("Oggi"), schedule)
    val tasks = SchoolWearCodec.decodeTasks("""{"items":[],"new":true}""")
    assertEquals(WearTasksPayload(), tasks)
    assertNull(SchoolWearCodec.decodeChange("hw-1"))
    assertNull(SchoolWearCodec.decodeChange("{}"))
    assertNull(SchoolWearCodec.decodeSync("bad"))
  }

  @Test fun scopedChangesAndConfirmation() {
    val change = WearHomeworkChange(WearScope("S1", "2026-2027"), "hw", 123L)
    assertEquals(change, SchoolWearCodec.decodeChange(SchoolWearCodec.encodeChange(change)))
    assertNull(SchoolWearCodec.decodeChange(SchoolWearCodec.encodeChange(change.copy(revision = 0))))
    val sync = WearSyncPayload(requestId = "request", versions = mapOf("media" to 123L))
    assertEquals(sync, SchoolWearCodec.decodeSync(SchoolWearCodec.encodeSync(sync)))
  }
}
