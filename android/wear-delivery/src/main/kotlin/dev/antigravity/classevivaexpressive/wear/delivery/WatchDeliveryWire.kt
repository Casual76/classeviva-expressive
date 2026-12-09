package dev.antigravity.classevivaexpressive.wear.delivery

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Le parole che telefono e orologio si scambiano per la consegna: un messaggio JSON per volta sul MessageClient del Data
 * Layer, agli indirizzi di [WatchDeliveryPaths], e l'APK sul ChannelClient. Valori con un default e fasi come parole (non
 * enum): un campo o una fase nuovi non fanno fallire la lettura di chi non li conosce, e un'offerta e' il messaggio che
 * deve passare sempre.
 */

/** L'orologio che dice chi e': lo manda all'avvio, dopo un aggiornamento e quando il telefono lo chiede. */
@Serializable
public data class WatchHello(
  val versionName: String,
  val versionCode: Long,
  /** Se l'app puo' installare pacchetti (`REQUEST_INSTALL_PACKAGES`, che su Wear OS si concede solo con adb). */
  val canInstallPackages: Boolean = false,
  /** Se sull'orologio gli aggiornamenti automatici sono accesi. */
  val autoUpdate: Boolean = true,
  val sdkInt: Int = 0,
)

/** Il telefono che offre una build: l'orologio risponde con uno [WatchInstallStatus] (`accept` o `decline`). */
@Serializable
public data class WatchApkOffer(
  val versionName: String,
  val versionCode: Long,
  val sizeBytes: Long,
  val sha256: String,
  /** Vero se la persona l'ha chiesta sul telefono; falso per un aggiornamento automatico. */
  val requestedByUser: Boolean = false,
  /** Le note, gia' accorciate per lo schermo piccolo ([WatchDeliveryText.shorten]). */
  val changelog: String = "",
  val channel: String = "stable",
)

/** Dove e' arrivata l'installazione sull'orologio. [phase] e' una di [WatchInstallPhase]; [reason] una parola breve. */
@Serializable
public data class WatchInstallStatus(
  val phase: String,
  val versionCode: Long = 0,
  val versionName: String = "",
  /** 0..1 durante la ricezione. */
  val progress: Float = 0f,
  val reason: String? = null,
)

/** Le fasi di [WatchInstallStatus]. */
public object WatchInstallPhase {
  /** L'orologio vuole l'APK: il telefono apre il canale. */
  public const val Accept: String = "accept"

  /** Non adesso, col motivo (gia' aggiornato, aggiornamenti automatici spenti, occupato, piu' vecchia). */
  public const val Decline: String = "decline"
  public const val Receiving: String = "receiving"

  /** Verificato e consegnato a PackageInstaller. */
  public const val Installing: String = "installing"

  /** Android chiede una conferma sull'orologio. */
  public const val AwaitingConfirmation: String = "awaiting-confirmation"
  public const val Installed: String = "installed"
  public const val Failed: String = "failed"
}

public object WatchDeliveryCodec {
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    isLenient = true
  }

  public fun encode(hello: WatchHello): ByteArray = encode(WatchHello.serializer(), hello)
  public fun encode(offer: WatchApkOffer): ByteArray = encode(WatchApkOffer.serializer(), offer)
  public fun encode(status: WatchInstallStatus): ByteArray = encode(WatchInstallStatus.serializer(), status)

  public fun decodeHello(bytes: ByteArray): WatchHello? = decode(WatchHello.serializer(), bytes)
  public fun decodeOffer(bytes: ByteArray): WatchApkOffer? = decode(WatchApkOffer.serializer(), bytes)
  public fun decodeStatus(bytes: ByteArray): WatchInstallStatus? = decode(WatchInstallStatus.serializer(), bytes)

  /** Per salvare uno stato nelle preferenze. */
  public fun statusToText(status: WatchInstallStatus): String = json.encodeToString(WatchInstallStatus.serializer(), status)
  public fun statusFromText(text: String?): WatchInstallStatus? =
    text?.let { runCatching { json.decodeFromString(WatchInstallStatus.serializer(), it) }.getOrNull() }

  public fun offerToText(offer: WatchApkOffer): String = json.encodeToString(WatchApkOffer.serializer(), offer)
  public fun offerFromText(text: String?): WatchApkOffer? =
    text?.let { runCatching { json.decodeFromString(WatchApkOffer.serializer(), it) }.getOrNull() }

  public fun helloToText(hello: WatchHello): String = json.encodeToString(WatchHello.serializer(), hello)
  public fun helloFromText(text: String?): WatchHello? =
    text?.let { runCatching { json.decodeFromString(WatchHello.serializer(), it) }.getOrNull() }

  private fun <T> encode(serializer: KSerializer<T>, value: T): ByteArray =
    json.encodeToString(serializer, value).toByteArray(Charsets.UTF_8)

  private fun <T> decode(serializer: KSerializer<T>, bytes: ByteArray): T? =
    runCatching { json.decodeFromString(serializer, bytes.toString(Charsets.UTF_8)) }.getOrNull()
}

/**
 * Gli indirizzi del Data Layer della consegna. Li sceglie l'app (un prefisso suo: il modulo non sa come si chiama), e
 * vanno anche nei filtri dei servizi del Data Layer nei due manifest (`MESSAGE_RECEIVED` e `CHANNEL_EVENT`).
 */
public data class WatchDeliveryPaths(
  /** Orologio -> telefono: [WatchHello]. */
  val hello: String,
  /** Telefono -> orologio: «dimmi chi sei» (vuoto). */
  val helloRequest: String,
  /** Telefono -> orologio: [WatchApkOffer]. */
  val offer: String,
  /** Orologio -> telefono: [WatchInstallStatus]. */
  val status: String,
  /** Il canale dell'APK, dal telefono all'orologio. */
  val apk: String,
) {
  val all: List<String> get() = listOf(hello, helloRequest, offer, status, apk)

  public companion object {
    public fun under(prefix: String): WatchDeliveryPaths {
      val root = prefix.trimEnd('/')
      return WatchDeliveryPaths(
        hello = "$root/hello",
        helloRequest = "$root/hello-request",
        offer = "$root/offer",
        status = "$root/status",
        apk = "$root/apk",
      )
    }
  }
}

public object WatchDeliveryText {
  /** Quanto delle note arriva all'orologio: schermo piccolo, canale stretto. */
  public const val WatchChangelogChars: Int = 600

  /** [text] senza spazi ai bordi, tagliato a [maxChars] caratteri con «…» quando e' piu' lungo. */
  public fun shorten(text: String, maxChars: Int): String {
    val trimmed = text.trim()
    if (trimmed.length <= maxChars) return trimmed
    return trimmed.take((maxChars - 1).coerceAtLeast(0)).trimEnd() + "…"
  }
}
