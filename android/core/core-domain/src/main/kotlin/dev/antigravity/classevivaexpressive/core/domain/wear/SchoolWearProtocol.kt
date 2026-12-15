package dev.antigravity.classevivaexpressive.core.domain.wear

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Chiavi stabili degli stati pubblicati dal telefono verso l'app Wear OS via `:engine-wear-sync`.
 *
 * - Le 4 chiavi sintetiche (`lezione`, `media`, `prossimo`, `bacheca`) alimentano direttamente
 *   le Tile (`FluidStatusTileService`) e le complicazioni (`FluidStatusComplicationService`),
 *   con `value` corto (<= 5-7 caratteri) e `progress` opzionale in `0..1`.
 * - Le chiavi ricche (orario, compiti, voti, richieste) portano nel campo
 *   `detail` un JSON compatto ([SchoolWearCodec]) per le schermate scorrevoli dell'orologio,
 *   disponibili anche offline col telefono lontano.
 */
object SchoolWearKeys {
  const val Lesson: String = "lezione"
  const val Average: String = "media"
  const val NextUp: String = "prossimo"
  const val Noticeboard: String = "bacheca"
  const val TodaySchedule: String = "orario-oggi"
  const val OpenTasks: String = "compiti-aperti"
  const val RecentGrades: String = "voti-recenti"

  const val Requests = "richieste-bacheca"
  const val Absences = "da-giustificare"
  /** Solo controllo, senza dati scolastici. Resta anche dopo il ritiro. */
  const val Sync = "sincronizzazione"

  /** Tutte le chiavi pubblicate dal telefono: ritirate in blocco su logout o cambio utente. */
  val All: List<String> = listOf(
    Lesson,
    Average,
    NextUp,
    Noticeboard,
    TodaySchedule,
    OpenTasks,
    RecentGrades,
    Requests,
    Absences,
  )
}

/**
 * Tipi di eventi inviati dal polso al telefono con ricevuta garantita (`FluidWearOutbox` -> `FluidWearInbox`).
 */
object SchoolWearEvents {
  /** Segna un compito come svolto; `payload` = [WearHomeworkChange]. Nessun TTL: si accoda anche offline. */
  const val MarkHomeworkDone: String = "homework_done"

  /** Ripristina un compito come da fare; `payload` = [WearHomeworkChange]. Nessun TTL. */
  const val UndoHomeworkDone: String = "homework_undone"

  /** Chiede al telefono di ripubblicare gli stati correnti (TTL breve: 2 minuti). */
  const val RequestSync: String = "request_sync"

  const val RequestSyncTtlMillis: Long = 2 * 60 * 1000L
}

/** Deep-link interni dell'app Wear OS usati in `FluidWearStatus.openUri`. */
object SchoolWearUris {
  const val Home: String = "classeviva-wear://home"
  const val Schedule: String = "classeviva-wear://schedule"
  const val Tasks: String = "classeviva-wear://tasks"
  const val Grades: String = "classeviva-wear://grades"
  const val Noticeboard: String = "classeviva-wear://noticeboard"
}

@Serializable
data class WearLessonEntry(
  val startTime: String,
  val endTime: String,
  val subject: String,
  val room: String? = null,
  val teacher: String? = null,
  val live: Boolean = false,
  val fromTemplate: Boolean = false,
  val uncertain: Boolean = false,
)

@Serializable
data class WearSchedulePayload(
  val dayLabel: String,
  val lessons: List<WearLessonEntry> = emptyList(),
  val currentLessonStartMillis: Long? = null,
  val currentLessonEndMillis: Long? = null,
  val date: String? = null,
  val following: List<WearSchoolDay> = emptyList(),
)

@Serializable
data class WearSchoolDay(
  val date: String,
  val lessons: List<WearLessonEntry>,
)

@Serializable
enum class WearTaskKind {
  HOMEWORK,
  ASSESSMENT,
  EVENT,
}

@Serializable
data class WearTaskEntry(
  val id: String,
  val title: String,
  val subject: String? = null,
  val dueDate: String,
  val kind: WearTaskKind = WearTaskKind.HOMEWORK,
  val done: Boolean = false,
  val canMarkDone: Boolean = false,
)

@Serializable
data class WearTasksPayload(
  val items: List<WearTaskEntry> = emptyList(),
  val scope: WearScope? = null,
  val counts: List<WearDueCounts> = emptyList(),
  val nextAssessment: WearTaskEntry? = null,
)

@Serializable
data class WearDueCounts(
  val date: String,
  val homework: Int = 0,
  val assessments: Int = 0,
  val events: Int = 0,
  val totalHomework: Int = 0,
)

@Serializable
data class WearScope(val studentId: String, val schoolYearId: String)

@Serializable
data class WearHomeworkChange(
  val scope: WearScope,
  val homeworkId: String,
  val revision: Long,
)

@Serializable
data class WearNoticeboardPayload(
  val unread: Int = 0,
  val signatures: Int = 0,
  val joins: Int = 0,
  val pendingTitles: List<String> = emptyList(),
)

/** Le versioni attese distinguono la ricevuta dalla disponibilità dei dati sul polso. */
@Serializable
data class WearSyncPayload(
  val signedOut: Boolean = false,
  val requestId: String? = null,
  val versions: Map<String, Long> = emptyMap(),
  val sinceMillis: Long = 0,
)

@Serializable
data class WearGradeEntry(
  val subject: String,
  val displayValue: String,
  val numericValue: Double? = null,
  val date: String,
  val type: String? = null,
)

@Serializable
data class WearGradesPayload(
  val overallAverage: Double? = null,
  val periodLabel: String? = null,
  val grades: List<WearGradeEntry> = emptyList(),
)

object SchoolWearCodec {
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  fun encodeChange(change: WearHomeworkChange): String = json.encodeToString(change)
  fun decodeChange(raw: String): WearHomeworkChange? =
    runCatching { json.decodeFromString<WearHomeworkChange>(raw) }.getOrNull()?.takeIf {
      it.scope.studentId.isNotBlank() && it.scope.schoolYearId.isNotBlank() && it.homeworkId.isNotBlank() && it.revision > 0
    }

  fun encodeSync(payload: WearSyncPayload): String = json.encodeToString(payload)
  fun decodeSync(raw: String?): WearSyncPayload? =
    raw?.let { runCatching { json.decodeFromString<WearSyncPayload>(it) }.getOrNull() }

  fun encodeNoticeboard(payload: WearNoticeboardPayload): String = json.encodeToString(payload)
  fun decodeNoticeboard(raw: String?): WearNoticeboardPayload? =
    raw?.let { runCatching { json.decodeFromString<WearNoticeboardPayload>(it) }.getOrNull() }

  fun encodeSchedule(payload: WearSchedulePayload): String = json.encodeToString(payload)
  fun decodeSchedule(raw: String?): WearSchedulePayload? =
    raw?.takeIf(String::isNotBlank)?.let { runCatching { json.decodeFromString<WearSchedulePayload>(it) }.getOrNull() }

  fun encodeTasks(payload: WearTasksPayload): String = json.encodeToString(payload)
  fun decodeTasks(raw: String?): WearTasksPayload? =
    raw?.takeIf(String::isNotBlank)?.let { runCatching { json.decodeFromString<WearTasksPayload>(it) }.getOrNull() }

  fun encodeGrades(payload: WearGradesPayload): String = json.encodeToString(payload)
  fun decodeGrades(raw: String?): WearGradesPayload? =
    raw?.takeIf(String::isNotBlank)?.let { runCatching { json.decodeFromString<WearGradesPayload>(it) }.getOrNull() }
}

/**
 * La consegna dell'app orologio (prima installazione e aggiornamenti), lato Classeviva: i nomi che il modulo generico
 * `:wear-delivery` riceve dall'app. Il formato dei messaggi e' del modulo; qui ci sono solo gli indirizzi e le chiavi.
 */
object SchoolWearDelivery {
  /** Il prefisso dei messaggi e del canale dell'APK sul Data Layer (`hello`, `hello-request`, `offer`, `status`, `apk`). */
  const val PathPrefix: String = "/classeviva/watch-delivery"

  /** La capability che l'app orologio dichiara (`res/values/wear.xml`): dice al telefono se l'app e' sull'orologio. */
  const val Capability: String = "classeviva_expressive_wear_app"

  /** Il manifest delle build per l'orologio, accanto a `manifest.json` nel ramo pubblicato. */
  const val ManifestUrl: String = "https://raw.githubusercontent.com/Casual76/classeviva-expressive/main/manifest-wear.json"

  /**
   * Il segno (meta-data booleano nel manifest Android dell'orologio) che distingue l'APK dell'orologio da quello del
   * telefono: hanno lo stesso applicationId e la stessa firma, e senza il segno il telefono potrebbe mandare se stesso.
   */
  const val WatchApkMarker: String = "dev.antigravity.classevivaexpressive.WEAR_APK"

  /** L'attivita' che la prima installazione apre sull'orologio alla fine. */
  const val WatchActivity: String = "dev.antigravity.classevivaexpressive.wear.MainActivity"
}

/**
 * Lo schema dei versionCode: `AAAAMMGGNN`, la data della build e un progressivo. Il telefono usa NN da 01 a 49,
 * l'orologio la stessa data con NN + 50 (51-99): i due APK dello stesso pacchetto non hanno mai lo stesso codice e
 * restano monotoni ciascuno. «Piu' nuovo» e' sempre «versionCode piu' alto».
 */
object SchoolWearVersions {
  private const val WatchOffset: Long = 50L

  /** Vero per un versionCode dell'orologio: dieci cifre, una data vera e NN fra 51 e 99. */
  fun isWatchVersionCode(code: Long): Boolean = isDated(code) && code % 100 in 51L..99L

  /** Vero per un versionCode del telefono: dieci cifre, una data vera e NN fra 01 e 49. */
  fun isPhoneVersionCode(code: Long): Boolean = isDated(code) && code % 100 in 1L..49L

  /** Il versionCode dell'orologio uscito con la build del telefono [phoneCode], o null se [phoneCode] non lo e'. */
  fun watchCodeFor(phoneCode: Long): Long? = if (isPhoneVersionCode(phoneCode)) phoneCode + WatchOffset else null

  /** Il versionCode del telefono uscito con la build dell'orologio [watchCode], o null se [watchCode] non lo e'. */
  fun phoneCodeFor(watchCode: Long): Long? = if (isWatchVersionCode(watchCode)) watchCode - WatchOffset else null

  /** La data `AAAA-MM-GG` della build [code], o null se il codice non segue lo schema. */
  fun buildDate(code: Long): String? {
    if (!isDated(code)) return null
    val day = code / 100
    return "%04d-%02d-%02d".format(day / 10_000, day / 100 % 100, day % 100)
  }

  private fun isDated(code: Long): Boolean {
    if (code !in 1_000_000_000L..9_999_999_999L) return false
    val day = code / 100
    val year = (day / 10_000).toInt()
    val month = (day / 100 % 100).toInt()
    val dayOfMonth = (day % 100).toInt()
    if (year < 2000 || month !in 1..12 || dayOfMonth < 1) return false
    val leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
    val days = when (month) {
      2 -> if (leap) 29 else 28
      4, 6, 9, 11 -> 30
      else -> 31
    }
    return dayOfMonth <= days
  }
}
