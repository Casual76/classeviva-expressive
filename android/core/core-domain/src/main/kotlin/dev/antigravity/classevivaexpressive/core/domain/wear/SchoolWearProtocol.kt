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
 * - Le 3 chiavi ricche (`orario-oggi`, `compiti-aperti`, `voti-recenti`) portano nel campo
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

  /** Tutte le chiavi pubblicate dal telefono: ritirate in blocco su logout o cambio utente. */
  val All: List<String> = listOf(
    Lesson,
    Average,
    NextUp,
    Noticeboard,
    TodaySchedule,
    OpenTasks,
    RecentGrades,
  )
}

/**
 * Tipi di eventi inviati dal polso al telefono con ricevuta garantita (`FluidWearOutbox` -> `FluidWearInbox`).
 */
object SchoolWearEvents {
  /** Segna un compito come svolto; `payload` = `homeworkId`. Nessun TTL: si accoda anche offline. */
  const val MarkHomeworkDone: String = "homework_done"

  /** Ripristina un compito come da fare; `payload` = `homeworkId`. Nessun TTL. */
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
}

@Serializable
data class WearLessonEntry(
  val startTime: String,
  val endTime: String,
  val subject: String,
  val room: String? = null,
  val teacher: String? = null,
  val live: Boolean = false,
)

@Serializable
data class WearSchedulePayload(
  val dayLabel: String,
  val lessons: List<WearLessonEntry> = emptyList(),
  val currentLessonStartMillis: Long? = null,
  val currentLessonEndMillis: Long? = null,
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
