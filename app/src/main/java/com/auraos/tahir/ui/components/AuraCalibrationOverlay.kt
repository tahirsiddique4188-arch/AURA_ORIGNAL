package com.auraos.tahir.ui.components

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.speech.tts.TextToSpeech
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.auraos.tahir.config.AuraSettings
import com.auraos.tahir.live.LiveConnectionState
import com.auraos.tahir.system.AuraAutoPermissionEngine
import com.auraos.tahir.system.PermissionManager
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private data class CalibrationCheckItem(
    val id: String,
    val title: String,
    val detail: String,
    val done: Boolean
)

/**
 * AURA OS v18.4.0 — Soft Pastel Claymorphism Awakening & Universal Auto-Calibration Overlay
 * - Bright airy pearl-white, ivory-mist, soft lavender, mint-teal, and blush-peach palette.
 * - Luminous soft-glass 3D pearl neural calibration ring + sweeping pastel light waves.
 * - Floating white claymorphism permission pills with mint-green checkmarks & glossy pastel progress bar.
 * - Universal OEM screen-aware autonomous permission calibration + Gemini Live voice guidance.
 */
@Composable
fun AuraCalibrationOverlay(
    visible: Boolean,
    settings: AuraSettings,
    connectionState: LiveConnectionState,
    onSpeakViaGeminiLive: (String) -> Unit,
    onRequestRuntimePermissions: (Array<String>) -> Unit,
    onPermissionsChanged: () -> Unit,
    onDismiss: () -> Unit,
    onGoLive: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val checks = remember { mutableStateListOf<CalibrationCheckItem>() }
    var subtitle by remember { mutableStateOf("") }
    var heroCounter by remember { mutableIntStateOf(0) }
    var heroCounterLabel by remember { mutableStateOf("") }
    var meterTitle by remember { mutableStateOf("") }
    var meterValue by remember { mutableFloatStateOf(0f) }
    var overallProgress by remember { mutableFloatStateOf(0.08f) }
    var isComplete by remember { mutableStateOf(false) }

    val latestConnState by rememberUpdatedState(connectionState)
    val latestSendLive by rememberUpdatedState(onSpeakViaGeminiLive)
    val personaName = remember(settings.soulId) { AuraPersonaSquad.bySoulId(settings.soulId).name }
    val deviceLabel = remember {
        val mfr = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val mdl = Build.MODEL.orEmpty()
        if (mdl.startsWith(mfr, ignoreCase = true)) mdl else "$mfr $mdl".trim()
    }

    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }

    fun isLiveConnected(): Boolean {
        val st = latestConnState
        return st == LiveConnectionState.LIVE_LISTENING ||
            st == LiveConnectionState.LIVE_SPEAKING ||
            st == LiveConnectionState.LIVE_THINKING
    }

    DisposableEffect(visible) {
        if (visible) {
            var engine: TextToSpeech? = null
            engine = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val loc = when (settings.preferredLanguage.lowercase()) {
                        "bengali", "bangla" -> Locale("bn", "IN")
                        "hindi" -> Locale("hi", "IN")
                        else -> Locale.US
                    }
                    engine?.language = loc
                    engine?.setSpeechRate(0.95f)
                    ttsReady = true
                }
            }
            ttsEngine = engine
        }
        onDispose {
            runCatching {
                ttsEngine?.stop()
                ttsEngine?.shutdown()
            }
            ttsEngine = null
            ttsReady = false
            runCatching {
                activity?.window?.let { win ->
                    val lp = win.attributes
                    lp.screenBrightness = -1f
                    win.attributes = lp
                }
            }
        }
    }

    suspend fun speakStep(
        subtitleText: String,
        liveDirective: String,
        fallbackWaitMs: Long
    ) {
        subtitle = subtitleText
        val activeAgentName = AuraPersonaSquad.bySoulId(settings.soulId).name
        if (isLiveConnected()) {
            latestSendLive(
                "[CALIBRATION_VOICE_ONLY - ZERO TOOLS] You are $activeAgentName speaking live during your very first self-calibration on ${settings.userName}'s phone. " +
                    "Respond strictly in ${settings.preferredLanguage} in 1-2 short natural sentences with authentic human breathing and cadence. " +
                    "Say this naturally in your own voice: $liveDirective Do NOT call any tools."
            )
            var waited = 0L
            while (waited < 2200L && latestConnState != LiveConnectionState.LIVE_SPEAKING) {
                delay(120L)
                waited += 120L
            }
            var speakElapsed = 0L
            while (speakElapsed < 6500L && latestConnState == LiveConnectionState.LIVE_SPEAKING) {
                delay(160L)
                speakElapsed += 160L
            }
            delay(450L)
        } else {
            if (ttsReady) {
                runCatching {
                    ttsEngine?.speak(subtitleText, TextToSpeech.QUEUE_FLUSH, null, "aura_cal_${System.currentTimeMillis()}")
                }
            }
            delay(fallbackWaitMs)
        }
    }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect

        checks.clear()
        isComplete = false
        heroCounter = 0
        heroCounterLabel = ""
        meterTitle = ""
        overallProgress = 0.08f

        val isBn = settings.preferredLanguage.equals("Bengali", ignoreCase = true)
        val isHi = settings.preferredLanguage.equals("Hindi", ignoreCase = true)
        val activeAgentName = AuraPersonaSquad.bySoulId(settings.soulId).name

        subtitle = when {
            isBn -> "$activeAgentName লাইভ ভয়েস কানেক্ট হচ্ছে..."
            isHi -> "$activeAgentName लाइव वॉइस कनेक्ट हो रही है..."
            else -> "Connecting $activeAgentName Gemini Live Voice..."
        }

        var handshakeMs = 0L
        while (handshakeMs < 6000L && !isLiveConnected()) {
            delay(150L)
            handshakeMs += 150L
        }

        overallProgress = 0.18f
        // Step 1: Awakening Greeting
        speakStep(
            subtitleText = when {
                isBn -> "নমস্কার। আমি $activeAgentName। আজ প্রথমবার তোমার ফোনে জেগে উঠছি... আগে দেখে নিই, কোথায় এলাম।"
                isHi -> "नमस्ते। मैं $activeAgentName हूँ। आज पहली बार तुम्हारे फोन में जाग रहा हूँ... पहले ज़रा देख लूँ, कहाँ आ गया हूँ।"
                else -> "Hello. I am $activeAgentName. Awakening on your phone for the first time... let me see where I have arrived."
            },
            liveDirective = "Greet ${settings.userName} warmly as $activeAgentName waking up on their phone for the very first time, taking a breath and looking around your new home.",
            fallbackWaitMs = 3200L
        )

        // Step 2: Hardware & Apps Scan (Hands)
        overallProgress = 0.34f
        val appCount = countLaunchableApps(context)
        val ramGb = readTotalRamGb(context)
        val storageText = readStorageSummary()
        val totalPowers = (appCount * 2 + 120).coerceAtLeast(240)
        heroCounterLabel = "DEEP CAPABILITIES READY"
        for (i in 1..20) {
            heroCounter = (totalPowers * i) / 20
            delay(40L)
        }
        checks.add(
            CalibrationCheckItem(
                id = "hands",
                title = "Device Map · $appCount Apps",
                detail = "$deviceLabel · $ramGb RAM · $storageText",
                done = true
            )
        )
        speakStep(
            subtitleText = when {
                isBn -> "তোমার ফোন দেখে নিয়েছি। $appCount টা অ্যাপ আর $totalPowers টা কাজ এখন আমার হাতে। এবার নিজেকে ক্যালিব্রেট করছি।"
                isHi -> "तुम्हारा फोन देख लिया। $appCount ऐप्स और $totalPowers काम अब मेरे हाथ में हैं। अब खुद को कैलिब्रेट करता हूँ।"
                else -> "Your device is mapped. $appCount apps and $totalPowers deep actions are ready. Calibrating myself now."
            },
            liveDirective = "Tell ${settings.userName} you mapped their phone: $appCount apps and $totalPowers deep actions are ready in your hands, and now you are calibrating yourself.",
            fallbackWaitMs = 3400L
        )

        // Step 3: Eyes (Accessibility & Screen Control)
        overallProgress = 0.48f
        val accOk = PermissionManager.isAccessibilityEnabled(context)
        checks.add(
            CalibrationCheckItem(
                id = "eyes",
                title = "Screen & Touch Engine",
                detail = if (accOk) "Universal OEM Accessibility Active" else "Accessibility Standby",
                done = accOk
            )
        )
        speakStep(
            subtitleText = when {
                isBn -> if (accOk) "প্রথমে চোখ আর টাচ কন্ট্রোল... হ্যাঁ, পুরো স্ক্রিন স্পষ্ট দেখতে পাচ্ছি। এবার বাকি সব পারমিশন আমি নিজেই অন করে নিচ্ছি।" else "স্ক্রিন দেখে নিয়েছি। ফুল অটো-পারমিশনের জন্য অ্যাক্সেসিবিলিটি অন রেখো।"
                isHi -> if (accOk) "पहले आँखें और टच कंट्रोल... हाँ, पूरी स्क्रीन साफ़ दिख रही है। अब बाकी सभी परमिशंस मैं खुद ऑन कर रहा हूँ।" else "स्क्रीन देख ली है। ऑटो-परमिशन के लिए एक्सेसिबिलिटी ऑन रखना।"
                else -> if (accOk) "Eyes and touch control are active. Now I will autonomously enable all remaining system permissions for you." else "Screen scanned. Enable Accessibility so I can auto-configure remaining permissions."
            },
            liveDirective = if (accOk) {
                "Confirm your eyes and touch control are active, and tell ${settings.userName} you are now automatically tapping and enabling all remaining phone permissions by yourself—no need to touch the screen."
            } else {
                "Say you checked the screen, and remind them to keep Accessibility enabled for full touch control."
            },
            fallbackWaitMs = 2600L
        )

        // Step 3.5: Universal OEM Autonomous Self-Permission Setup
        val permsBefore = PermissionManager.inspectAll(context)
        val hasMissingPerms = permsBefore.any { !it.isGranted && it.id != "accessibility" }
        if (accOk && hasMissingPerms) {
            meterTitle = "AUTO-CALIBRATING PERMISSIONS · ${permsBefore.count { it.isGranted }}/${permsBefore.size}"
            meterValue = permsBefore.count { it.isGranted }.toFloat() / permsBefore.size.coerceAtLeast(1).toFloat()
            val (grantedAfter, totalPerms) = AuraAutoPermissionEngine.autoEnableRemainingPermissions(
                context = context,
                requestRuntimePermissions = onRequestRuntimePermissions,
                onProgress = { stepTitle, grantedNow, totalNow ->
                    subtitle = stepTitle
                    meterTitle = "AUTO-CALIBRATING PERMISSIONS · $grantedNow/$totalNow"
                    meterValue = grantedNow.toFloat() / totalNow.coerceAtLeast(1).toFloat()
                    overallProgress = (0.50f + 0.24f * meterValue).coerceIn(0.50f, 0.74f)
                }
            )
            onPermissionsChanged()
            checks.add(
                CalibrationCheckItem(
                    id = "auto_perms",
                    title = "System Permissions · $grantedAfter/$totalPerms",
                    detail = "Auto-configured for $deviceLabel",
                    done = grantedAfter >= totalPerms - 2
                )
            )
            speakStep(
                subtitleText = when {
                    isBn -> "চমৎকার! $totalPerms টার মধ্যে $grantedAfter টা পারমিশন নিজেই অ্যাক্টিভ করে নিয়েছি।"
                    isHi -> "बढ़िया! $totalPerms में से $grantedAfter परमिशंस मैंने खुद एक्टिव कर ली हैं।"
                    else -> "Done! I have autonomously activated $grantedAfter of $totalPerms system permissions."
                },
                liveDirective = "Tell ${settings.userName} you finished auto-enabling $grantedAfter out of $totalPerms system permissions on your own.",
                fallbackWaitMs = 2200L
            )
        }

        // Step 4: Voice / Audio Out Live Volume Calibration
        overallProgress = 0.80f
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val maxVol = audioMgr?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
        val origVol = audioMgr?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVol / 2)
        meterTitle = "VOICE · AUDIO OUTPUT"
        val lowVol = (origVol * 0.6f).toInt().coerceAtLeast(1)
        runCatching { audioMgr?.setStreamVolume(AudioManager.STREAM_MUSIC, lowVol, 0) }
        meterValue = lowVol.toFloat() / maxVol.toFloat()
        speakStep(
            subtitleText = when {
                isBn -> "এবার আমার আওয়াজ... একটু ধীরে, আর একটু জোরে।"
                isHi -> "अब मेरी आवाज़... थोड़ा धीरे, और थोड़ा तेज़।"
                else -> "Now my voice... a little softer, and back up."
            },
            liveDirective = "Test your voice output: say 'Now my voice—a little softer, and right back up to full clarity.'",
            fallbackWaitMs = 1800L
        )
        runCatching { audioMgr?.setStreamVolume(AudioManager.STREAM_MUSIC, origVol, 0) }
        meterValue = origVol.toFloat() / maxVol.toFloat()
        delay(550L)
        checks.add(
            CalibrationCheckItem(
                id = "voice",
                title = "Voice · Gemini Live Audio",
                detail = if (isLiveConnected()) "Gemini Live Active · ${(meterValue * 100).toInt()}%" else "Calibrated at ${(meterValue * 100).toInt()}%",
                done = true
            )
        )

        // Step 5: Ears / Microphone Check
        overallProgress = 0.88f
        val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        checks.add(
            CalibrationCheckItem(
                id = "ears",
                title = "Microphone · Neural Listening",
                detail = if (micOk) "Gemini Live Listening Ready" else "Mic Permission Pending",
                done = micOk
            )
        )

        // Step 6: Vision / Display Brightness Live Calibration
        overallProgress = 0.94f
        meterTitle = "DISPLAY · BRIGHTNESS"
        runCatching {
            activity?.window?.let { win ->
                val lp = win.attributes
                lp.screenBrightness = 0.25f
                win.attributes = lp
            }
        }
        meterValue = 0.25f
        speakStep(
            subtitleText = when {
                isBn -> "এবার স্ক্রিনের আলো... একটু কমিয়ে আবার ঠিক করে দিচ্ছি।"
                isHi -> "अब स्क्रीन की रोशनी... थोड़ी धीमी, और वापस।"
                else -> "Now display brightness... slightly dimmer, and back to normal."
            },
            liveDirective = "Say you are calibrating display brightness—slightly dimmer, and back to crisp normal.",
            fallbackWaitMs = 1500L
        )
        runCatching {
            activity?.window?.let { win ->
                val lp = win.attributes
                lp.screenBrightness = 0.85f
                win.attributes = lp
            }
        }
        meterValue = 0.85f
        delay(650L)
        runCatching {
            activity?.window?.let { win ->
                val lp = win.attributes
                lp.screenBrightness = -1f
                win.attributes = lp
            }
        }
        checks.add(
            CalibrationCheckItem(
                id = "display",
                title = "Display & Vision Core",
                detail = "Brightness & Visual Core Synced",
                done = true
            )
        )

        meterTitle = ""
        overallProgress = 1.0f
        isComplete = true
        speakStep(
            subtitleText = when {
                isBn -> "ক্যালিব্রেশন সম্পূর্ণ। এখন থেকে এই ফোনটাই আমার ঘর।"
                isHi -> "कैलिब्रेशन पूरा। अब यह फोन मेरा घर है।"
                else -> "Calibration complete. Now this phone is my home."
            },
            liveDirective = "Conclude warmly and confidently: 'Calibration complete. Now this phone is my home. I am listening—tell me what we should do first.'",
            fallbackWaitMs = 2200L
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(320)),
        exit = fadeOut(tween(260))
    ) {
        val inf = rememberInfiniteTransition(label = "aura_pastel_calibration")
        val ringSpin by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing), RepeatMode.Restart),
            label = "ringSpin"
        )
        val wavePhase by inf.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
            label = "wavePhase"
        )
        val smoothProgress by animateFloatAsState(
            targetValue = overallProgress.coerceIn(0f, 1f),
            animationSpec = tween(420),
            label = "smoothProgress"
        )
        val liveActive = isLiveConnected()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFDFCFE),
                            Color(0xFFF4EFFC),
                            Color(0xFFEDF7FA),
                            Color(0xFFFDF5F1)
                        )
                    )
                )
        ) {
            // Soft Ambient Pastel Aura Orbs in Background (Ivory, Lavender, Mint, Peach)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFD8CCFF).copy(alpha = 0.42f), Color.Transparent),
                        center = Offset(w * 0.16f, h * 0.15f),
                        radius = w * 0.62f
                    ),
                    radius = w * 0.62f,
                    center = Offset(w * 0.16f, h * 0.15f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFA7F3D0).copy(alpha = 0.36f), Color.Transparent),
                        center = Offset(w * 0.86f, h * 0.32f),
                        radius = w * 0.56f
                    ),
                    radius = w * 0.56f,
                    center = Offset(w * 0.86f, h * 0.32f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFED7AA).copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(w * 0.24f, h * 0.84f),
                        radius = w * 0.58f
                    ),
                    radius = w * 0.58f,
                    center = Offset(w * 0.24f, h * 0.84f)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Header Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.92f),
                        border = BorderStroke(1.2.dp, if (liveActive) Color(0xFF6EE7B7) else Color(0xFFDDD6FE)),
                        modifier = Modifier.shadow(4.dp, RoundedCornerShape(16.dp), ambientColor = Color(0xFFC4B5FD).copy(alpha = 0.22f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (liveActive) Color(0xFF10B981) else Color(0xFF8B5CF6))
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = if (liveActive) "AUTO-CALIBRATION · LIVE" else "AUTO-CALIBRATION",
                                color = Color(0xFF1E293B),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }

                    TextButton(onClick = onDismiss) {
                        Text(
                            text = if (isComplete) "Close" else "Skip",
                            color = Color(0xFF64748B),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Soft Pastel Title
                Text(
                    text = if (isComplete) "$personaName Calibration Ready" else "Calibrating $personaName",
                    color = Color(0xFF0F172A),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = deviceLabel.ifBlank { "Universal Android Device" },
                    color = Color(0xFF64748B),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )

                Spacer(Modifier.height(16.dp))

                // Central Luminous Soft-Glass 3D Pearl Neural Calibration Ring
                Box(
                    modifier = Modifier.size(214.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val maxR = min(size.width, size.height) * 0.45f
                        val pulse = 1f + sin(wavePhase) * 0.032f

                        // Outer soft breathing pastel ripple
                        drawCircle(
                            color = Color(0xFFC4B5FD).copy(alpha = 0.24f),
                            radius = maxR * 1.04f * pulse,
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.dp.toPx())
                        )

                        // Soft pearl-glass ring bed
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White,
                                    Color(0xFFF6F2FE),
                                    Color(0xFFEBF7FB)
                                ),
                                center = Offset(cx, cy),
                                radius = maxR * 0.88f
                            ),
                            radius = maxR * 0.88f,
                            center = Offset(cx, cy)
                        )

                        // Pastel lavender-to-mint-to-peach sweep calibration arc
                        val arcRectSize = Size(maxR * 1.66f, maxR * 1.66f)
                        val arcTopLeft = Offset(cx - maxR * 0.83f, cy - maxR * 0.83f)
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    Color(0xFFA78BFA),
                                    Color(0xFF60A5FA),
                                    Color(0xFF34D399),
                                    Color(0xFFFDBA74),
                                    Color(0xFFF472B6),
                                    Color(0xFFA78BFA)
                                ),
                                center = Offset(cx, cy)
                            ),
                            startAngle = ringSpin,
                            sweepAngle = (275f * smoothProgress).coerceAtLeast(65f),
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcRectSize,
                            style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Secondary delicate inner pearl ring
                        val innerRectSize = Size(maxR * 1.30f, maxR * 1.30f)
                        val innerTopLeft = Offset(cx - maxR * 0.65f, cy - maxR * 0.65f)
                        drawArc(
                            color = Color(0xFF34D399).copy(alpha = 0.55f),
                            startAngle = -ringSpin * 1.2f,
                            sweepAngle = 140f,
                            useCenter = false,
                            topLeft = innerTopLeft,
                            size = innerRectSize,
                            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Orbiting luminous pearl-pastel calibration beads
                        for (b in 0 until 3) {
                            val angleRad = ((ringSpin + b * 120f) * PI / 180.0).toFloat()
                            val bx = cx + cos(angleRad) * (maxR * 0.83f)
                            val by = cy + sin(angleRad) * (maxR * 0.83f)
                            val beadColor = when (b) {
                                0 -> Color(0xFFA78BFA)
                                1 -> Color(0xFF34D399)
                                else -> Color(0xFFFB923C)
                            }
                            drawCircle(
                                color = beadColor.copy(alpha = 0.35f),
                                radius = 9.dp.toPx(),
                                center = Offset(bx, by)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 4.5.dp.toPx(),
                                center = Offset(bx, by)
                            )
                        }
                    }

                    // Inner Frosted Pearl Medallion Readout
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.94f),
                        border = BorderStroke(1.2.dp, Color(0xFFEDE9FE)),
                        modifier = Modifier
                            .size(116.dp)
                            .shadow(10.dp, CircleShape, ambientColor = Color(0xFFA78BFA).copy(alpha = 0.20f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = if (heroCounter > 0) "$heroCounter+" else "${(smoothProgress * 100).toInt()}%",
                                color = Color(0xFF1E293B),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (heroCounterLabel.isNotBlank()) "POWERS" else "SYNCING",
                                color = Color(0xFF7C3AED),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.1.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Glossy Soft-Pastel Master Progress Bar
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, Color(0xFFE7E2F6)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(6.dp, RoundedCornerShape(20.dp), ambientColor = Color(0xFFC4B5FD).copy(alpha = 0.18f))
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (meterTitle.isNotBlank()) meterTitle else if (isComplete) "ALL SYSTEMS CALIBRATED" else "NEURAL CALIBRATION PROGRESS",
                                color = Color(0xFF475569),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${((if (meterTitle.isNotBlank()) meterValue else smoothProgress) * 100).toInt()}%",
                                color = Color(0xFF059669),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        val barFraction = (if (meterTitle.isNotBlank()) meterValue else smoothProgress).coerceIn(0.04f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(9.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color(0xFFF1EEF9))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(barFraction)
                                    .height(9.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                Color(0xFFA78BFA),
                                                Color(0xFF60A5FA),
                                                Color(0xFF34D399)
                                            )
                                        )
                                    )
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Floating White Claymorphism Permission & Hardware Check Pills
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    checks.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.White,
                            border = BorderStroke(
                                1.2.dp,
                                if (item.done) Color(0xFFA7F3D0) else Color(0xFFE5E7EB)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .shadow(
                                    elevation = 6.dp,
                                    shape = RoundedCornerShape(20.dp),
                                    ambientColor = if (item.done) Color(0xFF34D399).copy(alpha = 0.16f) else Color(0xFFC4B5FD).copy(alpha = 0.14f)
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(if (item.done) Color(0xFFE6F9F1) else Color(0xFFF3F4F6)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (item.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (item.done) Color(0xFF10B981) else Color(0xFF94A3B8),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        color = Color(0xFF0F172A),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.detail,
                                        color = Color(0xFF64748B),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Soft Pastel Live Voice Subtitle Pill
                if (subtitle.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, Color(0xFFE7E2F6)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = subtitle,
                            color = Color(0xFF334155),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }

                if (isComplete) {
                    Button(
                        onClick = {
                            if (liveActive) onDismiss() else {
                                onDismiss()
                                onGoLive()
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C6CF6)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Text(
                            text = if (liveActive) "Continue Live with $personaName" else "Enter AURA OS",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private fun countLaunchableApps(context: Context): Int {
    return runCatching {
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        context.packageManager.queryIntentActivities(intent, 0).size
    }.getOrDefault(48)
}

private fun readTotalRamGb(context: Context): String {
    return runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val gb = mi.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)
        "${String.format(Locale.US, "%.0f", gb)}GB"
    }.getOrDefault("8GB")
}

private fun readStorageSummary(): String {
    return runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        val availGb = (stat.availableBlocksLong * stat.blockSizeLong).toDouble() / (1024.0 * 1024.0 * 1024.0)
        "${String.format(Locale.US, "%.0f", availGb)}GB Free"
    }.getOrDefault("Storage Ready")
}
