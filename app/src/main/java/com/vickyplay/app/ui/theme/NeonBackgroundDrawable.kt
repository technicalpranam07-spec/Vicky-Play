package com.vickyplay.app.ui.theme

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator
import kotlin.math.sin
import kotlin.random.Random

class NeonBackgroundDrawable : Drawable() {
    private val density = android.content.res.Resources.getSystem().displayMetrics.density
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }
    private val rect = RectF()
    private val wavePath = Path()

    private var cachedBounds: android.graphics.Rect? = null
    private var radialGradient: RadialGradient? = null

    private val random = Random(1701)
    private val particles = Array(PARTICLE_COUNT) {
        Particle(
            x = random.nextFloat(),
            y = random.nextFloat(),
            speed = 0.006f + random.nextFloat() * 0.02f,
            radius = (0.7f + random.nextFloat() * 1.9f) * density,
            alpha = 40 + random.nextInt(120),
            drift = random.nextFloat() * 6.28f,
        )
    }
    private val streaks = Array(STREAK_COUNT) {
        Streak(
            startX = random.nextFloat(),
            startY = 0.1f + random.nextFloat() * 0.7f,
            length = 0.18f + random.nextFloat() * 0.3f,
            speed = 0.02f + random.nextFloat() * 0.05f,
            alpha = 20 + random.nextInt(45),
        )
    }

    private var phase = 0f
    private var animator: ValueAnimator? = null

    init {
        basePaint.color = Color.parseColor("#030305")
    }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        cachedBounds = android.graphics.Rect(bounds)
        rect.set(bounds)
        radialGradient = RadialGradient(
            rect.centerX(),
            rect.top + rect.height() * 0.12f,
            rect.width() * 0.9f,
            intArrayOf(Color.parseColor("#33FF101C"), Color.parseColor("#14FF101C"), Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        if (cachedBounds != bounds) onBoundsChange(bounds)
        ensureAnimator()

        canvas.drawRect(rect, basePaint)

        glowPaint.shader = radialGradient
        canvas.drawRect(rect, glowPaint)

        drawWaves(canvas)
        drawStreaks(canvas)
        drawParticles(canvas)
    }

    private fun drawWaves(canvas: Canvas) {
        for (layer in 0 until 2) {
            wavePath.reset()
            val yBase = rect.bottom - rect.height() * (0.08f + layer * 0.06f)
            val amplitude = (12f + layer * 8f) * density
            wavePath.moveTo(rect.left, yBase)
            var x = rect.left
            val step = rect.width() / 48f
            while (x <= rect.right + step) {
                val y = yBase + sin((x / rect.width()) * 6.28f * 2f + phase * 6.28f + layer).toFloat() * amplitude
                wavePath.lineTo(x, y)
                x += step
            }
            wavePaint.color = if (layer == 0) {
                Color.parseColor("#3DFF101C")
            } else {
                Color.parseColor("#22FF2638")
            }
            wavePaint.alpha = if (layer == 0) 70 else 45
            canvas.drawPath(wavePath, wavePaint)
        }
    }

    private fun drawStreaks(canvas: Canvas) {
        for (streak in streaks) {
            val travel = (streak.startX + phase * streak.speed * 4f) % 1.4f - 0.2f
            val startX = rect.left + travel * rect.width()
            val startY = rect.top + streak.startY * rect.height()
            val endX = startX + streak.length * rect.width()
            val endY = startY - streak.length * rect.height() * 0.22f
            streakPaint.shader = LinearGradient(
                startX,
                startY,
                endX,
                endY,
                intArrayOf(Color.TRANSPARENT, Color.parseColor("#55FF101C"), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP,
            )
            streakPaint.strokeWidth = 1.6f * density
            streakPaint.alpha = streak.alpha
            canvas.drawLine(startX, startY, endX, endY, streakPaint)
        }
    }

    private fun drawParticles(canvas: Canvas) {
        for (particle in particles) {
            val y = ((particle.y - phase * particle.speed * 6f) % 1.1f + 1.1f) % 1.1f
            val x = (particle.x + sin(phase * 6.28f + particle.drift).toFloat() * 0.02f) % 1f
            particlePaint.color = Color.parseColor("#FF2638")
            particlePaint.alpha = particle.alpha
            canvas.drawCircle(
                rect.left + x * rect.width(),
                rect.top + y * rect.height(),
                particle.radius,
                particlePaint,
            )
        }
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
            duration = 16000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
    }

    override fun setAlpha(alpha: Int) {
        basePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        basePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    private data class Particle(
        val x: Float,
        val y: Float,
        val speed: Float,
        val radius: Float,
        val alpha: Int,
        val drift: Float,
    )

    private data class Streak(
        val startX: Float,
        val startY: Float,
        val length: Float,
        val speed: Float,
        val alpha: Int,
    )

    private companion object {
        const val PARTICLE_COUNT = 18
        const val STREAK_COUNT = 3
    }
}
