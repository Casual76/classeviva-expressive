package dev.antigravity.classevivaexpressive.wear.delivery

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class WatchApkVerifierTest {

  private lateinit var file: File
  private val ours = setOf("1f".repeat(32))

  @Before
  fun setUp() {
    file = File.createTempFile("watch", ".apk").apply { writeBytes(ByteArray(100) { it.toByte() }) }
  }

  @After
  fun tearDown() {
    file.delete()
  }

  private val realSha: String get() = Sha256.of(file)

  private fun facts(
    packageName: String = "dev.example.app",
    versionCode: Long = 2026121051L,
    signers: Set<String> = ours,
    watchBuild: Boolean = true,
  ) = ApkFacts(packageName = packageName, versionName = "1.3.0", versionCode = versionCode, signerDigests = signers, watchBuild = watchBuild)

  private fun expectation(
    versionCode: Long = 2026121051L,
    sha256: String = realSha,
    sizeBytes: Long = 100L,
    newerThan: Long? = 2026120851L,
    signers: Set<String> = ours,
  ) = WatchApkExpectation(
    packageName = "dev.example.app",
    versionCode = versionCode,
    sha256 = sha256,
    sizeBytes = sizeBytes,
    signerDigests = signers,
    newerThanVersionCode = newerThan,
  )

  private fun verify(facts: ApkFacts? = facts(), expectation: WatchApkExpectation = expectation()) =
    WatchApkVerifier(inspect = { facts }).verify(file, expectation)

  @Test
  fun `un APK giusto passa`() {
    assertNull(verify())
  }

  @Test
  fun `senza un SHA-256 atteso si rifiuta`() {
    assertEquals(WatchApkRejection.MissingChecksum, verify(expectation = expectation(sha256 = "")))
    assertEquals(WatchApkRejection.MissingChecksum, verify(expectation = expectation(sha256 = "123")))
  }

  @Test
  fun `una dimensione diversa si rifiuta`() {
    assertEquals(WatchApkRejection.Size, verify(expectation = expectation(sizeBytes = 99L)))
  }

  @Test
  fun `un SHA-256 diverso si rifiuta`() {
    assertEquals(WatchApkRejection.Checksum, verify(expectation = expectation(sha256 = "0".repeat(64))))
  }

  @Test
  fun `un file che Android non legge non e' un APK`() {
    assertEquals(WatchApkRejection.NotAnApk, verify(facts = null))
  }

  @Test
  fun `un altro pacchetto si rifiuta`() {
    assertEquals(WatchApkRejection.WrongPackage, verify(facts = facts(packageName = "com.other")))
  }

  @Test
  fun `l'APK del telefono non passa per quello dell'orologio`() {
    assertEquals(WatchApkRejection.NotAWatchBuild, verify(facts = facts(watchBuild = false)))
  }

  @Test
  fun `un versionCode diverso da quello annunciato si rifiuta`() {
    assertEquals(WatchApkRejection.WrongVersion, verify(facts = facts(versionCode = 2026121151L)))
  }

  @Test
  fun `un versionCode piu' vecchio o uguale a quello installato si rifiuta`() {
    assertEquals(
      WatchApkRejection.NotNewer,
      verify(facts = facts(versionCode = 2026120851L), expectation = expectation(versionCode = 2026120851L)),
    )
    assertEquals(
      WatchApkRejection.NotNewer,
      verify(facts = facts(versionCode = 2026120751L), expectation = expectation(versionCode = 2026120751L)),
    )
  }

  @Test
  fun `senza un versionCode installato basta che sia quello annunciato`() {
    assertNull(verify(expectation = expectation(newerThan = null)))
  }

  @Test
  fun `una firma diversa si rifiuta, anche vuota`() {
    assertEquals(WatchApkRejection.WrongSignature, verify(facts = facts(signers = setOf("2e".repeat(32)))))
    assertEquals(WatchApkRejection.WrongSignature, verify(facts = facts(signers = emptySet())))
    assertEquals(WatchApkRejection.WrongSignature, verify(expectation = expectation(signers = emptySet()), facts = facts(signers = emptySet())))
    // Una rotazione della chiave aggiunge un firmatario: insiemi diversi, si rifiuta (Android lo rifiuterebbe comunque).
    assertEquals(WatchApkRejection.WrongSignature, verify(facts = facts(signers = ours + "3d".repeat(32))))
  }

  @Test
  fun `con uno SHA-256 sbagliato Android non apre il file`() {
    var inspected = 0
    val verifier = WatchApkVerifier(inspect = { inspected++; facts() })
    assertEquals(WatchApkRejection.Checksum, verifier.verify(file, expectation(sha256 = "0".repeat(64))))
    assertEquals(WatchApkRejection.Size, verifier.verify(file, expectation(sizeBytes = 99L)))
    assertEquals(0, inspected)
  }

  @Test
  fun `ogni rifiuto ha la sua parola stabile`() {
    assertEquals("checksum", WatchApkRejection.Checksum.token)
    assertEquals("wrong-signature", WatchApkRejection.WrongSignature.token)
    assertEquals(WatchApkRejection.NotNewer, WatchApkRejection.fromToken("older"))
    assertNull(WatchApkRejection.fromToken("sconosciuto"))
  }

  @Test
  fun `lo SHA-256 e' esadecimale minuscolo`() {
    val empty = File.createTempFile("empty", ".bin")
    try {
      assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", Sha256.of(empty))
    } finally {
      empty.delete()
    }
    assertEquals(true, Sha256.isHex("AB".repeat(32)))
    assertEquals(false, Sha256.isHex("ab".repeat(31)))
  }
}
