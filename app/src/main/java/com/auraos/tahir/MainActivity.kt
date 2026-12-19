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
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Settings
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
import com.auraos.tahir.live.AuraLiveForegroundService
import com.auraos.tahir.live.LiveConnectionState
import com.auraos.tahir.system.AuraLicenseManager
import com.auraos.tahir.system.AuraSubscriptionManager
import com.auraos.tahir.ui.components.AuraPersonaSquad
import com.auraos.tahir.ui.screens.AuraAccountPaywallScreen
import com.auraos.tahir.ui.AuraViewModel
import com.auraos.tahir.ui.components.AuraCalibrationOverlay
import com.auraos.tahir.ui.components.PersonaTransitionOverlay
import com.auraos.tahir.ui.screens.AuraOnboardingPrefs
import com.auraos.tahir.ui.screens.AuraOnboardingScreen
import com.auraos.tahir.ui.screens.BrainScreen
import com.auraos.tahir.ui.screens.HomeScreen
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

    private val resumeCheckTick = androidx.compose.runtime.mutableIntStateOf(0)

    override fun onPause() {
        com.auraos.tahir.ui.components.NativeLive2DController.setAppBackgrounded(true)
        AuraSubscriptionManager.stopRealtimeWatcher()
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        AuraLicenseManager.pingUserTelemetryAsync(applicationContext, BuildConfig.VERSION_NAME)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent {
            val activeThemeSettings by viewModel.settings.collectAsState()
            var isAccountUnlocked by rememberSaveable {
                val st = AuraSubscriptionManager.loadLocalSession(applicationContext)
                mutableStateOf(st.status == "ACTIVE" || st.isOwner)
            }
            var forceLogoutNotice by rememberSaveable { mutableStateOf("") }

            val currentResumeTick by resumeCheckTick
            LaunchedEffect(isAccountUnlocked, currentResumeTick) {
                if (isAccountUnlocked) {
                    val local = AuraSubscriptionManager.loadLocalSession(applicationContext)
                    if (!local.isOwner && (local.email.isBlank() || local.status != "ACTIVE")) {
                        isAccountUnlocked = false
                        return@LaunchedEffect
                    }
                    val handleForceLogout: (String) -> Unit = { reason ->
                        runOnUiThread {
                            AuraLiveForegroundService.stopLive(applicationContext)
                            forceLogoutNotice = reason
                            isAccountUnlocked = false
                        }
                    }
                    val handleStatusUpdate: (String) -> Unit = { st ->
                        if (st != "ACTIVE") {
                            handleForceLogout("Your access is no longer active ($st).")
                        }
                    }
                    AuraSubscriptionManager.verifySessionNowAsync(
                        context = applicationContext,
                        onStatusUpdated = handleStatusUpdate,
                        onForceLogout = handleForceLogout
                    )
                    AuraSubscriptionManager.startRealtimeSessionWatcher(
                        context = applicationContext,
                        onStatusUpdated = handleStatusUpdate,
                        onForceLogout = handleForceLogout,
                        pollIntervalMs = 15_000L
                    )
                }
            }

            if (!isAccountUnlocked) {
                AuraAccountPaywallScreen(
                    initialNotice = forceLogoutNotice,
                    onUnlocked = {
                        forceLogoutNotice = ""
                        isAccountUnlocked = true
                    }
                )
                return@setContent
            }

            var isOnboardingDone by rememberSaveable {
                mutableStateOf(AuraOnboardingPrefs.isCompleted(applicationContext))
            }
            if (!isOnboardingDone) {
                AuraOnboardingScreen(
                    initialName = activeThemeSettings.userName,
                    initialLanguage = activeThemeSettings.preferredLanguage,
                    resumeTick = currentResumeTick,
                    onRequestPermissions = { perms ->
                        if (perms.isNotEmpty()) permissionsLauncher.launch(perms)
                    },
                    onCompleted = { chosenLang, chosenName ->
                        isOnboardingDone = true
                        viewModel.completeOnboardingAndCalibrate(chosenLang, chosenName)
                    }
                )
                return@setContent
            }

            val isUltronActive = AuraPersonaSquad.bySoulId(activeThemeSettings.soulId).isTactical3DHud
            AuraOSTheme(activeSoulId = activeThemeSettings.soulId) {
                var currentPanel by rememberSaveable { mutableStateOf("home") }
                val uiNavRequest by viewModel.uiNavRequest.collectAsState()
                LaunchedEffect(uiNavRequest?.timestampMs) {
                    val req = uiNavRequest ?: return@LaunchedEffect
                    val normalizedPanel = if (req.panel == "hub" || req.panel == "chat") "brain" else req.panel
                    if (normalizedPanel in listOf("home", "swarm", "brain", "settings")) {
                        if (normalizedPanel == "settings") viewModel.refreshPermissions()
                        currentPanel = normalizedPanel
                    }
                }
                var dismissedUpdateStamp by rememberSaveable { mutableStateOf("") }

                val pushNotice by viewModel.pushNotice.collectAsState()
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

                val activePush = pushNotice
                if (activePush != null) {
                    AlertDialog(
                        onDismissRequest = { viewModel.dismissPushNotice() },
                        containerColor = AuraColors.CardWhite,
                        shape = RoundedCornerShape(28.dp),
                        icon = {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = AuraColors.LavenderDeep,
                                modifier = Modifier.size(30.dp)
                            )
                        },
                        title = {
                            Text(
                                text = activePush.title,
                                color = AuraColors.InkPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            )
                        },
                        text = {
                            Text(
                                text = activePush.message,
                                color = AuraColors.InkSecondary,
                                fontSize = 13.sp
                            )
                        },
                        confirmButton = {
                            if (activePush.actionUrl.startsWith("http")) {
                                Button(
                                    onClick = {
                                        runCatching {
                                            startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(activePush.actionUrl))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                        viewModel.dismissPushNotice()
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep)
                                ) {
                                    Text("Open Update", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = { viewModel.dismissPushNotice() },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep)
                                ) {
                                    Text("Got It", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        },
                        dismissButton = {
                            if (activePush.actionUrl.startsWith("http")) {
                                TextButton(onClick = { viewModel.dismissPushNotice() }) {
                                    Text("Close", color = AuraColors.InkSecondary)
                                }
                            }
                        }
                    )
                }

                val activeUpdate = updateInfo
                if (activeUpdate != null && activeUpdate.available && activeUpdate.buildStamp != dismissedUpdateStamp) {
                    AlertDialog(
                        onDismissRequest = {
                            if (!isDownloadingUpdate) { dismissedUpdateStamp = activeUpdate.buildStamp; com.auraos.tahir.system.AuraUpdater.dismissUpdateStamp(applicationContext, activeUpdate.buildStamp) }
                        },
                        containerColor = AuraColors.CardWhite,
                        shape = RoundedCornerShape(28.dp),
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
                                shape = RoundedCornerShape(16.dp),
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
                                TextButton(onClick = { dismissedUpdateStamp = activeUpdate.buildStamp; com.auraos.tahir.system.AuraUpdater.dismissUpdateStamp(applicationContext, activeUpdate.buildStamp) }) {
                                    Text("Later", color = AuraColors.InkSecondary)
                                }
                            }
                        }
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        containerColor = if (isUltronActive) androidx.compose.ui.graphics.Color(0xFF070709) else AuraColors.CanvasPearl,
                        bottomBar = {
                            // Colourful Claymorphism Floating Bottom Navigation Dock (NO 3D Brain Tab)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .shadow(
                                            elevation = 16.dp,
                                            shape = RoundedCornerShape(30.dp),
                                            ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.20f),
                                            spotColor = AuraColors.LavenderDeep.copy(alpha = 0.24f)
                                        ),
                                    shape = RoundedCornerShape(30.dp),
                                    color = if (isUltronActive) androidx.compose.ui.graphics.Color(0xFF120608).copy(alpha = 0.96f) else AuraColors.CardWhite.copy(alpha = 0.96f),
                                    border = BorderStroke(1.5.dp, if (isUltronActive) androidx.compose.ui.graphics.Color(0xFFFF1E38).copy(alpha = 0.55f) else androidx.compose.ui.graphics.Color.White)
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
                                            Triple("swarm", "HQ World", Icons.Rounded.AutoAwesome)
                                        )
                                        val rightTabs = listOf(
                                            Triple("brain", "Brain", Icons.Rounded.Psychology),
                                            Triple("settings", "Settings", Icons.Rounded.Settings)
                                        )

                                        leftTabs.forEach { (id, label, icon) ->
                                            ClayNavTabButton(
                                                label = label,
                                                icon = icon,
                                                selected = currentPanel == id,
                                                activeBg = if (id == "home") AuraColors.ClayLavender else AuraColors.ClaySky,
                                                activeTint = if (id == "home") AuraColors.LavenderDeep else androidx.compose.ui.graphics.Color(0xFF0284C7),
                                                onClick = { currentPanel = id },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }

                                        // Center Cradle Space for Elevated 3D Clay Mic Button
                                        Spacer(Modifier.width(70.dp))

                                        rightTabs.forEach { (id, label, icon) ->
                                            ClayNavTabButton(
                                                label = label,
                                                icon = icon,
                                                selected = currentPanel == id,
                                                activeBg = if (id == "brain") AuraColors.ClayMint else AuraColors.ClayCoral,
                                                activeTint = if (id == "brain") AuraColors.MintText else AuraColors.RoseText,
                                                onClick = {
                                                    if (id == "settings") viewModel.refreshPermissions()
                                                    currentPanel = id
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                // LEFT FLANKING 3D CLAY MUTE BUTTON (Visible when Live)
                                AnimatedVisibility(
                                    visible = isLive,
                                    enter = fadeIn() + scaleIn(),
                                    exit = fadeOut() + scaleOut(),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(x = (-64).dp, y = (-34).dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isMuted) AuraColors.RosePill else AuraColors.ClayAmber,
                                        border = BorderStroke(1.5.dp, androidx.compose.ui.graphics.Color.White),
                                        modifier = Modifier
                                            .size(46.dp)
                                            .shadow(
                                                elevation = 12.dp,
                                                shape = CircleShape,
                                                ambientColor = AuraColors.AmberText.copy(alpha = 0.25f)
                                            )
                                            .clip(CircleShape)
                                            .clickable { viewModel.toggleMute() }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                                tint = if (isMuted) AuraColors.RoseText else AuraColors.AmberText,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                // RIGHT FLANKING 3D CLAY RED CUT (X) BUTTON (Visible when Live)
                                AnimatedVisibility(
                                    visible = isLive,
                                    enter = fadeIn() + scaleIn(),
                                    exit = fadeOut() + scaleOut(),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(x = 64.dp, y = (-34).dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = androidx.compose.ui.graphics.Color(0xFFF43F5E),
                                        border = BorderStroke(1.5.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f)),
                                        modifier = Modifier
                                            .size(46.dp)
                                            .shadow(
                                                elevation = 14.dp,
                                                shape = CircleShape,
                                                ambientColor = androidx.compose.ui.graphics.Color(0xFFF43F5E).copy(alpha = 0.45f),
                                                spotColor = androidx.compose.ui.graphics.Color(0xFFF43F5E).copy(alpha = 0.45f)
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

                                // CENTER ELEVATED 3D CLAY MIC BUTTON
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(y = (-20).dp)
                                        .size(64.dp)
                                        .shadow(
                                            elevation = if (isLive) 20.dp else 14.dp,
                                            shape = CircleShape,
                                            ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.38f),
                                            spotColor = AuraColors.LavenderDeep.copy(alpha = 0.42f)
                                        )
                                        .clip(CircleShape)
                                        .background(
                                            if (isLive) {
                                                Brush.linearGradient(
                                                    listOf(
                                                        AuraColors.LavenderDeep,
                                                        AuraColors.LavenderCore,
                                                        AuraColors.SkyMist
                                                    )
                                                )
                                            } else {
                                                Brush.verticalGradient(
                                                    listOf(
                                                        androidx.compose.ui.graphics.Color.White,
                                                        AuraColors.ClayLavender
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
                                        tint = if (isLive) androidx.compose.ui.graphics.Color.White else AuraColors.LavenderDeep,
                                        modifier = Modifier.size(28.dp)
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
                                "brain" -> BrainScreen(viewModel = viewModel)
                                "settings" -> SettingsScreen(
                                    viewModel = viewModel,
                                    onBack = { currentPanel = "home" },
                                    onRequestRuntimePermissions = { perms ->
                                        if (perms.isNotEmpty()) {
                                            permissionsLauncher.launch(perms)
                                        }
                                    }
                                )
                                else -> HomeScreen(
                                    viewModel = viewModel,
                                    onOpenSettings = {
                                        viewModel.refreshPermissions()
                                        currentPanel = "settings"
                                    },
                                    onRequestMicPermission = {
                                        permissionsLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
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
                        connectionState = connectionState,
                        onSpeakViaGeminiLive = { prompt -> viewModel.sendQuickText(prompt) },
                        onRequestRuntimePermissions = { perms ->
                            if (perms.isNotEmpty()) permissionsLauncher.launch(perms)
                        },
                        onPermissionsChanged = { viewModel.refreshPermissions() },
                        onDismiss = { viewModel.closeCalibration() },
                        onGoLive = {
                            currentPanel = "home"
                            if (!isLive) {
                                viewModel.toggleLiveCore(
                                    onNeedMicPermission = { permissionsLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) },
                                    onNeedApiKey = { currentPanel = "settings" }
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeCheckTick.intValue = resumeCheckTick.intValue + 1
        com.auraos.tahir.ui.components.NativeLive2DController.setAppBackgrounded(false)
        viewModel.refreshPermissions()
        viewModel.refreshBrainData()
        viewModel.onAppResumed()
        viewModel.checkRemotePushAndUpdates()
    }
}

@androidx.compose.runtime.Composable
private fun ClayNavTabButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    activeBg: androidx.compose.ui.graphics.Color,
    activeTint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) activeBg else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) activeTint else AuraColors.InkSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = if (selected) activeTint else AuraColors.InkSecondary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}
