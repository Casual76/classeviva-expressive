package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.database.database.CommunicationReplyRow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

internal fun List<JsonObject>.withLocalNoticeboardState(replies: List<CommunicationReplyRow>): List<JsonObject> {
  if (replies.isEmpty()) return this
  val byId = replies.associateBy { it.id }
  return map { row ->
    val saved = byId[(row["id"] as? JsonPrimitive)?.contentOrNull] ?: return@map row
    buildJsonObject {
      row.forEach { (key, value) -> put(key, value) }
      if (saved.read) put("read", true)
      saved.joinReply?.let { put("joinReply", it) }
      saved.signReply?.let { put("signReply", it) }
    }
  }
}
