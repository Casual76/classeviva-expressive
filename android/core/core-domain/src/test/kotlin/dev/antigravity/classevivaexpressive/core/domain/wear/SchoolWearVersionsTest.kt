package dev.antigravity.classevivaexpressive.core.domain.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolWearVersionsTest {

  @Test
  fun `l'orologio ha NN da 51 a 99, il telefono da 01 a 49`() {
    assertTrue(SchoolWearVersions.isWatchVersionCode(2026120851L))
    assertTrue(SchoolWearVersions.isWatchVersionCode(2026120899L))
    assertFalse(SchoolWearVersions.isWatchVersionCode(2026120801L))
    assertFalse(SchoolWearVersions.isWatchVersionCode(2026120850L))
    assertTrue(SchoolWearVersions.isPhoneVersionCode(2026120801L))
    assertFalse(SchoolWearVersions.isPhoneVersionCode(2026120851L))
    assertFalse(SchoolWearVersions.isPhoneVersionCode(2026120800L))
  }

  @Test
  fun `la build dell'orologio e' quella del telefono piu' 50`() {
    assertEquals(2026120851L, SchoolWearVersions.watchCodeFor(2026120801L))
    assertEquals(2026120801L, SchoolWearVersions.phoneCodeFor(2026120851L))
    assertNull(SchoolWearVersions.watchCodeFor(2026120851L))
    assertNull(SchoolWearVersions.phoneCodeFor(2026120801L))
  }

  @Test
  fun `la data deve essere vera`() {
    assertFalse(SchoolWearVersions.isWatchVersionCode(2026130851L))
    assertFalse(SchoolWearVersions.isWatchVersionCode(2026023051L))
    assertTrue(SchoolWearVersions.isWatchVersionCode(2028022951L))
    assertFalse(SchoolWearVersions.isWatchVersionCode(2027022951L))
    assertFalse(SchoolWearVersions.isWatchVersionCode(51L))
    assertFalse(SchoolWearVersions.isWatchVersionCode(20261208511L))
    assertEquals("2026-12-08", SchoolWearVersions.buildDate(2026120851L))
    assertNull(SchoolWearVersions.buildDate(123L))
  }

  @Test
  fun `piu' nuovo vuol dire versionCode piu' alto, anche fra giorni diversi`() {
    // Il primo dell'orologio del giorno dopo supera l'ultimo del giorno prima.
    assertTrue(2026120951L > 2026120899L)
    assertTrue(SchoolWearVersions.isWatchVersionCode(2026120951L))
  }

  @Test
  fun `gli indirizzi della consegna stanno sotto il prefisso`() {
    assertTrue(SchoolWearDelivery.PathPrefix.startsWith("/"))
    assertFalse(SchoolWearDelivery.PathPrefix.startsWith("/fluid-wear"))
    assertTrue(SchoolWearDelivery.ManifestUrl.startsWith("https://"))
    assertTrue(SchoolWearDelivery.ManifestUrl.endsWith("/manifest-wear.json"))
  }
}
