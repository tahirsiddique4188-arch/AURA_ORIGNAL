package com.auraos.tahir.system

import android.app.usage.UsageStatsManager
import android.content.Context
import com.auraos.tahir.config.AuraSettings
import java.util.Calendar

data class WellnessSnapshot(
    val todayScreenMinutes: Long,
    val continuousSessionMinutes: Long,
    val isLateNight: Boolean,
    val currentHour: Int,
    val needsBreak: Boolean,
    val advisoryMessage: String
)

/**
 * Proactive Wellness & Screen-Time Guardian (v16.3 — Glitch-Free).
 * - Never triggers on app launch (requires genuine continuous session >= limit or 1 AM - 4 AM).
 * - Persists alert cooldown across restarts so it never repeats on every app open.
 */
object WellnessGuardian {

    private const val PREFS_WELLNESS = "aura_wellness_prefs"
    private const val KEY_LAST_ALERT_MS = "last_wellness_alert_ms"
    private const val ALERT_COOLDOWN_MS = 4 * 60 * 60_000L // 4 hours persisted cooldown

    @Volatile
    private var sessionStartMs: Long = System.currentTimeMillis()

    fun markSessionStart() {
        sessionStartMs = System.currentTimeMillis()
    }

    fun getTodayScreenTimeMinutes(context: Context): Long {
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return 0L
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val start = cal.timeInMillis
            val end = System.currentTimeMillis()
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end).orEmpty()
            // Only count actual foreground app time from today's bucket, avoiding inflated multi-day overlaps
            val totalMs = stats
                .filter { it.lastTimeUsed >= start }
                .sumOf { it.totalTimeInForeground.coerceAtMost(end - start) }
            (totalMs / 60_000L).coerceAtMost(24 * 60L)
        }.getOrDefault(0L)
    }

    fun inspect(context: Context, settings: AuraSettings): WellnessSnapshot {
        val now = Calendar.getInstance()
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val minute = now.get(Calendar.MINUTE)
        val isLateNight = hour in 1..4
        val todayMin = getTodayScreenTimeMinutes(context)
        val sessionMin = ((System.currentTimeMillis() - sessionStartMs) / 60_000L).coerceAtLeast(0L)
        val limit = settings.wellnessLimitMinutes.coerceAtLeast(30).toLong()

        // Only flag break when the user has been continuously in AURA for >= limit, or genuinely 1 AM - 4 AM
        val needsBreak = isLateNight || sessionMin >= limit
        val advisory = when {
            isLateNight -> "It is very late (${hour}:${minute.toString().padStart(2, '0')} AM). Gently remind them to rest their eyes when convenient."
            sessionMin >= limit -> "Continuous session reached ${sessionMin} minutes. Mention taking a short 5-minute eye break if they want."
            else -> "Wellness looks healthy: ${sessionMin}m current session, ${todayMin}m today."
        }
        return WellnessSnapshot(
            todayScreenMinutes = todayMin,
            continuousSessionMinutes = sessionMin,
            isLateNight = isLateNight,
            currentHour = hour,
            needsBreak = needsBreak,
            advisoryMessage = advisory
        )
    }

    fun shouldEmitProactiveAlert(context: Context, settings: AuraSettings): WellnessSnapshot? {
        if (!settings.wellnessGuardianEnabled) return null
        val prefs = context.getSharedPreferences(PREFS_WELLNESS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastAlertMs = prefs.getLong(KEY_LAST_ALERT_MS, 0L)
        if (now - lastAlertMs < ALERT_COOLDOWN_MS) return null

        // Never alert within the first 2 minutes of opening the app
        if (now - sessionStartMs < 120_000L) return null

        val snap = inspect(context, settings)
        if (snap.needsBreak) {
            prefs.edit().putLong(KEY_LAST_ALERT_MS, now).apply()
            return snap
        }
        return null
    }
}
