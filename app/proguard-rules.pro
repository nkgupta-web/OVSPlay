# OVSPlay Release R8 / ProGuard Keep Rules

# Preserve Kotlin metadata and coroutines
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# AndroidX Media3 (ExoPlayer, Extractors, MediaSession)
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# NextLib & FFmpeg JNI native bridges (never obfuscate or strip JNI method signatures)
-keep class io.github.anilbeesetti.nextlib.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-dontwarn io.github.anilbeesetti.nextlib.**

# DataStore & Preferences serialization
-keep class androidx.datastore.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { *; }

# AndroidX Biometric & Keyguard / DEVICE_CREDENTIAL
-keep class androidx.biometric.** { *; }
-dontwarn androidx.biometric.**

# Coil image & video frame decoders
-keep class coil.** { *; }
-dontwarn coil.**
