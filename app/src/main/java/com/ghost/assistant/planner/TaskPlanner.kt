package com.ghost.assistant.planner

import com.ghost.assistant.accessibility.GhostAccessibilityService
import com.ghost.assistant.ai.AgentActionType
import com.ghost.assistant.ai.GeminiPrompts
import com.ghost.assistant.ai.GeminiResult
import com.ghost.assistant.ai.providers.ProviderManager
import com.ghost.assistant.apps.AppRegistry
import com.ghost.assistant.executor.ActionExecutor
import com.ghost.assistant.executor.SafetyGuard
import com.ghost.assistant.mascot.MascotState
import com.ghost.assistant.memory.StepOutcome
import com.ghost.assistant.memory.TaskHistoryEntry
import com.ghost.assistant.memory.TaskHistoryStore
import com.ghost.assistant.memory.TaskMemory
import com.ghost.assistant.memory.TaskStatus
import com.ghost.assistant.memory.TaskStepRecord
import com.ghost.assistant.screen.ScreenUnderstandingEngine
import com.ghost.assistant.settings.SecureSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class PendingConfirmation(
    val actionDescription: String,
    val reason: String,
    val riskBadge: String = "Safety Check"
)

data class ConversationMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val isError: Boolean = false
)

data class TaskUiState(
    val mascotState: MascotState = MascotState.IDLE,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val statusMessage: String = "Ready when you are.",
    val currentInstruction: String = "",
    val stepNumber: Int = 0,
    val maxSteps: Int = 15,
    val activeProviderName: String = "Google Gemini",
    val activeModelId: String = "",
    val lastSpokenReply: String = "",
    val conversationLog: List<ConversationMessage> = emptyList(),
    val recentSteps: List<TaskStepRecord> = emptyList(),
    val pendingConfirmation: PendingConfirmation? = null,
    val lastError: String? = null
)

/**
 * Autonomous ReAct task-execution loop powered by ProviderManager (supports
 * live switching between Gemini, OpenRouter, OpenAI, Claude, and Custom APIs).
 * Includes pause/resume, retry, loop detection, and sensitive-action gates.
 */
class TaskPlanner(
    private val settingsRepository: SecureSettingsRepository,
    private val providerManager: ProviderManager,
    private val appRegistry: AppRegistry,
    private val screenUnderstandingEngine: ScreenUnderstandingEngine,
    private val actionExecutor: ActionExecutor,
    private val safetyGuard: SafetyGuard,
    private val taskHistoryStore: TaskHistoryStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(
        TaskUiState(
            activeProviderName = providerManager.getActiveConfig().displayName,
            activeModelId = providerManager.getActiveConfig().activeModelId
        )
    )
    val uiState: StateFlow<TaskUiState> = _uiState.asStateFlow()

    private val _agentPaused = MutableStateFlow(false)
    val agentPaused: StateFlow<Boolean> = _agentPaused.asStateFlow()

    private var activeJob: Job? = null
    private var confirmationDeferred: CompletableDeferred<Boolean>? = null
    private var pauseGate: CompletableDeferred<Unit>? = null
    private var currentMemory: TaskMemory? = null
    private var lastInstruction: String = ""

    var onSetOverlayTemporarilyHidden: ((hidden: Boolean) -> Unit)? = null
    var onShowClickIndicator: ((x: Float, y: Float) -> Unit)? = null
    var onSpeakReply: ((text: String) -> Unit)? = null

    fun setListeningState(listening: Boolean) {
        if (_uiState.value.isRunning) return
        val baseState = if (_agentPaused.value) MascotState.PAUSED else MascotState.IDLE
        _uiState.value = _uiState.value.copy(
            mascotState = if (listening) MascotState.LISTENING else baseState,
            statusMessage = when {
                listening -> "Listening..."
                _agentPaused.value -> "Agent is paused."
                else -> "Ready when you are."
            }
        )
    }

    fun togglePauseAgent() {
        if (_agentPaused.value) resumeAgent() else pauseAgent()
    }

    fun pauseAgent() {
        _agentPaused.value = true
        if (_uiState.value.isRunning) {
            if (pauseGate == null || pauseGate?.isCompleted == true) {
                pauseGate = CompletableDeferred()
            }
            _uiState.value = _uiState.value.copy(
                isPaused = true,
                mascotState = MascotState.PAUSED,
                statusMessage = "Paused at step ${_uiState.value.stepNumber}. Tap Resume to continue."
            )
        } else {
            _uiState.value = _uiState.value.copy(
                isPaused = true,
                mascotState = MascotState.PAUSED,
                statusMessage = "Agent paused. Resume from the menu anytime."
            )
        }
    }

    fun resumeAgent() {
        _agentPaused.value = false
        pauseGate?.complete(Unit)
        pauseGate = null
        _uiState.value = _uiState.value.copy(
            isPaused = false,
            mascotState = if (_uiState.value.isRunning) MascotState.THINKING else MascotState.IDLE,
            statusMessage = if (_uiState.value.isRunning) "Resuming task..." else "Agent resumed and ready."
        )
    }

    fun retryLastTask() {
        val prev = lastInstruction.trim()
        if (prev.isNotEmpty()) {
            startTask(prev)
        }
    }

    fun startTask(instruction: String) {
        val cleaned = instruction.trim()
        if (cleaned.isEmpty()) return
        lastInstruction = cleaned

        if (_agentPaused.value) {
            resumeAgent()
        }

        val service = GhostAccessibilityService.instance
        if (service == null) {
            reportImmediateError("Enable GHOST's Accessibility Service in Settings so I can see and tap the screen.")
            return
        }

        val settings = settingsRepository.settings.value
        val fastCmd = FastCommandRouter.tryParseCommand(cleaned)
        if (fastCmd != null && tryRunFastCommand(cleaned, fastCmd, service, settings.maxSteps)) {
            return
        }

        val activeConfig = providerManager.getActiveConfig()
        if (!providerManager.hasActiveApiKey()) {
            reportImmediateError("Add your ${activeConfig.displayName} API key in AI Providers first.")
            return
        }

        cancelTask(silent = true)

        val memory = TaskMemory(
            taskId = UUID.randomUUID().toString(),
            originalInstruction = cleaned
        )
        currentMemory = memory
        val appsVisited = linkedSetOf<String>()

        val existingLog = (_uiState.value.conversationLog + ConversationMessage(isUser = true, text = cleaned)).takeLast(12)
        _uiState.value = TaskUiState(
            mascotState = MascotState.WORKING,
            isRunning = true,
            isPaused = false,
            statusMessage = "Working (${activeConfig.displayName})...",
            currentInstruction = cleaned,
            stepNumber = 0,
            maxSteps = settings.maxSteps,
            activeProviderName = activeConfig.displayName,
            activeModelId = activeConfig.activeModelId,
            conversationLog = existingLog,
            recentSteps = emptyList()
        )

        activeJob = scope.launch {
            var finalStatus = TaskStatus.FAILED
            var finalSummary = "Task ended unexpectedly."
            val cachedAppsSummary = appRegistry.formatForPrompt(cleaned)

            try {
                for (step in 1..settings.maxSteps) {
                    // Honor Pause Agent immediately before each step.
                    awaitIfPaused()

                    val stepConfig = providerManager.getActiveConfig()
                    val liveService = GhostAccessibilityService.instance
                        ?: throw IllegalStateException("Accessibility Service disconnected.")

                    _uiState.value = _uiState.value.copy(
                        mascotState = MascotState.WORKING,
                        stepNumber = step,
                        activeProviderName = stepConfig.displayName,
                        activeModelId = stepConfig.activeModelId,
                        statusMessage = "Step $step/${settings.maxSteps}..."
                    )

                    // 1. Capture Accessibility UI snapshot.
                    var snapshot = liveService.captureNodeSnapshot()
                    if (snapshot.packageName.isNotBlank()) {
                        memory.currentPackage = snapshot.packageName
                        memory.currentAppLabel = appRegistry.getAppLabel(snapshot.packageName)
                        appsVisited.add(memory.currentAppLabel.ifBlank { snapshot.packageName })
                    }

                    // 2. Capture screenshot according to policy (suppressed on password fields).
                    val needsScreenshot = screenUnderstandingEngine.shouldCaptureScreenshot(
                        policy = settings.screenshotPolicy,
                        snapshot = snapshot,
                        explicitlyRequested = memory.forceScreenshotNextStep,
                        stagnantSteps = memory.stagnantCount()
                    )
                    memory.forceScreenshotNextStep = false

                    if (needsScreenshot) {
                        _uiState.value = _uiState.value.copy(statusMessage = "Looking closely at screen...")
                        val b64 = captureScreenshotSafely(liveService)
                        if (b64 != null) {
                            snapshot = snapshot.copy(screenshotBase64 = b64)
                        }
                    }

                    val hash = screenUnderstandingEngine.computeScreenHash(snapshot)
                    snapshot = snapshot.copy(screenHash = hash)
                    screenUnderstandingEngine.updateSnapshot(snapshot)

                    // 3. Abort gracefully if stuck in a loop.
                    if (memory.isLikelyStuck()) {
                        finalStatus = TaskStatus.FAILED
                        finalSummary = "Stopped to avoid a loop — the screen did not respond to repeated attempts."
                        break
                    }

                    // 4. Ask active AI provider for the next structured action (no thinking delay state).
                    awaitIfPaused()
                    val currentProvider = providerManager.getActiveConfig()
                    _uiState.value = _uiState.value.copy(
                        mascotState = MascotState.WORKING,
                        activeProviderName = currentProvider.displayName,
                        activeModelId = currentProvider.activeModelId,
                        statusMessage = "Acting (${currentProvider.displayName})..."
                    )
                    val prompt = GeminiPrompts.buildUserPrompt(
                        memorySummary = memory.buildPromptSummary(),
                        screenDescription = snapshot.buildPromptDescription(),
                        installedAppsSummary = cachedAppsSummary,
                        stepNumber = step,
                        maxSteps = settings.maxSteps
                    )

                    val decisionResult = providerManager.decideNextAction(
                        userPrompt = prompt,
                        screenshotBase64 = snapshot.screenshotBase64,
                        screenshotMimeType = snapshot.screenshotMimeType
                    )

                    val decision = when (decisionResult) {
                        is GeminiResult.Success -> decisionResult.data
                        is GeminiResult.Error -> {
                            finalStatus = TaskStatus.FAILED
                            finalSummary = decisionResult.message
                            break
                        }
                    }

                    if (decision.goalSummary.isNotBlank()) memory.goalSummary = decision.goalSummary
                    if (decision.remainingPlan.isNotEmpty()) memory.remainingPlan = decision.remainingPlan
                    memory.latestThought = decision.thought

                    val action = decision.action
                    val signature = action.signature()

                    when (action.type) {
                        AgentActionType.DONE -> {
                            val reply = decision.spokenReply?.takeIf { it.isNotBlank() }
                                ?: action.description.ifBlank { "All done!" }
                            finalStatus = TaskStatus.COMPLETED
                            finalSummary = reply
                            memory.recordStep(
                                TaskStepRecord(
                                    stepNumber = step,
                                    timestampMs = System.currentTimeMillis(),
                                    actionType = action.type.name,
                                    description = action.description.ifBlank { "Completed goal" },
                                    actionSignature = signature,
                                    outcome = StepOutcome.SUCCESS,
                                    detail = reply,
                                    screenHash = hash,
                                    activePackage = snapshot.packageName
                                )
                            )
                            break
                        }

                        AgentActionType.FAIL -> {
                            finalStatus = TaskStatus.FAILED
                            finalSummary = decision.spokenReply?.takeIf { it.isNotBlank() }
                                ?: action.description.ifBlank { "I could not complete this task." }
                            break
                        }

                        AgentActionType.ASK_USER -> {
                            val question = decision.spokenReply?.takeIf { it.isNotBlank() }
                                ?: action.description.ifBlank { "I need your input to continue." }
                            finalStatus = TaskStatus.FAILED
                            finalSummary = question
                            break
                        }

                        else -> Unit
                    }

                    if (memory.repeatCountFor(signature, hash) >= 2) {
                        memory.recordStep(
                            TaskStepRecord(
                                stepNumber = step,
                                timestampMs = System.currentTimeMillis(),
                                actionType = action.type.name,
                                description = action.description,
                                actionSignature = signature,
                                outcome = StepOutcome.SKIPPED,
                                detail = "Blocked duplicate action on unchanged screen; try a different strategy.",
                                screenHash = hash,
                                activePackage = snapshot.packageName
                            )
                        )
                        memory.forceScreenshotNextStep = true
                        continue
                    }

                    val targetElem = action.elementId?.let { snapshot.findElementById(it) }
                    val safety = safetyGuard.evaluate(
                        action = action,
                        targetElement = targetElem,
                        snapshot = snapshot,
                        requireConfirmation = settings.requireConfirmationForSensitive
                    )
                    if (safety.blocked) {
                        finalStatus = TaskStatus.FAILED
                        finalSummary = safety.reason
                        break
                    }
                    if (safety.requiresConfirmation) {
                        val approved = requestUserConfirmation(
                            PendingConfirmation(
                                actionDescription = action.description.ifBlank { action.type.name },
                                reason = safety.reason
                            )
                        )
                        if (!approved) {
                            finalStatus = TaskStatus.CANCELLED
                            finalSummary = "Cancelled before sensitive action: ${action.description}"
                            break
                        }
                    }

                    awaitIfPaused()
                    _uiState.value = _uiState.value.copy(
                        mascotState = MascotState.WORKING,
                        statusMessage = action.description.ifBlank { "Executing ${action.type.name}..." },
                        pendingConfirmation = null
                    )

                    val execResult = actionExecutor.execute(
                        action = action,
                        snapshot = snapshot,
                        service = liveService,
                        onShowClickIndicator = { x, y ->
                            if (settingsRepository.settings.value.showClickIndicator) {
                                onShowClickIndicator?.invoke(x, y)
                            }
                        }
                    )

                    if (execResult.requestScreenshotNext) {
                        memory.forceScreenshotNextStep = true
                    }

                    memory.recordStep(
                        TaskStepRecord(
                            stepNumber = step,
                            timestampMs = System.currentTimeMillis(),
                            actionType = action.type.name,
                            description = action.description.ifBlank { action.type.name },
                            actionSignature = signature,
                            outcome = if (execResult.succeeded) StepOutcome.SUCCESS else StepOutcome.FAILED,
                            detail = execResult.detail,
                            screenHash = hash,
                            activePackage = snapshot.packageName
                        )
                    )
                    _uiState.value = _uiState.value.copy(recentSteps = memory.steps)

                    liveService.waitForUiSettle()
                }

                if (memory.steps.size >= settings.maxSteps && finalStatus == TaskStatus.FAILED &&
                    finalSummary == "Task ended unexpectedly."
                ) {
                    finalSummary = "Reached the maximum limit of ${settings.maxSteps} steps before finishing."
                }
            } catch (ce: CancellationException) {
                finalStatus = TaskStatus.CANCELLED
                finalSummary = "Task stopped by user."
                throw ce
            } catch (t: Throwable) {
                finalStatus = TaskStatus.FAILED
                finalSummary = t.message ?: "Unexpected error during task execution."
            } finally {
                confirmationDeferred = null
                pauseGate = null
                onSetOverlayTemporarilyHidden?.invoke(false)

                if (settingsRepository.settings.value.saveTaskHistory) {
                    taskHistoryStore.addEntry(
                        TaskHistoryEntry(
                            id = memory.taskId,
                            instruction = memory.originalInstruction,
                            status = finalStatus,
                            summary = finalSummary,
                            stepCount = memory.steps.size,
                            startedAtMs = memory.startedAtMs,
                            finishedAtMs = System.currentTimeMillis(),
                            appsVisited = appsVisited.toList()
                        )
                    )
                }

                val endMascotState = when (finalStatus) {
                    TaskStatus.COMPLETED -> MascotState.SUCCESS
                    TaskStatus.FAILED -> MascotState.ERROR
                    TaskStatus.CANCELLED -> if (_agentPaused.value) MascotState.PAUSED else MascotState.IDLE
                }

                val updatedLog = (_uiState.value.conversationLog + ConversationMessage(
                    isUser = false,
                    text = finalSummary,
                    isError = finalStatus == TaskStatus.FAILED
                )).takeLast(12)
                _uiState.value = _uiState.value.copy(
                    mascotState = endMascotState,
                    isRunning = false,
                    isPaused = _agentPaused.value,
                    statusMessage = finalSummary,
                    lastSpokenReply = finalSummary,
                    conversationLog = updatedLog,
                    pendingConfirmation = null,
                    recentSteps = memory.steps,
                    lastError = if (finalStatus == TaskStatus.FAILED) finalSummary else null
                )

                if (settingsRepository.settings.value.ttsEnabled && finalStatus != TaskStatus.CANCELLED) {
                    onSpeakReply?.invoke(finalSummary)
                }

                scope.launch {
                    delay(3600L)
                    if (!_uiState.value.isRunning && _uiState.value.mascotState == endMascotState) {
                        _uiState.value = _uiState.value.copy(
                            mascotState = if (_agentPaused.value) MascotState.PAUSED else MascotState.IDLE
                        )
                    }
                }
            }
        }
    }

    private suspend fun awaitIfPaused() {
        val gate = pauseGate ?: return
        if (!gate.isCompleted) {
            _uiState.value = _uiState.value.copy(
                isPaused = true,
                mascotState = MascotState.PAUSED
            )
            gate.await()
        }
    }

    private fun tryRunFastCommand(
        instruction: String,
        cmd: FastCommand,
        service: GhostAccessibilityService,
        maxSteps: Int
    ): Boolean {
        when (cmd) {
            is FastCommand.DirectAction -> {
                if (cmd.action.type == AgentActionType.OPEN_APP &&
                    appRegistry.findBestMatch(cmd.action.appQuery.orEmpty()) == null
                ) {
                    return false
                }
                runFastPath(instruction, cmd.action, service, maxSteps)
                return true
            }

            is FastCommand.OpenUrl -> {
                runFastOpenUrl(instruction, cmd, maxSteps)
                return true
            }

            is FastCommand.ClickByLabel -> {
                val snapshot = service.captureNodeSnapshot()
                val match = findBestElementByLabel(snapshot, cmd.label) ?: return false
                val action = com.ghost.assistant.ai.AgentAction(
                    type = AgentActionType.CLICK_ELEMENT,
                    elementId = match.id,
                    description = "Clicking \"${match.semanticLabel.take(36)}\""
                )
                val safety = safetyGuard.evaluate(
                    action = action,
                    targetElement = match,
                    snapshot = snapshot,
                    requireConfirmation = settingsRepository.settings.value.requireConfirmationForSensitive
                )
                if (safety.blocked || safety.requiresConfirmation) {
                    // Let the full planner handle confirmation/blocking cleanly.
                    return false
                }
                runFastPath(instruction, action, service, maxSteps, preCapturedSnapshot = snapshot)
                return true
            }

            is FastCommand.TypeText -> {
                val snapshot = service.captureNodeSnapshot()
                val target = snapshot.elements.firstOrNull { it.editable && it.focused }
                    ?: snapshot.elements.firstOrNull { it.editable }
                    ?: return false
                val action = com.ghost.assistant.ai.AgentAction(
                    type = AgentActionType.TYPE_TEXT,
                    elementId = target.id,
                    text = cmd.text,
                    submit = cmd.submit,
                    description = "Typing \"${cmd.text.take(32)}\""
                )
                val safety = safetyGuard.evaluate(
                    action = action,
                    targetElement = target,
                    snapshot = snapshot,
                    requireConfirmation = settingsRepository.settings.value.requireConfirmationForSensitive
                )
                if (safety.blocked || safety.requiresConfirmation) {
                    return false
                }
                runFastPath(instruction, action, service, maxSteps, preCapturedSnapshot = snapshot)
                return true
            }
        }
    }

    private fun findBestElementByLabel(
        snapshot: com.ghost.assistant.screen.ScreenSnapshot,
        rawLabel: String
    ): com.ghost.assistant.screen.UiElement? {
        val needle = rawLabel.trim().lowercase()
        if (needle.isEmpty()) return null
        val candidates = snapshot.elements.filter { it.enabled && (it.clickable || it.editable || it.checkable || it.longClickable) }
        val pool = candidates.ifEmpty { snapshot.elements.filter { it.enabled } }
        return pool.firstOrNull {
            it.text.trim().equals(needle, ignoreCase = true) ||
                it.contentDescription.trim().equals(needle, ignoreCase = true)
        } ?: pool.firstOrNull {
            it.text.trim().lowercase().startsWith(needle) ||
                it.contentDescription.trim().lowercase().startsWith(needle)
        } ?: pool.firstOrNull {
            it.text.lowercase().contains(needle) ||
                it.contentDescription.lowercase().contains(needle) ||
                it.hintText.lowercase().contains(needle)
        }
    }

    private fun runFastOpenUrl(
        instruction: String,
        cmd: FastCommand.OpenUrl,
        maxSteps: Int
    ) {
        cancelTask(silent = true)
        val memory = TaskMemory(UUID.randomUUID().toString(), instruction)
        currentMemory = memory
        val existingLog = (_uiState.value.conversationLog + ConversationMessage(isUser = true, text = instruction)).takeLast(12)
        _uiState.value = _uiState.value.copy(
            mascotState = MascotState.WORKING,
            isRunning = true,
            isPaused = false,
            statusMessage = cmd.description,
            currentInstruction = instruction,
            stepNumber = 1,
            maxSteps = maxSteps,
            activeProviderName = "Instant",
            activeModelId = "local",
            conversationLog = existingLog,
            recentSteps = emptyList(),
            pendingConfirmation = null,
            lastError = null
        )
        activeJob = scope.launch {
            val ok = appRegistry.openUrl(cmd.url, cmd.preferredAppQuery)
            val detail = if (ok) "Done — ${cmd.description}." else "Could not open ${cmd.url}."
            finalizeInstantTask(memory, instruction, ok, detail, "OPEN_URL", cmd.description, cmd.preferredAppQuery)
        }
    }

    private fun runFastPath(
        instruction: String,
        action: com.ghost.assistant.ai.AgentAction,
        service: GhostAccessibilityService,
        maxSteps: Int,
        preCapturedSnapshot: com.ghost.assistant.screen.ScreenSnapshot? = null
    ) {
        cancelTask(silent = true)
        val memory = TaskMemory(
            taskId = UUID.randomUUID().toString(),
            originalInstruction = instruction
        )
        currentMemory = memory
        val existingLog = (_uiState.value.conversationLog + ConversationMessage(isUser = true, text = instruction)).takeLast(12)
        _uiState.value = _uiState.value.copy(
            mascotState = MascotState.WORKING,
            isRunning = true,
            isPaused = false,
            statusMessage = action.description.ifBlank { "Executing..." },
            currentInstruction = instruction,
            stepNumber = 1,
            maxSteps = maxSteps,
            activeProviderName = "Instant",
            activeModelId = "local",
            conversationLog = existingLog,
            recentSteps = emptyList(),
            pendingConfirmation = null,
            lastError = null
        )

        activeJob = scope.launch {
            val snapshot = preCapturedSnapshot ?: service.captureNodeSnapshot()
            val exec = actionExecutor.execute(
                action = action,
                snapshot = snapshot,
                service = service,
                onShowClickIndicator = { x, y ->
                    if (settingsRepository.settings.value.showClickIndicator) {
                        onShowClickIndicator?.invoke(x, y)
                    }
                }
            )
            finalizeInstantTask(
                memory = memory,
                instruction = instruction,
                succeeded = exec.succeeded,
                detail = exec.detail,
                actionType = action.type.name,
                description = action.description,
                appVisited = action.appQuery,
                activePackage = snapshot.packageName
            )
        }
    }

    private fun finalizeInstantTask(
        memory: TaskMemory,
        instruction: String,
        succeeded: Boolean,
        detail: String,
        actionType: String,
        description: String,
        appVisited: String? = null,
        activePackage: String = ""
    ) {
        val status = if (succeeded) TaskStatus.COMPLETED else TaskStatus.FAILED
        val stepRecord = TaskStepRecord(
            stepNumber = 1,
            timestampMs = System.currentTimeMillis(),
            actionType = actionType,
            description = description,
            actionSignature = "$actionType:fast",
            outcome = if (succeeded) StepOutcome.SUCCESS else StepOutcome.FAILED,
            detail = detail,
            screenHash = "",
            activePackage = activePackage
        )
        if (settingsRepository.settings.value.saveTaskHistory) {
            taskHistoryStore.addEntry(
                TaskHistoryEntry(
                    id = memory.taskId,
                    instruction = instruction,
                    status = status,
                    summary = detail,
                    stepCount = 1,
                    startedAtMs = memory.startedAtMs,
                    finishedAtMs = System.currentTimeMillis(),
                    appsVisited = listOfNotNull(appVisited?.takeIf { it.isNotBlank() })
                )
            )
        }
        val endState = if (succeeded) MascotState.SUCCESS else MascotState.ERROR
        val updatedLog = (_uiState.value.conversationLog + ConversationMessage(
            isUser = false,
            text = detail,
            isError = !succeeded
        )).takeLast(12)
        _uiState.value = _uiState.value.copy(
            mascotState = endState,
            isRunning = false,
            statusMessage = detail,
            lastSpokenReply = detail,
            conversationLog = updatedLog,
            recentSteps = listOf(stepRecord),
            lastError = if (!succeeded) detail else null
        )
        if (settingsRepository.settings.value.ttsEnabled) {
            onSpeakReply?.invoke(detail)
        }
        scope.launch {
            delay(2000L)
            if (!_uiState.value.isRunning && _uiState.value.mascotState == endState) {
                _uiState.value = _uiState.value.copy(
                    mascotState = if (_agentPaused.value) MascotState.PAUSED else MascotState.IDLE
                )
            }
        }
    }

    private suspend fun captureScreenshotSafely(service: GhostAccessibilityService): String? {
        onSetOverlayTemporarilyHidden?.invoke(true)
        delay(25L)
        return try {
            service.captureScreenshotBase64()
        } finally {
            onSetOverlayTemporarilyHidden?.invoke(false)
        }
    }

    private suspend fun requestUserConfirmation(pending: PendingConfirmation): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        confirmationDeferred = deferred
        _uiState.value = _uiState.value.copy(
            mascotState = MascotState.CONFIRMING,
            statusMessage = "Waiting for your confirmation...",
            pendingConfirmation = pending
        )
        return try {
            deferred.await()
        } finally {
            confirmationDeferred = null
            _uiState.value = _uiState.value.copy(pendingConfirmation = null)
        }
    }

    fun respondToConfirmation(approved: Boolean) {
        confirmationDeferred?.complete(approved)
    }

    fun cancelTask(silent: Boolean = false) {
        confirmationDeferred?.complete(false)
        confirmationDeferred = null
        pauseGate?.complete(Unit)
        pauseGate = null
        activeJob?.cancel()
        activeJob = null
        onSetOverlayTemporarilyHidden?.invoke(false)
        if (!silent) {
            _uiState.value = _uiState.value.copy(
                mascotState = if (_agentPaused.value) MascotState.PAUSED else MascotState.IDLE,
                isRunning = false,
                isPaused = _agentPaused.value,
                statusMessage = "Task stopped.",
                pendingConfirmation = null
            )
        }
    }

    private fun reportImmediateError(message: String) {
        _uiState.value = _uiState.value.copy(
            mascotState = MascotState.ERROR,
            isRunning = false,
            statusMessage = message,
            lastError = message
        )
        if (settingsRepository.settings.value.ttsEnabled) {
            onSpeakReply?.invoke(message)
        }
    }
}
