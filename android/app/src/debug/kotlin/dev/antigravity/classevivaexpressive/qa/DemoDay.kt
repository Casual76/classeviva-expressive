package dev.antigravity.classevivaexpressive.qa

import dev.antigravity.classevivaexpressive.core.database.database.AbsenceEntity
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationEntity
import dev.antigravity.classevivaexpressive.core.database.database.GradeEntity
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Una giornata di scuola inventata, per le schermate e il trailer: nomi, voti e docenti non sono di nessuno.
 *
 * Tutto si conta da [today], cosi' la Home ha lezioni oggi, compiti nei prossimi giorni e voti recenti in qualunque data.
 */
class DemoDay(private val today: LocalDate, val schoolYearId: String) {
  private val json = Json { encodeDefaults = true }

  val profile = StudentProfile(id = StudentId, name = "Alex", surname = "Esempio", schoolClass = "4", section = "B")

  private fun schoolDay(offset: Int): LocalDate {
    var day = today
    repeat(kotlin.math.abs(offset)) {
      do day = day.plusDays(if (offset < 0) -1 else 1) while (day.dayOfWeek == DayOfWeek.SUNDAY)
    }
    return day
  }

  /** Oggi e le due settimane prima: bastano all'orario tipo per proporre anche i giorni che vengono. */
  val lessons: List<Lesson> = (-12..0).flatMap { offset ->
    val day = schoolDay(offset)
    Timetable[(day.toEpochDay() % Timetable.size).toInt()].mapIndexed { hour, subject ->
      val start = LocalTime.of(8, 0).plusHours(hour.toLong())
      Lesson(
        id = "demo-l-$day-$hour",
        subject = subject,
        date = day.toString(),
        time = start.toString(),
        durationMinutes = 60,
        topic = Topics.getValue(subject),
        teacher = Teachers.getValue(subject),
        room = "Aula ${10 + hour}",
        endTime = start.plusHours(1).toString(),
        isSigned = true,
      )
    }
  }

  val homeworks: List<Homework> = listOf(
    Triple(1, "MATEMATICA", "Pagina 214, esercizi 12, 15 e 18 sulle derivate"),
    Triple(2, "INGLESE", "Leggere il capitolo 6 e preparare cinque domande"),
    Triple(4, "STORIA", "Riassunto sui moti del 1848"),
  ).mapIndexed { index, (offset, subject, text) ->
    Homework(
      id = "demo-h-$index",
      subject = subject,
      description = text,
      dueDate = schoolDay(offset).toString(),
      teacher = Teachers.getValue(subject),
      assignedDate = schoolDay(-1).toString(),
      source = HomeworkSource.AGENDA,
    )
  }

  val agenda: List<AgendaItem> = listOf(
    AgendaItem(
      id = "demo-a-0", title = "Verifica di fisica", subtitle = "FISICA", date = schoolDay(3).toString(), time = "10:00",
      detail = "Moto dei proiettili e lavoro", subject = "FISICA", teacher = Teachers.getValue("FISICA"), category = AgendaCategory.ASSESSMENT,
    ),
    AgendaItem(
      id = "demo-a-1", title = "Uscita al museo della scienza", subtitle = "Tutta la classe", date = schoolDay(6).toString(), time = "09:00",
      detail = "Ritrovo all'ingresso della scuola", subject = null, teacher = null, category = AgendaCategory.EVENT,
    ),
  )

  val grades: List<GradeEntity> = Grades.mapIndexed { index, (subject, value, what) ->
    GradeEntity(
      id = "demo-g-$index",
      studentId = StudentId,
      schoolYearId = schoolYearId,
      subject = subject,
      valueLabel = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString().replace('.', ','),
      numericValue = value,
      description = what,
      date = schoolDay(-(index * 2 + 1)).toString(),
      type = if (index % 3 == 0) "Orale" else "Scritto",
      weight = 1.0,
      notes = null,
      period = "Primo periodo",
      periodCode = "Q1",
      teacher = Teachers.getValue(subject),
      color = null,
    )
  }

  val communications: List<CommunicationEntity> = listOf(
    "Orario dei laboratori pomeridiani" to false,
    "Assemblea di istituto: programma della giornata" to true,
    "Tornei sportivi di primavera" to true,
  ).mapIndexed { index, (title, read) ->
    CommunicationEntity(
      id = "demo-c-$index", studentId = StudentId, schoolYearId = schoolYearId, pubId = "9000$index", evtCode = "CF", title = title,
      contentPreview = "", sender = "Segreteria", date = schoolDay(-index - 1).toString(), read = read, attachments = "[]", category = "Circolare",
      needsAck = false, needsReply = false, needsJoin = false, needsFile = false, actions = "[]", noticeboardAttachments = "[]",
      capabilityState = json.encodeToString(CapabilityState()),
    )
  }

  val absences: List<AbsenceEntity> = listOf(schoolDay(-9), schoolDay(-20)).mapIndexed { index, day ->
    AbsenceEntity(
      id = "demo-x-$index", studentId = StudentId, schoolYearId = schoolYearId, date = day.toString(), type = "ABSENCE", hours = 5,
      justified = true, canJustify = false, justificationDate = null, justificationReason = "Motivi di salute", justifyUrl = null, detailUrl = null,
    )
  }

  /** Le sezioni che l'app tiene come testo: chiave e contenuto. */
  fun snapshots(syncedAtMillis: Long): Map<String, String> = mapOf(
    "$StudentId::profile" to json.encodeToString(profile),
    "$StudentId::$schoolYearId::lessons" to json.encodeToString(lessons),
    "$StudentId::$schoolYearId::homeworks" to json.encodeToString(homeworks),
    "$StudentId::sync_status:last_successful" to syncedAtMillis.toString(),
  )

  companion object {
    const val StudentId = "990001"

    private val Teachers = mapOf(
      "MATEMATICA" to "LAGOVERDE BIANCA", "FISICA" to "LAGOVERDE BIANCA", "ITALIANO" to "MONTECHIARO TEO", "STORIA" to "MONTECHIARO TEO",
      "INGLESE" to "VENTOLIN SARA", "SCIENZE NATURALI" to "ROCCALTA IVO", "STORIA DELL'ARTE" to "PENNELLINI ADA",
    )
    private val Topics = mapOf(
      "MATEMATICA" to "Derivate delle funzioni composte", "FISICA" to "Lavoro ed energia cinetica", "ITALIANO" to "Leopardi, L'infinito",
      "STORIA" to "I moti del 1848", "INGLESE" to "Romantic poets", "SCIENZE NATURALI" to "Il ciclo dell'acqua",
      "STORIA DELL'ARTE" to "Il Neoclassicismo",
    )
    private val Timetable = listOf(
      listOf("MATEMATICA", "ITALIANO", "FISICA", "INGLESE", "STORIA DELL'ARTE"),
      listOf("ITALIANO", "SCIENZE NATURALI", "MATEMATICA", "STORIA", "INGLESE"),
      listOf("FISICA", "MATEMATICA", "STORIA", "ITALIANO", "SCIENZE NATURALI"),
    )
    private val Grades = listOf(
      Triple("FISICA", 8.0, "Moto dei proiettili"), Triple("ITALIANO", 7.5, "Analisi di una poesia"), Triple("MATEMATICA", 8.5, "Derivate"),
      Triple("INGLESE", 9.0, "Speaking"), Triple("STORIA", 7.0, "Il Congresso di Vienna"), Triple("SCIENZE NATURALI", 6.5, "La tettonica"),
      Triple("FISICA", 7.0, "Energia"), Triple("STORIA DELL'ARTE", 8.0, "Lettura di un'opera"), Triple("MATEMATICA", 7.5, "Limiti"),
      Triple("ITALIANO", 8.0, "Tema argomentativo"), Triple("FISICA", 7.5, "Relazione di laboratorio"), Triple("INGLESE", 8.0, "Reading"),
      Triple("STORIA", 7.5, "Fonti storiche"), Triple("MATEMATICA", 8.0, "Funzioni"),
    )
  }
}
