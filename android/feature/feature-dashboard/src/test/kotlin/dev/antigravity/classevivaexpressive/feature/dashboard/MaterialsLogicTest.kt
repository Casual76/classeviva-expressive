package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityStatus
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import org.junit.Assert.assertEquals
import org.junit.Test

class MaterialsLogicTest {

  private val items = listOf(
    material("1", teacher = "t1", teacherName = "Rossi", folderId = "f1", folder = "Esercizi", sharedAt = "2026-03-01"),
    material("2", teacher = "t1", teacherName = "Rossi", folderId = "f1", folder = "Esercizi", sharedAt = "2026-03-05", type = "link"),
    material("3", teacher = "t2", teacherName = "Bianchi", folderId = "f9", folder = "Esercizi", sharedAt = "2026-02-01"),
    material("4", teacher = "t2", teacherName = "Bianchi", folderId = "", folder = "Appunti", sharedAt = "2026-03-09"),
  )

  @Test
  fun groupsByTeacherAndFolderWithTheFreshestFolderFirst() {
    val folders = groupMaterialsByFolder(items)

    // "Esercizi" di Rossi e "Esercizi" di Bianchi restano due cartelle.
    assertEquals(3, folders.size)
    assertEquals(listOf("Appunti", "Esercizi", "Esercizi"), folders.map { it.name })
    assertEquals(listOf("Bianchi", "Rossi", "Bianchi"), folders.map { it.teacherName })
    assertEquals(listOf("2", "1"), folders[1].items.map { it.id })
    assertEquals("2026-03-05", folders[1].latestSharedAt)
  }

  @Test
  fun filtersByKindAndTeachers() {
    assertEquals(4, filterMaterials(items, emptySet(), "").size)
    assertEquals(listOf("2"), filterMaterials(items, setOf(MaterialFilterLink), "").map { it.id })
    assertEquals(listOf("1", "3", "4"), filterMaterials(items, setOf(MaterialFilterFile), "").map { it.id })
    assertEquals(4, filterMaterials(items, setOf(MaterialFilterFile, MaterialFilterLink), "").size)
    assertEquals(listOf("3", "4"), filterMaterials(items, setOf("${MaterialFilterTeacherPrefix}t2"), "").map { it.id })
    assertEquals(listOf("4"), filterMaterials(items, setOf("${MaterialFilterTeacherPrefix}t2"), "appunti").map { it.id })
  }

  @Test
  fun teacherChipsAlwaysExistEvenForFewTeachers() {
    assertEquals(
      listOf("${MaterialFilterTeacherPrefix}t2" to "Bianchi", "${MaterialFilterTeacherPrefix}t1" to "Rossi"),
      materialTeacherFilters(items),
    )
  }

  @Test
  fun recentIsNewestFirstAndCapped() {
    assertEquals(listOf("4", "2", "1"), recentMaterials(items, limit = 3).map { it.id })
  }

  @Test
  fun mimeTypeComesFromAttachmentsOrTitle() {
    assertEquals("application/pdf", material("x", title = "Verifica.pdf").guessedMimeType())
    assertEquals(
      "image/png",
      material("y").copy(attachments = listOf(RemoteAttachment(id = "a", name = "foto.png"))).guessedMimeType(),
    )
    assertEquals("text/uri-list", material("z", type = "link").guessedMimeType())
  }

  private fun material(
    id: String,
    teacher: String = "t",
    teacherName: String = "Docente",
    folderId: String = "f",
    folder: String = "Cartella",
    sharedAt: String = "2026-03-01",
    type: String = "file",
    title: String = "Materiale $id",
  ) = MaterialItem(
    id = id,
    teacherId = teacher,
    teacherName = teacherName,
    folderId = folderId,
    folderName = folder,
    title = title,
    objectId = "o$id",
    objectType = type,
    sharedAt = sharedAt,
    capabilityState = CapabilityState(status = CapabilityStatus.AVAILABLE),
  )
}
