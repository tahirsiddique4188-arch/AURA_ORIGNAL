package com.auraos.tahir.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.auraos.tahir.R
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auraos.tahir.BuildConfig
import com.auraos.tahir.brain.AuraMemoryStore
import com.auraos.tahir.brain.BrainSyncAgent
import com.auraos.tahir.brain.DirectDriveBrainClient
import com.auraos.tahir.config.AuraConfigStore
import com.auraos.tahir.system.AccountSessionState
import com.auraos.tahir.system.AuraSubscriptionManager
import com.auraos.tahir.system.DynamicUpiOrder
import com.auraos.tahir.system.RemoteStoreConfig
import com.auraos.tahir.ui.theme.AuraColors
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private fun generateQrBitmap(content: String, sizePx: Int = 520): Bitmap? {
    return runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(
                    x,
                    y,
                    if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                )
            }
        }
        bmp
    }.getOrNull()
}

@Composable
private fun GoogleGMark(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(id = R.drawable.ic_google_g),
        contentDescription = "Google",
        modifier = modifier
    )
}

/**
 * AURA OS v17.5.1 — Soft Claymorphism Google Login & Direct UPI Activation Screen.
 * - Opens real Google Account Picker (same verified OAuth flow as Google Drive) showing all Gmails on phone.
 * - Zero manual email typing; instant activation for paid/owner accounts.
 * - Clean soft pearl/lavender UI for Dynamic UPI QR & Direct Call / WhatsApp / Telegram activation.
 */
@Composable
fun AuraAccountPaywallScreen(
    initialNotice: String = "",
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var session by remember { mutableStateOf(AuraSubscriptionManager.loadLocalSession(context)) }
    var config by remember { mutableStateOf(RemoteStoreConfig()) }
    var currentOrder by remember { mutableStateOf<DynamicUpiOrder?>(null) }
    var utrInput by remember { mutableStateOf("") }
    var statusNotice by remember { mutableStateOf(initialNotice) }
    var isBusy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        config = withContext(Dispatchers.IO) { AuraSubscriptionManager.fetchRemoteConfig() }
        // Only auto-check saved Drive Gmail if user was NOT just force-logged-out/blocked
        if (session.email.isBlank() && initialNotice.isBlank()) {
            val existingGoogleEmail = DirectDriveBrainClient.getConnectedEmail(context).trim()
            if (existingGoogleEmail.contains("@")) {
                isBusy = true
                val res = withContext(Dispatchers.IO) {
                    AuraSubscriptionManager.loginWithGmail(context, existingGoogleEmail)
                }
                session = res
                isBusy = false
                if (AuraSubscriptionManager.isStatusUnlocked(res.status)) {
                    onUnlocked()
                    return@LaunchedEffect
                }
            }
        }
        if (session.email.isNotBlank() && !AuraSubscriptionManager.isStatusUnlocked(session.status)) {
            AuraSubscriptionManager.startRealtimeSessionWatcher(
                context = context,
                pollIntervalMs = 4500L,
                onStatusUpdated = { newStatus ->
                    if (AuraSubscriptionManager.isStatusUnlocked(newStatus)) {
                        scope.launch {
                            val refreshed = withContext(Dispatchers.IO) {
                                AuraSubscriptionManager.loginWithGmail(context, session.email)
                            }
                            if (AuraSubscriptionManager.isStatusUnlocked(refreshed.status)) onUnlocked()
                        }
                    } else {
                        session = session.copy(status = newStatus)
                    }
                },
                onForceLogout = { reason ->
                    session = AccountSessionState(message = reason)
                    currentOrder = null
                    statusNotice = reason
                }
            )
        }
    }

    val qrBitmap = remember(currentOrder?.upiUri) {
        currentOrder?.upiUri?.let { generateQrBitmap(it, 520) }
    }

    fun startGoogleAccountPicker() {
        if (isBusy) return
        isBusy = true
        statusNotice = "Opening Google accounts on your phone..."
        scope.launch {
            val (ok, oauthMsg) = DirectDriveBrainClient.connectWithOAuthPkce(
                context = context,
                rawClientId = com.auraos.tahir.config.AuraOAuthVault.resolveClientId(),
                rawClientSecret = com.auraos.tahir.config.AuraOAuthVault.resolveInstalledSecret()
            )
            if (!ok) {
                statusNotice = oauthMsg
                isBusy = false
                return@launch
            }
            val verifiedEmail = DirectDriveBrainClient.getConnectedEmail(context).trim()
            if (!verifiedEmail.contains("@")) {
                statusNotice = "Could not read your Google email. Please try again."
                isBusy = false
                return@launch
            }
            statusNotice = "Restoring your AURA Drive Brain memories..."
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    BrainSyncAgent.mergeFromDriveAndSync(
                        settings = AuraConfigStore(context.applicationContext).load(),
                        memoryStore = AuraMemoryStore(context.applicationContext),
                        context = context.applicationContext
                    )
                }
                config = AuraSubscriptionManager.fetchRemoteConfig()
                AuraSubscriptionManager.loginWithGmail(context, verifiedEmail)
            }
            session = res
            statusNotice = if (AuraSubscriptionManager.isStatusUnlocked(res.status)) "" else res.message
            isBusy = false
            if (AuraSubscriptionManager.isStatusUnlocked(res.status)) {
                onUnlocked()
            } else if (res.status == "FREE_PENDING" || res.status == "EXPIRED") {
                AuraSubscriptionManager.startRealtimeSessionWatcher(
                    context = context,
                    pollIntervalMs = 4500L,
                    onStatusUpdated = { st -> if (AuraSubscriptionManager.isStatusUnlocked(st)) onUnlocked() },
                    onForceLogout = { reason ->
                        session = AccountSessionState(message = reason)
                        currentOrder = null
                        statusNotice = reason
                    }
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        AuraColors.CanvasPearl,
                        AuraColors.CanvasMist,
                        AuraColors.ClayPeach.copy(alpha = 0.45f)
                    )
                )
            )
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (session.email.isBlank()) Arrangement.Center else Arrangement.Top
        ) {
            // Official 3D Claymorphism AURA OS Brand Logo
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF1A1C23),
                border = BorderStroke(2.dp, Color.White),
                modifier = Modifier
                    .size(84.dp)
                    .shadow(
                        elevation = 18.dp,
                        shape = RoundedCornerShape(24.dp),
                        ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.30f)
                    )
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_aura_brand_logo),
                    contentDescription = "AURA OS Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "AURA OS",
                color = AuraColors.InkPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.6.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (session.email.isBlank()) "Sign in with Google to continue" else config.planTitle,
                color = AuraColors.InkSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )

            if (statusNotice.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AuraColors.RosePill,
                    border = BorderStroke(1.dp, Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusNotice,
                        color = AuraColors.RoseText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // STATE 1: Clean Soft Google Login Page
            if (session.email.isBlank()) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = AuraColors.CardWhite.copy(alpha = 0.94f),
                    border = BorderStroke(1.5.dp, Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = 18.dp,
                            shape = RoundedCornerShape(28.dp),
                            ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.14f)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Welcome",
                            color = AuraColors.InkPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Choose any Gmail account on your phone to sign in and sync your AURA OS access.",
                            color = AuraColors.InkSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp
                        )
                        Spacer(Modifier.height(22.dp))

                        // Plush Soft Google Login Button
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.White,
                            border = BorderStroke(1.5.dp, AuraColors.LavenderDeep.copy(alpha = 0.22f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .shadow(
                                    elevation = 10.dp,
                                    shape = RoundedCornerShape(20.dp),
                                    ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.18f)
                                )
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(enabled = !isBusy) { startGoogleAccountPicker() }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        color = AuraColors.LavenderDeep,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = "Signing in...",
                                        color = AuraColors.InkPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    GoogleGMark(modifier = Modifier.size(24.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = "Continue with Google",
                                        color = AuraColors.InkPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Secure Google verification · Auto-syncs your cloud brain",
                            color = AuraColors.InkMuted,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                return@Column
            }

            // STATE 2: Signed In — Verified Account Pill + Soft Clay Activation Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = AuraColors.ClayMint,
                border = BorderStroke(1.5.dp, Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AuraColors.MintText, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Signed in with Google", color = AuraColors.MintText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(session.email, color = AuraColors.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                AuraSubscriptionManager.clearLocalSession(context)
                                DirectDriveBrainClient.disconnect(context)
                                session = AccountSessionState()
                                currentOrder = null
                                statusNotice = ""
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = AuraColors.LavenderDeep, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Switch", color = AuraColors.LavenderDeep, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (session.status == "FREE_PENDING" || session.status == "EXPIRED") {
                Spacer(Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = AuraColors.CardWhite.copy(alpha = 0.96f),
                    border = BorderStroke(1.5.dp, Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(14.dp, RoundedCornerShape(26.dp), ambientColor = AuraColors.LavenderDeep.copy(alpha = 0.14f))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (session.status == "EXPIRED") "PLAN EXPIRED · RENEW FOR RS ${config.priceInr}" else "UNLOCK PRO ACCESS · RS ${config.priceInr}",
                            color = AuraColors.LavenderDeep,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(12.dp))

                        if (currentOrder == null) {
                            val useOmniPay = config.omniPayApiKey.isNotBlank()
                            Button(
                                onClick = {
                                    if (isBusy) return@Button
                                    isBusy = true
                                    scope.launch {
                                        val freshCfg = withContext(Dispatchers.IO) {
                                            AuraSubscriptionManager.fetchRemoteConfig()
                                        }
                                        config = freshCfg
                                        if (freshCfg.omniPayApiKey.isNotBlank()) {
                                            val (_, msg) = withContext(Dispatchers.IO) {
                                                com.auraos.tahir.system.OmniPayClient.createOrderAndOpenCheckout(
                                                    context = context,
                                                    baseUrl = freshCfg.omniPayBaseUrl,
                                                    apiKey = freshCfg.omniPayApiKey,
                                                    userEmail = session.email,
                                                    amount = freshCfg.priceInr.toDouble(),
                                                    planDays = freshCfg.planDurationDays
                                                )
                                            }
                                            statusNotice = msg
                                            isBusy = false
                                        } else {
                                            val (ord, msg) = withContext(Dispatchers.IO) {
                                                AuraSubscriptionManager.createDynamicUpiOrder(context, session.email, freshCfg)
                                            }
                                            currentOrder = ord
                                            statusNotice = msg
                                            isBusy = false
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.LavenderDeep),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (useOmniPay) "Pay Rs ${config.priceInr} via OmniPay UPI" else "Pay via Dynamic UPI QR",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (useOmniPay) {
                                Spacer(Modifier.height(10.dp))
                                TextButton(
                                    enabled = !isBusy,
                                    onClick = {
                                        isBusy = true
                                        statusNotice = "Verifying your OmniPay subscription..."
                                        scope.launch {
                                            val refreshed = withContext(Dispatchers.IO) {
                                                AuraSubscriptionManager.fetchRemoteConfig()
                                                AuraSubscriptionManager.loginWithGmail(context, session.email)
                                            }
                                            session = refreshed
                                            isBusy = false
                                            if (AuraSubscriptionManager.isStatusUnlocked(refreshed.status)) {
                                                onUnlocked()
                                            } else {
                                                statusNotice = "Payment not confirmed yet. Complete checkout and tap again."
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "I Completed Payment — Verify Now",
                                        color = AuraColors.MintText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        } else {
                            val ord = currentOrder ?: return@Column
                            Text(
                                text = "PAY EXACT: RS ${String.format(Locale.US, "%.2f", ord.exactAmount)}",
                                color = AuraColors.MintText,
                                fontSize = 17.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = "UPI: ${ord.upiId}",
                                color = AuraColors.InkSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "Order ID: ${ord.orderId}",
                                color = AuraColors.InkMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(Modifier.height(12.dp))

                            if (qrBitmap != null) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, AuraColors.ClayLavender),
                                    modifier = Modifier.size(210.dp)
                                ) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "Dynamic UPI QR Code",
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(10.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ord.upiUri)))
                                    }.onFailure {
                                        statusNotice = "No UPI app found. Scan the QR code from another phone."
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AuraColors.MintText),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Open UPI App to Pay", fontWeight = FontWeight.Bold)
                            }

                            Spacer(Modifier.height(14.dp))
                            OutlinedTextField(
                                value = utrInput,
                                onValueChange = { utrInput = it.filter { c -> c.isDigit() }.take(16) },
                                label = { Text("12-Digit UTR (Optional / Offline Verify)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = AuraColors.InkPrimary,
                                    unfocusedTextColor = AuraColors.InkPrimary,
                                    focusedBorderColor = AuraColors.LavenderDeep,
                                    unfocusedBorderColor = AuraColors.InkMuted.copy(alpha = 0.4f)
                                )
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    if (isBusy) return@OutlinedButton
                                    isBusy = true
                                    scope.launch {
                                        val (_, msg) = withContext(Dispatchers.IO) {
                                            AuraSubscriptionManager.submitUtrOfflineSafe(ord.orderId, utrInput)
                                        }
                                        statusNotice = msg
                                        isBusy = false
                                    }
                                },
                                border = BorderStroke(1.dp, AuraColors.LavenderDeep),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = AuraColors.LavenderDeep, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Submit UTR for Verification", color = AuraColors.LavenderDeep, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else if (session.status == "BLOCKED" || session.status == "LOCKED_ABUSE") {
                Spacer(Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AuraColors.RosePill,
                    border = BorderStroke(1.5.dp, Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = AuraColors.RoseText)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Account Locked. Contact Admin below to unlock or reset devices.",
                            color = AuraColors.RoseText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Payment Terms & Direct Contact Manual Activation Card
            val hasContact = config.supportPhone.isNotBlank() ||
                config.supportWhatsApp.isNotBlank() ||
                config.supportTelegram.isNotBlank()
            Spacer(Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = AuraColors.CardWhite.copy(alpha = 0.94f),
                border = BorderStroke(1.5.dp, Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "TERMS & CONDITIONS · PAYMENT SUPPORT",
                        color = AuraColors.InkPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "If your account does not activate automatically after payment, do not worry — call or WhatsApp Admin directly. Share your payment UTR, Transaction Number, or Order ID so Admin can verify your payment and activate your account immediately.",
                        color = AuraColors.InkSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        textAlign = TextAlign.Center
                    )
                    if (hasContact) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (config.supportPhone.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${config.supportPhone.trim()}")))
                                        }
                                    },
                                    border = BorderStroke(1.dp, AuraColors.LavenderDeep),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Call, contentDescription = null, tint = AuraColors.LavenderDeep, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Call", color = AuraColors.LavenderDeep, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (config.supportWhatsApp.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val digits = config.supportWhatsApp.filter { it.isDigit() }
                                            val orderPart = currentOrder?.let { " | Order ID: ${it.orderId}" } ?: ""
                                            val utrPart = if (utrInput.isNotBlank()) " | UTR: $utrInput" else ""
                                            val msg = Uri.encode("Hi Admin, I completed my AURA OS payment. Please verify and activate my account. Gmail: ${session.email}$orderPart$utrPart")
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=$msg")))
                                        }
                                    },
                                    border = BorderStroke(1.dp, AuraColors.MintText),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Chat, contentDescription = null, tint = AuraColors.MintText, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("WhatsApp", color = AuraColors.MintText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (config.supportTelegram.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val handle = config.supportTelegram.trim().removePrefix("@")
                                                .removePrefix("https://t.me/").removePrefix("t.me/")
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$handle")))
                                        }
                                    },
                                    border = BorderStroke(1.dp, Color(0xFF0284C7)),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Send, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Telegram", color = Color(0xFF0284C7), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}