package dev.antigravity.classevivaexpressive.core.data.upgrade

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.ProviderException
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Un AndroidKeyStore in memoria, con chiavi che dipendono solo dal nome: i file cifrati dalla 7.17.1 in un altro processo si
 * aprono anche qui. Si puo' guastare come si guasta quello di un telefono.
 */
class FakeAndroidKeyStore : KeyStoreSpi() {
  companion object {
    private val keys = ConcurrentHashMap<String, Key>()
    private var oldKeySeed = 0

    /** Il Keystore non crea chiavi nuove. */
    var refusesNewKeys = false

    fun install() {
      keys.clear()
      oldKeySeed = 0
      refusesNewKeys = false
      Security.removeProvider("AndroidKeyStore")
      Security.addProvider(FakeProvider())
    }

    /** La chiave del vecchio archivio non e' piu' quella che l'ha cifrato; con `false` torna buona. */
    fun breakOldKey(broken: Boolean) {
      oldKeySeed = if (broken) 9 else 0
      keys.keys.filter { "master" in it }.forEach { keys[it] = keyFor(it) }
    }

    private fun keyFor(alias: String): SecretKey =
      SecretKeySpec(ByteArray(32) { (it + (if ("master" in alias) oldKeySeed else 0) + alias.length).toByte() }, "AES")
  }

  class FakeProvider : Provider("AndroidKeyStore", 1.0, "in memoria, solo per le prove") {
    init {
      put("KeyStore.AndroidKeyStore", FakeAndroidKeyStore::class.java.name)
      put("KeyGenerator.AES", Generator::class.java.name)
    }
  }

  class Generator : KeyGeneratorSpi() {
    private var alias = ""
    override fun engineInit(random: SecureRandom?) = Unit
    override fun engineInit(keySize: Int, random: SecureRandom?) = Unit
    override fun engineInit(spec: AlgorithmParameterSpec?, random: SecureRandom?) {
      alias = (spec as KeyGenParameterSpec).keystoreAlias
    }
    override fun engineGenerateKey(): SecretKey {
      if (refusesNewKeys && "master" !in alias) throw ProviderException("Keystore occupato")
      return keyFor(alias).also { keys[alias] = it }
    }
  }

  override fun engineGetKey(alias: String, password: CharArray?): Key? = keys[alias]
  override fun engineContainsAlias(alias: String) = keys.containsKey(alias)
  override fun engineIsKeyEntry(alias: String) = keys.containsKey(alias)
  override fun engineDeleteEntry(alias: String) { keys.remove(alias) }
  override fun engineAliases(): Enumeration<String> = Collections.enumeration(keys.keys)
  override fun engineSize() = keys.size
  override fun engineGetCreationDate(alias: String?) = Date(0)
  override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null
  override fun engineGetCertificate(alias: String?): Certificate? = null
  override fun engineGetCertificateAlias(certificate: Certificate?): String? = null
  override fun engineIsCertificateEntry(alias: String?) = false
  override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) { keys[alias] = key }
  override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) = Unit
  override fun engineSetCertificateEntry(alias: String?, certificate: Certificate?) = Unit
  override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
  override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
}
