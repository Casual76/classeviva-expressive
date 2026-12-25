package dev.antigravity.classevivaexpressive.core.designsystem.theme

import android.content.Context
import android.content.Intent
import android.net.Uri

/** L'accesso al registro sul web, per quello che dall'app non si può fare. */
private const val ClassevivaSiteUrl = "https://web.spaggiari.eu/home/app/default/login.php"

/** Apre ClasseViva nel browser. Falso se il telefono non ha come aprirla. */
fun Context.openClassevivaSite(allowLeaving: () -> Unit): Boolean {
  allowLeaving()
  return runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ClassevivaSiteUrl))) }.isSuccess
}
