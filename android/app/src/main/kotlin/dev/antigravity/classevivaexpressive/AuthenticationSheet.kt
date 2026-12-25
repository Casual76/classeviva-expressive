package dev.antigravity.classevivaexpressive

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidTone

/** Reauthentication overlays the app; dismissing it keeps the cached account and navigation. */
@Composable
internal fun AuthenticationSheet(
  visible: Boolean,
  initialUsername: String,
  busy: Boolean,
  error: String?,
  onDismiss: () -> Unit,
  onClearError: () -> Unit,
  onLogin: (String, String) -> Unit,
  onCieLogin: () -> Unit,
) {
  var username by remember(visible, initialUsername) { mutableStateOf(initialUsername) }
  var password by remember(visible) { mutableStateOf("") } // Secrets never enter saved state.
  fun submit() {
    if (!busy && username.isNotBlank() && password.isNotBlank()) onLogin(username.trim(), password)
  }
  FluidGlassModalPortal(
    visible = visible,
    onDismissRequest = { if (!busy) onDismiss() },
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = "Aggiorna l’accesso",
  ) {
    FluidSheetScaffold(
      title = "Aggiorna l’accesso",
      message = "I dati salvati restano disponibili offline.",
      actions = {
        // Gerarchia: «Accedi» primario a tutta larghezza, la CIE come alternativa, «Continua offline» discreto.
        LoginPrimaryButton(
          label = "Accedi",
          pendingLabel = "Accesso in corso…",
          busy = busy,
          enabled = username.isNotBlank() && password.isNotBlank(),
          onClick = ::submit,
          modifier = Modifier
            .fluidSweepOrigin(key = "reauth_submit")
            .testTag("reauth_submit"),
        )
        FluidButton(
          "Entra con Carta d’Identità (CIE)",
          { password = ""; onCieLogin() },
          enabled = !busy,
          fillWidth = true,
          style = FluidButtonStyle.Tinted,
          modifier = Modifier.testTag("reauth_cie"),
        )
        FluidButton(
          "Continua offline",
          onDismiss,
          enabled = !busy,
          fillWidth = true,
          style = FluidButtonStyle.Plain,
          modifier = Modifier.testTag("reauth_offline"),
        )
      },
    ) {
      // Il profilo in cui si rientra, riconoscibile a colpo d'occhio prima ancora dei campi.
      initialUsername.trim().takeIf(String::isNotEmpty)?.let { profile ->
        ReauthProfileChip(username = profile, modifier = Modifier.testTag("reauth_profile"))
      }
      FluidTextField(
        username,
        { username = it; onClearError() },
        label = "Username o codice studente",
        enabled = !busy,
        isError = error != null,
        clearDroplet = true,
        modifier = Modifier.fillMaxWidth().testTag("reauth_username"),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
      )
      FluidTextField(
        password,
        { password = it; onClearError() },
        label = "Password",
        secret = true,
        enabled = !busy,
        isError = error != null,
        clearDroplet = true,
        modifier = Modifier.fillMaxWidth().testTag("reauth_password"),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
      )
      if (error != null) {
        FluidInlineMessage(message = error, tone = FluidTone.Danger)
      }
      Text(LoginMethodsNote, style = MaterialTheme.typography.bodySmall)
    }
  }
}
