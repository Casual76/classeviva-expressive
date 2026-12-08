package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearEvents
import dev.antigravity.fluidengine.wear.sync.FluidWearEvent
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * Che cosa fa il telefono con un evento del polso. `true` = salvato («Registrato» sull'orologio),
 * `false` = rifiutato («Non registrato»).
 *
 * Senza una sessione Classeviva si rifiuta tutto: un compito non si segna a nome di nessuno. Non
 * lancia mai (il servizio del Data Layer gira in `runBlocking`: un'eccezione chiuderebbe il
 * processo), tranne la cancellazione.
 */
@Singleton
class SchoolWearEventHandler internal constructor(
  private val isSignedIn: () -> Boolean,
  private val setHomeworkDone: suspend (homeworkId: String, done: Boolean) -> Unit,
  private val publishNow: suspend () -> Unit,
) {
  @Inject
  constructor(
    sessionStore: SessionStore,
    homeworkRepository: HomeworkRepository,
    publisher: SchoolWearPublisher,
  ) : this(
    isSignedIn = { sessionStore.session.value?.studentId?.isNotBlank() == true },
    // Salva in Room e registra la modifica per il sync dell'Account Pampa.
    setHomeworkDone = { id, done -> homeworkRepository.setHomeworkDone(id, done) },
    publishNow = { publisher.publishNow() },
  )

  suspend fun handle(event: FluidWearEvent): Boolean {
    if (!isSignedIn()) return false
    return when (event.type) {
      SchoolWearEvents.MarkHomeworkDone -> markHomework(event.payload, done = true)
      SchoolWearEvents.UndoHomeworkDone -> markHomework(event.payload, done = false)
      SchoolWearEvents.RequestSync -> {
        refreshWatch()
        true
      }
      else -> false
    }
  }

  private suspend fun markHomework(payload: String, done: Boolean): Boolean {
    val homeworkId = payload.trim()
    if (homeworkId.isEmpty()) return false
    val saved = try {
      setHomeworkDone(homeworkId, done)
      true
    } catch (cancel: CancellationException) {
      throw cancel
    } catch (error: Exception) {
      false
    }
    // La ricevuta dice solo se e' salvato: un orologio non raggiungibile non la cambia.
    if (saved) refreshWatch()
    return saved
  }

  private suspend fun refreshWatch() {
    absorbWearErrors { publishNow() }
  }
}
