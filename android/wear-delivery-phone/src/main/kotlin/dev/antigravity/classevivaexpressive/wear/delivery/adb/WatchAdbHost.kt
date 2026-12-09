package dev.antigravity.classevivaexpressive.wear.delivery.adb

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import org.bouncycastle.jce.X509Principal
import org.bouncycastle.x509.X509V3CertificateGenerator

/**
 * Il telefono come host ADB, per l'unica volta in cui l'app orologio va installata senza il Play Store: una chiave sua
 * (tenuta, cosi' l'orologio ricorda l'abbinamento) e un certificato firmato da se' per il TLS del debug wireless.
 *
 * La chiave non lascia mai il telefono e non autorizza niente finche' chi ha l'orologio al polso non scrive il codice
 * di abbinamento che l'orologio mostra. [deviceName] e' il nome con cui il telefono compare fra i dispositivi abbinati.
 */
public class WatchAdbHost(context: Context, private val deviceName: String) : AbsAdbConnectionManager() {
  private val directory = File(context.applicationContext.filesDir, "watch-adb").apply { mkdirs() }
  private val keyFile = File(directory, "key.pk8")
  private val certFile = File(directory, "cert.der")
  private val key: PrivateKey
  private val cert: Certificate

  init {
    setApi(Build.VERSION.SDK_INT)
    val kept = runCatching { readKey() to readCert() }.getOrNull()
    if (kept != null) {
      key = kept.first
      cert = kept.second
    } else {
      val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(KeyBits, SecureRandom()) }.generateKeyPair()
      key = pair.private
      val now = System.currentTimeMillis()
      @Suppress("DEPRECATION")
      cert = X509V3CertificateGenerator().apply {
        val name = X509Principal("CN=$deviceName")
        setSerialNumber(BigInteger.valueOf(now))
        setIssuerDN(name)
        setSubjectDN(name)
        setNotBefore(Date(now - DayMillis))
        setNotAfter(Date(now + ValidityMillis))
        setPublicKey(pair.public)
        setSignatureAlgorithm("SHA512withRSA")
      }.generate(key)
      keyFile.writeBytes(key.encoded)
      certFile.writeBytes(cert.encoded)
    }
  }

  override fun getPrivateKey(): PrivateKey = key

  override fun getCertificate(): Certificate = cert

  override fun getDeviceName(): String = deviceName

  private fun readKey(): PrivateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))

  private fun readCert(): Certificate =
    certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }

  private companion object {
    const val KeyBits = 2048
    const val DayMillis = 24L * 60 * 60 * 1000
    const val ValidityMillis = 10L * 365 * DayMillis
  }
}
