import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Automatically injected by Oasis/Titan CI (-PTITAN_UPDATE_REPO="owner/repo")
val titanUpdateRepo = providers.gradleProperty("TITAN_UPDATE_REPO")
    .orElse("tahirsiddique4188-arch/AURA_ORIGNAL")
    .get()
    .trim()
    .ifBlank { "tahirsiddique4188-arch/AURA_ORIGNAL" }

val auraBuildStamp = providers.gradleProperty("AURA_BUILD_STAMP")
    .orElse("")
    .get()
    .trim()

val auraDriveClientId = providers.gradleProperty("AURA_DRIVE_CLIENT_ID")
    .orElse(providers.environmentVariable("AURA_DRIVE_CLIENT_ID"))
    .orElse("")
    .get()
    .trim()

val auraDriveClientSecret = providers.gradleProperty("AURA_DRIVE_CLIENT_SECRET")
    .orElse(providers.environmentVariable("AURA_DRIVE_CLIENT_SECRET"))
    .orElse("")
    .get()
    .trim()

android {
    namespace = "com.auraos.tahir"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.auraos.tahir"
        minSdk = 30
        targetSdk = 35
        versionCode = 174
        versionName = "20.0.6"

        // v19.7.0: arm64-v8a only. Every 2019+ phone that can run AURA's Gemini Live
        // stack is 64-bit; shipping armeabi-v7a duplicated sherpa-onnx, onnxruntime and
        // Live2DCubismCore native code. Dropping it roughly halves the native payload.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        buildConfigField("String", "UPDATE_REPO", "\"$titanUpdateRepo\"")
        buildConfigField("String", "BUILD_STAMP", "\"$auraBuildStamp\"")
        buildConfigField("String", "DRIVE_OAUTH_CLIENT_ID", "\"$auraDriveClientId\"")
        buildConfigField("String", "DRIVE_OAUTH_CLIENT_SECRET", "\"$auraDriveClientSecret\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("AURA_KEYSTORE_PATH")
                ?: (project.findProperty("AURA_KEYSTORE_PATH") as? String)
                ?: ""
            if (ksPath.isNotBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("AURA_KEYSTORE_PASSWORD")
                    ?: (project.findProperty("AURA_KEYSTORE_PASSWORD") as? String) ?: ""
                keyAlias = System.getenv("AURA_KEY_ALIAS")
                    ?: (project.findProperty("AURA_KEY_ALIAS") as? String) ?: ""
                keyPassword = System.getenv("AURA_KEY_PASSWORD")
                    ?: (project.findProperty("AURA_KEY_PASSWORD") as? String) ?: ""
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            val relSigning = signingConfigs.getByName("release")
            if (relSigning.storeFile != null) {
                signingConfig = relSigning
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // Store native .so files compressed inside the APK (smaller download/OTA).
        // The OS extracts them at install time; runtime behaviour is unchanged.
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

// AGP 9.0+ built-in Kotlin automatically uses android.compileOptions.targetCompatibility (Java 17)

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(files("libs/Live2DCubismCore.aar"))
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
