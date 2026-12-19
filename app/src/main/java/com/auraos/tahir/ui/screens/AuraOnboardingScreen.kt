package com.auraos.tahir.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.auraos.tahir.system.PermissionManager
import com.auraos.tahir.ui.theme.AuraColors

private const val ONBOARD_PREFS = "aura_first_open_onboarding_v176"
private const val KEY_ONBOARD_DONE = "onboarding_completed"
private const val KEY_PENDING_FIRST_CAL = "pending_first_mic_calibration"

object AuraOnboardingPrefs {
    fun isCompleted(context: Context): Boolean {
        return context.getSharedPreferences(ONBOARD_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ONBOARD_DONE, false)
    }

    fun markCompleted(context: Context) {
        context.getSharedPreferences(ONBOARD_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ONBOARD_DONE, true)
            .apply()
    }

    fun isPendingFirstCalibration(context: Context): Boolean {
        return context.getSharedPreferences(ONBOARD_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_PENDING_FIRST_CAL, false)
    }

    fun setPendingFirstCalibration(context: Context, pending: Boolean) {
        context.getSharedPreferences(ONBOARD_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PENDING_FIRST_CAL, pending)
            .apply()
    }
}

private data class LanguageOption(
    val code: String,
    val nativeLabel: String,
    val englishName: String
)

private val ALL_LANGUAGES = listOf(
    LanguageOption("Bengali", "বাংলা", "Bengali"),
    LanguageOption("Hindi", "हिन्दी", "Hindi"),
    LanguageOption("English", "English", "English"),
    LanguageOption("Tamil", "தமிழ்", "Tamil"),
    LanguageOption("Telugu", "తెలుగు", "Telugu"),
    LanguageOption("Marathi", "मराठी", "Marathi"),
    LanguageOption("Gujarati", "ગુજરાતી", "Gujarati"),
    LanguageOption("Urdu", "اردو", "Urdu"),
    LanguageOption("Punjabi", "ਪੰਜਾਬੀ", "Punjabi"),
    LanguageOption("Kannada", "ಕನ್ನಡ", "Kannada"),
    LanguageOption("Malayalam", "മലയാളം", "Malayalam"),
    LanguageOption("Odia", "ଓଡ଼ିଆ", "Odia"),
    LanguageOption("Arabic", "العربية", "Arabic"),
    LanguageOption("Spanish", "Español", "Spanish"),
    LanguageOption("French", "Français", "French"),
    LanguageOption("Japanese", "日本語", "Japanese")
)

/**
 * AURA OS v17.6.0 — Pastel Clay First-Open Onboarding Flow
 * Runs right after Google Login + Payment Unlock:
 * Step 1: Language (Bengali & Hindi FIRST)
 * Step 2: Your Name
 * Step 3: Accessibility, Microphone & Notification Permissions -> Triggers Living Awakening Calibration!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuraOnboardingScreen(
    initialName: String,
    initialLanguage: String,
    resumeTick: Int,
    onRequestPermissions: (Array<String>) -> Unit,
    onCompleted: (selectedLanguage: String, userName: String) -> Unit
) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(1) } // 1 = Language, 2 = Name, 3 = Permissions
    var selectedLang by rememberSaveable {
        mutableStateOf(initialLanguage.ifBlank { "Bengali" })
    }
    var userName by rememberSaveable { mutableStateOf(initialName) }

    // Re-evaluate permissions on resumeTick
    val micGranted = remember(resumeTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val notifGranted = remember(resumeTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }
    val accGranted = remember(resumeTick) {
        PermissionManager.isAccessibilityEnabled(context)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFF3EEFF), Color(0xFFFAF9FF), Color(0xFFEFF6FF))
                )
            )
            .statusBarsPadding()
            .padding(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center
        ) {
            // Step Indicator Pill
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AuraColors.ClayLavender,
                border = BorderStroke(1.dp, Color.White)
            ) {
                Text(
                    text = "AURA OS SETUP · STEP $step OF 3",
                    color = AuraColors.LavenderDeep,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            Surface(
                shape = RoundedCornerShape(30.dp),
                color = Color.White,
                border = BorderStroke(2.dp, Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 18.dp,
                        shape = RoundedCornerShape(30.dp),
                        ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.2f)
                    )
            ) {
                Column(modifier = Modifier.padding(22.dp)) {
                    when (step) {
                        1 -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(AuraColors.ClayLavender),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Language, contentDescription = null, tint = AuraColors.LavenderDeep)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Choose Your Language",
                                        color = AuraColors.InkPrimary,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = "AURA will speak and calibrate in this language",
                                        color = AuraColors.InkSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Spacer(Modifier.height(18.dp))

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ALL_LANGUAGES.forEach { lang ->
                                    val isSel = selectedLang.equals(lang.code, ignoreCase = true)
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = if (isSel) AuraColors.LavenderDeep else Color(0xFFF6F5FA),
                                        border = BorderStroke(
                                            1.5.dp,
                                            if (isSel) AuraColors.LavenderDeep else Color(0xFFE5E7EB)
                                        ),
                                        modifier = Modifier.clickable { selectedLang = lang.code }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = lang.nativeLabel,
                                                color = if (isSel) Color.White else AuraColors.InkPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = lang.englishName,
                                                color = if (isSel) Color.White.copy(alpha = 0.85f) else AuraColors.InkSecondary,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(22.dp))
                            Button(
                                onClick = { step = 2 },
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                            ) {
                                Text("Continue", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        2 -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(AuraColors.ClaySky),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Person, contentDescription = null, tint = Color(0xFF0284C7))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "What Should I Call You?",
                                        color = AuraColors.InkPrimary,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = "ULTRON, MAYA, LYRA & NOVA will remember your name",
                                        color = AuraColors.InkSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Spacer(Modifier.height(18.dp))
                            OutlinedTextField(
                                value = userName,
                                onValueChange = { userName = it },
                                label = { Text("Your Name") },
                                placeholder = { Text("Enter your name") },
                                singleLine = true,
                                shape = RoundedCornerShape(18.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = AuraColors.LavenderDeep,
                                    unfocusedBorderColor = Color(0xFFD1D5DB)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(Modifier.height(22.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { step = 1 },
                                    shape = RoundedCornerShape(18.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF1F5F9)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                ) {
                                    Text("Back", color = AuraColors.InkPrimary, fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = { step = 3 },
                                    shape = RoundedCornerShape(18.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                                    modifier = Modifier
                                        .weight(2f)
                                        .height(50.dp)
                                ) {
                                    Text("Continue", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        else -> {
                            Text(
                                text = "Grant Core Permissions",
                                color = AuraColors.InkPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Enable Accessibility & Microphone. AURA OS will open with ULTRON selected — tap the Mic button to begin live voice calibration.",
                                color = AuraColors.InkSecondary,
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(16.dp))

                            PermissionStepCard(
                                title = "Microphone Access",
                                subtitle = "Required for live voice conversation & wake listening",
                                granted = micGranted,
                                icon = Icons.Rounded.Mic,
                                onClick = {
                                    val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        perms.add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    onRequestPermissions(perms.toTypedArray())
                                }
                            )
                            Spacer(Modifier.height(10.dp))

                            PermissionStepCard(
                                title = "Accessibility Control",
                                subtitle = "Gives ULTRON & Swarm deep A-to-Z touch & app control",
                                granted = accGranted,
                                icon = Icons.Rounded.AccessibilityNew,
                                onClick = {
                                    runCatching {
                                        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        context.startActivity(intent)
                                    }
                                }
                            )
                            Spacer(Modifier.height(10.dp))

                            PermissionStepCard(
                                title = "Push Notifications",
                                subtitle = "Receive instant AURA OS update alerts & notices",
                                granted = notifGranted,
                                icon = Icons.Rounded.NotificationsActive,
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        onRequestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                                    }
                                }
                            )

                            Spacer(Modifier.height(22.dp))
                            Button(
                                onClick = {
                                    AuraOnboardingPrefs.markCompleted(context)
                                    onCompleted(selectedLang, userName.trim().ifBlank { "Friend" })
                                },
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                            ) {
                                Text(
                                    text = "Awaken & Self-Calibrate AURA",
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStepCard(
    title: String,
    subtitle: String,
    granted: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (granted) Color(0xFFECFDF5) else Color(0xFFF8FAFC),
        border = BorderStroke(
            1.5.dp,
            if (granted) Color(0xFF10B981).copy(alpha = 0.5f) else Color(0xFFE2E8F0)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (granted) Color(0xFFD1FAE5) else AuraColors.ClayLavender),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (granted) Icons.Rounded.CheckCircle else icon,
                    contentDescription = null,
                    tint = if (granted) Color(0xFF059669) else AuraColors.LavenderDeep,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = AuraColors.InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = AuraColors.InkSecondary, fontSize = 11.sp)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (granted) Color(0xFF059669) else AuraColors.LavenderDeep
            ) {
                Text(
                    text = if (granted) "Ready" else "Enable",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}
