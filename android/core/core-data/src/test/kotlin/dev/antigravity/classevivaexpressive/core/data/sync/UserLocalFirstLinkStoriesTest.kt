package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncTest.FakeDeviceStorage
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideEntity
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventEntity
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionEntity
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalEntity
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.fluidengine.account.AccountProfile
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.AppKeyResult
import dev.antigravity.fluidengine.sync.InMemorySyncStore
import dev.antigravity.fluidengine.sync.MemorySyncRelay
import dev.antigravity.fluidengine.sync.SyncSpaceId
import dev.antigravity.fluidengine.sync.SyncStore
import dev.antigravity.fluidengine.sync.testing.FakeSyncRelay
import io.mockk.clearAllMocks
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.fail
import org.junit.Test

/**
 * Il primo collegamento con storie a caso, sempre le stesse: due o tre telefoni sullo stesso relay, dati scritti prima e
 * dopo l'accesso, sincronizzazioni col tasto o da sole, processi uccisi, richieste e risposte perse, uscite e rientri.
 * Alla fine, tornata la calma: tutti uguali, niente fermo, vale la modifica piu' recente, e cio' che non ha data non si
 * perde senza una domanda. Per cercare di piu' si allarga [Stories].
 */
class UserLocalFirstLinkStoriesTest {
  private val harness = UserLocalSyncTest()
  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  private enum class Kind(val space: SyncSpaceId, val dated: Boolean) {
    GOAL(UserLocalSyncSpaces.SubjectGoals, true),
    CATEGORY(UserLocalSyncSpaces.AgendaCategoryOverrides, true),
    DONE(UserLocalSyncSpaces.HomeworkCompletions, true),
    EVENT(UserLocalSyncSpaces.CustomEvents, false),
    SLOT(UserLocalSyncSpaces.TimetableOverrides, false),
    COLOR(UserLocalSyncSpaces.SubjectColors, false),
    NOTIF(UserLocalSyncSpaces.NotificationPreferences, false),
  }

  private data class Key(val student: String, val kind: Kind, val name: String)

  /** [overlap]: mentre uno sincronizza l'altro scrive. [together]: si collegano negli stessi momenti, coi dati gia' scritti. */
  private data class Options(
    val seed: Int,
    val devices: Int,
    val skewed: Boolean,
    val overlap: Boolean,
    val students: Boolean,
    val together: Boolean = false,
    val kinds: List<Kind> = Kind.entries,
    val keys: Boolean = false,
  )

  private inner class Story(val options: Options) {
    val random = Random(options.seed)
    var now = Start
    val relay = MemorySyncRelay(now = { now })
    val log = ArrayList<String>()
    var serial = 1
    val phones = List(options.devices) { Phone("n${options.seed}_${('a' + it)}") }

    /** L'ultima scrittura di cui si sa la data: quella che deve valere. */
    val truth = HashMap<Key, Pair<Long, String?>>()

    /** I dati di cui non si puo' dire quale valore debba valere (eliminati prima del collegamento, registro svuotato). */
    val tainted = HashSet<Key>()

    /** I valori scritti senza account e senza data. */
    val claims = HashMap<Pair<Phone, Key>, String>()

    /** Tutti quelli scritti fin qui: senza altre modifiche deve valerne uno, non un miscuglio. */
    val written = HashMap<Key, HashSet<String>>()
    val datedWrites = HashSet<Key>()

    /** Dati tolti con l'account collegato: una modifica fatta senza aver visto l'eliminazione non li riporta. */
    val removed = HashSet<Key>()
    var busy = false

    fun say(text: String) { log += "[${(now - Start) / 1000}s] $text" }

    inner class Phone(val node: String) {
      val storage = FakeDeviceStorage(Student)
      val network = FakeSyncRelay(relay)
      val account = MutableStateFlow<AccountState>(AccountState.SignedOut)
      var student = Student
      var skew = 0L

      /** Vero se questo motore ha gia' parlato col relay: da li' in poi l'ora e' giusta. */
      var contacted = false

      /** La chiave dell'account non si ha sempre: telefono bloccato, cifratura non ancora attiva. */
      var locked = false
      val unsent = HashSet<Key>()
      val unsentDeletes = HashSet<Key>()
      private var disk = InMemorySyncStore()
      lateinit var store: KillableStore
      lateinit var sync: UserLocalSyncController

      init {
        start()
      }

      val signedIn get() = account.value is AccountState.SignedIn

      /** Vero se cio' che si scrive adesso arriva anche nel registro, con la sua data. */
      val recording get() = signedIn && (!locked || store.transaction { meta("", "record_id_hmac_key_v1") } != null)

      fun start() {
        if (::store.isInitialized) store.transactionsLeft = 0
        contacted = false
        sync = harness.newController(
          device = storage,
          relay = network,
          node = node,
          accountFlow = account,
          clock = { now + skew },
          keyResult = { if (locked) AppKeyResult.Locked else AppKeyResult.Ok(1, mapOf(1 to ByteArray(32) { (it + 17).toByte() })) },
          storeFactoryOverride = { rotate ->
            if (rotate) disk = InMemorySyncStore()
            KillableStore(disk).also { store = it }
          },
        )
      }

      fun read(key: Key): String? = when (key.kind) {
        Kind.GOAL -> storage.subjectGoals["${key.student}::${key.name}::Q1"]?.targetAverage?.toString()
        Kind.CATEGORY -> storage.categoryOverrides["${key.student}|$Year|${key.name}"]?.category
        Kind.DONE -> storage.homeworkCompletions["${key.student}|$Year|${key.name}"]?.done?.toString()
        Kind.EVENT -> storage.customEvents[key.name]?.let { json.decodeFromString<CustomEvent>(it.payload) }?.let { "${it.title}/${it.description}/${it.time ?: "-"}" }
        Kind.SLOT -> storage.templates[Year]?.manualOverrides?.get(key.name)?.room
        Kind.COLOR -> storage.currentSettings.subjectColors[key.name]?.toString()
        Kind.NOTIF -> NotificationPreferenceSyncField.valueOf(key.name)
          .valueIn(storage.currentSettings.notificationPreferences, storage.currentSettings.periodicSyncEnabled).toString()
      }

      suspend fun write(key: Key, value: String) {
        val at = now + skew
        when (key.kind) {
          Kind.GOAL -> {
            val id = "${key.student}::${key.name}::Q1"
            storage.subjectGoals[id] = SubjectGoalEntity(id, key.student, key.name, "Q1", value.toDouble(), at)
            sync.onSubjectGoalSaved(key.student, key.name, "Q1", value.toDouble())
          }
          Kind.CATEGORY -> {
            storage.categoryOverrides["${key.student}|$Year|${key.name}"] =
              AgendaCategoryOverrideEntity(key.student, Year, key.name, value, at)
            sync.onAgendaCategoryOverrideSaved(key.student, Year, key.name, AgendaCategory.valueOf(value))
          }
          Kind.DONE -> {
            storage.homeworkCompletions["${key.student}|$Year|${key.name}"] =
              HomeworkCompletionEntity(key.student, Year, key.name, value.toBoolean(), at)
            sync.onHomeworkCompletionSaved(key.student, Year, key.name, value.toBoolean())
          }
          Kind.EVENT -> {
            val (title, description, time) = value.split("/")
            val event = CustomEvent(key.name, title, description, "STORIA", "2026-12-10", time.takeIf { it != "-" }, AgendaCategory.EVENT, "2026-11-01T10:00")
            storage.customEvents[key.name] = CustomEventEntity(key.name, json.encodeToString(event), event.date, event.time, event.createdAt)
            sync.onCustomEventSaved(key.student, event)
          }
          Kind.SLOT -> {
            val slot = TemplateSlot(1, "09:00", "10:00", 60, "FISICA", room = value, sampleCount = 3, confirmed = true)
            val before = storage.templates[Year]?.manualOverrides.orEmpty()
            storage.templates[Year] = TimetableTemplate(manualOverrides = before + (key.name to slot))
            sync.onTimetableOverrideSaved(key.student, Year, key.name, slot)
          }
          Kind.COLOR -> {
            storage.currentSettings = storage.currentSettings.copy(
              subjectColors = storage.currentSettings.subjectColors + (key.name to value.toInt()),
            )
            sync.onSubjectColorChanged(key.student, key.name, value.toInt())
          }
          Kind.NOTIF -> {
            val field = NotificationPreferenceSyncField.valueOf(key.name)
            storage.currentSettings = storage.currentSettings.copy(
              notificationPreferences = field.applyTo(storage.currentSettings.notificationPreferences, value.toBoolean()),
            )
            sync.onNotificationPreferencesChanged(
              key.student, storage.currentSettings.notificationPreferences, storage.currentSettings.periodicSyncEnabled, setOf(field),
            )
          }
        }
      }

      suspend fun delete(key: Key) {
        when (key.kind) {
          Kind.GOAL -> {
            storage.subjectGoals.remove("${key.student}::${key.name}::Q1")
            sync.onSubjectGoalDeleted(key.student, key.name, "Q1")
          }
          Kind.DONE -> {
            storage.homeworkCompletions.remove("${key.student}|$Year|${key.name}")
            sync.onHomeworkCompletionDeleted(key.student, Year, key.name)
          }
          Kind.EVENT -> {
            storage.customEvents.remove(key.name)
            sync.onCustomEventDeleted(key.student, key.name)
          }
          Kind.SLOT -> {
            val before = storage.templates[Year]?.manualOverrides.orEmpty()
            storage.templates[Year] = TimetableTemplate(manualOverrides = before - key.name)
            sync.onTimetableOverrideDeleted(key.student, Year, key.name)
          }
          Kind.COLOR -> {
            storage.currentSettings = storage.currentSettings.copy(subjectColors = storage.currentSettings.subjectColors - key.name)
            sync.onSubjectColorChanged(key.student, key.name, null)
          }
          else -> error("non si cancella")
        }
      }

      suspend fun conflicts(): List<UserSyncConflictItem> = sync.uiState.first().conflicts

      fun allLinked(): Boolean = UserLocalSyncSpaces.All.all { store.transaction { isLinked(it, student) } }
    }

    fun newValue(kind: Kind, before: String?, recording: Boolean): String {
      val n = serial++
      return when (kind) {
        Kind.GOAL -> n.toDouble().toString()
        Kind.CATEGORY -> AgendaCategory.entries[random.nextInt(AgendaCategory.entries.size)].name
        Kind.DONE, Kind.NOTIF -> random.nextBoolean().toString()
        Kind.EVENT -> {
          val time = if (random.nextInt(3) == 0 && before?.endsWith("/-") != true) "-" else "%02d:%02d".format(n / 60, n % 60)
          if (before != null && !recording && random.nextInt(3) == 0) before.substringBeforeLast('/') + "/" + time else "t$n/d${1000 + n}/$time"
        }
        Kind.SLOT -> "r$n"
        Kind.COLOR -> n.toString()
      }
    }

    fun keyFor(phone: Phone): Key {
      val kind = options.kinds[random.nextInt(options.kinds.size)]
      val second = random.nextInt(4) == 0
      val name = when (kind) {
        Kind.GOAL, Kind.COLOR -> if (second) "LATINO" else "STORIA"
        Kind.CATEGORY -> "ag-1"
        Kind.DONE -> if (second) "hw-2" else "hw-1"
        Kind.EVENT -> if (second) "ev-2" else "ev-1"
        Kind.SLOT -> if (second) "2:09:00" else "1:09:00"
        Kind.NOTIF -> if (second) "GRADES" else "NOTES"
      }
      return Key(phone.student, kind, name)
    }

    suspend fun write(phone: Phone) {
      if (options.skewed && phone.signedIn && !phone.contacted) return
      val recording = phone.recording
      now += 1_000
      val key = keyFor(phone)
      if (random.nextInt(5) == 0 && key.kind != Kind.CATEGORY && key.kind != Kind.NOTIF) {
        if (phone.read(key) == null) return
        say("${phone.node} toglie $key")
        phone.delete(key)
        claims.remove(phone to key)
        if (recording) {
          truth[key] = now to null
          datedWrites += key
          removed += key
          phone.unsent += key
          phone.unsentDeletes += key
        } else {
          tainted += key
        }
        return
      }
      val value = newValue(key.kind, phone.read(key), phone.recording)
      if (value == phone.read(key)) return
      say("${phone.node} scrive $key = $value ${if (recording) "" else "(senza account)"}")
      phone.write(key, value)
      if (recording) {
        truth[key] = now to value
        datedWrites += key
        phone.unsent += key
        phone.unsentDeletes -= key
        claims.remove(phone to key)
      } else if (key.kind.dated) {
        truth[key] = now to value
      } else {
        claims[phone to key] = value
        written.getOrPut(key) { HashSet() } += value
      }
    }

    suspend fun sync(phone: Phone, clean: Boolean = false): Boolean {
      if (!clean) when (random.nextInt(4)) {
        0 -> phone.network.dropRequests = random.nextInt(3)
        1 -> phone.network.dropResponses = random.nextInt(3)
      }
      if (options.overlap && !clean && !busy) {
        phone.network.beforeCall = {
          if (!busy && random.nextInt(8) == 0) {
            busy = true
            val other = phones.filter { it !== phone }.random(random)
            say("  nel mezzo della sincronizzazione di ${phone.node}:")
            if (random.nextBoolean()) sync(other, clean = true) else write(other)
            busy = false
          }
        }
      }
      val kill = !clean && random.nextInt(3) == 0
      if (kill) phone.store.transactionsLeft = random.nextInt(120)
      val button = random.nextBoolean()
      val report = runCatching { if (button) phone.sync.syncNow() else phone.sync.fluidSync.syncAll() }.getOrNull()
      val died = phone.store.transactionsLeft <= 0
      phone.network.beforeCall = null
      phone.network.dropRequests = 0
      phone.network.dropResponses = 0
      val ok = report != null && report.failure == null && !died
      say("${phone.node} sincronizza ${if (button) "col tasto" else "da solo"}: ${if (died) "ucciso" else report?.failure ?: "ok"}")
      if (died) phone.start() else phone.store.transactionsLeft = Int.MAX_VALUE
      if (ok && phone.signedIn) {
        phone.contacted = true
        phone.unsent.clear()
        phone.unsentDeletes.clear()
      }
      return ok
    }

    /** Il registro del telefono si svuota: cio' che non era partito perde la data, e le cancellazioni si dimenticano. */
    fun forgetJournal(phone: Phone) {
      tainted += phone.unsentDeletes
      tainted += phone.unsent.filterNot { it.kind.dated }
      // Una domanda ancora aperta se ne va col registro.
      claims.keys.removeAll { it.first === phone && phone.read(it.second) != claims[it] }
      phone.unsent.clear()
      phone.unsentDeletes.clear()
    }

    suspend fun signOut(phone: Phone) {
      say("${phone.node} esce dall'Account Pampa")
      forgetJournal(phone)
      phone.account.value = AccountState.SignedOut
      phone.sync.wipeLocalSyncJournal()
      phone.contacted = false
    }

    fun signIn(phone: Phone) {
      say("${phone.node} entra nell'Account Pampa")
      phone.account.value = SignedIn
    }

    suspend fun changeStudent(phone: Phone, to: String) {
      say("${phone.node} passa a $to")
      forgetJournal(phone)
      claims.keys.removeAll { it.first === phone }
      // Room perde eventi, orario e compiti senza che siano stati cancellati. I colori si tolgono qui: sono del telefono, e
      // passerebbero all'altro studente (noto, fuori da questa prova).
      phone.storage.sessionStore.clear()
      phone.storage.customEvents.clear()
      phone.storage.templates.clear()
      phone.storage.homeworkCompletions.clear()
      phone.storage.currentSettings = phone.storage.currentSettings.copy(subjectColors = emptyMap())
      phone.sync.onClassevivaAccountCleared()
      phone.student = to
      phone.storage.sessionStore.writeSession(UserSession("tok", to, "student-$to", StudentProfile(id = to)))
    }

    fun recordId(key: Key): String = when (key.kind) {
      Kind.GOAL -> syncRecordId(IdKey, "sg", key.student, key.name, "Q1")
      Kind.CATEGORY -> syncRecordId(IdKey, "ac", key.student, Year, key.name)
      Kind.DONE -> syncRecordId(IdKey, "hc", key.student, Year, key.name)
      Kind.EVENT -> syncRecordId(IdKey, "ce", key.student, key.name)
      Kind.SLOT -> syncRecordId(IdKey, "to", key.student, Year, key.name)
      Kind.COLOR -> syncRecordId(IdKey, "sc", key.student, key.name)
      Kind.NOTIF -> syncRecordId(IdKey, "np", key.student)
    }

    /** Risponde a una domanda aperta. */
    suspend fun choose(phone: Phone) {
      if (options.skewed && !phone.contacted) return
      val conflict = phone.conflicts().filter { it.field == LocalVersionField }.randomOrNull(random) ?: return
      val local = random.nextBoolean()
      val known = (truth.keys + claims.keys.map { it.second }).filter { it.kind.space == conflict.spaceId && recordId(it) == conflict.recordId }
      val before = known.associateWith { phone.read(it) }
      val keep = conflict.versions.single { it.current != local }.revision
      phone.sync.resolveConflict(conflict, listOf(keep), conflict.versions.map { it.revision })
      say("${phone.node} sceglie ${if (local) "la sua versione" else "quella dell'account"} di ${conflict.title}")
      for (key in known) {
        claims.remove(phone to key)
        if (phone.read(key) != before[key]) {
          truth[key] = now to phone.read(key)
          datedWrites += key
          phone.unsent += key
          phone.unsentDeletes -= key
        }
      }
    }

    suspend fun run() {
      if (options.skewed) for (phone in phones) if (random.nextBoolean()) {
        phone.skew = (random.nextInt(13) - 6) * Hour
        say("${phone.node} ha l'orologio spostato di ${phone.skew / Hour} ore")
      }
      if (options.together) {
        // Tutti hanno gia' i loro dati, senza data, e si collegano negli stessi momenti.
        for (phone in phones) {
          repeat(4) { now += 1_000; write(phone) }
          signIn(phone)
        }
        now += 60_000
        repeat(4) { sync(phones.random(random)) }
      } else repeat(12 + random.nextInt(18)) {
        now += 1_000L * (1 + random.nextInt(100))
        val phone = phones.random(random)
        when (random.nextInt(20)) {
          in 0..7 -> write(phone)
          in 8..13 -> if (phone.signedIn) sync(phone) else signIn(phone)
          14 -> { say("${phone.node} riparte"); phone.start() }
          15 -> phone.network.online = !phone.network.online
          16 -> if (phone.signedIn && random.nextBoolean()) signOut(phone)
          17 -> if (options.students) changeStudent(phone, if (phone.student == Student) OtherStudent else Student)
          18 -> if (phone.signedIn) choose(phone)
          19 -> if (options.keys) { phone.locked = !phone.locked; say("${phone.node}: chiave ${if (phone.locked) "no" else "si'"}") }
          else -> Unit
        }
      }
      // Tutto torna a posto: rete, account, qualche giro ciascuno.
      say("--- calma")
      for (phone in phones) {
        phone.network.online = true
        phone.locked = false
        if (!phone.signedIn) signIn(phone)
      }
      repeat(3) {
        for (phone in phones) {
          now += 60_000
          if (!sync(phone, clean = true)) problem("${phone.node} non riesce a sincronizzare: ${phone.sync.fluidSync.overview.value}")
        }
      }
      check()
    }

    fun problem(text: String): Nothing = throw AssertionError("$options\n$text\n" + log.joinToString("\n"))

    suspend fun check() {
      for (phone in phones) {
        if (!phone.allLinked()) problem("${phone.node}: primo collegamento mai concluso")
        if (phone.sync.fluidSync.overview.value.pending != 0) problem("${phone.node}: resta da mandare qualcosa")
        val conflicts = phone.conflicts()
        for (conflict in conflicts) {
          if (conflict.versions.map { it.text }.toSet().size < conflict.versions.size) problem("${phone.node}: domanda fra due versioni uguali $conflict")
        }
        for (goal in phone.storage.subjectGoals.values) if (!goal.id.startsWith(goal.studentId)) problem("obiettivo mescolato")
      }
      val keys = (truth.keys + claims.keys.map { it.second } + tainted)
      for (key in keys) {
        val same = phones.filter { it.student == key.student }
        if (same.isEmpty()) continue
        val values = same.map { it.read(key) }
        if (values.toSet().size > 1) problem("$key non converge: ${same.map { it.node }.zip(values)}")
        val final = values.first()
        val asked = same.flatMap { phone -> phone.conflicts().filter { it.spaceId == key.kind.space } }.flatMap { c -> c.versions.map { it.text } }
        if (key !in tainted && key.kind.dated && !options.students) {
          val newest = truth[key] ?: continue
          val ok = final == newest.second || (final == null && key in removed) || (options.skewed && asked.isNotEmpty())
          if (!ok) problem("$key: vale $final, la modifica piu' nuova e' $newest (domande: $asked)")
        }
        if (key.kind == Kind.EVENT && key !in tainted && key !in datedWrites && final != null && final !in written[key].orEmpty()) {
          problem("$key: «$final» non l'ha scritto nessuno (${written[key]})")
        }
        if (!key.kind.dated && key !in tainted && !options.students) {
          val mine = claims.filterKeys { it.second == key }
          if (mine.isEmpty()) {
            val newest = truth[key] ?: continue
            if (final != newest.second && !(final == null && key in removed) && !options.skewed) problem("$key: vale $final, la modifica piu' nuova e' $newest")
          } else if (key !in datedWrites && key.kind != Kind.NOTIF) {
            for ((owner, value) in mine) {
              val kept = final == value || offered(owner.first, key).any { text -> value.split("/").all { it == "-" || it in text } }
              if (!kept) problem("$key: «$value» di ${owner.first.node} si e' perso senza domande (vale $final, domande $asked)")
            }
          }
        }
      }
      // Nel registro di uno studente non c'e' niente dell'altro.
      if (options.students) for (phone in phones) {
        for (key in keys) if (key.student != phone.student && key.kind in setOf(Kind.EVENT, Kind.SLOT, Kind.DONE)) {
          val value = phone.read(Key(phone.student, key.kind, key.name)) ?: continue
          val other = truth[key]?.second
          if (value == other && key.kind != Kind.DONE) problem("$key e' arrivato a ${phone.student}")
        }
      }
    }

    /** Le versioni ancora proposte da [phone] per i dati come [key]. */
    suspend fun offered(phone: Phone, key: Key): List<String> =
      phone.conflicts().filter { it.spaceId == key.kind.space }.flatMap { c ->
        c.versions.map { v -> if (key.kind == Kind.COLOR) (v.text.removePrefix("#").toIntOrNull(16) ?: v.text).toString() else v.text }
      }
  }

  private fun tell(options: (Int) -> Options) = runTest(timeout = 10.minutes) {
    val broken = LinkedHashMap<String, Pair<Int, String>>()
    var failures = 0
    val seeds = ArrayList<Int>()
    for (seed in Stories) {
      val story = Story(options(seed))
      try {
        // Tempo finto: scade solo se nessuno ha piu' niente da fare.
        withTimeoutOrNull(100_000) { story.run() } ?: story.problem("fermo per sempre")
      } catch (error: AssertionError) {
        failures++
        seeds += seed
        val kind = error.message!!.lines()[1].replace(Regex("[0-9]+"), "#").take(60)
        val old = broken[kind]
        if (old == null || error.message!!.length < old.second.length) broken[kind] = seed to error.message!!
      }
      clearAllMocks() // I telefoni finti tengono in memoria ogni chiamata.
    }
    if (failures > 0) fail("$failures storie su ${Stories.count()}: $seeds\n" + broken.values.joinToString("\n==========\n") { it.second })
  }

  @Test
  fun twoPhones() = tell { Options(it, 2, skewed = false, overlap = false, students = false) }

  @Test
  fun threePhones() = tell { Options(it, 3, skewed = false, overlap = false, students = false) }

  @Test
  fun overlapping() = tell { Options(it, 2 + it % 2, skewed = false, overlap = true, students = false) }

  @Test
  fun together() = tell {
    Options(it, 2 + it % 2, skewed = false, overlap = true, students = false, together = true, kinds = if (it % 2 == 0) Kind.entries else listOf(Kind.EVENT, Kind.COLOR, Kind.NOTIF))
  }

  @Test
  fun wrongClocks() = tell { Options(it, 2 + it % 2, skewed = true, overlap = it % 3 == 0, students = false) }

  @Test
  fun missingKeys() = tell { Options(it, 2, skewed = false, overlap = false, students = false, keys = true) }

  @Test
  fun changingStudents() = tell { Options(it, 2 + it % 2, skewed = false, overlap = it % 2 == 0, students = true) }

  private companion object {
    /** I semi: pochi, perche' duri qualche secondo, e fra questi alcuni che hanno gia' trovato un difetto. */
    val Stories = 63..76
    const val Start = 1_766_000_000_000L
    const val Hour = 3_600_000L
    const val Student = "S12345"
    const val OtherStudent = "S99999"
    const val Year = "2025-2026"
    val IdKey = deriveRecordIdKey(AppKeyResult.Ok(current = 1, keys = mapOf(1 to ByteArray(32) { (it + 17).toByte() })))
    val SignedIn = AccountState.SignedIn(AccountProfile(id = "acct_demo_001", displayName = "Studente Demo", initials = "SD", recovery = true))
  }
}
