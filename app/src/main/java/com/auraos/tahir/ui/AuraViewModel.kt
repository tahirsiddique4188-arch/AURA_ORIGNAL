package com.auraos.tahir.ui

import android.Manifest
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.auraos.tahir.BuildConfig
import com.auraos.tahir.brain.AuraCustomSkill
import com.auraos.tahir.brain.AuraMacro
import com.auraos.tahir.brain.AuraMemoryFact
import com.auraos.tahir.brain.AuraMemoryStore
import com.auraos.tahir.brain.AuraNote
import com.auraos.tahir.brain.AuraTaskItem
import com.auraos.tahir.config.AuraConfigStore
import com.auraos.tahir.config.AuraSettings
import com.auraos.tahir.config.ModelDiscoveryClient
import com.auraos.tahir.config.ModelDiscoveryResult
import com.auraos.tahir.live.AuraLiveForegroundService
import com.auraos.tahir.live.AuraRuntimeHub
import com.auraos.tahir.live.LiveConnectionState
import com.auraos.tahir.brain.BrainSyncAgent
import com.auraos.tahir.brain.DirectDriveBrainClient
import com.auraos.tahir.brain.FirebaseBrainSync
import com.auraos.tahir.ui.components.AuraSquadPersona
import com.auraos.tahir.swarm.FirebasePcBridge
import com.auraos.tahir.swarm.SocialCreatorPipeline
import com.auraos.tahir.swarm.SocialDraftResult
import com.auraos.tahir.system.AuraScreenRecorderService
import com.auraos.tahir.system.AuraUpdater
import com.auraos.tahir.system.AuraPushNotifier
import com.auraos.tahir.system.AuraSubscriptionManager
import com.auraos.tahir.system.PushBroadcastNotice
import com.auraos.tahir.system.AuraWakeWordService
import com.auraos.tahir.system.PermissionItemStatus
import com.auraos.tahir.system.PermissionManager
import com.auraos.tahir.system.ReleaseUpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AuraViewModel(application: Application) : AndroidViewModel(application) {

    private val configStore = AuraConfigStore(application)
    private val memoryStore = AuraMemoryStore(application)

    private val _settings = MutableStateFlow(configStore.load())
    val settings: StateFlow<AuraSettings> = _settings.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionManager.inspectAll(application))
    val permissions: StateFlow<List<PermissionItemStatus>> = _permissions.asStateFlow()

    private val _discoveryState = MutableStateFlow<ModelDiscoveryResult?>(null)
    val discoveryState: StateFlow<ModelDiscoveryResult?> = _discoveryState.asStateFlow()

    private val _isTestingApi = MutableStateFlow(false)
    val isTestingApi: StateFlow<Boolean> = _isTestingApi.asStateFlow()

    private val _pushNotice = MutableStateFlow<PushBroadcastNotice?>(null)
    val pushNotice: StateFlow<PushBroadcastNotice?> = _pushNotice.asStateFlow()

    private val _updateInfo = MutableStateFlow<ReleaseUpdateInfo?>(null)
    val updateInfo: StateFlow<ReleaseUpdateInfo?> = _updateInfo.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _isDownloadingUpdate = MutableStateFlow(false)
    val isDownloadingUpdate: StateFlow<Boolean> = _isDownloadingUpdate.asStateFlow()

    private val _downloadProgress = MutableStateFlow(0f)
    val downloadProgress: StateFlow<Float> = _downloadProgress.asStateFlow()

    private val _updateActionMsg = MutableStateFlow("")
    val updateActionMsg: StateFlow<String> = _updateActionMsg.asStateFlow()

    private val _pcBridgeTestMsg = MutableStateFlow("")
    val pcBridgeTestMsg: StateFlow<String> = _pcBridgeTestMsg.asStateFlow()

    private val _workspaceBridgeTestMsg = MutableStateFlow("")
    val workspaceBridgeTestMsg: StateFlow<String> = _workspaceBridgeTestMsg.asStateFlow()

    private val _creatorActionMsg = MutableStateFlow("")
    val creatorActionMsg: StateFlow<String> = _creatorActionMsg.asStateFlow()

    val socialDraft = AuraRuntimeHub.socialDraft
    val socialStageMsg = AuraRuntimeHub.socialStageMsg
    val isRunningSocial = AuraRuntimeHub.isRunningSocial
    val liveAgentFeed = AuraRuntimeHub.liveAgentFeed
    val uiNavRequest = AuraRuntimeHub.uiNavRequest
    val agentXpBonus = AuraRuntimeHub.agentXpBonus
    val personaTransitionEvent = AuraRuntimeHub.personaTransitionEvent
    val calibrationVisible = AuraRuntimeHub.calibrationVisible

    fun clearPersonaTransition() {
        AuraRuntimeHub.clearPersonaTransition()
    }


    fun runOneClickAutoCalibrate(apiKeyInput: String) {
        val trimmedKey = apiKeyInput.trim()
        if (trimmedKey.isNotBlank() && trimmedKey != _settings.value.apiKey) {
            val updated = _settings.value.copy(apiKey = trimmedKey)
            configStore.save(updated)
            _settings.value = configStore.load()
            AuraRuntimeHub.notifySettingsChanged()
        }
        refreshPermissions()
        AuraRuntimeHub.setCalibrationVisible(true)
        val keyToUse = _settings.value.apiKey.trim()
        if (keyToUse.isNotBlank()) {
            viewModelScope.launch {
                _isTestingApi.value = true
                val res = ModelDiscoveryClient.discoverModels(keyToUse)
                _discoveryState.value = res
                if (res.ok) {
                    val cur = configStore.load()
                    val bestLive = res.liveModels.firstOrNull() ?: cur.liveModel
                    val bestSwarm = res.swarmModels.firstOrNull() ?: cur.swarmModel
                    val updated = cur.copy(
                        liveModel = bestLive,
                        swarmModel = bestSwarm,
                        autoFallback = true
                    )
                    configStore.save(updated)
                    _settings.value = configStore.load()
                    AuraRuntimeHub.notifySettingsChanged()
                }
                _isTestingApi.value = false
            }
        }
    }

    fun openCalibration() {
        AuraRuntimeHub.setCalibrationVisible(true)
    }

    fun closeCalibration() {
        AuraRuntimeHub.setCalibrationVisible(false)
    }

    fun activatePersona(persona: AuraSquadPersona) {
        val currentMode = _settings.value.avatarVisualMode.lowercase()
        val nextMode = when {
            currentMode == "orb" -> "orb"
            currentMode == "3d" && persona.isTactical3DHud -> "3d"
            currentMode == "2d" && persona.isTactical3DHud -> "auto"
            else -> currentMode.ifBlank { "auto" }
        }
        val updated = _settings.value.copy(
            soulId = persona.soulId,
            voiceName = persona.voiceName,
            avatarVisualMode = nextMode
        )
        configStore.save(updated)
        _settings.value = updated
        AuraRuntimeHub.notifySettingsChanged()
        AuraRuntimeHub.triggerPersonaTransition(persona)
        if (AuraRuntimeHub.connectionState.value == LiveConnectionState.LIVE_LISTENING ||
            AuraRuntimeHub.connectionState.value == LiveConnectionState.LIVE_SPEAKING ||
            AuraRuntimeHub.connectionState.value == LiveConnectionState.LIVE_THINKING
        ) {
            AuraLiveForegroundService.switchPersona(getApplication(), persona.soulId)
        }
    }

    fun connectDirectDriveOAuth(clientId: String, clientSecret: String = "") {
        viewModelScope.launch {
            val cleanId = clientId.trim().ifBlank { DirectDriveBrainClient.DEFAULT_CLIENT_ID }
            val cleanSecret = clientSecret.trim()
            if (cleanId != _settings.value.directDriveOAuthClientId ||
                cleanSecret != _settings.value.directDriveOAuthClientSecret
            ) {
                val updated = _settings.value.copy(
                    directDriveOAuthClientId = cleanId,
                    directDriveOAuthClientSecret = cleanSecret
                )
                configStore.save(updated)
                _settings.value = updated
            }
            _brainSyncStatus.value = "Opening Google sign-in for Drive/${DirectDriveBrainClient.BRAIN_FOLDER_NAME}..."
            val (ok, msg) = DirectDriveBrainClient.connectWithOAuthPkce(getApplication(), cleanId, cleanSecret)
            _directDriveConnected.value = DirectDriveBrainClient.isConnected(getApplication())
            _directDriveEmail.value = DirectDriveBrainClient.getConnectedEmail(getApplication())
            if (ok) {
                _brainSyncStatus.value = "Restoring & merging your encrypted Google Drive Brain..."
                val (_, mergedMsg) = BrainSyncAgent.mergeFromDriveAndSync(
                    _settings.value,
                    memoryStore,
                    getApplication()
                )
                refreshBrainData()
                _brainSyncStatus.value = "$msg · $mergedMsg"
            } else {
                _brainSyncStatus.value = msg
            }
        }
    }

    fun disconnectDirectDrive() {
        DirectDriveBrainClient.disconnect(getApplication())
        _directDriveConnected.value = false
        _directDriveEmail.value = ""
        _brainSyncStatus.value = "Disconnected Direct Google Drive."
    }

    fun syncBrainToDrive() {
        viewModelScope.launch {
            _brainSyncStatus.value = "Syncing Brain to Drive/${DirectDriveBrainClient.BRAIN_FOLDER_NAME}..."
            val msg = BrainSyncAgent.compressAndSyncIfNeeded(
                _settings.value,
                memoryStore,
                force = true,
                context = getApplication()
            )
            _brainSyncStatus.value = msg
            refreshBrainData()
        }
    }

    fun restoreBrainFromDrive() {
        viewModelScope.launch {
            _brainSyncStatus.value = "Restoring Brain from Drive/${DirectDriveBrainClient.BRAIN_FOLDER_NAME}..."
            val (_, msg) = BrainSyncAgent.restoreFromGoogleDriveIfEmpty(
                _settings.value,
                memoryStore,
                getApplication()
            )
            _brainSyncStatus.value = msg
            refreshBrainData()
        }
    }

    fun navigateToUi(panel: String, subTarget: String = "") {
        AuraRuntimeHub.requestUiNavigation(panel, subTarget)
    }
    val isRecordingScreen = AuraScreenRecorderService.isRecording
    val screenRecordStatus = AuraScreenRecorderService.statusText
    val lastRecordedVideoUri = AuraScreenRecorderService.lastVideoUri

    private val _brainSyncStatus = MutableStateFlow("")
    val brainSyncStatus: StateFlow<String> = _brainSyncStatus.asStateFlow()

    val isBrainAutoSyncing: StateFlow<Boolean> = BrainSyncAgent.isAutoSyncing

    private val _directDriveConnected = MutableStateFlow(DirectDriveBrainClient.isConnected(application))
    val directDriveConnected: StateFlow<Boolean> = _directDriveConnected.asStateFlow()

    private val _directDriveEmail = MutableStateFlow(DirectDriveBrainClient.getConnectedEmail(application))
    val directDriveEmail: StateFlow<String> = _directDriveEmail.asStateFlow()

    private val _notes = MutableStateFlow(memoryStore.getNotes())
    val notes: StateFlow<List<AuraNote>> = _notes.asStateFlow()

    private val _tasks = MutableStateFlow(memoryStore.getTasks())
    val tasks: StateFlow<List<AuraTaskItem>> = _tasks.asStateFlow()

    private val _memories = MutableStateFlow(memoryStore.getMemories())
    val memories: StateFlow<List<AuraMemoryFact>> = _memories.asStateFlow()

    private val _skills = MutableStateFlow(memoryStore.getSkills())
    val skills: StateFlow<List<AuraCustomSkill>> = _skills.asStateFlow()

    private val _macros = MutableStateFlow(memoryStore.getMacros())
    val macros: StateFlow<List<AuraMacro>> = _macros.asStateFlow()

    val connectionState = AuraRuntimeHub.connectionState
    val activeModel = AuraRuntimeHub.activeModel
    val statusMessage = AuraRuntimeHub.statusMessage
    val inputAmplitude = AuraRuntimeHub.inputAmplitude
    val outputAmplitude = AuraRuntimeHub.outputAmplitude
    val isMuted = AuraRuntimeHub.isMuted
    val isVisionActive = AuraRuntimeHub.isVisionActive
    val txAudioCount = AuraRuntimeHub.txAudioCount
    val rxAudioCount = AuraRuntimeHub.rxAudioCount
    val transcript = AuraRuntimeHub.transcript
    val swarmTasks = AuraRuntimeHub.swarmTasks

    init {
        viewModelScope.launch {
            AuraRuntimeHub.brainVersion.collect {
                refreshBrainData()
            }
        }
        viewModelScope.launch {
            AuraRuntimeHub.settingsVersion.collect {
                _settings.value = configStore.load()
            }
        }
        if (_settings.value.wakeWordEnabled && PermissionManager.hasPermission(application, Manifest.permission.RECORD_AUDIO)) {
            AuraWakeWordService.start(application)
        }
        // Mirror live automatic Drive sync status into UI
        viewModelScope.launch {
            BrainSyncAgent.liveSyncStatus.collect { liveMsg ->
                if (liveMsg.isNotBlank()) {
                    _brainSyncStatus.value = liveMsg
                }
            }
        }
        // Continuous Automatic Pull/Merge & Sync on launch whenever Google Drive is connected
        if (DirectDriveBrainClient.isConnected(application)) {
            BrainSyncAgent.autoMergeOnLaunchOrResume(application)
        }
        // Silent background update + Firebase Push Notification check on launch
        checkRemotePushAndUpdates()
    }

    fun refreshBrainData() {
        _notes.value = memoryStore.getNotes()
        _tasks.value = memoryStore.getTasks()
        _memories.value = memoryStore.getMemories()
        _skills.value = memoryStore.getSkills()
        _macros.value = memoryStore.getMacros()
    }

    fun onAppResumed() {
        val app = getApplication<Application>()
        _directDriveConnected.value = DirectDriveBrainClient.isConnected(app)
        _directDriveEmail.value = DirectDriveBrainClient.getConnectedEmail(app)
        if (_directDriveConnected.value) {
            BrainSyncAgent.autoMergeOnLaunchOrResume(app)
        }
    }

    private fun autoSyncBrainIfEnabled() {
        val current = _settings.value
        if (DirectDriveBrainClient.isConnected(getApplication())) {
            BrainSyncAgent.scheduleAutoSync(getApplication())
        }
        if (current.brainCloudSyncEnabled) {
            viewModelScope.launch {
                FirebaseBrainSync.pushBrain(current, memoryStore.exportBackupJson(), DirectDriveBrainClient.getConnectedEmail(getApplication()))
            }
        }
    }

    fun addNote(title: String, content: String) {
        if (content.isBlank()) return
        memoryStore.addNote(title, content)
        refreshBrainData()
        autoSyncBrainIfEnabled()
    }

    fun deleteNote(id: String) {
        memoryStore.deleteNote(id)
        refreshBrainData()
    }

    fun addTask(title: String) {
        if (title.isBlank()) return
        memoryStore.addTask(title)
        refreshBrainData()
        autoSyncBrainIfEnabled()
    }

    fun toggleTask(id: String) {
        memoryStore.toggleTask(id)
        refreshBrainData()
    }

    fun deleteTask(id: String) {
        memoryStore.deleteTask(id)
        refreshBrainData()
    }

    fun addMemory(fact: String) {
        if (fact.isBlank()) return
        memoryStore.addMemory(fact)
        refreshBrainData()
        autoSyncBrainIfEnabled()
    }

    fun deleteMemory(id: String) {
        memoryStore.deleteMemory(id)
        refreshBrainData()
    }

    fun addSkill(name: String, instruction: String) {
        if (name.isBlank() || instruction.isBlank()) return
        memoryStore.addSkill(name, instruction)
        refreshBrainData()
        autoSyncBrainIfEnabled()
    }

    fun toggleSkill(id: String) {
        memoryStore.toggleSkill(id)
        refreshBrainData()
    }

    fun deleteSkill(id: String) {
        memoryStore.deleteSkill(id)
        refreshBrainData()
    }

    fun refreshPermissions() {
        _permissions.value = PermissionManager.inspectAll(getApplication())
    }

    fun setOperationMode(mode: String) {
        val current = configStore.load()
        configStore.save(current.copy(operationMode = mode))
        _settings.value = configStore.load()
    }

    fun setOrbStyle(styleId: String) {
        val clean = styleId.trim().lowercase().ifBlank { "pulse_reactor" }
        val updated = _settings.value.copy(orbStyle = clean, avatarVisualMode = "orb")
        configStore.save(updated)
        _settings.value = updated
        AuraRuntimeHub.notifySettingsChanged()
    }

    fun setAvatarVisualMode(mode: String) {
        val clean = when (mode.lowercase()) {
            "2d", "3d", "orb" -> mode.lowercase()
            else -> "auto"
        }
        val current = configStore.load()
        configStore.save(current.copy(avatarVisualMode = clean))
        _settings.value = configStore.load()
    }

    fun setWakeWordEnabled(enabled: Boolean): String {
        val ctx = getApplication<Application>()
        val current = configStore.load()
        if (enabled && !PermissionManager.hasPermission(ctx, Manifest.permission.RECORD_AUDIO)) {
            configStore.save(current.copy(wakeWordEnabled = false))
            _settings.value = configStore.load()
            return "Grant Microphone permission in Permissions first to enable Wake Word."
        }
        configStore.save(current.copy(wakeWordEnabled = enabled))
        _settings.value = configStore.load()
        return if (enabled) {
            AuraWakeWordService.start(ctx)
            "Wake Word Active · Say AURA, MAYA, MAYRA, LYRA, ULTRON, JARVIS, ARGUS, or NOVA"
        } else {
            AuraWakeWordService.stop(ctx)
            "Wake Word paused."
        }
    }

    fun testPcBridge(customSettings: AuraSettings? = null) {
        viewModelScope.launch {
            _pcBridgeTestMsg.value = "Testing Firebase PC Bridge..."
            val target = customSettings ?: configStore.load()
            val (_, msg) = FirebasePcBridge.testConnection(target)
            _pcBridgeTestMsg.value = msg
        }
    }

    fun testWorkspaceBridge(customSettings: AuraSettings? = null) {
        _workspaceBridgeTestMsg.value = if (DirectDriveBrainClient.isConnected(getApplication())) {
            "Direct Google Drive Brain Connected (${DirectDriveBrainClient.getConnectedEmail(getApplication())})"
        } else {
            "Connect Google Drive in Brain tab or Settings."
        }
    }

    fun runSocialCreatorPipeline(niche: String, platform: String) {
        val st = configStore.load()
        if (niche.isNotBlank() && niche != st.creatorNiche) {
            configStore.save(st.copy(creatorNiche = niche.trim()))
            _settings.value = configStore.load()
        }
        viewModelScope.launch {
            _creatorActionMsg.value = ""
            AuraRuntimeHub.updateSocialState(true, "Launching Trend & Competitor Agents...", null)
            val (draft, msg) = SocialCreatorPipeline.generateViralPackage(niche, platform, configStore.load()) { stage ->
                AuraRuntimeHub.updateSocialState(true, stage, null)
            }
            AuraRuntimeHub.updateSocialState(false, msg, draft)
        }
    }

    fun approveSocialDraft(autoPublish: Boolean) {
        val draft = AuraRuntimeHub.socialDraft.value ?: return
        val st = configStore.load()
        viewModelScope.launch {
            // Always save to local Neural Brain Notes first
            memoryStore.addNote("[${draft.platform}] ${draft.viralTopic}", draft.toDocumentBody())
            refreshBrainData()
            autoSyncBrainIfEnabled()

            val cloudNote = "Saved to Encrypted Neural Brain Notes."

            if (autoPublish) {
                val publishGoal = "Open ${draft.platform} and prepare a new post with caption: ${draft.caption} ${draft.hashtags}"
                dispatchManualSwarm(publishGoal)
                _creatorActionMsg.value = "Approved! $cloudNote Swarm Auto-Publish dispatched."
            } else {
                _creatorActionMsg.value = "Approved! $cloudNote"
            }
        }
    }

    fun dismissSocialDraft() {
        AuraRuntimeHub.clearSocialDraft()
        _creatorActionMsg.value = ""
    }

    fun saveSettings(updated: AuraSettings) {
        val prevSoul = _settings.value.soulId
        val finalSettings = if (updated.soulId != prevSoul) {
            // HARD PERSONA TONE ISOLATION on UI persona switch
            val cleanMood = when (updated.soulId) {
                "tactical_ultron", "tactical_jarvis", "tactical_argus" -> "focused"
                "life_partner", "mayra_gf" -> "affectionate_partner"
                "caring_companion" -> "caring"
                "smart_friend" -> "friendly"
                else -> "friendly"
            }
            updated.copy(moodId = cleanMood)
        } else updated
        configStore.save(finalSettings)
        val reloaded = configStore.load()
        _settings.value = reloaded
        val ctx = getApplication<Application>()
        if (reloaded.wakeWordEnabled && PermissionManager.hasPermission(ctx, Manifest.permission.RECORD_AUDIO)) {
            AuraWakeWordService.start(ctx)
        } else {
            AuraWakeWordService.stop(ctx)
        }
    }

    fun testAndDiscoverModels(apiKey: String) {
        viewModelScope.launch {
            _isTestingApi.value = true
            _discoveryState.value = ModelDiscoveryClient.discoverModels(apiKey)
            _isTestingApi.value = false
        }
    }

    fun toggleLiveCore(onNeedMicPermission: () -> Unit, onNeedApiKey: () -> Unit) {
        val ctx = getApplication<Application>()
        val state = connectionState.value

        if (state == LiveConnectionState.LIVE_LISTENING ||
            state == LiveConnectionState.LIVE_THINKING ||
            state == LiveConnectionState.LIVE_SPEAKING ||
            state == LiveConnectionState.CONNECTING
        ) {
            AuraLiveForegroundService.stopLive(ctx)
            return
        }

        val currentSettings = configStore.load()
        _settings.value = currentSettings
        if (com.auraos.tahir.config.GeminiKeyPool.activeKey(currentSettings).isBlank()) {
            onNeedApiKey()
            return
        }
        if (!PermissionManager.hasPermission(ctx, Manifest.permission.RECORD_AUDIO)) {
            onNeedMicPermission()
            return
        }
        AuraLiveForegroundService.startLive(ctx)
        if (com.auraos.tahir.ui.screens.AuraOnboardingPrefs.isPendingFirstCalibration(ctx)) {
            com.auraos.tahir.ui.screens.AuraOnboardingPrefs.setPendingFirstCalibration(ctx, false)
            AuraRuntimeHub.setCalibrationVisible(true)
        }
    }

    fun toggleMute() {
        AuraLiveForegroundService.toggleMute(getApplication())
    }

    fun toggleVision(onNeedCameraPermission: () -> Unit) {
        val ctx = getApplication<Application>()
        if (!PermissionManager.hasPermission(ctx, Manifest.permission.CAMERA)) {
            onNeedCameraPermission()
            return
        }
        AuraLiveForegroundService.toggleVision(ctx)
    }

    fun sendQuickText(text: String) {
        AuraLiveForegroundService.sendText(getApplication(), text)
    }

    fun checkForAppUpdate(repoInput: String, tokenInput: String = _settings.value.updateReleaseToken) {
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            _updateActionMsg.value = ""
            _updateInfo.value = AuraUpdater.checkForUpdate(getApplication(), repoInput, ignoreDismissed = true, releaseToken = tokenInput)
            _isCheckingUpdate.value = false
        }
    }

    fun installAvailableUpdate() {
        val info = _updateInfo.value ?: return
        if (!info.available) return
        viewModelScope.launch {
            _isDownloadingUpdate.value = true
            _downloadProgress.value = 0f
            val (_, msg) = AuraUpdater.downloadAndInstallApk(
                context = getApplication(),
                update = info,
                onProgress = { prog -> _downloadProgress.value = prog },
                releaseToken = _settings.value.updateReleaseToken
            )
            _updateActionMsg.value = msg
            _isDownloadingUpdate.value = false
        }
    }


    fun addMacro(name: String, goalPrompt: String) {
        if (name.isBlank() || goalPrompt.isBlank()) return
        memoryStore.addMacro(name, goalPrompt)
        refreshBrainData()
    }

    fun deleteMacro(id: String) {
        memoryStore.deleteMacro(id)
        refreshBrainData()
    }

    fun dispatchManualSwarm(goal: String) {
        if (goal.isBlank()) return
        AuraLiveForegroundService.dispatchManualSwarm(getApplication(), goal)
    }

    fun testBrainCloud(customSettings: AuraSettings? = null) {
        viewModelScope.launch {
            _brainSyncStatus.value = "Testing Neural Brain Cloud..."
            val (_, msg) = FirebaseBrainSync.testConnection(customSettings ?: configStore.load())
            _brainSyncStatus.value = msg
        }
    }

    fun pushBrainToCloud(customSettings: AuraSettings? = null) {
        viewModelScope.launch {
            _brainSyncStatus.value = "Syncing to Firebase Cloud..."
            val (_, msg) = FirebaseBrainSync.pushBrain(customSettings ?: configStore.load(), memoryStore.exportBackupJson())
            _brainSyncStatus.value = msg
        }
    }

    fun pullBrainFromCloud(customSettings: AuraSettings? = null) {
        viewModelScope.launch {
            _brainSyncStatus.value = "Pulling from Firebase Cloud..."
            val (ok, payload) = FirebaseBrainSync.pullBrain(customSettings ?: configStore.load())
            if (ok) {
                val (impOk, impMsg) = memoryStore.importBackupJson(payload)
                if (impOk) refreshBrainData()
                _brainSyncStatus.value = impMsg
            } else {
                _brainSyncStatus.value = payload
            }
        }
    }

    fun exportBackupJson(): String = memoryStore.exportBackupJson()

    fun importBackupJson(json: String): Pair<Boolean, String> {
        val res = memoryStore.importBackupJson(json)
        if (res.first) refreshBrainData()
        return res
    }

    fun startScreenRecording() {
        AuraScreenRecorderService.requestStartRecording(getApplication())
        AuraRuntimeHub.pushAgentActivity("Screen Recorder · Starting screen video capture")
    }

    fun stopScreenRecording() {
        AuraScreenRecorderService.stopRecording(getApplication())
        AuraRuntimeHub.pushAgentActivity("Screen Recorder · Saved MP4 to Movies/AURA_OS")
    }

    fun publishRecordedVideo(platform: String, caption: String) {
        val (_, msg) = AuraScreenRecorderService.shareLatestVideoToPlatform(getApplication(), platform, caption)
        _creatorActionMsg.value = msg
        AuraRuntimeHub.pushAgentActivity("YouTube Studio · $msg")
    }

    fun runAutonomousSetup(target: String) {
        dispatchManualSwarm("Open https://console.firebase.google.com in Chrome and help set up a Realtime Database URL for AURA PC Bridge.")
        AuraRuntimeHub.pushAgentActivity("Setup Architect · Auto-setting up Firebase PC Bridge")
    }

    fun syncNowToDrive() = syncBrainToDrive()

    fun restoreFromDrive() = restoreBrainFromDrive()

    fun dismissPushNotice() {
        _pushNotice.value = null
    }

    @Volatile
    private var lastAutoUpdateCheckMs: Long = 0L

    fun checkRemotePushAndUpdates(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && (now - lastAutoUpdateCheckMs) < 15 * 60_000L) return
        lastAutoUpdateCheckMs = now
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val cfg = AuraSubscriptionManager.fetchRemoteConfig()
                val notice = AuraPushNotifier.checkAndNotifyFromConfig(getApplication(), cfg)
                if (notice != null) {
                    _pushNotice.value = notice
                }
                val res = AuraUpdater.checkForUpdate(
                    getApplication(),
                    _settings.value.updateRepo.ifBlank { BuildConfig.UPDATE_REPO },
                    ignoreDismissed = force,
                    releaseToken = _settings.value.updateReleaseToken
                )
                if (res.available) {
                    _updateInfo.value = res
                } else {
                    _updateInfo.value = null
                }
            }
        }
    }

    fun completeOnboardingAndCalibrate(language: String, userName: String) {
        val ctx = getApplication<Application>()
        val cur = configStore.load()
        val updated = cur.copy(
            preferredLanguage = language.ifBlank { "Bengali" },
            userName = userName.ifBlank { cur.userName },
            soulId = "tactical_ultron",
            voiceName = "Orus",
            moodId = "focused",
            voiceFilter = "ultron_metallic"
        )
        configStore.save(updated)
        _settings.value = configStore.load()
        // Open full AURA OS with ULTRON selected; first Mic tap triggers Gemini Live calibration
        com.auraos.tahir.ui.screens.AuraOnboardingPrefs.setPendingFirstCalibration(ctx, true)
        AuraRuntimeHub.setCalibrationVisible(false)
    }

    fun cancelAllSwarmTasks() {
        AuraLiveForegroundService.cancelSwarm(getApplication())
    }
}
