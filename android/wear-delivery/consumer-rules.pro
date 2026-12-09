# I messaggi fra telefono e orologio (kotlinx.serialization): i serializzatori generati si cercano per nome.
-keepclassmembers class dev.antigravity.classevivaexpressive.wear.delivery.** {
  kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class dev.antigravity.classevivaexpressive.wear.delivery.**$Companion {
  kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.antigravity.classevivaexpressive.wear.delivery.**$$serializer { *; }
