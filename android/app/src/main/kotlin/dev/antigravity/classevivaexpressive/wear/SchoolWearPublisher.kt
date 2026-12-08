package dev.antigravity.classevivaexpressive.wear

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** I flussi del registro da cui il polso legge. Freddi: si aprono solo quando c'e' una sessione. */
class SchoolWearSources(
  val timetable: Flow<TimetableTemplate>,
  val lessons: Flow<List<Lesson>>,
  val grades: Flow<List<Grade>>,
  val periods: Flow<List<Period>>,
  val agenda: Flow<List<AgendaItem>>,
  val homeworks: Flow<List<Homework>>,
  val communications: Flow<List<Communication>>,
  val notes: Flow<List<Note>>,
) {
  /** Tutto insieme, in un solo valore. */
  fun data(): Flow<SchoolWearData> = combine(
    combine(timetable, lessons, grades, periods) { timetable, lessons, grades, periods ->
      SchoolWearData(timetable = timetable, lessons = lessons, grades = grades, periods = periods)
    },
    combine(agenda, homeworks, communications, notes) { agenda, homeworks, communications, notes ->
      SchoolWearData(agenda = agenda, homeworks = homeworks, communications = communications, notes = notes)
    },
  ) { academic, school ->
    academic.copy(
      agenda = school.agenda,
      homeworks = school.homeworks,
      communications = school.communications,
      notes = school.notes,
    )
  }
}

/** L'ora del publisher: di serie l'orologio di sistema e il fuso del telefono. */
class SchoolWearClock(
  val nowMillis: () -> Long = { java.lang.System.currentTimeMillis() },
  val zoneId: () -> ZoneId = ZoneId::systemDefault,
) {
  companion object {
    val Default = SchoolWearClock()
  }
}

/**
 * Tiene gli stati dell'orologio uguali a quello che dice l'app.
 *
 * - Con una sessione Classeviva legge i repository, aspetta che i dati si fermino ([debounceMillis])
 *   e pubblica solo le chiavi cambiate (il confronto ignora `updatedAtMillis`). Un battito ogni
 *   [tickMillis] ricalcola «adesso»: la lezione in corso diventa la prossima senza che cambi un dato.
 * - Senza sessione (uscita, account cancellato) ritira **tutte** le chiavi di [SchoolWearKeys.All],
 *   una volta sola: l'orologio non tiene mai i dati di uno studente che non c'e' piu'.
 *
 * Ogni errore del trasporto si assorbe: senza Play services o senza orologio il ciclo continua.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@Singleton
class SchoolWearPublisher internal constructor(
  private val session: StateFlow<UserSession?>,
  private val sources: SchoolWearSources,
  private val transport: WearStatusTransport,
  private val clock: SchoolWearClock = SchoolWearClock.Default,
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val debounceMillis: Long = DefaultDebounceMillis,
  private val tickMillis: Long = DefaultTickMillis,
  private val publishNowTimeoutMillis: Long = DefaultPublishNowTimeoutMillis,
) {
  @Inject
  constructor(
    sessionStore: SessionStore,
    lessonsRepository: LessonsRepository,
    gradesRepository: GradesRepository,
    agendaRepository: AgendaRepository,
    homeworkRepository: HomeworkRepository,
    communicationsRepository: CommunicationsRepository,
    transport: WearStatusTransport,
  ) : this(
    session = sessionStore.session,
    sources = SchoolWearSources(
      timetable = lessonsRepository.observeTimetableTemplate(),
      lessons = lessonsRepository.observeLessons(),
      grades = gradesRepository.observeGrades(),
      periods = gradesRepository.observePeriods(),
      agenda = agendaRepository.observeAgenda(),
      homeworks = homeworkRepository.observeHomeworks(),
      communications = communicationsRepository.observeCommunications(),
      notes = communicationsRepository.observeNotes(),
    ),
    transport = transport,
  )

  private val mutex = Mutex()
  private val startLock = Any()
  private var job: Job? = null

  /** L'ultimo stato pubblicato per chiave, con `updatedAtMillis = 0`: il confronto della deduplica. */
  private val published = mutableMapOf<String, FluidWearStatus>()
  private var publishedFor: String? = null
  private var allWithdrawn = false

  /** Avvia il ciclo nel [scope] dell'app. Chiamato due volte, non ne avvia un secondo. */
  fun start(scope: CoroutineScope): Job {
    synchronized(startLock) {
      job?.takeIf { it.isActive }?.let { return it }
      return launchLoop(scope).also { job = it }
    }
  }

  private fun launchLoop(scope: CoroutineScope): Job =
    scope.launch(ioDispatcher) {
      studentIds()
        .flatMapLatest { studentId ->
          if (studentId == null) {
            flowOf<Pass>(Pass.SignedOut)
          } else {
            combine(sources.data().debounce(debounceMillis), ticks()) { data, _ -> Pass.SignedIn(studentId, data) }
          }
        }
        .collect { pass ->
          when (pass) {
            Pass.SignedOut -> withdrawAll()
            is Pass.SignedIn -> publish(pass.studentId, pass.data, force = false)
          }
        }
    }

  /**
   * Ripubblica subito tutto quello che c'e' (o ritira tutto, senza sessione), senza aspettare il
   * debounce ne' il prossimo battito. Lo usa il servizio del Data Layer dopo un evento del polso.
   * Non lancia per un errore del trasporto e non aspetta piu' di [publishNowTimeoutMillis] i dati.
   */
  suspend fun publishNow() {
    withContext(ioDispatcher) {
      val studentId = session.value?.studentId?.takeIf(String::isNotBlank)
      if (studentId == null) {
        withdrawAll()
        return@withContext
      }
      val data = withTimeoutOrNull(publishNowTimeoutMillis) { sources.data().first() } ?: return@withContext
      publish(studentId, data, force = true)
    }
  }

  private fun studentIds(): Flow<String?> =
    session.map { it?.studentId?.takeIf(String::isNotBlank) }.distinctUntilChanged()

  /** Subito, poi allo scoccare di ogni [tickMillis]. */
  private fun ticks(): Flow<Unit> = flow {
    while (true) {
      emit(Unit)
      val now = clock.nowMillis()
      val wait = tickMillis - Math.floorMod(now, tickMillis)
      delay(if (wait <= 0L) tickMillis else wait)
    }
  }

  private suspend fun publish(studentId: String, data: SchoolWearData, force: Boolean) {
    val input = SchoolWearInput.of(data, clock.nowMillis(), clock.zoneId())
    val statuses = SchoolWearSnapshotMapper.map(input)
    mutex.withLock {
      if (publishedFor != studentId) {
        // Un altro studente: niente di quello pubblicato prima vale piu' come confronto.
        published.clear()
        publishedFor = studentId
      }
      for (status in statuses) {
        val comparable = status.copy(updatedAtMillis = 0L)
        if (!force && published[status.key] == comparable) continue
        if (absorbWearErrors { transport.publish(status) }) {
          published[status.key] = comparable
        } else {
          // Si riprova al prossimo passaggio.
          published.remove(status.key)
        }
      }
      allWithdrawn = false
    }
  }

  private suspend fun withdrawAll() {
    mutex.withLock {
      if (allWithdrawn) return
      var allOk = true
      for (key in SchoolWearKeys.All) {
        if (!absorbWearErrors { transport.withdraw(key) }) allOk = false
      }
      published.clear()
      publishedFor = null
      allWithdrawn = allOk
    }
  }

  private sealed interface Pass {
    object SignedOut : Pass
    data class SignedIn(val studentId: String, val data: SchoolWearData) : Pass
  }

  companion object {
    const val DefaultDebounceMillis: Long = 500L
    const val DefaultTickMillis: Long = 60_000L
    const val DefaultPublishNowTimeoutMillis: Long = 5_000L
  }
}

@Module
@InstallIn(SingletonComponent::class)
object SchoolWearModule {
  @Provides
  @Singleton
  fun provideWearStatusTransport(@ApplicationContext context: Context): WearStatusTransport =
    PlayServicesWearTransport(context)
}
