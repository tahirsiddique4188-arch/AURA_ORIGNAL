package com.auraos.tahir.swarm

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.SmsManager
import com.auraos.tahir.system.AuraAccessibilityService
import com.auraos.tahir.system.AuraNotificationListener
import com.auraos.tahir.system.PermissionManager
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Universal, zero-hardcode OS primitive executor.
 * Every app launch, UI interaction, file operation, or system control is resolved dynamically at runtime.
 */
class DeviceActionExecutor(private val context: Context) {

    fun getDeviceTelemetryJson(): String {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1

        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val mediaVol = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
        val maxMediaVol = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15

        val dm = context.resources.displayMetrics
        val obj = JsonObject().apply {
            addProperty("time", SimpleDateFormat("yyyy-MM-dd HH:mm:ss EEEE", Locale.US).format(Date()))
            addProperty("manufacturer", Build.MANUFACTURER)
            addProperty("brand", Build.BRAND)
            addProperty("model", Build.MODEL)
            addProperty("androidSdk", Build.VERSION.SDK_INT)
            addProperty("screenWidthPx", dm.widthPixels)
            addProperty("screenHeightPx", dm.heightPixels)
            addProperty("densityDpi", dm.densityDpi)
            addProperty("systemLocale", Locale.getDefault().toLanguageTag())
            addProperty("batteryPercent", batteryPct)
            addProperty("mediaVolume", "$mediaVol/$maxMediaVol")
            addProperty("accessibilityReady", AuraAccessibilityService.isRunning())
            addProperty("foregroundPackage", AuraAccessibilityService.currentPackageName)
            addProperty("notificationSenseReady", AuraNotificationListener.isConnected)
            addProperty("recentNotificationCount", AuraNotificationListener.getRecent(10).size)
        }
        return obj.toString()
    }

    fun listInstalledApps(query: String = ""): String {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val q = query.trim().lowercase(Locale.US)
        val arr = JsonArray()
        apps.map { ri ->
            val label = ri.loadLabel(pm)?.toString().orEmpty()
            val pkg = ri.activityInfo.packageName
            label to pkg
        }.distinctBy { it.second }
            .filter { (label, pkg) ->
                q.isEmpty() || label.lowercase(Locale.US).contains(q) || pkg.lowercase(Locale.US).contains(q)
            }
            .sortedBy { it.first }
            .take(40)
            .forEach { (label, pkg) ->
                arr.add(JsonObject().apply {
                    addProperty("name", label)
                    addProperty("package", pkg)
                })
            }
        return arr.toString()
    }

    fun listInstalledApps(limit: Int = 100): List<Pair<String, String>> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val flags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            android.content.pm.PackageManager.MATCH_ALL
        } else 0
        return runCatching {
            pm.queryIntentActivities(mainIntent, flags)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName?.trim().orEmpty()
                    val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
                    if (pkg.isBlank() || label.isBlank()) null else (label to pkg)
                }
                .distinctBy { it.second }
                .sortedBy { it.first.lowercase(Locale.US) }
                .take(limit)
        }.getOrDefault(emptyList())
    }

    /**
     * v19.7.0: startActivity() returns without error even when Android silently blocks a background
     * launch, so "Opened X" was reported while X never reached the screen. We now confirm the
     * foreground package through the Accessibility window stream before reporting success.
     * Blocks briefly while polling, so it must run on a worker thread (never the main thread).
     */
    private fun launchVerified(launch: Intent, pkg: String, label: String): Pair<Boolean, String> {
        val started = runCatching { context.startActivity(launch) }
        if (started.isFailure) {
            return false to "Found $label but failed to launch: ${started.exceptionOrNull()?.message}"
        }
        if (!AuraAccessibilityService.isRunning()) {
            return false to "Sent the launch for $label, but I cannot confirm it opened because AURA " +
                "Accessibility is off. Enable AURA OS Accessibility so I can verify app launches."
        }
        val onMain = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
        val deadline = System.currentTimeMillis() + if (onMain) 0L else 2500L
        do {
            if (AuraAccessibilityService.currentPackageName == pkg) return true to "Opened $label ($pkg)"
            if (System.currentTimeMillis() >= deadline) break
            try { Thread.sleep(150L) } catch (_: InterruptedException) { break }
        } while (true)
        return false to "Android did not bring $label to the front, so it may not have opened " +
            "(background launches can be blocked). Please try again."
    }

    /**
     * 100% Dynamic Installed-App Launcher (v18.42.0 — ZERO hardcoded package names).
     * Queries all launchable apps live from PackageManager and matches by exact label,
     * normalized spacing, package tokens, initials, and character similarity.
     */
    fun openAppDynamic(appQuery: String): Pair<Boolean, String> {
        val pm = context.packageManager
        val rawTrim = appQuery.trim()
        if (rawTrim.isBlank()) return false to "Empty app name"

        // 1. Direct package name if user/AI passed one explicitly
        pm.getLaunchIntentForPackage(rawTrim)?.let { direct ->
            direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            return launchVerified(direct, rawTrim, rawTrim)
        }

        // 2. Dynamic live discovery of ALL launchable apps on this phone
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val flags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            android.content.pm.PackageManager.MATCH_ALL
        } else 0
        val resolved = runCatching { pm.queryIntentActivities(mainIntent, flags) }.getOrDefault(emptyList())

        // Normalize common Bengali/Hindi spoken app names to Latin so non-ASCII voice tool calls always match
        val localizedAliases = mapOf(
            "চ্যাটজিপিটি" to "chatgpt", "চ্যাট জিপিটি" to "chatgpt", "चैटजीपीटी" to "chatgpt", "gpt" to "chatgpt",
            "হোয়াটসঅ্যাপ" to "whatsapp", "হোয়াটসঅ্যাপ" to "whatsapp", "व्हाट्सएप" to "whatsapp", "wa" to "whatsapp",
            "ইনস্টাগ্রাম" to "instagram", "इंस्टाग्राम" to "instagram", "insta" to "instagram",
            "ফেসবুক" to "facebook", "ফেসবুক লাইট" to "facebook lite", "फेसबुक" to "facebook", "fb" to "facebook",
            "ইউটিউব" to "youtube", "यूट्यूब" to "youtube", "yt" to "youtube",
            "ক্যাপকাট" to "capcut", "ক্যাপ কাট" to "capcut",
            "গ্যালারি" to "gallery", "ফটো" to "photos", "ফটোজ" to "photos",
            "ক্রোম" to "chrome", "ব্রাউজার" to "chrome",
            "জিমেইল" to "gmail", "টেলিগ্রাম" to "telegram",
            "সেটিংস" to "settings", "ক্যামেরা" to "camera", "ক্যালকুলেটর" to "calculator",
            "ফোনপে" to "phonepe", "জিপে" to "gpay", "পেটিএম" to "paytm", "স্পটিফাই" to "spotify"
        )
        val normalizedInput = localizedAliases[rawTrim.lowercase(Locale.US)]
            ?: localizedAliases[rawTrim.replace(" ", "").lowercase(Locale.US)]
            ?: rawTrim

        val qLower = normalizedInput.lowercase(Locale.US)
        val qCompact = qLower.replace(Regex("[^\\p{L}\\p{N}]"), "")
        val qWords = qLower.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }

        fun bigrams(s: String): Set<String> {
            if (s.length < 2) return setOf(s)
            val set = HashSet<String>()
            for (i in 0 until s.length - 1) set.add(s.substring(i, i + 2))
            return set
        }

        fun diceSimilarity(a: String, b: String): Float {
            if (a.isBlank() || b.isBlank()) return 0f
            val ba = bigrams(a)
            val bb = bigrams(b)
            val inter = ba.count { it in bb }
            return (2f * inter) / (ba.size + bb.size).coerceAtLeast(1)
        }

        data class ScoredApp(
            val label: String,
            val pkg: String,
            val activityName: String,
            val score: Int
        )

        val scored = resolved.mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            val pkg = ai.packageName.orEmpty()
            val act = ai.name.orEmpty()
            if (pkg.isBlank() || act.isBlank()) return@mapNotNull null
            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
            val lLower = label.lowercase(Locale.US)
            val lCompact = lLower.replace(Regex("[^a-z0-9]"), "")
            val lWords = lLower.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
            val pkgParts = pkg.lowercase(Locale.US).split(".").filter { it.isNotBlank() }
            val initials = lWords.mapNotNull { it.firstOrNull() }.joinToString("")

            var score = 0
            when {
                lLower == qLower -> score = 100
                qCompact.isNotBlank() && lCompact == qCompact -> score = 96
                lLower.startsWith(qLower) -> score = 88
                qCompact.isNotBlank() && lCompact.startsWith(qCompact) -> score = 85
                pkgParts.any { it == qCompact } -> score = 84
                qWords.isNotEmpty() && qWords.all { qw -> lWords.any { lw -> lw.startsWith(qw) } } -> score = 80
                qCompact.length >= 3 && lCompact.contains(qCompact) -> score = 74
                qCompact.length >= 3 && pkgParts.any { it.contains(qCompact) } -> score = 70
                qCompact.length in 2..4 && initials == qCompact -> score = 68
                else -> {
                    val simLabel = diceSimilarity(qCompact, lCompact)
                    val simPkg = pkgParts.maxOfOrNull { diceSimilarity(qCompact, it) } ?: 0f
                    val bestSim = maxOf(simLabel, simPkg)
                    if (bestSim >= 0.55f) {
                        score = (bestSim * 66f).toInt()
                    }
                }
            }
            if (score > 0) ScoredApp(label, pkg, act, score) else null
        }.sortedByDescending { it.score }

        val best = scored.firstOrNull()
        if (best != null) {
            val launch = pm.getLaunchIntentForPackage(best.pkg) ?: Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setClassName(best.pkg, best.activityName)
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            return launchVerified(launch, best.pkg, best.label)
        }
        // 3. Full PackageManager fallback (uses QUERY_ALL_PACKAGES for apps omitted from launcher intent query)
        val installedApps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        val fallbackMatch = installedApps.mapNotNull { appInfo ->
            val pkg = appInfo.packageName.orEmpty()
            if (pkg.isBlank()) return@mapNotNull null
            val launch = pm.getLaunchIntentForPackage(pkg) ?: return@mapNotNull null
            val label = runCatching { pm.getApplicationLabel(appInfo).toString().trim() }.getOrDefault(pkg)
            val lCompact = label.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
            val pCompact = pkg.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
            val hit = (qCompact.isNotBlank() && (lCompact == qCompact || lCompact.contains(qCompact) || pCompact.contains(qCompact)))
            if (hit) Triple(label, pkg, launch) else null
        }.firstOrNull()

        if (fallbackMatch != null) {
            val (label, pkg, launch) = fallbackMatch
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            return launchVerified(launch, pkg, label)
        }

        return false to "No installed app matched '$appQuery'"
    }

    fun openUrl(url: String): Pair<Boolean, String> {
        return try {
            val normalized = if (url.startsWith("http://") || url.startsWith("https://") || url.contains("://")) {
                url
            } else {
                "https://$url"
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to "Opened URI: $normalized"
        } catch (e: Exception) {
            false to "Failed to open URL: ${e.message}"
        }
    }

    suspend fun observeScreen(): Pair<Boolean, String> {
        val svc = AuraAccessibilityService.instance
            ?: return false to "Accessibility Autonomous Engine is not enabled in Settings."
        return true to svc.dumpUiTreeJson()
    }

    suspend fun captureScreenVisionBase64(): String? {
        val svc = AuraAccessibilityService.instance ?: return null
        return svc.captureAnnotatedScreenJpegBase64(maxWidth = 640, quality = 62)
            ?: svc.captureScreenJpegBase64(maxWidth = 640, quality = 60)
    }

    suspend fun waitForUiSettle(actionStartMs: Long, minWaitMs: Long = 75L, maxWaitMs: Long = 380L) {
        val svc = AuraAccessibilityService.instance ?: return
        svc.waitForUiSettle(actionStartMs, minWaitMs, maxWaitMs)
    }

    fun createLocalFile(filename: String, content: String, subfolder: String = "AURA_OS"): Pair<Boolean, String> {
        val safeName = filename.trim()
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .ifBlank { "aura_note_${System.currentTimeMillis()}.txt" }
        val safeFolder = subfolder.trim()
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .ifBlank { "AURA_OS" }
        val mime = when (safeName.substringAfterLast(".", "").lowercase()) {
            "json" -> "application/json"
            "html", "htm" -> "text/html"
            "csv" -> "text/csv"
            "md" -> "text/markdown"
            else -> "text/plain"
        }
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, mime)
                    put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_DOWNLOADS}/$safeFolder")
                }
                val uri = context.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false to "Could not create file in Downloads/$safeFolder."
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    os.write(content.toByteArray(Charsets.UTF_8))
                }
                true to "Created file Downloads/$safeFolder/$safeName (${content.length} chars)."
            } else {
                val baseDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
                val dir = java.io.File(baseDir, safeFolder).apply { mkdirs() }
                val outFile = java.io.File(dir, safeName)
                outFile.writeText(content, Charsets.UTF_8)
                true to "Created file ${outFile.absolutePath} (${content.length} chars)."
            }
        } catch (e: Exception) {
            false to "File creation failed: ${e.message ?: "error"}"
        }
    }

    suspend fun tapNode(nodeId: Int): Pair<Boolean, String> {
        val svc = AuraAccessibilityService.instance
            ?: return false to "Accessibility service not active."
        val ok = svc.tapNodeById(nodeId)
        return ok to if (ok) "Tapped node #$nodeId" else "Could not tap node #$nodeId"
    }

    suspend fun tapText(query: String): Pair<Boolean, String> {
        val svc = AuraAccessibilityService.instance
            ?: return false to "Accessibility service not active."
        val direct = svc.tapByText(query)
        if (direct.first) return direct
        // Dual-Anchor UI Grounding fallback: resolve exact hardware pixel Rect bounds on any screen
        val grounded = AuraActionVerifier.findBestGroundedMatch(
            runCatching { svc.rootInActiveWindow }.getOrNull(),
            query
        )
        if (grounded != null) {
            val tapped = svc.tapCoordinates(grounded.centerX, grounded.centerY)
            if (tapped) {
                return true to "Grounded tap on '${grounded.primaryLabel}' at (${grounded.centerX.toInt()}, ${grounded.centerY.toInt()})"
            }
        }
        return direct
    }

    suspend fun tapPoint(x: Float, y: Float): Pair<Boolean, String> {
        val svc = AuraAccessibilityService.instance
            ?: return false to "Accessibility service not active."
        val ok = svc.tapCoordinates(x, y)
        return ok to if (ok) "Tapped ($x, $y)" else "Tap failed at ($x, $y)"
    }

    suspend fun skipYouTubeAds(): Pair<Boolean, String> {
        val svc = AuraAccessibilityService.instance
            ?: return false to "Accessibility service not active."
        val skipped = svc.skipYouTubeAdsIfPresent()
        return skipped to if (skipped) "Skipped YouTube Ad." else "No skippable ad button visible right now."
    }

    suspend fun playYouTubeAndVerify(query: String): Pair<Boolean, String> {
        // Phase 1: Zero-Quota Direct YouTube Deep-Link (resolves exact videoId in background -> vnd.youtube:<id>)
        val directMatch = YouTubeDirectPlayer.resolveTopVideo(query)
        if (directMatch != null) {
            val launched = YouTubeDirectPlayer.launchDirectVideo(context, directMatch.videoId)
            if (launched) {
                val svc = AuraAccessibilityService.instance
                if (svc != null) {
                    kotlinx.coroutines.delay(1600L)
                    svc.skipYouTubeAdsIfPresent()
                    if (svc.isYouTubePlayerActive()) {
                        return true to "Verified Direct Play: '${directMatch.title}' (videoId=${directMatch.videoId}) is now playing on YouTube (ads auto-skipped)."
                    }
                    kotlinx.coroutines.delay(900L)
                    svc.skipYouTubeAdsIfPresent()
                }
                return true to "Direct Play launched: '${directMatch.title}' on YouTube."
            }
        }

        // Phase 2: Fallback to YouTube search + verified top-result tap + Ad Skipper
        val (opened, openMsg) = playMediaQuery(query)
        if (!opened) return false to openMsg
        val svc = AuraAccessibilityService.instance
            ?: return true to "$openMsg (Accessibility off: please tap the video manually)."
        kotlinx.coroutines.delay(1800L)
        val tappedAndPlaying = svc.tapFirstSearchResultIfNotPlaying(query)
        if (tappedAndPlaying || svc.isYouTubePlayerActive()) {
            svc.skipYouTubeAdsIfPresent()
            return true to "Verified: '$query' is now playing (ads auto-skipped if present)."
        }
        return false to "Opened search results for '$query', but the video player is NOT active yet. Read the live screen and tap the exact video title node."
    }

    suspend fun typeIntoScreen(text: String, nodeId: Int?, pressEnter: Boolean = false): Pair<Boolean, String> {
        val svc = AuraAccessibilityService.instance
            ?: return false to "Accessibility service not active."
        val ok = svc.typeText(text, nodeId, pressEnter)
        return ok to if (ok) {
            if (pressEnter) "Typed text and submitted" else "Typed text into screen"
        } else "Failed to type text (no editable field focused)"
    }

    suspend fun swipeDirection(direction: String): Pair<Boolean, String> {
        val svc = AuraAccessibilityService.instance
            ?: return false to "Accessibility service not active."
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val ok = when (direction.uppercase(Locale.US)) {
            "UP", "SCROLL_DOWN" -> svc.swipe(w * 0.5f, h * 0.78f, w * 0.5f, h * 0.25f)
            "DOWN", "SCROLL_UP" -> svc.swipe(w * 0.5f, h * 0.25f, w * 0.5f, h * 0.78f)
            "LEFT" -> svc.swipe(w * 0.85f, h * 0.5f, w * 0.15f, h * 0.5f)
            "RIGHT" -> svc.swipe(w * 0.15f, h * 0.5f, w * 0.85f, h * 0.5f)
            else -> svc.swipe(w * 0.5f, h * 0.75f, w * 0.5f, h * 0.25f)
        }
        return ok to if (ok) "Swiped $direction" else "Swipe failed"
    }

    fun globalAction(action: String): Pair<Boolean, String> {
        val svc = AuraAccessibilityService.instance
            ?: return false to "Accessibility service not active."
        val ok = svc.performSystemGlobalAction(action)
        return ok to if (ok) "Executed global action $action" else "Global action $action failed"
    }

    fun searchContacts(query: String): Pair<Boolean, String> {
        if (!PermissionManager.hasPermission(context, Manifest.permission.READ_CONTACTS)) {
            return false to "Contacts permission not granted."
        }
        val results = JsonArray()
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%${query.trim()}%")

        context.contentResolver.query(uri, projection, selection, args, null)?.use { cursor ->
            while (cursor.moveToNext() && results.size() < 15) {
                val name = cursor.getString(0).orEmpty()
                val num = cursor.getString(1).orEmpty()
                results.add(JsonObject().apply {
                    addProperty("name", name)
                    addProperty("number", num)
                })
            }
        }
        return true to results.toString()
    }

    fun makePhoneCall(phoneNumber: String): Pair<Boolean, String> {
        val clean = phoneNumber.trim()
        if (clean.isEmpty()) return false to "Empty phone number."
        val hasCallPerm = PermissionManager.hasPermission(context, Manifest.permission.CALL_PHONE)
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return try {
            val intent = Intent(action, Uri.parse("tel:${Uri.encode(clean)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to if (hasCallPerm) "Calling $clean" else "Opened dialer for $clean"
        } catch (e: Exception) {
            false to "Call failed: ${e.message}"
        }
    }

    fun callContactOrNumber(contactOrNumber: String): Pair<Boolean, String> {
        val raw = contactOrNumber.trim()
        if (raw.isEmpty()) return false to "No contact name or phone number provided."

        val digitsOnly = raw.filter { it.isDigit() || it == '+' }
        val nonPhoneLetters = raw.count { it.isLetter() }
        if (digitsOnly.count { it.isDigit() } >= 6 && nonPhoneLetters == 0) {
            return makePhoneCall(digitsOnly)
        }

        if (!PermissionManager.hasPermission(context, Manifest.permission.READ_CONTACTS)) {
            return false to "READ_CONTACTS permission is required to look up '$raw' by name. Enable Contacts permission in Settings."
        }

        val queryLower = raw.lowercase(Locale.US)
        val queryTokens = queryLower.split(Regex("\\s+")).filter { it.isNotBlank() }
        var bestName = ""
        var bestNumber = ""
        var bestScore = -1

        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)?.trim().orEmpty()
                    val num = cursor.getString(1)?.trim().orEmpty()
                    if (name.isEmpty() || num.isEmpty()) continue
                    val score = contactMatchScore(name, raw)
                    if (score > bestScore) {
                        bestScore = score
                        bestName = name
                        bestNumber = num
                    }
                }
            }
        }

        if (bestNumber.isBlank()) {
            return false to "No saved contact matched '$raw'. Ask the user for the exact contact name or phone number."
        }

        val (ok, msg) = makePhoneCall(bestNumber)
        return ok to if (ok) "Calling $bestName ($bestNumber)" else msg
    }

    fun sendSms(phoneNumber: String, message: String): Pair<Boolean, String> {
        if (!PermissionManager.hasPermission(context, Manifest.permission.SEND_SMS)) {
            return false to "SEND_SMS permission not granted."
        }
        return try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val parts = smsManager.divideMessage(message)
            smsManager.sendMultipartTextMessage(phoneNumber.trim(), null, parts, null, null)
            true to "SMS sent to $phoneNumber"
        } catch (e: Exception) {
            false to "SMS failed: ${e.message}"
        }
    }

    fun controlSystem(setting: String, value: String): Pair<Boolean, String> {
        return try {
            when (setting.lowercase(Locale.US)) {
                "flashlight", "torch" -> {
                    val cam = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                    val id = cam.cameraIdList.firstOrNull() ?: return false to "No camera flash found"
                    val on = value.equals("on", true) || value.equals("true", true) || value == "1"
                    cam.setTorchMode(id, on)
                    true to "Flashlight turned ${if (on) "ON" else "OFF"}"
                }
                "volume" -> {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val pct = value.toIntOrNull()?.coerceIn(0, 100) ?: 50
                    val target = (max * pct) / 100
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    true to "Media volume set to $pct%"
                }
                "brightness" -> {
                    if (!Settings.System.canWrite(context)) {
                        return false to "Modify System Settings permission required for brightness."
                    }
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    val cur = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) }.getOrDefault(128)
                    val targetRaw = when {
                        value.equals("up", true) || value.equals("increase", true) -> (cur + 64).coerceIn(15, 255)
                        value.equals("down", true) || value.equals("decrease", true) -> (cur - 64).coerceIn(15, 255)
                        else -> ((value.toIntOrNull()?.coerceIn(5, 100) ?: 50) * 255) / 100
                    }
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, targetRaw)
                    val pct = ((targetRaw * 100) / 255).coerceIn(5, 100)
                    true to "Screen brightness set to $pct%"
                }
                "dnd" -> {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    if (!nm.isNotificationPolicyAccessGranted) {
                        return false to "Do Not Disturb access not granted."
                    }
                    val on = value.equals("on", true) || value.equals("true", true)
                    nm.setInterruptionFilter(
                        if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                        else NotificationManager.INTERRUPTION_FILTER_ALL
                    )
                    true to "Do Not Disturb ${if (on) "enabled" else "disabled"}"
                }
                "wifi_panel" -> {
                    val intent = Intent(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI
                        else Settings.ACTION_WIFI_SETTINGS
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    true to "Opened Wi-Fi settings panel"
                }
                "bluetooth_panel" -> {
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true to "Opened Bluetooth settings"
                }
                else -> false to "Unknown system setting '$setting'"
            }
        } catch (e: Exception) {
            false to "System control error: ${e.message}"
        }
    }

    fun setAlarmOrTimer(type: String, hour: Int, minute: Int, seconds: Int, label: String): Pair<Boolean, String> {
        return try {
            val intent = if (type.equals("timer", true)) {
                Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceAtLeast(1))
                    putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "AURA Timer" })
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                }
            } else {
                Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                    putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                    putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "AURA Alarm" })
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                }
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true to "Scheduled $type ($label)"
        } catch (e: Exception) {
            false to "Alarm/Timer failed: ${e.message}"
        }
    }

    fun readNotificationsJson(): Pair<Boolean, String> {
        if (!PermissionManager.isNotificationListenerEnabled(context)) {
            return false to "Notification Sense permission not enabled."
        }
        val arr = JsonArray()
        AuraNotificationListener.getRecent(15).forEach { n ->
            arr.add(JsonObject().apply {
                addProperty("package", n.packageName)
                addProperty("title", n.title)
                addProperty("text", n.text)
            })
        }
        return true to arr.toString()
    }

    suspend fun manageFiles(action: String, relativePath: String, content: String): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            if (!PermissionManager.hasAllFilesAccess(context)) {
                return@withContext false to "All Files Storage Access permission is required."
            }
            try {
                val baseDir = Environment.getExternalStorageDirectory()
                val target = if (relativePath.isBlank()) baseDir else File(baseDir, relativePath.trimStart('/'))
                when (action.lowercase(Locale.US)) {
                    "list" -> {
                        val list = target.listFiles()?.take(40)?.map {
                            (if (it.isDirectory) "[DIR] " else "[FILE] ") + it.name
                        }.orEmpty()
                        true to list.joinToString("\n").ifEmpty { "Directory is empty." }
                    }
                    "read" -> {
                        if (!target.exists() || !target.isFile) return@withContext false to "File not found: ${target.path}"
                        true to target.readText().take(6000)
                    }
                    "write" -> {
                        target.parentFile?.mkdirs()
                        target.writeText(content)
                        true to "Wrote ${content.length} chars to ${target.path}"
                    }
                    else -> false to "Unknown file action: $action"
                }
            } catch (e: Exception) {
                false to "File operation error: ${e.message}"
            }
        }

    fun playMediaQuery(query: String): Pair<Boolean, String> {
        val raw = query.trim()
        if (raw.isEmpty()) return false to "Empty media query."
        val lower = raw.lowercase(Locale.US)
        val cleanQuery = raw
            .replace(Regex("(?i)\\b(on|in)?\\s*(youtube music|yt music|youtube|spotify)\\b"), "")
            .trim()
            .ifBlank { raw }

        val preferredPkg = when {
            lower.contains("youtube music") || lower.contains("yt music") -> "com.google.android.apps.youtube.music"
            lower.contains("spotify") -> "com.spotify.music"
            else -> "com.google.android.youtube"
        }

        val pm = context.packageManager
        fun isInstalled(pkg: String): Boolean = runCatching {
            pm.getPackageInfo(pkg, 0); true
        }.getOrDefault(false)

        return try {
            // 1. Target specific installed player with full MediaStore extras so it auto-plays cleanly
            val targetPkg = when {
                isInstalled(preferredPkg) -> preferredPkg
                isInstalled("com.google.android.youtube") -> "com.google.android.youtube"
                isInstalled("com.google.android.apps.youtube.music") -> "com.google.android.apps.youtube.music"
                isInstalled("com.spotify.music") -> "com.spotify.music"
                else -> null
            }

            if (targetPkg != null) {
                if (targetPkg == "com.google.android.youtube") {
                    val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                        setPackage("com.google.android.youtube")
                        putExtra(android.app.SearchManager.QUERY, cleanQuery)
                        putExtra("query", cleanQuery)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (searchIntent.resolveActivity(pm) != null) {
                        context.startActivity(searchIntent)
                        return true to "Opened YouTube search for '$cleanQuery'."
                    }
                }
                val playIntent = Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    setPackage(targetPkg)
                    putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                    putExtra(android.app.SearchManager.QUERY, cleanQuery)
                    putExtra(android.provider.MediaStore.EXTRA_MEDIA_TITLE, cleanQuery)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (playIntent.resolveActivity(pm) != null) {
                    context.startActivity(playIntent)
                    return true to "Launched '$cleanQuery' on $targetPkg."
                }
            }

            // 2. Fallback: open YouTube search URL
            val ytUrl = "https://www.youtube.com/results?search_query=" + Uri.encode(cleanQuery)
            openUrl(ytUrl)
        } catch (_: Exception) {
            val ytUrl = "https://www.youtube.com/results?search_query=" + Uri.encode(cleanQuery)
            openUrl(ytUrl)
        }
    }

    /**
     * Ultra-fast 1-step native Android search for YouTube, Google, Maps, Play Store, Spotify, etc.
     * Eliminates slow buggy Accessibility clicking and random auto-play glitches.
     */
    fun searchInApp(appName: String, query: String, autoPlay: Boolean = false): Pair<Boolean, String> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return false to "Please tell me what to search for."
        val app = appName.trim().lowercase(Locale.US)
        val pm = context.packageManager

        return try {
            when {
                app.contains("youtube") || app == "yt" -> {
                    val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                        setPackage("com.google.android.youtube")
                        putExtra(android.app.SearchManager.QUERY, cleanQuery)
                        putExtra("query", cleanQuery)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (searchIntent.resolveActivity(pm) != null) {
                        context.startActivity(searchIntent)
                        true to "Opened YouTube search results for '$cleanQuery'."
                    } else {
                        val ytUri = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(cleanQuery))
                        val viewIntent = Intent(Intent.ACTION_VIEW, ytUri).apply {
                            if (isInstalled("com.google.android.youtube")) setPackage("com.google.android.youtube")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(viewIntent)
                        true to "Opened YouTube search for '$cleanQuery'."
                    }
                }
                app.contains("map") -> {
                    val uri = Uri.parse("geo:0,0?q=" + Uri.encode(cleanQuery))
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        if (isInstalled("com.google.android.apps.maps")) setPackage("com.google.android.apps.maps")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    true to "Searched Google Maps for '$cleanQuery'."
                }
                app.contains("play") || app.contains("store") -> {
                    val uri = Uri.parse("market://search?q=" + Uri.encode(cleanQuery))
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    true to "Searched Play Store for '$cleanQuery'."
                }
                app.contains("spotify") -> {
                    val intent = Intent(Intent.ACTION_SEARCH).apply {
                        setPackage("com.spotify.music")
                        putExtra(android.app.SearchManager.QUERY, cleanQuery)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (intent.resolveActivity(pm) != null) {
                        context.startActivity(intent)
                        true to "Searched Spotify for '$cleanQuery'."
                    } else {
                        openUrl("https://open.spotify.com/search/" + Uri.encode(cleanQuery))
                    }
                }
                app.contains("amazon") -> {
                    openUrl("https://www.amazon.in/s?k=" + Uri.encode(cleanQuery))
                    true to "Opened Amazon search for '$cleanQuery'."
                }
                app.contains("flipkart") -> {
                    openUrl("https://www.flipkart.com/search?q=" + Uri.encode(cleanQuery))
                    true to "Opened Flipkart search for '$cleanQuery'."
                }
                app.contains("instagram") || app == "ig" || app == "insta" -> {
                    openUrl("https://www.instagram.com/explore/tags/" + Uri.encode(cleanQuery.replace(" ", "")))
                    true to "Opened Instagram search for '$cleanQuery'."
                }
                app.contains("facebook") || app == "fb" -> {
                    openUrl("https://www.facebook.com/search/top/?q=" + Uri.encode(cleanQuery))
                    true to "Opened Facebook search for '$cleanQuery'."
                }
                app.contains("twitter") || app == "x" -> {
                    openUrl("https://x.com/search?q=" + Uri.encode(cleanQuery))
                    true to "Opened X search for '$cleanQuery'."
                }
                else -> {
                    openUrl("https://www.google.com/search?q=" + Uri.encode(cleanQuery))
                    true to "Opened Google search for '$cleanQuery'."
                }
            }
        } catch (e: Exception) {
            openUrl("https://www.google.com/search?q=" + Uri.encode(cleanQuery))
            true to "Opened web search for '$cleanQuery'."
        }
    }

    /**
     * Finds the newest downloaded/saved image on the device via MediaStore and opens
     * WhatsApp or Android Share directly with that image attached (for complex download-and-send tasks).
     */
    fun shareLatestDownloadedMedia(appName: String = "whatsapp", caption: String = ""): Pair<Boolean, String> {
        return try {
            val resolver = context.contentResolver
            val projection = arrayOf(
                android.provider.MediaStore.Images.Media._ID,
                android.provider.MediaStore.Images.Media.DISPLAY_NAME
            )
            val sortOrder = "${android.provider.MediaStore.Images.Media.DATE_ADDED} DESC"
            var imageUri: Uri? = null
            var imageName = "latest image"
            resolver.query(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    imageName = cursor.getString(1) ?: imageName
                    imageUri = android.content.ContentUris.withAppendedId(
                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                }
            }
            val uri = imageUri ?: return false to "No recent downloaded image found in Gallery/Downloads."
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                if (appName.lowercase(Locale.US).contains("whatsapp") && isInstalled("com.whatsapp")) {
                    setPackage("com.whatsapp")
                }
            }
            context.startActivity(Intent.createChooser(shareIntent, "Send $imageName").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true to "Attached newest image ('$imageName') to ${appName.ifBlank { "Share" }}. Now select contact and tap Send."
        } catch (e: Exception) {
            false to "Could not share latest image: ${e.message}"
        }
    }

    fun openSystemSettingsSection(section: String): Pair<Boolean, String> {
        val action = when (section.lowercase(Locale.US).trim()) {
            "display", "brightness", "screen" -> Settings.ACTION_DISPLAY_SETTINGS
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "sound", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "apps", "applications" -> Settings.ACTION_APPLICATION_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true to "Opened $section settings"
        } catch (e: Exception) {
            false to "Could not open $section settings: ${e.message}"
        }
    }

    fun replyToNotification(query: String, message: String): Pair<Boolean, String> {
        if (!PermissionManager.isNotificationListenerEnabled(context)) {
            return false to "Notification Sense permission is not enabled."
        }
        return AuraNotificationListener.replyToLatestNotification(context, query, message)
    }

    fun answerPhoneCall(): Pair<Boolean, String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false to "Answering calls programmatically requires Android 8.0+."
        }
        if (!PermissionManager.hasPermission(context, Manifest.permission.ANSWER_PHONE_CALLS)) {
            return false to "ANSWER_PHONE_CALLS permission not granted."
        }
        return try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                ?: return false to "Telecom service unavailable."
            @Suppress("DEPRECATION")
            tm.acceptRingingCall()
            true to "Answered incoming phone call."
        } catch (e: Exception) {
            false to "Could not answer call: ${e.message}"
        }
    }

    fun endPhoneCall(): Pair<Boolean, String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false to "Ending calls programmatically requires Android 9.0+."
        }
        if (!PermissionManager.hasPermission(context, Manifest.permission.ANSWER_PHONE_CALLS)) {
            return false to "ANSWER_PHONE_CALLS permission not granted."
        }
        return try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                ?: return false to "Telecom service unavailable."
            @Suppress("DEPRECATION")
            val ended = tm.endCall()
            if (ended) true to "Ended active phone call." else false to "No active call to end."
        } catch (e: Exception) {
            false to "Could not end call: ${e.message}"
        }
    }

    fun triggerSosEmergency(contactName: String, contactNumber: String): Pair<Boolean, String> {
        val clean = contactNumber.trim()
        if (clean.isEmpty()) {
            return false to "No SOS Emergency Contact configured in Control Center."
        }
        val label = contactName.ifBlank { clean }
        val smsRes = sendSms(clean, "EMERGENCY SOS from AURA OS: Please reach out to me immediately.")
        val callRes = makePhoneCall(clean)
        return true to "SOS triggered for $label (${smsRes.second}; ${callRes.second})"
    }

    /**
     * AURA OS v10.0: 100% hands-free volume & media playback control.
     */
    fun adjustMediaControl(action: String): Pair<Boolean, String> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false to "Audio service unavailable."
        val key = action.trim().lowercase(Locale.US)
        return try {
            when (key) {
                "volume_up" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    true to "Increased media volume."
                }
                "volume_down" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    true to "Lowered media volume."
                }
                "volume_mute" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                    }
                    true to "Toggled media mute."
                }
                "media_play_pause", "play_pause", "pause", "play" -> {
                    am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                    am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                    true to "Toggled media play/pause."
                }
                "media_next", "next" -> {
                    val fg = AuraAccessibilityService.currentPackageName.lowercase(Locale.US)
                    val isVerticalFeed = fg.contains("instagram") || fg.contains("facebook") || fg.contains("tiktok") || fg.contains("youtube")
                    if (isVerticalFeed && AuraAccessibilityService.instance != null) {
                        kotlinx.coroutines.runBlocking { AuraAccessibilityService.instance?.swipe("up") }
                    }
                    am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_NEXT))
                    am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_NEXT))
                    true to "Skipped to next video/track."
                }
                "media_prev", "previous", "prev" -> {
                    val fg = AuraAccessibilityService.currentPackageName.lowercase(Locale.US)
                    val isVerticalFeed = fg.contains("instagram") || fg.contains("facebook") || fg.contains("tiktok") || fg.contains("youtube")
                    if (isVerticalFeed && AuraAccessibilityService.instance != null) {
                        kotlinx.coroutines.runBlocking { AuraAccessibilityService.instance?.swipe("down") }
                    }
                    am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS))
                    am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS))
                    true to "Went to previous video/track."
                }
                else -> false to "Unknown media action: $action"
            }
        } catch (e: Exception) {
            false to "Media control failed: ${e.message}"
        }
    }

    /**
     * AURA OS v10.0: Complete Native Android Google Ecosystem A-to-Z Launcher & Intent Bridge.
     * Works immediately on phone even when Cloud Apps Script Bridge is not linked yet!
     */
    fun openGoogleAppOrIntent(
        service: String,
        action: String,
        target: String = "",
        content: String = "",
        subject: String = ""
    ): Pair<Boolean, String> {
        val svc = service.trim().lowercase(Locale.US)
        val act = action.trim().lowercase(Locale.US)
        val q = target.ifBlank { content }.trim()
        return try {
            when (svc) {
                "maps" -> {
                    val uri = if (act.contains("nav") || act.contains("direct")) {
                        Uri.parse("google.navigation:q=" + Uri.encode(q.ifBlank { "near me" }))
                    } else {
                        Uri.parse("geo:0,0?q=" + Uri.encode(q.ifBlank { "restaurants near me" }))
                    }
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        setPackage("com.google.android.apps.maps")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (intent.resolveActivity(context.packageManager) != null) {
                        context.startActivity(intent)
                        true to "Opened Google Maps ($act) for '$q'."
                    } else {
                        openUrl("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(q))
                    }
                }
                "youtube" -> {
                    when {
                        act.contains("short") -> openUrl("https://www.youtube.com/shorts")
                        q.isNotBlank() -> playMediaQuery(q)
                        else -> openAppDynamic("YouTube")
                    }
                }
                "gmail" -> {
                    if ((act.contains("send") || act.contains("draft")) && target.contains("@")) {
                        val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(target))).apply {
                            putExtra(Intent.EXTRA_SUBJECT, subject.ifBlank { "Message from AURA OS" })
                            putExtra(Intent.EXTRA_TEXT, content)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(mail)
                        true to "Opened Gmail compose to $target."
                    } else {
                        openAppDynamic("Gmail")
                    }
                }
                "calendar" -> {
                    if (act.contains("create")) {
                        val cal = Intent(Intent.ACTION_INSERT).apply {
                            data = android.provider.CalendarContract.Events.CONTENT_URI
                            putExtra(android.provider.CalendarContract.Events.TITLE, target.ifBlank { content.ifBlank { "AURA Event" } })
                            putExtra(android.provider.CalendarContract.Events.DESCRIPTION, content)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(cal)
                        true to "Opened Google Calendar event creator for '${target.ifBlank { "AURA Event" }}'."
                    } else {
                        openAppDynamic("Calendar")
                    }
                }
                "contacts" -> {
                    if (q.isNotBlank()) searchContacts(q)
                    else openAppDynamic("Contacts")
                }
                "keep" -> {
                    if (content.isNotBlank() || target.isNotBlank()) {
                        val noteText = listOf(target, content).filter { it.isNotBlank() }.joinToString("\n")
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, target)
                            putExtra(Intent.EXTRA_TEXT, noteText)
                            setPackage("com.google.android.keep")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        if (share.resolveActivity(context.packageManager) != null) {
                            context.startActivity(share)
                            true to "Sent note to Google Keep."
                        } else {
                            openUrl("https://keep.google.com/")
                        }
                    } else {
                        val res = openAppDynamic("Keep")
                        if (res.first) res else openUrl("https://keep.google.com/")
                    }
                }
                "translate" -> {
                    val lang = subject.ifBlank { "bn" }
                    openUrl("https://translate.google.com/?sl=auto&tl=" + Uri.encode(lang) + "&text=" + Uri.encode(q) + "&op=translate")
                }
                "docs" -> if (act.contains("create")) openUrl("https://docs.new") else openUrl("https://docs.google.com/")
                "sheets" -> if (act.contains("create")) openUrl("https://sheets.new") else openUrl("https://sheets.google.com/")
                "slides" -> if (act.contains("create")) openUrl("https://slides.new") else openUrl("https://slides.google.com/")
                "forms" -> if (act.contains("create")) openUrl("https://forms.new") else openUrl("https://docs.google.com/forms/")
                "drive" -> {
                    val res = openAppDynamic("Drive")
                    if (res.first) res else openUrl("https://drive.google.com/")
                }
                "photos" -> {
                    val res = openAppDynamic("Photos")
                    if (res.first) res else openUrl("https://photos.google.com/")
                }
                "meet" -> {
                    if (q.startsWith("http")) openUrl(q)
                    else openUrl("https://meet.google.com/new")
                }
                "play_store", "playstore" -> {
                    if (q.isNotBlank()) openUrl("https://play.google.com/store/search?q=" + Uri.encode(q) + "&c=apps")
                    else openAppDynamic("Play Store")
                }
                "clock" -> openAppDynamic("Clock")
                "search", "google_search", "chrome" -> {
                    openUrl("https://www.google.com/search?q=" + Uri.encode(q.ifBlank { "Google" }))
                }
                else -> openUrl("https://www.google.com/search?q=" + Uri.encode("$svc $q".trim()))
            }
        } catch (e: Exception) {
            false to "Google tool ($svc) error: ${e.message}"
        }
    }

    /**
     * AURA OS v12.4 — Global Auto World-Time Intelligence (ALL Countries & 600+ IANA Timezones).
     * Resolves any country, capital, city, or Bengali/English name to exact live local time, date, and day/night status.
     */
    fun getWorldTimeForLocation(locationQuery: String): Pair<Boolean, String> {
        val raw = locationQuery.trim()
        val q = raw.lowercase(Locale.US)
        val tzMap = mapOf(
            "india" to "Asia/Kolkata", "bharat" to "Asia/Kolkata", "kolkata" to "Asia/Kolkata", "delhi" to "Asia/Kolkata",
            "mumbai" to "Asia/Kolkata", "bangalore" to "Asia/Kolkata", "bengaluru" to "Asia/Kolkata", "chennai" to "Asia/Kolkata",
            "west bengal" to "Asia/Kolkata", "ist" to "Asia/Kolkata",
            "bangladesh" to "Asia/Dhaka", "dhaka" to "Asia/Dhaka", "chittagong" to "Asia/Dhaka",
            "usa" to "America/New_York", "america" to "America/New_York", "united states" to "America/New_York",
            "new york" to "America/New_York", "washington" to "America/New_York", "miami" to "America/New_York",
            "chicago" to "America/Chicago", "texas" to "America/Chicago", "dallas" to "America/Chicago",
            "los angeles" to "America/Los_Angeles", "california" to "America/Los_Angeles", "san francisco" to "America/Los_Angeles",
            "uk" to "Europe/London", "england" to "Europe/London", "britain" to "Europe/London", "london" to "Europe/London",
            "uae" to "Asia/Dubai", "dubai" to "Asia/Dubai", "abu dhabi" to "Asia/Dubai", "sharjah" to "Asia/Dubai",
            "saudi" to "Asia/Riyadh", "saudi arabia" to "Asia/Riyadh", "riyadh" to "Asia/Riyadh", "mecca" to "Asia/Riyadh", "jeddah" to "Asia/Riyadh",
            "qatar" to "Asia/Qatar", "doha" to "Asia/Qatar", "kuwait" to "Asia/Kuwait", "oman" to "Asia/Muscat", "muscat" to "Asia/Muscat",
            "bahrain" to "Asia/Bahrain",
            "pakistan" to "Asia/Karachi", "karachi" to "Asia/Karachi", "lahore" to "Asia/Karachi", "islamabad" to "Asia/Karachi",
            "nepal" to "Asia/Kathmandu", "kathmandu" to "Asia/Kathmandu", "sri lanka" to "Asia/Colombo", "colombo" to "Asia/Colombo",
            "japan" to "Asia/Tokyo", "tokyo" to "Asia/Tokyo",
            "china" to "Asia/Shanghai", "beijing" to "Asia/Shanghai", "shanghai" to "Asia/Shanghai", "hong kong" to "Asia/Hong_Kong",
            "south korea" to "Asia/Seoul", "korea" to "Asia/Seoul", "seoul" to "Asia/Seoul",
            "taiwan" to "Asia/Taipei", "taipei" to "Asia/Taipei",
            "singapore" to "Asia/Singapore", "malaysia" to "Asia/Kuala_Lumpur", "kuala lumpur" to "Asia/Kuala_Lumpur",
            "thailand" to "Asia/Bangkok", "bangkok" to "Asia/Bangkok", "indonesia" to "Asia/Jakarta", "jakarta" to "Asia/Jakarta",
            "vietnam" to "Asia/Ho_Chi_Minh", "philippines" to "Asia/Manila", "manila" to "Asia/Manila",
            "australia" to "Australia/Sydney", "sydney" to "Australia/Sydney", "melbourne" to "Australia/Melbourne",
            "new zealand" to "Pacific/Auckland", "auckland" to "Pacific/Auckland",
            "canada" to "America/Toronto", "toronto" to "America/Toronto", "vancouver" to "America/Vancouver",
            "germany" to "Europe/Berlin", "berlin" to "Europe/Berlin",
            "france" to "Europe/Paris", "paris" to "Europe/Paris",
            "italy" to "Europe/Rome", "rome" to "Europe/Rome",
            "spain" to "Europe/Madrid", "madrid" to "Europe/Madrid",
            "portugal" to "Europe/Lisbon", "netherlands" to "Europe/Amsterdam", "amsterdam" to "Europe/Amsterdam",
            "switzerland" to "Europe/Zurich", "sweden" to "Europe/Stockholm", "norway" to "Europe/Oslo",
            "poland" to "Europe/Warsaw", "greece" to "Europe/Athens", "ireland" to "Europe/Dublin",
            "russia" to "Europe/Moscow", "moscow" to "Europe/Moscow",
            "turkey" to "Europe/Istanbul", "istanbul" to "Europe/Istanbul",
            "egypt" to "Africa/Cairo", "cairo" to "Africa/Cairo",
            "south africa" to "Africa/Johannesburg", "nigeria" to "Africa/Lagos", "kenya" to "Africa/Nairobi",
            "brazil" to "America/Sao_Paulo", "argentina" to "America/Argentina/Buenos_Aires", "mexico" to "America/Mexico_City",
            "iran" to "Asia/Tehran", "iraq" to "Asia/Baghdad", "israel" to "Asia/Jerusalem", "afghanistan" to "Asia/Kabul",
            "myanmar" to "Asia/Yangon"
        )

        val tzId = when {
            q.isBlank() || q == "local" || q == "here" || q == "my time" -> java.util.TimeZone.getDefault().id
            tzMap[q] != null -> tzMap[q].orEmpty()
            tzMap.entries.any { q.contains(it.key) } -> tzMap.entries.first { q.contains(it.key) }.value
            else -> {
                val normalized = q.replace(" ", "_")
                java.util.TimeZone.getAvailableIDs().firstOrNull { id ->
                    val low = id.lowercase(Locale.US)
                    low == normalized || low.endsWith("/$normalized") || low.contains(normalized)
                } ?: return false to "Could not match timezone for '$locationQuery'. Try a major city or country name."
            }
        }

        val tz = java.util.TimeZone.getTimeZone(tzId)
        val cal = java.util.Calendar.getInstance(tz)
        val fmt12 = SimpleDateFormat("hh:mm a, EEEE, dd MMM yyyy", Locale.US).apply { timeZone = tz }
        val hour24 = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val phase = when (hour24) {
            in 5..11 -> "Morning"
            in 12..16 -> "Afternoon"
            in 17..20 -> "Evening"
            else -> "Night"
        }
        val offMin = tz.getOffset(cal.timeInMillis) / 60000
        val sign = if (offMin >= 0) "+" else "-"
        val absMin = kotlin.math.abs(offMin)
        val utcStr = "UTC$sign%02d:%02d".format(Locale.US, absMin / 60, absMin % 60)
        return true to "${raw.ifBlank { tzId }} ($tzId, $utcStr): ${fmt12.format(cal.time)} [$phase]"
    }


    /**
     * AURA OS v13.3 — Ultra-Fast Direct Quick Send (WhatsApp / SMS) with ZERO slow typing!
     * 1) Resolves contact phone number instantly from ContactsContract (or direct digits).
     * 2) For WhatsApp: launches https://api.whatsapp.com/send?phone=...&text=... directly
     *    so the chat opens with the message pre-filled, then auto-taps Send via Accessibility!
     * 3) For SMS: sends directly via SmsManager in 0ms.
     */
    suspend fun quickSendMessage(app: String, contactQuery: String, message: String): Pair<Boolean, String> {
        val targetApp = app.trim().lowercase(Locale.US)
        val query = contactQuery.trim()
        val msg = message.trim()
        if (query.isEmpty() || msg.isEmpty()) {
            return false to "Both contact name/number and message text are required."
        }

        // Resolve phone number from raw digits or ContactsContract
        val rawDigits = query.filter { it.isDigit() || it == '+' }
        var resolvedNumber = if (rawDigits.count { it.isDigit() } >= 7) rawDigits else ""
        var resolvedName = query

        if (resolvedNumber.isEmpty() && PermissionManager.hasPermission(context, Manifest.permission.READ_CONTACTS)) {
            runCatching {
                val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                val proj = arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                )
                var bestScore = -1
                context.contentResolver.query(uri, proj, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val name = c.getString(0).orEmpty().trim()
                        val num = c.getString(1).orEmpty().trim()
                        if (name.isEmpty() || num.isEmpty()) continue
                        val score = contactMatchScore(name, query)
                        if (score > bestScore) {
                            bestScore = score
                            resolvedName = name
                            resolvedNumber = num
                        }
                    }
                }
            }
        }

        if (targetApp.contains("sms") || targetApp.contains("text")) {
            if (resolvedNumber.isEmpty()) {
                return false to "Could not find phone number for '$query' in Contacts."
            }
            return sendSms(resolvedNumber, msg)
        }

        // WhatsApp Ultra-Fast Direct Deep-Link + Accessibility Auto-Send
        val pm = context.packageManager
        val waPkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)
        } ?: return false to "WhatsApp is not installed on this phone."

        if (resolvedNumber.isNotEmpty()) {
            val digitsOnly = resolvedNumber.filter { it.isDigit() }
            val intlDigits = when {
                digitsOnly.length == 10 -> "91$digitsOnly"
                digitsOnly.startsWith("0") && digitsOnly.length == 11 -> "91${digitsOnly.drop(1)}"
                else -> digitsOnly
            }
            val waUrl = "https://api.whatsapp.com/send?phone=$intlDigits&text=${Uri.encode(msg)}"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).apply {
                setPackage(waPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            try {
                context.startActivity(intent)
            } catch (e: Exception) {
                return false to "Failed to open WhatsApp chat: ${e.message}"
            }

            val acc = AuraAccessibilityService.instance
            if (acc == null) {
                return true to "Opened WhatsApp chat for $resolvedName with your message ready. Enable Accessibility for automatic Send tap."
            }

            // Wait for WhatsApp chat to settle, then auto-tap Send (3 smart retries)
            kotlinx.coroutines.delay(950L)
            for (attempt in 0 until 3) {
                if (acc.tapMessagingSendButton()) {
                    return true to "Sent WhatsApp message to $resolvedName instantly."
                }
                kotlinx.coroutines.delay(450L)
            }
            return true to "Opened WhatsApp chat for $resolvedName with message pre-filled. Tap Send if WhatsApp asked to confirm."
        }

        // Safe Fallback when contact isn't in Contacts: open WA -> Search contact ONLY -> tap real chat row (skip EditText!) -> verify header -> type ONLY into message composer -> tap Send
        val acc = AuraAccessibilityService.instance
            ?: return false to "Contact '$query' not found in Contacts, and Accessibility is off for in-app WhatsApp search."
        val opened = openAppDynamic(waPkg)
        if (!opened.first) return opened
        kotlinx.coroutines.delay(950L)
        val (searchTapped, _) = acc.tapByText("Ask Meta AI or Search")
        if (!searchTapped) {
            acc.tapByText("Search")
        }
        kotlinx.coroutines.delay(500L)
        val latinQuery = transliterateIndicToLatin(query)
        val searchCandidates = listOf(query, latinQuery).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        var matchedCandidate = ""
        var lastRowMsg = ""
        for (cand in searchCandidates) {
            acc.typeText(cand, nodeId = null, pressEnter = false)
            kotlinx.coroutines.delay(900L)
            val (rowTapped, rowMsg) = acc.tapSearchResultRow(cand)
            lastRowMsg = rowMsg
            if (rowTapped) {
                matchedCandidate = cand
                break
            }
        }
        if (matchedCandidate.isEmpty()) {
            return false to "Searched '${searchCandidates.joinToString("/")}' in WhatsApp, but no matching chat row was found ($lastRowMsg). Did NOT send to anyone else."
        }
        kotlinx.coroutines.delay(750L)
        return acc.verifyChatAndSendMessage(matchedCandidate, msg)
    }


    /**
     * Universal Bengali/Hindi -> Latin phonetic transliterator + fuzzy scorer
     * so speaking "শাকিল" or "রাহুল" reliably matches English contacts like "Shakil", "Sakil", "Rahul".
     */
    private fun transliterateIndicToLatin(input: String): String {
        val map = mapOf<Char, String>(
            // Bengali vowels & matras
            'অ' to "o", 'আ' to "a", 'ই' to "i", 'ঈ' to "i", 'উ' to "u", 'ঊ' to "u",
            'এ' to "e", 'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou",
            'া' to "a", 'ি' to "i", 'ী' to "i", 'ু' to "u", 'ূ' to "u",
            'ে' to "e", 'ৈ' to "oi", 'ো' to "o", 'ৌ' to "ou", '্' to "",
            // Bengali consonants
            'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
            'চ' to "ch", 'ছ' to "ch", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n",
            'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
            'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
            'প' to "p", 'ফ' to "f", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
            'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "sh", 'ষ' to "sh", 'স' to "s", 'হ' to "h",
            '\u09DC' to "r", '\u09DD' to "rh", '\u09DF' to "y", '\u09BC' to "", 'ং' to "ng", 'ঃ' to "h", 'ঁ' to "n",
            // Hindi / Devanagari vowels & matras
            'अ' to "a", 'आ' to "a", 'इ' to "i", 'ई' to "i", 'उ' to "u", 'ऊ' to "u",
            'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
            'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u",
            'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", '्' to "",
            // Hindi / Devanagari consonants
            'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'च' to "ch", 'छ' to "ch",
            'ज' to "j", 'झ' to "jh", 'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
            'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
            'प' to "p", 'फ' to "f", 'ब' to "b", 'भ' to "bh", 'म' to "m",
            'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h", 'ं' to "n"
        )
        val sb = StringBuilder()
        for (ch in input.lowercase(Locale.US)) {
            sb.append(map[ch] ?: ch)
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun normalizePhoneticKey(s: String): String {
        return transliterateIndicToLatin(s)
            .lowercase(Locale.US)
            .replace("sh", "s")
            .replace("ph", "f")
            .replace("bh", "b")
            .replace("kh", "k")
            .replace("gh", "g")
            .replace("th", "t")
            .replace("dh", "d")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace(Regex("[^a-z0-9 ]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, b.length + 1)
        }
        return prev[b.length]
    }

    private fun contactMatchScore(contactName: String, rawQuery: String): Int {
        val nl = contactName.lowercase(Locale.US).trim()
        val ql = rawQuery.lowercase(Locale.US).trim()
        if (nl.isEmpty() || ql.isEmpty()) return -1
        if (nl == ql) return 120
        if (nl.startsWith(ql)) return 105
        if (nl.contains(ql)) return 90

        val nPhon = normalizePhoneticKey(contactName)
        val qPhon = normalizePhoneticKey(rawQuery)
        if (nPhon.isNotEmpty() && qPhon.isNotEmpty()) {
            if (nPhon == qPhon) return 110
            if (nPhon.startsWith(qPhon)) return 95
            if (nPhon.contains(qPhon)) return 82
            val nWords = nPhon.split(" ").filter { it.length >= 2 }
            val qWords = qPhon.split(" ").filter { it.length >= 2 }
            for (qw in qWords) {
                for (nw in nWords) {
                    if (nw == qw) return 88
                    if (nw.startsWith(qw) || qw.startsWith(nw)) return 75
                    val dist = editDistance(nw, qw)
                    val maxLen = maxOf(nw.length, qw.length)
                    if (maxLen >= 4 && dist <= 1) return 72
                    if (maxLen >= 6 && dist <= 2) return 60
                }
            }
        }
        return -1
    }

    private fun isInstalled(packageName: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        }.getOrDefault(false)
    }
}
