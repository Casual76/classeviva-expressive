package dev.antigravity.classevivaexpressive.wear.delivery

import dev.antigravity.fluidengine.net.EngineHttp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Legge `manifest-wear.json`: lo stesso schema della sezione `app` di `manifest.json` (quello che `EngineManifestParser`
 * di `engine-foundation` legge per il telefono), con tre campi in piu' che qui sono obbligatori: `versionCode`,
 * `sizeBytes` e `sha256`.
 *
 * ```json
 * { "app": { "packageName": "…", "repository": { "repoOwner": "…", "repoName": "…" },
 *            "stable": { "version": "8.0.1", "versionCode": 2026121051, "sizeBytes": 9512345,
 *                        "sha256": "<64 hex>", "releaseTag": "stable-v8.0.1", "apkAsset": "…-wear-8.0.1.apk",
 *                        "changelog": "…", "releaseDate": "2026-12-10" },
 *            "beta": { … } } }
 * ```
 *
 * Perche' un parser suo e non quello dell'engine: `AppRelease` non ha il versionCode, e per l'orologio il confronto dei
 * nomi non basta (vedi [WatchRelease]). Al posto di `releaseTag`+`apkAsset` una voce puo' dare `downloadUrl` (https).
 * I campi sconosciuti si ignorano: un manifest piu' nuovo resta leggibile da un'app piu' vecchia.
 */
public object WatchManifestParser {
  /** Come `UpdateSource.GithubReleaseTemplate` di `engine-update`. */
  public const val GithubReleaseTemplate: String = "https://github.com/{owner}/{repo}/releases/download/{tag}/{asset}"

  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
  }

  /**
   * La build da proporre sul [channel]. Lo stabile legge solo `stable`; la beta prende la piu' nuova fra `beta` e
   * `stable` (chi segue la beta riceve almeno la stabile, come il telefono). [isWatchBuild] dice se un versionCode e'
   * di una build per l'orologio: un manifest che punta all'APK del telefono si ferma qui.
   */
  public fun parse(
    raw: String,
    channel: WatchChannel,
    expectedPackage: String,
    isWatchBuild: (Long) -> Boolean = { true },
    downloadTemplate: String = GithubReleaseTemplate,
  ): WatchManifestResult {
    val root = try {
      json.parseToJsonElement(raw)
    } catch (_: Exception) {
      return WatchManifestResult.Malformed("json")
    }
    if (root !is JsonObject) return WatchManifestResult.Malformed("json")
    val appElement = root["app"]?.takeUnless { it is JsonNull } ?: return WatchManifestResult.NotPublished
    val app = appElement as? JsonObject ?: return WatchManifestResult.Malformed("app")
    // Il pacchetto e' obbligatorio: un manifest che non dice di chi e' non si usa.
    if (app.text("packageName")?.trim() != expectedPackage) return WatchManifestResult.Malformed("package")
    val repository = (app["repository"] as? JsonObject)?.let { repository ->
      val owner = repository.text("repoOwner") ?: repository.text("owner")
      val name = repository.text("repoName") ?: repository.text("name")
      if (owner.isNullOrBlank() || name.isNullOrBlank()) null else owner to name
    }
    val lines = when (channel) {
      WatchChannel.Stable -> listOf(WatchChannel.Stable)
      WatchChannel.Beta -> listOf(WatchChannel.Beta, WatchChannel.Stable)
    }
    val found = mutableListOf<WatchRelease>()
    var firstProblem: String? = null
    for (line in lines) {
      val element = app[line.word]?.takeUnless { it is JsonNull } ?: continue
      when (val entry = entry(element, line, repository, isWatchBuild, downloadTemplate)) {
        is Entry.Ok -> found += entry.release
        is Entry.Bad -> if (firstProblem == null) firstProblem = "${line.word}: ${entry.reason}"
      }
    }
    val best = found.maxByOrNull { it.versionCode }
    return when {
      best != null -> WatchManifestResult.Found(best)
      firstProblem != null -> WatchManifestResult.Malformed(firstProblem)
      else -> WatchManifestResult.NotPublished
    }
  }

  private sealed interface Entry {
    data class Ok(val release: WatchRelease) : Entry
    data class Bad(val reason: String) : Entry
  }

  private fun entry(
    element: JsonElement,
    line: WatchChannel,
    repository: Pair<String, String>?,
    isWatchBuild: (Long) -> Boolean,
    template: String,
  ): Entry {
    val entry = element as? JsonObject ?: return Entry.Bad("entry")
    val version = entry.text("version")?.trim()?.takeIf { it.isNotEmpty() } ?: return Entry.Bad("version")
    val versionCode = entry.number("versionCode")?.takeIf { it > 0 } ?: return Entry.Bad("versionCode")
    if (!isWatchBuild(versionCode)) return Entry.Bad("not-a-watch-build")
    val size = entry.number("sizeBytes")?.takeIf { it in 1..WatchDeliveryLimits.MaxApkBytes } ?: return Entry.Bad("sizeBytes")
    val sha = entry.text("sha256")?.trim()?.takeIf(Sha256::isHex)?.lowercase() ?: return Entry.Bad("sha256")
    val explicit = entry.text("downloadUrl")?.trim()?.takeIf { it.isNotEmpty() }
    val url = if (explicit != null) {
      explicit
    } else {
      val tag = entry.text("releaseTag")?.trim().orEmpty()
      val asset = entry.text("apkAsset")?.trim().orEmpty()
      if (repository == null || tag.isEmpty() || asset.isEmpty()) return Entry.Bad("download")
      template.replace("{owner}", repository.first).replace("{repo}", repository.second)
        .replace("{tag}", tag).replace("{asset}", asset)
    }
    if (!url.startsWith("https://")) return Entry.Bad("downloadUrl")
    return Entry.Ok(
      WatchRelease(
        versionName = version,
        versionCode = versionCode,
        sizeBytes = size,
        sha256 = sha,
        downloadUrl = url,
        changelog = entry.text("changelog").orEmpty(),
        releaseDate = entry.text("releaseDate").orEmpty(),
        channel = line,
      ),
    )
  }

  private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content

  private fun JsonObject.number(key: String): Long? {
    val primitive = (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull } ?: return null
    return primitive.longOrNull ?: primitive.content.trim().toLongOrNull()
  }
}

/** Il risultato della lettura del documento, prima di leggerlo. */
public sealed interface WatchManifestFetch {
  public data class Body(val text: String) : WatchManifestFetch

  /** 404: il file non c'e' (nessuna release per l'orologio ancora). Non e' un guasto. */
  public data object NotFound : WatchManifestFetch
  public data class Failed(val reason: String) : WatchManifestFetch

  public companion object {
    /**
     * Vero per il messaggio con cui `EngineHttp.readText` dice 404 («Richiesta non riuscita (404).»). `engine-net` non
     * da' il codice in un'eccezione sua: si legge il testo (vedi android/STATO.md, API dell'engine che mancano).
     */
    public fun isNotFoundMessage(message: String?): Boolean = message?.contains("(404)") == true
  }
}

/** Chi legge il documento: [EngineHttpManifestFetcher] nell'app, una funzione nelle prove. */
public fun interface WatchManifestFetcher {
  public suspend fun fetch(url: String): WatchManifestFetch
}

/** La lettura con `EngineHttp` di `engine-net` (quello di `engine-update`): niente client HTTP proprio. */
public class EngineHttpManifestFetcher(private val http: EngineHttp) : WatchManifestFetcher {
  override suspend fun fetch(url: String): WatchManifestFetch = try {
    WatchManifestFetch.Body(http.readText(url))
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (error: Exception) {
    if (WatchManifestFetch.isNotFoundMessage(error.message)) {
      WatchManifestFetch.NotFound
    } else {
      WatchManifestFetch.Failed(error.javaClass.simpleName)
    }
  }
}

/** Il manifest delle build per l'orologio, a un indirizzo: la prima delle quattro parti della consegna. */
public class WatchManifestSource(
  private val fetcher: WatchManifestFetcher,
  public val url: String,
  private val expectedPackage: String,
  private val isWatchBuild: (Long) -> Boolean = { true },
) {
  /** La build da proporre sul [channel]. Non lancia, tranne la cancellazione. */
  public suspend fun latest(channel: WatchChannel): WatchManifestResult {
    val fetched = try {
      fetcher.fetch(url)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      WatchManifestFetch.Failed(error.javaClass.simpleName)
    }
    return when (fetched) {
      is WatchManifestFetch.Body -> WatchManifestParser.parse(fetched.text, channel, expectedPackage, isWatchBuild)
      WatchManifestFetch.NotFound -> WatchManifestResult.NotPublished
      is WatchManifestFetch.Failed -> WatchManifestResult.Unreachable(fetched.reason)
    }
  }
}
