package com.ghost.assistant

import android.content.Context
import com.ghost.assistant.ai.GeminiApiClient
import com.ghost.assistant.ai.providers.ProviderManager
import com.ghost.assistant.apps.AppRegistry
import com.ghost.assistant.executor.ActionExecutor
import com.ghost.assistant.executor.SafetyGuard
import com.ghost.assistant.mascot.MascotCustomizationManager
import com.ghost.assistant.memory.TaskHistoryStore
import com.ghost.assistant.overlay.MascotMenuManager
import com.ghost.assistant.planner.TaskPlanner
import com.ghost.assistant.screen.ScreenUnderstandingEngine
import com.ghost.assistant.settings.SecureCredentialManager
import com.ghost.assistant.settings.SecureSettingsRepository
import com.ghost.assistant.ui.overlay.DynamicUIManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight dependency container shared across MainActivity, GhostOverlayService,
 * and GhostAccessibilityService.
 */
object GhostServiceLocator {
    private lateinit var appContext: Context

    lateinit var settingsRepository: SecureSettingsRepository
        private set
    lateinit var credentialManager: SecureCredentialManager
        private set
    lateinit var providerManager: ProviderManager
        private set
    lateinit var mascotCustomizationManager: MascotCustomizationManager
        private set
    lateinit var mascotMenuManager: MascotMenuManager
        private set
    lateinit var dynamicUIManager: DynamicUIManager
        private set
    lateinit var taskHistoryStore: TaskHistoryStore
        private set
    lateinit var appRegistry: AppRegistry
        private set
    lateinit var screenUnderstandingEngine: ScreenUnderstandingEngine
        private set
    lateinit var geminiApiClient: GeminiApiClient
        private set
    lateinit var safetyGuard: SafetyGuard
        private set
    lateinit var actionExecutor: ActionExecutor
        private set
    lateinit var taskPlanner: TaskPlanner
        private set

    private val _overlayRunning = MutableStateFlow(false)
    val overlayRunning: StateFlow<Boolean> = _overlayRunning.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext

        settingsRepository = SecureSettingsRepository(appContext)
        credentialManager = SecureCredentialManager(appContext)
        geminiApiClient = GeminiApiClient()
        providerManager = ProviderManager(
            context = appContext,
            credentialManager = credentialManager,
            geminiApiClient = geminiApiClient
        )
        mascotCustomizationManager = MascotCustomizationManager(appContext)
        mascotMenuManager = MascotMenuManager()
        dynamicUIManager = DynamicUIManager()

        taskHistoryStore = TaskHistoryStore(appContext)
        appRegistry = AppRegistry(appContext)
        screenUnderstandingEngine = ScreenUnderstandingEngine()
        safetyGuard = SafetyGuard()
        actionExecutor = ActionExecutor(
            appRegistry = appRegistry,
            screenUnderstandingEngine = screenUnderstandingEngine
        )
        taskPlanner = TaskPlanner(
            settingsRepository = settingsRepository,
            providerManager = providerManager,
            appRegistry = appRegistry,
            screenUnderstandingEngine = screenUnderstandingEngine,
            actionExecutor = actionExecutor,
            safetyGuard = safetyGuard,
            taskHistoryStore = taskHistoryStore
        )
    }

    fun setOverlayRunning(running: Boolean) {
        _overlayRunning.value = running
    }

    fun isInitialized(): Boolean = ::appContext.isInitialized
}
