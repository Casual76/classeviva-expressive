package dev.antigravity.classevivaexpressive.core.data.notifications

import android.content.Context
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.fluidengine.notify.FluidNotifyChannel
import dev.antigravity.fluidengine.notify.FluidNotifyImportance
import dev.antigravity.fluidengine.notify.FluidNotifyMessage

internal const val AccessChannelId = "accesso"
internal const val AccessExpiredMessageId = "access-expired"
private const val AccessNoticePrefsName = "school_access_notice"
private const val AccessNoticeShownKey = "shown"

/**
 * Fuori da [SchoolNotifyChannels]: non e' una categoria del registro, quindi nell'app non ha un interruttore suo. Segue
 * l'interruttore generale, e da solo si spegne in Android. Mai nel riepilogo: finche' non si rientra non arriva altro.
 */
internal val AccessNotifyChannel = FluidNotifyChannel(
  id = AccessChannelId,
  name = "Accesso",
  description = "Quando devi accedere di nuovo per ricevere le novità.",
  importance = FluidNotifyImportance.Normal,
  digestible = false,
)

/**
 * Un accesso scaduto ferma gli aggiornamenti in sottofondo: lo dice **una volta** per scadenza, e toglie l'avviso appena
 * l'accesso torna buono. Il segno resta su disco, cosi' un riavvio o un aggiornamento dell'app non lo ripetono.
 *
 * @param allowed falso se gli aggiornamenti in sottofondo o le notifiche sono spenti dall'utente.
 */
internal fun reconcileAccessExpiredNotice(context: Context, rest: RestAuthenticationState, allowed: Boolean) {
  when (rest) {
    RestAuthenticationState.READY -> clearAccessExpiredNotice(context)
    RestAuthenticationState.REAUTHENTICATION_REQUIRED -> {
      if (!allowed) return
      val prefs = context.getSharedPreferences(AccessNoticePrefsName, Context.MODE_PRIVATE)
      if (prefs.getBoolean(AccessNoticeShownKey, false)) return
      // Prima il segno durevole. Un arresto non deve riannunciare una scadenza già vista.
      if (!prefs.edit().putBoolean(AccessNoticeShownKey, true).commit()) {
        prefs.edit().remove(AccessNoticeShownKey).commit()
        return
      }
      var accepted = false
      try {
        accepted = postSchoolMessages(context, listOf(buildAccessExpiredMessage())).isSuccess
      } finally {
        if (!accepted) prefs.edit().remove(AccessNoticeShownKey).commit()
      }
    }
    else -> Unit
  }
}

/** Dopo un nuovo accesso o un'uscita: via l'avviso, e la prossima scadenza si puo' dire di nuovo. */
internal fun clearAccessExpiredNotice(context: Context) {
  val prefs = context.getSharedPreferences(AccessNoticePrefsName, Context.MODE_PRIVATE)
  if (!prefs.getBoolean(AccessNoticeShownKey, false)) return
  val notify = tryEnsureSchoolNotifications(context) ?: return
  notify.cancel(AccessExpiredMessageId)
  prefs.edit().clear().commit()
}

internal fun buildAccessExpiredMessage() = FluidNotifyMessage(
  id = AccessExpiredMessageId,
  channel = AccessChannelId,
  title = "Accesso da aggiornare",
  text = "Finché non accedi di nuovo non arrivano novità.",
  open = NotificationDeepLinks.access(),
)
