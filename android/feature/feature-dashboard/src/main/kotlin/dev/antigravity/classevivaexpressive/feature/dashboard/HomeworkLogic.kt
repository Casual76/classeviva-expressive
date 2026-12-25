package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapabilityMode
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkDetail
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import java.time.LocalDate

// ─────────────────────────────────────────────────────────────────────────────
// COMPITI — logica pura (Wave 4-B, scelta A3)
// ─────────────────────────────────────────────────────────────────────────────

/** Le fasce in cui la lista si divide: prima cio' che scade, poi il resto, gli scaduti a parte. */
internal enum class HomeworkBucket(val title: String) {
  Today("Oggi"),
  Tomorrow("Domani"),
  ThisWeek("Questa settimana"),
  Later("Più avanti"),
  Overdue("Scaduti"),
}

internal fun homeworkBucket(dueDate: String?, today: LocalDate): HomeworkBucket = when (homeworkDue(dueDate, today)) {
  HomeworkDue.Overdue -> HomeworkBucket.Overdue
  HomeworkDue.Today -> HomeworkBucket.Today
  HomeworkDue.Tomorrow -> HomeworkBucket.Tomorrow
  HomeworkDue.Soon -> HomeworkBucket.ThisWeek
  HomeworkDue.Later, HomeworkDue.Unknown -> HomeworkBucket.Later
}

/**
 * La lista divisa per scadenza, fasce vuote escluse e nell'ordine di [HomeworkBucket]. Dentro una
 * fascia dalla consegna piu' vicina; gli scaduti dal piu' recente, perche' il piu' vecchio dell'anno
 * non e' quello che si cerca.
 */
internal fun groupHomeworkByDue(homeworks: List<Homework>, today: LocalDate): List<Pair<HomeworkBucket, List<Homework>>> {
  val grouped = homeworks.groupBy { homeworkBucket(it.dueDate, today) }
  return HomeworkBucket.entries.mapNotNull { bucket ->
    val items = grouped[bucket].orEmpty()
    if (items.isEmpty()) return@mapNotNull null
    val sorted = if (bucket == HomeworkBucket.Overdue) {
      items.sortedByDescending { it.dueDate }
    } else {
      items.sortedWith(compareBy<Homework>({ it.dueDate.ifBlank { "9999" } }, { it.done }))
    }
    bucket to sorted
  }
}

/**
 * I numeri della testata. Contano solo i compiti ancora in tempo: uno scaduto non e' "da fare", e
 * metterlo nel conto faceva sembrare la settimana piu' pesante di quanto fosse.
 */
internal data class HomeworkHeroCounts(
  /** Da svolgere e non ancora scaduti. */
  val active: Int,
  /** Gia' fatti fra quelli ancora in tempo. */
  val done: Int,
  /** Tutti quelli ancora in tempo, fatti o no: il "Y" di "X di Y fatti". */
  val inTime: Int,
  /** Da svolgere per domani. */
  val dueTomorrow: Int,
) {
  val doneFraction: Float get() = if (inTime == 0) 0f else done.toFloat() / inTime
}

internal fun homeworkHeroCounts(homeworks: List<Homework>, today: LocalDate): HomeworkHeroCounts {
  val inTime = homeworks.filter { homeworkDue(it.dueDate, today) != HomeworkDue.Overdue }
  return HomeworkHeroCounts(
    active = inTime.count { !it.done },
    done = inTime.count { it.done },
    inTime = inTime.size,
    dueTomorrow = inTime.count { !it.done && homeworkDue(it.dueDate, today) == HomeworkDue.Tomorrow },
  )
}

/** La famiglia della materia di un compito; per quelli senza materia, quella nominata nel testo. */
internal fun Homework.subjectKey(): String? =
  SubjectKeys.keyOf(subject) ?: SubjectKeys.familyIn(description)

internal const val HomeworkFilterTodo = "todo"
internal const val HomeworkFilterAll = "all"
internal const val HomeworkFilterSubjectPrefix = "subject:"

/** Le pillole dinamiche: una per materia con compiti ancora da fare, in ordine alfabetico. */
internal data class HomeworkSubjectChip(val id: String, val key: String, val label: String, val subject: String)

internal fun homeworkSubjectChips(homeworks: List<Homework>): List<HomeworkSubjectChip> =
  homeworks.asSequence()
    .filter { !it.done }
    .mapNotNull { hw ->
      val key = hw.subjectKey() ?: return@mapNotNull null
      val label = SubjectKeys.familyLabel(key) ?: hw.subject.trim().lowercase().replaceFirstChar { it.uppercase() }
      HomeworkSubjectChip(HomeworkFilterSubjectPrefix + key, key, label, hw.subject)
    }
    .distinctBy { it.key }
    .sortedBy { it.label.lowercase() }
    .toList()

/**
 * Cosa mostra la lista con la pillola [filterId] accesa e la ricerca [query].
 * "Da fare" nasconde i fatti; una materia mostra i suoi compiti ancora da fare.
 */
internal fun filterHomework(homeworks: List<Homework>, filterId: String, query: String): List<Homework> =
  homeworks.filter { hw ->
    val passesFilter = when {
      filterId == HomeworkFilterAll -> true
      filterId.startsWith(HomeworkFilterSubjectPrefix) ->
        !hw.done && hw.subjectKey() == filterId.removePrefix(HomeworkFilterSubjectPrefix)
      else -> !hw.done
    }
    passesFilter && matchesSearch(query, hw.subject, hw.description, hw.teacher, hw.notes)
  }

/** Lo stato "fatto" visto dall'app: quello che l'utente ha appena toccato vince su quello salvato. */
internal fun applyDoneOverrides(homeworks: List<Homework>, overrides: Map<String, Boolean>): List<Homework> =
  if (overrides.isEmpty()) homeworks else homeworks.map { hw -> overrides[hw.id]?.let { hw.copy(done = it) } ?: hw }

/** Le sovrascritture gia' confermate dal registro non servono piu'. */
internal fun pruneDoneOverrides(homeworks: List<Homework>, overrides: Map<String, Boolean>): Map<String, Boolean> {
  if (overrides.isEmpty()) return overrides
  val byId = homeworks.associateBy(Homework::id)
  return overrides.filter { (id, done) -> byId[id]?.done != done }
}

/** Come si consegna un compito, se si consegna. */
internal enum class HomeworkSubmitMode { InApp, Portal, None }

/**
 * Dall'app solo con un indirizzo vero a cui mandare la consegna. Senza, si apre ClasseViva: solo per i compiti della
 * sezione Compiti, gli unici che possono chiedere un file. Un compito scritto in agenda non si consegna.
 */
internal fun HomeworkDetail?.submitMode(): HomeworkSubmitMode {
  if (this == null) return HomeworkSubmitMode.None
  val allowed = capability?.let { it.enabled && it.mode != FeatureCapabilityMode.UNSUPPORTED } == true
  return when {
    allowed && !submitUrl.isNullOrBlank() -> HomeworkSubmitMode.InApp
    portalSubmitUrl() != null || homework.source == HomeworkSource.DEDICATED -> HomeworkSubmitMode.Portal
    else -> HomeworkSubmitMode.None
  }
}

/** Il link del portale di questo compito, se c'è: altrimenti si apre il sito. */
internal fun HomeworkDetail.portalSubmitUrl(): String? =
  capability?.detail?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) }
    ?: homework.attachments.firstOrNull { it.portalOnly && !it.url.isNullOrBlank() }?.url

/** Il limite dell'allegato di consegna: oltre, il gateway lo rifiuterebbe comunque. */
internal const val HomeworkSubmissionMaxBytes: Long = 5L * 1024L * 1024L

internal fun submissionAttachmentTooLarge(sizeBytes: Long?): Boolean =
  sizeBytes != null && sizeBytes > HomeworkSubmissionMaxBytes

/**
 * Un link vero (un sito, un video), non un file da scaricare: si apre nel browser e non nel visore.
 * I file del registro hanno un'estensione o un tipo; un indirizzo del portale e' sempre un file.
 */
internal fun RemoteAttachment.isExternalLink(): Boolean {
  val link = url?.trim() ?: return false
  if (portalOnly) return false
  if (!link.startsWith("http://", true) && !link.startsWith("https://", true)) return false
  if (!mimeType.isNullOrBlank()) return false
  if (name.hasFileExtension() || link.substringBefore('?').hasFileExtension()) return false
  return !link.contains("spaggiari", ignoreCase = true) && !link.contains("classeviva", ignoreCase = true)
}

/** La chiave del trasferimento di un allegato, per lo stato della sua piastrella. */
internal fun RemoteAttachment.transferKey(): String = id.ifBlank { url ?: name }
