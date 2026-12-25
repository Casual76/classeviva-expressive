package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreComponent
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudentScoreToolTest {
  private suspend fun ask(score: StudentScoreSnapshot?): String {
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    every { ctx.studentScore.observeCurrentScore() } returns flowOf(score)
    return PunteggioStudenteTool().run(JsonObject(emptyMap()), ctx).text
  }

  @Test fun theAssistantSaysWhoseTheScoreIs() = runTest {
    val score = StudentScoreSnapshot(74.0, "Molto buono", 0L, listOf(StudentScoreComponent("Media", 48.0, 60.0, 0.6)), "")
    val text = ask(score)
    assertTrue(text, text.contains("punteggio (calcolato dall'app, non e' del registro): 74 su 100 · Molto buono"))
    assertTrue(text, text.contains("Media: 48 su 60"))
  }

  @Test fun withoutGradesItSaysWhyThereIsNoScore() = runTest {
    assertEquals("nessun punteggio: l'app lo calcola solo quando ci sono voti che fanno media", ask(null))
  }
}
