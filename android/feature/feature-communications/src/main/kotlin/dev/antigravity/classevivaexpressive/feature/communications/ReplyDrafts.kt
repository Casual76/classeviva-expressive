package dev.antigravity.classevivaexpressive.feature.communications

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.MutableStateFlow

private const val MaxSavedDrafts = 8
private const val DraftsKey = "board.replies"

internal data class ReplyOwner(val student: String, val year: String, val login: String, val epoch: Long)
internal data class ReplyDraft(val text: String, val started: Boolean = false, val filePending: Boolean = false) {
  val pending get() = started || filePending
}

/** L'invio in corso vive nel ViewModel. Se resta solo il segno di partenza, l'esito va verificato. */
internal class ReplyDrafts(private val saved: SavedStateHandle) {
  private val drafts = linkedMapOf<Pair<String, String>, ReplyDraft>()
  val current = MutableStateFlow<Map<String, ReplyDraft>>(emptyMap())
  var owner: ReplyOwner? = null
    private set

  fun select(next: ReplyOwner?) {
    val previous = owner
    owner = next
    if (next == null || (previous != null && previous.copy(year = next.year) != next)) {
      drafts.clear()
      saved.remove<ArrayList<String>>(DraftsKey)
    } else if (previous == null) {
      val values = saved.get<ArrayList<String>>(DraftsKey)
      if (values != null && values.take(2) == listOf(next.student, next.login) && (values.size - 2) % 4 == 0) {
        for ((year, id, text, phase) in values.drop(2).chunked(4)) {
          drafts[year to id] = ReplyDraft(text, started = "r" in phase, filePending = "f" in phase)
        }
      } else {
        saved.remove<ArrayList<String>>(DraftsKey)
      }
    }
    publish()
  }

  fun markFile(id: String, pending: Boolean) = put(id, current.value[id], pending)

  fun put(id: String, draft: ReplyDraft?, filePending: Boolean? = null) {
    val scope = owner ?: return
    val key = scope.year to id
    val previous = drafts.remove(key)
    val next = (draft ?: ReplyDraft("")).copy(filePending = filePending ?: (previous?.filePending == true))
    if (next.text.isNotEmpty() || next.pending) {
      drafts[key] = next
    } else if (previous == null) return
    val values = arrayListOf(scope.student, scope.login)
    // Parcel usa UTF-16. Riserviamo spazio anche per id, lunghezze e allineamento.
    var budget = 31_500 - scope.student.length - scope.login.length
    val (pending, ordinary) = drafts.entries.partition { it.value.pending }
    val selected = pending + ordinary.takeLast((MaxSavedDrafts - pending.size).coerceAtLeast(0))
    var reserved = pending.sumOf { it.key.first.length + it.key.second.length + 32 }
    for ((notice, value) in selected) {
      val overhead = notice.first.length + notice.second.length + 32
      if (value.pending) reserved -= overhead
      if (overhead > budget) continue
      val text = value.text.takeIf { it.length < 16_000 && it.length + overhead <= budget - reserved }.orEmpty()
      if (text.isEmpty() && !value.pending) continue
      val phase = (if (value.started) "r" else "") + (if (value.filePending) "f" else "")
      values.addAll(listOf(notice.first, notice.second, text, phase))
      budget -= overhead + text.length
    }
    if (values.size == 2) saved.remove<ArrayList<String>>(DraftsKey) else saved[DraftsKey] = values
    publish()
  }

  private fun publish() {
    current.value = drafts.filterKeys { it.first == owner?.year }.mapKeys { it.key.second }
  }
}
