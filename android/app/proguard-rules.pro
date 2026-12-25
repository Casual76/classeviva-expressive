# Classeviva Expressive — R8 release rules (Fluid Engine 4.0 R35).
# Note: Do NOT add `-keep class org.bouncycastle.**` here; `engine-account/consumer-rules.pro`
# intentionally lets R8 tree-shake unused Bouncy Castle JCA/X.509 classes (F8.55).

-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*

# Retrofit + Gson DTOs & Gateway models (used by ClassevivaAuthService, ClassevivaApiService, ClassevivaGatewayService)
-keep class dev.antigravity.classevivaexpressive.core.network.client.*Dto { *; }
-keep class dev.antigravity.classevivaexpressive.core.network.client.Gateway** { *; }
-keep class dev.antigravity.classevivaexpressive.core.domain.model.** { *; }
-keepclassmembers class * {
  @com.google.gson.annotations.SerializedName <fields>;
}
-keep interface dev.antigravity.classevivaexpressive.core.network.client.ClassevivaAuthService { *; }
-keep interface dev.antigravity.classevivaexpressive.core.network.client.ClassevivaApiService { *; }
-keep interface dev.antigravity.classevivaexpressive.core.network.client.ClassevivaGatewayService { *; }

# Kotlinx Serialization models across app/core/feature modules
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class dev.antigravity.classevivaexpressive.** {
  kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class dev.antigravity.classevivaexpressive.**$Companion {
  kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.antigravity.classevivaexpressive.**$$serializer { *; }

# Android components instantiated reflectively (Widgets, Providers, Workers)
-keep class dev.antigravity.classevivaexpressive.feature.widgets.SchoolOverviewWidget { *; }
-keep class dev.antigravity.classevivaexpressive.feature.widgets.SchoolOverviewWidgetReceiver { *; }
-keep class dev.antigravity.classevivaexpressive.core.assistant.pampai.RegistroToolHostProvider { *; }
-keep class dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAttachmentProvider { *; }
-keep class * extends androidx.work.ListenableWorker {
  public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Play services manca apposta quando il ponte con l'orologio e' spento (orologio=false in app/build.gradle).
-dontwarn com.google.android.gms.**

# Tink / legacy EncryptedSharedPreferences read-only migration bridge
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
