package dev.antigravity.classevivaexpressive

/**
 * La Scheda Materia (Wave 4): una pagina figlia, sopra la sezione da cui la si apre (Andamento,
 * un docente, un collegamento). Non e' una sezione della barra, quindi la barra si nasconde e
 * Indietro torna a chi l'ha aperta.
 */
internal const val SubjectRouteName = "subject/{subjectKey}"
internal const val SubjectRouteArgument = "subjectKey"

/** «Andamento»: l'analisi di medie e tendenze per materia, aperta da Altro o da un collegamento. */
internal const val AnalyticsRouteName = "analytics"

/** La rotta della Scheda Materia [subjectKey], con la chiave codificata come un solo segmento. */
internal fun subjectRoute(subjectKey: String): String = "subject/${encodeAppLinkArgument(subjectKey)}"

/**
 * La rotta da cui Aria legge il contesto di base quando la pagina non ne ha pubblicato uno suo.
 *
 * `AriaRouteContexts.forRoute` non conosce ancora la Scheda Materia ne' Andamento e le porterebbe
 * nel ripiego di Home («Oggi»): tutte e due parlano di voti e medie, quindi partono dal contesto Voti.
 */
internal fun ariaContextRoute(route: String?): String? = when (normalizeRoute(route)) {
  "subject", AnalyticsRouteName -> "grades"
  else -> route
}
