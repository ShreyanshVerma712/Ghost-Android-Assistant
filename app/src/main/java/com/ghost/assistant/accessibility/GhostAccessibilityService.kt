package com.ghost.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.ghost.assistant.screen.ElementBounds
import com.ghost.assistant.screen.ScreenSnapshot
import com.ghost.assistant.screen.UiElement
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Primary Android screen-understanding & interaction service.
 * Tracks active app/window changes, extracts pruned accessibility hierarchies,
 * takes on-demand compressed screenshots (API 30+), and executes real node
 * actions and touch gestures.
 */
class GhostAccessibilityService : AccessibilityService() {

    private val screenshotExecutor = Executors.newSingleThreadExecutor()
    @Volatile
    private var lastScreenshotAtMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.i(TAG, "GhostAccessibilityService connected")
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        screenshotExecutor.shutdownNow()
    }

    override fun onInterrupt() {
        Log.w(TAG, "GhostAccessibilityService interrupted")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg == packageName) {
            // Do not overwrite foreground app tracking with GHOST's own floating overlay.
            return
        }

        val now = System.currentTimeMillis()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg.isNotBlank() && !isSystemNoisePackage(pkg)) {
                    _currentPackage.value = pkg
                    val cls = event.className?.toString().orEmpty()
                    if (cls.isNotBlank() && !cls.startsWith("android.widget.") && !cls.startsWith("android.view.")) {
                        _currentActivity.value = cls
                    }
                }
                _lastScreenChangeMs.value = now
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                _lastScreenChangeMs.value = now
            }

            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                _lastScreenChangeMs.value = now
            }
        }
        updateKeyboardVisibility()
    }

    private fun isSystemNoisePackage(pkg: String): Boolean {
        return pkg == "android" || pkg.contains("inputmethod", ignoreCase = true)
    }

    private fun updateKeyboardVisibility() {
        val imeVisible = runCatching {
            windows?.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } == true
        }.getOrDefault(false)
        _keyboardVisible.value = imeVisible
    }

    fun getScreenDimensions(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
        }
    }

    fun getSafeVerticalInsets(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            insets.top to insets.bottom
        } else {
            val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
            val top = if (resId > 0) resources.getDimensionPixelSize(resId) else 48
            top to 72
        }
    }

    /**
     * Collects a pruned snapshot of interactive/labeled UI nodes from the active
     * application window (skipping GHOST's own overlay window).
     */
    fun captureNodeSnapshot(): ScreenSnapshot {
        val (screenW, screenH) = getScreenDimensions()
        val elements = mutableListOf<UiElement>()
        val targetRoot = findTargetRootNode()
        var activePkg = _currentPackage.value

        if (targetRoot != null) {
            try {
                val rootPkg = targetRoot.packageName?.toString().orEmpty()
                if (rootPkg.isNotBlank() && rootPkg != packageName) {
                    activePkg = rootPkg
                    _currentPackage.value = rootPkg
                }
                val counter = intArrayOf(1)
                traverseNode(
                    node = targetRoot,
                    depth = 0,
                    screenW = screenW,
                    screenH = screenH,
                    counter = counter,
                    out = elements
                )
            } finally {
                @Suppress("DEPRECATION")
                targetRoot.recycle()
            }
        }

        updateKeyboardVisibility()
        return ScreenSnapshot(
            timestampMs = System.currentTimeMillis(),
            packageName = activePkg,
            activityClassName = _currentActivity.value,
            screenWidth = screenW,
            screenHeight = screenH,
            elements = elements,
            keyboardVisible = _keyboardVisible.value
        )
    }

    private fun findTargetRootNode(): AccessibilityNodeInfo? {
        val activeRoot = rootInActiveWindow
        if (activeRoot != null && activeRoot.packageName?.toString() != packageName) {
            return activeRoot
        }
        @Suppress("DEPRECATION")
        activeRoot?.recycle()

        val candidateWindows = windows ?: return null
        val appWindows = candidateWindows
            .filter {
                it.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                    it.root?.packageName?.toString() != packageName
            }
            .sortedByDescending { if (it.isActive) 2 else if (it.isFocused) 1 else 0 }
        return appWindows.firstOrNull()?.root
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo?,
        depth: Int,
        screenW: Int,
        screenH: Int,
        counter: IntArray,
        out: MutableList<UiElement>
    ) {
        if (node == null || depth > MAX_TREE_DEPTH || out.size >= MAX_ELEMENTS) return
        if (!node.isVisibleToUser) return

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val clamped = Rect(
            rect.left.coerceIn(0, screenW),
            rect.top.coerceIn(0, screenH),
            rect.right.coerceIn(0, screenW),
            rect.bottom.coerceIn(0, screenH)
        )
        val hasValidBounds = clamped.width() > 2 && clamped.height() > 2
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val viewId = node.viewIdResourceName.orEmpty()
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()?.trim().orEmpty()
        } else {
            ""
        }

        val isInteractive = node.isClickable ||
            node.isLongClickable ||
            node.isEditable ||
            node.isScrollable ||
            node.isCheckable

        val isMeaningfulLabel = text.isNotEmpty() || desc.isNotEmpty() || hint.isNotEmpty()
        if (hasValidBounds && (isInteractive || isMeaningfulLabel || node.isPassword)) {
            out.add(
                UiElement(
                    id = "e${counter[0]++}",
                    className = node.className?.toString().orEmpty(),
                    text = text,
                    contentDescription = desc,
                    viewId = viewId,
                    hintText = hint,
                    bounds = ElementBounds(clamped.left, clamped.top, clamped.right, clamped.bottom),
                    clickable = node.isClickable,
                    longClickable = node.isLongClickable,
                    editable = node.isEditable,
                    scrollable = node.isScrollable,
                    checkable = node.isCheckable,
                    checked = node.isChecked,
                    focused = node.isFocused,
                    selected = node.isSelected,
                    enabled = node.isEnabled,
                    isPassword = node.isPassword,
                    packageName = node.packageName?.toString().orEmpty(),
                    depth = depth
                )
            )
        }

        for (i in 0 until node.childCount) {
            if (out.size >= MAX_ELEMENTS) break
            val child = node.getChild(i) ?: continue
            try {
                traverseNode(child, depth + 1, screenW, screenH, counter, out)
            } finally {
                @Suppress("DEPRECATION")
                child.recycle()
            }
        }
    }

    /**
     * Captures a downscaled JPEG screenshot using AccessibilityService.takeScreenshot() (API 30+).
     * Rate-limited to respect Android system throttling (min 1.1s between captures).
     */
    suspend fun captureScreenshotBase64(maxDimensionPx: Int = 1080, jpegQuality: Int = 72): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Log.w(TAG, "takeScreenshot requires Android 11 (API 30+)")
            return null
        }

        val elapsed = System.currentTimeMillis() - lastScreenshotAtMs
        if (elapsed < MIN_SCREENSHOT_INTERVAL_MS) {
            delay(MIN_SCREENSHOT_INTERVAL_MS - elapsed)
        }

        return withTimeoutOrNull(SCREENSHOT_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                try {
                    takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        screenshotExecutor,
                        object : TakeScreenshotCallback {
                            override fun onSuccess(screenshot: ScreenshotResult) {
                                lastScreenshotAtMs = System.currentTimeMillis()
                                val encoded = encodeScreenshot(screenshot, maxDimensionPx, jpegQuality)
                                if (cont.isActive) cont.resume(encoded)
                            }

                            override fun onFailure(errorCode: Int) {
                                Log.w(TAG, "takeScreenshot failed with code=$errorCode")
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    )
                } catch (t: Throwable) {
                    Log.e(TAG, "takeScreenshot threw exception", t)
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun encodeScreenshot(
        screenshot: ScreenshotResult,
        maxDimensionPx: Int,
        jpegQuality: Int
    ): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val buffer = screenshot.hardwareBuffer
        var hardwareBitmap: Bitmap? = null
        var softwareBitmap: Bitmap? = null
        var scaledBitmap: Bitmap? = null
        return try {
            hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace) ?: return null
            softwareBitmap = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null
            val maxSide = max(softwareBitmap.width, softwareBitmap.height)
            val targetBitmap = if (maxSide > maxDimensionPx) {
                val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
                val newW = (softwareBitmap.width * scale).roundToInt().coerceAtLeast(1)
                val newH = (softwareBitmap.height * scale).roundToInt().coerceAtLeast(1)
                scaledBitmap = Bitmap.createScaledBitmap(softwareBitmap, newW, newH, true)
                scaledBitmap
            } else {
                softwareBitmap
            }
            val output = ByteArrayOutputStream()
            targetBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, output)
            Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to encode screenshot", t)
            null
        } finally {
            scaledBitmap?.let { if (it !== softwareBitmap) it.recycle() }
            softwareBitmap?.recycle()
            hardwareBitmap?.recycle()
            buffer.close()
        }
    }

    suspend fun clickElement(element: UiElement): Boolean {
        val node = findMatchingNode(element)
        if (node != null) {
            try {
                if (performClickOnNodeOrAncestor(node)) {
                    return true
                }
            } finally {
                @Suppress("DEPRECATION")
                node.recycle()
            }
        }
        return performTap(element.bounds.centerX.toFloat(), element.bounds.centerY.toFloat())
    }

    suspend fun setTextOnElement(element: UiElement?, text: String, submit: Boolean): Boolean {
        val targetNode = when {
            element != null -> findMatchingNode(element)
            else -> findFocusedEditableNode()
        }
        if (targetNode != null) {
            try {
                targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                delay(120)
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        text
                    )
                }
                val typed = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                if (typed && submit) {
                    delay(160)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        targetNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    }
                }
                return typed
            } finally {
                @Suppress("DEPRECATION")
                targetNode.recycle()
            }
        }
        return false
    }

    fun focusElement(element: UiElement): Boolean {
        val node = findMatchingNode(element) ?: return false
        return try {
            val clicked = performClickOnNodeOrAncestor(node)
            val focused = node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            clicked || focused
        } finally {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    fun scrollDirection(direction: String): Boolean {
        val root = findTargetRootNode() ?: return false
        return try {
            val scrollable = findBestScrollableNode(root)
            if (scrollable != null) {
                try {
                    val action = when (direction.uppercase()) {
                        "UP", "LEFT" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                        else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    }
                    if (scrollable.performAction(action)) return true
                } finally {
                    @Suppress("DEPRECATION")
                    scrollable.recycle()
                }
            }
            false
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    suspend fun performTap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        return dispatchGestureSuspend(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun performLongPress(x: Float, y: Float, durationMs: Long = 680L): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(450L, 1500L))
        return dispatchGestureSuspend(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun performSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 340L
    ): Boolean {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(120L, 1200L))
        return dispatchGestureSuspend(GestureDescription.Builder().addStroke(stroke).build())
    }

    private suspend fun dispatchGestureSuspend(gesture: GestureDescription): Boolean {
        return withTimeoutOrNull(2500L) {
            suspendCancellableCoroutine { cont ->
                val ok = dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    null
                )
                if (!ok && cont.isActive) cont.resume(false)
            }
        } ?: false
    }

    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun pressHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun openRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    suspend fun waitForUiSettle(minDelayMs: Long = 550L, maxWaitMs: Long = 2200L) {
        val start = System.currentTimeMillis()
        delay(minDelayMs)
        var lastSeen = _lastScreenChangeMs.value
        while (System.currentTimeMillis() - start < maxWaitMs) {
            delay(250L)
            val current = _lastScreenChangeMs.value
            if (current == lastSeen) {
                return
            }
            lastSeen = current
        }
    }

    private fun performClickOnNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        var parent = node.parent
        var hops = 0
        while (parent != null && hops < 4) {
            val next = parent.parent
            try {
                if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    @Suppress("DEPRECATION")
                    next?.recycle()
                    return true
                }
            } finally {
                @Suppress("DEPRECATION")
                parent.recycle()
            }
            parent = next
            hops++
        }
        @Suppress("DEPRECATION")
        parent?.recycle()
        return false
    }

    private fun findMatchingNode(target: UiElement): AccessibilityNodeInfo? {
        val root = findTargetRootNode() ?: return null
        return try {
            val best = arrayOfNulls<AccessibilityNodeInfo>(1)
            val bestScore = intArrayOf(0)
            searchNodeRecursive(root, target, best, bestScore, 0)
            best[0]
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    private fun searchNodeRecursive(
        node: AccessibilityNodeInfo?,
        target: UiElement,
        best: Array<AccessibilityNodeInfo?>,
        bestScore: IntArray,
        depth: Int
    ) {
        if (node == null || depth > MAX_TREE_DEPTH) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val sameCenter = kotlin.math.abs(rect.centerX() - target.bounds.centerX) <= 18 &&
            kotlin.math.abs(rect.centerY() - target.bounds.centerY) <= 18
        val sameExactBounds = rect.left == target.bounds.left &&
            rect.top == target.bounds.top &&
            rect.right == target.bounds.right &&
            rect.bottom == target.bounds.bottom

        var score = 0
        if (sameExactBounds) score += 50
        else if (sameCenter) score += 30
        if (target.viewId.isNotBlank() && node.viewIdResourceName == target.viewId) score += 35
        if (target.text.isNotBlank() && node.text?.toString()?.trim() == target.text) score += 25
        if (target.contentDescription.isNotBlank() &&
            node.contentDescription?.toString()?.trim() == target.contentDescription
        ) score += 25
        if (target.editable && node.isEditable) score += 10
        if (target.clickable && node.isClickable) score += 10

        if (score >= 40 && score > bestScore[0]) {
            @Suppress("DEPRECATION")
            best[0]?.recycle()
            best[0] = AccessibilityNodeInfo.obtain(node)
            bestScore[0] = score
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                searchNodeRecursive(child, target, best, bestScore, depth + 1)
            } finally {
                @Suppress("DEPRECATION")
                child.recycle()
            }
        }
    }

    private fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        val root = findTargetRootNode() ?: return null
        return try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isEditable) return focused
            @Suppress("DEPRECATION")
            focused?.recycle()
            findFirstEditable(root, 0)
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
        if (node == null || depth > MAX_TREE_DEPTH) return null
        if (node.isVisibleToUser && node.isEditable) {
            return AccessibilityNodeInfo.obtain(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val match = try {
                findFirstEditable(child, depth + 1)
            } finally {
                @Suppress("DEPRECATION")
                child.recycle()
            }
            if (match != null) return match
        }
        return null
    }

    private fun findBestScrollableNode(node: AccessibilityNodeInfo?, depth: Int = 0): AccessibilityNodeInfo? {
        if (node == null || depth > MAX_TREE_DEPTH) return null
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0
        if (node.isVisibleToUser && node.isScrollable) {
            val r = Rect()
            node.getBoundsInScreen(r)
            best = AccessibilityNodeInfo.obtain(node)
            bestArea = r.width() * r.height()
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val candidate = try {
                findBestScrollableNode(child, depth + 1)
            } finally {
                @Suppress("DEPRECATION")
                child.recycle()
            }
            if (candidate != null) {
                val r = Rect()
                candidate.getBoundsInScreen(r)
                val area = r.width() * r.height()
                if (area > bestArea) {
                    @Suppress("DEPRECATION")
                    best?.recycle()
                    best = candidate
                    bestArea = area
                } else {
                    @Suppress("DEPRECATION")
                    candidate.recycle()
                }
            }
        }
        return best
    }

    companion object {
        private const val TAG = "GhostA11yService"
        private const val MAX_TREE_DEPTH = 26
        private const val MAX_ELEMENTS = 140
        private const val MIN_SCREENSHOT_INTERVAL_MS = 1100L
        private const val SCREENSHOT_TIMEOUT_MS = 4500L

        @Volatile
        var instance: GhostAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _currentPackage = MutableStateFlow("")
        val currentPackage: StateFlow<String> = _currentPackage.asStateFlow()

        private val _currentActivity = MutableStateFlow("")
        val currentActivity: StateFlow<String> = _currentActivity.asStateFlow()

        private val _keyboardVisible = MutableStateFlow(false)
        val keyboardVisible: StateFlow<Boolean> = _keyboardVisible.asStateFlow()

        private val _lastScreenChangeMs = MutableStateFlow(0L)
        val lastScreenChangeMs: StateFlow<Long> = _lastScreenChangeMs.asStateFlow()
    }
}
