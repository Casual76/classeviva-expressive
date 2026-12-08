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
