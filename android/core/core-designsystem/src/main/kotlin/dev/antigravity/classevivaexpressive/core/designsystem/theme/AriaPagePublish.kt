package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Contesto della schermata attiva pubblicato da una schermata o da un dettaglio verso Aria
 * (F8.122 + F8.123). Vive in `core-designsystem` per evitare dipendenze circolari fra i moduli
 * feature e `feature-assistant`.
 */
@Immutable
data class AriaPublishedPage(
  val title: String,
  val kind: String,
  val address: String? = null,
  val lines: List<String> = emptyList(),
  val untrusted: Boolean = false,
  val suggestions: List<String> = emptyList(),
)

/**
 * Canale installato nella shell dell'app: ogni pubblicazione e' associata al proprio [owner]
 * (`NavBackStackEntry` tramite `LocalLifecycleOwner`) e a un [token] univoco, cosi':
 * - una schermata coperta o in uscita non puo' mai sovrascrivere il contesto della schermata attiva;
 * - l'`onDispose` di una schermata uscente rimuove solo la propria voce;
 * - il cambio di rotta non cancella una pubblicazione gia' emessa dalla nuova schermata.
 */
interface AriaPagePublisher {
  fun publish(owner: Any, token: Any, page: AriaPublishedPage)
  fun clear(owner: Any, token: Any)
}

val LocalAriaPagePublisher = compositionLocalOf<AriaPagePublisher?> { null }

/**
 * Trigger installato alla radice della shell per aprire la superficie «Chiedi ad Aria»
 * anche dall'interno di un dettaglio modale (`FluidGlassModalPortal`), mantenendo aperto
 * il dettaglio sottostante e il suo [AriaPublishedPage].
 */
val LocalAriaOpener = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Pubblica un contesto pagina piu' specifico legato al `NavBackStackEntry` (`LocalLifecycleOwner`)
 * finche' questa schermata o modale resta composta, ripulendolo automaticamente all'uscita.
 */
@Composable
fun PublishAriaPage(page: AriaPublishedPage?) {
  val publisher = LocalAriaPagePublisher.current
  val owner = LocalLifecycleOwner.current
  val token = remember { Any() }
  DisposableEffect(publisher, owner, token, page) {
    if (page != null) {
      publisher?.publish(owner, token, page)
    } else {
      publisher?.clear(owner, token)
    }
    onDispose {
      publisher?.clear(owner, token)
    }
  }
}
