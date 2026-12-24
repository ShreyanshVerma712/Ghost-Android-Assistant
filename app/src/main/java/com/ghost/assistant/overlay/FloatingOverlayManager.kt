package com.ghost.assistant.overlay

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.ghost.assistant.accessibility.GhostAccessibilityService
import com.ghost.assistant.ai.providers.ProviderManager
import com.ghost.assistant.mascot.ClickIndicatorView
import com.ghost.assistant.mascot.MascotCustomizationManager
import com.ghost.assistant.mascot.MascotPhysics
import com.ghost.assistant.mascot.MascotState
import com.ghost.assistant.mascot.RobotDroneView
import com.ghost.assistant.memory.TaskHistoryStore
import com.ghost.assistant.planner.TaskPlanner
import com.ghost.assistant.settings.SecureSettingsRepository
import com.ghost.assistant.ui.MainActivity
import com.ghost.assistant.ui.overlay.AppearanceDialog
import com.ghost.assistant.ui.overlay.ChangeMascotDialog
import com.ghost.assistant.ui.overlay.CompactAssistantPopup
import com.ghost.assistant.ui.overlay.DynamicUIManager
import com.ghost.assistant.ui.overlay.MascotRadialMenu
import com.ghost.assistant.ui.overlay.OverlayTaskHistoryDialog
import com.ghost.assistant.ui.overlay.OverlayUiMode
import com.ghost.assistant.ui.overlay.ProviderConfigDialog
import com.ghost.assistant.ui.overlay.QuickSettingsDialog
import com.ghost.assistant.voice.VoiceController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Manages the floating mascot WindowManager overlay, distinct single-tap vs
 * long-press vs drag interactions, dynamic context panels, radial menu, and
 * floating glassmorphism configuration dialogs.
 */
class FloatingOverlayManager(
    private val context: Context,
    private val settingsRepository: SecureSettingsRepository,
    private val providerManager: ProviderManager,
    private val customizationManager: MascotCustomizationManager,
    private val menuManager: MascotMenuManager,
    private val dynamicUIManager: DynamicUIManager,
    private val historyStore: TaskHistoryStore,
    private val taskPlanner: TaskPlanner
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val physics = MascotPhysics()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var droneView: RobotDroneView? = null
    private var droneParams: WindowManager.LayoutParams? = null
    private var panelView: ComposeView? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var panelLifecycleOwner: OverlayLifecycleOwner? = null
    private var voiceController: VoiceController? = null

    private var isAttached = false
    private var isDragging = false
    private var temporarilyHidden = false
    private var lastFrameMs = 0L

    private var roamingRunnable: Runnable? = null
    private var observerJob: Job? = null

    fun show(): Boolean {
        if (isAttached) return true
        if (!Settings.canDrawOverlays(context)) {
            Log.w(TAG, "Overlay permission not granted")
            return false
        }

        val appearance = customizationManager.appearance.value
        val droneSizePx = dpToPx(appearance.size.dpSize)
        val (screenW, screenH) = getScreenSize()
        val (topInset, bottomInset) = getSafeInsets()
        physics.updateBounds(screenW, screenH, droneSizePx, topInset, bottomInset, avoidKeyboard = false)

        val (initX, initY) = customizationManager.computeInitialPosition(
            screenW, screenH, droneSizePx, topInset, bottomInset
        )
        physics.setUserPosition(initX, initY)

        initVoiceController()

        val drone = RobotDroneView(context).apply {
            character = appearance.character
            primaryAccentColor = appearance.accent.primaryHex.toInt()
            secondaryAccentColor = appearance.accent.secondaryHex.toInt()
            animationSpeedMultiplier = appearance.animationSpeed
            idleAnimationsEnabled = appearance.idleAnimationsEnabled
            mascotAlpha = appearance.opacity
            mascotState = taskPlanner.uiState.value.mascotState
            setOnTouchListener(createInteractionTouchListener())
        }

        val params = WindowManager.LayoutParams(
            droneSizePx,
            droneSizePx,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = physics.x.roundToInt()
            y = physics.y.roundToInt()
        }

        return try {
            windowManager.addView(drone, params)
            droneView = drone
            droneParams = params
            isAttached = true
            startObservers()
            startRoamingLoop()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to add overlay mascot view", t)
            false
        }
    }

    fun hide() {
        stopRoamingLoop()
        observerJob?.cancel()
        observerJob = null
        voiceController?.release()
        voiceController = null
        dynamicUIManager.closeAll()
        detachPanelWindow()
        droneView?.let { runCatching { windowManager.removeView(it) } }
        droneView = null
        droneParams = null
        isAttached = false
    }

    fun setTemporarilyHidden(hidden: Boolean) {
        mainHandler.post {
            temporarilyHidden = hidden
            val visibility = if (hidden) View.INVISIBLE else View.VISIBLE
            droneView?.visibility = visibility
            panelView?.visibility = visibility
        }
    }

    fun showClickIndicator(screenX: Float, screenY: Float) {
        mainHandler.post {
            if (!isAttached || !Settings.canDrawOverlays(context)) return@post
            val sizePx = dpToPx(64)
            val accent = customizationManager.appearance.value.accent.primaryHex.toInt()
            val indicator = ClickIndicatorView(context, accent)
            val lp = WindowManager.LayoutParams(
                sizePx, sizePx,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (screenX - sizePx * 0.5f).roundToInt()
                y = (screenY - sizePx * 0.5f).roundToInt()
            }
            runCatching {
                windowManager.addView(indicator, lp)
                indicator.play { runCatching { windowManager.removeView(indicator) } }
            }
        }
    }

    fun speak(text: String) {
        mainHandler.post { voiceController?.speak(text) }
    }

    private fun startObservers() {
        observerJob?.cancel()
        observerJob = scope.launch {
            launch {
                dynamicUIManager.mode.collectLatest { mode ->
                    if (mode == OverlayUiMode.HIDDEN) {
                        detachPanelWindow()
                    } else {
                        ensurePanelWindowAttached(mode)
                        repositionPanelForMode(mode)
                    }
                }
            }
            launch {
                taskPlanner.uiState.collectLatest { state ->
                    droneView?.mascotState = state.mascotState
                    if (state.pendingConfirmation != null && dynamicUIManager.mode.value == OverlayUiMode.HIDDEN) {
                        dynamicUIManager.showMode(OverlayUiMode.COMPACT_ASSISTANT)
                    }
                    when (state.mascotState) {
                        MascotState.SUCCESS -> customizationManager.playUiSound(MascotCustomizationManager.SoundCue.SUCCESS)
                        MascotState.ERROR -> customizationManager.playUiSound(MascotCustomizationManager.SoundCue.ERROR)
                        else -> Unit
                    }
                }
            }
            launch {
                customizationManager.appearance.collectLatest { a ->
                    val sizePx = dpToPx(a.size.dpSize)
                    droneView?.let { dv ->
                        dv.character = a.character
                        dv.primaryAccentColor = a.accent.primaryHex.toInt()
                        dv.secondaryAccentColor = a.accent.secondaryHex.toInt()
                        dv.animationSpeedMultiplier = a.animationSpeed
                        dv.idleAnimationsEnabled = a.idleAnimationsEnabled
                        dv.mascotAlpha = a.opacity
                    }
                    droneParams?.let { lp ->
                        if (lp.width != sizePx || lp.height != sizePx) {
                            lp.width = sizePx
                            lp.height = sizePx
                            safeUpdateDroneLayout()
                        }
                    }
                }
            }
            launch {
                GhostAccessibilityService.keyboardVisible.collectLatest { imeVisible ->
                    val settings = settingsRepository.settings.value
                    val shouldDim = imeVisible && settings.autoHideWhileTyping &&
                        !dynamicUIManager.isAnyPanelOpen && !taskPlanner.uiState.value.isRunning
                    val baseAlpha = customizationManager.appearance.value.opacity
                    droneView?.animate()
                        ?.alpha(if (shouldDim) (baseAlpha * 0.35f) else baseAlpha)
                        ?.scaleX(if (shouldDim) 0.78f else 1f)
                        ?.scaleY(if (shouldDim) 0.78f else 1f)
                        ?.setDuration(180L)
                        ?.start()
                }
            }
        }
    }

    private fun ensurePanelWindowAttached(mode: OverlayUiMode) {
        if (!isAttached) return
        if (panelView != null) return

        val lifecycleOwner = OverlayLifecycleOwner().apply { attach() }
        panelLifecycleOwner = lifecycleOwner

        val compose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)

            setContent {
                val activeMode by dynamicUIManager.mode.collectAsState()
                val taskState by taskPlanner.uiState.collectAsState()
                val agentPaused by taskPlanner.agentPaused.collectAsState()
                val settings by settingsRepository.settings.collectAsState()
                val appearance by customizationManager.appearance.collectAsState()
                val providerConfigs by providerManager.configs.collectAsState()
                val activeProviderId by providerManager.activeProviderId.collectAsState()
                val configuredIds by providerManager.configuredCredentialIds.collectAsState()
                val historyEntries by historyStore.entries.collectAsState()
                val a11yConnected by GhostAccessibilityService.isConnected.collectAsState()
                val listening = voiceController?.isListening?.collectAsState()?.value ?: false
                val partial = voiceController?.partialTranscript?.collectAsState()?.value ?: ""

                val activeCfg = providerConfigs.firstOrNull { it.providerId == activeProviderId }
                    ?: providerConfigs.first()
                val activeHasKey = activeProviderId in configuredIds

                when (activeMode) {
                    OverlayUiMode.HIDDEN -> Unit

                    OverlayUiMode.COMPACT_ASSISTANT -> {
                        CompactAssistantPopup(
                            uiState = taskState,
                            accent = appearance.accent,
                            isListening = listening,
                            partialTranscript = partial,
                            activeProviderName = activeCfg.displayName,
                            activeModelId = activeCfg.activeModelId,
                            hasApiKey = activeHasKey,
                            accessibilityConnected = a11yConnected,
                            onToggleMic = { handleMicButtonClick() },
                            onPauseResume = {
                                vibrateLight()
                                taskPlanner.togglePauseAgent()
                            },
                            onStopTask = {
                                vibrateLight()
                                taskPlanner.cancelTask()
                            },
                            onRetryTask = {
                                vibrateLight()
                                taskPlanner.retryLastTask()
                            },
                            onConfirmAction = { approved ->
                                vibrateLight()
                                taskPlanner.respondToConfirmation(approved)
                            },
                            onOpenProviders = {
                                dynamicUIManager.showMode(OverlayUiMode.AI_PROVIDERS_DIALOG)
                            },
                            onOpenSettings = {
                                dynamicUIManager.showMode(OverlayUiMode.QUICK_SETTINGS_DIALOG)
                            },
                            onCollapse = { dynamicUIManager.closeAll() }
                        )
                    }

                    OverlayUiMode.RADIAL_MENU -> {
                        MascotRadialMenu(
                            accent = appearance.accent,
                            agentPaused = agentPaused,
                            activeProviderLabel = activeCfg.displayName.substringBefore(" "),
                            items = menuManager.getMenuItems(agentPaused),
                            onSelectAction = { action ->
                                vibrateLight()
                                handleMenuAction(action)
                            }
                        )
                    }

                    OverlayUiMode.AI_PROVIDERS_DIALOG -> {
                        ProviderConfigDialog(
                            accent = appearance.accent,
                            configs = providerConfigs,
                            activeProviderId = activeProviderId,
                            configuredCredentialIds = configuredIds,
                            providerManager = providerManager,
                            onClose = { dynamicUIManager.closeAll() }
                        )
                    }

                    OverlayUiMode.CHANGE_MASCOT_DIALOG -> {
                        ChangeMascotDialog(
                            appearance = appearance,
                            onSelectCharacter = { ch ->
                                customizationManager.update { it.copy(character = ch) }
                                vibrateLight()
                            },
                            onClose = { dynamicUIManager.closeAll() }
                        )
                    }

                    OverlayUiMode.APPEARANCE_DIALOG -> {
                        AppearanceDialog(
                            appearance = appearance,
                            onUpdate = { transform -> customizationManager.update(transform) },
                            onSnapToAnchor = { snapMascotToConfiguredAnchor() },
                            onClose = { dynamicUIManager.closeAll() }
                        )
                    }

                    OverlayUiMode.TASK_HISTORY_DIALOG -> {
                        OverlayTaskHistoryDialog(
                            accent = appearance.accent,
                            entries = historyEntries,
                            onClear = { historyStore.clear() },
                            onClose = { dynamicUIManager.closeAll() }
                        )
                    }

                    OverlayUiMode.QUICK_SETTINGS_DIALOG -> {
                        QuickSettingsDialog(
                            settings = settings,
                            accent = appearance.accent,
                            onUpdateSettings = { transform -> settingsRepository.updateSettings(transform) },
                            onOpenFullControlCenter = {
                                dynamicUIManager.closeAll()
                                openMainSettings()
                            },
                            onClose = { dynamicUIManager.closeAll() }
                        )
                    }
                }
            }
        }

        val (px, py) = computePanelPosition(mode)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = px
            y = py
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        compose.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE &&
                !taskPlanner.uiState.value.isRunning &&
                taskPlanner.uiState.value.pendingConfirmation == null &&
                voiceController?.isListening?.value != true
            ) {
                dynamicUIManager.closeAll()
                true
            } else {
                false
            }
        }

        runCatching {
            windowManager.addView(compose, lp)
            panelView = compose
            panelParams = lp
        }.onFailure {
            Log.e(TAG, "Failed to attach overlay panel", it)
            lifecycleOwner.detach()
            panelLifecycleOwner = null
        }
    }

    private fun detachPanelWindow() {
        panelView?.let { runCatching { windowManager.removeView(it) } }
        panelView = null
        panelParams = null
        panelLifecycleOwner?.detach()
        panelLifecycleOwner = null
    }

    private fun handleMenuAction(action: MascotMenuAction) {
        when (action) {
            MascotMenuAction.AI_PROVIDERS -> dynamicUIManager.showMode(OverlayUiMode.AI_PROVIDERS_DIALOG)
            MascotMenuAction.SETTINGS -> dynamicUIManager.showMode(OverlayUiMode.QUICK_SETTINGS_DIALOG)
            MascotMenuAction.CHANGE_MASCOT -> dynamicUIManager.showMode(OverlayUiMode.CHANGE_MASCOT_DIALOG)
            MascotMenuAction.APPEARANCE -> dynamicUIManager.showMode(OverlayUiMode.APPEARANCE_DIALOG)
            MascotMenuAction.TASK_HISTORY -> dynamicUIManager.showMode(OverlayUiMode.TASK_HISTORY_DIALOG)
            MascotMenuAction.PAUSE_AGENT -> {
                taskPlanner.togglePauseAgent()
                dynamicUIManager.closeAll()
            }
            MascotMenuAction.CLOSE_MENU -> dynamicUIManager.closeAll()
        }
    }

    private fun snapMascotToConfiguredAnchor() {
        val (screenW, screenH) = getScreenSize()
        val (topInset, bottomInset) = getSafeInsets()
        val sizePx = dpToPx(customizationManager.appearance.value.size.dpSize)
        val (nx, ny) = customizationManager.computeInitialPosition(screenW, screenH, sizePx, topInset, bottomInset)
        physics.setUserPosition(nx, ny)
        droneParams?.let { lp ->
            lp.x = nx.roundToInt()
            lp.y = ny.roundToInt()
            safeUpdateDroneLayout()
        }
        repositionPanelForMode(dynamicUIManager.mode.value)
    }

    private fun handleMicButtonClick() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            dynamicUIManager.closeAll()
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_REQUEST_MIC, true)
            }
            context.startActivity(intent)
            return
        }
        val vc = voiceController ?: return
        vibrateLight()
        customizationManager.playUiSound(MascotCustomizationManager.SoundCue.TAP)
        if (vc.isListening.value) vc.stopListening() else vc.startListening()
    }

    private fun openMainSettings() {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        context.startActivity(intent)
    }

    private fun initVoiceController() {
        voiceController = VoiceController(
            context = context,
            onResult = { spoken ->
                mainHandler.post {
                    val lower = spoken.trim().lowercase()
                    if (taskPlanner.uiState.value.isRunning) {
                        when {
                            lower == "stop" || lower.contains("stop task") || lower == "cancel" -> {
                                taskPlanner.cancelTask()
                            }
                            lower.contains("pause") -> taskPlanner.pauseAgent()
                            lower.contains("resume") || lower == "continue" -> taskPlanner.resumeAgent()
                        }
                    } else {
                        taskPlanner.startTask(spoken)
                    }
                }
            },
            onError = { err ->
                mainHandler.post {
                    Log.w(TAG, "Voice error: $err")
                    taskPlanner.setListeningState(voiceController?.isListening?.value == true)
                }
            },
            onListeningChanged = { listening ->
                mainHandler.post { taskPlanner.setListeningState(listening) }
            }
        )
    }

    private fun startRoamingLoop() {
        stopRoamingLoop()
        lastFrameMs = System.currentTimeMillis()
        val runnable = object : Runnable {
            override fun run() {
                if (!isAttached) return
                val now = System.currentTimeMillis()
                val dt = ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.1f)
                lastFrameMs = now

                val appearance = customizationManager.appearance.value
                val state = taskPlanner.uiState.value.mascotState
                if (!isDragging && !dynamicUIManager.isAnyPanelOpen && !temporarilyHidden) {
                    val (screenW, screenH) = getScreenSize()
                    val (topInset, bottomInset) = getSafeInsets()
                    val sizePx = dpToPx(appearance.size.dpSize)
                    physics.updateBounds(
                        width = screenW,
                        height = screenH,
                        droneSizePx = sizePx,
                        topInset = topInset,
                        bottomInset = bottomInset,
                        avoidKeyboard = GhostAccessibilityService.keyboardVisible.value
                    )
                    val moved = physics.step(
                        dtSec = dt,
                        roamingEnabled = appearance.roamingEnabled,
                        speedMultiplier = appearance.roamingSpeed,
                        state = state
                    )
                    droneView?.tiltDegrees = (physics.velocityX * 0.12f).coerceIn(-12f, 12f)
                    if (moved) {
                        droneParams?.let { lp ->
                            lp.x = physics.x.roundToInt()
                            lp.y = physics.y.roundToInt()
                            safeUpdateDroneLayout()
                        }
                    }
                } else if (dynamicUIManager.isAnyPanelOpen) {
                    droneView?.tiltDegrees = 0f
                }

                val delayMs = if (state == MascotState.IDLE) 50L else 33L
                mainHandler.postDelayed(this, delayMs)
            }
        }
        roamingRunnable = runnable
        mainHandler.postDelayed(runnable, 50L)
    }

    private fun stopRoamingLoop() {
        roamingRunnable?.let { mainHandler.removeCallbacks(it) }
        roamingRunnable = null
    }

    /**
     * Distinguishes cleanly between:
     *  - Single tap -> compact dynamic AI assistant popup
     *  - Long press (480ms) -> 7-item contextual mascot menu
     *  - Drag -> smooth reposition + persist last (x, y) coordinates
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun createInteractionTouchListener(): View.OnTouchListener {
        var initialX = 0
        var initialY = 0
        var downRawX = 0f
        var downRawY = 0f
        var movedPastSlop = false
        var longPressTriggered = false

        val longPressRunnable = Runnable {
            if (!movedPastSlop && isDragging) {
                longPressTriggered = true
                droneView?.isDragging = false
                droneView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                vibrateStrong()
                customizationManager.playUiSound(MascotCustomizationManager.SoundCue.MENU_OPEN)
                dynamicUIManager.toggleMenu()
            }
        }

        return View.OnTouchListener { view, event ->
            val lp = droneParams ?: return@OnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = lp.x
                    initialY = lp.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    movedPastSlop = false
                    longPressTriggered = false
                    isDragging = true
                    droneView?.isDragging = true
                    mainHandler.postDelayed(longPressRunnable, LONG_PRESS_TIMEOUT_MS)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!movedPastSlop && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        movedPastSlop = true
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (movedPastSlop && !longPressTriggered) {
                        val (cx, cy) = physics.clampPosition(initialX + dx, initialY + dy)
                        physics.setUserPosition(cx, cy)
                        lp.x = cx.roundToInt()
                        lp.y = cy.roundToInt()
                        droneView?.tiltDegrees = (dx * 0.04f).coerceIn(-14f, 14f)
                        safeUpdateDroneLayout()
                        if (dynamicUIManager.isAnyPanelOpen) {
                            repositionPanelForMode(dynamicUIManager.mode.value)
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    isDragging = false
                    droneView?.isDragging = false
                    droneView?.tiltDegrees = 0f

                    if (movedPastSlop) {
                        customizationManager.saveLastPosition(lp.x.toFloat(), lp.y.toFloat())
                    } else if (!longPressTriggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        vibrateLight()
                        customizationManager.playUiSound(MascotCustomizationManager.SoundCue.TAP)
                        dynamicUIManager.toggleCompactAssistant()
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun computePanelPosition(mode: OverlayUiMode): Pair<Int, Int> {
        val (screenW, screenH) = getScreenSize()
        val (topInset, bottomInset) = getSafeInsets()
        val lp = droneParams ?: return dpToPx(24) to dpToPx(120)

        val estW = when (mode) {
            OverlayUiMode.RADIAL_MENU -> dpToPx(244)
            OverlayUiMode.AI_PROVIDERS_DIALOG -> dpToPx(380)
            else -> dpToPx(356)
        }
        val estH = when (mode) {
            OverlayUiMode.RADIAL_MENU -> dpToPx(340)
            OverlayUiMode.AI_PROVIDERS_DIALOG -> dpToPx(520)
            OverlayUiMode.APPEARANCE_DIALOG -> dpToPx(470)
            else -> dpToPx(360)
        }

        // Large dialogs center nicely on tablet screen for easy typing/pasting.
        if (mode == OverlayUiMode.AI_PROVIDERS_DIALOG ||
            mode == OverlayUiMode.APPEARANCE_DIALOG ||
            mode == OverlayUiMode.TASK_HISTORY_DIALOG ||
            mode == OverlayUiMode.QUICK_SETTINGS_DIALOG
        ) {
            val cx = ((screenW - estW) / 2).coerceAtLeast(dpToPx(12))
            val cy = ((screenH - estH) / 2).coerceIn(topInset + dpToPx(10), (screenH - bottomInset - dpToPx(180)).coerceAtLeast(topInset + dpToPx(10)))
            return cx to cy
        }

        val placement = menuManager.computeMenuPlacement(
            droneX = lp.x,
            droneY = lp.y,
            droneSizePx = lp.width,
            menuWidthPx = estW,
            menuHeightPx = estH,
            screenWidthPx = screenW,
            screenHeightPx = screenH,
            topInsetPx = topInset,
            bottomInsetPx = bottomInset,
            gapPx = dpToPx(10)
        )
        return placement.xPx to placement.yPx
    }

    private fun repositionPanelForMode(mode: OverlayUiMode) {
        val lp = panelParams ?: return
        val pv = panelView ?: return
        val (px, py) = computePanelPosition(mode)
        lp.x = px
        lp.y = py
        runCatching { windowManager.updateViewLayout(pv, lp) }
    }

    private fun safeUpdateDroneLayout() {
        val dv = droneView ?: return
        val lp = droneParams ?: return
        runCatching { windowManager.updateViewLayout(dv, lp) }
    }

    private fun vibrateLight() {
        if (!settingsRepository.settings.value.hapticFeedbackEnabled) return
        triggerVibration(18L)
    }

    private fun vibrateStrong() {
        if (!settingsRepository.settings.value.hapticFeedbackEnabled) return
        triggerVibration(40L)
    }

    private fun triggerVibration(durationMs: Long) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun getScreenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
        }
    }

    private fun getSafeInsets(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            insets.top to insets.bottom
        } else {
            dpToPx(28) to dpToPx(48)
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * context.resources.displayMetrics.density).roundToInt()
    }

    fun destroy() {
        hide()
        scope.cancel()
    }

    companion object {
        private const val TAG = "FloatingOverlayManager"
        private const val LONG_PRESS_TIMEOUT_MS = 480L
    }
}
