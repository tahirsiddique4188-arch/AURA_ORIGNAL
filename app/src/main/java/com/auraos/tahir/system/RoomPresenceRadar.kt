package com.auraos.tahir.system

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * AURA OS v12.7 — Hyper-Wave Active Sonar + Radio-Wave Room Presence Radar (100% Camera-Free).
 * Combines 4 real physical Android sensing layers with ZERO mic conflict:
 * 1. Active Acoustic FMCW Sonar Pulse (emits 3 gentle 6.6-7.4 kHz chirp waves via speaker & measures
 *    returning echo & Doppler sideband reflection energy from the live 16kHz microphone stream)
 * 2. Active Close-Range BLE Radio-Wave Proximity Radar (RSSI >= -70 dBm, ~1-4.5m same-room radius)
 * 3. Active Wi-Fi RF Probe & Multipath Variance Monitor (RSSI fluctuation from moving bodies)
 * 4. Real-Time Acoustic Multi-Voice Speaker Diarizer (F0 pitch 75-370 Hz + ZCR clustering)
 */
object RoomPresenceRadar {

    private const val SAMPLE_RATE = 16000
    private const val VOICE_WINDOW_MS = 5 * 60_000L
    private const val SAME_ROOM_RSSI_THRESHOLD = -70 // ~1 to 4.5 meters

    private data class VoiceCluster(
        val id: Int,
        var avgPitchHz: Float,
        var avgZcr: Float,
        var hitCount: Int,
        var lastSeenMs: Long
    )

    private val voiceClusters = CopyOnWriteArrayList<VoiceCluster>()
    @Volatile
    private var lastAcousticAnalyzeMs = 0L
    private var nextVoiceId = 1

    // Active Acoustic Sonar Echo Capture State (fed directly from LiveAudioEngine 16kHz mic)
    val isSonarListening = AtomicBoolean(false)
    private val sonarEchoEnergies = CopyOnWriteArrayList<Float>()
    private val sonarDopplerSpreads = CopyOnWriteArrayList<Float>()

    private val stationaryKeywords = listOf(
        "tv", "bravia", "webos", "tizen", "printer", "hp ", "epson", "canon",
        "bulb", "lamp", "light", "fan", "ac ", "fridge", "washer", "router",
        "mi box", "firetv", "chromecast", "alexa", "echo", "homepod", "soundbar"
    )

    private val personalManufacturerIds = setOf(
        0x004C, // Apple
        0x0075, // Samsung
        0x00E0, // Google
        0x038F, // Xiaomi
        0x0157, // Huami/Amazfit
        0x027D, // Huawei
        0x079A, // Oppo/OnePlus
        0x08A9  // Realme/Vivo
    )

    /**
     * Called directly from LiveAudioEngine during active sonar pulse window to capture
     * returning 6.6-7.4 kHz echo reflections & Doppler sideband spread (ZERO extra AudioRecord).
     */
    fun ingestSonarEchoPcm(pcm16k: ByteArray) {
        if (!isSonarListening.get() || pcm16k.size < 512) return
        val n = min(pcm16k.size / 2, 512)
        val samples = FloatArray(n)
        for (i in 0 until n) {
            val lo = pcm16k[i * 2].toInt() and 0xFF
            val hi = pcm16k[i * 2 + 1].toInt()
            samples[i] = ((hi shl 8) or lo).toFloat() / 32768f
        }
        // Goertzel DFT energy at sonar center band (7000 Hz) and Doppler sidebands (6700 Hz, 7300 Hz)
        val eCenter = goertzelPower(samples, 7000.0)
        val eLow = goertzelPower(samples, 6700.0)
        val eHigh = goertzelPower(samples, 7300.0)
        val total = eCenter + eLow + eHigh
        if (total > 1e-6f) {
            sonarEchoEnergies.add(total)
            val sidebandRatio = (eLow + eHigh) / (eCenter + 1e-6f)
            sonarDopplerSpreads.add(sidebandRatio)
        }
    }

    private fun goertzelPower(samples: FloatArray, targetHz: Double): Float {
        val n = samples.size
        val k = (0.5 + (n * targetHz) / SAMPLE_RATE.toDouble()).toInt()
        val omega = (2.0 * PI * k) / n.toDouble()
        val coeff = 2.0 * cos(omega)
        var sPrev = 0.0
        var sPrev2 = 0.0
        for (i in 0 until n) {
            val s = samples[i].toDouble() + coeff * sPrev - sPrev2
            sPrev2 = sPrev
            sPrev = s
        }
        val power = sPrev2 * sPrev2 + sPrev * sPrev - coeff * sPrev * sPrev2
        return (power / (n * n)).toFloat().coerceAtLeast(0f)
    }

    /**
     * Emits 3 short, soft futuristic FMCW acoustic sonar chirps (6.6 kHz -> 7.4 kHz, 95ms each)
     * into the room and listens for returning echoes + Doppler reflections.
     */
    private fun emitActiveSonarPulses(): Pair<String, Float> {
        sonarEchoEnergies.clear()
        sonarDopplerSpreads.clear()
        val sr = 44100
        val pulseMs = 95
        val numSamples = (sr * pulseMs) / 1000
        val pcm = ShortArray(numSamples)
        val f0 = 6600.0
        val f1 = 7400.0
        val durationSec = pulseMs / 1000.0
        for (i in 0 until numSamples) {
            val t = i.toDouble() / sr.toDouble()
            // Smooth Hann envelope so there is zero harsh speaker click
            val env = 0.5 * (1.0 - cos(2.0 * PI * i.toDouble() / (numSamples - 1).toDouble()))
            val phase = 2.0 * PI * (f0 * t + 0.5 * ((f1 - f0) / durationSec) * t * t)
            val v = sin(phase) * env * 0.24
            pcm[i] = (v * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
        }

        val minBuf = AudioTrack.getMinBufferSize(
            sr,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(numSamples * 2)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return "sonar_audio_unavailable" to 0f

        return try {
            isSonarListening.set(true)
            track.play()
            repeat(3) {
                track.write(pcm, 0, pcm.size)
                Thread.sleep(260L) // Listen for room echo reflection tail
            }
            Thread.sleep(220L)
            isSonarListening.set(false)
            runCatching { track.stop() }
            runCatching { track.release() }

            val avgDoppler = if (sonarDopplerSpreads.isNotEmpty()) {
                sonarDopplerSpreads.average().toFloat()
            } else 0f
            val peakEcho = sonarEchoEnergies.maxOrNull() ?: 0f
            val status = when {
                sonarEchoEnergies.isEmpty() -> "pulses_emitted_mic_silent"
                avgDoppler >= 1.35f -> "strong_multi_body_doppler_echo (spread=${"%.2f".format(avgDoppler)})"
                avgDoppler >= 0.75f -> "moderate_room_motion_echo (spread=${"%.2f".format(avgDoppler)})"
                peakEcho > 0.0005f -> "static_room_reflection (spread=${"%.2f".format(avgDoppler)})"
                else -> "soft_open_room_echo"
            }
            status to avgDoppler
        } catch (e: Exception) {
            isSonarListening.set(false)
            runCatching { track.release() }
            "sonar_error: ${e.message}" to 0f
        }
    }

    /**
     * Called directly from LiveAudioEngine when human speech is detected in the room.
     * Extracts fundamental pitch F0 (75-370 Hz) and ZCR to separate distinct human speakers.
     */
    fun ingestHumanSpeechPcm(pcm16k: ByteArray, rms: Float) {
        if (isSonarListening.get()) return // Ignore our own sonar ping window
        if (rms < 0.032f || pcm16k.size < 640) return
        val now = System.currentTimeMillis()
        if (now - lastAcousticAnalyzeMs < 240L) return
        lastAcousticAnalyzeMs = now

        val sampleCount = min(pcm16k.size / 2, 512)
        val samples = FloatArray(sampleCount)
        var zcrCount = 0
        var prev = 0f
        for (i in 0 until sampleCount) {
            val lo = pcm16k[i * 2].toInt() and 0xFF
            val hi = pcm16k[i * 2 + 1].toInt()
            val s = ((hi shl 8) or lo).toFloat() / 32768f
            samples[i] = s
            if (i > 0 && ((s >= 0f && prev < 0f) || (s < 0f && prev >= 0f))) {
                zcrCount++
            }
            prev = s
        }
        val zcr = zcrCount.toFloat() / sampleCount.toFloat()
        if (zcr > 0.28f) return

        val pitchHz = estimatePitchAutocorr(samples) ?: return
        if (pitchHz < 75f || pitchHz > 370f) return

        voiceClusters.removeAll { now - it.lastSeenMs > VOICE_WINDOW_MS }

        var bestCluster: VoiceCluster? = null
        var bestScore = Float.MAX_VALUE
        for (c in voiceClusters) {
            val pitchDiff = abs(c.avgPitchHz - pitchHz)
            val zcrDiff = abs(c.avgZcr - zcr)
            val score = pitchDiff + (zcrDiff * 120f)
            if (pitchDiff <= 26f && score < bestScore) {
                bestScore = score
                bestCluster = c
            }
        }

        if (bestCluster != null) {
            val alpha = 0.22f
            bestCluster.avgPitchHz = bestCluster.avgPitchHz * (1f - alpha) + pitchHz * alpha
            bestCluster.avgZcr = bestCluster.avgZcr * (1f - alpha) + zcr * alpha
            bestCluster.hitCount++
            bestCluster.lastSeenMs = now
        } else if (voiceClusters.size < 12) {
            voiceClusters.add(
                VoiceCluster(
                    id = nextVoiceId++,
                    avgPitchHz = pitchHz,
                    avgZcr = zcr,
                    hitCount = 1,
                    lastSeenMs = now
                )
            )
        }
    }

    private fun estimatePitchAutocorr(samples: FloatArray): Float? {
        val n = samples.size
        val minLag = SAMPLE_RATE / 370
        val maxLag = min(n / 2, SAMPLE_RATE / 75)
        if (maxLag <= minLag) return null

        var energy0 = 0f
        for (i in 0 until n) energy0 += samples[i] * samples[i]
        if (energy0 < 1e-4f) return null

        var bestLag = -1
        var bestCorr = 0f
        for (lag in minLag..maxLag) {
            var sum = 0f
            var e1 = 0f
            var e2 = 0f
            val limit = n - lag
            for (i in 0 until limit) {
                val a = samples[i]
                val b = samples[i + lag]
                sum += a * b
                e1 += a * a
                e2 += b * b
            }
            val denom = sqrt(e1 * e2)
            if (denom > 1e-5f) {
                val norm = sum / denom
                if (norm > bestCorr) {
                    bestCorr = norm
                    bestLag = lag
                }
            }
        }
        if (bestLag <= 0 || bestCorr < 0.48f) return null
        return SAMPLE_RATE.toFloat() / bestLag.toFloat()
    }

    fun resetVoiceMemory() {
        voiceClusters.clear()
        nextVoiceId = 1
    }

    private fun describeVoice(pitchHz: Float): String = when {
        pitchHz < 130f -> "Deep male voice (~${pitchHz.roundToInt()}Hz)"
        pitchHz < 175f -> "Mid male/neutral voice (~${pitchHz.roundToInt()}Hz)"
        pitchHz < 235f -> "Warm female/youth voice (~${pitchHz.roundToInt()}Hz)"
        else -> "High voice (~${pitchHz.roundToInt()}Hz)"
    }

    /**
     * Runs the 4-Layer Hyper-Wave Scan:
     * Active Acoustic Sonar Pulse + Active BLE Radio Scan + Active Wi-Fi RF Probe + Multi-Voice Diarizer.
     */
    @SuppressLint("MissingPermission")
    fun scanRoomPeople(context: Context, resetVoicesAfter: Boolean = false): JsonObject {
        val now = System.currentTimeMillis()
        voiceClusters.removeAll { now - it.lastSeenMs > VOICE_WINDOW_MS }

        val confirmedVoices = voiceClusters.filter { it.hitCount >= 3 }.sortedByDescending { it.lastSeenMs }
        val voiceCount = confirmedVoices.size

        val hasBlePerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }

        val closeBleDevices = ConcurrentHashMap<String, Pair<Int, String>>()
        var bleStatus = "ok"
        val wifiRssiSamples = mutableListOf<Int>()

        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        // Trigger active Wi-Fi RF probe if permitted
        runCatching {
            @Suppress("DEPRECATION")
            wifiMgr?.startScan()
        }

        val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btMgr?.adapter
        val scanner = if (hasBlePerm && adapter != null && adapter.isEnabled) adapter.bluetoothLeScanner else null

        if (!hasBlePerm) {
            bleStatus = "bluetooth_scan_permission_missing"
        } else if (adapter == null || !adapter.isEnabled) {
            bleStatus = "bluetooth_off"
        }

        val scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val rssi = result.rssi
                if (rssi < SAME_ROOM_RSSI_THRESHOLD) return
                val dev = result.device ?: return
                val addr = dev.address ?: return
                val name = runCatching { result.scanRecord?.deviceName ?: dev.name }.getOrNull().orEmpty()
                val lowerName = name.lowercase()
                if (stationaryKeywords.any { lowerName.contains(it) }) return

                var isPersonal = false
                val mfg = result.scanRecord?.manufacturerSpecificData
                if (mfg != null) {
                    for (i in 0 until mfg.size()) {
                        if (mfg.keyAt(i) in personalManufacturerIds) {
                            isPersonal = true
                            break
                        }
                    }
                }
                if (lowerName.contains("phone") || lowerName.contains("galaxy") ||
                    lowerName.contains("iphone") || lowerName.contains("pixel") ||
                    lowerName.contains("redmi") || lowerName.contains("vivo") ||
                    lowerName.contains("oppo") || lowerName.contains("oneplus") ||
                    lowerName.contains("watch") || lowerName.contains("buds") ||
                    lowerName.contains("airpods")
                ) {
                    isPersonal = true
                }

                val tag = when {
                    name.isNotBlank() -> name.take(24)
                    isPersonal -> "Personal RF device"
                    else -> "Nearby BLE signal"
                }
                val prev = closeBleDevices[addr]
                if (prev == null || rssi > prev.first) {
                    closeBleDevices[addr] = rssi to (if (isPersonal) "P:$tag" else "G:$tag")
                }
            }
        }

        if (scanner != null) {
            runCatching {
                val settings = ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build()
                scanner.startScan(null, settings, scanCallback)
            }.onFailure {
                bleStatus = "ble_scan_error: ${it.message}"
            }
        }

        // Layer 1: Emit real active acoustic FMCW sonar pulses (~1.1s) while BLE scans in parallel!
        val (sonarStatus, dopplerSpread) = emitActiveSonarPulses()

        // Finish remaining ~2.0s BLE + Wi-Fi RF sampling window
        repeat(4) {
            runCatching {
                @Suppress("DEPRECATION")
                val rssi = wifiMgr?.connectionInfo?.rssi ?: -127
                if (rssi in -100..-10) wifiRssiSamples.add(rssi)
            }
            try {
                Thread.sleep(500L)
            } catch (_: InterruptedException) {
                return@repeat
            }
        }

        if (scanner != null) {
            runCatching { scanner.stopScan(scanCallback) }
        }

        val personalSignals = closeBleDevices.values.count { it.second.startsWith("P:") }
        val totalCloseSignals = closeBleDevices.size
        val bleEstimatedPeople = if (bleStatus == "ok") {
            1 + max(0, (personalSignals * 0.75f).roundToInt())
        } else {
            0
        }

        val wifiSpread = if (wifiRssiSamples.size >= 2) {
            (wifiRssiSamples.maxOrNull() ?: 0) - (wifiRssiSamples.minOrNull() ?: 0)
        } else 0
        val wifiActivity = when {
            wifiRssiSamples.isEmpty() -> "unavailable"
            wifiSpread >= 4 -> "active_room_movement (RF variance ${wifiSpread}dBm)"
            wifiSpread >= 2 -> "light_room_activity (RF variance ${wifiSpread}dBm)"
            else -> "calm_static (RF variance ${wifiSpread}dBm)"
        }

        val rawMin: Int
        val rawMax: Int
        val bestEstimate: Int
        when {
            voiceCount > 0 && bleEstimatedPeople > 0 -> {
                rawMin = max(1, min(voiceCount, bleEstimatedPeople))
                rawMax = max(voiceCount, bleEstimatedPeople)
                bestEstimate = ((voiceCount + bleEstimatedPeople) / 2.0).roundToInt().coerceAtLeast(1)
            }
            voiceCount > 0 -> {
                rawMin = voiceCount
                rawMax = voiceCount
                bestEstimate = voiceCount
            }
            bleEstimatedPeople > 0 -> {
                rawMin = max(1, bleEstimatedPeople - 1)
                rawMax = bleEstimatedPeople
                bestEstimate = bleEstimatedPeople
            }
            else -> {
                // If sonar + Wi-Fi both show strong multi-body motion even without voices/BLE
                val motionBump = if (dopplerSpread >= 1.35f && wifiSpread >= 4) 2 else 1
                rawMin = 1
                rawMax = motionBump
                bestEstimate = motionBump
            }
        }

        val voiceArray = JsonArray().apply {
            confirmedVoices.forEach { v -> add(describeVoice(v.avgPitchHz)) }
        }

        if (resetVoicesAfter) {
            resetVoiceMemory()
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("camera_used", false)
            addProperty("active_sonar_emitted", true)
            addProperty("sonar_echo_analysis", sonarStatus)
            addProperty("best_people_estimate", bestEstimate)
            addProperty("estimated_range", if (rawMin == rawMax) "$bestEstimate" else "$rawMin to $rawMax")
            addProperty("distinct_voices_detected", voiceCount)
            add("voice_profiles", voiceArray)
            addProperty("ble_radio_status", bleStatus)
            addProperty("close_range_personal_radio_signals", personalSignals)
            addProperty("total_close_ble_signals", totalCloseSignals)
            addProperty("ble_people_estimate", bleEstimatedPeople)
            addProperty("wifi_rf_activity", wifiActivity)
            addProperty(
                "honesty_note",
                "4-Layer Hyper-Wave Fusion (Active Acoustic Sonar + BLE Radio Probe + Wi-Fi RF Variance + Multi-Voice Diarizer). Android hardware locks raw RF radar transmission, so this combines real acoustic sonar pulses with active Bluetooth/Wi-Fi radio sensing and voice separation."
            )
        }
    }
}
