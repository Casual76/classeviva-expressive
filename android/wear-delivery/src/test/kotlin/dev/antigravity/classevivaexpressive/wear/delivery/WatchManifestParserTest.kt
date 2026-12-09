package dev.antigravity.classevivaexpressive.wear.delivery

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchManifestParserTest {

  private val pkg = "dev.example.app"
  private val sha = "AB".repeat(32)

  /** Una voce valida di `manifest-wear.json`, con i campi da cambiare. */
  private fun entry(
    version: String = "1.2.0",
    versionCode: Long? = 2026120851L,
    sizeBytes: Long? = 1_234L,
    sha256: String? = sha,
    tag: String = "stable-v1.2.0",
    asset: String = "app-wear-1.2.0.apk",
    downloadUrl: String? = null,
  ): String = buildString {
    append("{\"version\":\"$version\"")
    versionCode?.let { append(",\"versionCode\":$it") }
    sizeBytes?.let { append(",\"sizeBytes\":$it") }
    sha256?.let { append(",\"sha256\":\"$it\"") }
    append(",\"releaseTag\":\"$tag\",\"apkAsset\":\"$asset\",\"changelog\":\"Novità\",\"releaseDate\":\"2026-12-08\"")
    downloadUrl?.let { append(",\"downloadUrl\":\"$it\"") }
    append("}")
  }

  private fun manifest(
    stable: String? = null,
    beta: String? = null,
    packageName: String? = pkg,
    repository: Boolean = true,
  ): String = buildString {
    append("{\"app\":{\"id\":\"app-wear\"")
    packageName?.let { append(",\"packageName\":\"$it\"") }
    if (repository) append(",\"repository\":{\"repoOwner\":\"Owner\",\"repoName\":\"repo\"}")
    stable?.let { append(",\"stable\":$it") }
    beta?.let { append(",\"beta\":$it") }
    append("}}")
  }

  private fun parse(raw: String, channel: WatchChannel = WatchChannel.Stable, isWatchBuild: (Long) -> Boolean = { true }) =
    WatchManifestParser.parse(raw, channel, expectedPackage = pkg, isWatchBuild = isWatchBuild)

  @Test
  fun `un documento senza app vuol dire nessuna build pubblicata`() {
    assertEquals(WatchManifestResult.NotPublished, parse("{}"))
  }

  @Test
  fun `una app senza voci vuol dire nessuna build pubblicata`() {
    assertEquals(WatchManifestResult.NotPublished, parse(manifest()))
  }

  @Test
  fun `un JSON rotto e' malformato`() {
    assertTrue(parse("questo non e' JSON") is WatchManifestResult.Malformed)
    assertTrue(parse("[1,2,3]") is WatchManifestResult.Malformed)
    assertTrue(parse("{\"app\":42}") is WatchManifestResult.Malformed)
  }

  @Test
  fun `un manifest di un altro pacchetto e' malformato`() {
    assertTrue(parse(manifest(stable = entry(), packageName = "com.other")) is WatchManifestResult.Malformed)
  }

  @Test
  fun `la voce stabile diventa una release con l'indirizzo della release GitHub`() {
    val result = parse(manifest(stable = entry()))
    val release = (result as WatchManifestResult.Found).release
    assertEquals("1.2.0", release.versionName)
    assertEquals(2026120851L, release.versionCode)
    assertEquals(1_234L, release.sizeBytes)
    assertEquals("ab".repeat(32), release.sha256)
    assertEquals("Novità", release.changelog)
    assertEquals("2026-12-08", release.releaseDate)
    assertEquals(WatchChannel.Stable, release.channel)
    assertEquals(
      "https://github.com/Owner/repo/releases/download/stable-v1.2.0/app-wear-1.2.0.apk",
      release.downloadUrl,
    )
  }

  @Test
  fun `il canale stabile non guarda la beta`() {
    assertEquals(WatchManifestResult.NotPublished, parse(manifest(beta = entry(version = "1.3.0-beta.1"))))
  }

  @Test
  fun `il canale beta prende la piu' nuova fra beta e stabile`() {
    val raw = manifest(
      stable = entry(version = "1.3.0", versionCode = 2026121051L),
      beta = entry(version = "1.3.0-beta.1", versionCode = 2026120951L),
    )
    val release = (parse(raw, WatchChannel.Beta) as WatchManifestResult.Found).release
    assertEquals(2026121051L, release.versionCode)
    assertEquals(WatchChannel.Stable, release.channel)

    val newerBeta = manifest(
      stable = entry(version = "1.2.0", versionCode = 2026120851L),
      beta = entry(version = "1.3.0-beta.1", versionCode = 2026120951L),
    )
    val beta = (parse(newerBeta, WatchChannel.Beta) as WatchManifestResult.Found).release
    assertEquals("1.3.0-beta.1", beta.versionName)
    assertEquals(WatchChannel.Beta, beta.channel)
  }

  @Test
  fun `il canale beta senza beta ricade sulla stabile`() {
    val release = (parse(manifest(stable = entry()), WatchChannel.Beta) as WatchManifestResult.Found).release
    assertEquals(2026120851L, release.versionCode)
  }

  @Test
  fun `una beta rotta non nasconde una stabile buona`() {
    val raw = manifest(stable = entry(), beta = entry(sha256 = "corto"))
    assertTrue(parse(raw, WatchChannel.Beta) is WatchManifestResult.Found)
  }

  @Test
  fun `senza versionCode la voce e' malformata`() {
    assertTrue(parse(manifest(stable = entry(versionCode = null))) is WatchManifestResult.Malformed)
    assertTrue(parse(manifest(stable = entry(versionCode = 0L))) is WatchManifestResult.Malformed)
  }

  @Test
  fun `senza un SHA-256 vero la voce e' malformata`() {
    assertTrue(parse(manifest(stable = entry(sha256 = null))) is WatchManifestResult.Malformed)
    assertTrue(parse(manifest(stable = entry(sha256 = "1234"))) is WatchManifestResult.Malformed)
    assertTrue(parse(manifest(stable = entry(sha256 = "z".repeat(64)))) is WatchManifestResult.Malformed)
  }

  @Test
  fun `senza una dimensione la voce e' malformata`() {
    assertTrue(parse(manifest(stable = entry(sizeBytes = null))) is WatchManifestResult.Malformed)
    assertTrue(parse(manifest(stable = entry(sizeBytes = 0L))) is WatchManifestResult.Malformed)
  }

  @Test
  fun `un versionCode che non e' di una build per l'orologio e' malformato`() {
    val watchOnly: (Long) -> Boolean = { it % 100 > 50 }
    assertTrue(parse(manifest(stable = entry(versionCode = 2026120801L)), isWatchBuild = watchOnly) is WatchManifestResult.Malformed)
    assertTrue(parse(manifest(stable = entry(versionCode = 2026120851L)), isWatchBuild = watchOnly) is WatchManifestResult.Found)
  }

  @Test
  fun `un indirizzo esplicito vale solo in https`() {
    val plain = manifest(stable = entry(downloadUrl = "http://example.org/app.apk"))
    assertTrue(parse(plain) is WatchManifestResult.Malformed)
    val secure = manifest(stable = entry(downloadUrl = "https://example.org/app.apk"), repository = false)
    assertEquals("https://example.org/app.apk", (parse(secure) as WatchManifestResult.Found).release.downloadUrl)
  }

  @Test
  fun `senza repository ne' indirizzo non si sa da dove scaricare`() {
    assertTrue(parse(manifest(stable = entry(), repository = false)) is WatchManifestResult.Malformed)
  }

  @Test
  fun `la sorgente traduce un 404 in nessuna build e un errore di rete in irraggiungibile`() = runTest {
    val missing = WatchManifestSource(
      fetcher = { WatchManifestFetch.NotFound },
      url = "https://example.org/manifest-wear.json",
      expectedPackage = pkg,
    )
    assertEquals(WatchManifestResult.NotPublished, missing.latest(WatchChannel.Stable))

    val offline = WatchManifestSource(
      fetcher = { WatchManifestFetch.Failed("timeout") },
      url = "https://example.org/manifest-wear.json",
      expectedPackage = pkg,
    )
    assertEquals(WatchManifestResult.Unreachable("timeout"), offline.latest(WatchChannel.Stable))

    val published = WatchManifestSource(
      fetcher = { WatchManifestFetch.Body(manifest(stable = entry())) },
      url = "https://example.org/manifest-wear.json",
      expectedPackage = pkg,
    )
    assertTrue(published.latest(WatchChannel.Stable) is WatchManifestResult.Found)
  }

  @Test
  fun `il messaggio di EngineHttp con 404 si riconosce`() {
    assertTrue(WatchManifestFetch.isNotFoundMessage("Richiesta non riuscita (404)."))
    assertTrue(!WatchManifestFetch.isNotFoundMessage("Richiesta non riuscita (500)."))
    assertTrue(!WatchManifestFetch.isNotFoundMessage(null))
  }

  @Test
  fun `senza packageName il manifest non e' dell'app`() {
    assertEquals(WatchManifestResult.Malformed("package"), parse(manifest(stable = entry(), packageName = null)))
  }

  @Test
  fun `una dimensione oltre il tetto e' malformata`() {
    val limit = WatchDeliveryLimits.MaxApkBytes
    assertTrue(parse(manifest(stable = entry(sizeBytes = limit))) is WatchManifestResult.Found)
    assertTrue(parse(manifest(stable = entry(sizeBytes = limit + 1))) is WatchManifestResult.Malformed)
  }
}
