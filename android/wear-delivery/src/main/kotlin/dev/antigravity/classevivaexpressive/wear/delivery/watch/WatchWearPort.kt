package dev.antigravity.classevivaexpressive.wear.delivery.watch

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import dev.antigravity.classevivaexpressive.wear.delivery.awaitResult
import java.io.File

/**
 * Il Data Layer visto dall'installatore dell'orologio: chi e' collegato, i messaggi al telefono e il canale dell'APK.
 * Ogni metodo lancia se non riesce (chi chiama lo assorbe). Separato per provare l'installatore senza Play services.
 */
internal interface WatchWearPort {
  suspend fun connectedNodes(): List<String>

  suspend fun send(nodeId: String, path: String, data: ByteArray)

  /** Comincia a ricevere [channel] in [target]: la fine arriva a `onInputClosed`. */
  suspend fun receiveFile(channel: ChannelClient.Channel, target: File)

  suspend fun close(channel: ChannelClient.Channel)
}

/** Il Data Layer vero, coi client di Play services di [context]. */
internal class PlayServicesWatchWear(private val context: Context) : WatchWearPort {
  private val messages by lazy { Wearable.getMessageClient(context) }
  private val channels by lazy { Wearable.getChannelClient(context) }
  private val nodes by lazy { Wearable.getNodeClient(context) }

  override suspend fun connectedNodes(): List<String> = nodes.connectedNodes.awaitResult().map { it.id }

  override suspend fun send(nodeId: String, path: String, data: ByteArray) {
    messages.sendMessage(nodeId, path, data).awaitResult()
  }

  override suspend fun receiveFile(channel: ChannelClient.Channel, target: File) {
    channels.receiveFile(channel, Uri.fromFile(target), false).awaitResult()
  }

  override suspend fun close(channel: ChannelClient.Channel) {
    channels.close(channel).awaitResult()
  }
}
