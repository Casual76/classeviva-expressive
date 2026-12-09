package dev.antigravity.classevivaexpressive.wear.watchapp

import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbFailure
import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbStep
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryFailure
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryState
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchLink
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchUpdatePhase
import dev.antigravity.fluidengine.ui.theme.FluidTone

/** Il tasto principale della pagina «Orologio». */
enum class WatchAppAction {
  None,
  Check,

  /** Scarica, verifica e offre all'orologio (anche sui dati mobili). */
  Update,
  Retry,

  /** La prima installazione dal telefono col debug wireless. */
  FirstInstall,
}

/** Lo stato della pagina «Orologio», gia' in parole. */
data class WatchAppStatusUi(
  val connection: String,
  val connectionTone: FluidTone,
  val installedVersion: String,
  val availableVersion: String,
  val title: String,
  val detail: String?,
  val tone: FluidTone,
  /** Il motivo leggibile di un errore, o null. */
  val failure: String?,
  val showProgress: Boolean,
  /** 0..1, o null per un avanzamento senza numero. */
  val progress: Float?,
  val action: WatchAppAction,
  val actionLabel: String?,
  /** «Annulla» c'e' (un download, un'offerta o un invio in corso). */
  val cancellable: Boolean = false,
)

/** Un passo della prima installazione: [step] di [steps], o un esito ([done], [failed]). */
data class WatchAdbStepUi(
  val title: String,
  val detail: String?,
  val step: Int,
  val steps: Int,
  val progress: Float?,
  val done: Boolean = false,
  val failed: Boolean = false,
)

/** La notifica del telefono per una fase che chiede attenzione. */
data class WatchNotificationText(val title: String, val text: String, val retry: Boolean)

/**
 * Le parole della consegna dell'app orologio sul telefono: la pagina «Orologio», le sue notifiche e la prima
 * installazione. Tutto qui, senza Compose, per provarlo sulla JVM.
 */
object WatchAppTexts {
  private const val AdbSteps = 5

  /** L'installazione vive nell'app, non nella pagina: si puo' uscire, non chiudere l'app. */
  private const val BackgroundNote = "Puoi uscire da questa pagina: l'installazione continua finché l'app resta aperta."

  fun status(state: WatchDeliveryState): WatchAppStatusUi {
    val link = state.link
    val phase = state.phase
    val (connection, connectionTone) = connection(link)
    val installed = when (link) {
      is WatchLink.Connected -> link.hello?.versionName?.ifBlank { null } ?: "In attesa dell'orologio…"
      is WatchLink.AppMissing -> "Non installata"
      else -> "—"
    }
    val available = when (phase) {
      WatchUpdatePhase.NotPublished -> "Nessuna pubblicata"
      is WatchUpdatePhase.UpToDate -> phase.versionName
      is WatchUpdatePhase.Installed -> phase.versionName
      else -> phase.release?.versionName ?: "—"
    }
    val base = WatchAppStatusUi(
      connection = connection,
      connectionTone = connectionTone,
      installedVersion = installed,
      availableVersion = available,
      title = "",
      detail = null,
      tone = FluidTone.Neutral,
      failure = null,
      showProgress = false,
      progress = null,
      action = WatchAppAction.Check,
      actionLabel = "Controlla aggiornamenti",
    )
    return when (phase) {
      WatchUpdatePhase.Idle -> base.copy(title = "Non ancora controllato")
      WatchUpdatePhase.Checking -> base.copy(title = "Controllo…", showProgress = true, action = WatchAppAction.None, actionLabel = null)
      WatchUpdatePhase.NotPublished -> base.copy(
        title = "Nessuna versione per l'orologio pubblicata",
        detail = "Quando uscirà, il telefono la manderà all'orologio.",
      )
      is WatchUpdatePhase.UpToDate -> base.copy(
        title = "Aggiornato",
        detail = "L'orologio ha l'ultima versione (${phase.versionName}).",
        tone = FluidTone.Success,
      )
      is WatchUpdatePhase.WatchAhead -> base.copy(
        title = "L'orologio è più avanti",
        detail = "Ha la ${phase.versionName}, più nuova di quella pubblicata (${phase.release.versionName}).",
      )
      is WatchUpdatePhase.Available -> when (link) {
        is WatchLink.AppMissing -> base.copy(
          title = "Disponibile la ${phase.release.versionName}",
          detail = "Installala sull'orologio dal telefono, col debug wireless.",
          tone = FluidTone.Primary,
          action = WatchAppAction.FirstInstall,
          actionLabel = "Installa sull'orologio",
        )
        is WatchLink.Connected -> base.copy(
          title = "Aggiornamento disponibile",
          detail = "Versione ${phase.release.versionName}.",
          tone = FluidTone.Primary,
          action = WatchAppAction.Update,
          actionLabel = "Aggiorna l'orologio",
        )
        else -> base.copy(
          title = "Disponibile la ${phase.release.versionName}",
          detail = "Collega l'orologio al telefono per installarla.",
        )
      }
      is WatchUpdatePhase.Downloading -> base.copy(
        title = "Scarico la ${phase.release.versionName}",
        detail = if (phase.waitingForWifi) "In attesa del Wi-Fi. «Scarica ora» usa anche i dati mobili." else null,
        showProgress = true,
        progress = phase.progress,
        action = if (phase.waitingForWifi) WatchAppAction.Update else WatchAppAction.None,
        actionLabel = if (phase.waitingForWifi) "Scarica ora" else null,
        cancellable = true,
      )
      is WatchUpdatePhase.Offered -> base.copy(
        title = "In attesa dell'orologio",
        detail = "La ${phase.release.versionName} è pronta: aspetto che l'orologio la accetti.",
        showProgress = true,
        action = WatchAppAction.None,
        actionLabel = null,
        cancellable = true,
      )
      is WatchUpdatePhase.Sending -> base.copy(
        title = "Invio all'orologio",
        detail = "Versione ${phase.release.versionName}. Tieni l'orologio vicino al telefono.",
        showProgress = true,
        progress = phase.progress,
        action = WatchAppAction.None,
        actionLabel = null,
        cancellable = true,
      )
      is WatchUpdatePhase.Installing -> base.copy(
        title = "Installazione sull'orologio",
        detail = "Versione ${phase.release.versionName}.",
        showProgress = true,
        action = WatchAppAction.None,
        actionLabel = null,
      )
      is WatchUpdatePhase.AwaitingConfirmation -> base.copy(
        title = "Conferma sull'orologio",
        detail = "Tocca la notifica sull'orologio, o apri l'app, per installare la ${phase.release.versionName}.",
        tone = FluidTone.Warning,
        action = WatchAppAction.None,
        actionLabel = null,
      )
      is WatchUpdatePhase.Installed -> base.copy(
        title = "Orologio aggiornato",
        detail = "Ora ha la ${phase.versionName}.",
        tone = FluidTone.Success,
      )
      WatchUpdatePhase.AutoUpdateOff -> base.copy(
        title = "Aggiornamenti automatici spenti sull'orologio",
        detail = "Puoi aggiornarlo da qui quando vuoi.",
        action = WatchAppAction.Update,
        actionLabel = "Aggiorna ora",
      )
      is WatchUpdatePhase.Failed -> failed(base, phase)
    }
  }

  private fun failed(base: WatchAppStatusUi, phase: WatchUpdatePhase.Failed): WatchAppStatusUi {
    val manifest = phase.failure == WatchDeliveryFailure.ManifestUnreachable || phase.failure == WatchDeliveryFailure.ManifestMalformed
    val reinstall = phase.failure == WatchDeliveryFailure.InstallPermission || phase.failure == WatchDeliveryFailure.InstallConflict
    return base.copy(
      title = if (manifest) "Controllo non riuscito" else "Aggiornamento non riuscito",
      tone = FluidTone.Danger,
      failure = reason(phase.failure),
      action = when {
        manifest -> WatchAppAction.Check
        reinstall -> WatchAppAction.FirstInstall
        else -> WatchAppAction.Retry
      },
      actionLabel = when {
        manifest -> "Riprova"
        reinstall -> "Reinstalla dal telefono"
        else -> "Riprova"
      },
    )
  }

  private fun connection(link: WatchLink): Pair<String, FluidTone> = when (link) {
    WatchLink.Unknown -> "Cerco l'orologio…" to FluidTone.Neutral
    WatchLink.Unavailable -> "Wear OS non disponibile su questo telefono" to FluidTone.Warning
    WatchLink.NoWatch -> "Nessun orologio collegato" to FluidTone.Neutral
    is WatchLink.AppMissing -> "${link.name.ifBlank { "Orologio" }} · app non installata" to FluidTone.Warning
    is WatchLink.Connected -> (if (link.name.isBlank()) "Collegato" else "Collegato · ${link.name}") to FluidTone.Success
  }

  /** Il motivo di un errore, per quello che la persona puo' fare. */
  fun reason(failure: WatchDeliveryFailure): String = when (failure) {
    WatchDeliveryFailure.NoWatch -> "Nessun orologio con l'app è collegato al telefono."
    WatchDeliveryFailure.WatchNotNearby -> "L'orologio non risponde: avvicinalo al telefono e controlla il Bluetooth."
    WatchDeliveryFailure.ManifestUnreachable -> "Non riesco a leggere l'elenco delle versioni. Controlla la connessione."
    WatchDeliveryFailure.ManifestMalformed -> "L'elenco delle versioni per l'orologio non è valido."
    WatchDeliveryFailure.Network -> "Il download si è interrotto. Controlla la connessione."
    WatchDeliveryFailure.DownloadMissing -> "Il file dell'aggiornamento non è disponibile."
    WatchDeliveryFailure.Corrupt -> "Il file scaricato è danneggiato."
    WatchDeliveryFailure.Invalid -> "Il file scaricato non è l'app per l'orologio."
    WatchDeliveryFailure.Signature -> "Il file non è firmato come l'app installata."
    WatchDeliveryFailure.Storage -> "Spazio di archiviazione esaurito."
    WatchDeliveryFailure.OfferNotDelivered -> "L'orologio non ha ricevuto la proposta di aggiornamento."
    WatchDeliveryFailure.Transfer -> "Il trasferimento all'orologio si è interrotto."
    WatchDeliveryFailure.InstallPermission ->
      "L'app sull'orologio non può installare aggiornamenti: reinstallala una volta dal telefono."
    WatchDeliveryFailure.InstallConflict ->
      "Sull'orologio c'è una versione firmata in modo diverso: disinstallala dall'orologio e reinstalla."
    WatchDeliveryFailure.InstallFailed -> "L'orologio ha rifiutato o annullato l'installazione."
    WatchDeliveryFailure.Busy -> "L'orologio sta già installando un'altra versione."
    WatchDeliveryFailure.WatchNewer -> "L'orologio ha già una versione più nuova."
    WatchDeliveryFailure.Expired -> "L'orologio ha aspettato il file troppo a lungo."
    WatchDeliveryFailure.Interrupted -> "L'installazione sull'orologio si è interrotta."
    WatchDeliveryFailure.Unknown -> "Errore imprevisto."
  }

  fun adbReason(failure: WatchAdbFailure): String = when (failure) {
    WatchAdbFailure.WrongCode -> "Codice di abbinamento sbagliato o scaduto: generane uno nuovo sull'orologio."
    WatchAdbFailure.Network -> "Non raggiungo l'orologio: telefono e orologio devono essere sulla stessa rete Wi-Fi."
    WatchAdbFailure.Timeout -> "L'orologio non ha risposto in tempo."
    WatchAdbFailure.NotFound -> "Abbinato, ma non trovo la porta: scrivila dalla schermata «Debug wireless» dell'orologio."
    WatchAdbFailure.Refused -> "L'orologio ha chiuso la connessione."
    WatchAdbFailure.NoApk -> "Non sono riuscito a preparare l'app da installare."
    WatchAdbFailure.NoRelease -> "Nessuna versione per l'orologio pubblicata."
    WatchAdbFailure.SignatureConflict -> "Sull'orologio c'è una versione firmata in modo diverso: disinstallala e riprova."
    WatchAdbFailure.Downgrade -> "Sull'orologio c'è già una versione più nuova."
    WatchAdbFailure.UnknownInstaller -> "L'orologio non accetta il telefono come installatore."
    WatchAdbFailure.InstallFailed -> "L'orologio ha rifiutato l'installazione."
    WatchAdbFailure.Permission -> "App installata, ma senza il permesso di aggiornarsi da sola."
    WatchAdbFailure.PairingFailed -> "Abbinamento non riuscito per un errore del telefono."
  }

  fun adbStep(step: WatchAdbStep): WatchAdbStepUi? = when (step) {
    WatchAdbStep.Idle -> null
    is WatchAdbStep.Downloading -> WatchAdbStepUi("Scarico e verifico l'app…", BackgroundNote, 1, AdbSteps, step.progress)
    WatchAdbStep.Pairing -> WatchAdbStepUi("Abbinamento…", "Col codice mostrato dall'orologio.", 2, AdbSteps, null)
    WatchAdbStep.Connecting -> WatchAdbStepUi("Connessione…", BackgroundNote, 3, AdbSteps, null)
    WatchAdbStep.Installing -> WatchAdbStepUi("Installazione…", BackgroundNote, 4, AdbSteps, null)
    WatchAdbStep.Finishing -> WatchAdbStepUi("Ultimi passi…", "Permesso di aggiornarsi e apertura dell'app.", 5, AdbSteps, null)
    is WatchAdbStep.Done -> WatchAdbStepUi(
      title = if (step.replaced) "App aggiornata sull'orologio" else "App installata sull'orologio",
      detail = buildString {
        append("Da ora gli aggiornamenti arrivano dal telefono")
        append(if (step.ownsUpdates) "." else ", e l'orologio chiederà una conferma per installarli.")
        append(" Sull'orologio puoi spegnere il debug wireless e, nelle Opzioni sviluppatore, usare «Revoca autorizzazioni debug».")
      },
      step = AdbSteps,
      steps = AdbSteps,
      progress = null,
      done = true,
    )
    is WatchAdbStep.Failed -> WatchAdbStepUi(
      title = "Installazione non riuscita",
      detail = adbReason(step.failure),
      step = 0,
      steps = AdbSteps,
      progress = null,
      failed = true,
    )
  }

  /** La notifica per [phase], o null se la fase non chiede attenzione (la si vede nella pagina). */
  fun notification(phase: WatchUpdatePhase): WatchNotificationText? = when (phase) {
    is WatchUpdatePhase.AwaitingConfirmation -> WatchNotificationText(
      title = "Conferma sull'orologio",
      text = "La ${phase.release.versionName} di Classeviva è pronta: confermala sull'orologio.",
      retry = false,
    )
    is WatchUpdatePhase.Installed -> WatchNotificationText(
      title = "Orologio aggiornato",
      text = "Classeviva sull'orologio ora è alla ${phase.versionName}.",
      retry = false,
    )
    is WatchUpdatePhase.Failed -> when (phase.failure) {
      // Un controllo non riuscito o un orologio non collegato si vedono nella pagina: non sono da notificare.
      WatchDeliveryFailure.ManifestUnreachable, WatchDeliveryFailure.ManifestMalformed, WatchDeliveryFailure.NoWatch -> null
      else -> WatchNotificationText("Aggiornamento dell'orologio non riuscito", reason(phase.failure), retry = true)
    }
    else -> null
  }
}
