package dev.antigravity.classevivaexpressive.feature.widgets

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Local repaint only: calendar changes never require a school sync or a network connection. */
class WidgetCalendarWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
  override suspend fun doWork(): Result {
    SchoolOverviewWidget().updateAll(applicationContext)
    return Result.success()
  }

  companion object {
    fun enqueue(context: Context) {
      WorkManager.getInstance(context).enqueueUniqueWork(
        "classeviva-expressive-widget-calendar",
        ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<WidgetCalendarWorker>().build(),
      )
    }

    /**
     * Ridisegna il widget quando la riga «Ora / Prossima lezione» smette di essere vera (fine della
     * lezione in corso, inizio della prossima), invece di aspettare l'aggiornamento periodico da 30
     * minuti. Un lavoro per confine: richiederlo di nuovo per lo stesso orario non ne aggiunge un
     * altro, e un lavoro in esecuzione non viene mai sostituito (ne cancellerebbe il ridisegno).
     */
    fun enqueueAt(context: Context, boundary: LocalDateTime, now: LocalDateTime = LocalDateTime.now()) {
      val delay = lessonBoundaryDelay(boundary, now) ?: return
      WorkManager.getInstance(context).enqueueUniqueWork(
        "classeviva-expressive-widget-lesson-$boundary",
        ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<WidgetCalendarWorker>()
          .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
          .build(),
      )
    }
  }
}

/** Quanto aspettare per ridisegnare a [boundary] (con mezzo minuto di margine); null se e' passato o oltre un giorno. */
internal fun lessonBoundaryDelay(boundary: LocalDateTime, now: LocalDateTime): Duration? {
  val delay = Duration.between(now, boundary).plusSeconds(30)
  return delay.takeIf { !it.isNegative && !it.isZero && it <= Duration.ofDays(1) }
}
