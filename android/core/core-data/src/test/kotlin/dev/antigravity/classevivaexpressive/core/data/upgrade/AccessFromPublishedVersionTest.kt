package dev.antigravity.classevivaexpressive.core.data.upgrade

import android.provider.Settings
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.fluidengine.vault.FluidVault
import java.io.File
import java.lang.reflect.Modifier
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * L'accesso di chi aggiorna dalla 7.17.1, con il file cifrato **scritto dalla 7.17.1** (dati inventati) e l'archivio come lo
 * costruisce l'app. Qualunque cosa vada storta, un accesso ancora leggibile non sparisce.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class AccessFromPublishedVersionTest {
  private val app = RuntimeEnvironment.getApplication()
  private val oldFile = File(app.applicationInfo.dataDir, "shared_prefs/classeviva_secure_session.xml")
  private val vault = File(app.noBackupFilesDir, "fluid-vault")
  private val movedMark = File(app.noBackupFilesDir, "access-moved-to-vault")
  private val published = checkNotNull(javaClass.getResourceAsStream("/published-7.17.1/classeviva_secure_session.xml")).use { it.readBytes() }

  @Before fun thePhoneAsThePublishedVersionLeftIt() {
    newProcess()
    FakeAndroidKeyStore.install()
    restartedTimes(41)
    putOldFileBack()
  }

  private fun restartedTimes(count: Int) = Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, count)

  private fun putOldFileBack() {
    oldFile.parentFile!!.mkdirs()
    oldFile.writeBytes(published)
  }

  /** La chiave vecchia nasce aprendo il file una volta; poi si torna al telefono appena aggiornato, e la chiave si guasta. */
  private fun justUpdatedWithABrokenOldKey() {
    open()
    newProcess()
    vault.deleteRecursively()
    assertTrue(movedMark.delete())
    putOldFileBack()
    FakeAndroidKeyStore.breakOldKey(true)
  }

  /** La cassaforte e le preferenze di Android tengono una copia per processo. */
  private fun newProcess() {
    listOf(FluidVault::class.java, FluidVault.Companion::class.java).flatMap { it.declaredFields.toList() }
      .filter { MutableMap::class.java.isAssignableFrom(it.type) && Modifier.isStatic(it.modifiers) }
      .also { check(it.isNotEmpty()) { "la cassaforte non tiene piu' una copia statica: rivedere la prova" } }
      .forEach { it.isAccessible = true; (it.get(null) as MutableMap<*, *>).clear() }
    Class.forName("android.app.ContextImpl").getDeclaredField("sSharedPrefsCache").apply { isAccessible = true }.set(null, null)
  }

  private fun open() = SessionStore(app)

  private fun assertAccess(store: SessionStore) {
    assertEquals(RestAuthenticationState.READY, store.authenticationState.value.rest)
    assertEquals("990001", store.readCurrentSession()?.studentId)
    assertEquals("password-inventata", store.readStoredCredentials()?.password)
    assertEquals("S990001X", store.readAuthSnapshot()?.portal?.ident)
  }

  private fun onAFullPhone(block: () -> Unit) {
    vault.deleteRecursively()
    vault.parentFile!!.mkdirs()
    vault.writeText("al posto della cartella: non si puo' creare niente")
    try { block() } finally { vault.delete() }
  }

  @Test fun theAccessMovesOnceAndStays() {
    assertAccess(open())
    assertFalse(oldFile.exists())
    // Il posto che `createAndroidVaultSessionPersistence` guarda per sapere se la cassaforte ha tenuto un accesso.
    assertTrue(File(vault, "default/session/values.fv").isFile)
    newProcess()
    assertAccess(open())
  }

  @Test fun onAFullPhoneThePersonEntersAndTheAccessMovesLater() {
    onAFullPhone {
      val store = open()
      assertAccess(store)
      assertFalse(store.canStartOver())
      assertFalse(runBlocking { store.startOver { throw AssertionError("non doveva pulire niente") } })
      assertTrue(oldFile.readBytes().contentEquals(published))
      newProcess()
      assertAccess(open())
    }
    newProcess()
    assertAccess(open())
    assertFalse(oldFile.exists())
    newProcess()
    assertAccess(open())
  }

  @Test fun whenTheKeystoreRefusesNewKeysTheOldAccessStillOpens() {
    FakeAndroidKeyStore.refusesNewKeys = true
    assertAccess(open())
    assertTrue(oldFile.exists())
    FakeAndroidKeyStore.refusesNewKeys = false
    newProcess()
    assertAccess(open())
    assertFalse(oldFile.exists())
  }

  @Test fun whenTheOldKeyIsBrokenNothingIsLostUntilItWorksAgain() {
    justUpdatedWithABrokenOldKey()
    val store = open()
    assertEquals(RestAuthenticationState.STORAGE_UNAVAILABLE, store.authenticationState.value.rest)
    assertFalse("prima si riavvia il telefono", store.canStartOver())
    assertTrue(runCatching { runBlocking { store.startOver { throw AssertionError("non doveva pulire niente") } } }.isFailure)
    assertTrue(oldFile.readBytes().contentEquals(published))
    FakeAndroidKeyStore.breakOldKey(false)
    assertTrue(store.retryLoad())
    assertAccess(store)
  }

  /** Chiusa fra la scheda e i valori, e fra i valori e la cancellazione del vecchio file. */
  @Test fun closedHalfwayItStartsAgainFromWhatIsReadable() {
    assertAccess(open())
    File(vault, "default/session/values.fv").delete()
    assertTrue(movedMark.delete())
    putOldFileBack()
    newProcess()
    assertAccess(open())

    val renewed = open().also { it.writeSession(it.readCurrentSession()!!.copy(token = "token-nuovo")) }
    assertEquals("token-nuovo", renewed.readCurrentSession()?.token)
    // Il vecchio file rimasto non vince mai: ne' con il segno, ne' se l'app si e' chiusa un attimo prima di scriverlo.
    for (marked in listOf(true, false)) {
      if (!marked) assertTrue(movedMark.delete())
      putOldFileBack()
      newProcess()
      assertEquals("segno=$marked", "token-nuovo", open().readCurrentSession()?.token)
    }
    assertFalse("il passaggio si finisce alla prima apertura", oldFile.exists())
    assertTrue(movedMark.exists())
  }

  /** App, widget e lavoro in sottofondo che aprono l'accesso nello stesso istante, al primo avvio dopo l'aggiornamento. */
  @Test fun openedByManyAtOnceItMovesOnce() {
    repeat(20) { round ->
      newProcess()
      vault.deleteRecursively()
      movedMark.delete()
      putOldFileBack()
      val start = CyclicBarrier(4)
      val pool = Executors.newFixedThreadPool(4)
      val stores = List(4) { pool.submit(Callable { start.await(); open() }) }.map { it.get(30, TimeUnit.SECONDS) }
      pool.shutdown()
      stores.forEach(::assertAccess)
      newProcess()
      assertEquals("giro $round", "990001", open().readCurrentSession()?.studentId)
    }
  }

  /** Guasto vero e telefono riavviato: solo adesso si puo' ricominciare, e dopo si rientra davvero. */
  @Test fun afterARestartTheLostArchiveCanBeDropped() {
    justUpdatedWithABrokenOldKey()
    assertFalse(open().canStartOver())
    restartedTimes(42)
    newProcess()
    val store = open()
    assertTrue(store.canStartOver())
    var cleaned = 0
    assertTrue(runBlocking { store.startOver { cleaned++ } })
    assertEquals(1, cleaned)
    assertEquals(RestAuthenticationState.SIGNED_OUT, store.authenticationState.value.rest)
    assertFalse(oldFile.exists())
    newProcess()
    assertEquals(RestAuthenticationState.SIGNED_OUT, open().authenticationState.value.rest)
  }
}
