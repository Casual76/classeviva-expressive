package dev.antigravity.classevivaexpressive.wear.delivery.phone

import android.content.Context
import android.util.Log
import androidx.work.ForegroundInfo
import dev.antigravity.classevivaexpressive.wear.delivery.AndroidApkInspector
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkExpectation
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkIdentity
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkOffer
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkVerifier
import dev.antigravity.classevivaexpressive.wear.delivery.WatchChannel
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryCodec
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryPaths
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryText
import dev.antigravity.classevivaexpressive.wear.delivery.WatchHello
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestResult
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestSource
import dev.antigravity.classevivaexpressive.wear.delivery.WatchRelease
import dev.antigravity.fluidengine.foundation.AvailableAppUpdate
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.net.EngineHttp
import dev.antigravity.fluidengine.transfer.FluidTransferRequest
import dev.antigravity.fluidengine.transfer.FluidTransfers
import dev.antigravity.fluidengine.update.AndroidAppUpdateInstaller
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Cio' che l'app da' alla consegna dal telefono. Niente qui sa di che app si tratta.
 *
 * @param paths gli indirizzi del Data Layer (gli stessi dell'orologio, e nei filtri dei due manifest).
 * @param capability la capability che l'app orologio dichiara: dice se l'app e' sull'orologio.
 * @param manifest il manifest delle build per l'orologio.
 * @param markerKey il meta-data che distingue l'APK dell'orologio (vedi [AndroidApkInspector]).
 * @param channel la linea di rilascio, chiesta a ogni controllo (e' un'impostazione e puo' cambiare).
 * @param downloadTitle il nome del download nella coda dei trasferimenti e nella sua notifica.
 */
public class WatchDeliveryPhoneConfig(
  public val paths: WatchDeliveryPaths,
  public val capability: String,
  public val manifest: WatchManifestSource,
  public val markerKey: String,
  public val channel: () -> WatchChannel = { WatchChannel.Stable },
  public val downloadTitle: (WatchRelease) -> String = { it.versionName },
  public val userAgent: String = "WatchDelivery",
  public val checkIntervalMillis: Long = DefaultCheckIntervalMillis,
) {
  public companion object {
    /** Un controllo automatico ogni sei ore al piu', a ogni saluto dell'orologio. */
    public const val DefaultCheckIntervalMillis: Long = 6L * 60 * 60 * 1000
  }
}

/** Com'e' collegato l'orologio. */
public sealed interface WatchLink {
  /** Non ancora guardato. */
  public data object Unknown : WatchLink

  /** Il Data Layer non c'e' (Play services assente o non aggiornato). */
  public data object Unavailable : WatchLink

  /** Nessun orologio collegato al telefono. */
  public data object NoWatch : WatchLink

  /**
   * Un orologio collegato senza l'app, o con una versione che non conosce la consegna (non dichiara la capability):
   * per tutti e due la strada e' la prima installazione dal telefono.
   */
  public data class AppMissing(val nodeId: String, val name: String) : WatchLink

  /** L'app c'e'. [hello] e' l'ultimo saluto (la versione), null finche' non arriva. */
  public data class Connected(val nodeId: String, val name: String, val hello: WatchHello?, val seenAtMillis: Long) : WatchLink
}

/** Tutto quello che la pagina «Orologio» mostra. */
public data class WatchDeliveryState(
  val link: WatchLink = WatchLink.Unknown,
  val phase: WatchUpdatePhase = WatchUpdatePhase.Idle,
  /** Aggiornare l'orologio da solo quando esce una build. */
  val autoUpdate: Boolean = true,
  val lastCheckedAtMillis: Long = 0L,
  val refreshing: Boolean = false,
)

/**
 * Le notifiche della consegna dal telefono: le scrive l'app (testi, icona, canale). Una notifica non e' l'unica
 * strada: la pagina mostra lo stesso stato.
 */
public interface WatchDeliveryNotifier {
  /** Una fase nuova: l'app mostra, aggiorna o toglie la sua notifica. [watchName] e' il nome dell'orologio, se si sa. */
  public fun onPhase(context: Context, phase: WatchUpdatePhase, watchName: String?)

  /** La notifica del servizio in primo piano mentre l'APK va all'orologio; null per non chiederlo. */
  public fun sendingForeground(context: Context, phase: WatchUpdatePhase): ForegroundInfo?

  public companion object {
    public val None: WatchDeliveryNotifier = object : WatchDeliveryNotifier {
      override fun onPhase(context: Context, phase: WatchUpdatePhase, watchName: String?) = Unit
      override fun sendingForeground(context: Context, phase: WatchUpdatePhase): ForegroundInfo? = null
    }
  }
}

/** L'`Application` del telefono che tiene la consegna: il lavoro d'invio e il ricevitore «Riprova» la chiedono qui. */
public interface WatchDeliveryPhoneHost {
  /** Null se questa versione non offre la consegna, anche quando resta un lavoro in coda. */
  public val watchDeliveryPhone: WatchDeliveryPhone?
}

/** Nessuna build per l'orologio pubblicata: la prima installazione non ha niente da mandare. */
public class WatchReleaseNotPublishedException : IllegalStateException("nessuna build per l'orologio pubblicata")

/**
 * La consegna dell'app orologio dal telefono: la terza delle quattro parti (manifest, verifica, **invio**,
 * installazione sull'orologio).
 *
 * Ogni saluto dell'orologio porta la sua versione; il telefono la confronta col manifest ([WatchManifestSource]),
 * scarica la build con la coda di `engine-transfer` (riprende dopo una caduta; quella automatica solo su una rete che
 * non costa), la **verifica** ([WatchApkVerifier]: pacchetto, segno dell'orologio, versionCode piu' alto di quello
 * installato, SHA-256, dimensione e firma uguale a quella di questa app) e solo allora la offre all'orologio. Se
 * l'orologio accetta, l'APK va sul canale del Data Layer in un lavoro di WorkManager ([WatchApkSendWorker]), che
 * sopravvive alla pagina chiusa. L'orologio lo riverifica e lo installa ([dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchSelfInstaller]).
 *
 * L'APK verificato resta (`ready.apk`, al piu' una settimana): un «Riprova» o un orologio tornato vicino non chiedono
 * di riscaricarlo.
 */
public class WatchDeliveryPhone internal constructor(
  context: Context,
  private val config: WatchDeliveryPhoneConfig,
  private val notifier: WatchDeliveryNotifier,
  private val scope: CoroutineScope,
  private val wear: PhoneWearPort,
  downloadQueue: () -> WatchDownloadQueue,
  private val sendScheduler: WatchSendScheduler,
  private val identity: WatchApkIdentity,
  private val io: CoroutineDispatcher,
  private val now: () -> Long,
) {
  public constructor(
    context: Context,
    config: WatchDeliveryPhoneConfig,
    notifier: WatchDeliveryNotifier = WatchDeliveryNotifier.None,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
  ) : this(
    context = context,
    config = config,
    notifier = notifier,
    scope = scope,
    wear = PlayServicesPhoneWear(context.applicationContext),
    downloadQueue = { FluidTransfersQueue(FluidTransfers.from(context.applicationContext)) },
    sendScheduler = WorkManagerSendScheduler(context.applicationContext),
    identity = AndroidApkInspector(context.applicationContext, config.markerKey),
    io = Dispatchers.IO,
    now = System::currentTimeMillis,
  )

  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
  private val verifier = WatchApkVerifier(identity::inspect)
  private val downloads: WatchDownloadQueue by lazy(downloadQueue)
  private val directory = File(appContext.filesDir, "watch-delivery")
  private val readyFile = File(directory, "ready.apk")
  private val lock = Mutex()
  private val sendLock = Mutex()
  private val started = AtomicBoolean(false)
  private var transferJob: Job? = null
  private var offerJob: Job? = null

  /** Lo stato salvato e' stato riletto: messaggi e tocchi aspettano questo, non lo stato vuoto di un processo nuovo. */
  private val restored = CompletableDeferred<Unit>()

  private val _state = MutableStateFlow(WatchDeliveryState())

  /** Lo stato per la pagina e le notifiche. */
  public val state: StateFlow<WatchDeliveryState> = _state.asStateFlow()

  private var phase: WatchUpdatePhase
    get() = _state.value.phase
    set(value) = _state.update { it.copy(phase = value) }

  /**
   * Una volta per processo (dall'`Application`): rilegge lo stato salvato, segue il download in corso (che puo' finire
   * in un processo nuovo, nel lavoro della coda) e chiede all'orologio chi e'.
   */
  public fun start() {
    if (!started.compareAndSet(false, true)) return
    scope.launch {
      try {
        lock.withLock { restore() }
      } finally {
        restored.complete(Unit)
      }
      followTransfers()
      scope.launch {
        _state.map { it.phase to watchName() }.distinctUntilChanged().collect { (current, name) ->
          runCatching { notifier.onPhase(appContext, current, name) }
        }
      }
      refresh()
    }
  }

  /** Guarda chi e' collegato e chiede il saluto all'orologio con l'app. Per l'apertura della pagina e «Aggiorna». */
  public suspend fun refresh() {
    _state.update { it.copy(refreshing = true) }
    try {
      val connected = safely("nodi collegati") { wear.connectedNodes() }
      if (connected == null) {
        _state.update { it.copy(link = WatchLink.Unavailable) }
        return
      }
      if (connected.isEmpty()) {
        _state.update { it.copy(link = WatchLink.NoWatch) }
        return
      }
      val capable = safely("capability") { wear.capableNodes(config.capability) }.orEmpty()
      val node = capable.firstOrNull { it.nearby } ?: capable.firstOrNull()
      if (node == null) {
        val any = connected.firstOrNull { it.nearby } ?: connected.first()
        _state.update { it.copy(link = WatchLink.AppMissing(any.id, any.name)) }
        return
      }
      val cached = (_state.value.link as? WatchLink.Connected)?.takeIf { it.nodeId == node.id }
      _state.update {
        it.copy(link = WatchLink.Connected(node.id, node.name, cached?.hello, cached?.seenAtMillis ?: 0L))
      }
      send(node.id, config.paths.helloRequest, ByteArray(0))
    } finally {
      _state.update { it.copy(refreshing = false) }
    }
  }

  /** Un messaggio dell'orologio sugli indirizzi della consegna. Vero se era suo. */
  public suspend fun onMessage(nodeId: String, path: String, data: ByteArray): Boolean {
    // Il servizio del Data Layer puo' svegliare il processo con un messaggio: prima si rilegge lo stato salvato.
    ensureStarted()
    when (path) {
      config.paths.hello -> WatchDeliveryCodec.decodeHello(data)?.let { onHello(nodeId, it) }
      config.paths.status -> WatchDeliveryCodec.decodeStatus(data)?.let { onStatus(nodeId, it) }
      else -> return false
    }
    return true
  }

  /** Accende o spegne l'aggiornamento automatico dell'orologio dal telefono. */
  public fun setAutoUpdate(enabled: Boolean) {
    prefs.edit().putBoolean(KeyAuto, enabled).apply()
    _state.update { it.copy(autoUpdate = enabled) }
  }

  /** «Controlla aggiornamenti». */
  public fun checkNow() {
    scope.launch {
      refresh()
      check()
    }
  }

  /** «Aggiorna» / «Installa sull'orologio»: controlla, scarica, verifica e offre, su qualunque rete. */
  public fun updateNow() {
    scope.launch { update(byUser = true) }
  }

  /** «Annulla» per un download, un'offerta o un invio in corso. */
  public fun cancel() {
    scope.launch {
      ensureStarted()
      lock.withLock { cancelLocked() }
    }
  }

  /**
   * Ferma cio' che e' in corso e torna a «disponibile». Il download si toglie dalla coda; un'offerta o un invio perdono
   * l'orologio a cui erano diretti, cosi' un «accetto» arrivato dopo non fa partire niente. L'APK gia' verificato resta:
   * «Aggiorna» lo riusa.
   */
  private fun cancelLocked() {
    when (val current = phase) {
      is WatchUpdatePhase.Downloading -> {
        prefs.getString(KeyPendingId, null)?.let(downloads::remove)
        prefs.edit().remove(KeyPendingId).remove(KeyPendingRelease).remove(KeyPendingUser).remove(KeyPendingNode).apply()
        phase = WatchUpdatePhase.Available(current.release)
      }
      is WatchUpdatePhase.Offered, is WatchUpdatePhase.Sending -> {
        offerJob?.cancel()
        if (current is WatchUpdatePhase.Sending) runCatching { sendScheduler.cancel() }
        prefs.edit().remove(KeyOfferedAt).remove(KeyReadyNode).remove(KeySendJob).apply()
        phase = WatchUpdatePhase.Available(current.release ?: return)
      }
      else -> Unit
    }
  }

  /** «Riprova»: con l'APK verificato ancora qui lo si riofre, se no si ricomincia. */
  public fun retry() {
    scope.launch { retryAndWait() }
  }

  /**
   * Un messaggio del servizio del Data Layer, nello scope della consegna: il servizio aspetta il [Job] per un po' (per
   * tenere vivo il processo) ma non lo annulla se ci mette di piu' (un controllo del manifest su una rete lenta).
   */
  public fun dispatch(nodeId: String, path: String, data: ByteArray): Job? =
    if (path in config.paths.all) scope.launch { onMessage(nodeId, path, data) } else null

  /** Per il ricevitore della notifica: [retry] aspettando che l'offerta sia partita. */
  public suspend fun retryAndWait() {
    ensureStarted()
    val ready = readyRelease()
    val node = (_state.value.link as? WatchLink.Connected)?.nodeId ?: prefs.getString(KeyReadyNode, null)
    if (ready != null && node != null && readyFile.isFile) lock.withLock { offer(ready, node, byUser = true) } else update(byUser = true)
  }

  // -------------------------------------------------------------------------------------------------------------------
  // Il controllo
  // -------------------------------------------------------------------------------------------------------------------

  /** Legge il manifest e dice cosa c'e' per l'orologio. Una consegna in corso non si interrompe. */
  public suspend fun check(): WatchUpdatePhase {
    ensureStarted()
    return lock.withLock { checkLocked() }
  }

  private suspend fun checkLocked(): WatchUpdatePhase {
    if (PhoneDeliveryRules.isInFlight(phase)) return phase
    val (code, name) = installedVersion()
    val before = phase
    phase = WatchUpdatePhase.Checking
    val result = try {
      config.manifest.latest(config.channel())
    } catch (cancelled: CancellationException) {
      // Un controllo annullato non lascia la pagina su «Controllo…».
      phase = before
      throw cancelled
    }
    val next = PhoneDeliveryRules.afterCheck(code, name, result)
    phase = next
    if (result !is WatchManifestResult.Unreachable && result !is WatchManifestResult.Malformed) {
      val now = now()
      prefs.edit().putLong(KeyChecked, now).apply()
      _state.update { it.copy(lastCheckedAtMillis = now) }
    }
    return next
  }

  private suspend fun update(byUser: Boolean) {
    ensureStarted()
    val current = phase
    // «Scarica ora» su un download automatico che aspetta il Wi-Fi: lo stesso, chiesto a mano, su qualunque rete.
    if (byUser && current is WatchUpdatePhase.Downloading) {
      val node = prefs.getString(KeyPendingNode, null) ?: (_state.value.link as? WatchLink.Connected)?.nodeId ?: return
      startDownload(current.release, node, byUser = true)
      return
    }
    if (PhoneDeliveryRules.isInFlight(current)) return
    val checked = check()
    val release = (checked as? WatchUpdatePhase.Available)?.release ?: return
    val link = _state.value.link
    // Senza l'app sull'orologio non c'e' nessuno a cui offrirla: resta «disponibile», e la pagina porta alla prima
    // installazione (adb/WatchAdbInstaller).
    if (link is WatchLink.AppMissing) return
    if (link !is WatchLink.Connected) {
      phase = WatchUpdatePhase.Failed(WatchDeliveryFailure.NoWatch, release, "no-watch")
      return
    }
    val ready = readyRelease()
    if (ready != null && ready.versionCode == release.versionCode && ready.sha256 == release.sha256 && readyFile.isFile) {
      lock.withLock { offer(ready, link.nodeId, byUser) }
      return
    }
    startDownload(release, link.nodeId, byUser)
  }

  // -------------------------------------------------------------------------------------------------------------------
  // Il saluto e gli stati dell'orologio
  // -------------------------------------------------------------------------------------------------------------------

  private suspend fun onHello(nodeId: String, hello: WatchHello) {
    val name = (_state.value.link as? WatchLink.Connected)?.takeIf { it.nodeId == nodeId }?.name
      ?: safely("nome dell'orologio") { wear.connectedNodes().firstOrNull { it.id == nodeId }?.name }
      ?: prefs.getString(KeyHelloName, null).orEmpty()
    val now = now()
    _state.update { it.copy(link = WatchLink.Connected(nodeId, name, hello, now)) }
    prefs.edit()
      .putString(KeyHello, WatchDeliveryCodec.helloToText(hello))
      .putString(KeyHelloNode, nodeId)
      .putString(KeyHelloName, name)
      .putLong(KeyHelloAt, now)
      .apply()
    val settled = lock.withLock {
      PhoneDeliveryRules.settle(phase, hello.versionCode, hello.versionName)?.also { next ->
        phase = next
        if (readyRelease()?.let { it.versionCode <= hello.versionCode } == true) clearReady()
      }
    }
    if (settled != null) return
    val due = PhoneDeliveryRules.checkDue(prefs.getLong(KeyChecked, 0L), now, config.checkIntervalMillis)
    if (!_state.value.autoUpdate || !hello.autoUpdate || !due || PhoneDeliveryRules.isInFlight(phase)) return
    // Un APK gia' verificato per una build piu' nuova (un orologio tornato vicino): si riofre senza riscaricarlo.
    val ready = readyRelease()
    if (ready != null && ready.versionCode > hello.versionCode && readyFile.isFile && prefs.getString(KeyReadyNode, null) == nodeId) {
      lock.withLock { offer(ready, nodeId, byUser = false) }
      return
    }
    val release = (check() as? WatchUpdatePhase.Available)?.release ?: return
    startDownload(release, nodeId, byUser = false)
  }

  private suspend fun onStatus(nodeId: String, status: WatchInstallStatus) {
    if (nodeId != prefs.getString(KeyReadyNode, null)) return
    val offered = readyRelease() ?: return
    lock.withLock {
      // Un «accetto» vale solo per un'offerta ancora aperta (o per l'invio gia' partito, che lo ripete): dopo la scadenza
      // o «Annulla» la pagina dice gia' altro, e l'orologio che risponde tardi (o lo ripete a ogni saluto) non fa
      // partire niente. «Riprova» rifa' l'offerta.
      if (status.phase == WatchInstallPhase.Accept && phase !is WatchUpdatePhase.Offered && phase !is WatchUpdatePhase.Sending) {
        return@withLock
      }
      phase = PhoneDeliveryRules.onStatus(phase, offered, status)
      if (status.versionCode != offered.versionCode) return@withLock
      // L'orologio ha risposto: l'offerta non scade piu'.
      offerJob?.cancel()
      prefs.edit().remove(KeyOfferedAt).apply()
      when (status.phase) {
        WatchInstallPhase.Accept -> enqueueSend(nodeId, offered)
        WatchInstallPhase.Installed -> {
          clearReady()
          (_state.value.link as? WatchLink.Connected)?.takeIf { it.nodeId == nodeId }?.let { link ->
            val hello = (link.hello ?: WatchHello(offered.versionName, offered.versionCode))
              .copy(versionName = offered.versionName, versionCode = offered.versionCode)
            _state.update { it.copy(link = link.copy(hello = hello)) }
          }
        }
        WatchInstallPhase.Decline -> if (status.reason == "already-current" || status.reason == "older") clearReady()
      }
    }
  }

  // -------------------------------------------------------------------------------------------------------------------
  // Il download (engine-transfer)
  // -------------------------------------------------------------------------------------------------------------------

  private fun startDownload(release: WatchRelease, nodeId: String, byUser: Boolean) {
    val id = TransferPrefix + release.versionCode
    val previousId = prefs.getString(KeyPendingId, null)
    val previousUser = prefs.getBoolean(KeyPendingUser, false)
    val choice = PhoneDeliveryRules.enqueueChoice(previousId, previousUser, id, byUser)
    if (choice == EnqueueChoice.Replace && previousId != null) downloads.remove(previousId)
    prefs.edit()
      .putString(KeyPendingId, id)
      .putBoolean(KeyPendingUser, byUser || (previousId == id && previousUser))
      .putString(KeyPendingRelease, releaseToJson(release))
      .putString(KeyPendingNode, nodeId)
      .apply()
    directory.mkdirs()
    // Un id gia' in coda e non finito non si raddoppia; uno fallito si rimette in coda.
    downloads.enqueue(
      FluidTransferRequest.download(
        url = release.downloadUrl,
        target = File(directory, "download-${release.versionCode}.apk"),
        title = config.downloadTitle(release),
        id = id,
        expectedBytes = release.sizeBytes,
        sha256 = release.sha256,
        // Venti megabyte di dati mobili non si spendono per un aggiornamento che nessuno ha chiesto.
        wifiOnly = !byUser,
        tag = TransferTag,
      ),
    )
    downloads.retry(id)
    phase = WatchUpdatePhase.Downloading(release, null)
  }

  private fun followTransfers() {
    transferJob?.cancel()
    transferJob = scope.launch {
      downloads.items.collect { items ->
        val id = prefs.getString(KeyPendingId, null) ?: return@collect
        val item = items.firstOrNull { it.id == id } ?: return@collect
        val release = releaseFromJson(prefs.getString(KeyPendingRelease, null)) ?: return@collect
        onTransfer(item, release)
      }
    }
  }

  private suspend fun onTransfer(item: FluidTransferItem, release: WatchRelease) {
    when (item.state) {
      FluidTransferState.Completed -> {
        val file = File(directory, "download-${release.versionCode}.apk")
        downloads.remove(item.id)
        lock.withLock {
          // Tutto sotto il lock: un «Annulla» arrivato fra la fine del download e qui ha gia' tolto il download in
          // corso, e allora il file non si verifica e non si offre.
          if (prefs.getString(KeyPendingId, null) != item.id) {
            withContext(io) { file.delete() }
            return@withLock
          }
          val node = prefs.getString(KeyPendingNode, null)
          val byUser = prefs.getBoolean(KeyPendingUser, false)
          prefs.edit().remove(KeyPendingId).remove(KeyPendingRelease).remove(KeyPendingUser).remove(KeyPendingNode).commit()
          onDownloaded(file, release, node, byUser)
        }
      }
      FluidTransferState.Failed -> phase = WatchUpdatePhase.Failed(
        PhoneDeliveryRules.downloadFailure(item.failure?.kind),
        release,
        item.failure?.kind.orEmpty(),
      )
      FluidTransferState.Cancelled -> {
        prefs.edit().remove(KeyPendingId).remove(KeyPendingRelease).remove(KeyPendingNode).apply()
        phase = WatchUpdatePhase.Available(release)
      }
      FluidTransferState.Waiting -> phase = WatchUpdatePhase.Downloading(release, item.progress, waitingForWifi = item.waitingFor.isNotEmpty())
      FluidTransferState.Queued, FluidTransferState.Running, FluidTransferState.Paused ->
        phase = WatchUpdatePhase.Downloading(release, item.progress)
      else -> phase = WatchUpdatePhase.Failed(WatchDeliveryFailure.Unknown, release, item.state.name)
    }
  }

  private suspend fun onDownloaded(file: File, release: WatchRelease, node: String?, byUser: Boolean) {
    val installed = (_state.value.link as? WatchLink.Connected)?.hello?.versionCode
    val rejection = withContext(io) { verifier.verify(file, expectation(release, installed)) }
    if (rejection != null) {
      withContext(io) { file.delete() }
      phase = WatchUpdatePhase.Failed(PhoneDeliveryRules.failureOf(rejection), release, rejection.token)
      return
    }
    withContext(io) {
      directory.mkdirs()
      if (!file.renameTo(readyFile)) {
        file.copyTo(readyFile, overwrite = true)
        file.delete()
      }
    }
    val target = node ?: (_state.value.link as? WatchLink.Connected)?.nodeId
    if (target == null) {
      saveReady(release, null)
      phase = WatchUpdatePhase.Failed(WatchDeliveryFailure.NoWatch, release, "no-watch")
      return
    }
    offer(release, target, byUser)
  }

  // -------------------------------------------------------------------------------------------------------------------
  // L'offerta e l'invio
  // -------------------------------------------------------------------------------------------------------------------

  /** Offre all'orologio [nodeId] la build verificata in `ready.apk`. Con [lock] preso. */
  private suspend fun offer(release: WatchRelease, nodeId: String, byUser: Boolean) {
    saveReady(release, nodeId)
    val offer = WatchApkOffer(
      versionName = release.versionName,
      versionCode = release.versionCode,
      sizeBytes = release.sizeBytes,
      sha256 = release.sha256,
      requestedByUser = byUser,
      // Schermo piccolo, canale stretto: qualche paragrafo al piu'. Il testo intero resta sul telefono.
      changelog = WatchDeliveryText.shorten(release.changelog, WatchDeliveryText.WatchChangelogChars),
      channel = config.channel().word,
    )
    phase = WatchUpdatePhase.Offered(release)
    val offeredAt = now()
    prefs.edit().putLong(KeyOfferedAt, offeredAt).apply()
    if (send(nodeId, config.paths.offer, WatchDeliveryCodec.encode(offer))) {
      scheduleOfferExpiry(release, offeredAt)
    } else {
      prefs.edit().remove(KeyOfferedAt).apply()
      val nearby = safely("nodi collegati") { wear.connectedNodes().any { it.id == nodeId } } == true
      phase = WatchUpdatePhase.Failed(
        if (nearby) WatchDeliveryFailure.OfferNotDelivered else WatchDeliveryFailure.WatchNotNearby,
        release,
        if (nearby) "offer-not-delivered" else "watch-not-nearby",
      )
    }
  }

  private fun enqueueSend(nodeId: String, release: WatchRelease) {
    val key = "${release.versionCode}@$nodeId"
    val previous = prefs.getString(KeySendJob, null)
    prefs.edit().putString(KeySendJob, key).apply()
    runCatching { sendScheduler.schedule(nodeId, replace = previous != null && previous != key) }.onFailure { error ->
      Log.w(Tag, "invio non messo in coda: ${error.javaClass.simpleName}")
      phase = WatchUpdatePhase.Failed(WatchDeliveryFailure.Transfer, release, "send-not-scheduled")
    }
  }

  /**
   * Manda `ready.apk` all'orologio [nodeId] sul canale del Data Layer ([WatchApkSendWorker]). Lo riverifica prima: fra
   * il download e l'«accetto» dell'orologio puo' essere passato un giorno. Vero se l'orologio l'ha avuto tutto.
   */
  public suspend fun sendPrepared(nodeId: String): Boolean = sendLock.withLock {
    ensureStarted()
    val release = readyRelease() ?: return@withLock false
    // Annullato nel frattempo («Annulla» toglie l'orologio a cui era diretto).
    if (prefs.getString(KeyReadyNode, null) != nodeId) return@withLock false
    if (!readyFile.isFile) {
      phase = WatchUpdatePhase.Failed(WatchDeliveryFailure.Invalid, release, "ready-missing")
      return@withLock false
    }
    val installed = (_state.value.link as? WatchLink.Connected)?.hello?.versionCode
    val rejection = withContext(io) { verifier.verify(readyFile, expectation(release, installed)) }
    if (rejection != null) {
      clearReady()
      phase = WatchUpdatePhase.Failed(PhoneDeliveryRules.failureOf(rejection), release, rejection.token)
      return@withLock false
    }
    phase = WatchUpdatePhase.Sending(release, (phase as? WatchUpdatePhase.Sending)?.progress)
    try {
      val failure = wear.sendFile(nodeId, config.paths.apk, readyFile, release.sizeBytes) { fraction ->
        sendingProgress(release, fraction)
      }
      if (failure != null) failSend(release, failure)
      failure == null
    } catch (cancelled: CancellationException) {
      failSend(release, "transfer-interrupted")
      throw cancelled
    } catch (error: Exception) {
      Log.i(Tag, "invio non riuscito: ${error.javaClass.simpleName}")
      failSend(release, "transfer-interrupted")
      false
    }
  }

  /** Cosa dire nella notifica in primo piano dell'invio, anche in un processo appena nato (ancora «Idle»). */
  public fun sendingPhase(): WatchUpdatePhase = when (val current = phase) {
    is WatchUpdatePhase.Sending, is WatchUpdatePhase.Installing, is WatchUpdatePhase.AwaitingConfirmation,
    is WatchUpdatePhase.Installed, is WatchUpdatePhase.Failed,
    -> current
    else -> readyRelease()?.let { WatchUpdatePhase.Sending(it, null) } ?: current
  }

  /** La notifica del servizio in primo piano dell'invio (dall'app), o null. */
  public fun sendingForeground(): ForegroundInfo? = runCatching { notifier.sendingForeground(appContext, sendingPhase()) }.getOrNull()

  private fun failSend(release: WatchRelease, reason: String) {
    // Dopo «Annulla» l'errore del canale chiuso non si dice: la pagina e' gia' tornata a «disponibile».
    if (prefs.getString(KeyReadyNode, null) == null) return
    _state.update { current ->
      // Un «installata» o un «installo» arrivati dall'orologio intanto valgono piu' di un errore del canale.
      if (current.phase is WatchUpdatePhase.Installing || current.phase is WatchUpdatePhase.AwaitingConfirmation ||
        current.phase is WatchUpdatePhase.Installed
      ) {
        current
      } else {
        current.copy(phase = WatchUpdatePhase.Failed(PhoneDeliveryRules.failureOf(reason), release, reason))
      }
    }
  }

  private fun sendingProgress(release: WatchRelease, fraction: Float) {
    // Dopo «Annulla» (che toglie l'orologio di destinazione) una scrittura gia' in corso finisce lo stesso e riporta
    // l'avanzamento: non deve riportare la pagina su «Invio».
    if (prefs.getString(KeyReadyNode, null) == null) return
    _state.update { current ->
      when (val p = current.phase) {
        is WatchUpdatePhase.Offered, is WatchUpdatePhase.Sending -> current.copy(
          phase = WatchUpdatePhase.Sending(release, maxOf((p as? WatchUpdatePhase.Sending)?.progress ?: 0f, fraction)),
        )
        else -> current
      }
    }
  }

  // -------------------------------------------------------------------------------------------------------------------
  // La prima installazione (vedi adb/WatchAdbInstaller)
  // -------------------------------------------------------------------------------------------------------------------

  /**
   * L'APK per la prima installazione via debug wireless: l'ultima build del manifest, scaricata con `engine-update` e
   * verificata come un aggiornamento (senza un versionCode installato da superare). Il file e' temporaneo: lo cancella
   * chi lo usa.
   */
  public suspend fun firstInstallApk(onProgress: (Float?) -> Unit): Result<File> {
    val release = when (val result = config.manifest.latest(config.channel())) {
      is WatchManifestResult.Found -> result.release
      WatchManifestResult.NotPublished -> return Result.failure(WatchReleaseNotPublishedException())
      is WatchManifestResult.Malformed -> return Result.failure(IllegalStateException("manifest: ${result.reason}"))
      is WatchManifestResult.Unreachable -> return Result.failure(IOException("manifest: ${result.reason}"))
    }
    val file = try {
      AndroidAppUpdateInstaller(appContext, EngineHttp(userAgent = config.userAgent)).download(release.toAvailableUpdate()) { progress ->
        onProgress(progress.progress.takeIf { it in 0f..1f })
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      return Result.failure(error)
    }
    val rejection = withContext(io) { verifier.verify(file, expectation(release, installed = null)) }
    if (rejection != null) {
      withContext(io) { file.delete() }
      return Result.failure(IllegalStateException(rejection.token))
    }
    return Result.success(file)
  }

  /** Dopo una prima installazione riuscita: l'orologio ora ha l'app, si richiede il saluto. */
  public fun onFirstInstallDone() {
    scope.launch {
      delay(FirstHelloDelayMillis)
      refresh()
    }
  }

  // -------------------------------------------------------------------------------------------------------------------

  private fun expectation(release: WatchRelease, installed: Long?) = WatchApkExpectation(
    packageName = appContext.packageName,
    versionCode = release.versionCode,
    sha256 = release.sha256,
    sizeBytes = release.sizeBytes,
    signerDigests = identity.ownSigners(),
    newerThanVersionCode = installed,
  )

  private fun installedVersion(): Pair<Long, String> {
    val hello = (_state.value.link as? WatchLink.Connected)?.hello
    return (hello?.versionCode ?: 0L) to hello?.versionName.orEmpty()
  }

  private fun watchName(): String? = when (val link = _state.value.link) {
    is WatchLink.Connected -> link.name
    is WatchLink.AppMissing -> link.name
    else -> null
  }?.takeIf { it.isNotBlank() }

  private fun saveReady(release: WatchRelease, nodeId: String?) {
    prefs.edit()
      .putString(KeyReady, releaseToJson(release))
      .putString(KeyReadyNode, nodeId)
      .putLong(KeyReadyAt, now())
      .commit()
  }

  private fun readyRelease(): WatchRelease? {
    if (now() - prefs.getLong(KeyReadyAt, 0L) > ReadyRetentionMillis) return null
    return releaseFromJson(prefs.getString(KeyReady, null))
  }

  private suspend fun clearReady() {
    withContext(io) { readyFile.delete() }
    prefs.edit().remove(KeyReady).remove(KeyReadyNode).remove(KeyReadyAt).remove(KeySendJob).apply()
  }

  private suspend fun restore() {
    val auto = prefs.getBoolean(KeyAuto, true)
    val checked = prefs.getLong(KeyChecked, 0L)
    val hello = WatchDeliveryCodec.helloFromText(prefs.getString(KeyHello, null))
    val node = prefs.getString(KeyHelloNode, null)
    val link = if (hello != null && node != null) {
      WatchLink.Connected(node, prefs.getString(KeyHelloName, null).orEmpty(), hello, prefs.getLong(KeyHelloAt, 0L))
    } else {
      WatchLink.Unknown
    }
    // Un APK di una settimana fa, o di una build gia' sull'orologio, non serve piu'.
    val ready = readyRelease()?.takeUnless { hello != null && it.versionCode <= hello.versionCode }
    if (ready == null) clearReady()
    removeOrphanDownloads()
    _state.update { it.copy(link = link, autoUpdate = auto, lastCheckedAtMillis = checked) }
    // Un'offerta fatta da un processo che non c'e' piu': scaduta, si dice; se no si aspetta il resto del tempo.
    val offeredAt = prefs.getLong(KeyOfferedAt, 0L)
    if (offeredAt > 0L && ready != null && prefs.getString(KeyReadyNode, null) != null) {
      if (now() - offeredAt >= OfferTimeoutMillis) {
        prefs.edit().remove(KeyOfferedAt).apply()
        phase = WatchUpdatePhase.Failed(WatchDeliveryFailure.OfferNotDelivered, ready, "offer-timeout")
      } else {
        phase = WatchUpdatePhase.Offered(ready)
        scheduleOfferExpiry(ready, offeredAt)
      }
    } else if (offeredAt > 0L) {
      prefs.edit().remove(KeyOfferedAt).apply()
    }
  }

  /** I download di build vecchie rimasti nella cartella (un processo morto a meta'): tutti, tranne quello in corso. */
  private suspend fun removeOrphanDownloads() {
    val pending = releaseFromJson(prefs.getString(KeyPendingRelease, null))?.let { "download-${it.versionCode}.apk" }
    withContext(io) {
      directory.listFiles()
        ?.filter { it.name.startsWith("download-") && (pending == null || !it.name.startsWith(pending)) }
        ?.forEach { it.delete() }
    }
  }

  /** Un'offerta senza risposta per [OfferTimeoutMillis] diventa «non arrivata», con «Riprova». */
  private fun scheduleOfferExpiry(release: WatchRelease, offeredAt: Long) {
    offerJob?.cancel()
    offerJob = scope.launch {
      delay((offeredAt + OfferTimeoutMillis - now()).coerceAtLeast(0L))
      lock.withLock {
        if (phase is WatchUpdatePhase.Offered && prefs.getLong(KeyOfferedAt, 0L) == offeredAt) {
          prefs.edit().remove(KeyOfferedAt).apply()
          phase = WatchUpdatePhase.Failed(WatchDeliveryFailure.OfferNotDelivered, release, "offer-timeout")
        }
      }
    }
  }

  /** [start] e l'attesa della rilettura dello stato salvato. */
  private suspend fun ensureStarted() {
    start()
    restored.await()
  }

  private suspend fun send(node: String, path: String, bytes: ByteArray): Boolean =
    withTimeoutOrNull(SendWaitMillis) {
      safely("messaggio $path") { wear.send(node, path, bytes) } != null
    } == true

  private suspend fun <T> safely(what: String, block: suspend () -> T): T? = try {
    block()
  } catch (cancelled: CancellationException) {
    currentCoroutineContext().ensureActive()
    null
  } catch (error: Exception) {
    Log.i(Tag, "$what non riuscito: ${error.javaClass.simpleName}")
    null
  } catch (linkage: LinkageError) {
    Log.i(Tag, "$what: Play services assente")
    null
  }

  private fun WatchRelease.toAvailableUpdate() = AvailableAppUpdate(
    version = versionName,
    changelog = changelog,
    releaseTag = "",
    apkAsset = "watch-$versionCode.apk",
    downloadUrl = downloadUrl,
    sizeBytes = sizeBytes,
    sha256 = sha256,
  )

  public companion object {
    private const val Tag = "WatchDeliveryPhone"
    private const val PrefsName = "watch_delivery_phone"
    private const val KeyAuto = "auto"
    private const val KeyChecked = "checked_at"
    private const val KeyHello = "hello"
    private const val KeyHelloNode = "hello_node"
    private const val KeyHelloName = "hello_name"
    private const val KeyHelloAt = "hello_at"
    private const val KeyPendingId = "pending_id"
    private const val KeyPendingUser = "pending_user"
    private const val KeyPendingRelease = "pending_release"
    private const val KeyPendingNode = "pending_node"
    private const val KeyReady = "ready"
    private const val KeyReadyNode = "ready_node"
    private const val KeyReadyAt = "ready_at"
    private const val KeySendJob = "send_job"
    private const val KeyOfferedAt = "offered_at"

    /** Quanto un'offerta aspetta la risposta dell'orologio. */
    private const val OfferTimeoutMillis = 2 * 60_000L

    /** L'etichetta dei download dell'orologio nella coda di `engine-transfer`. */
    public const val TransferTag: String = "watch-apk"
    private const val TransferPrefix = "watch-apk-"

    private const val ReadyRetentionMillis = 7L * 24 * 60 * 60 * 1000

    private const val SendWaitMillis = 5_000L
    private const val FirstHelloDelayMillis = 4_000L

    internal fun releaseToJson(release: WatchRelease): String = JSONObject()
      .put("versionName", release.versionName)
      .put("versionCode", release.versionCode)
      .put("sizeBytes", release.sizeBytes)
      .put("sha256", release.sha256)
      .put("downloadUrl", release.downloadUrl)
      .put("changelog", release.changelog)
      .put("releaseDate", release.releaseDate)
      .put("channel", release.channel.word)
      .toString()

    internal fun releaseFromJson(text: String?): WatchRelease? = text?.let {
      runCatching {
        val json = JSONObject(it)
        WatchRelease(
          versionName = json.getString("versionName"),
          versionCode = json.getLong("versionCode"),
          sizeBytes = json.getLong("sizeBytes"),
          sha256 = json.getString("sha256"),
          downloadUrl = json.getString("downloadUrl"),
          changelog = json.optString("changelog"),
          releaseDate = json.optString("releaseDate"),
          channel = WatchChannel.parse(json.optString("channel")),
        )
      }.getOrNull()
    }
  }
}
