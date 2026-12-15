package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearUris

/** Le schermate dell'app dell'orologio, ciascuna col suo deep-link di [SchoolWearUris]. */
enum class WearRoute(val uri: String) {
  Home(SchoolWearUris.Home),
  Schedule(SchoolWearUris.Schedule),
  Tasks(SchoolWearUris.Tasks),
  Grades(SchoolWearUris.Grades),
  Noticeboard(SchoolWearUris.Noticeboard),
  ;

  companion object {
    private const val Scheme = "classeviva-wear://"

    /**
     * La schermata di [uri] (`classeviva-wear://tasks`, anche con `/`, query o maiuscole), o `null` se non è un
     * deep-link dell'orologio. Non lancia mai: un indirizzo rotto non apre niente di strano.
     */
    fun parse(uri: String?): WearRoute? {
      val raw = uri?.trim()?.takeIf(String::isNotEmpty) ?: return null
      if (!raw.startsWith(Scheme, ignoreCase = true)) return null
      val host = raw.substring(Scheme.length)
        .substringBefore('?')
        .substringBefore('#')
        .substringBefore('/')
        .lowercase()
      if (host.isEmpty()) return null
      return entries.firstOrNull { it.uri.substring(Scheme.length) == host }
    }

    /** Come [parse], con [Home] quando l'indirizzo non dice niente. */
    fun fromUri(uri: String?): WearRoute = parse(uri) ?: Home
  }
}
