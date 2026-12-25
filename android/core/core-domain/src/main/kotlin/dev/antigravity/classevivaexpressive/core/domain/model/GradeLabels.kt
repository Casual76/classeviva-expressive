package dev.antigravity.classevivaexpressive.core.domain.model

private val DecimalGradeLabel = Regex("^\\d+\\.\\d+$")

/** «7.75» diventa «7,75». Quello che ha scritto il docente («8-», «7½», «NC») resta com'e'. */
fun readableGradeLabel(label: String): String =
  label.trim().let { if (DecimalGradeLabel.matches(it)) it.replace('.', ',') else it }
