package com.maheshsharan.tel2what.ui.common

import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.IdRes
import androidx.core.view.children
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.bumptech.glide.signature.ObjectKey
import java.io.File
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.maheshsharan.tel2what.Tel2WhatApplication
import com.maheshsharan.tel2what.di.AppContainer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Locale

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
