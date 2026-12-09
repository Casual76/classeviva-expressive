package dev.antigravity.classevivaexpressive.wear.delivery.phone

/**
 * Un'opera di terze parti che questo modulo porta nell'APK del telefono. L'app la mostra nei suoi crediti (in Classeviva
 * diventa un `FluidLicense` nella sezione «Licenze»): il modulo non dipende da `engine-ui`.
 */
public data class WatchDeliveryNotice(
  val name: String,
  val author: String,
  val licence: String,
  val url: String,
  /** Cosa fa nell'app, in una riga. */
  val role: String,
)

/** Le librerie della prima installazione via debug wireless (`adb/`), in italiano. */
public val WatchDeliveryNoticesItalian: List<WatchDeliveryNotice> = listOf(
  WatchDeliveryNotice(
    name = "libadb-android",
    author = "Muntashir Al-Islam",
    // Fonte: il README («Dual licensed under the terms of GPL-3.0-or-later or Apache-2.0») e i file COPYING e LICENSES
    // del repository.
    licence = "GPL-3.0-or-later oppure Apache-2.0, a scelta (qui sotto GPL-3.0; fonte: README, COPYING e LICENSES del repository)",
    url = "https://github.com/MuntashirAkon/libadb-android",
    role = "Parla col debug wireless dell'orologio per la prima installazione dell'app.",
  ),
  WatchDeliveryNotice(
    name = "SPAKE2-Java",
    author = "Muntashir Al-Islam",
    licence = "LGPL-3.0 (Ed25519 da EdDSA-Java, CC0; parte nativa da BoringSSL, Apache-2.0)",
    url = "https://github.com/MuntashirAkon/spake2-java",
    role = "L'abbinamento col codice a sei cifre mostrato dall'orologio.",
  ),
  WatchDeliveryNotice(
    name = "Conscrypt",
    author = "The Android Open Source Project",
    licence = "Apache-2.0 (costruito su BoringSSL, Apache-2.0)",
    url = "https://github.com/google/conscrypt",
    role = "Il TLS 1.3 del debug wireless di Wear OS.",
  ),
  WatchDeliveryNotice(
    name = "Bouncy Castle",
    author = "The Legion of the Bouncy Castle Inc.",
    licence = "MIT (Bouncy Castle Licence)",
    url = "https://www.bouncycastle.org/",
    role = "La chiave e il certificato del telefono come host ADB.",
  ),
)
