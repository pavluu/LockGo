// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.pavluu.lockgo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pavluu.lockgo.R
import com.pavluu.lockgo.shield.Access
import com.pavluu.lockgo.shield.Needs
import com.pavluu.lockgo.shield.Xiaomi

internal data class PermissionGuide(
    val step: PermissionStep,
    val icon: Int,
    val title: Int,

    val headline: Int = title,
    val why: Int,
    val does: Int,
    val never: Int,
    val howTo: Int,
    val action: Int,

    val usedFor: Int? = null,
    val tip: Int? = null,
)

internal val permissionGuides: List<PermissionGuide> = listOfNotNull(
    PermissionGuide(
        step = PermissionStep.ScreenLock, icon = R.drawable.symbol_lock,
        title = R.string.permission_screen_lock,
        headline = R.string.permission_screen_lock_headline,
        why = R.string.permission_screen_lock_why,
        does = R.string.permission_screen_lock_does,
        never = R.string.permission_screen_lock_never,
        howTo = R.string.permission_screen_lock_how,
        action = R.string.set_up_screen_lock,
    ),
    PermissionGuide(
        step = PermissionStep.Notification, icon = R.drawable.symbol_shield,
        title = R.string.permission_notifications,
        headline = R.string.permission_notifications_headline,
        why = R.string.permission_notifications_why,
        does = R.string.permission_notifications_does,
        never = R.string.permission_notifications_never,
        howTo = R.string.permission_notifications_how,
        action = R.string.allow_notifications,
    ),
    PermissionGuide(
        step = PermissionStep.Usage, icon = R.drawable.symbol_search,
        title = R.string.permission_usage,
        headline = R.string.permission_usage_headline,
        why = R.string.permission_usage_why,
        does = R.string.permission_usage_does,
        never = R.string.permission_usage_never,
        howTo = R.string.permission_usage_how,
        action = R.string.open_settings,
        usedFor = R.string.feature_app_locking,
    ),
    PermissionGuide(
        step = PermissionStep.Overlay, icon = R.drawable.symbol_apps,
        title = R.string.permission_overlay,
        headline = R.string.permission_overlay_headline,
        why = R.string.permission_overlay_why,
        does = R.string.permission_overlay_does,
        never = R.string.permission_overlay_never,
        howTo = R.string.permission_overlay_how,
        action = R.string.open_settings,
        usedFor = R.string.feature_app_locking,
    ),
    PermissionGuide(
        step = PermissionStep.Popups, icon = R.drawable.symbol_apps,
        title = R.string.permission_popups,
        headline = R.string.permission_popups_headline,
        why = R.string.permission_popups_why,
        does = R.string.permission_popups_does,
        never = R.string.permission_popups_never,
        howTo = R.string.permission_popups_how,
        action = R.string.open_settings,
        usedFor = R.string.feature_app_locking,
        tip = R.string.permission_popups_tip,
    ).takeIf { Xiaomi.present },
    PermissionGuide(
        step = PermissionStep.Listener, icon = R.drawable.symbol_notifications_off,
        title = R.string.permission_listener,
        headline = R.string.permission_listener_headline,
        why = R.string.permission_listener_why,
        does = R.string.permission_listener_does,
        never = R.string.permission_listener_never,
        howTo = R.string.permission_listener_how,
        action = R.string.open_settings,
        usedFor = R.string.feature_hide_notifications,
        tip = R.string.permission_listener_tip,
    ),
    PermissionGuide(
        step = PermissionStep.Dnd, icon = R.drawable.symbol_volume_off,
        title = R.string.permission_dnd,
        headline = R.string.permission_dnd_headline,
        why = R.string.permission_dnd_why,
        does = R.string.permission_dnd_does,
        never = R.string.permission_dnd_never,
        howTo = R.string.permission_dnd_how,
        action = R.string.open_settings,
        usedFor = R.string.feature_silence_phone,
    ),
    PermissionGuide(
        step = PermissionStep.Admin, icon = R.drawable.symbol_timer,
        title = R.string.permission_admin,
        headline = R.string.permission_admin_headline,
        why = R.string.permission_admin_why,
        does = R.string.permission_admin_does,
        never = R.string.permission_admin_never,
        howTo = R.string.permission_admin_how,
        action = R.string.activate,
        usedFor = R.string.feature_timer,
    ),
)

internal fun Access.granted(step: PermissionStep): Boolean = when (step) {
    PermissionStep.ScreenLock -> auth
    PermissionStep.Notification -> notification
    PermissionStep.Usage -> usage
    PermissionStep.Overlay -> overlay
    PermissionStep.Popups -> popups != false
    PermissionStep.Listener -> listener
    PermissionStep.Dnd -> dnd
    PermissionStep.Admin -> admin
}

internal fun Access.missing(needs: Needs): List<PermissionGuide> = permissionGuides.filter {
    val needed = when (it.step) {
        PermissionStep.ScreenLock, PermissionStep.Notification -> true
        PermissionStep.Usage, PermissionStep.Overlay, PermissionStep.Popups -> needs.locking
        PermissionStep.Listener -> needs.hiding
        PermissionStep.Dnd -> needs.silence
        PermissionStep.Admin -> needs.timer
    }
    needed && !granted(it.step)
}

/** How many permissions the given needs ask for, granted or not. */
internal fun requiredCount(needs: Needs): Int = Access(
    usage = false, overlay = false, listener = false, dnd = false, notification = false, admin = false, auth = false,
    popups = false,
).missing(needs).size

/** Hero card for unfinished setup: shape badge, wavy progress and, optionally, one prominent action. */
@Composable
internal fun SetupCard(
    title: String, detail: String, done: Int, total: Int, onClick: () -> Unit,
    modifier: Modifier = Modifier, action: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val progress by animateFloatAsState(
        if (total > 0) done.toFloat() / total else 0f, WavyProgressIndicatorDefaults.ProgressAnimationSpec, label = "setup card progress")
    val click = { haptics.press(); onClick() }
    Surface(
        onClick = click, modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = MaterialTheme.shapes.extraLargeIncreased, color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Surface(Modifier.size(64.dp), shape = MaterialShapes.Cookie9Sided.toShape(), color = colors.tertiary, contentColor = colors.onTertiary) {
                    Box(contentAlignment = Alignment.Center) { Symbol(R.drawable.symbol_shield) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(stringResource(R.string.setup_progress, done, total), style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
            LinearWavyProgressIndicator(
                progress = { progress }, modifier = Modifier.fillMaxWidth(),
                color = colors.tertiary, trackColor = colors.onTertiaryContainer.copy(alpha = 0.16f),
            )
            Text(detail, style = MaterialTheme.typography.bodyMedium)
            if (action != null) {
                val height = ButtonDefaults.MediumContainerHeight
                Button(
                    onClick = click, shapes = ButtonDefaults.shapesFor(height),
                    modifier = Modifier.fillMaxWidth().heightIn(min = height),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.tertiary, contentColor = colors.onTertiary),
                ) { Text(action, style = ButtonDefaults.textStyleFor(height)) }
            }
        }
    }
}

@Composable
internal fun ColumnScope.PermissionPage(guide: PermissionGuide, granted: Boolean) {
    val colors = MaterialTheme.colorScheme
    var details by rememberSaveable(guide.step) { mutableStateOf(false) }
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val quick = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) {
        AnimatedContent(granted, label = "permission state",
            transitionSpec = { (scaleIn(spatial, initialScale = 0.6f) + fadeIn(effects)) togetherWith fadeOut(quick) }) { ok ->
            when {
                ok -> Tag(stringResource(R.string.permission_granted), colors.primaryContainer, colors.onPrimaryContainer)
                guide.usedFor != null -> Tag(stringResource(R.string.permission_feature_only, stringResource(guide.usedFor)), colors.tertiaryContainer, colors.onTertiaryContainer)
                else -> Spacer(Modifier.height(32.dp))
            }
        }
    }
    Text(stringResource(guide.headline), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMediumEmphasized,
        textAlign = TextAlign.Center)
    Text(stringResource(guide.why), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    FilledTonalButton(onClick = { details = true }, shapes = ButtonDefaults.shapes()) {
        Symbol(R.drawable.symbol_info)
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(R.string.permission_about))
    }
    guide.tip?.let { tip ->
        Surface(shape = MaterialTheme.shapes.largeIncreased, color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer) {
            Text(stringResource(tip), Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (details) LockGoSheet(stringResource(guide.title), { details = false }) {
        SegmentedGroup {
            InfoItem(0, 3, R.drawable.symbol_check, stringResource(R.string.permission_scope), stringResource(guide.does))
            InfoItem(1, 3, R.drawable.symbol_close, stringResource(R.string.permission_limits), stringResource(guide.never))
            InfoItem(2, 3, R.drawable.symbol_settings, stringResource(R.string.permission_instructions), stringResource(guide.howTo))
        }
    }
}

@Composable
private fun Tag(text: String, container: Color, content: Color) {
    Surface(shape = MaterialTheme.shapes.large, color = container, contentColor = content) {
        Text(text, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1)
    }
}
