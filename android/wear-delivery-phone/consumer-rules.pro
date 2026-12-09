# Prima installazione dell'app orologio (adb/WatchAdbInstaller, libadb-android): libadb cerca il provider TLS 1.3 di
# Conscrypt per nome e parla all'orologio con classi sue in parte per riflessione. Piccola, si tiene intera. Conscrypt
# porta le sue regole nell'AAR.
-keep class io.github.muntashirakon.adb.** { *; }
-keep class io.github.muntashirakon.crypto.spake2.** { *; }
-dontwarn io.github.muntashirakon.**
-dontwarn javax.naming.**
