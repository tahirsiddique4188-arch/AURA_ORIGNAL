# AURA OS v19.9.0 — Play-Protect-Clean R8 (Shrink unused code & resources WITHOUT obfuscation)
-dontobfuscate

# AURA OS v19.7.0 — Clean Standard R8 Rules (Play Protect Safe, No Homoglyph Obfuscation)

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
# v19.7.0: the previous SwarmTask/SwarmStep/SwarmStatus rules referenced classes that do not
# exist (dead rules). Keep the real swarm models and the config/subscription DTOs that are
# persisted or passed through Gson so release builds never strip their fields or constructors.
-keep class com.auraos.tahir.swarm.SwarmTaskState { *; }
-keep class com.auraos.tahir.swarm.SwarmStepLog { *; }
-keep class com.auraos.tahir.swarm.SwarmAgentProfile { *; }
-keep class com.auraos.tahir.config.ModelOption { *; }
-keep class com.auraos.tahir.config.VoiceOption { *; }
-keep class com.auraos.tahir.config.OrbStyleOption { *; }
-keep class com.auraos.tahir.system.RemoteStoreConfig { *; }
-keep class com.auraos.tahir.system.AccountSessionState { *; }
-keep class com.auraos.tahir.system.DynamicUpiOrder { *; }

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


# Suppress harmless warnings from third-party libraries
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.bouncycastle.**
-dontwarn com.google.crypto.tink.**
-dontwarn com.google.zxing.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# AURA OS v19.6.0 — Additional R8 Hardening & Size Reduction
-keep class com.auraos.tahir.system.ReleaseUpdateInfo { *; }
-keep class com.auraos.tahir.system.AuraLicenseState { *; }
-keep class com.auraos.tahir.system.AuraSubscriptionState { *; }
-keep class com.auraos.tahir.system.PermissionItemStatus { *; }
-keep class com.auraos.tahir.system.CapturedNotification { *; }

# Keep Gson & Kotlinx serialization reflection metadata safe
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# Strip verbose/debug Android Log calls in Release builds (smaller DEX, zero log leakage)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
