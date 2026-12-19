# AURA OS v18.5.0 — Hardened R8 Full Code Obfuscation & Anti-Reverse-Engineering Rules

-obfuscationdictionary obfuscation-dict.txt
-classobfuscationdictionary obfuscation-dict.txt
-packageobfuscationdictionary obfuscation-dict.txt
-repackageclasses 'o0'
-allowaccessmodification

# Keep generic signatures & annotations required by Gson TypeToken and Compose
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes InnerClasses
-keepattributes EnclosingMethod

# Keep ONLY Gson data models intact; allow DirectDriveBrainClient, AuraCryptoEngine & BrainSyncAgent to be fully obfuscated!
-keep class com.auraos.tahir.brain.AuraNote { *; }
-keep class com.auraos.tahir.brain.AuraTaskItem { *; }
-keep class com.auraos.tahir.brain.AuraMemoryFact { *; }
-keep class com.auraos.tahir.brain.AuraCustomSkill { *; }
-keep class com.auraos.tahir.brain.AuraMacro { *; }
-keep class com.auraos.tahir.brain.AuraChatTurn { *; }
-keep class com.auraos.tahir.brain.SoulProfile { *; }
-keep class com.auraos.tahir.brain.MoodProfile { *; }
-keep class com.auraos.tahir.brain.AuraEpisode { *; }
-keep class com.auraos.tahir.brain.AuraHabitPattern { *; }
-keep class com.auraos.tahir.brain.AuraBrainBackup { *; }
-keep class com.auraos.tahir.config.AuraSettings { *; }
-keep class com.auraos.tahir.swarm.SwarmTask { *; }
-keep class com.auraos.tahir.swarm.SwarmStep { *; }
-keep class com.auraos.tahir.swarm.SwarmStatus { *; }

# Keep Android Manifest-registered components & WebView bridges
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.accessibilityservice.AccessibilityService
-keep public class * extends android.service.notification.NotificationListenerService
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep Live2D Cubism Native JNI bindings intact
-keep class com.live2d.** { *; }
-dontwarn com.live2d.**

# Keep Sherpa-ONNX Native JNI bindings intact
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**

# Suppress harmless warnings from third-party libraries
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.bouncycastle.**
-dontwarn com.google.crypto.tink.**
-dontwarn com.google.zxing.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
