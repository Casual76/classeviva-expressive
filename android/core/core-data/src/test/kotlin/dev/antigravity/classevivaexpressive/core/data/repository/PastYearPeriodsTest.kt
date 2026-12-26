package dev.antigravity.classevivaexpressive.core.data.repository

import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkClass
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** Fino alla 8.0.0 l'anno passato poteva salvarsi coi periodi di quello in corso: Voti, scheda della materia e Aria leggono da qui. */
class PastYearPeriodsTest {
  private val current = SchoolYearRef(2026, 2027)
  private val past = SchoolYearRef(2025, 2026)
  private val periods = listOf(
    Period("Q1", 1, "Primo quadrimestre", "I", false, "2026-09-14", "2027-01-31"),
    Period("Q3", 2, "Secondo quadrimestre", "II", false, "2027-02-01", "2027-06-08"),
  )

  @Test fun aPastYearSavedWithTheCurrentPeriodsShowsNone() = runBlocking {
    val selected = MutableStateFlow(current)
    val repository = repository(selected)
    assertEquals(periods, repository.observePeriods().first())
    selected.value = past
    assertEquals(emptyList<Period>(), repository.observePeriods().first())
  }

  /** La stessa risposta del registro salvata sotto tutti e due gli anni. */
  private fun repository(selected: MutableStateFlow<SchoolYearRef>): SchoolDataRepository {
    val parts = listOf(
      Json { ignoreUnknownKeys = true },
      testSessionStore(),
      mockk<SchoolYearStore> { every { observeSelectedSchoolYear() } returns selected },
      mockk<SnapshotCacheDao> {
        every { observeByKey(any()) } answers { flowOf(SnapshotCacheEntity(firstArg(), Json.encodeToString(periods), 1L)) }
      },
    )
    val constructor = SchoolDataRepository::class.java.constructors.single { !it.isSynthetic }
    return constructor.newInstance(
      *constructor.parameterTypes.map { type ->
        parts.firstOrNull(type::isInstance) ?: mockkClass(type.kotlin, relaxed = true)
      }.toTypedArray(),
    ) as SchoolDataRepository
  }
}
