package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import dev.antigravity.fluidengine.ui.fluid.FluidSectionAnchor

internal data class ArchiveMonthSection<T>(
  val key: String,
  val label: String,
  val items: List<T>,
)

/** Groups an archive without changing the repository order, while keeping stable month identities. */
internal fun <T> archiveMonthSections(
  items: List<T>,
  dateOf: (T) -> String,
  locale: Locale = Locale.forLanguageTag("it-IT"),
): List<ArchiveMonthSection<T>> {
  if (items.isEmpty()) return emptyList()

  val buckets = linkedMapOf<YearMonth?, MutableList<T>>()
  items.forEach { item ->
    val month = dateOf(item).toArchiveLocalDate()?.let(YearMonth::from)
    buckets.getOrPut(month) { mutableListOf() }.add(item)
  }

  val monthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", locale)
  return buckets.map { (month, values) ->
    ArchiveMonthSection(
      key = month?.toString() ?: "unknown-date",
      label = month
        ?.format(monthFormatter)
        ?.replaceFirstChar { first ->
          if (first.isLowerCase()) first.titlecase(locale) else first.toString()
        }
        ?: "Senza data",
      items = values,
    )
  }
}

private fun String.toArchiveLocalDate(): LocalDate? {
  val candidate = trim().take(10)
  return runCatching { LocalDate.parse(candidate) }.getOrNull()
}

/**
 * LazyColumn indices include FluidScreen's title and the static controls above the archive: the
 * Circolari/Note tabs and the single row of filter chips (plus the sync notice when there is one).
 */
internal fun communicationSectionAnchors(
  sections: List<ArchiveMonthSection<Communication>>,
  includeUnreadAnchor: Boolean,
  groupSize: Int = 1,
  includeSyncNotice: Boolean = false,
): List<FluidSectionAnchor> {
  var itemIndex = 3 + (if (includeSyncNotice) 1 else 0)
  var unreadAdded = false
  val anchors = buildList {
    sections.forEach { section ->
      add(FluidSectionAnchor("month:${section.key}", section.label, itemIndex))
      if (includeUnreadAnchor && !unreadAdded) {
        val firstUnreadIndex = section.items.indexOfFirst { !it.read }
        if (firstUnreadIndex >= 0) {
          add(
            FluidSectionAnchor(
              key = "unread",
              label = "Non lette",
              itemIndex = itemIndex + 1 + firstUnreadIndex / groupSize,
            ),
          )
          unreadAdded = true
        }
      }
      itemIndex += 1 + archiveGroupCount(section.items.size, groupSize)
    }
  }
  return anchors.sortedBy(FluidSectionAnchor::itemIndex)
}

/** Title, tabs and — when there are notes — the summary row that doubles as the filter. */
internal fun noteSectionAnchors(
  sections: List<ArchiveMonthSection<Note>>,
  groupSize: Int = 1,
  includeSyncNotice: Boolean = false,
  includeSummaryRow: Boolean = true,
): List<FluidSectionAnchor> {
  var itemIndex = 2 + (if (includeSyncNotice) 1 else 0) + (if (includeSummaryRow) 1 else 0)
  return sections.map { section ->
    FluidSectionAnchor(
      key = "month:${section.key}",
      label = section.label,
      itemIndex = itemIndex,
    ).also {
      itemIndex += 1 + archiveGroupCount(section.items.size, groupSize)
    }
  }
}

private fun archiveGroupCount(itemCount: Int, groupSize: Int): Int =
  (itemCount + groupSize - 1) / groupSize
