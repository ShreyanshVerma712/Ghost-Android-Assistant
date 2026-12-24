package com.ghost.assistant.mascot

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * Brief expanding translucent ring rendered where GHOST performs a tap or click.
 */
class ClickIndicatorView(
    context: Context,
    private val accentColor: Int = Color.parseColor("#38E8FF")
) : View(context) {

    private var progress = 0f

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun play(onFinished: () -> Unit) {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    onFinished()
                }
            })
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width * 0.5f
        val cy = height * 0.5f
        val maxR = minOf(width, height) * 0.45f
        val alpha = ((1f - progress) * 235).toInt().coerceIn(0, 255)

        ringPaint.color = Color.argb(alpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        ringPaint.strokeWidth = (7f * (1f - progress * 0.6f)).coerceAtLeast(2f)
        canvas.drawCircle(cx, cy, maxR * (0.28f + 0.72f * progress), ringPaint)

        dotPaint.color = Color.argb((alpha * 0.45f).toInt(), Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        canvas.drawCircle(cx, cy, maxR * 0.22f * (1f - progress * 0.5f), dotPaint)
    }
}
