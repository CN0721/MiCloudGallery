package com.micloud.gallery.ui

import android.view.HapticFeedbackConstants
import android.view.View

object Haptics {
    @Volatile
    var level: String = "medium"

    fun perform(view: View, strong: Boolean = false) {
        if (level == "off") return
        val constant = when (level) {
            "light" -> if (strong) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.KEYBOARD_TAP
            else -> if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CONTEXT_CLICK
        }
        runCatching { view.performHapticFeedback(constant) }
    }
}
