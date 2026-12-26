package dev.antigravity.classevivaexpressive.feature.widgets

import android.content.Context
import androidx.glance.appwidget.updateAll
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dev.antigravity.classevivaexpressive.core.data.external.ExternalDashboardInvalidator
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

@Singleton
class SchoolWidgetInvalidator internal constructor(
  private val scope: CoroutineScope,
  private val retry: () -> Unit = {},
  private val redraw: suspend () -> Unit,
) : ExternalDashboardInvalidator {
  @Inject constructor(@ApplicationContext context: Context) : this(
    CoroutineScope(SupervisorJob() + Dispatchers.Default),
    { WidgetCalendarWorker.enqueue(context) },
    { SchoolOverviewWidget().updateAll(context) },
  )

  private val requests = Channel<Unit>(Channel.CONFLATED)
  private var collector = collectRequests()

  @OptIn(FlowPreview::class)
  private fun collectRequests() = scope.launch {
    requests.receiveAsFlow().debounce(250L).collect { update() }
  }

  private suspend fun update() {
    try {
      redraw()
    } catch (_: Exception) {
      // Un annullamento interno di Glance non deve fermare tutti i ridisegni successivi.
      currentCoroutineContext().ensureActive()
      runCatching { retry() }
    }
  }

  override suspend fun invalidateDashboard() {
    requests.trySend(Unit)
  }

  override suspend fun clearDashboard() {
    // All'uscita il contenuto privato va tolto subito, anche se Glance era ancora al lavoro.
    collector.cancel()
    requests.tryReceive()
    try {
      update()
    } finally {
      collector = collectRequests()
    }
  }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SchoolWidgetInvalidatorModule {
  @Binds
  @IntoSet
  abstract fun bindSchoolWidgetInvalidator(impl: SchoolWidgetInvalidator): ExternalDashboardInvalidator
}
