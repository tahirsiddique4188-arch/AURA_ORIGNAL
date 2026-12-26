package com.auraos.tahir.system

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.auraos.tahir.MainActivity

data class PushBroadcastNotice(
    val id: String,
    val title: String,
    val message: String,
    val actionUrl: String = ""
)

/**
 * AURA OS v17.6.0 — Zero-Cost Firebase Push Notification & Remote Update Alert Engine.
 * Delivers owner push alerts & Telegram/APK update notices with ₹0 server cost.
 */
object AuraPushNotifier {

    private const val CHANNEL_ID = "aura_os_push_updates"
    private const val PREFS = "aura_push_notifier_prefs"
    private const val KEY_LAST_PUSH_ID = "last_seen_push_id"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AURA OS Updates & Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Push notifications and new version alerts from AURA OS"
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun checkAndNotifyFromConfig(context: Context, cfg: RemoteStoreConfig): PushBroadcastNotice? {
        val pid = cfg.pushId.trim()
        val title = cfg.pushTitle.trim()
        val msg = cfg.pushMessage.trim()
        if (pid.isBlank() || (title.isBlank() && msg.isBlank())) return null

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastSeen = prefs.getString(KEY_LAST_PUSH_ID, "").orEmpty()
        if (lastSeen == pid) return null

        prefs.edit().putString(KEY_LAST_PUSH_ID, pid).apply()
        val notice = PushBroadcastNotice(
            id = pid,
            title = title.ifBlank { "AURA OS Update" },
            message = msg,
            actionUrl = cfg.pushActionUrl.trim()
        )
        postSystemNotification(context, notice)
        return notice
    }

    fun postSystemNotification(context: Context, notice: PushBroadcastNotice) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val targetIntent = if (notice.actionUrl.startsWith("http")) {
            Intent(Intent.ACTION_VIEW, Uri.parse(notice.actionUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            context,
            notice.id.hashCode(),
            targetIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(notice.title)
            .setContentText(notice.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notice.message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)

        runCatching {
            NotificationManagerCompat.from(context).notify(notice.id.hashCode(), builder.build())
        }
    }
}
