# Classeviva Expressive · Wear OS — regole R8 della release.

-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*

# Componenti istanziati dal sistema per nome (manifest): l'attivita', il servizio del Data Layer, le Tile e le
# complicazioni. AGP li tiene gia' dal manifest; le regole esplicite evitano sorprese con i nomi usati nelle Tile
# (LaunchAction per nome di classe) e nei test.
-keep class dev.antigravity.classevivaexpressive.wear.MainActivity { *; }
-keep class dev.antigravity.classevivaexpressive.wear.WatchWearListenerService { *; }
-keep class dev.antigravity.classevivaexpressive.wear.LessonTileService { *; }
-keep class dev.antigravity.classevivaexpressive.wear.OverviewTileService { *; }
-keep class dev.antigravity.classevivaexpressive.wear.LessonComplicationService { *; }
-keep class dev.antigravity.classevivaexpressive.wear.AverageComplicationService { *; }

# Kotlinx Serialization: i payload del protocollo condiviso (core-domain, SchoolWearProtocol.kt).
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keep class dev.antigravity.classevivaexpressive.core.domain.wear.** { *; }
-keepclassmembers class dev.antigravity.classevivaexpressive.** {
  kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class dev.antigravity.classevivaexpressive.**$Companion {
  kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.antigravity.classevivaexpressive.**$$serializer { *; }

-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
