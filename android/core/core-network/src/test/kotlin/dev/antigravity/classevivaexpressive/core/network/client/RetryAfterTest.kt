package dev.antigravity.classevivaexpressive.core.network.client

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RetryAfterTest {
  private val now = Instant.parse("2026-11-17T09:00:00Z").toEpochMilli()

  @Test fun secondsAndDatesAreBothUnderstood() {
    assertEquals(120_000L, retryAfterMillis("120", null, now))
    assertEquals(600_000L, retryAfterMillis("Tue, 17 Nov 2026 09:10:00 GMT", null, now))
    assertEquals(0L, retryAfterMillis("Tue, 17 Nov 2026 08:00:00 GMT", null, now))
  }

  @Test fun aDateIsMeasuredOnTheServerClockNotOnThePhone() {
    val wrongPhone = now - 3L * 60L * 60L * 1_000L
    assertEquals(600_000L, retryAfterMillis("Tue, 17 Nov 2026 09:10:00 GMT", "Tue, 17 Nov 2026 09:00:00 GMT", wrongPhone))
  }

  @Test fun whatCannotBeReadIsNotAWait() {
    for (value in listOf(null, "", "presto", "-5")) assertNull(retryAfterMillis(value, null, now))
  }

  @Test fun theMessageSaysHowLong() {
    fun message(millis: Long?) = ClassevivaRateLimitedException(millis).message
    assertEquals("ClasseViva riceve troppe richieste, riprova tra qualche minuto.", message(null))
    assertEquals("ClasseViva riceve troppe richieste, riprova tra un minuto.", message(20_000L))
    assertEquals("ClasseViva riceve troppe richieste, riprova tra 10 minuti.", message(600_000L))
    assertEquals("ClasseViva riceve troppe richieste, riprova tra un'ora.", message(3_600_000L))
    assertEquals("ClasseViva riceve troppe richieste, riprova tra 6 ore.", message(Long.MAX_VALUE))
    // Mai meno del vero: dopo un'ora sarebbe un altro rifiuto.
    assertEquals("ClasseViva riceve troppe richieste, riprova tra 2 ore.", message(90L * 60_000L))
    assertEquals("ClasseViva riceve troppe richieste, riprova tra 3 ore.", message(3L * 3_600_000L))
  }
}
