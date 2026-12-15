package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.data.repository.WearHomeworkWriter
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearEvents
import dev.antigravity.classevivaexpressive.core.domain.wear.WearHomeworkChange
import dev.antigravity.fluidengine.wear.sync.FluidWearEvent
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SchoolWearEventHandler internal constructor(
  private val save: suspend (WearHomeworkChange, String, Boolean) -> Boolean,
  private val refresh: suspend (String, Map<String, Long>?) -> Boolean,
) {
  @Inject constructor(writer: WearHomeworkWriter, publisher: SchoolWearPublisher) :
    this(writer::save, { id, versions -> publisher.publishNow(id, versions) })

  suspend fun handle(event: FluidWearEvent): Boolean {
    var accepted = false
    absorbWearErrors {
      accepted = when (event.type) {
        // Anche da disconnessi si ritenta il ritiro. Un timeout non dà una ricevuta positiva.
        SchoolWearEvents.RequestSync -> refresh(event.id, SchoolWearCodec.decodeSync(event.payload)?.versions)
        SchoolWearEvents.MarkHomeworkDone, SchoolWearEvents.UndoHomeworkDone -> {
          val change = SchoolWearCodec.decodeChange(event.payload) ?: return false
          // Il flusso Room pubblica le sole chiavi cambiate.
          save(change, event.id, event.type == SchoolWearEvents.MarkHomeworkDone)
        }
        else -> false
      }
    }
    return accepted
  }
}
