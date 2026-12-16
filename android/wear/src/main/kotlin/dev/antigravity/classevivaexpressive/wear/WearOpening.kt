package dev.antigravity.classevivaexpressive.wear

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

/**
 * Riconosce quando l'app si apre davvero e quando invece si riaccende soltanto lo schermo.
 *
 * Senza schermo sempre acceso, Wear OS ferma l'attività ogni volta che il polso si abbassa: chi sta leggendo un compito
 * deve ritrovarlo dov'era. Dopo un'assenza più lunga le liste ripartono dall'inizio e Orario dalla lezione in corso.
 */
internal class WearOpening(private val clock: () -> Long = SystemClock::elapsedRealtime) {

  /**
   * Cambia a ogni nuova apertura: le liste ricordano la posizione solo finché resta uguale.
   * Parte dall'orologio di sistema, così un processo ricreato non ripristina la posizione di ore prima.
   */
  var id by mutableLongStateOf(clock())
    private set

  private var stoppedAt: Long? = null

  fun stopped() {
    stoppedAt = clock()
  }

  fun restarted() {
    val stopped = stoppedAt ?: return
    if (clock() - stopped >= KeepMillis) renew()
  }

  /** Un'apertura chiesta esplicitamente, da una Tile, dal quadrante o dal menu delle app. */
  fun renew() {
    id = maxOf(clock(), id + 1)
  }

  companion object {
    const val KeepMillis: Long = 2 * 60_000L
  }
}
