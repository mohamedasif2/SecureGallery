package com.example.securegallery.core.security

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

/**
 * Reference-counted helper so nested vault composables never clear FLAG_SECURE prematurely
 * when transitioning between Vault Album List -> Vault Grid -> Vault Fullscreen Viewer.
 */
object FlagSecureController {
    private var activeCount = 0

    fun acquire(activity: Activity) {
        activeCount++
        if (activeCount == 1) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun release(activity: Activity) {
        if (activeCount > 0) {
            activeCount--
        }
        if (activeCount == 0) {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

/**
 * Blocks screenshots, screen recordings, and Recent-Apps preview thumbnails while active.
 */
@Composable
fun FlagSecureEffect(enabled: Boolean = true) {
    val context = LocalContext.current
    DisposableEffect(context, enabled) {
        val activity = context.findActivity()
        if (enabled && activity != null) {
            FlagSecureController.acquire(activity)
        }
        onDispose {
            if (enabled && activity != null) {
                FlagSecureController.release(activity)
            }
        }
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

