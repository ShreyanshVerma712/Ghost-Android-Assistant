package com.ghost.assistant.mascot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.AnimationUtils
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightweight hardware-accelerated mascot renderer supporting 3 switchable
 * characters: Chibi Drone, Spirit Orb, and Retro Desk Buddy.
 */
class RobotDroneView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var character: MascotCharacter = MascotCharacter.DRONE
        set(value) {
            if (field != value) {
                field = value
                cachedWidth = 0
                invalidate()
            }
        }

    var mascotState: MascotState = MascotState.IDLE
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var primaryAccentColor: Int = Color.parseColor("#38E8FF")
        set(value) {
            field = value
            cachedWidth = 0
            invalidate()
        }

    var secondaryAccentColor: Int = Color.parseColor("#8B7CFF")
        set(value) {
            field = value
            cachedWidth = 0
            invalidate()
        }

    var animationSpeedMultiplier: Float = 1.0f
    var idleAnimationsEnabled: Boolean = true
    var mascotAlpha: Float = 1.0f
        set(value) {
            field = value.coerceIn(0.3f, 1.0f)
            alpha = field
        }

    var tiltDegrees: Float = 0f
    var isDragging: Boolean = false

    private var startTimeMs: Long = AnimationUtils.currentAnimationTimeMillis()
    private var nextBlinkMs: Long = startTimeMs + 2800L
    private var blinkProgress: Float = 0f
    private var lookTargetX: Float = 0f
    private var lookTargetY: Float = 0f
    private var currentLookX: Float = 0f
    private var currentLookY: Float = 0f
    private var nextLookMs: Long = startTimeMs + 2200L

    private var cachedWidth = 0
    private var cachedHeight = 0
    private var cachedOrbWidth = 0
    private var cachedOrbHeight = 0
    private var cachedOrbPrimary = 0
    private var cachedOrbSecondary = 0
    private var orbBodyShader: Shader? = null
    private var droneBodyShader: Shader? = null

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 255, 255, 255)
    }
    private val bodyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val earPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A3652") }
    private val visorPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val metalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#94A3B8") }
    private val thrusterPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(85, 0, 0, 0) }
    private val ledPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    private var runningAnimations = true

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        runningAnimations = true
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        runningAnimations = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 4f || h <= 4f) return

        val now = AnimationUtils.currentAnimationTimeMillis()
        val rawT = (now - startTimeMs) / 1000f
        val shouldAnimateIdle = idleAnimationsEnabled || mascotState != MascotState.IDLE || isDragging
        val t = if (shouldAnimateIdle) rawT * animationSpeedMultiplier.coerceIn(0.4f, 2.2f) else 0f

        ensureShaders(w, h)
        if (shouldAnimateIdle) {
            updateIdleMicroBehaviors(now)
        } else {
            blinkProgress = 0f
            currentLookX *= 0.85f
            currentLookY *= 0.85f
        }

        val stateColor = resolveStateColor()
        val bobSpeed = when (mascotState) {
            MascotState.WORKING -> 5.6f
            MascotState.THINKING -> 3.6f
            MascotState.SUCCESS -> 6.8f
            MascotState.LISTENING -> 4.2f
            MascotState.PAUSED -> 1.1f
            else -> 2.4f
        }
        val bobAmp = if (!shouldAnimateIdle) 0f else h * when (mascotState) {
            MascotState.SUCCESS -> 0.055f
            MascotState.WORKING -> 0.042f
            MascotState.PAUSED -> 0.015f
            else -> 0.032f
        }
        val bobY = sin(t * bobSpeed) * bobAmp
        val swayDeg = if (!shouldAnimateIdle) 0f else when (mascotState) {
            MascotState.THINKING -> sin(t * 2.2f) * 6f
            MascotState.ERROR -> sin(t * 14f) * 4.5f
            MascotState.SUCCESS -> sin(t * 7f) * 5f
            else -> 0f
        }

        val cx = w * 0.5f
        val cy = h * 0.49f + bobY

        // Ground shadow
        val shadowScale = (1f - (bobY / (h * 0.14f))).coerceIn(0.75f, 1.15f)
        rect.set(cx - w * 0.24f * shadowScale, h * 0.87f, cx + w * 0.24f * shadowScale, h * 0.94f)
        canvas.drawOval(rect, shadowPaint)

        // Ambient halo
        val haloPulse = if (shouldAnimateIdle) {
            0.88f + 0.12f * sin(t * (if (mascotState == MascotState.LISTENING) 7f else 2.5f))
        } else 0.95f
        glowPaint.shader = RadialGradient(
            cx, cy, w * 0.47f * haloPulse,
            Color.argb(
                if (mascotState == MascotState.LISTENING) 120 else 72,
                Color.red(stateColor), Color.green(stateColor), Color.blue(stateColor)
            ),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, w * 0.47f * haloPulse, glowPaint)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(if (isDragging) 1.09f else 1f, if (isDragging) 0.92f else 1f)
        canvas.rotate((tiltDegrees + swayDeg).coerceIn(-16f, 16f))

        when (character) {
            MascotCharacter.DRONE -> drawDrone(canvas, w, h, stateColor, t)
            MascotCharacter.GHOST_ORB -> drawGhostOrb(canvas, w, h, stateColor, t)
            MascotCharacter.RETRO_BOT -> drawRetroBuddy(canvas, w, h, stateColor, t)
        }

        canvas.restore()

        if (runningAnimations) {
            val delayMs = when {
                !shouldAnimateIdle -> 260L
                mascotState == MascotState.IDLE && !isDragging -> 33L
                else -> 16L
            }
            postInvalidateDelayed(delayMs)
        }
    }

    private fun drawDrone(canvas: Canvas, w: Float, h: Float, stateColor: Int, t: Float) {
        val bodyW = w * 0.58f
        val bodyH = h * 0.42f
        val halfW = bodyW * 0.5f
        val halfH = bodyH * 0.5f

        val flameBase = halfH - h * 0.015f
        val flameLen = h * (0.11f + 0.04f * sin(t * 24f)) * when (mascotState) {
            MascotState.WORKING -> 1.35f
            MascotState.SUCCESS -> 1.25f
            MascotState.PAUSED -> 0.55f
            else -> 0.95f
        }
        drawThrusterCone(canvas, -halfW * 0.46f, flameBase, w * 0.11f, flameLen, stateColor)
        drawThrusterCone(canvas, halfW * 0.46f, flameBase, w * 0.11f, flameLen * 0.96f, secondaryAccentColor)

        val antTilt = sin(t * 3.1f) * w * 0.025f
        val antTopY = -halfH - h * 0.13f
        metalPaint.strokeWidth = (w * 0.032f).coerceAtLeast(2f)
        metalPaint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(0f, -halfH + h * 0.015f, antTilt, antTopY, metalPaint)

        ledPaint.color = stateColor
        canvas.drawCircle(antTilt, antTopY, w * 0.056f, ledPaint)
        ledPaint.color = Color.argb(190, 255, 255, 255)
        canvas.drawCircle(antTilt - w * 0.016f, antTopY - w * 0.016f, w * 0.018f, ledPaint)

        val podW = w * 0.085f
        val podH = h * 0.17f
        rect.set(-halfW - podW * 0.72f, -podH * 0.5f, -halfW + podW * 0.3f, podH * 0.5f)
        canvas.drawRoundRect(rect, podW * 0.5f, podW * 0.5f, earPaint)
        rect.set(halfW - podW * 0.3f, -podH * 0.5f, halfW + podW * 0.72f, podH * 0.5f)
        canvas.drawRoundRect(rect, podW * 0.5f, podW * 0.5f, earPaint)

        ledPaint.color = stateColor
        canvas.drawCircle(-halfW - podW * 0.25f, 0f, podW * 0.16f, ledPaint)
        canvas.drawCircle(halfW + podW * 0.25f, 0f, podW * 0.16f, ledPaint)

        bodyPaint.shader = droneBodyShader
        rect.set(-halfW, -halfH, halfW, halfH)
        canvas.drawRoundRect(rect, halfH * 0.78f, halfH * 0.78f, bodyPaint)
        bodyStrokePaint.strokeWidth = (w * 0.018f).coerceAtLeast(1.4f)
        bodyStrokePaint.color = Color.argb(175, Color.red(stateColor), Color.green(stateColor), Color.blue(stateColor))
        canvas.drawRoundRect(rect, halfH * 0.78f, halfH * 0.78f, bodyStrokePaint)

        rect.set(-halfW * 0.68f, -halfH * 0.84f, halfW * 0.58f, -halfH * 0.50f)
        canvas.drawOval(rect, bodyHighlightPaint)

        val visorHalfW = halfW * 0.80f
        val visorHalfH = halfH * 0.56f
        rect.set(-visorHalfW, -visorHalfH * 0.86f, visorHalfW, visorHalfH * 1.04f)
        canvas.drawRoundRect(rect, visorHalfH * 0.62f, visorHalfH * 0.62f, visorPaint)

        drawVisorFace(canvas, visorHalfW, visorHalfH, stateColor, t)
    }

    private fun drawGhostOrb(canvas: Canvas, w: Float, h: Float, stateColor: Int, t: Float) {
        val r = minOf(w, h) * 0.29f
        // Translucent glowing tail wisp
        val wave = sin(t * 4.5f) * r * 0.14f
        path.reset()
        path.moveTo(-r * 0.88f, r * 0.1f)
        path.quadTo(-r * 0.92f, r * 0.95f, -r * 0.45f, r * 0.9f + wave)
        path.quadTo(-r * 0.12f, r * 1.25f - wave, 0f, r * 0.95f)
        path.quadTo(r * 0.28f, r * 1.25f + wave, r * 0.52f, r * 0.88f - wave)
        path.quadTo(r * 0.92f, r * 0.92f, r * 0.88f, r * 0.1f)
        path.arcTo(RectF(-r * 0.96f, -r * 0.96f, r * 0.96f, r * 0.96f), 0f, -180f, false)
        path.close()

        if (cachedOrbWidth != w.toInt() || cachedOrbHeight != h.toInt() ||
            cachedOrbPrimary != stateColor || cachedOrbSecondary != secondaryAccentColor
        ) {
            cachedOrbWidth = w.toInt()
            cachedOrbHeight = h.toInt()
            cachedOrbPrimary = stateColor
            cachedOrbSecondary = secondaryAccentColor
            orbBodyShader = LinearGradient(
                0f, -r, 0f, r * 1.1f,
                intArrayOf(
                    Color.argb(245, 240, 249, 255),
                    Color.argb(215, Color.red(stateColor), Color.green(stateColor), Color.blue(stateColor)),
                    Color.argb(120, Color.red(secondaryAccentColor), Color.green(secondaryAccentColor), Color.blue(secondaryAccentColor))
                ),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        bodyPaint.shader = orbBodyShader
        canvas.drawPath(path, bodyPaint)
        bodyStrokePaint.strokeWidth = (w * 0.018f).coerceAtLeast(1.4f)
        bodyStrokePaint.color = Color.argb(180, 255, 255, 255)
        canvas.drawPath(path, bodyStrokePaint)

        // Soft glossy highlight
        rect.set(-r * 0.55f, -r * 0.72f, r * 0.15f, -r * 0.36f)
        canvas.drawOval(rect, bodyHighlightPaint)

        // Dark expressive face directly on orb
        drawVisorFace(canvas, r * 0.68f, r * 0.52f, Color.parseColor("#0B1324"), t)
    }

    private fun drawRetroBuddy(canvas: Canvas, w: Float, h: Float, stateColor: Int, t: Float) {
        val halfW = w * 0.31f
        val halfH = h * 0.25f

        // Little hover stand base
        rect.set(-halfW * 0.45f, halfH + h * 0.03f, halfW * 0.45f, halfH + h * 0.09f)
        canvas.drawRoundRect(rect, 8f, 8f, earPaint)
        ledPaint.color = stateColor
        canvas.drawCircle(0f, halfH + h * 0.06f, w * 0.025f, ledPaint)

        // Dual playful antennas
        metalPaint.strokeWidth = (w * 0.024f).coerceAtLeast(2f)
        val swing = sin(t * 3.8f) * w * 0.02f
        canvas.drawLine(-halfW * 0.45f, -halfH, -halfW * 0.62f + swing, -halfH - h * 0.11f, metalPaint)
        canvas.drawLine(halfW * 0.45f, -halfH, halfW * 0.62f - swing, -halfH - h * 0.11f, metalPaint)
        ledPaint.color = stateColor
        canvas.drawCircle(-halfW * 0.62f + swing, -halfH - h * 0.11f, w * 0.034f, ledPaint)
        ledPaint.color = secondaryAccentColor
        canvas.drawCircle(halfW * 0.62f - swing, -halfH - h * 0.11f, w * 0.034f, ledPaint)

        // Classic rounded monitor shell
        bodyPaint.shader = droneBodyShader
        rect.set(-halfW, -halfH, halfW, halfH)
        canvas.drawRoundRect(rect, w * 0.08f, w * 0.08f, bodyPaint)
        bodyStrokePaint.strokeWidth = (w * 0.02f).coerceAtLeast(1.5f)
        bodyStrokePaint.color = stateColor
        canvas.drawRoundRect(rect, w * 0.08f, w * 0.08f, bodyStrokePaint)

        // Inner CRT screen bezel
        val sx = halfW * 0.80f
        val sy = halfH * 0.72f
        rect.set(-sx, -sy, sx, sy)
        canvas.drawRoundRect(rect, w * 0.045f, w * 0.045f, visorPaint)

        drawVisorFace(canvas, sx * 0.85f, sy * 0.78f, stateColor, t)
    }

    private fun drawThrusterCone(
        canvas: Canvas,
        centerX: Float,
        topY: Float,
        width: Float,
        height: Float,
        color: Int
    ) {
        thrusterPaint.shader = LinearGradient(
            centerX, topY, centerX, topY + height,
            Color.argb(225, Color.red(color), Color.green(color), Color.blue(color)),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        path.reset()
        path.moveTo(centerX - width * 0.5f, topY)
        path.lineTo(centerX + width * 0.5f, topY)
        path.lineTo(centerX, topY + height)
        path.close()
        canvas.drawPath(path, thrusterPaint)
    }

    private fun drawVisorFace(
        canvas: Canvas,
        visorHalfW: Float,
        visorHalfH: Float,
        faceColor: Int,
        t: Float
    ) {
        val eyeOffsetX = visorHalfW * 0.44f
        val eyeCenterY = visorHalfH * 0.05f + currentLookY * visorHalfH * 0.22f
        val lookX = currentLookX * visorHalfW * 0.16f
        val baseEyeW = visorHalfW * 0.24f
        val baseEyeH = visorHalfH * 0.36f * (1f - blinkProgress * 0.88f)

        eyePaint.color = faceColor
        eyePaint.style = Paint.Style.FILL
        eyeGlowPaint.color = Color.argb(80, Color.red(faceColor), Color.green(faceColor), Color.blue(faceColor))

        when (mascotState) {
            MascotState.SUCCESS -> {
                eyePaint.style = Paint.Style.STROKE
                eyePaint.strokeWidth = (baseEyeW * 0.42f).coerceAtLeast(3f)
                eyePaint.strokeCap = Paint.Cap.ROUND
                listOf(-eyeOffsetX, eyeOffsetX).forEach { ox ->
                    rect.set(
                        ox - baseEyeW * 1.1f, eyeCenterY - baseEyeH * 0.55f,
                        ox + baseEyeW * 1.1f, eyeCenterY + baseEyeH * 1.25f
                    )
                    canvas.drawArc(rect, 200f, 140f, false, eyePaint)
                }
                eyePaint.style = Paint.Style.FILL
            }

            MascotState.PAUSED -> {
                // Sleepy horizontal dash eyes
                listOf(-eyeOffsetX, eyeOffsetX).forEach { ox ->
                    rect.set(
                        ox - baseEyeW * 1.05f, eyeCenterY - baseEyeH * 0.2f,
                        ox + baseEyeW * 1.05f, eyeCenterY + baseEyeH * 0.2f
                    )
                    canvas.drawRoundRect(rect, baseEyeW, baseEyeW, eyePaint)
                }
            }

            MascotState.THINKING -> {
                val scan = sin(t * 5.2f) * visorHalfW * 0.18f
                val pulseH = baseEyeH * (0.72f + 0.28f * cos(t * 6f))
                listOf(-eyeOffsetX, eyeOffsetX).forEach { ox ->
                    rect.set(
                        ox + scan - baseEyeW * 0.9f, eyeCenterY - pulseH * 0.85f,
                        ox + scan + baseEyeW * 0.9f, eyeCenterY + pulseH * 0.85f
                    )
                    canvas.drawRoundRect(rect, baseEyeW, baseEyeW, eyePaint)
                }
            }

            MascotState.ERROR -> {
                eyePaint.style = Paint.Style.STROKE
                eyePaint.strokeWidth = (baseEyeW * 0.36f).coerceAtLeast(2.8f)
                eyePaint.strokeCap = Paint.Cap.ROUND
                val r = baseEyeW * 0.82f
                listOf(-eyeOffsetX, eyeOffsetX).forEach { ox ->
                    canvas.drawLine(ox - r, eyeCenterY - r, ox + r, eyeCenterY + r, eyePaint)
                    canvas.drawLine(ox + r, eyeCenterY - r, ox - r, eyeCenterY + r, eyePaint)
                }
                eyePaint.style = Paint.Style.FILL
            }

            MascotState.LISTENING -> {
                val pulse = 1.0f + 0.16f * sin(t * 9f)
                listOf(-eyeOffsetX, eyeOffsetX).forEach { ox ->
                    val rx = baseEyeW * 1.15f * pulse
                    val ry = baseEyeH * 1.12f * pulse
                    rect.set(ox - rx * 1.35f, eyeCenterY - ry * 1.35f, ox + rx * 1.35f, eyeCenterY + ry * 1.35f)
                    canvas.drawOval(rect, eyeGlowPaint)
                    rect.set(ox - rx, eyeCenterY - ry, ox + rx, eyeCenterY + ry)
                    canvas.drawOval(rect, eyePaint)
                    if (character != MascotCharacter.GHOST_ORB) {
                        ledPaint.color = Color.argb(220, 255, 255, 255)
                        canvas.drawCircle(ox - rx * 0.28f, eyeCenterY - ry * 0.28f, rx * 0.28f, ledPaint)
                    }
                }
            }

            MascotState.CONFIRMING -> {
                listOf(-eyeOffsetX, eyeOffsetX).forEach { ox ->
                    rect.set(ox - baseEyeW, eyeCenterY - baseEyeH, ox + baseEyeW, eyeCenterY + baseEyeH)
                    canvas.drawRoundRect(rect, baseEyeW, baseEyeW, eyePaint)
                }
                canvas.drawCircle(0f, visorHalfH * 0.56f, baseEyeW * 0.28f, eyePaint)
            }

            MascotState.WORKING -> {
                listOf(-eyeOffsetX, eyeOffsetX).forEachIndexed { idx, ox ->
                    val dx = ox + lookX * 0.6f
                    rect.set(dx - baseEyeW * 1.05f, eyeCenterY - baseEyeH * 0.68f, dx + baseEyeW * 1.05f, eyeCenterY + baseEyeH * 0.68f)
                    canvas.drawRoundRect(rect, baseEyeW * 0.6f, baseEyeW * 0.6f, eyePaint)
                    if (character != MascotCharacter.GHOST_ORB) {
                        ledPaint.color = Color.argb(210, 255, 255, 255)
                        val offsetDir = if (idx == 0) 0.1f else -0.1f
                        canvas.drawCircle(dx + baseEyeW * offsetDir, eyeCenterY - baseEyeH * 0.2f, baseEyeW * 0.24f, ledPaint)
                    }
                }
            }

            MascotState.IDLE -> {
                listOf(-eyeOffsetX, eyeOffsetX).forEach { ox ->
                    val dx = ox + lookX
                    rect.set(dx - baseEyeW * 1.25f, eyeCenterY - baseEyeH * 1.25f, dx + baseEyeW * 1.25f, eyeCenterY + baseEyeH * 1.25f)
                    canvas.drawOval(rect, eyeGlowPaint)
                    rect.set(dx - baseEyeW, eyeCenterY - baseEyeH, dx + baseEyeW, eyeCenterY + baseEyeH)
                    canvas.drawRoundRect(rect, baseEyeW, baseEyeW, eyePaint)
                    if (blinkProgress < 0.5f && character != MascotCharacter.GHOST_ORB) {
                        ledPaint.color = Color.argb(225, 255, 255, 255)
                        canvas.drawCircle(dx - baseEyeW * 0.26f, eyeCenterY - baseEyeH * 0.3f, baseEyeW * 0.28f, ledPaint)
                    }
                }
            }
        }
    }

    private fun updateIdleMicroBehaviors(nowMs: Long) {
        if (nowMs >= nextBlinkMs) {
            val elapsed = (nowMs - nextBlinkMs).toFloat()
            val duration = 180f
            if (elapsed <= duration) {
                blinkProgress = sin((elapsed / duration) * Math.PI).toFloat()
            } else {
                blinkProgress = 0f
                nextBlinkMs = nowMs + 2600L + (nowMs % 2800L)
            }
        }
        if (nowMs >= nextLookMs) {
            lookTargetX = (((nowMs / 7) % 100) / 100f - 0.5f) * 1.6f
            lookTargetY = (((nowMs / 13) % 100) / 100f - 0.5f) * 1.1f
            nextLookMs = nowMs + 2100L + (nowMs % 2600L)
        }
        currentLookX += (lookTargetX - currentLookX) * 0.08f
        currentLookY += (lookTargetY - currentLookY) * 0.08f
    }

    private fun resolveStateColor(): Int = when (mascotState) {
        MascotState.SUCCESS -> Color.parseColor("#34D399")
        MascotState.ERROR -> Color.parseColor("#FB7185")
        MascotState.CONFIRMING -> Color.parseColor("#FBBF24")
        MascotState.PAUSED -> Color.parseColor("#FBBF24")
        MascotState.LISTENING -> Color.parseColor("#A78BFA")
        MascotState.WORKING -> secondaryAccentColor
        else -> primaryAccentColor
    }

    private fun ensureShaders(w: Float, h: Float) {
        if (cachedWidth == w.toInt() && cachedHeight == h.toInt()) return
        cachedWidth = w.toInt()
        cachedHeight = h.toInt()

        val halfH = h * 0.21f
        droneBodyShader = LinearGradient(
            0f, -halfH, 0f, halfH,
            intArrayOf(
                Color.parseColor("#F8FAFC"),
                Color.parseColor("#CBD5E1"),
                Color.parseColor("#64748B")
            ),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        bodyPaint.shader = droneBodyShader

        visorPaint.shader = LinearGradient(
            0f, -halfH * 0.55f, 0f, halfH * 0.6f,
            Color.parseColor("#0B1324"),
            Color.parseColor("#16233B"),
            Shader.TileMode.CLAMP
        )
    }
}
