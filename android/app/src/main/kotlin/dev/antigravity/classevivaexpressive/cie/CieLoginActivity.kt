package dev.antigravity.classevivaexpressive.cie

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import dev.antigravity.classevivaexpressive.ClassevivaExpressiveApp
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.antigravity.classevivaexpressive.disableNavigationBarContrast
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SettingsRepository
import dev.antigravity.classevivaexpressive.core.network.client.logCieDiag
import dev.antigravity.fluidengine.security.FluidAppLockHost
import dev.antigravity.fluidengine.security.FluidSecurityLabels
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Lock
import dev.antigravity.fluidengine.ui.theme.FluidLoading
import dev.antigravity.fluidengine.ui.theme.FluidScreenSurface
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONTokener

/**
 * A private, single-attempt browser. PA and cookies are exchanged here, never in ActivityResult
 * extras (the Android result registry can persist pending extras across process recreation).
 */
@AndroidEntryPoint
class CieLoginActivity : ComponentActivity() {
  @Inject lateinit var authRepository: AuthRepository
  @Inject lateinit var settingsRepository: SettingsRepository

  class Contract : ActivityResultContract<Long, CieLoginResult>() {
    override fun createIntent(context: Context, input: Long): Intent =
      Intent(context, CieLoginActivity::class.java).putExtra(AttemptEpoch, input)

    override fun parseResult(resultCode: Int, intent: Intent?): CieLoginResult {
      val outcome = runCatching { intent?.getStringExtra(Outcome) }.getOrNull()?.let { name -> CieLoginOutcome.entries.firstOrNull { it.name == name } }
        ?: CieLoginOutcome.Cancelled
      val nominal = if (outcome == CieLoginOutcome.Success && resultCode != Activity.RESULT_OK) CieLoginOutcome.Failed else outcome
      val cleaned = runCatching { intent?.getBooleanExtra(CleanupComplete, false) == true }.getOrDefault(false)
      val diagnostic = runCatching { intent?.getStringExtra(Diagnostic) }.getOrNull()
        ?.let(::sanitizeDiagnostic)?.takeIf { nominal == CieLoginOutcome.UnsupportedNavigation }
      return CieLoginResult(nominal, cleaned, diagnostic)
    }
  }

  private val terminal = AtomicBoolean()
  private val browserOwner = Any()
  private val handler = Handler(Looper.getMainLooper())
  private var webView: WebView? = null
  private var exchangeJob: Job? = null
  private var attemptEpoch = -1L
  private var deadline = 0L
  private var pageSequence = 0L
  @Volatile private var lastDocument: String? = null
  /** Last main-frame request target: a server redirect to the callback never commits a document. */
  @Volatile private var lastMainFrameRequest: String? = null
  @Volatile private var paConsumed = false
  private var loading by mutableStateOf(true)
  private var exchanging by mutableStateOf(false)
  /** Il portale della pagina corrente; null finche' la prima pagina non e' arrivata. */
  private var provider by mutableStateOf<String?>(null)
  private var appMissing by mutableStateOf(false)
  private var pendingHandoff: String? = null // RAM only; never placed in a Bundle.
  private var ready by mutableStateOf(false)
  private var browserCleanupUncertain = false

  @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    if (requestCode != CieIdRequest) {
      super.onActivityResult(requestCode, resultCode, data)
      return
    }
    // Deliberately avoid a result registry: a pending URL must not be copied into saved state.
    if (terminal.get() || paConsumed) return
    if (attemptExpired()) { finishWith(CieLoginOutcome.TimedOut); return }
    val returned = data?.getStringExtra("URL")
    if (resultCode == Activity.RESULT_CANCELED) {
      finishWith(CieLoginOutcome.Cancelled)
    } else if (resultCode == Activity.RESULT_OK && returned != null && CieNavigationPolicy.allowsCieIdResult(returned)) {
      pendingHandoff = null
      webView?.loadUrl(returned)
    } else finishWith(CieLoginOutcome.Failed)
  }

  @SuppressLint("SetJavaScriptEnabled")
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    disableNavigationBarContrast()
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    attemptEpoch = intent.getLongExtra(AttemptEpoch, -1L)
    onBackPressedDispatcher.addCallback(this) { finishWith(CieLoginOutcome.Cancelled) }
    // A WebView state/history bundle may contain callback URLs and PA: never restore it.
    if (savedInstanceState != null || attemptEpoch < 0) {
      lifecycleScope.launch {
        browserCleanupUncertain = runCatching { CieBrowserSession.clearIdle(this@CieLoginActivity) }.isFailure
        finishWith(CieLoginOutcome.Interrupted)
      }
      return
    }
    if (authRepository.authenticationEpoch() != attemptEpoch) {
      finishWith(CieLoginOutcome.Interrupted)
      return
    }

    deadline = SystemClock.elapsedRealtime() + TimeLimitMillis
    val browser = try {
      WebView.setWebContentsDebuggingEnabled(false)
      WebView(this).also { webView = it; it.hardenForCie() }
    } catch (_: Exception) {
      browserCleanupUncertain = true
      finishWith(CieLoginOutcome.Failed)
      return
    }
    browser.setDownloadListener { url, _, _, _, _ -> refuse("download-${CieNavigationPolicy.targetOf(url)}") }
    browser.webViewClient = object : WebViewClient() {
      override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        navigate(request.url.toString(), request.isForMainFrame)

      override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        if (terminal.get() || paConsumed) return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
        val target = request.url.toString()
        if (request.isForMainFrame && CieNavigationPolicy.allowsDocument(target)) lastMainFrameRequest = target
        return interceptCieRequest(request) { url ->
          runOnUiThread {
            if (CieNavigationPolicy.isCallback(url)) acceptCallback(url, true)
            else refuse("documento-${CieNavigationPolicy.targetOf(url)}")
          }
        }
      }

      override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        if (terminal.get()) return
        if (!CieNavigationPolicy.allowsDocument(url)) {
          view.stopLoading()
          refuse("pagina-${CieNavigationPolicy.targetOf(url)}")
          return
        }
        lastDocument = url
        lastMainFrameRequest = url
        pageSequence++
        CieNavigationPolicy.providerLabel(url)?.let { provider = it }
        loading = true
      }

      override fun onPageFinished(view: WebView, url: String) {
        if (terminal.get() || paConsumed) return
        loading = false
        if (!CieNavigationPolicy.isPortalDocument(url) || view.url != url || lastDocument != url) return
        val sequence = pageSequence
        view.evaluateJavascript(CompletionScript) { raw ->
          if (terminal.get() || paConsumed || sequence != pageSequence || view.url != url || lastDocument != url || raw.length > 65_536) return@evaluateJavascript
          val json = runCatching { (JSONTokener(raw).nextValue() as? String)?.let(::JSONObject) }.getOrNull()
            ?: return@evaluateJavascript
          val callback = json.optString("callback").takeUnless { it.isBlank() || it == "null" }
          val pa = json.optString("pa").takeUnless { it.isBlank() || it == "null" }
          val callbackPa = callback?.let { CieNavigationPolicy.callbackPa(it, url, true) }
          when {
            callbackPa != null -> exchange(callbackPa)
            pa != null && CieNavigationPolicy.validPa(pa) -> exchange(pa)
            json.optBoolean("error") -> finishWith(CieLoginOutcome.Failed)
          }
        }
      }

      override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler, error: SslError?) {
        handler.cancel()
        finishWith(CieLoginOutcome.Failed)
      }

      override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame && !terminal.get() && !paConsumed) finishWith(CieLoginOutcome.Failed)
      }

      override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        finishWith(CieLoginOutcome.Failed)
        return true
      }
    }

    setContent {
      val settings by settingsRepository.observeSettings().collectAsStateWithLifecycle(initialValue = AppSettings())
      val appLock = remember { (application as? ClassevivaExpressiveApp)?.appLock }
      val allowLeaving: () -> Unit = remember(appLock) { { appLock?.allowLeaving() } }
      ClassevivaExpressiveTheme(settings = settings) {
        CompositionLocalProvider(LocalAllowAppLeaving provides allowLeaving) {
          val cieContent: @Composable () -> Unit = {
            FluidScreenSurface {
              Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                  Column(Modifier.weight(1f)) {
                    Text("Accesso con la CIE", style = MaterialTheme.typography.titleMedium)
                    // Sotto il titolo solo il portale che sta rispondendo, mai il titolo ripetuto: il
                    // lucchetto dice che e' una pagina ufficiale della federazione, non dell'app.
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      FluidIcon(
                        FluidIcons.Lock,
                        contentDescription = null,
                        size = 14.dp,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      Text(
                        provider ?: "Connessione a Spaggiari…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("cie_provider"),
                      )
                    }
                  }
                  FluidButton("Chiudi", { finishWith(CieLoginOutcome.Cancelled) }, style = FluidButtonStyle.Plain)
                }
                if (appMissing) {
                  Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Per continuare serve l’app CieID ufficiale.", style = MaterialTheme.typography.bodyLarge)
                    FluidButton("Installa CieID", ::openCieIdStore, fillWidth = true)
                    FluidButton("Riprova CieID", { pendingHandoff?.let(::openCieId) }, style = FluidButtonStyle.Tinted, fillWidth = true)
                  }
                } else {
                  Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (ready) AndroidView(factory = { browser }, modifier = Modifier.fillMaxSize().testTag("cie_browser"))
                    if (!ready || loading || exchanging) {
                      Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FluidLoading()
                        if (exchanging) Text("Sto completando l’accesso…", style = MaterialTheme.typography.bodyMedium)
                      }
                    }
                  }
                }
              }
            }
          }
          if (appLock != null) {
            FluidAppLockHost(
              lock = appLock,
              appName = "Classeviva Expressive",
              labels = FluidSecurityLabels(),
              content = cieContent,
            )
          } else {
            cieContent()
          }
        }
      }
    }
    handler.postDelayed({ finishWith(CieLoginOutcome.TimedOut) }, TimeLimitMillis)
    lifecycleScope.launch {
      val prepared = try {
        CieBrowserSession.prepare(browserOwner, browser) { finishWith(CieLoginOutcome.Interrupted) }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        browserCleanupUncertain = true
        finishWith(CieLoginOutcome.Failed)
        return@launch
      }
      if (terminal.get()) return@launch
      if (!prepared) finishWith(CieLoginOutcome.Busy) else {
        ready = true
        browser.loadUrl(CieNavigationPolicy.StartUrl)
      }
    }
  }

  private fun navigate(url: String, mainFrame: Boolean): Boolean {
    if (terminal.get() || paConsumed) return true
    if (CieNavigationPolicy.isCallback(url)) {
      acceptCallback(url, mainFrame)
      return true
    }
    if (!mainFrame) return !CieNavigationPolicy.allowsResource(url)
    if (CieNavigationPolicy.isCieIdHandoff(url) && lastDocument?.let(CieNavigationPolicy::allowsDocument) == true) {
      openCieId(url)
      return true
    }
    if (url.startsWith("intent:")) {
      val parsed = runCatching { Intent.parseUri(url, Intent.URI_INTENT_SCHEME) }.getOrNull()
      val target = parsed?.data?.toString()
      val targetPackage = parsed?.`package`
      when {
        // The portal returns to «the app» with an intent: URL naming the official package.
        target != null && CieNavigationPolicy.isCallback(target) &&
          (targetPackage == null || targetPackage == CieNavigationPolicy.CallbackScheme) -> acceptCallback(target, mainFrame)
        (targetPackage == null || targetPackage == CieIdPackage) && target != null &&
          CieNavigationPolicy.isCieIdHandoff(target) && lastDocument?.let(CieNavigationPolicy::allowsDocument) == true -> openCieId(target)
        else -> refuse("intent-${targetPackage ?: CieNavigationPolicy.hostOf(target)}")
      }
      return true
    }
    if (!CieNavigationPolicy.allowsDocument(url)) {
      refuse("documento-${CieNavigationPolicy.targetOf(url)}")
      return true
    }
    lastMainFrameRequest = url
    return false
  }

  private fun acceptCallback(url: String, mainFrame: Boolean) {
    if (terminal.get() || paConsumed) return
    // The callback is honoured only when the navigation that produced it belongs to the portal:
    // either the committed page or, for a server redirect, the request that was redirected.
    val source = lastMainFrameRequest?.takeIf(CieNavigationPolicy::isPortalDocument) ?: lastDocument
    val (pa, rejection) = CieNavigationPolicy.callbackRejection(url, source, mainFrame)
    if (pa == null) refuse(rejection ?: "callback") else exchange(pa)
  }

  private fun refuse(diagnostic: String) = finishWith(CieLoginOutcome.UnsupportedNavigation, diagnostic)

  private fun exchange(pa: String) {
    if (terminal.get() || paConsumed) return
    if (attemptExpired()) { finishWith(CieLoginOutcome.TimedOut); return }
    paConsumed = true
    exchanging = true
    webView?.stopLoading()
    val cookies = try { CookieManager.getInstance().getCookie(CieNavigationPolicy.PortalOrigin).orEmpty() }
      catch (_: Exception) { finishWith(CieLoginOutcome.Failed); return }
    // Names only: which cookies the browser holds for each portal path at the hand-over.
    for (probe in CookieProbePaths) runCatching {
      val names = CookieManager.getInstance().getCookie(probe).orEmpty().split(';').map { it.substringBefore('=').trim() }.filter(String::isNotEmpty)
      logCieDiag("cookies ${probe.removePrefix("https://")}: ${names.size} [${names.joinToString(",")}]")
    }
    logCieDiag("exchange from ${CieNavigationPolicy.targetOf(lastDocument)} via ${CieNavigationPolicy.targetOf(lastMainFrameRequest)}")
    exchangeJob = lifecycleScope.launch {
      try {
        val result = authRepository.loginWithCie(pa, cookies, expectedEpoch = attemptEpoch)
        finishWith(if (result.isSuccess) CieLoginOutcome.Success else CieLoginOutcome.Failed)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        finishWith(CieLoginOutcome.Failed)
      }
    }
  }

  private fun openCieId(url: String) {
    if (terminal.get() || paConsumed || !CieNavigationPolicy.isCieIdHandoff(url)) return
    pendingHandoff = url
    appMissing = false
    try {
      (application as? ClassevivaExpressiveApp)?.appLock?.allowLeaving()
      // Official redirect contract: no components, flags or fallback URLs supplied by web content.
      @Suppress("DEPRECATION")
      startActivityForResult(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setClassName(CieIdPackage, "it.ipzs.cieid.BaseActivity"), CieIdRequest)
    } catch (_: ActivityNotFoundException) { appMissing = true }
      catch (_: Exception) { finishWith(CieLoginOutcome.Failed) }
  }

  private fun openCieIdStore() {
    (application as? ClassevivaExpressiveApp)?.appLock?.allowLeaving()
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$CieIdPackage"))) }
  }

  private fun finishWith(outcome: CieLoginOutcome, diagnostic: String? = null) {
    if (!terminal.compareAndSet(false, true)) return
    pendingHandoff = null
    lastDocument = null
    lastMainFrameRequest = null
    pageSequence++
    handler.removeCallbacksAndMessages(null)
    exchangeJob?.cancel()
    lifecycleScope.launch(NonCancellable) {
      val cleaned = runCatching { CieBrowserSession.finish(browserOwner, webView) }.isSuccess
      val destroyed = disposeBrowser()
      val result = Intent().putExtra(Outcome, outcome.name).putExtra(CleanupComplete, cleaned && destroyed && !browserCleanupUncertain)
      diagnostic?.let(::sanitizeDiagnostic)?.let { result.putExtra(Diagnostic, it) }
      setResult(if (outcome == CieLoginOutcome.Success) Activity.RESULT_OK else Activity.RESULT_CANCELED, result)
      finish()
    }
  }

  private fun attemptExpired(): Boolean = deadline > 0 && SystemClock.elapsedRealtime() >= deadline

  override fun onResume() {
    super.onResume()
    if (!terminal.get() && attemptExpired()) finishWith(CieLoginOutcome.TimedOut)
  }

  private fun disposeBrowser(): Boolean {
    val browser = webView ?: return true
    webView = null
    val detached = runCatching { (browser.parent as? ViewGroup)?.removeView(browser) }.isSuccess
    val destroyed = runCatching { browser.destroy() }.isSuccess
    return detached && destroyed
  }

  override fun onSaveInstanceState(outState: Bundle) {
    // Framework state only: no WebView.saveState, PA, cookies or provider URL.
    super.onSaveInstanceState(outState)
  }

  override fun onDestroy() {
    handler.removeCallbacksAndMessages(null)
    // Rotation/uiMode handled by configChanges keep this instance. Any actual destruction must
    // release its owner, including an unhandled configuration change whose replacement aborts.
    terminal.set(true)
    exchangeJob?.cancel()
    lifecycleScope.launch(NonCancellable) {
      runCatching { CieBrowserSession.finish(browserOwner, webView) }
      disposeBrowser()
    }
    super.onDestroy()
  }

  companion object {
    private const val AttemptEpoch = "cie_attempt_epoch"
    private const val Outcome = "cie_outcome"
    private const val CleanupComplete = "cie_cleanup_complete"
    private const val Diagnostic = "cie_diagnostic"

    internal fun sanitizeDiagnostic(value: String): String? =
      value.lowercase(java.util.Locale.ROOT).filter { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' }.take(96).ifEmpty { null }
    private const val CieIdRequest = 4107
    private const val CieIdPackage = "it.ipzs.cieid"
    private val CookieProbePaths = listOf(
      "https://web.spaggiari.eu/", "https://web.spaggiari.eu/rest/w1/misc/whoami",
      "https://web.spaggiari.eu/home/app/default/", "https://web.spaggiari.eu/auth-p7/", "https://spaggiari.eu/",
    )
    private const val TimeLimitMillis = 15 * 60_000L
    private val CompletionScript = """
      (() => {
        if (location.origin !== 'https://web.spaggiari.eu') return null;
        const token = document.getElementById('spid-patoken');
        const error = document.getElementById('mspidauth-error-code');
        const link = Array.from(document.querySelectorAll('a[href]')).find(a => a.href.startsWith('eu.spaggiari.classevivastudente://spid-callback'));
        return JSON.stringify({pa: token ? token.value : null, callback: link ? link.href : null, error: !!(error && error.value && error.value.trim())});
      })()
    """.trimIndent()
  }
}
