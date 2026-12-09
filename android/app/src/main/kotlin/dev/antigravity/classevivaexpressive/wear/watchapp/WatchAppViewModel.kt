package dev.antigravity.classevivaexpressive.wear.watchapp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbFound
import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbInstaller
import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbRules
import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbStep
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryPhone
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchLink
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Tutto quello che la pagina «Orologio» mostra. */
data class WatchAppPageState(
  val status: WatchAppStatusUi,
  val autoUpdate: Boolean,
  val lastCheckedAtMillis: Long,
  val refreshing: Boolean,
  /** La sezione della prima installazione e' aperta (da sola senza l'app sull'orologio, o col tasto). */
  val firstInstallShown: Boolean,
  val form: WatchFirstInstallForm,
  /** L'orologio trovato sulla rete, da confermare prima di usarlo ([WatchFirstInstallForm.suggestion]). */
  val suggestion: String?,
  val install: WatchAdbStepUi?,
  val installing: Boolean,
  val canStartInstall: Boolean,
)

/**
 * La pagina «Orologio» delle Impostazioni: lo stato della consegna ([WatchDeliveryPhone]) e la prima installazione
 * ([WatchAdbInstaller]). Tutti e due vivono nell'app (Hilt, `@Singleton`), non nella pagina: uscendo si ferma solo la
 * ricerca dell'orologio sulla rete, e tornando si ritrova l'installazione dov'era.
 */
@HiltViewModel
class WatchAppViewModel @Inject constructor(
  private val delivery: WatchDeliveryPhone,
  private val installer: WatchAdbInstaller,
) : ViewModel() {

  private val form = MutableStateFlow(WatchFirstInstallForm())
  private val firstInstallOpened = MutableStateFlow(false)

  val state: StateFlow<WatchAppPageState> = combine(
    delivery.state,
    form,
    firstInstallOpened,
    installer.step,
    installer.found,
  ) { deliveryState, currentForm, opened, step, found ->
    pageState(WatchAppTexts.status(deliveryState), deliveryState, currentForm, opened, step, found)
  }.stateIn(
    viewModelScope,
    SharingStarted.WhileSubscribed(5_000),
    pageState(
      WatchAppTexts.status(delivery.state.value),
      delivery.state.value,
      WatchFirstInstallForm(),
      opened = false,
      step = installer.step.value,
      found = installer.found.value,
    ),
  )

  init {
    delivery.start()
    viewModelScope.launch { delivery.refresh() }
    viewModelScope.launch {
      installer.step.collect { step ->
        if (step is WatchAdbStep.Done) delivery.onFirstInstallDone()
      }
    }
    viewModelScope.launch {
      combine(delivery.state, firstInstallOpened) { state, opened -> opened || state.link is WatchLink.AppMissing }
        // Solo quando cambia: lo stato della consegna si aggiorna spesso, e ogni avvio ricomincia la ricerca da capo.
        .distinctUntilChanged()
        .collect { shown -> if (shown) installer.startDiscovery() else installer.releaseDiscovery() }
    }
  }

  fun refresh() {
    viewModelScope.launch { delivery.refresh() }
  }

  fun onAction(action: WatchAppAction) {
    when (action) {
      WatchAppAction.None -> Unit
      WatchAppAction.Check -> delivery.checkNow()
      WatchAppAction.Update -> delivery.updateNow()
      WatchAppAction.Retry -> delivery.retry()
      WatchAppAction.FirstInstall -> firstInstallOpened.value = true
    }
  }

  /** «Annulla» su un download, un'offerta o un invio. */
  fun cancel() = delivery.cancel()

  fun setAutoUpdate(enabled: Boolean) = delivery.setAutoUpdate(enabled)

  fun showFirstInstall(show: Boolean) {
    firstInstallOpened.value = show
  }

  fun onAddressChange(value: String) = form.update { it.copy(address = value) }

  fun onCodeChange(value: String) = form.update { it.copy(code = value.filter(Char::isDigit).take(6)) }

  fun onConnectPortChange(value: String) = form.update { it.copy(connectPort = value.filter(Char::isDigit).take(5)) }

  /** «Usa questo indirizzo»: la persona conferma che l'orologio trovato sulla rete e' il suo. */
  fun useSuggestion() = form.update { it.useDiscovered(installer.found.value) }

  fun startInstall() {
    val current = form.value
    val address = WatchAdbRules.parseAddress(current.address) ?: return
    if (!WatchAdbRules.isPairingCode(current.code)) return
    installer.install(address, current.code, current.connectPort.toIntOrNull()?.takeIf { it in 1..65_535 })
  }

  /** Dopo un esito: si torna ai campi vuoti (indirizzo, porta e codice cambiano a ogni «Accoppia nuovo dispositivo»). */
  fun resetInstall() {
    installer.reset()
    form.update { it.afterReset() }
  }

  override fun onCleared() {
    // Solo la ricerca sulla rete (e il lucchetto multicast del Wi-Fi): l'installazione, se e' in corso, va avanti.
    installer.releaseDiscovery()
  }

  private fun pageState(
    status: WatchAppStatusUi,
    delivery: dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryState,
    form: WatchFirstInstallForm,
    opened: Boolean,
    step: WatchAdbStep,
    found: WatchAdbFound,
  ): WatchAppPageState {
    val busy = step !is WatchAdbStep.Idle && step !is WatchAdbStep.Done && step !is WatchAdbStep.Failed
    return WatchAppPageState(
      status = status,
      autoUpdate = delivery.autoUpdate,
      lastCheckedAtMillis = delivery.lastCheckedAtMillis,
      refreshing = delivery.refreshing,
      firstInstallShown = opened || delivery.link is WatchLink.AppMissing || step !is WatchAdbStep.Idle,
      form = form,
      suggestion = if (busy) null else form.suggestion(found),
      install = WatchAppTexts.adbStep(step),
      installing = busy,
      canStartInstall = !busy && WatchAdbRules.parseAddress(form.address) != null && WatchAdbRules.isPairingCode(form.code),
    )
  }
}
