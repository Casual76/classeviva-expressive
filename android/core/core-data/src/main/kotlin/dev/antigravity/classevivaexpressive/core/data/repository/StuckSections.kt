package dev.antigravity.classevivaexpressive.core.data.repository

import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataEntity
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.runningFold

/** Le sezioni che si leggono spesso: se una di queste va e un'altra no, il problema non e' la rete. */
internal val ComparedSections =
  listOf(GradesSection, AgendaSection, AbsencesSection, CommunicationsSection, LessonsSection)

private val StuckAfterMillis = TimeUnit.HOURS.toMillis(24)

/**
 * L'ultima lettura riuscita di [section], se da allora fallisce e un'altra sezione e' andata almeno un giorno dopo.
 *
 * Mentre un giro e' in corso l'errore di prima e' gia' cancellato e quello nuovo non c'e' ancora: vale quello che si diceva,
 * o la riga sparirebbe e tornerebbe a ogni giro. All'inizio non si dice niente: cambiato anno o studente, la pagina
 * terrebbe la data di quello di prima.
 */
internal fun Flow<List<SyncMetadataEntity>>.stuckSince(section: String): Flow<Long?> =
  runningFold(null as Long?) { said, rows ->
    val own = rows.firstOrNull { it.section == section }
    if (own?.isRunning() == true) return@runningFold said
    val last = own?.lastSuccessAtEpochMillis?.takeIf { own.lastError != null }
    val newest = rows.maxOfOrNull { it.lastSuccessAtEpochMillis ?: 0L } ?: 0L
    last?.takeIf { newest - it >= StuckAfterMillis }
  }
    .drop(1)
    .distinctUntilChanged()

private fun SyncMetadataEntity.isRunning(): Boolean =
  lastError == null && (lastAttemptAtEpochMillis ?: 0L) > (lastSuccessAtEpochMillis ?: 0L)
