package dev.antigravity.classevivaexpressive.cie

import org.junit.Assert.*
import org.junit.Test

class CieNavigationPolicyTest {
  private val token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0In0.c2lnbmF0dXJl"
  private val callback = "eu.spaggiari.classevivastudente://spid-callback?spidToken=$token"
  private val portal = "https://web.spaggiari.eu/home/app/default/loginsp.php"

  @Test
  fun thePortalIsAskedToComeBackToThePackageItKnows() {
    assertEquals(
      "https://web.spaggiari.eu/home/app/default/loginsp.php?act=spidLogin&is_app=true&app_package=eu.spaggiari.classevivastudente",
      CieNavigationPolicy.StartUrl,
    )
    assertEquals("eu.spaggiari.classevivastudente", CieNavigationPolicy.CallbackScheme)
  }

  @Test fun callbackRequiresTrustedMainDocumentAndExactAuthority() {
    assertEquals(token, CieNavigationPolicy.callbackPa(callback, portal, true))
    for (source in listOf(null, "https://web.spaggiari.eu.evil.example/", "https://evil.example/?web.spaggiari.eu", "http://web.spaggiari.eu.evil.example/", "https://eid.istruzione.it/")) {
      assertNull(CieNavigationPolicy.callbackPa(callback, source, true))
    }
    assertNull(CieNavigationPolicy.callbackPa(callback, portal, false))
    for (value in listOf(callback.replace("://spid-callback", "://spid-callback.evil"), callback.replace("eu.spaggiari.classevivastudente", "evil"), callback.replace("://spid-callback", "://user@spid-callback"), "$callback#fragment", callback.replace("spid-callback?", "spid-callback/extra?"))) {
      assertNull(CieNavigationPolicy.callbackPa(value, portal, true))
    }
  }

  @Test fun duplicateOrMissingTokensAndMalformedTokensAreRejected() {
    for (query in listOf("spidToken=$token&spidToken=$token", "pa=$token", "spidToken=", "spidToken=a%0Ab.c", "spidToken=a%20b.c", "spidToken=${"a".repeat(16_385)}.b.c")) {
      assertNull(query, CieNavigationPolicy.callbackPa("eu.spaggiari.classevivastudente://spid-callback?$query", portal, true))
    }
  }

  @Test fun realPortalTokensNeedNotBeJwtsAndExtraParametersAreIgnored() {
    val base64 = "AbC+d/Ef==.x_y-z~"
    assertEquals(base64, CieNavigationPolicy.callbackPa("$callback".replace(token, base64), portal, true))
    assertEquals("opaque-token-123", CieNavigationPolicy.callbackPa("eu.spaggiari.classevivastudente://spid-callback?spidToken=opaque-token-123", portal, true))
    assertEquals(token, CieNavigationPolicy.callbackPa("$callback&app_package=eu.spaggiari.classevivastudente", portal, true))
  }

  @Test fun rejectionReasonsCarryNoTokenMaterial() {
    val (_, source) = CieNavigationPolicy.callbackRejection(callback, "https://eid.istruzione.it/acs?SAMLResponse=secret", true)
    assertEquals("callback-fonte-eid.istruzione.it", source)
    val (_, invalid) = CieNavigationPolicy.callbackRejection("eu.spaggiari.classevivastudente://spid-callback?spidToken=se%0Acret", portal, true)
    assertEquals("callback-token-7", invalid)
    assertEquals("evil.example", CieNavigationPolicy.hostOf("https://evil.example/path?token=secret"))
  }

  @Test fun federationSiblingHostsAreAllowedButLookalikesAreNot() {
    for (value in listOf("https://sso.spaggiari.eu/acs", "https://gateway.eid.istruzione.it/saml/acs", "https://iam.istruzione.it/sso", "https://www.servizicie.interno.gov.it/x")) {
      assertTrue(value, CieNavigationPolicy.allowsDocument(value))
    }
    assertTrue(CieNavigationPolicy.isPortalDocument("https://sso.spaggiari.eu/acs"))
    assertFalse(CieNavigationPolicy.isPortalDocument("https://iam.istruzione.it/sso"))
    for (value in listOf("https://evilspaggiari.eu/", "https://spaggiari.eu.evil.example/", "https://istruzione.it.evil.example/", "https://interno.gov.it/", "https://evil.gov.it/")) {
      assertFalse(value, CieNavigationPolicy.allowsDocument(value))
    }
    // The real flow reached eid.istruzione.it with a URL that was not HTTPS on 443.
    for (value in listOf("http://eid.istruzione.it/acs", "https://eid.istruzione.it:8443/acs", "http://web.spaggiari.eu:8080/x")) {
      assertTrue(value, CieNavigationPolicy.allowsDocument(value))
    }
    assertFalse(CieNavigationPolicy.allowsDocument("https://eid.istruzione.it:0/"))
    assertEquals("http-eid.istruzione.it", CieNavigationPolicy.targetOf("http://eid.istruzione.it/acs?SAMLResponse=secret"))
    assertEquals("https-eid.istruzione.it-8443", CieNavigationPolicy.targetOf("https://eid.istruzione.it:8443/acs"))
    assertTrue(CieNavigationPolicy.allowsNetworkHost("sso.spaggiari.eu"))
    assertFalse(CieNavigationPolicy.allowsNetworkHost("web.spaggiari.eu.evil.example"))
    assertFalse(CieNavigationPolicy.allowsNetworkHost("127.0.0.1"))
  }

  @Test fun documentsAndPostTargetsCannotEscapeTheFederationOrigins() {
    assertTrue(CieNavigationPolicy.allowsDocument(CieNavigationPolicy.StartUrl))
    assertTrue(CieNavigationPolicy.allowsDocument("https://eid.istruzione.it/login"))
    assertTrue(CieNavigationPolicy.allowsDocument("https://idserver.servizicie.interno.gov.it/idp/login/livello2"))
    for (value in listOf("https://web.spaggiari.eu.attacker.test/", "https://www.google.com:444/", "https://user:pass@web.spaggiari.eu/", "http://www.google.com/", "ftp://web.spaggiari.eu/", "file:///etc/passwd", "content://provider/file", "javascript:alert(1)", "https://example.org/form")) {
      assertFalse(value, CieNavigationPolicy.allowsDocument(value))
      assertFalse(value, CieNavigationPolicy.allowsResource(value))
    }
  }

  @Test fun cieIdHandoffAndReturnUseDifferentValidatedContracts() {
    assertTrue(CieNavigationPolicy.isCieIdHandoff("https://idserver.servizicie.interno.gov.it/idp/OpenApp?request=opaque"))
    assertTrue(CieNavigationPolicy.isCieIdHandoff("https://idserver.servizicie.interno.gov.it/idp/login/livello2"))
    assertFalse(CieNavigationPolicy.isCieIdHandoff("https://web.spaggiari.eu/idp/OpenApp"))
    assertFalse(CieNavigationPolicy.isCieIdHandoff("https://idserver.servizicie.interno.gov.it.evil.example/idp/OpenApp"))
    assertTrue(CieNavigationPolicy.allowsCieIdResult("https://idserver.servizicie.interno.gov.it/idp/redirect?response=opaque"))
    assertFalse(CieNavigationPolicy.allowsCieIdResult(portal))
    assertFalse(CieNavigationPolicy.allowsCieIdResult("https://eid.istruzione.it/redirect"))
    assertFalse(CieNavigationPolicy.allowsCieIdResult("https://idserver.servizicie.interno.gov.it.evil.example/idp/redirect"))
    assertFalse(CieNavigationPolicy.allowsCieIdResult("https://idserver.servizicie.interno.gov.it/idp/OpenApp"))
    assertFalse(CieNavigationPolicy.allowsCieIdResult("intent://arbitrary"))
    assertFalse(CieNavigationPolicy.allowsCieIdResult(callback))
  }

  @Test fun providerLabelNamesOnlyTheFederationPortalsNeverTheTitle() {
    assertEquals("Spaggiari", CieNavigationPolicy.providerLabel(portal))
    assertEquals("Ministero dell’Istruzione", CieNavigationPolicy.providerLabel("https://eid.istruzione.it/"))
    assertEquals("CieID", CieNavigationPolicy.providerLabel("https://idserver.servizicie.interno.gov.it/idp/"))
    assertNull(CieNavigationPolicy.providerLabel("https://evil.example/"))
    assertNull(CieNavigationPolicy.providerLabel("not a url"))
  }

  @Test fun cieStepIndexMapsEachFederationProviderToItsGuidedStep() {
    assertEquals(listOf("Portale", "Ministero", "CieID"), CieNavigationPolicy.StepLabels)
    // Prima della prima pagina, e per il portale Spaggiari: passo 0.
    assertEquals(0, CieNavigationPolicy.cieStepIndex(null))
    assertEquals(0, CieNavigationPolicy.cieStepIndex(CieNavigationPolicy.StartUrl))
    assertEquals(0, CieNavigationPolicy.cieStepIndex("https://web.spaggiari.eu/auth-p7/app/default/AuthApi4.php"))
    // Il Ministero, anche dai suoi host fratelli e su HTTP o porta esplicita (com'e' la federazione reale).
    assertEquals(1, CieNavigationPolicy.cieStepIndex("https://eid.istruzione.it/acs?SAMLResponse=secret"))
    assertEquals(1, CieNavigationPolicy.cieStepIndex("http://sso.istruzione.it:8443/idgateway"))
    assertEquals(1, CieNavigationPolicy.cieStepIndex("https://EID.Istruzione.IT/"))
    // CieID.
    assertEquals(2, CieNavigationPolicy.cieStepIndex("https://idserver.servizicie.interno.gov.it/idp/login/livello2"))
    assertEquals(2, CieNavigationPolicy.cieStepIndex("https://idserver.servizicie.interno.gov.it/OpenApp?x=1"))
  }

  @Test fun cieStepIndexNeverAdvancesForLookalikesOrNonWebUrls() {
    for (url in listOf(
      "https://evil-istruzione.it/",
      "https://istruzione.it.evil.example/",
      "https://servizicie.interno.gov.it.evil.example/",
      "https://evil.example/?eid.istruzione.it",
      "eu.spaggiari.classevivastudente://spid-callback?spidToken=abc",
      "intent://idserver.servizicie.interno.gov.it/#Intent;end",
      "not a url",
      "",
    )) {
      assertEquals(url, 0, CieNavigationPolicy.cieStepIndex(url))
    }
  }

  @Test fun cieStepReachedKeepsTheFurthestStepWhenTheHandoverReturnsToThePortal() {
    val ministry = "https://eid.istruzione.it/"
    val cieId = "https://idserver.servizicie.interno.gov.it/idp/"
    var step = CieNavigationPolicy.cieStepReached(0, CieNavigationPolicy.StartUrl)
    assertEquals(0, step)
    step = CieNavigationPolicy.cieStepReached(step, ministry)
    assertEquals(1, step)
    step = CieNavigationPolicy.cieStepReached(step, cieId)
    assertEquals(2, step)
    // Al ritorno la federazione ripassa da Ministero e portale per la consegna: il passo non torna indietro.
    step = CieNavigationPolicy.cieStepReached(step, ministry)
    assertEquals(2, step)
    step = CieNavigationPolicy.cieStepReached(step, portal)
    assertEquals(2, step)
    // Un valore fuori scala non esce mai da 0..2.
    assertEquals(2, CieNavigationPolicy.cieStepReached(7, null))
    assertEquals(0, CieNavigationPolicy.cieStepReached(-3, null))
  }
}
