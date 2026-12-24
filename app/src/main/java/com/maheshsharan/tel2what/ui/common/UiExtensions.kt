package com.maheshsharan.tel2what.ui.common

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.IdRes
import androidx.annotation.RawRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.children
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieDrawable
import com.bumptech.glide.Glide
import com.bumptech.glide.signature.ObjectKey
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.Tel2WhatApplication
import com.maheshsharan.tel2what.databinding.ViewStateEmptyBinding
import com.maheshsharan.tel2what.di.AppContainer
import java.io.File
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

fun Fragment.requireAppContainer(): AppContainer {
    return (requireContext().applicationContext as Tel2WhatApplication).container
}

inline fun <reified VM : ViewModel> simpleViewModelFactory(
    crossinline creator: () -> VM
): ViewModelProvider.Factory {
    return object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(VM::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return creator() as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}

fun <T> Fragment.collectWithLifecycle(
    flow: Flow<T>,
    minActiveState: Lifecycle.State = Lifecycle.State.STARTED,
    collector: suspend (T) -> Unit
) {
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(minActiveState) {
            flow.collect { collector(it) }
        }
    }
}

/**
 * Follows [actionId] only when it exists on the current destination. A second tap, or a
 * callback that lands after we already left, is ignored instead of crashing with
 * "action ... cannot be found from the current destination".
 */
fun Fragment.navigateSafely(@IdRes actionId: Int, args: Bundle? = null) {
    if (view == null) return
    val controller = findNavController()
    if (controller.currentDestination?.getAction(actionId) == null) return
    controller.navigate(actionId, args)
}

/** Loads a local sticker/tray file; keyed on last-modified so overwritten files never show stale. */
fun ImageView.loadStickerFile(path: String, animate: Boolean = false) {
    val file = File(path)
    val request = Glide.with(this).load(file).signature(ObjectKey(file.lastModified()))
    (if (animate) request else request.dontAnimate()).into(this)
}

/**
 * Cancels this view's Glide load. Lists recycle their rows while the activity is being destroyed,
 * where Glide.with(view) throws "You cannot start a load for a destroyed activity".
 */
fun ImageView.clearImage() = Glide.with(context.applicationContext).clear(this)

/** Puts side-by-side views under each other when large text would break them. Stretched ones stay full width. */
fun LinearLayout.stackForLargeText() {
    if (resources.configuration.fontScale < 1.3f) return
    orientation = LinearLayout.VERTICAL
    val gap = (8 * resources.displayMetrics.density).toInt()
    children.forEachIndexed { i, child ->
        val width = if (child.layoutParams.width == 0) LinearLayout.LayoutParams.MATCH_PARENT else child.layoutParams.width
        child.layoutParams = LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = if (i == 0) 0 else gap }
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}

/**
 * Loops one of the duck animations. With [idleFrom], the frames before it play once as an intro.
 * Lottie shows the last frame instead when the user has turned system animations off.
 */
fun LottieAnimationView.showDuck(@RawRes art: Int, idleFrom: Int = 0) {
    if (tag == art) return
    tag = art
    // The chat bubble and the link in the artwork are real text.
    ResourcesCompat.getFont(context, R.font.app_sans)?.let { setFontMap(mapOf("Manrope" to Typeface.create(it, 700, false))) }
    setAnimation(art)
    repeatCount = LottieDrawable.INFINITE
    if (idleFrom > 0) {
        addAnimatorListener(object : AnimatorListenerAdapter() {
            override fun onAnimationRepeat(animation: Animator) = setMinFrame(idleFrom)
        })
    }
    playAnimation()
}

/** Swaps the small icon of an empty state for the duck when there is room for it. */
fun ViewStateEmptyBinding.showDuck() {
    if (root.resources.configuration.screenHeightDp < 480) return
    imgEmptyIcon.visibility = View.GONE
    animEmpty.visibility = View.VISIBLE
    animEmpty.showDuck(R.raw.duck_empty)
}
