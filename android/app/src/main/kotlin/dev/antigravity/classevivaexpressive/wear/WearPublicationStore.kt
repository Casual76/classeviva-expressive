package dev.antigravity.classevivaexpressive.wear

import android.content.Context
import android.util.AtomicFile
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import java.io.File
import java.util.Properties

internal data class PublishedKey(val fingerprint: String, val version: Long)

internal data class WearPublication(
  val node: String? = null,
  val owner: String? = null,
  val since: Long = 0,
  val pendingWithdrawal: Boolean = false,
  val keys: Map<String, PublishedKey> = emptyMap(),
)

internal interface WearPublicationStore {
  fun load(): WearPublication
  fun save(state: WearPublication)
}

/** Niente backup o dati scolastici. Si salva l'intenzione di ritirare prima di toccare il Data Layer. */
internal class FileWearPublicationStore(context: Context) : WearPublicationStore {
  private val file = AtomicFile(File(context.noBackupFilesDir, "school-wear.properties"))

  override fun load(): WearPublication {
    if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return WearPublication()
    return runCatching {
      val props = Properties().apply { file.openRead().use { load(it) } }
      WearPublication(
        node = props.getProperty("node"),
        owner = props.getProperty("owner"),
        since = props.getProperty("since").toLong(),
        pendingWithdrawal = props.getProperty("pending").toBooleanStrict(),
        keys = SchoolWearKeys.All.mapNotNull { key ->
          props.getProperty(key)?.let { key to PublishedKey(it.substringBefore(':'), it.substringAfter(':').toLong()) }
        }.toMap(),
      )
    }.getOrElse { WearPublication(pendingWithdrawal = true) }
  }

  override fun save(state: WearPublication) {
    val props = Properties().apply {
      state.node?.let { setProperty("node", it) }
      state.owner?.let { setProperty("owner", it) }
      setProperty("since", state.since.toString())
      setProperty("pending", state.pendingWithdrawal.toString())
      state.keys.forEach { (key, item) -> setProperty(key, "${item.fingerprint}:${item.version}") }
    }
    val output = file.startWrite()
    try {
      props.store(output, null)
      file.finishWrite(output)
    } catch (error: Exception) {
      file.failWrite(output)
      throw error
    }
  }
}
