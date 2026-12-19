package com.auraos.tahir.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.abs
import kotlin.math.sqrt

enum class AuraPhysicalGesture(
    val id: String,
    val label: String,
    val livePromptHint: String
) {
    HEAD_PAT(
        id = "head_pat",
        label = "Head Pat",
        livePromptHint = "[PHYSICAL_REACTION: The user is gently patting your head like a cute companion. React warmly, affectionately, or shyly in 1 very short natural sentence.]"
    ),
    BACK_TAP(
        id = "back_tap",
        label = "Back Tap",
        livePromptHint = "[PHYSICAL_REACTION: The user playfully double-tapped the back or side of the phone to get your attention. React playfully in 1 very short natural sentence.]"
    ),
    SHAKE_DIZZY(
        id = "dizzy",
        label = "Dizzy Shake",
        livePromptHint = "[PHYSICAL_REACTION: The user just shook the phone! React like you feel playfully dizzy and tell them to stop shaking you in 1 very short funny sentence.]"
    ),
    PROXIMITY_WAVE(
        id = "peekaboo",
        label = "Peek-a-Boo",
        livePromptHint = "[PHYSICAL_REACTION: The user waved their hand closely over the top of the phone playing peek-a-boo. React cutely in 1 very short natural sentence.]"
    ),
    POKE_TICKLE(
        id = "poke_tickle",
        label = "Tickle Poke",
        livePromptHint = "[PHYSICAL_REACTION: The user playfully poked and tickled you on screen. React with a light laugh or teasing 1-sentence reply.]"
    ),
    CHARGING_SURGE(
        id = "charging",
        label = "Energy Surge",
        livePromptHint = "[PHYSICAL_REACTION: The user just plugged in the phone charger. React happily like you just got a burst of energy in 1 very short sentence.]"
    ),
    FLIP_SLEEP(
        id = "sleepy",
        label = "Sleep Mode",
        livePromptHint = ""
    ),
    // Expressive AI-driven emotion reactions (triggered live via express_emotion tool)
    ANGRY_FLAME(
        id = "angry_flame",
        label = "Fierce Anger",
        livePromptHint = ""
    ),
    SPICY_SPARK(
        id = "spicy_jhal",
        label = "Spicy Attitude",
        livePromptHint = ""
    ),
    OBHIMAN_POUT(
        id = "obhiman_pout",
        label = "Obhiman Pout",
        livePromptHint = ""
    ),
    JEALOUS_GLARE(
        id = "jealous_glare",
        label = "Jealous Glare",
        livePromptHint = ""
    ),
    TEARY_SAD(
        id = "teary_sad",
        label = "Emotional Hurt",
        livePromptHint = ""
    ),
    BLUSH_HEART(
        id = "blush_heart",
        label = "Warm Blush",
        livePromptHint = ""
    )
}

data class AuraTiltVector(
    val x: Float = 0f,
    val y: Float = 0f
)

/**
 * Android 11+ (API 30+) Haptic Feedback synthesizer for Eilik-like tactile companion responses.
 */
object AuraHaptics {
    @Suppress("DEPRECATION")
    private fun getVibrator(context: Context): Vibrator? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun play(context: Context, gesture: AuraPhysicalGesture) {
        val vibrator = getVibrator(context) ?: return
        if (!vibrator.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val effect = when (gesture) {
                    AuraPhysicalGesture.HEAD_PAT, AuraPhysicalGesture.BLUSH_HEART -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.45f, 0)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.55f, 75)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.40f, 90)
                        .compose()
                    AuraPhysicalGesture.BACK_TAP -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.75f, 0)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.55f, 70)
                        .compose()
                    AuraPhysicalGesture.SHAKE_DIZZY -> VibrationEffect.createWaveform(
                        longArrayOf(0, 45, 45, 55, 45, 40),
                        intArrayOf(0, 140, 0, 180, 0, 110),
                        -1
                    )
                    AuraPhysicalGesture.ANGRY_FLAME, AuraPhysicalGesture.JEALOUS_GLARE -> VibrationEffect.createWaveform(
                        longArrayOf(0, 65, 40, 85),
                        intArrayOf(0, 220, 0, 255),
                        -1
                    )
                    AuraPhysicalGesture.SPICY_SPARK -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.9f, 0)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.75f, 60)
                        .compose()
                    AuraPhysicalGesture.OBHIMAN_POUT, AuraPhysicalGesture.TEARY_SAD -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.5f, 0)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.35f, 110)
                        .compose()
                    AuraPhysicalGesture.PROXIMITY_WAVE -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.65f, 0)
                        .compose()
                    AuraPhysicalGesture.POKE_TICKLE -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.8f, 0)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.6f, 55)
                        .compose()
                    AuraPhysicalGesture.CHARGING_SURGE -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.85f, 0)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.7f, 110)
                        .compose()
                    AuraPhysicalGesture.FLIP_SLEEP -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.6f, 0)
                        .compose()
                }
                vibrator.vibrate(effect)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val timings = when (gesture) {
                    AuraPhysicalGesture.SHAKE_DIZZY -> longArrayOf(0, 50, 50, 60, 50, 40)
                    AuraPhysicalGesture.ANGRY_FLAME, AuraPhysicalGesture.JEALOUS_GLARE -> longArrayOf(0, 70, 45, 90)
                    AuraPhysicalGesture.HEAD_PAT -> longArrayOf(0, 28, 70, 28)
                    else -> longArrayOf(0, 35)
                }
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            }
        } catch (_: Throwable) {
        }
    }
}

/**
 * Ultra-lightweight hardware sensor engine for AURA OS v16.3:
 * - Accelerometer: Back/Side Double-Tap, Shake (Dizzy), Flip Face-Down (Sleep), Live Gravity Tilt
 * - Proximity: Hand Wave / Peek-a-Boo
 * - Power Broadcast: Charger Plug-In Energy Surge
 */
class AuraPhysicalMotionEngine(
    private val context: Context,
    private val onGesture: (AuraPhysicalGesture) -> Unit,
    private val onTilt: (AuraTiltVector) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val proximitySensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    private var isRunning = false

    private var gravX = 0f
    private var gravY = 0f
    private var gravZ = 9.81f
    private var initializedGravity = false

    private var smoothTiltX = 0f
    private var smoothTiltY = 0f
    private var lastTiltDispatchMs = 0L

    private var shakeCount = 0
    private var lastShakeSpikeMs = 0L

    private var firstTapMs = 0L
    private var lastTapSpikeMs = 0L

    private var faceDownStartMs = 0L
    private var flipTriggered = false

    private var wasNear = false
    private var nearStartMs = 0L

    private val lastGestureAt = mutableMapOf<AuraPhysicalGesture, Long>()

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_POWER_CONNECTED) {
                emitGesture(AuraPhysicalGesture.CHARGING_SURGE, cooldownMs = 2500L)
            }
        }
    }

    fun start() {
        if (isRunning) return
        isRunning = true
        initializedGravity = false
        faceDownStartMs = 0L
        flipTriggered = false
        wasNear = false

        accelerometer?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        proximitySensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        try {
            val filter = IntentFilter(Intent.ACTION_POWER_CONNECTED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(powerReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(powerReceiver, filter)
            }
        } catch (_: Throwable) {
        }
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        try {
            sensorManager?.unregisterListener(this)
        } catch (_: Throwable) {
        }
        try {
            context.unregisterReceiver(powerReceiver)
        } catch (_: Throwable) {
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        if (!isRunning) return
        val now = SystemClock.uptimeMillis()

        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> handleAccelerometer(event.values, now)
            Sensor.TYPE_PROXIMITY -> handleProximity(event.values[0], event.sensor.maximumRange, now)
        }
    }

    private fun handleAccelerometer(values: FloatArray, now: Long) {
        val ax = values[0]
        val ay = values[1]
        val az = values[2]

        if (!initializedGravity) {
            gravX = ax
            gravY = ay
            gravZ = az
            initializedGravity = true
            return
        }

        val alpha = 0.80f
        gravX = alpha * gravX + (1f - alpha) * ax
        gravY = alpha * gravY + (1f - alpha) * ay
        gravZ = alpha * gravZ + (1f - alpha) * az

        val linX = ax - gravX
        val linY = ay - gravY
        val linZ = az - gravZ
        val linearMag = sqrt(linX * linX + linY * linY + linZ * linZ)

        val normTiltX = (-gravX / 7.5f).coerceIn(-1f, 1f)
        val normTiltY = ((gravY - 5.5f) / 6.5f).coerceIn(-1f, 1f)
        smoothTiltX += (normTiltX - smoothTiltX) * 0.22f
        smoothTiltY += (normTiltY - smoothTiltY) * 0.22f
        if (now - lastTiltDispatchMs >= 80L) {
            lastTiltDispatchMs = now
            onTilt(AuraTiltVector(smoothTiltX, smoothTiltY))
        }

        if (gravZ < -8.2f && abs(gravX) < 3.5f && abs(gravY) < 3.5f) {
            if (faceDownStartMs == 0L) {
                faceDownStartMs = now
            } else if (!flipTriggered && (now - faceDownStartMs) >= 1050L) {
                flipTriggered = true
                emitGesture(AuraPhysicalGesture.FLIP_SLEEP, cooldownMs = 3000L)
            }
        } else {
            faceDownStartMs = 0L
            if (gravZ > -4.0f) {
                flipTriggered = false
            }
        }

        if (linearMag > 13.5f) {
            if (now - lastShakeSpikeMs > 700L) {
                shakeCount = 1
            } else if (now - lastShakeSpikeMs > 90L) {
                shakeCount++
            }
            lastShakeSpikeMs = now
            if (shakeCount >= 3) {
                shakeCount = 0
                firstTapMs = 0L
                emitGesture(AuraPhysicalGesture.SHAKE_DIZZY, cooldownMs = 2800L)
                return
            }
        }

        val tapAxisSpike = maxOf(abs(linZ), abs(linX) * 0.92f)
        if (tapAxisSpike in 3.2f..12.8f && (now - lastTapSpikeMs) > 130L) {
            lastTapSpikeMs = now
            if (firstTapMs != 0L && (now - firstTapMs) in 140L..540L) {
                firstTapMs = 0L
                emitGesture(AuraPhysicalGesture.BACK_TAP, cooldownMs = 1800L)
            } else {
                firstTapMs = now
            }
        } else if (firstTapMs != 0L && (now - firstTapMs) > 600L) {
            firstTapMs = 0L
        }
    }

    private fun handleProximity(distance: Float, maxRange: Float, now: Long) {
        val threshold = minOf(maxRange, 4.0f)
        val isNear = distance < threshold
        if (isNear && !wasNear) {
            wasNear = true
            nearStartMs = now
        } else if (!isNear && wasNear) {
            wasNear = false
            val heldMs = now - nearStartMs
            if (heldMs in 100L..2500L && gravZ > -5.0f) {
                emitGesture(AuraPhysicalGesture.PROXIMITY_WAVE, cooldownMs = 2200L)
            }
        }
    }

    private fun emitGesture(gesture: AuraPhysicalGesture, cooldownMs: Long) {
        val now = SystemClock.uptimeMillis()
        val prev = lastGestureAt[gesture] ?: 0L
        if (now - prev < cooldownMs) return
        lastGestureAt[gesture] = now
        onGesture(gesture)
    }
}
