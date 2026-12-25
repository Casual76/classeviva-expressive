package dev.antigravity.classevivaexpressive.core.domain.math

import java.util.Locale

/** Una media com'e' scritta nelle pagine: due decimali e la virgola, qualunque lingua abbia il telefono. */
fun formatAverage(value: Double): String = String.format(Locale.ITALIAN, "%.2f", value)
