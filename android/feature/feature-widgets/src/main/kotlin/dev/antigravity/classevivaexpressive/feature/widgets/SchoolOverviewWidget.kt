package dev.antigravity.classevivaexpressive.feature.widgets

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.currentState
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.data.repository.observeSchoolDate
import dev.antigravity.classevivaexpressive.core.designsystem.theme.BrandAccent
import dev.antigravity.classevivaexpressive.core.designsystem.theme.shownEngineSettings
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SettingsRepository
import dev.antigravity.fluidengine.storage.EngineSharedAppearance
import dev.antigravity.fluidengine.widget.EngineWidgetActionButton
import dev.antigravity.fluidengine.widget.EngineWidgetGroup
import dev.antigravity.fluidengine.widget.EngineWidgetHairline
import dev.antigravity.fluidengine.widget.EngineWidgetHeader
import dev.antigravity.fluidengine.widget.EngineWidgetMessage
import dev.antigravity.fluidengine.widget.EngineWidgetMetrics
import dev.antigravity.fluidengine.widget.EngineWidgetPalette
import dev.antigravity.fluidengine.widget.EngineWidgetPill
import dev.antigravity.fluidengine.widget.EngineWidgetRow
import dev.antigravity.fluidengine.widget.EngineWidgetSurface
import dev.antigravity.fluidengine.widget.EngineWidgetTone
import dev.antigravity.fluidengine.widget.engineWidgetPalette
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

class SchoolOverviewWidget : GlanceAppWidget() {
  override val stateDefinition = PreferencesGlanceStateDefinition

  override val sizeMode: SizeMode = SizeMode.Exact

  override suspend fun provideGlance(context: Context, id: GlanceId) {
    val entryPoint = EntryPointAccessors.fromApplication(
      context.applicationContext,
      SchoolWidgetEntryPoint::class.java,
    )
    val auth = entryPoint.authRepository()
    val dashboard = entryPoint.dashboardRepository()
    val settings = entryPoint.settingsRepository()
    val initialPreferences = getAppWidgetState(context, PreferencesGlanceStateDefinition, id).toSchoolWidgetPreferences()
    val initial = observeWidgetPresentation(
      auth = auth,
      dashboard = dashboard,
      settings = settings,
      preferences = flowOf(initialPreferences),
      dates = flowOf(LocalDate.now()),
    ).first { it.content.loaded }

    val sharedAppearanceSource = withContext(Dispatchers.IO) {
      runCatching { EngineSharedAppearance.current() }.getOrNull()
    }
    provideContent {
      // updateAll does not restart provideGlance during an active Glance session. Widget state,
      // school data, account admission, appearance and calendar must all stay observable here.
      val preferences = rememberUpdatedState(currentState<Preferences>().toSchoolWidgetPreferences())
      val presentations = remember(auth, dashboard, settings) {
        observeWidgetPresentation(
          auth,
          dashboard,
          settings,
          preferences = snapshotFlow { preferences.value },
          dates = observeSchoolDate(),
        )
      }
      val presentation by presentations.collectAsState(initial)
      val sharedAppearanceFlow = remember(context, sharedAppearanceSource) {
        sharedAppearanceSource?.layer(context) ?: flowOf(null)
      }
      val sharedAppearance by sharedAppearanceFlow.collectAsState(initial = null)
      val model = presentation.model(auth)
      val lessonBoundary = model.currentLessonLine?.validUntil
      LaunchedEffect(lessonBoundary, presentation.today) {
        if (lessonBoundary != null) {
          runCatching {
            WidgetCalendarWorker.enqueueAt(context, LocalDateTime.of(presentation.today, lessonBoundary))
          }
        }
      }
      SchoolOverviewWidgetContent(
        context = context,
        model = model,
        palette = engineWidgetPalette(
          context = context,
          settings = presentation.settings.shownEngineSettings(sharedAppearance),
          brand = BrandAccent,
        ),
      )
    }
  }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SchoolWidgetEntryPoint {
  fun dashboardRepository(): DashboardRepository
  fun authRepository(): AuthRepository
  fun settingsRepository(): SettingsRepository
}

/**
 * Riepilogo scuola sulla schermata Home costruito integralmente sui componenti e sulla palette
 * ufficiale di `:engine-widget` (incluse coppie giorno/notte, arancio F8.40, layout `stacked` per
 * le celle 2×2 strette, budget sensibile al `fontScale` e doppia colonna su tablet).
 */
@Composable
private fun SchoolOverviewWidgetContent(
  context: Context,
  model: SchoolWidgetModel,
  palette: EngineWidgetPalette,
) {
  val counters = model.counters(palette)
  val layout = resolveWidgetLayout(
    size = LocalSize.current,
    hasCounters = counters.isNotEmpty(),
    fontScale = context.resources.configuration.fontScale,
  )

  EngineWidgetSurface(
    palette = palette,
    layout = layout.engine,
    onClick = launchAction(context, WidgetDeepLinks.home()),
  ) {
    EngineWidgetHeader(
      title = model.header,
      palette = palette,
      layout = layout.engine,
      subtitle = model.syncLabel,
      subtitleIsWarning = model.syncWarning,
      trailing = {
        EngineWidgetActionButton(
          icon = R.drawable.ic_widget_refresh,
          contentDescription = "Aggiorna",
          action = actionRunCallback<RefreshWidgetAction>(),
          palette = palette,
          layout = layout.engine,
        )
      },
    )
    Spacer(GlanceModifier.height(EngineWidgetMetrics.Gap))
    when (model.status) {
      WidgetStatus.LOGGED_OUT -> EngineWidgetMessage(
        message = model.emptyMessage,
        palette = palette,
        layout = layout.engine,
        icon = R.drawable.ic_widget_alert,
        tone = palette.primaryTone,
        detail = model.lastRefreshError.takeIf { it.isNotBlank() && !layout.compact },
      )
      WidgetStatus.EMPTY -> EngineWidgetMessage(
        message = model.emptyMessageFor(layout.compact),
        palette = palette,
        layout = layout.engine,
        icon = if (model.showsStaleMessage(layout.compact)) R.drawable.ic_widget_alert else R.drawable.ic_widget_event,
        tone = if (model.showsStaleMessage(layout.compact)) palette.warningTone else palette.successTone,
        detail = model.lastRefreshError.takeIf { it.isNotBlank() && !layout.compact },
      )
      WidgetStatus.CONTENT -> {
        val columns = planWidgetRows(
          model = model,
          rowLimit = layout.rowLimit,
          columns = layout.columns,
          hasFooter = layout.showCounters,
        )
        when {
          columns.isEmpty() -> EngineWidgetMessage(
            message = "Nessun impegno in arrivo",
            palette = palette,
            layout = layout.engine,
            icon = R.drawable.ic_widget_event,
            tone = palette.successTone,
          )
          columns.size > 1 -> {
            // In ordine di lettura per colonne: lezione e impegni a sinistra, novita' a destra.
            Row(modifier = GlanceModifier.fillMaxWidth()) {
              columns.forEachIndexed { index, column ->
                if (index > 0) Spacer(GlanceModifier.width(EngineWidgetMetrics.Gap))
                Box(modifier = GlanceModifier.defaultWeight()) {
                  WidgetRowGroup(context = context, items = column, palette = palette, layout = layout)
                }
              }
            }
          }
          else -> WidgetRowGroup(context = context, items = columns.single(), palette = palette, layout = layout)
        }
        if (layout.showCounters) {
          Spacer(GlanceModifier.height(EngineWidgetMetrics.Gap))
          CounterRow(context = context, counters = counters, layout = layout)
        }
      }
    }
  }
}

@Composable
private fun WidgetRowGroup(
  context: Context,
  items: List<WidgetRowItem>,
  palette: EngineWidgetPalette,
  layout: WidgetLayout,
) {
  EngineWidgetGroup(palette = palette) {
    items.forEachIndexed { index, item ->
      if (index > 0) {
        EngineWidgetHairline(palette = palette, layout = layout.engine)
      }
      EngineWidgetRow(
        title = if (layout.compactStackedRow) item.foldedTitle else item.title,
        palette = palette,
        layout = layout.engine,
        icon = item.kind.iconRes(),
        tone = palette.toneFor(item.kind),
        subtitle = item.subtitle,
        trailing = item.trailing.takeUnless { layout.compactStackedRow },
        onClick = launchAction(context, item.deepLink),
      )
    }
  }
}

@Composable
private fun CounterRow(
  context: Context,
  counters: List<WidgetCounter>,
  layout: WidgetLayout,
) {
  Row(modifier = GlanceModifier.fillMaxWidth()) {
    counters.forEachIndexed { index, counter ->
      if (index > 0) {
        Spacer(GlanceModifier.width(EngineWidgetMetrics.Gap))
      }
      EngineWidgetPill(
        value = counter.value.toString(),
        label = counter.label,
        tone = counter.tone,
        compact = layout.compact,
        modifier = GlanceModifier
          .defaultWeight()
          .clickable(launchAction(context, counter.deepLink)),
      )
    }
  }
}

private data class WidgetCounter(
  val label: String,
  val value: Int,
  val tone: EngineWidgetTone,
  val deepLink: String,
)

private fun EngineWidgetPalette.toneFor(kind: WidgetRowKind): EngineWidgetTone = when (kind) {
  WidgetRowKind.LESSON_NOW -> primaryTone
  WidgetRowKind.LESSON_NEXT -> neutralTone
  WidgetRowKind.HOMEWORK -> warningTone
  WidgetRowKind.ASSESSMENT -> dangerTone
  WidgetRowKind.EVENT -> successTone
  WidgetRowKind.GRADE -> primaryTone
  WidgetRowKind.COMMUNICATION -> secondaryTone
  WidgetRowKind.ABSENCE -> dangerTone
}

/**
 * Un contatore compare solo quando ha qualcosa da segnalare: una pillola "0 Voti" sprecherebbe una
 * riga in un widget piccolo, e il budget di layout restituisce quello spazio all'elenco.
 */
private fun SchoolWidgetModel.counters(palette: EngineWidgetPalette): List<WidgetCounter> = buildList {
  if (status != WidgetStatus.CONTENT) return@buildList
  if (unseenGradeCount > 0) {
    add(
      WidgetCounter(
        label = "Voti",
        value = unseenGradeCount,
        tone = palette.primaryTone,
        deepLink = WidgetDeepLinks.grades(),
      ),
    )
  }
  if (unreadCommunicationCount > 0) {
    add(
      WidgetCounter(
        label = "Bacheca",
        value = unreadCommunicationCount,
        tone = palette.secondaryTone,
        deepLink = WidgetDeepLinks.communications(),
      ),
    )
  }
}

private fun WidgetRowKind.iconRes(): Int = when (this) {
  WidgetRowKind.LESSON_NOW,
  WidgetRowKind.LESSON_NEXT,
  -> R.drawable.ic_widget_lesson
  WidgetRowKind.HOMEWORK -> R.drawable.ic_widget_homework
  WidgetRowKind.ASSESSMENT -> R.drawable.ic_widget_assessment
  WidgetRowKind.EVENT -> R.drawable.ic_widget_event
  WidgetRowKind.GRADE -> R.drawable.ic_widget_grade
  WidgetRowKind.COMMUNICATION -> R.drawable.ic_widget_message
  WidgetRowKind.ABSENCE -> R.drawable.ic_widget_alert
}

private fun launchAction(context: Context, uri: String) = actionStartActivity(
  context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
    action = Intent.ACTION_VIEW
    data = Uri.parse(uri)
    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
  } ?: Intent(Intent.ACTION_VIEW, Uri.parse(uri)),
)
