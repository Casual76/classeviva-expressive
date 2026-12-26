package dev.antigravity.classevivaexpressive.feature.communications

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.MutableStateFlow

internal const val ReplyTextLimit = 4_000
internal const val ReplyVerificationMessage = "Invio da verificare. Controlla il registro prima di riprovare."
private const val MaxSavedDrafts = 8
private const val DraftsKey = "board.replies"

internal data class ReplyOwner(val student: String, val year: String, val login: Long)
internal data class ReplyDraft(val text: String, val started: Boolean = false)

/** L'invio in corso vive nel ViewModel. Se resta solo il segno di partenza, l'esito va verificato. */
internal class ReplyDrafts(private val saved: SavedStateHandle) {
  private val drafts = linkedMapOf<Pair<String, String>, ReplyDraft>()
  val current = MutableStateFlow<Map<String, ReplyDraft>>(emptyMap())
  var owner: ReplyOwner? = null
    private set

  fun select(next: ReplyOwner?) {
    val previous = owner
    owner = next
    if (next == null || (previous != null && (previous.student != next.student || previous.login != next.login))) {
      drafts.clear()
      saved.remove<ArrayList<String>>(DraftsKey)
    } else if (previous == null) {
      val values = saved.get<ArrayList<String>>(DraftsKey)
      if (values != null && values.firstOrNull() == next.student && (values.size - 1) % 4 == 0) {
        for ((year, id, text, phase) in values.drop(1).chunked(4).takeLast(MaxSavedDrafts)) {
          drafts[year to id] = ReplyDraft(text.take(ReplyTextLimit), started = phase == "started")
        }
      } else {
        saved.remove<ArrayList<String>>(DraftsKey)
      }
    }
    publish()
  }

  fun put(id: String, draft: ReplyDraft?) {
    val scope = owner ?: return
    val key = scope.year to id
    val previous = drafts.remove(key)
    if (draft != null && draft.text.isNotEmpty()) {
      drafts[key] = draft
    } else if (previous == null) return
    if (drafts.isEmpty()) {
      saved.remove<ArrayList<String>>(DraftsKey)
    } else {
      // Nello stato dell'attività solo le ultime bozze e la fase, mai URL, allegati o dettagli.
      val values = arrayListOf(scope.student)
      for ((notice, value) in drafts.entries.toList().takeLast(MaxSavedDrafts)) {
        values.add(notice.first)
        values.add(notice.second)
        values.add(value.text.take(ReplyTextLimit))
        values.add(if (value.started) "started" else "draft")
      }
      saved[DraftsKey] = values
    }
    publish()
  }

  private fun publish() {
    current.value = drafts.filterKeys { it.first == owner?.year }.mapKeys { it.key.second }
  }
}
