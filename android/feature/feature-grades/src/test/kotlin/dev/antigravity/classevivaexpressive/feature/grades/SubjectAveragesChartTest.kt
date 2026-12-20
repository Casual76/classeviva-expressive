package dev.antigravity.classevivaexpressive.feature.grades

import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Le medie per materia con TalkBack: una voce sola, che passa da tutte le materie e apre quella letta. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
class SubjectAveragesChartTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val opened = mutableListOf<String>()

  private fun row(name: String, average: Double) = SubjectRow(name, average, 3, average, null)

  private fun show(vararg subjects: Pair<String, Double>) = compose.setContent {
    ClassevivaExpressiveTheme(AppSettings()) {
      SubjectAveragesChart(subjects.map { (name, average) -> row(name, average) }) { opened += it }
    }
  }

  /** Il nodo che Android consegna a TalkBack: quello che si legge e le azioni, fatte partire dal loro id. */
  private fun <T> node(use: (AccessibilityNodeInfo, (Int) -> Unit) -> T): T {
    compose.waitForIdle()
    val id = compose.onNode(hasClickAction()).fetchSemanticsNode().id
    return compose.runOnIdle {
      val page = compose.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
      val provider = page.getChildAt(0).accessibilityNodeProvider
      use(provider.createAccessibilityNodeInfo(id)!!) { action -> assertTrue(provider.performAction(id, action, null)) }
    }
  }

  private fun heard() = node { info, _ -> info.stateDescription.toString() }
  private fun moves() = node { info, _ -> info.actionList.mapNotNull { it.label?.toString() }.filter { it.startsWith("Materia") } }
  private fun open() = node { _, perform -> perform(AccessibilityNodeInfo.ACTION_CLICK) }
  private fun move(label: String) = node { info, perform -> perform(info.actionList.single { it.label?.toString() == label }.id) }

  @Test
  fun everySubjectIsHeardAndOpened() {
    // Lo stesso nome scritto in due modi, con la stessa media: il registro li tiene separati.
    show("MATEMATICA" to 7.45, "STORIA" to 6.0, "Matematica" to 7.45)
    assertEquals("Medie per materia", node { info, _ -> info.contentDescription.toString() })
    assertEquals("Matematica, media 7,5, 1 di 3", heard())
    assertEquals(listOf("Materia successiva"), moves())
    open()
    move("Materia successiva")
    assertEquals("Storia, media 6,0, 2 di 3", heard())
    assertEquals(listOf("Materia precedente", "Materia successiva"), moves())
    open()
    move("Materia successiva")
    assertEquals("Matematica, media 7,5, 3 di 3", heard())
    assertEquals(listOf("Materia precedente"), moves())
    open()
    move("Materia precedente")
    // Aprire non fa perdere il segno.
    open()
    assertEquals("Storia, media 6,0, 2 di 3", heard())
    assertEquals(listOf("MATEMATICA", "STORIA", "Matematica", "STORIA"), opened)
    // Una voce sola: quella dell'engine non si aggiunge.
    compose.onAllNodes(hasClickAction()).assertCountEquals(1)
  }

  @Test
  fun noSubjectIsOutOfReachHoweverManyTheyAre() {
    show(*Array(40) { "Materia ${it + 1}" to 6.0 + it % 4 })
    repeat(39) { move("Materia successiva") }
    assertEquals("Materia 40, media 9,0, 40 di 40", heard())
    open()
    assertEquals(listOf("Materia 40"), opened)
  }

  @Test
  fun theFingerStillOpensTheBarItTouches() {
    show("MATEMATICA" to 7.5, "STORIA" to 6.0, "ITALIANO" to 8.0)
    repeat(3) { bar ->
      // Le righe dell'engine: almeno 48 dp, a 2 dp l'una dall'altra.
      compose.onNode(hasClickAction()).performTouchInput { click(Offset(centerX, (24 + 50 * bar).dp.toPx())) }
      compose.waitForIdle()
    }
    assertEquals(listOf("MATEMATICA", "STORIA", "ITALIANO"), opened)
    assertEquals("Matematica, media 7,5, 1 di 3", heard())
  }

  @Test
  fun theBarWritesTheSameAverageAsTheRestOfTheApp() {
    (0..1000).map { it / 100.0 }.plus(listOf(7.44999999, 20.0 / 3)).forEach { average ->
      assertEquals(average.format1(), averageTexts(listOf(row("Storia", average)))[average.toFloat()])
    }
  }
}
