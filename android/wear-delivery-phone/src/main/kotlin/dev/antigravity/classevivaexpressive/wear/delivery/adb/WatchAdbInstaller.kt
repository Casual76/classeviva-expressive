package dev.antigravity.classevivaexpressive.wear.delivery.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchReleaseNotPublishedException
import io.github.muntashirakon.adb.android.AdbMdns
import java.io.File
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Cio' che l'app da' alla prima installazione. */
public class WatchAdbConfig(
  /** Il pacchetto dell'app orologio (lo stesso del telefono). */
  public val packageName: String,
  /** L'attivita' da aprire sull'orologio alla fine. */
  public val launchActivity: String,
  /** Il nome con cui il telefono compare fra i dispositivi abbinati dell'orologio. */
  public val hostName: String,
)

/** A che punto e' la prima installazione. */
public sealed interface WatchAdbStep {
  public data object Idle : WatchAdbStep
  public data object Pairing : WatchAdbStep
  public data object Connecting : WatchAdbStep
  public data class Downloading(val progress: Float?) : WatchAdbStep
  public data object Installing : WatchAdbStep

  /** Il permesso di installare gli aggiornamenti e l'apertura dell'app. */
  public data object Finishing : WatchAdbStep

  /**
   * Fatto. [replaced]: c'era gia' un'app (una versione che non conosceva la consegna) ed e' stata aggiornata.
   * [ownsUpdates]: l'app e' la propria installatrice di riferimento, e gli aggiornamenti non chiederanno conferme.
   */
  public data class Done(val replaced: Boolean, val ownsUpdates: Boolean = true) : WatchAdbStep
  public data class Failed(val failure: WatchAdbFailure, val detail: String = "") : WatchAdbStep
}

/**
 * Cio' che l'orologio annuncia sulla rete: dove abbinarsi e dove connettersi. I due servizi arrivano separati, e una
 * porta di connessione vale solo per il suo host ([WatchAdbRules.connectPortFor]).
 */
public data class WatchAdbFound(
  val pairingHost: String? = null,
  val pairingPort: Int? = null,
  val connectHost: String? = null,
  val connectPort: Int? = null,
)

/** Un orologio ADB: il debug wireless vero ([LibAdbSession]) o, nelle prove, un finto. Ogni chiamata blocca. */
internal interface WatchAdbSession : java.io.Closeable {
  fun pair(host: String, port: Int, code: String): Boolean

  fun connect(host: String, port: Int): Boolean

  /** Un comando della shell dell'orologio; il testo che stampa. */
  fun shell(command: String): String

  /** `pm install` dell'APK dallo standard input, con [installer] come installatrice di riferimento se non e' null. */
  fun install(file: File, installer: String?): String
}

/** Il debug wireless vero, con libadb. */
internal class LibAdbSession(context: Context, hostName: String) : WatchAdbSession {
  private val adb = WatchAdbHost(context, hostName)

  override fun pair(host: String, port: Int, code: String): Boolean = adb.pair(host, port, code)

  override fun connect(host: String, port: Int): Boolean = adb.connect(host, port)

  override fun shell(command: String): String =
    adb.openStream("exec:$command").use { it.openInputStream().bufferedReader().readText().trim() }

  /**
   * `-S` dice quanti byte aspettarsi, `-i` nomina l'installatrice di riferimento, `-r` sostituisce, `-g` concede cio' che
   * il manifest chiede. Lo stream non si chiude dopo la scrittura: chiudere il lato che scrive chiude tutto, e la risposta
   * («Success», o il perche' no) arriva sullo stesso stream dopo l'ultimo byte.
   */
  override fun install(file: File, installer: String?): String {
    val owner = installer?.let { "-i $it " }.orEmpty()
    return adb.openStream("exec:cmd package install -r -g $owner-S ${file.length()}").use { stream ->
      val out = stream.openOutputStream()
      file.inputStream().use { it.copyTo(out, BufferBytes) }
      out.flush()
      stream.openInputStream().bufferedReader().readText().trim()
    }
  }

  override fun close() {
    runCatching { adb.disconnect() }
    runCatching { adb.close() }
  }

  private companion object {
    const val BufferBytes = 64 * 1024
  }
}

/**
 * La prima installazione dell'app orologio dal telefono, col debug wireless di Wear OS: la quarta parte della consegna
 * per un orologio che non ha ancora l'app (o ne ha una che non sa aggiornarsi).
 *
 * I passi che si farebbero al computer con `adb`, fatti qui: trovare l'orologio sulla rete (o prendere l'indirizzo
 * scritto), abbinarsi col codice a sei cifre, connettersi, mandare l'APK a `pm install` (con questa app come
 * installatrice di riferimento, cosi' gli aggiornamenti dopo non chiedono conferme), concedere all'app orologio di
 * installare i propri aggiornamenti (`appops REQUEST_INSTALL_PACKAGES`, che Wear OS non mostra in nessuna schermata) e
 * aprirla. Ogni passo riesce o si ferma con un motivo; lo script per il PC (`android/tools/install-wear.ps1`) resta per
 * quando non va.
 *
 * [apk] da' il file da installare (`WatchDeliveryPhone.firstInstallApk`: scaricato e verificato), e lo si cancella
 * alla fine.
 */
public class WatchAdbInstaller internal constructor(
  context: Context,
  private val config: WatchAdbConfig,
  private val apk: suspend ((Float?) -> Unit) -> Result<File>,
  private val sessionFactory: () -> WatchAdbSession,
  private val io: CoroutineDispatcher,
) {
  public constructor(
    context: Context,
    config: WatchAdbConfig,
    apk: suspend ((Float?) -> Unit) -> Result<File>,
  ) : this(
    context = context,
    config = config,
    apk = apk,
    sessionFactory = { LibAdbSession(context.applicationContext, config.hostName) },
    io = Dispatchers.IO,
  )

  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + io)
  private val installing = AtomicBoolean(false)
  @Volatile private var discovering = false

  /** La pagina si e' chiusa durante un'installazione: la ricerca si ferma quando l'installazione finisce. */
  @Volatile private var stopWhenIdle = false
  private val _step = MutableStateFlow<WatchAdbStep>(WatchAdbStep.Idle)
  public val step: StateFlow<WatchAdbStep> = _step.asStateFlow()

  private val _found = MutableStateFlow(WatchAdbFound())
  public val found: StateFlow<WatchAdbFound> = _found.asStateFlow()

  private var pairingMdns: AdbMdns? = null
  private var connectMdns: AdbMdns? = null
  private var multicast: WifiManager.MulticastLock? = null
  private val nsd by lazy { appContext.getSystemService(NsdManager::class.java) }
  private val nsdListeners = mutableListOf<NsdManager.DiscoveryListener>()

  /**
   * Ascolta i servizi di abbinamento e di connessione dell'orologio mentre la pagina e' aperta. Due volte, e col
   * lucchetto multicast del Wi-Fi: senza, molti telefoni scartano i pacchetti delle risposte mDNS. Due ascoltatori perche'
   * sbagliano in modi diversi: quello di libadb e NsdManager del sistema.
   */
  public fun startDiscovery() {
    stopDiscovery()
    stopWhenIdle = false
    // Si ricomincia da capo: una porta di abbinamento vecchia, di cui non e' arrivato l'«addio», non va riproposta.
    _found.value = WatchAdbFound()
    discovering = true
    multicast = runCatching {
      appContext.getSystemService(WifiManager::class.java)?.createMulticastLock(MulticastTag)?.apply {
        setReferenceCounted(false)
        acquire()
      }
    }.getOrNull()
    runCatching {
      pairingMdns = AdbMdns(appContext, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { host: InetAddress?, port: Int ->
        if (host != null && port > 0) onPairing(host.hostAddress, port)
      }.also { it.start() }
      connectMdns = AdbMdns(appContext, AdbMdns.SERVICE_TYPE_TLS_CONNECT) { host: InetAddress?, port: Int ->
        if (host != null && port > 0) onConnect(host.hostAddress, port)
      }.also { it.start() }
    }.onFailure { Log.i(Tag, "mDNS di libadb non avviato: ${it.javaClass.simpleName}") }
    discoverWithNsd(NsdPairing, onFound = ::onPairing, onLost = ::onPairingLost)
    discoverWithNsd(NsdConnect, onFound = ::onConnect, onLost = ::onConnectLost)
  }

  /**
   * La pagina si chiude. Senza un'installazione in corso la ricerca si ferma subito; con una in corso continua fino alla
   * sua fine, perche' la porta di connessione dell'orologio puo' ancora servire ([awaitConnectPort]).
   */
  public fun releaseDiscovery() {
    if (installing.get()) stopWhenIdle = true else stopDiscovery()
  }

  public fun stopDiscovery() {
    stopWhenIdle = false
    discovering = false
    runCatching { pairingMdns?.stop() }
    runCatching { connectMdns?.stop() }
    pairingMdns = null
    connectMdns = null
    nsdListeners.forEach { listener -> runCatching { nsd?.stopServiceDiscovery(listener) } }
    nsdListeners.clear()
    runCatching { multicast?.takeIf { it.isHeld }?.release() }
    multicast = null
  }

  // `update` e non leggi-poi-scrivi: i due mDNS e i due NSD rispondono dai loro fili.

  private fun onPairing(host: String?, port: Int) {
    if (host == null || !discovering) return
    _found.update { it.copy(pairingHost = host, pairingPort = port) }
  }

  private fun onConnect(host: String?, port: Int) {
    if (host == null || !discovering) return
    _found.update { it.copy(connectHost = host, connectPort = port) }
  }

  private fun onPairingLost() {
    _found.update { it.copy(pairingHost = null, pairingPort = null) }
  }

  private fun onConnectLost() {
    _found.update { it.copy(connectHost = null, connectPort = null) }
  }

  private fun discoverWithNsd(type: String, onFound: (String?, Int) -> Unit, onLost: () -> Unit) {
    val manager = nsd ?: return
    val announced = AtomicReference<String?>(null)
    val listener = object : NsdManager.DiscoveryListener {
      override fun onServiceFound(info: NsdServiceInfo) {
        announced.set(info.serviceName)
        resolve(manager, info, onFound, attempt = 0)
      }

      override fun onServiceLost(info: NsdServiceInfo) {
        if (announced.get() == info.serviceName) {
          announced.set(null)
          onLost()
        }
      }

      override fun onDiscoveryStarted(serviceType: String) = Unit
      override fun onDiscoveryStopped(serviceType: String) = Unit
      override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
        Log.i(Tag, "ricerca NSD di $serviceType non avviata: $errorCode")
      }

      override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
    }
    runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }.onSuccess { nsdListeners += listener }
  }

  /** La vecchia API risolve un servizio alla volta: il secondo (l'orologio li annuncia insieme) si richiede poco dopo. */
  @Suppress("DEPRECATION")
  private fun resolve(manager: NsdManager, info: NsdServiceInfo, onFound: (String?, Int) -> Unit, attempt: Int) {
    if (!discovering) return
    runCatching {
      manager.resolveService(
        info,
        object : NsdManager.ResolveListener {
          override fun onServiceResolved(resolved: NsdServiceInfo) {
            if (resolved.port > 0) onFound(resolved.host?.hostAddress, resolved.port)
          }

          override fun onResolveFailed(failed: NsdServiceInfo, errorCode: Int) {
            if (errorCode != NsdManager.FAILURE_ALREADY_ACTIVE || attempt >= ResolveAttempts) return
            scope.launch {
              delay(ResolveRetryMillis)
              resolve(manager, failed, onFound, attempt + 1)
            }
          }
        },
      )
    }
  }

  /**
   * L'installazione intera. [pairing] e [code] sono quelli che l'orologio mostra sotto «Accoppia nuovo dispositivo»;
   * [connectPort] quella sotto «Debug wireless» (trovata da sola se non la si scrive).
   */
  public fun install(pairing: WatchAddress, code: String, connectPort: Int?) {
    if (!installing.compareAndSet(false, true)) return
    scope.launch {
      val adb = runCatching { sessionFactory() }.getOrElse { error ->
        _step.value = WatchAdbStep.Failed(WatchAdbFailure.Refused, WatchAdbRules.detail(error.javaClass.simpleName))
        installing.set(false)
        return@launch
      }
      var staged: File? = null
      try {
        // Prima l'APK, scaricato e verificato: senza una build pubblicata (o con un file sbagliato) non si spreca il
        // codice di abbinamento e l'orologio non resta autorizzato per niente.
        _step.value = WatchAdbStep.Downloading(null)
        val file = apk { progress -> _step.value = WatchAdbStep.Downloading(progress) }.getOrElse { error ->
          val failure = if (error is WatchReleaseNotPublishedException) WatchAdbFailure.NoRelease else WatchAdbFailure.NoApk
          _step.value = WatchAdbStep.Failed(failure, WatchAdbRules.detail(error.message.orEmpty()))
          return@launch
        }
        staged = file

        _step.value = WatchAdbStep.Pairing
        val paired = runCatching { withContext(io) { adb.pair(pairing.host, pairing.port, code.trim()) } }
        paired.exceptionOrNull()?.let { error ->
          // Un orologio che non si raggiunge, o un errore del telefono, non e' un codice sbagliato.
          Log.i(Tag, "abbinamento non riuscito: ${error.javaClass.simpleName}")
          _step.value = WatchAdbStep.Failed(WatchAdbRules.pairingFailure(error))
          return@launch
        }
        if (paired.getOrDefault(false) != true) {
          _step.value = WatchAdbStep.Failed(WatchAdbFailure.WrongCode)
          return@launch
        }

        _step.value = WatchAdbStep.Connecting
        val port = connectPort ?: awaitConnectPort(pairing.host) ?: run {
          _step.value = WatchAdbStep.Failed(WatchAdbFailure.NotFound)
          return@launch
        }
        val connected = runCatching { withContext(io) { adb.connect(pairing.host, port) } }.getOrElse { error ->
          Log.i(Tag, "connessione non riuscita: ${error.javaClass.simpleName}")
          false
        }
        if (!connected) {
          _step.value = WatchAdbStep.Failed(WatchAdbFailure.Refused)
          return@launch
        }
        val replacing = WatchAdbRules.isInstalled(exec(adb, "pm path ${config.packageName}"))

        _step.value = WatchAdbStep.Installing
        val first = installApk(adb, file, config.packageName)
        var ownsUpdates = true
        when (val failure = WatchAdbRules.installFailure(first)) {
          null -> Unit
          // Alcuni orologi non accettano `-i` per un pacchetto che non c'e' ancora: prima senza, poi di nuovo con
          // `-i`, come lo script per il PC.
          WatchAdbFailure.UnknownInstaller -> {
            val plain = installApk(adb, file, installer = null)
            WatchAdbRules.installFailure(plain)?.let { plainFailure ->
              _step.value = WatchAdbStep.Failed(plainFailure, WatchAdbRules.detail(plain))
              return@launch
            }
            val again = installApk(adb, file, config.packageName)
            ownsUpdates = WatchAdbRules.installFailure(again) == null
            if (!ownsUpdates) Log.w(Tag, "installatrice di riferimento non registrata: ${WatchAdbRules.detail(again)}")
          }
          else -> {
            _step.value = WatchAdbStep.Failed(failure, WatchAdbRules.detail(first))
            return@launch
          }
        }

        _step.value = WatchAdbStep.Finishing
        // Wear OS non ha la schermata «Installa app sconosciute»: e' questo che permette all'orologio di installare gli
        // aggiornamenti che il telefono gli manda da qui in poi.
        val permission = exec(adb, "appops set ${config.packageName} REQUEST_INSTALL_PACKAGES allow")
        if (!WatchAdbRules.shellOk(permission)) {
          _step.value = WatchAdbStep.Failed(WatchAdbFailure.Permission, WatchAdbRules.detail(permission))
          return@launch
        }
        val opened = exec(adb, "am start -n ${config.packageName}/${config.launchActivity}")
        // L'app e' sull'orologio e puo' aggiornarsi: che non si sia aperta da sola va nel registro, non e' un errore.
        if (!WatchAdbRules.shellOk(opened)) Log.w(Tag, "app non aperta: ${WatchAdbRules.detail(opened)}")
        _step.value = WatchAdbStep.Done(replaced = replacing, ownsUpdates = ownsUpdates)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        Log.w(Tag, "installazione fermata: ${error.javaClass.simpleName}")
        _step.value = WatchAdbStep.Failed(WatchAdbFailure.Refused, WatchAdbRules.detail(error.javaClass.simpleName))
      } finally {
        installing.set(false)
        runCatching { staged?.delete() }
        runCatching { adb.close() }
        if (stopWhenIdle) stopDiscovery()
      }
    }
  }

  /** Torna all'inizio (dopo un errore o un «Fatto»). */
  public fun reset() {
    if (!installing.get()) _step.value = WatchAdbStep.Idle
  }

  public fun close() {
    stopDiscovery()
    scope.cancel()
  }

  /** La porta di connessione che l'orologio [host] annuncia dopo l'abbinamento: solo la sua, non quella di un altro. */
  private suspend fun awaitConnectPort(host: String): Int? {
    repeat(ConnectWaitSteps) {
      WatchAdbRules.connectPortFor(_found.value, host)?.let { return it }
      delay(ConnectWaitStepMillis)
    }
    return WatchAdbRules.connectPortFor(_found.value, host)
  }

  private suspend fun installApk(adb: WatchAdbSession, file: File, installer: String?): String = withContext(io) {
    try {
      adb.install(file, installer)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      "error: ${error.javaClass.simpleName}"
    }
  }

  private suspend fun exec(adb: WatchAdbSession, command: String): String = withContext(io) {
    try {
      adb.shell(command)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      "error: ${error.javaClass.simpleName}"
    }
  }

  private companion object {
    const val Tag = "WatchAdbInstaller"
    /** Trenta secondi: un orologio appena abbinato puo' metterci un po' ad annunciare la porta. */
    const val ConnectWaitSteps = 60
    const val ConnectWaitStepMillis = 500L
    const val MulticastTag = "watch-delivery-install"
    const val NsdPairing = "_adb-tls-pairing._tcp"
    const val NsdConnect = "_adb-tls-connect._tcp"
    const val ResolveAttempts = 5
    const val ResolveRetryMillis = 400L
  }
}
