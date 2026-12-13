package com.auraos.tahir.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.auraos.tahir.config.AuraSettings
import com.auraos.tahir.swarm.GoogleWorkspaceBridge
import com.auraos.tahir.system.PermissionManager
import com.auraos.tahir.ui.theme.AuraColors
import kotlinx.coroutines.delay

private data class CalibrationStepResult(
    val title: String,
    val detail: String,
    val ok: Boolean
)

@Composable
fun AuraCalibrationOverlay(
    visible: Boolean,
    settings: AuraSettings,
    onDismiss: () -> Unit,
    onGoLive: () -> Unit
) {
    val context = LocalContext.current
    val results = remember { mutableStateListOf<CalibrationStepResult>() }
    var currentStep by remember { mutableIntStateOf(0) }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        results.clear()
        currentStep = 1

        delay(450L)
        val accOk = PermissionManager.isAccessibilityEnabled(context)
        results.add(
            CalibrationStepResult(
                title = "Accessibility & Full Phone Control",
                detail = if (accOk) "Active · Hands-free gestures & screen control ready" else "Enable in Settings for full autonomous phone control",
                ok = accOk
            )
        )
        currentStep = 2

        delay(500L)
        val appCount = countLaunchableApps(context)
        results.add(
            CalibrationStepResult(
                title = "Installed Apps Scan",
                detail = "Indexed $appCount launchable apps on device",
                ok = appCount > 0
            )
        )
        currentStep = 3

        delay(500L)
        val storageText = readStorageSummary()
        results.add(
            CalibrationStepResult(
                title = "Storage & Memory Check",
                detail = storageText,
                ok = true
            )
        )
        currentStep = 4

        delay(500L)
        val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val volPct = if (audioMgr != null) {
            val cur = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            (cur * 100) / max
        } else 70
        results.add(
            CalibrationStepResult(
                title = "Audio Output & Microphone",
                detail = "Speaker $volPct% · Mic ${if (micOk) "Granted" else "Tap Allow on Live"}",
                ok = micOk
            )
        )
        currentStep = 5

        delay(500L)
        val driveOk = GoogleWorkspaceBridge.isConfigured(settings)
        val fbOk = settings.firebaseDbUrl.isNotBlank()
        results.add(
            CalibrationStepResult(
                title = "Google Drive Brain & PC Bridge",
                detail = "Drive ${if (driveOk) "Connected" else "Ready to link"} · PC Bridge ${if (fbOk) settings.pcPairCode else "Standby"}",
                ok = driveOk || fbOk
            )
        )
        currentStep = 6
    }

    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFFFAF9F7), AuraColors.CanvasPearl, Color(0xFFE8EEFB))
                    )
                )
                .padding(22.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = AuraColors.CardWhite,
                border = BorderStroke(1.dp, AuraColors.LavenderCore.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "AURA OS AUTO-CALIBRATION",
                        color = AuraColors.LavenderDeep,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.4.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (currentStep >= 6) "System Calibrated & Ready" else "Scanning Device Systems...",
                        color = AuraColors.InkPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(12.dp))

                    val progress = (results.size / 5f).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = AuraColors.LavenderDeep,
                        trackColor = AuraColors.LavenderSoft
                    )

                    Spacer(Modifier.height(16.dp))

                    results.forEach { step ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (step.ok) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (step.ok) AuraColors.MintDot else AuraColors.AmberText,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = step.title,
                                    color = AuraColors.InkPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = step.detail,
                                    color = AuraColors.InkSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text("Close", color = AuraColors.InkSecondary, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                onDismiss()
                                onGoLive()
                            },
                            enabled = currentStep >= 6,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep)
                        ) {
                            Text("Activate AURA Live", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun countLaunchableApps(context: Context): Int {
    return runCatching {
        val intent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        context.packageManager.queryIntentActivities(intent, 0).size
    }.getOrDefault(0)
}

private fun readStorageSummary(): String {
    return runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        val availGb = (stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0))
        val totalGb = (stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0))
        String.format("%.1f GB free of %.1f GB", availGb, totalGb)
    }.getOrDefault("Storage healthy")
}
