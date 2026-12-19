import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// =========================================================================
// AURA OS v18.5.0 — Zero-Touch Sherpa-ONNX English KWS Auto-Provisioner
// Downloads sherpa-onnx-2.0.4.aar + English Zipformer KWS (int8, ~5 MB)
// automatically during Gradle/GitHub Actions build and generates BPE
// keywords.txt for direct agent names (NO "Hey" prefix required).
// =========================================================================
run {
    val libsDir = file("libs")
    val sherpaAar = File(libsDir, "sherpa-onnx.aar")
    val kwsDir = file("src/main/assets/sherpa_kws")
    val kwsReadyMarker = File(kwsDir, "keywords.txt")

    fun runCmd(vararg args: String) {
        val pb = ProcessBuilder(*args)
            .directory(projectDir)
            .redirectErrorStream(true)
        val proc = pb.start()
        val out = proc.inputStream.bufferedReader().readText()
        val code = proc.waitFor()
        if (code != 0) {
            throw GradleException("Command failed ($code): ${args.joinToString(" ")}\n$out")
        }
    }

    if (!sherpaAar.exists() || sherpaAar.length() < 1_000_000L) {
        libsDir.mkdirs()
        println("AURA OS: Downloading sherpa-onnx-2.0.4.aar ...")
        runCmd(
            "curl", "-fSL", "--retry", "3", "--connect-timeout", "30",
            "-o", sherpaAar.absolutePath,
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar"
        )
    }

    val encoderFile = File(kwsDir, "encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx")
    val tokensFile = File(kwsDir, "tokens.txt")
    if (!encoderFile.exists() || !tokensFile.exists()) {
        kwsDir.mkdirs()
        val tmpDir = File(layout.buildDirectory.asFile.get(), "sherpa_kws_tmp")
        tmpDir.mkdirs()
        val tarBz2 = File(tmpDir, "sherpa-kws-en.tar.bz2")
        if (!tarBz2.exists() || tarBz2.length() < 1_000_000L) {
            println("AURA OS: Downloading English KWS model (sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01)...")
            runCmd(
                "curl", "-fSL", "--retry", "3", "--connect-timeout", "30",
                "-o", tarBz2.absolutePath,
                "https://github.com/k2-fsa/sherpa-onnx/releases/download/kws-models/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01.tar.bz2"
            )
        }
        runCmd("tar", "-xjf", tarBz2.absolutePath, "-C", tmpDir.absolutePath)

        val extractedDir = File(tmpDir, "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01")
        val neededFiles = listOf(
            "encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
            "decoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
            "joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
            "tokens.txt"
        )
        for (name in neededFiles) {
            val src = File(extractedDir, name)
            if (!src.exists()) {
                throw GradleException("Missing KWS asset after extract: ${src.absolutePath}")
            }
            src.copyTo(File(kwsDir, name), overwrite = true)
        }
    }

    if (tokensFile.exists()) {
        // Always regenerate exact BPE-tokenized keywords.txt so all 18 wake phrases stay fresh on incremental builds
        val tokensTxt = File(kwsDir, "tokens.txt").readLines(Charsets.UTF_8)
            .mapNotNull { line ->
                val tok = line.trim().split(Regex("\\s+")).firstOrNull()
                if (tok.isNullOrBlank()) null else tok
            }
            .toSet()

        fun tokenizeWord(word: String): List<String> {
            val s = "\u2581" + word.uppercase()
            val out = mutableListOf<String>()
            var idx = 0
            while (idx < s.length) {
                var matched: String? = null
                val maxEnd = (idx + 12).coerceAtMost(s.length)
                for (end in maxEnd downTo (idx + 1)) {
                    val sub = s.substring(idx, end)
                    if (sub in tokensTxt) {
                        matched = sub
                        idx = end
                        break
                    }
                }
                if (matched != null) {
                    out.add(matched)
                } else {
                    val ch = s[idx].toString()
                    if (ch in tokensTxt) out.add(ch)
                    idx++
                }
            }
            return out
        }

        fun tokenizePhrase(phrase: String): List<String> {
            return phrase.trim().split(Regex("\\s+")).flatMap { tokenizeWord(it) }
        }

        val wakeEntries = listOf(
            "AURA" to "AURA",
            "HEY AURA" to "AURA",
            "MAYA" to "MAYA",
            "HEY MAYA" to "MAYA",
            "MAYRA" to "MAYRA",
            "MYRA" to "MAYRA",
            "HEY MAYRA" to "MAYRA",
            "LYRA" to "LYRA",
            "LIRA" to "LYRA",
            "HEY LYRA" to "LYRA",
            "ULTRON" to "ULTRON",
            "HEY ULTRON" to "ULTRON",
            "JARVIS" to "JARVIS",
            "HEY JARVIS" to "JARVIS",
            "ARGUS" to "ARGUS",
            "HEY ARGUS" to "ARGUS",
            "NOVA" to "NOVA",
            "HEY NOVA" to "NOVA"
        )
        val kwLines = wakeEntries.mapNotNull { (phrase, tag) ->
            val toks = tokenizePhrase(phrase)
            if (toks.isEmpty()) null else "${toks.joinToString(" ")} @$tag"
        }.distinct()
        kwsReadyMarker.writeText(kwLines.joinToString("\n") + "\n", Charsets.UTF_8)
        println("AURA OS: Generated Sherpa-ONNX keywords.txt:\n${kwLines.joinToString("\n")}")
    }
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
    .orElse("592335796433-3er6dcaal5gjdnhooodot7mf6j43cpfr.apps.googleusercontent.com")
    .get()
    .trim()

val auraDriveClientSecret = providers.gradleProperty("AURA_DRIVE_CLIENT_SECRET")
    .orElse("")
    .get()
    .trim()

android {
    namespace = "com.auraos.tahir"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.auraos.tahir"
        minSdk = 24
        targetSdk = 35
        versionCode = 111
        versionName = "18.19"

        // Strip huge unused x86/x86_64 PC emulator native libs (~35 MB saved!)
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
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

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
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
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(files("libs/Live2DCubismCore.aar"))
    implementation(files("libs/sherpa-onnx.aar"))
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
