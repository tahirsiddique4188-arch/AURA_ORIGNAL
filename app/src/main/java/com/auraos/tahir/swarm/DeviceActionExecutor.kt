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

        val obj = JsonObject().apply {
            addProperty("time", SimpleDateFormat("yyyy-MM-dd HH:mm:ss EEEE", Locale.US).format(Date()))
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

    fun openAppDynamic(appQuery: String): Pair<Boolean, String> {
        val pm = context.packageManager
        val rawTrim = appQuery.trim()
        // 1. Direct package match
        pm.getLaunchIntentForPackage(rawTrim)?.let { direct ->
            direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(direct)
            return true to "Launched package $rawTrim"
        }

        // 1b. Smart Alias & Samsung/Google Package Resolver (v12.3)
        val qAlias = rawTrim.lowercase(Locale.US)
        val aliasPackages = when {
            qAlias in setOf("wa", "wp", "whatsapp", "whats app") -> listOf("com.whatsapp", "com.whatsapp.w4b")
            qAlias in setOf("insta", "ig", "instagram") -> listOf("com.instagram.android")
            qAlias in setOf("fb", "facebook") -> listOf("com.facebook.katana", "com.facebook.lite")
            qAlias in setOf("yt", "youtube") -> listOf("com.google.android.youtube")
            qAlias in setOf("yt music", "youtube music") -> listOf("com.google.android.apps.youtube.music")
            qAlias in setOf("maps", "google maps", "map") -> listOf("com.google.android.apps.maps")
            qAlias in setOf("camera", "cam") -> listOf("com.sec.android.app.camera", "com.google.android.GoogleCamera", "com.android.camera")
            qAlias in setOf("gallery", "photos") -> listOf("com.sec.android.gallery3d", "com.google.android.apps.photos")
            qAlias in setOf("phone", "dialer", "call") -> listOf("com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer")
            qAlias in setOf("messages", "sms", "message") -> listOf("com.google.android.apps.messaging", "com.samsung.android.messaging")
            qAlias in setOf("files", "my files", "file manager") -> listOf("com.sec.android.app.myfiles", "com.google.android.apps.nbu.files")
            qAlias in setOf("clock", "alarm", "timer") -> listOf("com.sec.android.app.clockpackage", "com.google.android.deskclock")
            qAlias in setOf("calculator", "calc") -> listOf("com.sec.android.app.popupcalculator", "com.google.android.calculator")
            qAlias in setOf("play store", "playstore") -> listOf("com.android.vending")
            qAlias in setOf("settings", "setting") -> listOf("com.android.settings")
            qAlias in setOf("chrome", "browser") -> listOf("com.android.chrome", "com.sec.android.app.sbrowser")
            qAlias in setOf("gmail", "mail", "email") -> listOf("com.google.android.gm")
            qAlias in setOf("drive", "google drive") -> listOf("com.google.android.apps.docs")
            qAlias in setOf("spotify") -> listOf("com.spotify.music")
            qAlias in setOf("telegram", "tg") -> listOf("org.telegram.messenger")
            else -> emptyList()
        }
        for (pkg in aliasPackages) {
            pm.getLaunchIntentForPackage(pkg)?.let { launch ->
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                context.startActivity(launch)
                return true to "Opened $rawTrim ($pkg)"
            }
        }

        // 2. Dynamic fuzzy match across all launchable apps on the device
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val q = appQuery.trim().lowercase(Locale.US)
        val candidates = pm.queryIntentActivities(mainIntent, 0).map { ri ->
            val label = ri.loadLabel(pm)?.toString().orEmpty()
            val pkg = ri.activityInfo.packageName
            Triple(label, pkg, label.lowercase(Locale.US))
        }

        val best = candidates.firstOrNull { it.third == q }
            ?: candidates.firstOrNull { it.third.startsWith(q) }
            ?: candidates.firstOrNull { it.third.contains(q) || it.second.lowercase(Locale.US).contains(q) }

        if (best != null) {
            val launch = pm.getLaunchIntentForPackage(best.second)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return true to "Opened ${best.first} (${best.second})"
            }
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
        return svc.captureScreenJpegBase64()
    }

    suspend fun waitForUiSettle(actionStartMs: Long, minWaitMs: Long = 220L, maxWaitMs: Long = 800L) {
        val svc = AuraAccessibilityService.instance ?: return
        svc.waitForUiSettle(actionStartMs, minWaitMs, maxWaitMs)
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
        return svc.tapByText(query)
    }

    suspend fun tapPoint(x: Float, y: Float): Pair<Boolean, String> {
        val svc = AuraAccessibilityService.instance
            ?: return false to "Accessibility service not active."
        val ok = svc.tapCoordinates(x, y)
        return ok to if (ok) "Tapped ($x, $y)" else "Tap failed at ($x, $y)"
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
            val intent = Intent(action, Uri.parse("tel:$clean")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to if (hasCallPerm) "Calling $clean" else "Opened dialer for $clean"
        } catch (e: Exception) {
            false to "Call failed: ${e.message}"
        }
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
                    val pct = value.toIntOrNull()?.coerceIn(5, 100) ?: 50
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (pct * 255) / 100)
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
                val playIntent = Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    setPackage(targetPkg)
                    putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                    putExtra(android.app.SearchManager.QUERY, cleanQuery)
                    putExtra(android.provider.MediaStore.EXTRA_MEDIA_TITLE, cleanQuery)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (playIntent.resolveActivity(pm) != null) {
                    context.startActivity(playIntent)
                    return true to "Launched '$cleanQuery' on $targetPkg. If search results appear instead of playback, observe_screen and tap the top video/track."
                }
                if (targetPkg == "com.google.android.youtube") {
                    val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                        setPackage("com.google.android.youtube")
                        putExtra("query", cleanQuery)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (searchIntent.resolveActivity(pm) != null) {
                        context.startActivity(searchIntent)
                        return true to "Opened YouTube search for '$cleanQuery'. Observe screen and tap the top video to start playback."
                    }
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
            tzMap.containsKey(q) -> tzMap[q]!!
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

}
