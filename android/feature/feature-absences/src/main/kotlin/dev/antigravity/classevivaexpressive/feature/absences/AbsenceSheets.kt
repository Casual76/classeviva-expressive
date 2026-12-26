package dev.antigravity.classevivaexpressive.feature.absences

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.icons.Checklist
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MenuBook
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge

// ─── Dettaglio e «Cosa ho perso» ──────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AbsenceDetailContent(
  absence: AbsenceRecord,
  missed: MissedDay?,
  /** Per una registrazione da giustificare. */
  onOpenSite: (() -> Unit)?,
  onClose: () -> Unit,
) {
  FluidSheetScaffold(
    title = absenceDetailTitle(absence),
    actions = {
      if (onOpenSite != null) {
        FluidButton(text = "Apri il sito", onClick = onOpenSite, style = FluidButtonStyle.Filled, fillWidth = true)
      }
      FluidButton(text = "Chiudi", onClick = onClose, style = FluidButtonStyle.Plain, fillWidth = true)
    },
  ) {
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
      itemVerticalAlignment = Alignment.CenterVertically,
    ) {
      FluidStatusBadge(label = absenceStatusLabel(absence), tone = absenceTone(absence))
      Text(
        text = absence.date.toRowDate(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    // La prima riga e' lo stato, gia' nella pillola.
    absenceDetailLines(absence).drop(1).forEach { line ->
      Text(text = line, style = MaterialTheme.typography.bodyLarge)
    }

    if (missed != null && !missed.isEmpty) {
      FluidSectionHeader("Cosa ho perso quel giorno")
      if (missed.lessons.isNotEmpty()) {
        MissedGroup(title = "Lezioni") {
          missed.lessons.forEachIndexed { index, lesson ->
            if (index > 0) FluidListDivider()
            FluidListRow(
              title = lesson.subject.asReadableSubject(),
              subtitle = lesson.topic ?: "Argomento non indicato",
              meta = lesson.time.take(5).takeIf(String::isNotBlank),
              leading = { FluidIcon(imageVector = FluidIcons.MenuBook, contentDescription = null) },
              disclosure = false,
            )
          }
        }
      }
      if (missed.homeworks.isNotEmpty()) {
        MissedGroup(title = "Compiti assegnati") {
          missed.homeworks.forEachIndexed { index, homework ->
            if (index > 0) FluidListDivider()
            FluidListRow(
              title = homework.subject.asReadableSubject().ifBlank { "Compito" },
              subtitle = homework.description,
              meta = "Per il ${homework.dueDate.toReadableDate()}",
              leading = { FluidIcon(imageVector = FluidIcons.Checklist, contentDescription = null) },
              disclosure = false,
              subtitleMaxLines = 3,
            )
          }
        }
      }
      if (missed.materials.isNotEmpty()) {
        MissedGroup(title = "Materiali condivisi") {
          missed.materials.forEachIndexed { index, material ->
            if (index > 0) FluidListDivider()
            FluidListRow(
              title = material.title,
              subtitle = listOf(material.teacherName, material.folderName)
                .filter(String::isNotBlank)
                .joinToString(" · "),
              leading = { FluidIcon(imageVector = FluidIcons.Folder, contentDescription = null) },
              disclosure = false,
              titleMaxLines = 2,
            )
          }
        }
      }
    } else if (missed != null) {
      FluidSectionFootnote("Per quel giorno non ho lezioni, compiti o materiali salvati.")
    }
  }
}

@Composable
private fun MissedGroup(title: String, content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FluidListGroup { content() }
  }
}
