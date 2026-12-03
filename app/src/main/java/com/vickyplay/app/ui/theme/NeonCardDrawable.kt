package com.vickyplay.app.ui.theme

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator

class NeonCardDrawable : Drawable() {
    private val density = android.content.res.Resources.getSystem().displayMetrics.density
    private val radius = 18f * density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val matrix = Matrix()

    private val rect = RectF()
    private var cachedBounds: Rect? = null
    private var fillGradient: LinearGradient? = null
    private var highlightGradient: LinearGradient? = null

    private val sweepGradient = SweepGradient(
        0f,
        0f,
        intArrayOf(
            Color.TRANSPARENT,
            Color.parseColor("#66FF101C"),
            Color.parseColor("#FFFF2638"),
            Color.WHITE,
            Color.parseColor("#FFFF101C"),
            Color.TRANSPARENT,
        ),
        floatArrayOf(0f, 0.16f, 0.34f, 0.5f, 0.64f, 1f),
    )

    private var phase = 0f
    private var animator: ValueAnimator? = null

    init {
        glowPaint.color = Color.parseColor("#FF101C")
        borderPaint.color = Color.parseColor("#FF2638")
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        cachedBounds = Rect(bounds)
        val pad = 6f * density
        rect.set(
            bounds.left + pad,
            bounds.top + pad,
            bounds.right - pad,
            bounds.bottom - pad,
        )
        fillGradient = LinearGradient(
            rect.left,
            rect.top,
            rect.right,
            rect.bottom,
            intArrayOf(Color.parseColor("#0E0E18"), Color.parseColor("#07070B"), Color.parseColor("#040406")),
            null,
            Shader.TileMode.CLAMP,
        )
        highlightGradient = LinearGradient(
            rect.left,
            rect.top,
            rect.right,
            rect.top,
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#66FFFFFF"), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        if (cachedBounds != bounds) onBoundsChange(bounds)
        ensureAnimator()

        val centerX = rect.centerX()
        val centerY = rect.centerY()

        fillPaint.shader = fillGradient
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        matrix.setTranslate(centerX, centerY)
        matrix.preRotate(phase * 360f)
        sweepGradient.setLocalMatrix(matrix)

        glowPaint.shader = sweepGradient
        glowPaint.strokeWidth = 8f * density
        glowPaint.alpha = 60
        canvas.drawRoundRect(rect, radius, radius, glowPaint)

        glowPaint.strokeWidth = 4f * density
        glowPaint.alpha = 110
        canvas.drawRoundRect(rect, radius, radius, glowPaint)

        borderPaint.shader = sweepGradient
        borderPaint.strokeWidth = 1.6f * density
        borderPaint.alpha = 255
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        highlightPaint.shader = highlightGradient
        highlightPaint.strokeWidth = 1f * density
        canvas.drawLine(
            rect.left + radius,
            rect.top + 1.2f * density,
            rect.right - radius,
            rect.top + 1.2f * density,
            highlightPaint,
        )
    }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        if (visible) {
            ensureAnimator()
            animator?.resume()
        } else {
            animator?.pause()
        }
        return super.setVisible(visible, restart)
    }

    private fun ensureAnimator() {
        if (animator != null) return
        val animationsEnabled = runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
        if (!animationsEnabled) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 5200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
    }

    override fun getOutline(outline: android.graphics.Outline) {
        val b = bounds
        if (b.isEmpty) {
            outline.setEmpty()
            return
        }
        val pad = 6f * density
        outline.setRoundRect(
            b.left + pad.toInt(),
            b.top + pad.toInt(),
            b.right - pad.toInt(),
            b.bottom - pad.toInt(),
            radius,
        )
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
