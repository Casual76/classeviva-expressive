package dev.antigravity.classevivaexpressive.core.domain.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Le modalita' delle funzioni, lette anche se le ha scritte una versione che conosceva funzioni che oggi non ci sono.
 *
 * Le chiavi sono nomi di [RegistroFeature], e una sola chiave sconosciuta fa fallire la lettura di **tutto** quello che sta
 * intorno: `ignoreUnknownKeys` vale per i campi, non per le chiavi di una mappa. I backup della 7.17.1 contengono sempre
 * `MEETINGS`, tolto con i colloqui, e venivano rifiutati per intero. Qui le voci che non si riconoscono si saltano, e
 * [AppSettings.getFeatureMode] usa per loro il valore di serie. Il formato scritto e' quello di sempre.
 */
internal object FeatureModesSerializer : KSerializer<Map<RegistroFeature, FeatureCapabilityMode>> {
  private val names = MapSerializer(String.serializer(), String.serializer())

  override val descriptor: SerialDescriptor = names.descriptor

  override fun serialize(encoder: Encoder, value: Map<RegistroFeature, FeatureCapabilityMode>) =
    names.serialize(encoder, value.entries.associate { (feature, mode) -> feature.name to mode.name })

  override fun deserialize(decoder: Decoder): Map<RegistroFeature, FeatureCapabilityMode> = buildMap {
    names.deserialize(decoder).forEach { (featureName, modeName) ->
      val feature = RegistroFeature.entries.firstOrNull { it.name == featureName } ?: return@forEach
      val mode = FeatureCapabilityMode.entries.firstOrNull { it.name == modeName } ?: return@forEach
      put(feature, mode)
    }
  }
}
