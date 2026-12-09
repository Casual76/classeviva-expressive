package dev.antigravity.classevivaexpressive.wear.delivery.watch

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.wearable.ChannelClient
import dev.antigravity.classevivaexpressive.wear.delivery.AndroidApkInspector
import dev.antigravity.classevivaexpressive.wear.delivery.Sha256
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkExpectation
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkIdentity
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkOffer
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkVerifier
import dev.antigravity.classevivaexpressive.wear.delivery.WatchChannel
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryCodec
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryPaths
import dev.antigravity.classevivaexpressive.wear.delivery.WatchHello
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestResult
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestSource
import dev.antigravity.classevivaexpressive.wear.delivery.WatchRelease
import dev.antigravity.fluidengine.foundation.AvailableAppUpdate
import dev.antigravity.fluidengine.net.EngineHttp
import dev.antigravity.fluidengine.update.AndroidAppUpdateInstaller
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Cio' che l'app orologio da' all'installatore. Niente qui sa di che app si tratta. */
public data class WatchInstallerConfig(
  val paths: WatchDeliveryPaths,
  /** Il meta-data dell'app orologio (vedi [AndroidApkInspector]). */
  val markerKey: String,
  /** Il manifest, per l'aggiornamento da solo quando il telefono manca da una settimana; null lo spegne. */
  val manifest: WatchManifestSource? = null,
  val userAgent: String = "WatchDelivery",
)

/**
 * Le notifiche dell'installazione sull'orologio: le scrive l'app (testi, icona, canale). [confirm] riprende la conferma
 * che Android chiede; [retry] riprova con l'APK gia' verificato. Una notifica non e' l'unica strada: l'app, aperta,
 * chiama [WatchSelfInstaller.resumeConfirmation].
 */
public interface WatchInstallNotifier {
  public fun show(context: Context, status: WatchInstallStatus, confirm: PendingIntent?, retry: PendingIntent?)
  public fun clear(context: Context)

  public companion object {
    public val None: WatchInstallNotifier = object : WatchInstallNotifier {
      override fun show(context: Context, status: WatchInstallStatus, confirm: PendingIntent?, retry: PendingIntent?) = Unit
      override fun clear(context: Context) = Unit
    }
  }
}

/** L'`Application` dell'orologio che tiene l'installatore: i ricevitori, l'attivita' e il lavoro lo chiedono qui. */
public interface WatchInstallerHost {
  public val watchInstaller: WatchSelfInstaller
}

/**
 * L'installazione sull'orologio: la quarta parte della consegna, lato orologio.
 *
 * Riceve l'offerta del telefono, decide ([WatchInstallRules.decideOffer]), riceve l'APK sul canale del Data Layer, lo
 * **riverifica** (pacchetto, versionCode piu' alto dell'installato, SHA-256, dimensione, firma uguale alla propria,
 * segno dell'app orologio) e lo installa con PackageInstaller. Tutto sopravvive allo schermo spento e alla morte del
 * processo: lo stato e' nelle preferenze, e l'APK verificato resta (`ready.apk`) finche' l'installazione non riesce,
 * cosi' un «Riprova» o una conferma annullata non chiedono di rimandare decine di MB sul Bluetooth.
 *
 * La conferma di Android, quando serve (l'app non e' la propria installatrice di riferimento), e' recuperabile: un
 * `PendingIntent` per sessione ([WatchInstallConfirmationActivity]) nella notifica e all'apertura dell'app.
 *
 * Il telefono e' la strada normale; [selfUpdate] copre il telefono assente da una settimana (in carica, su Wi-Fi:
 * [WatchSelfUpdateWorker]).
 */
public class WatchSelfInstaller internal constructor(
  context: Context,
  private val config: WatchInstallerConfig,
  private val notifier: WatchInstallNotifier,
  private val scope: CoroutineScope,
  private val wear: WatchWearPort,
  private val identity: WatchApkIdentity,
  private val io: CoroutineDispatcher,
  /** L'ora, per scadenze e «telefono visto». */
  private val now: () -> Long,
  /** Un orologio monotono, per accorgersi di un trasferimento fermo. */
  private val elapsed: () -> Long,
) {
  public constructor(
    context: Context,
    config: WatchInstallerConfig,
    notifier: WatchInstallNotifier = WatchInstallNotifier.None,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
  ) : this(
    context = context,
    config = config,
    notifier = notifier,
    scope = scope,
    wear = PlayServicesWatchWear(context.applicationContext),
    identity = AndroidApkInspector(context.applicationContext, config.markerKey),
    io = Dispatchers.IO,
    now = System::currentTimeMillis,
    elapsed = SystemClock::elapsedRealtime,
  )

  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
  private val verifier = WatchApkVerifier(identity::inspect)
  private val directory = File(appContext.filesDir, "watch-delivery")
  private val incoming = File(directory, "incoming.apk")
  private val ready = File(directory, "ready.apk")
  private val lock = Mutex()
  private var progressJob: Job? = null
  private var expiryJob: Job? = null

  private val _status = MutableStateFlow<WatchInstallStatus?>(null)

  /** Dove e' l'ultima consegna, o null se non ce n'e' una da dire. */
  public val status: StateFlow<WatchInstallStatus?> = _status.asStateFlow()

  /** Lo stato salvato e' stato riletto: i messaggi e i tocchi aspettano questo, non lo stato vuoto di un processo nuovo. */
  private val restored = CompletableDeferred<Unit>()

  init {
    // Letto su IO: l'installatore nasce con l'Application, sul filo principale.
    scope.launch {
      try {
        lock.withLock { restore() }
      } finally {
        restored.complete(Unit)
      }
    }
  }

  /**
   * Fa [block] nello scope dell'installatore. Per il servizio del Data Layer: aspetta il [Job] per un po' (per tenere
   * vivo il processo) senza annullarlo se ci mette di piu' (una verifica lenta, una sessione di PackageInstaller).
   */
  public fun launch(block: suspend WatchSelfInstaller.() -> Unit): Job = scope.launch { block() }

  /** Vero se [path] e' un indirizzo della consegna (per smistare i messaggi del servizio). */
  public fun handles(path: String): Boolean = path in config.paths.all

  public var autoUpdate: Boolean
    get() = prefs.getBoolean(KeyAuto, true)
    set(value) {
      prefs.edit().putBoolean(KeyAuto, value).apply()
    }

  /** L'ultima volta che il telefono si e' fatto sentire (un'offerta, una richiesta, uno stato pubblicato). */
  public val phoneSeenAtMillis: Long get() = prefs.getLong(KeyPhoneSeen, 0L)

  public fun notePhoneSeen() {
    prefs.edit().putLong(KeyPhoneSeen, now()).apply()
  }

  /** Vero se c'e' un APK verificato da installare (per «Riprova»). */
  public val canRetry: Boolean get() = ready.isFile && prefs.getLong(KeyReadyCode, -1L) > 0L

  public fun hello(): WatchHello = WatchHello(
    versionName = identity.ownVersionName(),
    versionCode = identity.ownVersionCode(),
    canInstallPackages = canInstallPackages(),
    autoUpdate = autoUpdate,
    sdkInt = Build.VERSION.SDK_INT,
  )

  /**
   * Manda il saluto a [nodeId], o a tutti i nodi collegati (il telefono): all'avvio dell'app, dopo un aggiornamento,
   * quando il telefono lo chiede. Con lo stato in sospeso, se ce n'e' uno: il telefono che l'aveva perso lo ritrova.
   */
  public suspend fun announce(nodeId: String? = null) {
    val targets = nodeId?.let(::listOf) ?: safely("nodi collegati") { wear.connectedNodes() }.orEmpty()
    val bytes = WatchDeliveryCodec.encode(hello())
    var reached = false
    for (target in targets) {
      if (send(target, config.paths.hello, bytes)) reached = true
      _status.value?.let { send(target, config.paths.status, WatchDeliveryCodec.encode(it)) }
    }
    if (reached) notePhoneSeen()
  }

  /** Un messaggio del telefono sugli indirizzi della consegna. Vero se era suo. */
  public suspend fun onMessage(nodeId: String, path: String, data: ByteArray): Boolean {
    restored.await()
    when (path) {
      config.paths.helloRequest -> {
        notePhoneSeen()
        announce(nodeId)
      }
      config.paths.offer -> {
        notePhoneSeen()
        val offer = WatchDeliveryCodec.decodeOffer(data) ?: return true
        onOffer(nodeId, offer)
      }
      else -> return false
    }
    return true
  }

  public suspend fun onOffer(nodeId: String, offer: WatchApkOffer): Unit = restored.await().let { lock.withLock {
    prefs.edit().putString(KeyChannel, WatchChannel.parse(offer.channel).word).apply()
    val decision = WatchInstallRules.decideOffer(
      offer = offer,
      installedVersionCode = identity.ownVersionCode(),
      autoUpdate = autoUpdate,
      current = _status.value,
      readyVersionCode = prefs.getLong(KeyReadyCode, -1L).takeIf { it > 0 && ready.isFile },
    )
    when (decision) {
      is OfferDecision.Decline -> {
        // Una risposta, non uno stato: l'orologio non ha niente in corso da mostrare.
        send(nodeId, config.paths.status, WatchDeliveryCodec.encode(statusOf(offer, WatchInstallPhase.Decline, reason = decision.reason)))
      }
      is OfferDecision.Resume -> {
        prefs.edit().putString(KeyNode, nodeId).commit()
        report(decision.status)
      }
      OfferDecision.InstallReady -> {
        prefs.edit().putString(KeyNode, nodeId).commit()
        installReady()
      }
      OfferDecision.Accept -> {
        prefs.edit()
          .putString(KeyNode, nodeId)
          .putString(KeyOffer, WatchDeliveryCodec.offerToText(offer))
          .putLong(KeyOfferAt, now())
          .commit()
        withContext(io) { incoming.delete() }
        scheduleExpiry(offer.versionCode)
        report(statusOf(offer, WatchInstallPhase.Accept))
      }
    }
  } }

  /** Il telefono ha aperto il canale dell'APK. */
  public suspend fun onChannelOpened(channel: ChannelClient.Channel) {
    restored.await()
    if (channel.path != config.paths.apk) return
    val offer = lock.withLock {
      val accepted = acceptedOffer(channel.nodeId)
      withContext(io) {
        directory.mkdirs()
        // Un APK a meta' di un'altra ricezione (o di nessuna) non serve a niente.
        incoming.delete()
      }
      if (accepted != null) {
        expiryJob?.cancel()
        report(statusOf(accepted, WatchInstallPhase.Receiving))
        progressJob?.cancel()
        progressJob = scope.launch { watchProgress(channel, accepted) }
      }
      accepted
    }
    if (offer == null) {
      safely("chiusura del canale") { wear.close(channel) }
      return
    }
    // Fuori dal lock: la ricezione puo' durare, e il controllo dei byte fermi ([watchProgress]) deve poter chiudere il
    // canale e dire «non riuscito» intanto.
    try {
      wear.receiveFile(channel, incoming)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      progressJob?.cancel()
      lock.withLock {
        // Il controllo dei byte fermi chiude il canale e dice gia' perche' («transfer-timeout»): l'errore della
        // ricezione che ne segue non deve coprirlo con un generico «receive».
        val already = _status.value
        if (already?.phase != WatchInstallPhase.Failed || already.versionCode != offer.versionCode) {
          fail(offer.versionCode, offer.versionName, "receive")
        }
      }
      Log.w(Tag, "ricezione non avviata: ${error.javaClass.simpleName}")
    }
  }

  /** Il canale si e' chiuso: l'APK e' tutto arrivato (o no). */
  public suspend fun onInputClosed(channel: ChannelClient.Channel, closeReason: Int): Unit = restored.await().let { lock.withLock {
    if (channel.path != config.paths.apk) return@withLock
    progressJob?.cancelAndJoin()
    progressJob = null
    try {
      val offer = acceptedOffer(channel.nodeId) ?: run {
        // Una ricezione gia' chiusa come fallita (fermo, scaduta): il file a meta' si toglie.
        withContext(io) { incoming.delete() }
        return@withLock
      }
      val complete = closeReason == ChannelClient.ChannelCallback.CLOSE_REASON_NORMAL &&
        withContext(io) { incoming.length() } == offer.sizeBytes
      if (!complete) {
        fail(offer.versionCode, offer.versionName, "transfer-interrupted")
        return@withLock
      }
      val rejection = withContext(io) { verifier.verify(incoming, expectation(offer.versionCode, offer.sha256, offer.sizeBytes)) }
      if (rejection != null) {
        withContext(io) { incoming.delete() }
        fail(offer.versionCode, offer.versionName, rejection.token)
        return@withLock
      }
      keepReady(incoming, offer.versionCode, offer.versionName, offer.sha256, offer.sizeBytes)
      prefs.edit().remove(KeyOffer).commit()
      installReady()
    } finally {
      withContext(NonCancellable) { safely("chiusura del canale") { wear.close(channel) } }
    }
  } }

  /**
   * Il risultato di una sessione di PackageInstaller ([WatchInstallResultReceiver]). Arriva anche al processo nuovo,
   * dopo che l'aggiornamento ha sostituito l'app: la sessione si riconosce dall'id salvato.
   */
  public suspend fun onInstallResult(intent: Intent): Unit = restored.await().let { lock.withLock {
    val session = intent.getIntExtra(ExtraSession, -1)
    if (session < 0 || session != prefs.getInt(KeySession, -2)) return@withLock
    val code = prefs.getLong(KeyReadyCode, -1L)
    val name = prefs.getString(KeyReadyName, "").orEmpty()
    if (code <= 0) return@withLock
    val outcome = WatchInstallRules.installOutcome(intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE))
    when (outcome.phase) {
      WatchInstallPhase.AwaitingConfirmation -> {
        val confirmation = intent.confirmationIntent()
        if (confirmation == null) {
          fail(code, name, "confirmation-unavailable")
        } else {
          WatchInstallConfirmationActivity.create(appContext, session, confirmation)
          report(WatchInstallStatus(WatchInstallPhase.AwaitingConfirmation, code, name))
        }
      }
      WatchInstallPhase.Installed -> finishInstalled(code, name)
      else -> {
        val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        Log.w(Tag, "installazione non riuscita: ${outcome.reason} ${detail.orEmpty().take(120)}")
        fail(code, name, outcome.reason ?: "install")
      }
    }
  } }

  /**
   * Il tocco sulla notifica o sulla riga dell'app: riprende la conferma di Android se ce n'e' una in attesa, se no
   * riprova con l'APK verificato. Senza il permesso di installare apre le impostazioni (dove Wear OS le ha).
   */
  public fun confirmOrRetry(): Job = scope.launch {
    restored.await()
    if (resumeConfirmation()) return@launch
    lock.withLock { installReady() }
  }

  /** Riapre la conferma di Android in attesa. Vero se c'era. Da un tocco visibile o dall'app aperta. */
  public fun resumeConfirmation(): Boolean {
    val current = _status.value ?: return false
    if (current.phase != WatchInstallPhase.AwaitingConfirmation) return false
    val pending = WatchInstallConfirmationActivity.find(appContext, prefs.getInt(KeySession, -1)) ?: return false
    return runCatching {
      @Suppress("DEPRECATION")
      pending.send()
      true
    }.getOrDefault(false)
  }

  /** Il pacchetto e' stato sostituito (`MY_PACKAGE_REPLACED`): se era il nostro aggiornamento, e' installato. */
  public suspend fun onPackageReplaced() {
    restored.await()
    lock.withLock {
      val code = prefs.getLong(KeyReadyCode, -1L)
      if (code > 0 && identity.ownVersionCode() >= code) finishInstalled(code, prefs.getString(KeyReadyName, "").orEmpty())
    }
    announce()
  }

  /**
   * L'aggiornamento da solo (vedi [WatchSelfUpdateWorker]): col telefono assente da una settimana legge il manifest,
   * scarica con `engine-update` sulla rete dell'orologio, verifica e installa. Vero se non c'era niente da fare o se e'
   * andato; falso se va ritentato.
   */
  public suspend fun selfUpdate(): Boolean {
    restored.await()
    if (!WatchInstallRules.selfUpdateDue(phoneSeenAtMillis, now(), autoUpdate)) return true
    // Senza il permesso di installare non serve scaricare: va concesso dal telefono (prima installazione), non riprovando.
    if (!canInstallPackages()) return true
    val manifest = config.manifest ?: return true
    val channel = WatchChannel.parse(prefs.getString(KeyChannel, null))
    val release = when (val result = manifest.latest(channel)) {
      is WatchManifestResult.Found -> result.release
      is WatchManifestResult.Unreachable -> return false
      else -> return true
    }
    if (release.versionCode <= identity.ownVersionCode()) return true
    val http = EngineHttp(userAgent = config.userAgent)
    val file = try {
      AndroidAppUpdateInstaller(appContext, http).download(release.toAvailableUpdate())
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      Log.i(Tag, "download da solo non riuscito: ${error.javaClass.simpleName}")
      return false
    }
    return try {
      // Un rifiuto che non passa (firma, permesso, «Annulla») chiude il giro; solo i guasti che passano si ritentano.
      installDownloaded(file, release) || !WatchInstallRules.selfUpdateRetry(_status.value?.reason)
    } finally {
      withContext(io + NonCancellable) { file.delete() }
    }
  }

  /** Un APK arrivato da un'altra strada (il download da solo): stessa verifica, stessa installazione. */
  public suspend fun installDownloaded(file: File, release: WatchRelease): Boolean = lock.withLock {
    val rejection = withContext(io) { verifier.verify(file, expectation(release.versionCode, release.sha256, release.sizeBytes)) }
    if (rejection != null) {
      fail(release.versionCode, release.versionName, rejection.token)
      return@withLock false
    }
    keepReady(file, release.versionCode, release.versionName, release.sha256, release.sizeBytes)
    installReady()
    _status.value?.phase != WatchInstallPhase.Failed
  }

  // -------------------------------------------------------------------------------------------------------------------

  private fun expectation(code: Long, sha256: String, size: Long) = WatchApkExpectation(
    packageName = appContext.packageName,
    versionCode = code,
    sha256 = sha256,
    sizeBytes = size,
    signerDigests = identity.ownSigners(),
    newerThanVersionCode = identity.ownVersionCode(),
  )

  private suspend fun keepReady(file: File, code: Long, name: String, sha: String, size: Long) {
    withContext(io) {
      directory.mkdirs()
      if (file.absolutePath != ready.absolutePath) {
        file.copyTo(ready, overwrite = true)
        if (file.absolutePath == incoming.absolutePath) incoming.delete()
      }
    }
    prefs.edit().putLong(KeyReadyCode, code).putString(KeyReadyName, name).putString(KeyReadySha, sha)
      .putLong(KeyReadySize, size).commit()
  }

  /** Installa l'APK verificato. Lo riverifica: fra la ricezione e il tocco su «Riprova» puo' essere passato un giorno. */
  private suspend fun installReady() {
    val code = prefs.getLong(KeyReadyCode, -1L)
    if (code <= 0 || !ready.isFile) return
    val name = prefs.getString(KeyReadyName, "").orEmpty()
    val sha = prefs.getString(KeyReadySha, "").orEmpty()
    val size = prefs.getLong(KeyReadySize, ready.length())
    val rejection = withContext(io) { verifier.verify(ready, expectation(code, sha, size)) }
    if (rejection != null) {
      if (rejection == dev.antigravity.classevivaexpressive.wear.delivery.WatchApkRejection.NotNewer) {
        // Gia' installata per un'altra strada: niente da fare, e l'APK non serve piu'.
        finishInstalled(code, name)
      } else {
        clearReady()
        fail(code, name, rejection.token)
      }
      return
    }
    if (!appContext.packageManager.canRequestPackageInstalls()) {
      fail(code, name, "install-permission")
      return
    }
    val installer = appContext.packageManager.packageInstaller
    prefs.getInt(KeySession, -1).takeIf { it >= 0 }?.let { old -> runCatching { installer.abandonSession(old) } }
    try {
      val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(appContext.packageName)
        setSize(ready.length())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setPackageSource(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
      }
      val session = installer.createSession(params)
      prefs.edit().putInt(KeySession, session).commit()
      report(WatchInstallStatus(WatchInstallPhase.Installing, code, name))
      withContext(io) {
        installer.openSession(session).use { opened ->
          ready.inputStream().use { input ->
            opened.openWrite("base.apk", 0, ready.length()).use { output ->
              input.copyTo(output)
              opened.fsync(output)
            }
          }
          val callback = Intent(appContext, WatchInstallResultReceiver::class.java)
            .setAction(WatchInstallResultReceiver.Action)
            .putExtra(ExtraSession, session)
          // Mutabile: PackageInstaller ci scrive dentro l'esito.
          val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
          opened.commit(PendingIntent.getBroadcast(appContext, session, callback, flags).intentSender)
        }
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      Log.w(Tag, "sessione non avviata: ${error.javaClass.simpleName}")
      fail(code, name, "install")
    }
  }

  private suspend fun finishInstalled(code: Long, name: String) {
    report(WatchInstallStatus(WatchInstallPhase.Installed, code, name))
    clearReady()
    prefs.edit().remove(KeySession).remove(KeyOffer).commit()
  }

  private suspend fun clearReady() {
    withContext(io) { ready.delete() }
    prefs.edit().remove(KeyReadyCode).remove(KeyReadyName).remove(KeyReadySha).remove(KeyReadySize).commit()
  }

  private suspend fun fail(code: Long, name: String, reason: String) {
    prefs.edit().remove(KeyOffer).commit()
    report(WatchInstallStatus(WatchInstallPhase.Failed, code, name, reason = reason))
  }

  private suspend fun report(status: WatchInstallStatus) {
    _status.value = status
    prefs.edit().putString(KeyStatus, WatchDeliveryCodec.statusToText(status)).apply()
    showNotification(status)
    prefs.getString(KeyNode, null)?.let { node -> send(node, config.paths.status, WatchDeliveryCodec.encode(status)) }
  }

  private fun showNotification(status: WatchInstallStatus) {
    runCatching {
      when (status.phase) {
        WatchInstallPhase.Installed, WatchInstallPhase.Decline, WatchInstallPhase.Accept -> notifier.clear(appContext)
        else -> notifier.show(
          appContext,
          status,
          confirm = if (status.phase == WatchInstallPhase.AwaitingConfirmation) {
            WatchInstallConfirmationActivity.find(appContext, prefs.getInt(KeySession, -1))
          } else {
            null
          },
          retry = if (status.phase == WatchInstallPhase.Failed && canRetry) WatchUpdateActionReceiver.retryIntent(appContext) else null,
        )
      }
    }
  }

  private suspend fun watchProgress(channel: ChannelClient.Channel, offer: WatchApkOffer) {
    val throttle = ProgressThrottle()
    var lastBytes = -1L
    var lastByteAt = elapsed()
    val startedAt = lastByteAt
    while (scope.isActive) {
      delay(ProgressPollMillis)
      val now = elapsed()
      val bytes = incoming.length()
      if (bytes != lastBytes) {
        lastBytes = bytes
        lastByteAt = now
      }
      if (now - lastByteAt > StallMillis || now - startedAt > TransferDeadlineMillis) {
        // Prima si chiude il canale (sblocca chi aspetta i byte), poi si dice com'e' andata.
        safely("chiusura del canale fermo") { wear.close(channel) }
        lock.withLock { fail(offer.versionCode, offer.versionName, "transfer-timeout") }
        return
      }
      val fraction = (bytes.toFloat() / offer.sizeBytes.coerceAtLeast(1)).coerceIn(0f, 1f)
      if (throttle.accept((fraction * 100).toInt(), now)) {
        report(statusOf(offer, WatchInstallPhase.Receiving, progress = fraction))
      }
    }
  }

  private fun scheduleExpiry(code: Long) {
    expiryJob?.cancel()
    expiryJob = scope.launch {
      delay(OfferTtlMillis)
      lock.withLock {
        val offer = WatchDeliveryCodec.offerFromText(prefs.getString(KeyOffer, null))
        if (offer?.versionCode == code && _status.value?.phase == WatchInstallPhase.Accept) {
          fail(code, offer.versionName, "offer-expired")
        }
      }
    }
  }

  private fun acceptedOffer(node: String): WatchApkOffer? {
    if (node != prefs.getString(KeyNode, null)) return null
    if (now() - prefs.getLong(KeyOfferAt, 0L) > OfferTtlMillis) return null
    return WatchDeliveryCodec.offerFromText(prefs.getString(KeyOffer, null))
  }

  private suspend fun restore() {
    // Un APK a meta' di una ricezione interrotta dalla morte del processo: in un processo nuovo nessun canale lo sta
    // scrivendo, e la prossima offerta lo riceve da capo.
    withContext(io) { incoming.delete() }
    val saved = WatchDeliveryCodec.statusFromText(prefs.getString(KeyStatus, null))
    val session = prefs.getInt(KeySession, -1)
    val info = if (session >= 0) runCatching { appContext.packageManager.packageInstaller.getSessionInfo(session) }.getOrNull() else null
    // Prima di Android 10 la sessione non dice se e' stata consegnata: se c'e' ancora, la si lascia finire (l'esito
    // arriva al ricevitore). Wear OS 3 e successivi sono tutti Android 11+.
    val committed = info != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || info.isCommitted)
    val restored = WatchInstallRules.restore(saved, identity.ownVersionCode(), committed, sessionExists = info != null)
    if (restored == null) {
      prefs.edit().remove(KeyStatus).apply()
      // Un APK di una versione ormai superata non serve piu'.
      if (prefs.getLong(KeyReadyCode, -1L) in 1..identity.ownVersionCode()) clearReady()
      return
    }
    _status.value = restored
    if (restored != saved) {
      prefs.edit().putString(KeyStatus, WatchDeliveryCodec.statusToText(restored)).apply()
      if (restored.phase == WatchInstallPhase.Installed) clearReady()
    }
    showNotification(restored)
  }

  private fun canInstallPackages(): Boolean = runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

  private fun statusOf(offer: WatchApkOffer, phase: String, progress: Float = 0f, reason: String? = null) =
    WatchInstallStatus(phase = phase, versionCode = offer.versionCode, versionName = offer.versionName, progress = progress, reason = reason)

  private suspend fun send(node: String, path: String, bytes: ByteArray): Boolean =
    withTimeoutOrNull(SendWaitMillis) {
      safely("messaggio $path") { wear.send(node, path, bytes) } != null
    } == true

  private suspend fun <T> safely(what: String, block: suspend () -> T): T? = try {
    block()
  } catch (cancelled: CancellationException) {
    kotlinx.coroutines.currentCoroutineContext()[Job]?.let { if (!it.isActive) throw cancelled }
    null
  } catch (error: Exception) {
    Log.i(Tag, "$what non riuscito: ${error.javaClass.simpleName}")
    null
  } catch (linkage: LinkageError) {
    Log.i(Tag, "$what: Play services assente")
    null
  }

  @Suppress("DEPRECATION")
  private fun Intent.confirmationIntent(): Intent? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else getParcelableExtra(Intent.EXTRA_INTENT)

  private fun WatchRelease.toAvailableUpdate() = AvailableAppUpdate(
    version = versionName,
    changelog = changelog,
    releaseTag = "",
    apkAsset = "watch-self-update-$versionCode.apk",
    downloadUrl = downloadUrl,
    sizeBytes = sizeBytes,
    sha256 = sha256,
  )

  public companion object {
    private const val Tag = "WatchSelfInstaller"
    private const val PrefsName = "watch_delivery_watch"
    public const val ExtraSession: String = "dev.antigravity.classevivaexpressive.wear.delivery.SESSION"
    private const val KeyAuto = "auto"
    private const val KeyPhoneSeen = "phone_seen_at"
    private const val KeyChannel = "channel"
    private const val KeyNode = "node"
    private const val KeyOffer = "offer"
    private const val KeyOfferAt = "offer_at"
    private const val KeyStatus = "status"
    private const val KeySession = "session"
    private const val KeyReadyCode = "ready_code"
    private const val KeyReadyName = "ready_name"
    private const val KeyReadySha = "ready_sha"
    private const val KeyReadySize = "ready_size"

    /** Un'offerta accettata e mai arrivata scade: l'orologio non resta «in attesa» per sempre. */
    private const val OfferTtlMillis = 30 * 60_000L

    /** Un trasferimento che non muove byte per tanto e' morto. */
    private const val StallMillis = 30_000L

    /** Il massimo, anche se va avanti piano. */
    private const val TransferDeadlineMillis = 15 * 60_000L
    private const val ProgressPollMillis = 1_000L
    private const val SendWaitMillis = 5_000L

    /** Lo SHA-256 dei byte, per chi deve dirlo nei registri senza dire il file. */
    internal fun fingerprint(bytes: ByteArray): String = Sha256.of(bytes).take(12)
  }
}
