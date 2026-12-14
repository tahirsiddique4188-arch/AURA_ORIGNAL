package com.auraos.tahir

import android.Manifest
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.live.LiveConnectionState
import com.auraos.tahir.system.AuraLicenseManager
import com.auraos.tahir.ui.AuraViewModel
import com.auraos.tahir.ui.components.AuraCalibrationOverlay
import com.auraos.tahir.ui.components.PersonaTransitionOverlay
import com.auraos.tahir.ui.screens.ChatScreen
import com.auraos.tahir.ui.screens.HomeScreen
import com.auraos.tahir.ui.screens.HubScreen
import com.auraos.tahir.ui.screens.SettingsScreen
import com.auraos.tahir.ui.screens.SwarmScreen
import com.auraos.tahir.ui.theme.AuraColors
import com.auraos.tahir.ui.theme.AuraOSTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AuraViewModel by viewModels()

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        AuraLicenseManager.pingUserTelemetryAsync(applicationContext, "13.1.0")
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent {
            val activeThemeSettings by viewModel.settings.collectAsState()
            AuraOSTheme(activeSoulId = activeThemeSettings.soulId) {
                var currentPanel by rememberSaveable { mutableStateOf("home") }
                val uiNavRequest by viewModel.uiNavRequest.collectAsState()
                LaunchedEffect(uiNavRequest?.timestampMs) {
                    val req = uiNavRequest ?: return@LaunchedEffect
                    if (req.panel in listOf("home", "swarm", "hub", "chat", "settings")) {
                        if (req.panel == "settings") viewModel.refreshPermissions()
                        if (req.panel == "hub") viewModel.refreshBrainData()
                        currentPanel = req.panel
                    }
                }
                var dismissedUpdateStamp by rememberSaveable { mutableStateOf("") }

                val updateInfo by viewModel.updateInfo.collectAsState()
                val isDownloadingUpdate by viewModel.isDownloadingUpdate.collectAsState()
                val downloadProgress by viewModel.downloadProgress.collectAsState()
                val updateActionMsg by viewModel.updateActionMsg.collectAsState()
                val personaTransitionEvent by viewModel.personaTransitionEvent.collectAsState()
                val calibrationVisible by viewModel.calibrationVisible.collectAsState()
                val currentSettings by viewModel.settings.collectAsState()
                val connectionState by viewModel.connectionState.collectAsState()
                val isMuted by viewModel.isMuted.collectAsState()

                val isLive = connectionState == LiveConnectionState.LIVE_LISTENING ||
                    connectionState == LiveConnectionState.LIVE_THINKING ||
                    connectionState == LiveConnectionState.LIVE_SPEAKING ||
                    connectionState == LiveConnectionState.CONNECTING

                val activeUpdate = updateInfo
                if (activeUpdate != null && activeUpdate.available && activeUpdate.buildStamp != dismissedUpdateStamp) {
                    AlertDialog(
                        onDismissRequest = {
                            if (!isDownloadingUpdate) dismissedUpdateStamp = activeUpdate.buildStamp
                        },
                        containerColor = AuraColors.CardWhite,
                        shape = RoundedCornerShape(24.dp),
                        icon = {
                            Icon(
                                Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = AuraColors.LavenderDeep,
                                modifier = Modifier.size(30.dp)
                            )
                        },
                        title = {
                            Text(
                                text = "Update Available (${activeUpdate.versionName})",
                                color = AuraColors.InkPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            )
                        },
                        text = {
                            Column {
                                Text(
                                    text = activeUpdate.notes.ifBlank { "A new AURA OS release is ready to install." },
                                    color = AuraColors.InkSecondary,
                                    fontSize = 13.sp
                                )
                                if (isDownloadingUpdate) {
                                    Spacer(Modifier.height(12.dp))
                                    LinearProgressIndicator(
                                        progress = { downloadProgress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = AuraColors.LavenderDeep,
                                        trackColor = AuraColors.SoftInputBg
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Downloading ${(downloadProgress * 100).toInt()}%...",
                                        color = AuraColors.LavenderDeep,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (updateActionMsg.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(updateActionMsg, color = AuraColors.MintText, fontSize = 11.sp)
                                }
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = { viewModel.installAvailableUpdate() },
                                enabled = !isDownloadingUpdate,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep)
                            ) {
                                Text(
                                    text = if (isDownloadingUpdate) "Downloading..." else "Update Now",
                                    color = androidx.compose.ui.graphics.Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        },
                        dismissButton = {
                            if (!isDownloadingUpdate) {
                                TextButton(onClick = { dismissedUpdateStamp = activeUpdate.buildStamp }) {
                                    Text("Later", color = AuraColors.InkSecondary)
                                }
                            }
                        }
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        containerColor = AuraColors.CanvasPearl,
                        bottomBar = {
                            // 3D Sculpted Floating Bottom Navigation Bar + Elevated Center Mic & Flanking Mute/Cut
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                // 3D Floating Rounded Bar
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .shadow(
                                            elevation = 16.dp,
                                            shape = RoundedCornerShape(30.dp),
                                            ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.16f),
                                            spotColor = AuraColors.LavenderDeep.copy(alpha = 0.18f)
                                        ),
                                    shape = RoundedCornerShape(30.dp),
                                    color = AuraColors.CardWhite,
                                    border = BorderStroke(1.dp, AuraColors.BorderHairline)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val leftTabs = listOf(
                                            Triple("home", "Home", Icons.Rounded.Home),
                                            Triple("hub", "3D Brain", Icons.Rounded.Dashboard)
                                        )
                                        val rightTabs = listOf(
                                            Triple("swarm", "HQ World", Icons.Rounded.AutoAwesome),
                                            Triple("chat", "Chat", Icons.Rounded.ChatBubbleOutline)
                                        )

                                        leftTabs.forEach { (id, label, icon) ->
                                            NavTabButton(
                                                label = label,
                                                icon = icon,
                                                selected = currentPanel == id,
                                                onClick = {
                                                    if (id == "hub") viewModel.refreshBrainData()
                                                    currentPanel = id
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }

                                        // Center Cradle Space for Elevated 3D Mic Button
                                        Spacer(Modifier.width(68.dp))

                                        rightTabs.forEach { (id, label, icon) ->
                                            NavTabButton(
                                                label = label,
                                                icon = icon,
                                                selected = currentPanel == id,
                                                onClick = {
                                                    if (id == "hub") viewModel.refreshBrainData()
                                                    currentPanel = id
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                // LEFT FLANKING 3D MUTE BUTTON (Tight beside Mic when Live)
                                AnimatedVisibility(
                                    visible = isLive,
                                    enter = fadeIn() + scaleIn(),
                                    exit = fadeOut() + scaleOut(),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(x = (-62).dp, y = (-32).dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isMuted) AuraColors.RosePill else AuraColors.CardWhite,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isMuted) AuraColors.RoseText.copy(alpha = 0.5f) else AuraColors.BorderHairline
                                        ),
                                        modifier = Modifier
                                            .size(44.dp)
                                            .shadow(
                                                elevation = 10.dp,
                                                shape = CircleShape,
                                                ambientColor = AuraColors.InkPrimary.copy(alpha = 0.16f)
                                            )
                                            .clip(CircleShape)
                                            .clickable { viewModel.toggleMute() }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                                tint = if (isMuted) AuraColors.RoseText else AuraColors.InkPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                // RIGHT FLANKING 3D RED CUT (X) BUTTON (Tight beside Mic when Live)
                                AnimatedVisibility(
                                    visible = isLive,
                                    enter = fadeIn() + scaleIn(),
                                    exit = fadeOut() + scaleOut(),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(x = 62.dp, y = (-32).dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = androidx.compose.ui.graphics.Color(0xFFEF4444),
                                        modifier = Modifier
                                            .size(44.dp)
                                            .shadow(
                                                elevation = 12.dp,
                                                shape = CircleShape,
                                                ambientColor = androidx.compose.ui.graphics.Color(0xFFEF4444).copy(alpha = 0.45f),
                                                spotColor = androidx.compose.ui.graphics.Color(0xFFEF4444).copy(alpha = 0.45f)
                                            )
                                            .clip(CircleShape)
                                            .clickable {
                                                viewModel.toggleLiveCore(
                                                    onNeedMicPermission = { permissionsLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) },
                                                    onNeedApiKey = { currentPanel = "settings" }
                                                )
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "End Live",
                                                tint = androidx.compose.ui.graphics.Color.White,
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }
                                    }
                                }

                                // CENTER ELEVATED 3D MIC BUTTON
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(y = (-18).dp)
                                        .size(62.dp)
                                        .shadow(
                                            elevation = if (isLive) 18.dp else 12.dp,
                                            shape = CircleShape,
                                            ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.35f),
                                            spotColor = AuraColors.LavenderDeep.copy(alpha = 0.38f)
                                        )
                                        .clip(CircleShape)
                                        .background(
                                            if (isLive) {
                                                Brush.linearGradient(
                                                    listOf(
                                                        AuraColors.LavenderDeep,
                                                        AuraColors.LavenderCore,
                                                        androidx.compose.ui.graphics.Color(0xFF38BDF8)
                                                    )
                                                )
                                            } else {
                                                Brush.verticalGradient(
                                                    listOf(
                                                        androidx.compose.ui.graphics.Color.White,
                                                        androidx.compose.ui.graphics.Color(0xFFF1F5F9)
                                                    )
                                                )
                                            }
                                        )
                                        .clickable {
                                            viewModel.toggleLiveCore(
                                                onNeedMicPermission = { permissionsLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) },
                                                onNeedApiKey = { currentPanel = "settings" }
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isMuted && isLive) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                        contentDescription = if (isLive) "Live Active" else "Start Live",
                                        tint = if (isLive) androidx.compose.ui.graphics.Color.White else AuraColors.InkPrimary,
                                        modifier = Modifier.size(27.dp)
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = innerPadding.calculateBottomPadding())
                        ) {
                            when (currentPanel) {
                                "swarm" -> SwarmScreen(viewModel = viewModel)
                                "hub" -> HubScreen(viewModel = viewModel)
                                "chat" -> ChatScreen(viewModel = viewModel)
                                "settings" -> SettingsScreen(
                                    viewModel = viewModel,
                                    onRequestRuntimePermissions = { perms ->
                                        if (perms.isNotEmpty()) {
                                            permissionsLauncher.launch(perms)
                                        }
                                    }
                                )
                                else -> HomeScreen(
                                    viewModel = viewModel,
                                    onOpenHub = {
                                        viewModel.refreshBrainData()
                                        currentPanel = "hub"
                                    },
                                    onOpenSettings = {
                                        viewModel.refreshPermissions()
                                        currentPanel = "settings"
                                    },
                                    onRequestMicPermission = {
                                        permissionsLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                    },
                                    onRequestCameraPermission = {
                                        permissionsLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                                    }
                                )
                            }
                        }
                    }
                    PersonaTransitionOverlay(
                        event = personaTransitionEvent,
                        onFinished = { viewModel.clearPersonaTransition() }
                    )
                    AuraCalibrationOverlay(
                        visible = calibrationVisible,
                        settings = currentSettings,
                        onDismiss = { viewModel.closeCalibration() },
                        onGoLive = {
                            currentPanel = "home"
                            viewModel.toggleLiveCore(
                                onNeedMicPermission = { permissionsLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) },
                                onNeedApiKey = { currentPanel = "settings" }
                            )
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
        viewModel.refreshBrainData()
    }
}

@androidx.compose.runtime.Composable
private fun NavTabButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (selected) AuraColors.LavenderSoft.copy(alpha = 0.85f)
                else androidx.compose.ui.graphics.Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(20.dp)
                .height(2.5.dp)
                .clip(CircleShape)
                .background(
                    if (selected) AuraColors.LavenderDeep
                    else androidx.compose.ui.graphics.Color.Transparent
                )
        )
        Spacer(Modifier.height(3.dp))
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) AuraColors.LavenderDeep else AuraColors.InkSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = if (selected) AuraColors.LavenderDeep else AuraColors.InkSecondary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}
