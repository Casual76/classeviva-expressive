package dev.antigravity.classevivaexpressive.wear

import android.content.ComponentName
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.tiles.RequestBuilders
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.fluidengine.wear.sync.FluidWearRole
import dev.antigravity.fluidengine.wear.sync.FluidWearSync
import dev.antigravity.fluidengine.wear.tiles.FluidTileAction
import dev.antigravity.fluidengine.wear.tiles.FluidTileContent
import dev.antigravity.fluidengine.wear.tiles.FluidTileService

/**
 * La Tile di uno stato del telefono ([key]) col marchio di Classeviva. Come `FluidStatusTileService` dell'engine, ma il
 * tasto «Apri» e il tocco sulla Tile aprono [MainActivity]: il `ComponentName` vuole il `packageName` vero, che c'è
 * solo a servizio avviato (e cambia con `-PreleaseApplicationId`), quindi si costruisce qui e non nel costruttore.
 *
 * Il tocco sulla Tile porta anche la schermata da aprire ([route], o l'`openUri` dello stato se il telefono ne ha
 * messo uno); il tasto apre l'app dall'inizio.
 */
abstract class SchoolStatusTileService(
  private val key: String,
  private val route: WearRoute,
  private val waiting: FluidTileContent,
) : FluidTileService(ClassevivaWearBrand) {

  override suspend fun content(request: RequestBuilders.TileRequest): FluidTileContent {
    val activity = ComponentName(this, MainActivity::class.java)
    val action = FluidTileAction(label = OpenLabel, launch = activity, id = "$key-open")
    val sync = FluidWearSync.get(this, FluidWearRole.Watch)
    val status = sync.statuses.get(key)
      ?: return waiting.copy(action = action, onClick = launchAction(activity, route))
    val target = WearRoute.parse(status.openUri) ?: route
    return FluidTileContent.of(status, sync.now(), action, onClick = launchAction(activity, target))
  }

  companion object {
    const val OpenLabel: String = "Apri"
    const val WaitingDetail: String = "Apri sul telefono"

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
  waiting = FluidTileContent(title = "Lezione", value = "—", detail = SchoolStatusTileService.WaitingDetail),
)

/** La Tile «Prossimo impegno»: il prossimo compito o la prossima verifica in scadenza. */
class OverviewTileService : SchoolStatusTileService(
  key = SchoolWearKeys.NextUp,
  route = WearRoute.Tasks,
  waiting = FluidTileContent(title = "Compiti", value = "—", detail = SchoolStatusTileService.WaitingDetail),
)
