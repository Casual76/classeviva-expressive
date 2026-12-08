package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityStatus
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// ─────────────────────────────────────────────────────────────────────────────
// SCHERMATE SECONDARIE — la logica che condividono.
//
// Le schermate stanno ognuna nel suo file (Wave 4-B):
//  - Didattica        → MaterialsScreens.kt
//  - Compiti          → HomeworkScreens.kt + HomeworkLogic.kt
//  - Documenti/Libri  → DocumentsScreens.kt + SchoolbookLogic.kt
//  - Colloqui         → MeetingsScreens.kt + MeetingsLogic.kt
//  - Media studente   → StudentScoreScreen.kt
//  - Scheda materia   → SubjectHubScreen.kt + SubjectHubLogic.kt
//  - Andamento        → AnalyticsScreen.kt + AnalyticsLogic.kt
// Qui resta quello che piu' schermate usano: toni, scadenze, ricerca.
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Il tono di un materiale dice cosa succede toccandolo, non "e' un materiale".
 *
 * Era `Info` fisso su ogni riga: un colore che non distingue niente e' decorazione, e in una lista
 * raggruppata e' rumore che compete con i toni che invece qualcosa la dicono.
 */
internal fun MaterialItem.materialTone(): FluidTone = when {
  capabilityState.status == CapabilityStatus.UNAVAILABLE -> FluidTone.Warning
  isLinkMaterial() -> FluidTone.Info
  else -> FluidTone.Neutral
}

internal fun MaterialItem.materialBadgeLabel(): String = when {
  capabilityState.status == CapabilityStatus.UNAVAILABLE -> "NON DISPONIBILE"
  isLinkMaterial() -> "LINK"
  else -> "FILE"
}

internal fun MaterialItem.isLinkMaterial(): Boolean = objectType.equals("link", ignoreCase = true)

/** Quanto manca alla consegna di un compito. */
internal enum class HomeworkDue { Overdue, Today, Tomorrow, Soon, Later, Unknown }

internal fun homeworkDue(dueDate: String?, today: LocalDate): HomeworkDue {
  val due = dueDate?.takeIf(String::isNotBlank)
    ?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
    ?: return HomeworkDue.Unknown
  val days = ChronoUnit.DAYS.between(today, due)
  return when {
    days < 0L -> HomeworkDue.Overdue
    days == 0L -> HomeworkDue.Today
    days == 1L -> HomeworkDue.Tomorrow
    days <= 7L -> HomeworkDue.Soon
    else -> HomeworkDue.Later
  }
}

/**
 * Un compito scaduto non e' piu' un'urgenza, e' storia: il giallo va a quello che si puo' ancora
 * fare in tempo. Prima erano tutti `Warning`, cioe' nessuno lo era davvero.
 */
internal fun HomeworkDue.tone(): FluidTone = when (this) {
  HomeworkDue.Today, HomeworkDue.Tomorrow -> FluidTone.Warning
  HomeworkDue.Soon -> FluidTone.Info
  HomeworkDue.Overdue, HomeworkDue.Later, HomeworkDue.Unknown -> FluidTone.Neutral
}

internal fun HomeworkDue.badgeLabel(dueDate: String?, today: LocalDate): String = when (this) {
  HomeworkDue.Overdue -> "SCADUTO"
  HomeworkDue.Today -> "OGGI"
  HomeworkDue.Tomorrow -> "DOMANI"
  HomeworkDue.Soon -> {
    val due = dueDate?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
    val days = due?.let { ChronoUnit.DAYS.between(today, it) }
    if (days != null) "FRA $days GG" else "COMPITO"
  }
  HomeworkDue.Later, HomeworkDue.Unknown -> "COMPITO"
}

/**
 * Una pagella e' un esito, un documento e' un documento: e' l'unica distinzione che c'e'.
 *
 * Niente ramo sulla capability, a differenza dei materiali: `DocumentItem.capabilityState` ha come
 * default `UNAVAILABLE` e il parser non lo valorizza mai, quindi guardarlo qui marcherebbe come
 * "non disponibile" ogni singolo documento. Per i materiali invece lo stato e' un parametro
 * obbligatorio del modello, quindi li' vuol dire davvero qualcosa.
 */
internal fun DocumentItem.documentTone(): FluidTone =
  if (kind == DocumentKind.SCHOOL_REPORT) FluidTone.Success else FluidTone.Neutral

internal fun DocumentItem.documentBadgeLabel(): String =
  if (kind == DocumentKind.SCHOOL_REPORT) "PAGELLA" else "DOCUMENTO"

internal fun matchesSearch(query: String, vararg fields: String?): Boolean =
  query.isBlank() || fields.any { it?.contains(query.trim(), ignoreCase = true) == true }

internal fun MaterialItem.matchesSearch(query: String): Boolean =
  matchesSearch(query, title, teacherName, folderName)
