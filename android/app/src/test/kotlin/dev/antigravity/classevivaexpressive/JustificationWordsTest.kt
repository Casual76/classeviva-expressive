package dev.antigravity.classevivaexpressive

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import org.junit.Assert.assertEquals
import org.junit.Test

/** Fra quelle da giustificare ci sono anche ritardi e uscite: TalkBack, sul bollino di «Altro», non le chiama assenze. */
class JustificationWordsTest : PageTest() {
  @Test
  fun theBadgeOfAltroDoesNotCallThemAbsences() {
    show {
      TopLevelNavigationSuite(
        currentRoute = "home",
        showNavigationSuite = true,
        onNavigateRoute = {},
        tabBadges = MainTabBadges(unjustifiedAbsences = 3),
      ) {}
    }
    val spoken = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "3 giustificazioni da fare")
    assertEquals(1, compose.onAllNodes(spoken).fetchSemanticsNodes().size)
  }
}
