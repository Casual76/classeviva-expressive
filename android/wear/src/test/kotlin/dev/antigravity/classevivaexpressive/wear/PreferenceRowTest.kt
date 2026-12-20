package dev.antigravity.classevivaexpressive.wear

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import dev.antigravity.fluidengine.wear.components.FluidWearList
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Le preferenze dell'orologio: parole intere anche sul disco piccolo col testo grande, e un interruttore solo per riga. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "it-rIT-w192dp-h192dp-round-watch-xhdpi")
class PreferenceRowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var checked by mutableStateOf(true)
  private var fontScale by mutableStateOf(1f)
  private var direction by mutableStateOf(LayoutDirection.Ltr)

  init {
    val app = RuntimeEnvironment.getApplication()
    shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
      .theme = R.style.Theme_ClassevivaWear
  }

  private fun show(row: @Composable TransformingLazyColumnItemScope.() -> Unit) =
    compose.setContent {
      FluidWearTheme {
        CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalLayoutDirection provides direction,
        ) {
          FluidWearList(title = null) { item { row() } }
        }
      }
    }

  /** Le righe in cui il testo va a capo in mezzo a una parola, divise da «/». */
  private fun brokenWords(text: String): List<String> {
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
      .config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
    val layout = layouts.single()
    assertFalse("«$text» è tagliato", layout.hasVisualOverflow)
    return (0 until layout.lineCount - 1).map(layout::getLineEnd)
      .filter { text[it - 1].isLetter() && text[it].isLetter() }
      .map { text.substring(0, it) + "/" + text.substring(it) }
  }

  private fun wholeWords(vararg texts: String) {
    val broken = LayoutDirection.entries.flatMap { side ->
      listOf(1f, 1.15f, 1.3f).flatMap { scale ->
        direction = side
        fontScale = scale
        compose.waitForIdle()
        texts.flatMap(::brokenWords).map { "$side $scale: $it" }
      }
    }
    assertEquals(emptyList<String>(), broken)
  }

  @Test fun `i voti sull'orologio restano a parole intere`() {
    show { GradesSwitch(checked) { checked = it } }
    wholeWords("Mostra i voti sull’orologio")
  }

  private fun automaticUpdates() {
    show {
      PreferenceRow("Aggiornamenti automatici", checked, { checked = it },
        if (checked) "Arrivano dal telefono" else "Solo quelli chiesti dal telefono")
    }
    wholeWords("Aggiornamenti automatici", "Arrivano dal telefono")
    checked = false
    wholeWords("Aggiornamenti automatici", "Solo quelli chiesti dal telefono")
  }

  @Test fun `gli aggiornamenti automatici restano a parole intere`() = automaticUpdates()

  @Test
  @Config(qualifiers = "it-rIT-w227dp-h227dp-round-watch-xhdpi")
  fun `gli aggiornamenti automatici restano a parole intere sul disco grande`() = automaticUpdates()

  @Test fun `la riga risponde al dito da un capo all'altro`() {
    show { GradesSwitch(checked) { checked = it } }
    val row = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
    row.performTouchInput { click(Offset(width * .04f, centerY)) }
    compose.waitForIdle()
    row.assertIsOff()
    row.performTouchInput { click(Offset(width * .96f, centerY)) }
    compose.waitForIdle()
    row.assertIsOn()
  }

  @Test fun `la riga intera è un interruttore solo, letto col suo dettaglio`() {
    show { PreferenceRow("Aggiornamenti automatici", checked, { checked = it }, "Arrivano dal telefono") }
    val row = compose.onNode(
      hasText("Aggiornamenti automatici") and hasText("Arrivano dal telefono") and
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch),
    )
    row.assertIsOn().assertHeightIsAtLeast(48.dp).performClick()
    compose.waitForIdle()
    row.assertIsOff()
    assertFalse(checked)
  }
}
