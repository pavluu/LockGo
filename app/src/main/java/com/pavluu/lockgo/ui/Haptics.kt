// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

internal val LocalHapticsEnabled = compositionLocalOf { true }

internal class Haptics(private val view: View, private val enabled: Boolean = true) {
    private fun play(type: Int) {
        if (enabled) view.performHapticFeedback(type)
    }

    fun tick() = play(
        if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK,
    )

    fun toggle(on: Boolean) = play(
        if (on) {
            if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CONTEXT_CLICK
        } else {
            if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
        },
    )

    fun press() = play(HapticFeedbackConstants.CONTEXT_CLICK)

    fun confirm() = play(HapticFeedbackConstants.CONFIRM)

    fun reject() = play(HapticFeedbackConstants.REJECT)

    fun longPress() = play(HapticFeedbackConstants.LONG_PRESS)
}

@Composable
internal fun rememberHaptics(): Haptics {
    val view = LocalView.current
    val enabled = LocalHapticsEnabled.current
    return remember(view, enabled) { Haptics(view, enabled) }
}
