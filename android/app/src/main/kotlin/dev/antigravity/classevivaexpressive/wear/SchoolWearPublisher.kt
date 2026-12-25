package dev.antigravity.classevivaexpressive.wear

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.BuildConfig
import dev.antigravity.classevivaexpressive.core.data.repository.SchoolDataRepository
import dev.antigravity.classevivaexpressive.core.data.repository.WearSchoolData
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.classevivaexpressive.core.domain.wear.WearScope
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSyncPayload
import dev.antigravity.fluidengine.wear.sync.FluidWearFormat
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.Base64
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SchoolWearClock(
  val nowMillis: () -> Long = System::currentTimeMillis,
  val zoneId: () -> ZoneId = ZoneId::systemDefault,
) {
  fun today() = Instant.ofEpochMilli(nowMillis()).atZone(zoneId()).toLocalDate()
}

/** I flussi del registro partono solo al primo contatto. L'ora della lezione la segue il polso. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@Singleton
class SchoolWearPublisher internal constructor(
  private val session: StateFlow<UserSession?>,
  private val sources: (String, SchoolYearRef) -> Flow<WearSchoolData>,
  private val transport: WearStatusTransport,
  private val store: WearPublicationStore,
  private val clock: SchoolWearClock = SchoolWearClock(),
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val debounceMillis: Long = 500,
  private val publishNowTimeoutMillis: Long = 5_000,
) {
  @Inject
  constructor(
    sessionStore: SessionStore,
    repository: Provider<SchoolDataRepository>,
    transport: WearStatusTransport,
    @ApplicationContext context: Context,
  ) : this(
    sessionStore.session,
    { student, year -> repository.get().observeWearData(student, year) },
    transport,
    FileWearPublicationStore(context),
  )

  private val mutex = Mutex()
  private var job: Job? = null
  private var state = store.load()
  private val contacts = MutableStateFlow(0L)
  private val connectedOnce = MutableStateFlow(state.node != null || state.owner != null || state.pendingWithdrawal)

  private fun save(next: WearPublication) {
    if (state == next) return
    store.save(next)
    state = next
  }

  suspend fun seen(node: String) = withContext(ioDispatcher) {
    mutex.withLock {
      save(state.copy(node = node))
      contacts.value++
      connectedOnce.value = true
    }
  }

  @Synchronized
  fun start(scope: CoroutineScope): Job {
    job?.takeIf { it.isActive }?.let { return it }
    return scope.launch(ioDispatcher) {
      // Prima di questa versione il ponte non registrava i nodi. Anche quel logout deve ritirare i dati.
      if (!connectedOnce.value) {
        var previous = session.value?.studentId
        combine(connectedOnce, session) { known, user ->
          val exit = previous != null && previous != user?.studentId
          previous = user?.studentId
          if (!known && exit) mutex.withLock {
            if (!withdraw()) connectedOnce.value = true
          }
          known
        }.first { it }
      }
      var observed = current()
      var retries = 0
      combine(session.map { it?.studentId }.distinctUntilChanged(), days()) { _, _ -> current() }
        .flatMapLatest { account ->
          flow {
            emit(Pass(account))
            if (account != null) {
              sources(account.student, account.year).distinctUntilChanged().debounce(debounceMillis)
                .collect { emit(Pass(account, it)) }
            }
          }
        }
        .onEach { pass ->
          mutex.withLock {
            if (pass.account != current()) return@withLock
            if (pass.account != observed) retries = 0
            observed = pass.account
            check(prepare(pass.account))
            if (pass.account != null) {
              val data = pass.data ?: return@withLock
              check(publish(pass.account, data))
            }
            retries = 0
          }
        }
        .retryWhen { cause, _ ->
          if (cause is CancellationException) throw cause
          // Fra i tentativi i flussi Room restano chiusi. Un nuovo contatto anticipa il risveglio.
          val before = contacts.value
          val resume = combine(session, contacts) { _, count -> count != before || current() != observed }
          val wait = RetryDelays.getOrNull(retries) ?: HourlyRetryMillis
          if (withTimeoutOrNull(wait) { resume.first { it } } == true) {
            retries = 0
          } else if (retries < RetryDelays.size) {
            retries++
          }
          true
        }.collect()
    }.also { job = it }
  }

  /** La ricevuta positiva richiede una lettura completa e una pubblicazione riuscita. */
  suspend fun publishNow(requestId: String? = null, known: Map<String, Long>? = null): Boolean =
    withContext(ioDispatcher) {
      val account = current()
      val data = account?.let {
        withTimeoutOrNull(publishNowTimeoutMillis) { sources(it.student, it.year).first() }
          ?: return@withContext false
      }
      mutex.withLock {
        if (account != current()) return@withLock false
        if (!prepare(account)) return@withLock false
        if (account == null) return@withLock requestId == null || marker(true, requestId)
        publish(account, checkNotNull(data), requestId, known)
      }
    }

  private fun days() = flow {
    while (true) {
      val today = clock.today()
      emit(today)
      val midnight = today.plusDays(1).atStartOfDay(clock.zoneId()).toInstant().toEpochMilli()
      delay((midnight - clock.nowMillis()).coerceAtLeast(1L))
    }
  }

  private data class Account(val student: String, val year: SchoolYearRef) {
    val owner = hash("$student:${year.id}".toByteArray())
  }
  private data class Pass(val account: Account?, val data: WearSchoolData? = null)

  private fun current() = session.value?.studentId?.takeIf { it.isNotBlank() }?.let {
    Account(it, SchoolYearSelectionPolicy.current(clock.today()))
  }

  /** Il cambio d'ambito passa sempre per il ritiro, anche se la prossima lettura si blocca. */
  private suspend fun prepare(account: Account?): Boolean {
    if (state.pendingWithdrawal || (state.owner != null && state.owner != account?.owner) ||
      (account == null && state.since == 0L)
    ) {
      if (!withdraw()) return false
    }
    if (account == null || state.owner == account.owner) return true
    if (current() != account) return false
    val since = maxOf(clock.nowMillis(), state.since + 1)
    if (!marker(false, since = since)) return false
    save(state.copy(owner = account.owner, since = since, keys = emptyMap()))
    return true
  }

  private suspend fun publish(
    account: Account, data: WearSchoolData, requestId: String? = null, known: Map<String, Long>? = null,
  ): Boolean {
    val now = clock.nowMillis()
    val input = SchoolWearInput.of(data, now, clock.zoneId()).copy(scope = WearScope(account.student, account.year.id))
    // Le chiavi di compatibilità contengono l'ora di invio. La loro impronta dipende
    // dall'orario del giorno, non da quanto è avanzata la lezione fra due avvii.
    val daily = input.copy(now = input.now.toLocalDate().atStartOfDay())
    val schedule = SchoolWearSnapshotMapper.todaySchedule(daily).copy(updatedAtMillis = 0)
    val scheduleFingerprint = hash(FluidWearFormat.encode(schedule))
    val keys = state.keys.toMutableMap()
    var success = true
    for (status in SchoolWearSnapshotMapper.map(input)) {
      if (current() != account) break
      val previous = keys[status.key]
      val fingerprint = when (status.key) {
        SchoolWearKeys.TodaySchedule, SchoolWearKeys.Lesson -> scheduleFingerprint
        else -> hash(FluidWearFormat.encode(status.copy(updatedAtMillis = 0)))
      }
      if (previous?.fingerprint == fingerprint && (known == null || known[status.key] == previous.version)) continue
      val version = maxOf(now, state.since, (previous?.version ?: 0L) + 1)
      if (attempt { transport.publish(status.copy(updatedAtMillis = version)) }) {
        keys[status.key] = PublishedKey(fingerprint, version)
      } else {
        success = false
      }
    }
    if (current() != account) {
      withdraw()
      return false
    }
    save(state.copy(keys = keys))
    return success && (requestId == null || marker(false, requestId))
  }

  private suspend fun withdraw(): Boolean {
    val since = if (state.pendingWithdrawal) state.since else maxOf(clock.nowMillis(), state.since + 1)
    save(state.copy(pendingWithdrawal = true, since = since, keys = emptyMap()))
    var ok = marker(true)
    for (key in SchoolWearKeys.All) {
      if (!attempt { transport.withdraw(key) }) ok = false
    }
    if (ok) save(state.copy(owner = null, pendingWithdrawal = false))
    return ok
  }

  private suspend fun marker(signedOut: Boolean, request: String? = null, since: Long = state.since): Boolean {
    val versions = if (request != null && !signedOut) state.keys.mapValues { it.value.version } else emptyMap()
    val payload = WearSyncPayload(signedOut, request, versions, since)
    return attempt {
      transport.publish(FluidWearStatus(
        SchoolWearKeys.Sync, "Sincronizzazione", "", SchoolWearCodec.encodeSync(payload),
        updatedAtMillis = maxOf(since, clock.nowMillis()),
      ))
    }
  }

  private suspend fun attempt(block: suspend () -> Boolean): Boolean {
    var ok = false
    return absorbWearErrors { ok = block() } && ok
  }

  private companion object {
    const val HourlyRetryMillis = 60 * 60_000L
    val RetryDelays = listOf(60_000L, 120_000L, 240_000L)
    fun hash(bytes: ByteArray): String =
      Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes))
  }
}

@Module
@InstallIn(SingletonComponent::class)
object SchoolWearModule {
  @Provides
  @Singleton
  fun provideWearStatusTransport(@ApplicationContext context: Context): WearStatusTransport =
    if (BuildConfig.WATCH_BRIDGE) PlayServicesWearTransport(context) else NoWatchTransport
}
