package dev.antigravity.classevivaexpressive.wear

import android.app.PendingIntent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.tiles.FluidComplications
import dev.antigravity.fluidengine.wear.tiles.FluidStatusComplicationService
import dev.antigravity.fluidengine.wear.tiles.fluidTileColors

/** La complicazione «Lezione»: materia e orario della lezione attuale o prossima; il tocco apre l'orario. */
class LessonComplicationService : FluidStatusComplicationService(
  key = SchoolWearKeys.Lesson,
  brand = ClassevivaWearBrand,
) {
  public override fun tapAction(): PendingIntent? = mainActivityPendingIntent(this, WearRoute.Schedule)
}

/** La complicazione «Media voti»: la media generale, con l'anello da 0 a 10; il tocco apre i voti. */
class AverageComplicationService : FluidStatusComplicationService(
  key = SchoolWearKeys.Average,
  brand = ClassevivaWearBrand,
) {
  public override fun tapAction(): PendingIntent? = mainActivityPendingIntent(this, WearRoute.Grades)

  /** L'anteprima nel selettore del quadrante: una media vera, non la lezione di serie dell'engine. */
  override fun getPreviewData(type: ComplicationType): ComplicationData? =
    if (type in FluidComplications.SupportedTypes) {
      FluidComplications.dataFor(type, PreviewStatus, nowMillis = 0L, colors = fluidTileColors(ClassevivaWearBrand))
    } else {
      null
    }

  companion object {
    val PreviewStatus: FluidWearStatus = FluidWearStatus(
      key = SchoolWearKeys.Average,
      title = "Media",
      value = "8,3",
      detail = "Primo periodo",
      progress = 0.83f,
      updatedAtMillis = 0L,
    )
  }
}
