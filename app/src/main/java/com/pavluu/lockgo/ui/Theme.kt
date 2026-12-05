// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.ui

import android.content.res.Configuration
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pavluu.lockgo.domain.ThemeMode
import com.pavluu.lockgo.lockGo
import kotlinx.coroutines.flow.map

fun ComponentActivity.lockGoEdgeToEdge(
    dark: Boolean = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES,
) {
    val transparent = android.graphics.Color.TRANSPARENT
    val style = if (dark) SystemBarStyle.dark(transparent)
    else SystemBarStyle.light(transparent, transparent)
    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    window.isNavigationBarContrastEnforced = false
}

internal fun ThemeMode.dark(systemDark: Boolean) = when (this) {
    ThemeMode.Dark -> true
    ThemeMode.Light -> false
    ThemeMode.System -> systemDark
}

@Composable
fun LockGoTheme(mode: ThemeMode = ThemeMode.System, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = mode.dark(isSystemInDarkTheme())
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dark -> dynamicDarkColorScheme(context).lifted()
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicLightColorScheme(context)
        dark -> darkColorScheme().lifted()
        else -> expressiveLightColorScheme()
    }
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive()) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer, content = content)
    }
}

private fun ColorScheme.lifted(amount: Float = 0.06f): ColorScheme {
    fun up(color: androidx.compose.ui.graphics.Color) = lerp(color, onSurface, amount)
    return copy(
        surface = up(surface), surfaceDim = up(surfaceDim), surfaceBright = up(surfaceBright),
        surfaceContainerLowest = up(surfaceContainerLowest), surfaceContainerLow = up(surfaceContainerLow),
        surfaceContainer = up(surfaceContainer), surfaceContainerHigh = up(surfaceContainerHigh),
        surfaceContainerHighest = up(surfaceContainerHighest),
    )
}

@Composable
fun DeviceLockGoTheme(activity: ComponentActivity, content: @Composable () -> Unit) {
    val store = activity.lockGo.settings
    val themes = remember(store) { store.states.map { it.theme } }
    val stored by themes.collectAsStateWithLifecycle<ThemeMode?>(initialValue = null)
    val mode = stored
    val dark = (mode ?: ThemeMode.System).dark(isSystemInDarkTheme())
    LaunchedEffect(dark) { activity.lockGoEdgeToEdge(dark) }

    if (mode != null) LockGoTheme(mode, content)
}
