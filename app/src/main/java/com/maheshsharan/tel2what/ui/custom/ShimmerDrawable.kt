package com.maheshsharan.tel2what.ui.custom

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator

/** Skeleton-loading sweep. The gradient is built once per size and only moved each frame. */
class ShimmerDrawable : Drawable(), Animatable {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaderMatrix = Matrix()
    private var shimmerOffset = 0f
    private var baseColor = Color.LTGRAY
    private var highlightColor = Color.WHITE

    private val animator = ValueAnimator.ofFloat(-1f, 2f).apply {
        duration = 1200
        interpolator = LinearInterpolator()
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener {
            shimmerOffset = it.animatedValue as Float
            invalidateSelf()
        }
    }

    fun setColors(base: Int, highlight: Int) {
        baseColor = base
        highlightColor = highlight
        buildShader()
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        buildShader()
    }

    private fun buildShader() {
        val width = bounds.width() * 0.4f
        paint.shader = if (width > 0f) {
            LinearGradient(
                0f, 0f, width, 0f,
                intArrayOf(baseColor, highlightColor, baseColor), floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            null
        }
    }

    override fun draw(canvas: Canvas) {
        val shader = paint.shader ?: return
        val width = bounds.width().toFloat()
        val shimmerWidth = width * 0.4f
        shaderMatrix.setTranslate(bounds.left + (width + shimmerWidth) * shimmerOffset - shimmerWidth, 0f)
        shader.setLocalMatrix(shaderMatrix)
        canvas.drawRect(bounds, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun start() {
        if (!animator.isStarted) animator.start()
    }

    override fun stop() {
        animator.cancel()
    }

    override fun isRunning(): Boolean = animator.isRunning
}
