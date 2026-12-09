package dev.antigravity.classevivaexpressive.wear.delivery.watch

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/*
 * I componenti Android dell'installazione sull'orologio. Il modulo non li dichiara: lo fa il manifest dell'app orologio
 * (cosi' il telefono, che usa lo stesso modulo, non se li trova nel suo). Ognuno chiede l'installatore all'Application
 * ([WatchInstallerHost]).
 */

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Un ricevitore ha circa dieci secondi: si lascia margine. */
private const val ReceiverBudgetMillis = 9_000L

private fun Context.installer(): WatchSelfInstaller? = (applicationContext as? WatchInstallerHost)?.watchInstaller

/** L'esito delle sessioni di PackageInstaller. Non esportato: lo chiama solo il sistema, col PendingIntent dell'app. */
public class WatchInstallResultReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Action) return
    val installer = context.installer() ?: return
    val pending = goAsync()
    receiverScope.launch {
      try {
        withTimeoutOrNull(ReceiverBudgetMillis) { installer.onInstallResult(intent) }
      } finally {
        pending.finish()
      }
    }
  }

  public companion object {
    public const val Action: String = "dev.antigravity.classevivaexpressive.wear.delivery.INSTALL_RESULT"
  }
}

/** `MY_PACKAGE_REPLACED`: l'aggiornamento e' andato, si dice al telefono (anche se il processo che l'ha fatto e' morto). */
public class WatchPackageReplacedReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
    val installer = context.installer() ?: return
    val pending = goAsync()
    receiverScope.launch {
      try {
        withTimeoutOrNull(ReceiverBudgetMillis) { installer.onPackageReplaced() }
      } finally {
        pending.finish()
      }
    }
  }
}

/** Il tasto «Riprova» / «Installa» della notifica. Non esportato. */
public class WatchUpdateActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ActionRetry) return
    val job = context.installer()?.confirmOrRetry() ?: return
    val pending = goAsync()
    receiverScope.launch {
      try {
        withTimeoutOrNull(ReceiverBudgetMillis) { job.join() }
      } finally {
        pending.finish()
      }
    }
  }

  public companion object {
    public const val ActionRetry: String = "dev.antigravity.classevivaexpressive.wear.delivery.RETRY"

    public fun retryIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
      context,
      RequestRetry,
      Intent(context, WatchUpdateActionReceiver::class.java).setAction(ActionRetry),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private const val RequestRetry = 0x5744
  }
}

/**
 * La conferma di Android, recuperabile. PackageInstaller la consegna una volta, dentro l'esito; aprirla da un ricevitore
 * in sottofondo non e' permesso. Qui la si tiene in un PendingIntent per sessione: si apre da un tocco visibile (la
 * notifica, l'app), anche ore dopo e dopo la morte del processo, e l'APK verificato e' ancora li'.
 */
public class WatchInstallConfirmationActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    @Suppress("DEPRECATION")
    val confirmation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableExtra(ExtraConfirmation, Intent::class.java)
    } else {
      intent.getParcelableExtra(ExtraConfirmation)
    }
    confirmation?.let { runCatching { startActivity(it) } }
    finish()
  }

  public companion object {
    private const val Action = "dev.antigravity.classevivaexpressive.wear.delivery.CONFIRM_UPDATE"
    private const val ExtraConfirmation = "dev.antigravity.classevivaexpressive.wear.delivery.CONFIRMATION"

    private fun intent(context: Context) = Intent(context, WatchInstallConfirmationActivity::class.java)
      .setAction(Action)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    public fun create(context: Context, session: Int, confirmation: Intent): PendingIntent = PendingIntent.getActivity(
      context,
      session,
      intent(context).putExtra(ExtraConfirmation, confirmation),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    public fun find(context: Context, session: Int): PendingIntent? =
      if (session < 0) {
        null
      } else {
        PendingIntent.getActivity(context, session, intent(context), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
      }
  }
}
