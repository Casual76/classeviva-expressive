package dev.antigravity.classevivaexpressive

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Che cosa puo' aprire dell'app una pagina web: solo quello che l'app sa davvero mostrare. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WebLinksTest {
  private val app = RuntimeEnvironment.getApplication()

  private fun opensFrom(category: String, uri: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addCategory(category).setPackage(app.packageName)
    return app.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
  }

  @Test fun aWebPageOpensOnlyTheStudentScoreImport() {
    val links = listOf(
      "classevivaexpressive://student-score/import?payload=x",
      "classevivaexpressive://documents/open?documentId=1",
      "classevivaexpressive://open/grades",
    )
    assertEquals(links.take(1), links.filter { opensFrom(Intent.CATEGORY_BROWSABLE, it) })
    // Notifiche e widget aprono le sezioni con lo stesso schema, ma non passano dal browser.
    assertEquals(true, opensFrom(Intent.CATEGORY_DEFAULT, links.last()))
  }
}
