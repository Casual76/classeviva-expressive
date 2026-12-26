package dev.antigravity.classevivaexpressive.feature.absences

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PaintedChips
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.icons.AttachFile
import dev.antigravity.fluidengine.ui.fluid.icons.Checklist
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MenuBook
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge

// ─── Giustificazione ──────────────────────────────────────────────────────

/**
 * Il foglio della giustificazione: cinque motivi rapidi, la motivazione modificabile e, se serve, il certificato.
 * Lo stesso foglio giustifica una registrazione o tutte quelle giustificabili insieme.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JustificationSheetContent(
  target: JustificationTarget,
  attachment: PickedAttachment?,
  attachmentError: String?,
  isReadingAttachment: Boolean,
  error: String?,
  isSubmitting: Boolean,
  onClearError: () -> Unit,
  onRefresh: () -> Unit,
  onPickAttachment: () -> Unit,
  onRemoveAttachment: () -> Unit,
  onDismiss: () -> Unit,
  submitModifier: Modifier,
  onReasonChange: (String) -> Unit,
  onSubmit: () -> Unit,
) {
  val reason = target.reason
  val updateReason: (String) -> Unit = {
    onReasonChange(it)
    if (error != null) onClearError()
  }

  Column(
    modifier = Modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Text(
      text = justificationSummary(target),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      JustificationReasonPresets.forEach { preset ->
        PaintedChips {
          FluidChip(
            label = preset,
            selected = reason == preset,
            onClick = { updateReason(if (reason == preset) "" else preset) },
            enabled = !isSubmitting,
          )
        }
      }
    }
    FluidTextField(
      value = reason,
      onValueChange = updateReason,
      modifier = Modifier.fillMaxWidth(),
      label = "Motivazione",
      enabled = !isSubmitting,
      isError = error != null,
      supportingText = error,
      singleLine = false,
      minLines = 3,
      showClearButton = true,
      clearDroplet = true,
      glass = false,
    )
    if (attachment == null) {
      FluidButton(
        text = "Allega certificato",
        onClick = onPickAttachment,
        style = FluidButtonStyle.Tinted,
        enabled = !isSubmitting && !isReadingAttachment,
        leading = { FluidIcon(imageVector = FluidIcons.AttachFile, contentDescription = null) },
      )
    } else {
      FluidListGroup {
        FluidListRow(
          title = attachment.fileName,
          subtitle = attachmentSizeLabel(attachment.sizeBytes),
          leading = { FluidIcon(imageVector = FluidIcons.AttachFile, contentDescription = null) },
          badge = {
            FluidButton(
              text = "Rimuovi",
              onClick = onRemoveAttachment,
              style = FluidButtonStyle.Plain,
              size = FluidButtonSize.Small,
              enabled = !isSubmitting,
            )
          },
          disclosure = false,
          titleMaxLines = 1,
        )
      }
    }
    if (attachmentError != null) {
      Text(
        text = attachmentError,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
      )
    }
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
      FluidButton(
        text = "Annulla",
        onClick = onDismiss,
        style = FluidButtonStyle.Plain,
        enabled = !isSubmitting,
      )
      val site = target.site
      if (site != null) {
        val context = LocalContext.current
        val allowLeaving = LocalAllowAppLeaving.current
        FluidButton(text = "Completa sul sito", onClick = {
          allowLeaving()
          runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(site))) }
        })
      } else if (target.blocked && !isSubmitting) {
        FluidButton(text = "Aggiorna le assenze", onClick = onRefresh)
      } else FluidDropletActionButton(
        label = if (target.isBatch) "Invia (${target.absences.size})" else "Invia",
        pendingLabel = "Invio…",
        errorLabel = "Invia",
        icon = FluidIcons.Send,
        state = when {
          isSubmitting -> FluidActionState.Working()
          error != null -> FluidActionState.Failed
          else -> FluidActionState.Idle
        },
        enabled = !isReadingAttachment,
        onClick = onSubmit,
        modifier = submitModifier,
        style = FluidGlassButtonStyle.Prominent,
      )
    }
  }
}

// ─── Dettaglio e «Cosa ho perso» ──────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AbsenceDetailContent(
  absence: AbsenceRecord,
  missed: MissedDay?,
  onJustify: (() -> Unit)?,
  onClose: () -> Unit,
) {
  Column(
    modifier = Modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(text = absenceDetailTitle(absence), style = MaterialTheme.typography.titleLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
      FluidStatusBadge(label = absenceStatusLabel(absence), tone = absenceTone(absence))
      Text(
        text = absence.date.toRowDate(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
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

    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
      FluidButton(text = "Chiudi", onClick = onClose, style = FluidButtonStyle.Plain)
      if (onJustify != null) {
        FluidButton(text = "Giustifica", onClick = onJustify, style = FluidButtonStyle.Filled)
      }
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

// ─── Certificato ──────────────────────────────────────────────────────────

/**
 * Legge il file scelto: nome e tipo dal sistema, i byte con un tetto. Un file dichiarato troppo grande si scarta
 * prima di aprirlo; uno che non dichiara la sua misura si ferma al primo byte oltre il limite.
 */
internal fun readCertificate(context: Context, uri: Uri): Result<PickedAttachment> = runCatching {
  val resolver = context.contentResolver
  var name: String? = null
  var declaredSize: Long? = null
  resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
    if (cursor.moveToFirst()) {
      val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
      if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
      val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
      if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) declaredSize = cursor.getLong(sizeIndex)
    }
  }
  val size = declaredSize
  if (size != null && size > MaxAttachmentBytes) throw AttachmentTooLargeException()
  val bytes = resolver.openInputStream(uri)?.use { readBounded(it) }
    ?: throw java.io.IOException("Non riesco a leggere il file scelto.")
  if (bytes.isEmpty()) throw java.io.IOException("Il file scelto è vuoto.")
  PickedAttachment(
    fileName = name?.takeIf(String::isNotBlank) ?: "certificato",
    mimeType = resolver.getType(uri),
    bytes = bytes,
  )
}
