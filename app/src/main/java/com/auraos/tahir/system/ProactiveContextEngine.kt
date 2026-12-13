package com.auraos.tahir.system

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.auraos.tahir.brain.AuraMemoryStore
import com.auraos.tahir.config.AuraSettings
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

data class ProactiveTrigger(
    val id: String,
    val category: String,
    val promptDirective: String
)

/**
 * AURA OS v12.5 — Proactive Living Context Engine.
 * Continuously observes real-world device state (battery, time-of-day, unread messages,
 * pending tasks, and learned episodic habits) and emits calm, non-spammy proactive nudges.
 * High-stakes external actions (sending messages/payments) ALWAYS ask user permission first.
 */
object ProactiveContextEngine {

    private val cooldownMap = ConcurrentHashMap<String, Long>()
    private val messagingPackages = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.google.android.gm",
        "com.instagram.android"
    )

    private fun canFire(key: String, cooldownMs: Long, nowMs: Long): Boolean {
        val last = cooldownMap[key] ?: 0L
        if (nowMs - last < cooldownMs) return false
        cooldownMap[key] = nowMs
        return true
    }

    fun evaluateContext(
        context: Context,
        settings: AuraSettings,
        memoryStore: AuraMemoryStore
    ): ProactiveTrigger? {
        val nowMs = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val dayKey = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"

        // 1. Low Battery Care Guardian (<= 15% and not charging, once per 30 mins)
        val batteryStatus = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        if (batteryStatus != null) {
            val level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
            if (pct <= 15 && !isCharging && canFire("low_battery", 30 * 60_000L, nowMs)) {
                return ProactiveTrigger(
                    id = "low_battery",
                    category = "Battery",
                    promptDirective = "[PROACTIVE_LIVING_CONTEXT - ZERO TOOLS] ${settings.userName}'s phone battery just dropped to $pct% and is unplugged. Warmly remind them in 1 short caring sentence to plug in the charger."
                )
            }
        }

        // 2. Unread Messaging Cluster Alert (>= 3 recent messages within 10 mins, once per 15 mins)
        val recentMsgs = AuraNotificationListener.getRecent(12).filter { n ->
            n.packageName in messagingPackages && (nowMs - n.timestamp) <= 10 * 60_000L
        }
        if (recentMsgs.size >= 3 && canFire("unread_cluster", 15 * 60_000L, nowMs)) {
            val senders = recentMsgs.map { it.title }.filter { it.isNotBlank() }.distinct().take(3).joinToString(", ")
            return ProactiveTrigger(
                id = "unread_cluster",
                category = "Comms",
                promptDirective = "[PROACTIVE_LIVING_CONTEXT - ZERO TOOLS] ${settings.userName} has ${recentMsgs.size} fresh unread messages (from: $senders). Briefly let them know in 1 natural sentence and ask if they want you to read or reply."
            )
        }

        // 3. Morning / Night Living Briefing (once per day each)
        val pendingTasks = memoryStore.getTasks().filter { !it.isDone }
        if (hour in 7..10 && pendingTasks.isNotEmpty() && canFire("morning_brief_$dayKey", 12 * 3600_000L, nowMs)) {
            val topTasks = pendingTasks.take(3).joinToString("; ") { it.title }
            return ProactiveTrigger(
                id = "morning_brief",
                category = "Briefing",
                promptDirective = "[PROACTIVE_LIVING_CONTEXT - ZERO TOOLS] Morning briefing time for ${settings.userName}. They have ${pendingTasks.size} pending tasks including: $topTasks. Greet them warmly in 1-2 short sentences and ask if they want to kick off the top task."
            )
        }
        if ((hour >= 22 || hour == 0) && canFire("night_winddown_$dayKey", 12 * 3600_000L, nowMs)) {
            val taskNote = if (pendingTasks.isNotEmpty()) {
                "They still have ${pendingTasks.size} pending tasks for tomorrow."
            } else {
                "Their task list is completely clear."
            }
            return ProactiveTrigger(
                id = "night_winddown",
                category = "Wellness",
                promptDirective = "[PROACTIVE_LIVING_CONTEXT - ZERO TOOLS] Late night check-in for ${settings.userName}. $taskNote Gently check in with 1 caring sentence about resting or wrapping up for the night."
            )
        }

        // 4. Learned Episodic Habit Anticipation (frequency >= 2 at current hour, once per 4 hours)
        val matchingHabits = memoryStore.getHabitsForHour(hour)
        val topHabit = matchingHabits.firstOrNull { it.frequency >= 2 }
        if (topHabit != null && canFire("habit_${topHabit.actionKey}", 4 * 3600_000L, nowMs)) {
            return ProactiveTrigger(
                id = "habit_${topHabit.actionKey}",
                category = "Habit",
                promptDirective = "[PROACTIVE_LIVING_CONTEXT - ZERO TOOLS] Based on episodic memory, around this hour (${hour}:00) ${settings.userName} usually does: '${topHabit.label}' (seen ${topHabit.frequency} times). Casually mention it in 1 natural sentence and ask if they want you to start it now—do not execute without their ok."
            )
        }

        return null
    }
}
