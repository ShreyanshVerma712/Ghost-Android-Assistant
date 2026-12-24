package com.ghost.assistant.executor

import com.ghost.assistant.accessibility.GhostAccessibilityService
import com.ghost.assistant.ai.AgentAction
import com.ghost.assistant.ai.AgentActionType
import com.ghost.assistant.apps.AppRegistry
import com.ghost.assistant.screen.ScreenSnapshot
import com.ghost.assistant.screen.ScreenUnderstandingEngine
import kotlinx.coroutines.delay

data class ActionExecutionResult(
    val succeeded: Boolean,
    val detail: String,
    val requestScreenshotNext: Boolean = false,
    val feedbackPoint: Pair<Float, Float>? = null
)

/**
 * Validates and executes structured AI actions through approved Android APIs
 * (AccessibilityService node actions, GestureDescription, and Intents).
 */
class ActionExecutor(
    private val appRegistry: AppRegistry,
    private val screenUnderstandingEngine: ScreenUnderstandingEngine
) {

    suspend fun execute(
        action: AgentAction,
        snapshot: ScreenSnapshot,
        service: GhostAccessibilityService,
        onShowClickIndicator: (Float, Float) -> Unit = { _, _ -> }
    ): ActionExecutionResult {
        val w = snapshot.screenWidth.coerceAtLeast(1)
        val h = snapshot.screenHeight.coerceAtLeast(1)

        return when (action.type) {
            AgentActionType.OPEN_APP, AgentActionType.SWITCH_APP -> {
                val query = action.appQuery?.trim().orEmpty()
                if (query.isEmpty() && action.type == AgentActionType.SWITCH_APP) {
                    val ok = service.openRecents()
                    ActionExecutionResult(ok, if (ok) "Opened app switcher." else "Could not open app switcher.")
                } else {
                    val match = appRegistry.findBestMatch(query)
                    if (match == null) {
                        ActionExecutionResult(false, "App \"$query\" was not found among installed apps.")
                    } else {
                        val launched = appRegistry.launchApp(match)
                        if (!launched) {
                            ActionExecutionResult(false, "Failed to launch ${match.label} (${match.packageName}).")
                        } else {
                            // Wait briefly and verify foreground package.
                            val verified = waitForForegroundPackage(match.packageName, timeoutMs = 2600L)
                            if (verified) {
                                ActionExecutionResult(true, "Opened and verified ${match.label}.")
                            } else {
                                ActionExecutionResult(true, "Launch intent sent for ${match.label}; checking screen.")
                            }
                        }
                    }
                }
            }

            AgentActionType.CLICK_ELEMENT -> {
                val id = action.elementId?.trim().orEmpty()
                val elem = snapshot.findElementById(id)
                if (elem != null) {
                    val cx = elem.bounds.centerX.toFloat()
                    val cy = elem.bounds.centerY.toFloat()
                    onShowClickIndicator(cx, cy)
                    val ok = service.clickElement(elem)
                    ActionExecutionResult(
                        succeeded = ok,
                        detail = if (ok) "Clicked [${elem.id}] \"${elem.semanticLabel.take(40)}\"."
                        else "Click failed on [${elem.id}].",
                        feedbackPoint = cx to cy
                    )
                } else if (action.x != null && action.y != null) {
                    val px = normalizedToPixel(action.x, w)
                    val py = normalizedToPixel(action.y, h)
                    onShowClickIndicator(px, py)
                    val ok = service.performTap(px, py)
                    ActionExecutionResult(
                        succeeded = ok,
                        detail = if (ok) "Element '$id' missing; tapped fallback (${action.x},${action.y})."
                        else "Fallback tap failed at (${action.x},${action.y}).",
                        feedbackPoint = px to py
                    )
                } else {
                    ActionExecutionResult(false, "Element '$id' was not found on the current screen.")
                }
            }

            AgentActionType.TAP -> {
                val nx = action.x ?: return ActionExecutionResult(false, "TAP missing x coordinate.")
                val ny = action.y ?: return ActionExecutionResult(false, "TAP missing y coordinate.")
                val px = normalizedToPixel(nx, w)
                val py = normalizedToPixel(ny, h)
                onShowClickIndicator(px, py)
                val ok = service.performTap(px, py)
                ActionExecutionResult(
                    succeeded = ok,
                    detail = if (ok) "Tapped ($nx,$ny)." else "Tap gesture cancelled at ($nx,$ny).",
                    feedbackPoint = px to py
                )
            }

            AgentActionType.LONG_PRESS -> {
                val elem = action.elementId?.let { snapshot.findElementById(it) }
                val px = elem?.bounds?.centerX?.toFloat()
                    ?: action.x?.let { normalizedToPixel(it, w) }
                    ?: return ActionExecutionResult(false, "LONG_PRESS needs elementId or x,y coordinates.")
                val py = elem?.bounds?.centerY?.toFloat()
                    ?: action.y?.let { normalizedToPixel(it, h) }
                    ?: return ActionExecutionResult(false, "LONG_PRESS needs elementId or x,y coordinates.")
                onShowClickIndicator(px, py)
                val ok = service.performLongPress(px, py, action.durationMs ?: 680L)
                ActionExecutionResult(
                    succeeded = ok,
                    detail = if (ok) "Long-pressed at (${px.toInt()},${py.toInt()})." else "Long press failed.",
                    feedbackPoint = px to py
                )
            }

            AgentActionType.SCROLL -> {
                val dir = (action.direction ?: "DOWN").uppercase()
                val nodeScrolled = service.scrollDirection(dir)
                if (nodeScrolled) {
                    ActionExecutionResult(true, "Scrolled $dir.")
                } else {
                    val (sx, sy, ex, ey) = defaultScrollVector(dir, w, h)
                    val ok = service.performSwipe(sx, sy, ex, ey, 340L)
                    ActionExecutionResult(ok, if (ok) "Swiped to scroll $dir." else "Scroll $dir failed.")
                }
            }

            AgentActionType.SWIPE -> {
                val sx = normalizedToPixel(action.x ?: 500, w)
                val sy = normalizedToPixel(action.y ?: 720, h)
                val ex = normalizedToPixel(action.endX ?: 500, w)
                val ey = normalizedToPixel(action.endY ?: 260, h)
                val ok = service.performSwipe(sx, sy, ex, ey, action.durationMs ?: 340L)
                ActionExecutionResult(ok, if (ok) "Swiped screen." else "Swipe gesture cancelled.")
            }

            AgentActionType.TYPE_TEXT -> {
                val textToType = action.text
                    ?: return ActionExecutionResult(false, "TYPE_TEXT missing text.")
                val targetElem = action.elementId?.let { snapshot.findElementById(it) }
                targetElem?.let {
                    onShowClickIndicator(it.bounds.centerX.toFloat(), it.bounds.centerY.toFloat())
                }
                val ok = service.setTextOnElement(targetElem, textToType, action.submit)
                ActionExecutionResult(
                    succeeded = ok,
                    detail = if (ok) "Typed \"${textToType.take(40)}\"${if (action.submit) " and submitted" else ""}."
                    else "Could not locate an editable text field to type into."
                )
            }

            AgentActionType.SELECT_FIELD -> {
                val elem = action.elementId?.let { snapshot.findElementById(it) }
                    ?: return ActionExecutionResult(false, "SELECT_FIELD element not found.")
                onShowClickIndicator(elem.bounds.centerX.toFloat(), elem.bounds.centerY.toFloat())
                val ok = service.focusElement(elem)
                ActionExecutionResult(
                    succeeded = ok,
                    detail = if (ok) "Focused field [${elem.id}]." else "Failed to focus field [${elem.id}]."
                )
            }

            AgentActionType.PRESS_BACK -> {
                val ok = service.pressBack()
                ActionExecutionResult(ok, if (ok) "Pressed Back." else "Back action failed.")
            }

            AgentActionType.PRESS_HOME -> {
                val ok = service.pressHome()
                ActionExecutionResult(ok, if (ok) "Returned to Home screen." else "Home action failed.")
            }

            AgentActionType.WAIT -> {
                val waitMs = (action.durationMs ?: 1200L).coerceIn(250L, 5000L)
                delay(waitMs)
                ActionExecutionResult(true, "Waited ${waitMs}ms.")
            }

            AgentActionType.READ_SCREEN -> {
                val summary = screenUnderstandingEngine.buildReadableSummary(snapshot)
                ActionExecutionResult(true, summary)
            }

            AgentActionType.CAPTURE_SCREENSHOT -> {
                ActionExecutionResult(
                    succeeded = true,
                    detail = "Capturing screenshot for visual inspection on next step.",
                    requestScreenshotNext = true
                )
            }

            AgentActionType.ASK_USER, AgentActionType.DONE, AgentActionType.FAIL -> {
                ActionExecutionResult(true, action.description)
            }
        }
    }

    private suspend fun waitForForegroundPackage(targetPackage: String, timeoutMs: Long): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            if (GhostAccessibilityService.currentPackage.value == targetPackage) {
                return true
            }
            delay(180L)
        }
        return false
    }

    private fun normalizedToPixel(coord: Int, maxPx: Int): Float {
        return ((coord.coerceIn(0, 1000) / 1000f) * maxPx).coerceIn(1f, (maxPx - 1).toFloat())
    }

    private fun defaultScrollVector(dir: String, w: Int, h: Int): FloatArray {
        val cx = w * 0.5f
        val cy = h * 0.5f
        return when (dir) {
            "UP" -> floatArrayOf(cx, h * 0.30f, cx, h * 0.78f)
            "LEFT" -> floatArrayOf(w * 0.22f, cy, w * 0.80f, cy)
            "RIGHT" -> floatArrayOf(w * 0.80f, cy, w * 0.22f, cy)
            else -> floatArrayOf(cx, h * 0.78f, cx, h * 0.30f) // DOWN
        }
    }
}
