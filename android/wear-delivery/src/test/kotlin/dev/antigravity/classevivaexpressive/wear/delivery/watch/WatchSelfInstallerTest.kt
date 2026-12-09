package dev.antigravity.classevivaexpressive.wear.delivery.watch

import android.content.Context
import android.os.Parcel
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.wearable.ChannelClient
import dev.antigravity.classevivaexpressive.wear.delivery.ApkFacts
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkIdentity
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkOffer
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryCodec
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryPaths
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L'installatore dell'orologio vero, col Data Layer e Android finti: le prove delle sue attese. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WatchSelfInstallerTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val paths = WatchDeliveryPaths.under("/test/watch-delivery")

  private class FakeWear : WatchWearPort {
    val sent = mutableListOf<Pair<String, ByteArray>>()
    val closed = mutableListOf<ChannelClient.Channel>()

    override suspend fun connectedNodes(): List<String> = listOf("phone")

    override suspend fun send(nodeId: String, path: String, data: ByteArray) {
      sent += path to data
    }

    /** Un Bluetooth che non porta piu' niente: la ricezione non finisce mai da sola. */
    override suspend fun receiveFile(channel: ChannelClient.Channel, target: File) {
      awaitCancellation()
    }

    override suspend fun close(channel: ChannelClient.Channel) {
      closed += channel
    }
  }

  private class FakeIdentity : WatchApkIdentity {
    override fun inspect(file: File): ApkFacts? = null
    override fun ownSigners(): Set<String> = setOf("aa".repeat(32))
    override fun ownVersionCode(): Long = 2026120851L
    override fun ownVersionName(): String = "8.0.0"
  }

  private class FakeChannel(private val path: String) : ChannelClient.Channel {
    override fun getNodeId(): String = "phone"
    override fun getPath(): String = path
    override fun describeContents(): Int = 0
    override fun writeToParcel(dest: Parcel, flags: Int) = Unit
  }

  private val offer = WatchApkOffer(
    versionName = "8.0.1",
    versionCode = 2026121051L,
    sizeBytes = 1_000L,
    sha256 = "c".repeat(64),
    requestedByUser = true,
  )

  private fun TestScope.installer(wear: FakeWear): WatchSelfInstaller {
    val dispatcher = StandardTestDispatcher(testScheduler)
    return WatchSelfInstaller(
      context = context,
      config = WatchInstallerConfig(paths = paths, markerKey = "test.WEAR_APK"),
      notifier = WatchInstallNotifier.None,
      scope = backgroundScope,
      wear = wear,
      identity = FakeIdentity(),
      io = dispatcher,
      now = { 1_765_000_000_000L + testScheduler.currentTime },
      elapsed = { testScheduler.currentTime },
    )
  }

  private fun lastStatusPhase(wear: FakeWear): String? =
    wear.sent.lastOrNull { it.first == paths.status }?.let { WatchDeliveryCodec.decodeStatus(it.second)?.phase }

  @Test
  fun `una ricezione ferma si chiude e fallisce mentre si aspetta il trasferimento`() = runTest {
    val wear = FakeWear()
    val installer = installer(wear)
    advanceUntilIdle()
    installer.onOffer("phone", offer)
    assertEquals(WatchInstallPhase.Accept, lastStatusPhase(wear))

    val channel = FakeChannel(paths.apk)
    backgroundScope.launch { installer.onChannelOpened(channel) }
    runCurrent()
    assertEquals(WatchInstallPhase.Receiving, installer.status.value?.phase)

    // Trenta secondi senza un byte: il canale si chiude e l'errore arriva al telefono, anche col trasferimento in attesa.
    advanceTimeBy(35_000L)
    runCurrent()
    assertTrue("il canale fermo va chiuso", channel in wear.closed)
    assertEquals(WatchInstallPhase.Failed, installer.status.value?.phase)
    assertEquals("transfer-timeout", installer.status.value?.reason)
    assertEquals(WatchInstallPhase.Failed, lastStatusPhase(wear))
  }

  @Test
  fun `un canale senza un'offerta accettata si chiude e non lascia file`() = runTest {
    val wear = FakeWear()
    val installer = installer(wear)
    advanceUntilIdle()
    val leftover = File(context.filesDir, "watch-delivery/incoming.apk").apply {
      parentFile?.mkdirs()
      writeBytes(ByteArray(10))
    }
    val channel = FakeChannel(paths.apk)
    installer.onChannelOpened(channel)
    advanceUntilIdle()
    assertTrue(channel in wear.closed)
    assertFalse("un APK a meta' di nessuno va tolto", leftover.exists())
  }
}
