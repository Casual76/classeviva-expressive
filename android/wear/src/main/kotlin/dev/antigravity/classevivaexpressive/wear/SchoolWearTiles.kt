package dev.antigravity.classevivaexpressive.wear

import android.content.ComponentName
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders.TEXT_ALIGN_CENTER
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.layout.box
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.fluidengine.wear.tiles.FluidTileAction
import dev.antigravity.fluidengine.wear.tiles.FluidTileContent
import dev.antigravity.fluidengine.wear.tiles.FluidTileService
import dev.antigravity.fluidengine.wear.tiles.fluidTile
import dev.antigravity.fluidengine.wear.tiles.fluidTileColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * La Tile di uno stato del telefono ([key]) col marchio di Classeviva. Come `FluidStatusTileService` dell'engine, ma il
 * tasto «Apri» e il tocco sulla Tile aprono [MainActivity]: il `ComponentName` vuole il `packageName` vero, che c'è
 * solo a servizio avviato (e cambia con `-PreleaseApplicationId`), quindi si costruisce qui e non nel costruttore.
 *
 * Il tocco sulla Tile porta anche la schermata da aprire ([route], o l'`openUri` dello stato se il telefono ne ha
 * messo uno); il tasto apre sempre la sezione della Tile.
 */
abstract class SchoolStatusTileService(
  private val key: String,
  private val route: WearRoute,
  private val section: String,
) : Material3TileService(allowDynamicTheme = false, defaultColorScheme = fluidTileColors(ClassevivaWearBrand).scheme) {

  override suspend fun MaterialScope.tileResponse(requestParams: RequestBuilders.TileRequest): TileBuilders.Tile {
    val content = schoolContent()
    val colors = fluidTileColors(ClassevivaWearBrand)
    // Il disco R38 è per orari e date. Senza un valore mostriamo la frase a tutta larghezza.
    val layout = if (content.value.isNotEmpty()) fluidTile(content, colors) else {
      val action = requireNotNull(content.action)
      val message = requireNotNull(content.detail)
      val page = primaryLayout(
        titleSlot = { text(section.layoutString, typography = Typography.TITLE_SMALL, color = colors.secondary) },
        mainSlot = {
          text(message.layoutString, typography = Typography.TITLE_MEDIUM, color = colors.onDisc,
            maxLines = 3, alignment = TEXT_ALIGN_CENTER)
        },
        bottomSlot = {
          textEdgeButton(
            onClick = ModifiersBuilders.Clickable.Builder().setId(action.id).setOnClick(action.toAction()).build(),
            labelContent = { text(action.label.layoutString) },
          )
        },
        onClick = ModifiersBuilders.Clickable.Builder().setId(key).setOnClick(requireNotNull(content.onClick)).build(),
      )
      box(page, width = expand(), height = expand(), modifier = LayoutModifier.contentDescription("$section. $message"))
    }
    return TileBuilders.Tile.Builder()
      .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout))
      .setFreshnessIntervalMillis(FluidTileService.DefaultFreshnessMillis)
      .build()
  }

  private suspend fun schoolContent(): FluidTileContent {
    val activity = ComponentName(this, MainActivity::class.java)
    val action = FluidTileAction(label = OpenLabel, launch = tileTarget(activity, route), id = "$key-open")
    val now = System.currentTimeMillis()
    val snapshot = withContext(Dispatchers.IO) {
      val archive = WatchBridge(this@SchoolStatusTileService).archiveForSurface()
      archive.snapshot(archive.sync.statuses.statuses.value, now)
    }
    val lesson = key == SchoolWearKeys.Lesson
    val fallback = FluidTileContent(section, "", action = action, onClick = launchAction(activity, route))
    if (lesson && snapshot.staleSchedule(now)) return fallback.copy(detail = StaleSchedule)
    val status = (if (lesson) snapshot.lesson else snapshot.nextUp)
      ?.takeUnless { it.value == "—" || (!lesson && it.value == "0") }
      ?: return fallback.copy(
        detail = when {
          snapshot.signedOut -> "Accedi sul telefono"
          lesson && (snapshot.schedule != null || snapshot.lesson != null) -> "Nessuna lezione"
          !lesson && (snapshot.tasks != null || snapshot.nextUp != null) -> "Niente in scadenza"
          else -> WaitingDetail
        },
      )
    val target = WearRoute.parse(status.openUri) ?: route
    val display = if (lesson && snapshot.schedule?.date != null) {
      val schedule = snapshot.schedule
      val day = schedule.dayLabel.takeUnless { it == "Oggi" }
      val label = when {
        schedule.currentLessonEndMillis != null -> "Fino alle"
        day != null -> "$day alle"
        else -> "Alle"
      }
      // Il carattere numerale di Fluid tronca HH:mm nel disco da 192 dp. Due spazi
      // fini attivano il carattere compatto anche per le ore con minuti diversi da zero.
      val detail = day?.let { status.detail?.removePrefix(it)?.removePrefix(" · ") } ?: status.detail
      status.copy(
        title = label,
        value = "\u2009${status.value}\u2009",
        detail = listOfNotNull(status.title, detail?.takeIf(String::isNotEmpty)).joinToString(" · "),
      )
    } else if (!lesson && snapshot.tasks != null) {
      val task = snapshot.tasks.items.firstOrNull { !it.done }
      val date = task?.dueDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
      val value = when {
        date != null && status.value !in listOf("Oggi", "Domani") -> date.format(ShortDate)
        else -> status.value
      }
      status.copy(
        value = if (value.length < 6) "\u2009$value\u2009" else value,
        title = task?.subject?.takeIf(String::isNotBlank) ?: status.title,
        detail = task?.let(WearStateMapper::tileTaskText) ?: status.detail,
      )
    } else status
    return FluidTileContent.of(display, now, action, onClick = launchAction(activity, target))
      .copy(contentDescription = listOfNotNull(display.title, display.value.trim(), display.detail).joinToString(". "))
  }

  companion object {
    private val ShortDate = java.time.format.DateTimeFormatter.ofPattern("dd/MM", java.util.Locale.ITALIAN)
    const val OpenLabel: String = "Apri"
    const val WaitingDetail: String = "Tocca per aggiornare"

    /** L'azione di ProtoLayout che apre [activity] sulla schermata [route] (l'extra [MainActivity.ExtraRoute]). */
    fun launchAction(activity: ComponentName, route: WearRoute): ActionBuilders.Action =
      ActionBuilders.LaunchAction.Builder()
        .setAndroidActivity(
          ActionBuilders.AndroidActivity.Builder()
            .setPackageName(activity.packageName)
            .setClassName(activity.className)
            .addKeyToExtraMapping(
              MainActivity.ExtraRoute,
              ActionBuilders.AndroidStringExtra.Builder().setValue(route.uri).build(),
            )
            .build(),
        )
        .build()
  }
}

/** La Tile «Lezione»: la lezione in corso o la prossima, con aula e orario, e l'anello della lezione. */
class LessonTileService : SchoolStatusTileService(
  key = SchoolWearKeys.Lesson,
  route = WearRoute.Schedule,
  section = "Lezione",
)

/** La Tile «Prossimo impegno»: il prossimo compito o la prossima verifica in scadenza. */
class OverviewTileService : SchoolStatusTileService(
  key = SchoolWearKeys.NextUp,
  route = WearRoute.Tasks,
  section = "Compiti",
)
