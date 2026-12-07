package com.maheshsharan.tel2what.ui.custom

import android.content.Context
import android.content.res.Configuration
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.maheshsharan.tel2what.R

/**
 * Lifecycle-safe shimmer skeleton View powered by [ShimmerDrawable].
 * Automatically starts animation when attached/visible and stops when detached or hidden.
 */
class ShimmerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val shimmerDrawable = ShimmerDrawable()

    init {
        val isDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val base = ContextCompat.getColor(
            context,
            if (isDark) R.color.shimmer_base_dark else R.color.shimmer_base_light
        )
        val highlight = ContextCompat.getColor(
            context,
            if (isDark) R.color.shimmer_highlight_dark else R.color.shimmer_highlight_light
        )
        shimmerDrawable.setColors(base, highlight)
        background = shimmerDrawable
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (visibility == VISIBLE) {
            shimmerDrawable.start()
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow) {
            shimmerDrawable.start()
        } else {
            shimmerDrawable.stop()
        }
    }

    override fun onDetachedFromWindow() {
        shimmerDrawable.stop()
        super.onDetachedFromWindow()
    }
}
