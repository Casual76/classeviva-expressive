package dev.antigravity.classevivaexpressive.wear.delivery.adb

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchReleaseNotPublishedException
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La prima installazione vera, con l'orologio ADB finto. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WatchAdbInstallerTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val config = WatchAdbConfig(packageName = "dev.example.app", launchActivity = "dev.example.app.wear.MainActivity", hostName = "Prova")
  private val address = WatchAddress("192.168.1.40", 37145)

  private class FakeSession(private val installAnswers: ArrayDeque<String> = ArrayDeque(listOf("Success"))) : WatchAdbSession {
    val calls = mutableListOf<String>()

    override fun pair(host: String, port: Int, code: String): Boolean {
      calls += "pair"
      return true
    }

    override fun connect(host: String, port: Int): Boolean {
      calls += "connect"
      return true
    }

    override fun shell(command: String): String {
      calls += "shell ${command.substringBefore(' ')}"
      return ""
    }

    override fun install(file: File, installer: String?): String {
      calls += if (installer == null) "install" else "install -i"
      return installAnswers.removeFirstOrNull() ?: "Success"
    }

    override fun close() {
      calls += "close"
    }
  }

  private fun TestScope.installer(session: FakeSession, apk: suspend ((Float?) -> Unit) -> Result<File>) = WatchAdbInstaller(
    context = context,
    config = config,
    apk = apk,
    sessionFactory = { session },
    io = StandardTestDispatcher(testScheduler),
  )

  private fun apkFile(): File = File.createTempFile("watch", ".apk").apply { writeBytes(ByteArray(10)) }

  @Test
  fun `senza una build pubblicata non si spreca il codice di abbinamento`() = runTest {
    val session = FakeSession()
    val installer = installer(session) { Result.failure(WatchReleaseNotPublishedException()) }
    installer.install(address, "123456", connectPort = 41633)
    advanceUntilIdle()
    assertEquals(WatchAdbStep.Failed(WatchAdbFailure.NoRelease, ""), (installer.step.value as WatchAdbStep.Failed).copy(detail = ""))
    assertTrue("l'orologio non va nemmeno abbinato: ${session.calls}", "pair" !in session.calls)
  }

  @Test
  fun `prima l'APK verificato, poi l'abbinamento`() = runTest {
    val session = FakeSession()
    // L'APK si segna nella stessa lista delle chiamate all'orologio: cosi' l'ordine si vede davvero.
    val installer = installer(session) {
      session.calls += "apk"
      Result.success(apkFile())
    }
    installer.install(address, "123456", connectPort = 41633)
    advanceUntilIdle()
    assertTrue(installer.step.value is WatchAdbStep.Done)
    assertEquals(listOf("apk", "pair", "connect"), session.calls.take(3))
  }

  @Test
  fun `se l'orologio non accetta l'installatrice si installa senza e poi la si registra`() = runTest {
    val session = FakeSession(
      ArrayDeque(
        listOf(
          "Exception occurred: java.lang.IllegalArgumentException: Unknown installer package: dev.example.app",
          "Success",
          "Success",
        ),
      ),
    )
    val installer = installer(session) { Result.success(apkFile()) }
    installer.install(address, "123456", connectPort = 41633)
    advanceUntilIdle()
    assertTrue("si aspettava Done, c'e' ${installer.step.value}", installer.step.value is WatchAdbStep.Done)
    assertEquals(listOf("install -i", "install", "install -i"), session.calls.filter { it.startsWith("install") })
  }
}
