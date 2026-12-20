package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.database.database.CommunicationReplyRow
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

class CommunicationReadMergeTest {
  private val local = CommunicationReplyRow("A", "2025-2026", "c1", "NO", null, true)

  @Test
  fun keepsLocalReadWhenRemoteIsUnread() {
    val merged = listOf(communication("c1")).withLocalNoticeboardState(listOf(local)).single()
    assertEquals(JsonPrimitive(true), merged["read"])
    assertEquals(JsonPrimitive("NO"), merged["joinReply"])
    assertEquals(JsonPrimitive("YES"), merged["signReply"])
  }

  @Test
  fun doesNotMarkOtherRemoteUnreadItems() {
    val merged = listOf(communication("c1"), communication("c2")).withLocalNoticeboardState(listOf(local))
    assertEquals(JsonPrimitive(true), merged.first()["read"])
    assertEquals(communication("c2"), merged.last())
  }

  private fun communication(id: String) = buildJsonObject {
    put("id", id)
    put("read", false)
    put("signReply", "YES")
  }
}
