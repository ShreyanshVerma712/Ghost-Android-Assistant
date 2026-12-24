package com.ghost.assistant.mascot

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Pure Kotlin roaming physics for the floating tablet robot drone.
 * Picks gentle edge/corner waypoints, avoids the soft keyboard area,
 * and yields immediately when the user drags or opens the popup.
 */
class MascotPhysics(private val random: Random = Random.Default) {

    var x: Float = 40f
    var y: Float = 260f
    var targetX: Float = 40f
    var targetY: Float = 260f
    var velocityX: Float = 0f
    var velocityY: Float = 0f
    var pauseTimerSec: Float = 3.5f

    private var screenWidth: Int = 1280
    private var screenHeight: Int = 800
    private var viewSize: Int = 180
    private var safeTop: Int = 64
    private var safeBottom: Int = 96
    private var keyboardAvoiding: Boolean = false

    fun updateBounds(
        width: Int,
        height: Int,
        droneSizePx: Int,
        topInset: Int,
        bottomInset: Int,
        avoidKeyboard: Boolean
    ) {
        screenWidth = width.coerceAtLeast(droneSizePx + 24)
        screenHeight = height.coerceAtLeast(droneSizePx + 24)
        viewSize = droneSizePx.coerceAtLeast(48)
        safeTop = topInset.coerceAtLeast(16)
        safeBottom = bottomInset.coerceAtLeast(24)
        keyboardAvoiding = avoidKeyboard

        val clamped = clampPosition(x, y)
        x = clamped.first
        y = clamped.second
        val clampedTarget = clampPosition(targetX, targetY)
        targetX = clampedTarget.first
        targetY = clampedTarget.second
    }

    fun clampPosition(rawX: Float, rawY: Float): Pair<Float, Float> {
        val marginX = 12f
        val maxX = (screenWidth - viewSize - marginX).coerceAtLeast(marginX)
        val minY = safeTop.toFloat()
        val effectiveBottom = if (keyboardAvoiding) {
            (screenHeight * 0.45f).toInt()
        } else {
            screenHeight - safeBottom
        }
        val maxY = (effectiveBottom - viewSize).toFloat().coerceAtLeast(minY)
        return rawX.coerceIn(marginX, maxX) to rawY.coerceIn(minY, maxY)
    }

    fun setUserPosition(newX: Float, newY: Float) {
        val (cx, cy) = clampPosition(newX, newY)
        velocityX = cx - x
        velocityY = cy - y
        x = cx
        y = cy
        targetX = cx
        targetY = cy
        pauseTimerSec = 5.0f + random.nextFloat() * 4.0f
    }

    /**
     * Advances roaming by [dtSec] seconds. Returns true if the drone moved meaningfully.
     */
    fun step(
        dtSec: Float,
        roamingEnabled: Boolean,
        speedMultiplier: Float,
        state: MascotState
    ): Boolean {
        val dt = dtSec.coerceIn(0f, 0.1f)
        if (!roamingEnabled ||
            state == MascotState.LISTENING ||
            state == MascotState.CONFIRMING ||
            state == MascotState.PAUSED
        ) {
            velocityX *= 0.8f
            velocityY *= 0.8f
            return false
        }

        val effectiveSpeed = when (state) {
            MascotState.WORKING -> 92f * speedMultiplier
            MascotState.THINKING -> 46f * speedMultiplier
            MascotState.SUCCESS -> 65f * speedMultiplier
            else -> 36f * speedMultiplier
        }

        val dx = targetX - x
        val dy = targetY - y
        val dist = hypot(dx, dy)

        if (dist < 10f) {
            velocityX = 0f
            velocityY = 0f
            pauseTimerSec -= dt
            if (pauseTimerSec <= 0f) {
                pickNextWaypoint(preferEdges = state == MascotState.IDLE)
                pauseTimerSec = when (state) {
                    MascotState.WORKING -> 1.2f + random.nextFloat() * 1.4f
                    MascotState.THINKING -> 2.0f + random.nextFloat() * 2.0f
                    else -> 4.0f + random.nextFloat() * 5.0f
                }
            }
            return false
        }

        val stepDist = (effectiveSpeed * dt).coerceAtMost(dist)
        val nx = dx / dist
        val ny = dy / dist
        velocityX = nx * effectiveSpeed
        velocityY = ny * effectiveSpeed
        val (cx, cy) = clampPosition(x + nx * stepDist, y + ny * stepDist)
        val moved = abs(cx - x) > 0.25f || abs(cy - y) > 0.25f
        x = cx
        y = cy
        return moved
    }

    private fun pickNextWaypoint(preferEdges: Boolean) {
        val marginX = 16f
        val maxX = (screenWidth - viewSize - marginX).coerceAtLeast(marginX)
        val minY = safeTop.toFloat()
        val effectiveBottom = if (keyboardAvoiding) {
            (screenHeight * 0.45f).toInt()
        } else {
            screenHeight - safeBottom
        }
        val maxY = (effectiveBottom - viewSize).toFloat().coerceAtLeast(minY)

        // Stay primarily along left/right perimeter so the drone rarely covers main content.
        val nextX = if (preferEdges) {
            if (random.nextBoolean()) {
                marginX + random.nextFloat() * ((maxX - marginX) * 0.08f)
            } else {
                maxX - random.nextFloat() * ((maxX - marginX) * 0.08f)
            }
        } else {
            if (random.nextBoolean()) {
                marginX + random.nextFloat() * ((maxX - marginX) * 0.16f)
            } else {
                maxX - random.nextFloat() * ((maxX - marginX) * 0.16f)
            }
        }
        val nextY = minY + random.nextFloat() * (maxY - minY)
        targetX = nextX
        targetY = nextY
    }
}
