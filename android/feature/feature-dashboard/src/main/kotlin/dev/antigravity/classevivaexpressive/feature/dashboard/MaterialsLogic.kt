package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem

// ─────────────────────────────────────────────────────────────────────────────
// DIDATTICA — logica pura (Wave 4-B)
// ─────────────────────────────────────────────────────────────────────────────

/** Una cartella del docente, con i suoi file dal piu' recente. */
internal data class MaterialFolderGroup(
  val id: String,
  val name: String,
  val teacherName: String,
  val items: List<MaterialItem>,
  val latestSharedAt: String,
)

/**
 * I materiali divisi per cartella, la cartella aggiornata per ultima in cima. La stessa cartella di
 * due docenti diversi resta due cartelle: "Compiti" di matematica non e' "Compiti" di inglese.
 */
internal fun groupMaterialsByFolder(items: List<MaterialItem>): List<MaterialFolderGroup> =
  items.groupBy { item ->
    val folder = item.folderId.ifBlank { item.folderName.trim().lowercase() }
    "${item.teacherId}|$folder"
  }.map { (id, folderItems) ->
    val sorted = folderItems.sortedByDescending { it.sharedAt }
    MaterialFolderGroup(
      id = id,
      name = sorted.first().folderName.ifBlank { "Senza cartella" },
      teacherName = sorted.first().teacherName,
      items = sorted,
      latestSharedAt = sorted.first().sharedAt,
    )
  }.sortedWith(compareByDescending<MaterialFolderGroup> { it.latestSharedAt }.thenBy { it.name.lowercase() })

internal const val MaterialFilterRecent = "recent"
internal const val MaterialFilterFile = "file"
internal const val MaterialFilterLink = "link"
internal const val MaterialFilterTeacherPrefix = "teacher:"

/** Quanti file mostra «Recenti»: una manciata, quella che si cerca appena caricata. */
internal const val MaterialRecentLimit = 12

/** Una pillola per docente, sempre (anche con due o tre docenti: e' il filtro che si usa di piu'). */
internal fun materialTeacherFilters(items: List<MaterialItem>): List<Pair<String, String>> =
  items.asSequence()
    .filter { it.teacherId.isNotBlank() }
    .distinctBy { it.teacherId }
    .sortedBy { it.teacherName.lowercase() }
    .map { (MaterialFilterTeacherPrefix + it.teacherId) to it.teacherName.ifBlank { "Docente" } }
    .toList()

/**
 * I materiali che restano con le pillole [selected] accese.
 * File e link insieme (o nessuno dei due) non filtrano; i docenti si sommano fra loro.
 */
internal fun filterMaterials(items: List<MaterialItem>, selected: Set<String>, query: String): List<MaterialItem> {
  val wantFile = MaterialFilterFile in selected
  val wantLink = MaterialFilterLink in selected
  val teachers = selected.filter { it.startsWith(MaterialFilterTeacherPrefix) }
    .map { it.removePrefix(MaterialFilterTeacherPrefix) }
    .toSet()
  return items.filter { item ->
    val kindOk = when {
      wantFile == wantLink -> true
      wantLink -> item.isLinkMaterial()
      else -> !item.isLinkMaterial()
    }
    val teacherOk = teachers.isEmpty() || item.teacherId in teachers
    kindOk && teacherOk && item.matchesSearch(query)
  }
}

/** «Recenti»: tutti insieme, senza cartelle, dal piu' nuovo. */
internal fun recentMaterials(items: List<MaterialItem>, limit: Int = MaterialRecentLimit): List<MaterialItem> =
  items.sortedByDescending { it.sharedAt }.take(limit)

/** Il tipo di un materiale per l'icona della piastrella. */
internal fun MaterialItem.guessedMimeType(): String? =
  attachments.firstNotNullOfOrNull { it.mimeType?.takeIf(String::isNotBlank) }
    ?: guessMimeType(attachments.firstOrNull()?.name)
    ?: guessMimeType(title)
    ?: if (isLinkMaterial()) "text/uri-list" else null
