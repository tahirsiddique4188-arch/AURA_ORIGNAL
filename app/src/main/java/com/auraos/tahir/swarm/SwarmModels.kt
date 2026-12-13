package com.auraos.tahir.swarm

enum class SwarmTaskStatus {
    QUEUED,
    PLANNING,
    EXECUTING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class SwarmStepLog(
    val stepNumber: Int,
    val action: String,
    val detail: String,
    val succeeded: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

data class SwarmTaskState(
    val taskId: String,
    val goal: String,
    val status: SwarmTaskStatus = SwarmTaskStatus.QUEUED,
    val activeSubAgent: String = "Master Gemini",
    val steps: List<SwarmStepLog> = emptyList(),
    val finalSummary: String = ""
)

data class SwarmAgentProfile(
    val id: String,
    val name: String,
    val role: String,
    val badge: String,
    val sampleGoal: String,
    val codename: String = name,
    val department: String = "Ops Bay",
    val defaultZone: String = "office",
    val baseXp: Int = 25,
    val universalPower: Boolean = true
)

object SwarmAgentRegistry {
    val ALL_AGENTS = listOf(
        SwarmAgentProfile("ui_navigator", "UI Navigator", "Screen & App Control", "Active", "Open WhatsApp and scroll recent chats", "Nova", "Ops & PC Bay", "office", 42),
        SwarmAgentProfile("comms_agent", "Comms Agent", "Calls, SMS & Replies", "Ready", "Check unread notifications and summarize", "Aria", "Gurukul School", "school", 38),
        SwarmAgentProfile("pc_commander", "PC Commander", "Windows & PowerShell", "Firebase", "Open Chrome on my Windows PC", "Rex", "Ops & PC Bay", "office", 44),
        SwarmAgentProfile("vision_sense", "Vision Sense", "Screen & Camera OCR", "Ready", "Read what is currently on my screen", "Iris", "Playground Park", "playground", 31),
        SwarmAgentProfile("web_research", "Web Research", "Live Search & Synthesis", "Ready", "Search latest AI news and summarize", "Sage", "Studio & Creator", "office", 41),
        SwarmAgentProfile("file_media", "File & Media", "Files, Notes & Player", "Ready", "Play my favorite relaxing music", "Milo", "Swimming Pool", "pool", 29),
        SwarmAgentProfile("scheduler", "Scheduler & Alarms", "Reminders & Calendar", "Ready", "Set an alarm for 7:00 AM tomorrow", "Chrono", "Gurukul School", "school", 34),
        SwarmAgentProfile("system_guard", "System Guardian", "Wi-Fi, DND & Battery", "Ready", "Check battery level and toggle Wi-Fi", "Titan", "Kavach Shield", "vault", 39),
        SwarmAgentProfile("workspace_agent", "Workspace Ops", "Gmail, Sheets, Docs & Drive", "Cloud", "Read my latest Gmail inbox and summarize", "Vance", "Ops & PC Bay", "office", 63),
        SwarmAgentProfile("youtube_agent", "YouTube Studio", "Channel Stats & Publishing", "Creator", "Check my YouTube channel stats and latest videos", "Blaze", "Studio & Creator", "office", 49),
        SwarmAgentProfile("screen_recorder", "Screen Recorder", "Self-Record & Auto-Post", "Media", "Record my screen and prepare a YouTube Short", "Kira", "Studio & Creator", "office", 36),
        SwarmAgentProfile("setup_architect", "Setup Architect", "Auto-Config Apps Script & PC", "Auto", "Help set up Google Workspace Apps Script automatically", "Foxy", "Ops & PC Bay", "office", 58),
        SwarmAgentProfile("screen_vision_guide", "Page Vision Guide", "Visual Screen Reader & Help", "Vision", "Look at my current screen and explain what to do next", "Lumina", "Gurukul School", "school", 35),
        SwarmAgentProfile("social_publisher", "Auto Publisher", "Reels, Shorts & Captions", "Viral", "Generate viral caption & hashtags and publish my latest video", "Spark", "Studio & Creator", "office", 46),
        SwarmAgentProfile("memory_keeper", "Long-Term Brain", "Cross-Session Memory Sync", "Brain", "Remember my project details and summarize past chats", "Oracle", "Gurukul Teacher", "school", 52),
        SwarmAgentProfile("key_guardian", "API Key Rotator", "Unlimited Multi-Key Failover", "Shield", "Rotate Gemini API keys automatically on rate limits", "Cipher", "Kavach Vault", "vault", 40),
        SwarmAgentProfile("brain_sync_agent", "Brain Sync Agent", "Auto-Compress & Google Drive Cloud", "Cloud", "Compress recent chats and sync AURA Brain to Google Drive", "Cloudy", "Kavach Vault", "vault", 55)
    )

    fun resolveAgentByNameOrId(query: String): SwarmAgentProfile? {
        val q = query.trim().lowercase()
        if (q.isBlank()) return null
        return ALL_AGENTS.firstOrNull {
            it.codename.lowercase() == q ||
                it.id.lowercase() == q ||
                it.name.lowercase().contains(q)
        }
    }

    fun resolveAgentId(goalOrAction: String, isPcMode: Boolean = false): String {
        val text = goalOrAction.lowercase()
        ALL_AGENTS.firstOrNull { text.contains(it.codename.lowercase()) }?.let { return it.id }
        return when {
            isPcMode || text.contains("pc") || text.contains("laptop") || text.contains("windows") || text.contains("powershell") -> "pc_commander"
            text.contains("whatsapp") || text.contains("sms") || text.contains("call") || text.contains("message") || text.contains("reply") || text.contains("mail") -> "comms_agent"
            text.contains("camera") || text.contains("vision") || text.contains("read screen") || text.contains("ocr") || text.contains("look") -> "vision_sense"
            text.contains("record") || text.contains("screen video") || text.contains("publish") || text.contains("reel") -> "screen_recorder"
            text.contains("setup") || text.contains("apps script") || text.contains("firebase") || text.contains("config") -> "setup_architect"
            text.contains("youtube") || text.contains("channel") || text.contains("shorts") -> "youtube_agent"
            text.contains("gmail") || text.contains("sheet") || text.contains("docs") || text.contains("drive") || text.contains("workspace") -> "workspace_agent"
            text.contains("search") || text.contains("google") || text.contains("web") || text.contains("browse") -> "web_research"
            text.contains("alarm") || text.contains("timer") || text.contains("remind") || text.contains("calendar") || text.contains("schedule") -> "scheduler"
            text.contains("wifi") || text.contains("bluetooth") || text.contains("flashlight") || text.contains("torch") || text.contains("dnd") || text.contains("battery") || text.contains("brightness") -> "system_guard"
            text.contains("sync") || text.contains("cloud brain") || text.contains("backup") -> "brain_sync_agent"
            text.contains("file") || text.contains("note") || text.contains("music") || text.contains("song") || text.contains("play") || text.contains("pdf") -> "file_media"
            else -> "ui_navigator"
        }
    }
}
