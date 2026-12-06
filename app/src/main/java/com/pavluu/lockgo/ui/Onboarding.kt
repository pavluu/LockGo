// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.pavluu.lockgo.ui

import androidx.compose.animation.scaleOut
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pavluu.lockgo.R
import com.pavluu.lockgo.shield.Access
import com.pavluu.lockgo.shield.Needs

private val basicNeeds = Needs(locking = true, hiding = true, silence = false, timer = false)

internal sealed interface FlowPage {
    data object Welcome : FlowPage
    data object Privacy : FlowPage
    data class Permission(val guide: PermissionGuide) : FlowPage
    data object Done : FlowPage
}

internal val onboardingPages: List<FlowPage> =
    listOf(FlowPage.Welcome, FlowPage.Privacy) +
        permissionGuides.filter { it.step in setOf(PermissionStep.ScreenLock, PermissionStep.Notification, PermissionStep.Usage, PermissionStep.Overlay, PermissionStep.Popups, PermissionStep.Listener) }.map { FlowPage.Permission(it) } + FlowPage.Done

internal val permissionPages: List<FlowPage> =
    permissionGuides.map { FlowPage.Permission(it) } + FlowPage.Done

@Composable
internal fun SetupFlow(
    pages: List<FlowPage>,
    startPage: Int,
    access: Access,
    openPermission: (PermissionStep) -> Unit,
    acceptPrivacy: () -> Unit,
    finish: () -> Unit,
    close: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    var page by rememberSaveable { mutableIntStateOf(startPage.coerceIn(0, pages.lastIndex)) }
    val current = pages[page]
    val granted = (current as? FlowPage.Permission)?.let { access.granted(it.guide.step) }

    val haptics = rememberHaptics()
    fun go(target: Int) {
        val next = target.coerceIn(0, pages.lastIndex)
        if (next != page) haptics.tick()
        page = next
    }

    LaunchedEffect(granted) { if (granted == true) haptics.confirm() }

    BackHandler(enabled = page > 0 || close != null) { if (page > 0) go(page - 1) else close?.invoke() }

    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (page > 0) SymbolButton(R.drawable.symbol_arrow_back, stringResource(R.string.back), { go(page - 1) })
            }
            val progress by animateFloatAsState((page + 1f) / pages.size,
                WavyProgressIndicatorDefaults.ProgressAnimationSpec, label = "setup progress")
            LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (close != null) SymbolButton(R.drawable.symbol_close, stringResource(R.string.close), close)
            }
        }

        val steps = listOf(
            MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.SoftBurst, MaterialShapes.Flower,
            MaterialShapes.Cookie12Sided, MaterialShapes.Pentagon, MaterialShapes.Gem, MaterialShapes.Sunny,
        )
        val icon = when (current) {
            FlowPage.Welcome -> R.drawable.ic_logo_mark
            FlowPage.Privacy -> R.drawable.symbol_lock
            is FlowPage.Permission -> if (granted == true) R.drawable.symbol_check else current.guide.icon
            FlowPage.Done -> if (access.missing(basicNeeds).isEmpty()) R.drawable.symbol_check else R.drawable.symbol_settings
        }
        val badge by animateColorAsState(if (granted == true) colors.primary else colors.primaryContainer,
            MaterialTheme.motionScheme.slowEffectsSpec(), label = "badge color")
        val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val quick = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        Spacer(Modifier.height(12.dp))
        MorphBadge(steps[page % steps.size], 152.dp, badge) {
            AnimatedContent(icon, label = "setup icon",
                transitionSpec = { (scaleIn(spatial, initialScale = 0.4f) + fadeIn(effects)) togetherWith fadeOut(quick) }) {
                Icon(painterResource(it), null, Modifier.size(if (it == R.drawable.ic_logo_mark) 104.dp else 60.dp),
                    if (granted == true) colors.onPrimary else colors.onPrimaryContainer)
            }
        }
        Spacer(Modifier.height(12.dp))

        val slide = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        AnimatedContent(
            targetState = page,
            modifier = Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth(),
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInHorizontally(slide) { it / 3 * direction } + scaleIn(spatial, initialScale = 0.9f) + fadeIn(effects)) togetherWith
                    (slideOutHorizontally(slide) { -it / 3 * direction } + scaleOut(spatial, targetScale = 0.9f) + fadeOut(quick))
            },
            label = "setup page",
        ) { index ->
            PageColumn {
                when (val item = pages[index]) {
                    FlowPage.Welcome -> WelcomePage()
                    FlowPage.Privacy -> PrivacyPage()
                    is FlowPage.Permission -> PermissionPage(item.guide, access.granted(item.guide.step))
                    FlowPage.Done -> DonePage(access)
                }
            }
        }

        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            when (current) {
                FlowPage.Welcome -> ActionButton(stringResource(R.string.get_started), { go(page + 1) })
                FlowPage.Privacy -> ActionButton(stringResource(R.string.acknowledge), { acceptPrivacy(); go(page + 1) })
                is FlowPage.Permission ->
                    if (granted == true) ActionButton(stringResource(R.string.continue_setup), { go(page + 1) })
                    else ActionButton(stringResource(current.guide.action), { openPermission(current.guide.step) })
                FlowPage.Done -> ActionButton(stringResource(R.string.done), finish, icon = R.drawable.symbol_check)
            }

            Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                if (current is FlowPage.Permission && granted != true) {
                    QuietButton(if (current.guide.usedFor != null) stringResource(R.string.skip) else stringResource(R.string.later), { go(page + 1) })
                }
            }
        }
    }
}

@Composable
private fun PageColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun PageTitle(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center)
}

@Composable
private fun WelcomePage() {
    PageTitle(stringResource(R.string.welcome_title))
    Text(stringResource(R.string.welcome_detail),
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    SegmentedGroup {
        InfoItem(0, 3, R.drawable.symbol_lock, stringResource(R.string.welcome_lock_title), stringResource(R.string.welcome_lock_detail))
        InfoItem(1, 3, R.drawable.symbol_notifications_off, stringResource(R.string.welcome_hide_title), stringResource(R.string.welcome_hide_detail))
        InfoItem(2, 3, R.drawable.symbol_timer, stringResource(R.string.welcome_timer_title), stringResource(R.string.welcome_timer_detail))
    }
}

@Composable
private fun PrivacyPage() {
    PageTitle(stringResource(R.string.privacy_title))
    SegmentedGroup {
        InfoItem(0, 3, R.drawable.symbol_lock, stringResource(R.string.privacy_local_title),
            stringResource(R.string.privacy_local_detail))
        InfoItem(1, 3, R.drawable.symbol_photo_library, stringResource(R.string.privacy_media_title),
            stringResource(R.string.privacy_media_detail))
        InfoItem(2, 3, R.drawable.symbol_shield, stringResource(R.string.privacy_offline_title),
            stringResource(R.string.privacy_offline_detail))
    }
    Text(stringResource(R.string.privacy_acknowledgment),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
private fun DonePage(access: Access) {
    val colors = MaterialTheme.colorScheme
    val missing = access.missing(basicNeeds)
    PageTitle(if (missing.isEmpty()) stringResource(R.string.setup_complete) else stringResource(R.string.setup_incomplete))
    Text(
        if (missing.isEmpty()) stringResource(R.string.setup_complete_hint)
        else stringResource(R.string.setup_incomplete_hint),
        style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    if (missing.isNotEmpty()) SegmentedGroup {
        missing.forEachIndexed { index, guide -> InfoItem(index, missing.size, guide.icon, stringResource(guide.title)) }
    }
}
