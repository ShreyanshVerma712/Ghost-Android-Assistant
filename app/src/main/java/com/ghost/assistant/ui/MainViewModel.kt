package com.ghost.assistant.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.ghost.assistant.GhostServiceLocator
import com.ghost.assistant.accessibility.GhostAccessibilityService
import com.ghost.assistant.ai.providers.ProviderConfig
import com.ghost.assistant.ai.providers.ProviderManager
import com.ghost.assistant.mascot.MascotAppearance
import com.ghost.assistant.mascot.MascotState
import com.ghost.assistant.memory.TaskHistoryEntry
import com.ghost.assistant.overlay.GhostOverlayService
import com.ghost.assistant.settings.GhostSettings
import com.ghost.assistant.settings.MascotAccent
import com.ghost.assistant.settings.MascotSize
import com.ghost.assistant.settings.PermissionHelper
import com.ghost.assistant.settings.PermissionStatus
import com.ghost.assistant.settings.ScreenshotPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ApiActionFeedback(
    val message: String,
    val isError: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    init {
        if (!GhostServiceLocator.isInitialized()) {
            GhostServiceLocator.init(application)
        }
    }

    private val settingsRepo = GhostServiceLocator.settingsRepository
    val providerManager: ProviderManager = GhostServiceLocator.providerManager
    private val customizationManager = GhostServiceLocator.mascotCustomizationManager
    private val appRegistry = GhostServiceLocator.appRegistry
    private val historyStore = GhostServiceLocator.taskHistoryStore
    private val planner = GhostServiceLocator.taskPlanner

    val settings: StateFlow<GhostSettings> = settingsRepo.settings
    val appearance: StateFlow<MascotAppearance> = customizationManager.appearance
    val providerConfigs: StateFlow<List<ProviderConfig>> = providerManager.configs
    val activeProviderId: StateFlow<String> = providerManager.activeProviderId
    val configuredCredentialIds: StateFlow<Set<String>> = providerManager.configuredCredentialIds
    val encryptedStorageAvailable: StateFlow<Boolean> = providerManager.encryptedStorageAvailable
    val overlayRunning: StateFlow<Boolean> = GhostServiceLocator.overlayRunning
    val accessibilityConnected: StateFlow<Boolean> = GhostAccessibilityService.isConnected
    val installedApps = appRegistry.apps
    val taskUiState = planner.uiState
    val agentPaused: StateFlow<Boolean> = planner.agentPaused
    val historyEntries: StateFlow<List<TaskHistoryEntry>> = historyStore.entries

    private val _permissions = MutableStateFlow(PermissionHelper.getStatus(application))
    val permissions: StateFlow<PermissionStatus> = _permissions.asStateFlow()

    private val _previewState = MutableStateFlow(MascotState.IDLE)
    val previewState: StateFlow<MascotState> = _previewState.asStateFlow()

    fun refreshPermissions() {
        _permissions.value = PermissionHelper.getStatus(getApplication())
    }

    fun cyclePreviewState() {
        val all = MascotState.entries
        val nextIdx = (all.indexOf(_previewState.value) + 1) % all.size
        _previewState.value = all[nextIdx]
    }

    fun toggleOverlay() {
        val ctx = getApplication<Application>()
        refreshPermissions()
        if (overlayRunning.value) {
            GhostOverlayService.stop(ctx)
        } else if (_permissions.value.overlayGranted) {
            GhostOverlayService.start(ctx)
        }
    }

    fun togglePauseAgent() {
        planner.togglePauseAgent()
    }

    fun stopActiveTask() {
        planner.cancelTask()
    }

    fun updateAppearance(transform: (MascotAppearance) -> MascotAppearance) {
        val prev = appearance.value
        val next = transform(prev)
        customizationManager.update { next }
        // Keep legacy GhostSettings accent/size synced for MainActivity theme
        if (next.accent != prev.accent || next.size != prev.size) {
            settingsRepo.updateSettings {
                it.copy(mascotAccent = next.accent, mascotSize = next.size)
            }
        }
    }

    fun setAccent(accent: MascotAccent) {
        updateAppearance { it.copy(accent = accent) }
    }

    fun setMascotSize(size: MascotSize) {
        updateAppearance { it.copy(size = size) }
    }

    fun setRoamingEnabled(enabled: Boolean) {
        updateAppearance { it.copy(roamingEnabled = enabled) }
        settingsRepo.updateSettings { it.copy(autoRoamingEnabled = enabled) }
    }

    fun setRoamingSpeed(speed: Float) {
        updateAppearance { it.copy(roamingSpeed = speed) }
        settingsRepo.updateSettings { it.copy(roamingSpeedMultiplier = speed) }
    }

    fun setAutoHideWhileTyping(enabled: Boolean) {
        settingsRepo.updateSettings { it.copy(autoHideWhileTyping = enabled) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        settingsRepo.updateSettings { it.copy(ttsEnabled = enabled) }
    }

    fun setHapticEnabled(enabled: Boolean) {
        settingsRepo.updateSettings { it.copy(hapticFeedbackEnabled = enabled) }
    }

    fun setShowClickIndicator(enabled: Boolean) {
        settingsRepo.updateSettings { it.copy(showClickIndicator = enabled) }
    }

    fun setScreenshotPolicy(policy: ScreenshotPolicy) {
        settingsRepo.updateSettings { it.copy(screenshotPolicy = policy) }
    }

    fun setMaxSteps(steps: Int) {
        settingsRepo.updateSettings { it.copy(maxSteps = steps) }
    }

    fun setRequireConfirmation(enabled: Boolean) {
        settingsRepo.updateSettings { it.copy(requireConfirmationForSensitive = enabled) }
    }

    fun setSaveHistory(enabled: Boolean) {
        settingsRepo.updateSettings { it.copy(saveTaskHistory = enabled) }
    }

    fun refreshInstalledApps() {
        appRegistry.refresh()
    }

    fun clearHistory() {
        historyStore.clear()
    }

    fun wipeAllData() {
        planner.cancelTask(silent = true)
        GhostOverlayService.stop(getApplication())
        providerManager.wipeAll()
        customizationManager.reset()
        settingsRepo.wipeAllData()
        historyStore.clear()
    }
}
