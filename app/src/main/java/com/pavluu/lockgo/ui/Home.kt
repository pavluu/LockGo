// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.pavluu.lockgo.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.role
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pavluu.lockgo.R
import com.pavluu.lockgo.data.LocalState
import com.pavluu.lockgo.domain.HideMode
import com.pavluu.lockgo.domain.InstalledApp
import com.pavluu.lockgo.domain.LendingSession
import com.pavluu.lockgo.domain.Profile
import com.pavluu.lockgo.domain.ShieldSettings
import com.pavluu.lockgo.localizedName
import com.pavluu.lockgo.shield.Access
import com.pavluu.lockgo.shield.Needs
import kotlinx.coroutines.delay

private enum class Page(val title: Int, val label: Int, val icon: Int, val selectedIcon: Int) {
    Home(R.string.app_name, R.string.overview, R.drawable.symbol_shield, R.drawable.symbol_shield_filled),
    Apps(R.string.apps, R.string.apps, R.drawable.symbol_apps, R.drawable.symbol_apps_filled),
    Gallery(R.string.secure_gallery, R.string.gallery, R.drawable.symbol_photo_library, R.drawable.symbol_photo_library_filled),
    Settings(R.string.settings, R.string.settings, R.drawable.symbol_settings, R.drawable.symbol_settings_filled),
}

@Composable
fun LockGoScreen(
    vm: MainViewModel,
    permission: (PermissionStep) -> Unit,
    pickMedia: () -> Unit,
    openMedia: (List<Uri>) -> Unit,
    end: () -> Unit,
) {
    val model by vm.state.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val health by vm.protectionStatus.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var guideStart by rememberSaveable { mutableStateOf<Int?>(null) }
    val snapshot = model

    val view = LocalView.current
    val noticeHaptics = remember(view, snapshot?.haptics) { Haptics(view, snapshot?.haptics != false) }
    LaunchedEffect(notice, snapshot) {
        if (snapshot != null) notice?.let {
            noticeHaptics.reject()
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(it, withDismissAction = true)
            vm.consumeNotice()
        }
    }

    val guideIndex = guideStart
    CompositionLocalProvider(LocalHapticsEnabled provides (snapshot?.haptics != false)) {
        when {
            snapshot == null -> Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
                val message = notice
                if (message == null) LoadingIndicator() else Text(message, textAlign = TextAlign.Center)
            }
            !snapshot.disclosureAccepted || !snapshot.onboardingDone -> {
                val start = remember {
                    if (snapshot.disclosureAccepted) onboardingPages.indexOfFirst { it is FlowPage.Permission } else 0
                }
                SetupFlow(onboardingPages, start, access, permission,
                    acceptPrivacy = vm::acceptDisclosure, finish = vm::finishOnboarding)
            }
            guideIndex != null -> SetupFlow(permissionPages, guideIndex, access, permission,
                acceptPrivacy = {}, finish = { guideStart = null }, close = { guideStart = null })
            else -> MainScaffold(vm, snapshot, access, session, health, snackbar, permission, pickMedia, openMedia, end,
                openGuide = { step ->
                    val index = permissionPages.indexOfFirst { (it as? FlowPage.Permission)?.guide?.step == step }
                    guideStart = if (index >= 0) index else 0
                })
        }
    }
}

@Composable
private fun MainScaffold(
    vm: MainViewModel, state: LocalState, access: Access, session: LendingSession?, health: String,
    snackbar: SnackbarHostState, permission: (PermissionStep) -> Unit, pickMedia: () -> Unit,
    openMedia: (List<Uri>) -> Unit, end: () -> Unit, openGuide: (PermissionStep?) -> Unit,
) {
    val apps by vm.apps.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMedia by rememberSaveable { mutableStateOf(setOf<String>()) }
    var tileSize by rememberSaveable { mutableStateOf(TileSize.Medium) }
    var fabMenu by rememberSaveable { mutableStateOf(false) }
    var appsTab by rememberSaveable { mutableStateOf(AppTab.Lock) }
    val dashboard = rememberScrollState()
    val appList = rememberLazyListState()
    val gallery = rememberLazyGridState()
    val settingsList = rememberLazyListState()
    val pager = rememberPagerState(pageCount = { Page.entries.size })
    val scope = rememberCoroutineScope()
    // No overshoot: the pager clamps at its edges, which reads as a hard stop.
    val travel = remember { spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 320f) }
    fun go(target: Page) {
        scope.launch { pager.animateScrollToPage(target.ordinal, animationSpec = travel) }
    }
    val page = if (session == null) Page.entries[pager.targetPage] else Page.Home
    val selecting = page == Page.Gallery && selectedMedia.isNotEmpty()

    val profile = state.settings.profile
    val missing = access.missing(Needs.of(profile))

    LaunchedEffect(session?.id) {
        if (session != null) {
            editorOpen = false
            selectedMedia = emptySet()
            dashboard.scrollTo(0)
            pager.scrollToPage(Page.Home.ordinal)
        }
    }

    LaunchedEffect(state.gallery) {
        val present = state.gallery.map { it.uri }.toSet()
        if (!present.containsAll(selectedMedia)) selectedMedia = selectedMedia.intersect(present)
    }
    LaunchedEffect(page) { fabMenu = false }
    BackHandler(enabled = session == null && page != Page.Home) { go(Page.Home) }
    BackHandler(enabled = selecting) { selectedMedia = emptySet() }
    BackHandler(enabled = fabMenu) { fabMenu = false }

    val background = MaterialTheme.colorScheme.surfaceContainer
    val appsBar = rememberTopAppBarState()
    val galleryBar = rememberTopAppBarState()
    val settingsBar = rememberTopAppBarState()

    Scaffold(
        containerColor = background,
        bottomBar = {
            val rise = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
            val show = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            AnimatedVisibility(
                visible = session == null,
                enter = expandVertically(rise) + fadeIn(show), exit = shrinkVertically(rise) + fadeOut(show),
            ) { PageNavigation(page, haptics = { haptics.tick() }, select = ::go) }
        },
        floatingActionButtonPosition = if (selecting) FabPosition.Center else FabPosition.End,
        floatingActionButton = {
            val fab = when {
                selecting -> Fab.Selection
                page == Page.Gallery && state.gallery.isNotEmpty() -> Fab.Menu
                else -> Fab.None
            }
            var count by remember { mutableIntStateOf(1) }
            if (selectedMedia.isNotEmpty()) count = selectedMedia.size
            val pop = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
            val show = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            val hide = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
            AnimatedContent(
                targetState = fab, contentAlignment = Alignment.BottomCenter,
                transitionSpec = {
                    ((scaleIn(pop, initialScale = 0.6f) + fadeIn(show)) togetherWith
                        (scaleOut(pop, targetScale = 0.6f) + fadeOut(hide))) using SizeTransform(clip = false)
                },
                label = "floating action",
            ) { kind ->
                when (kind) {
                    Fab.None -> Unit
                    Fab.Selection -> SelectionToolbar(
                        count = count,
                        open = { openMedia(state.gallery.filter { it.uri in selectedMedia }.map { Uri.parse(it.uri) }) },
                        remove = {
                            state.gallery.filter { it.uri in selectedMedia }.forEach(vm::removeMedia)
                            selectedMedia = emptySet()
                        },
                        cancel = { selectedMedia = emptySet() },
                    )
                    Fab.Menu -> GalleryMenu(
                        expanded = fabMenu, change = { fabMenu = it }, tileSize = tileSize,
                        add = pickMedia, openAll = { openMedia(state.gallery.map { Uri.parse(it.uri) }) },
                        resize = { tileSize = tileSize.next() },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        val direction = LocalLayoutDirection.current
        HorizontalPager(
            state = pager, modifier = Modifier.fillMaxSize(),
            userScrollEnabled = session == null && !selecting,
            key = { Page.entries[it].name },
            // Keep every page composed so nothing heavy is built in the middle of a swipe.
            beyondViewportPageCount = Page.entries.size - 1,
        ) { index ->
            val target = Page.entries[index]
            val barState = when (target) {
                Page.Home -> null
                Page.Apps -> appsBar
                Page.Gallery -> galleryBar
                Page.Settings -> settingsBar
            }
            val behavior = barState?.let { TopAppBarDefaults.exitUntilCollapsedScrollBehavior(it) }
            val padding = PaddingValues(
                start = inner.calculateStartPadding(direction),
                top = if (behavior == null) inner.calculateTopPadding() else 0.dp,
                end = inner.calculateEndPadding(direction),
                bottom = inner.calculateBottomPadding(),
            )
            Column(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val away = pager.getOffsetDistanceInPages(index).absoluteValue.coerceIn(0f, 1f)
                        scaleX = 1f - 0.04f * away
                        scaleY = 1f - 0.04f * away
                        alpha = 1f - 0.35f * away
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .then(if (behavior == null) Modifier else Modifier.nestedScroll(behavior.nestedScrollConnection)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (behavior != null) PageHeader(stringResource(target.title), subtitle(target, state, apps, appsTab), behavior)
                CompositionLocalProvider(LocalPagePadding provides padding) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        val width = Modifier.widthIn(max = 680.dp).fillMaxSize()
                        when (target) {
                            Page.Home -> Dashboard(
                                width, dashboard, state, apps, session, health, missing,
                                vm::selectProfile, edit = { editing = it; editorOpen = true },
                                setSilence = vm::setSilence, setMinutes = vm::setMinutes,
                                start = vm::start, end = end,
                                setup = { openGuide(missing.firstOrNull()?.step) },
                                openApps = { appsTab = it; go(Page.Apps) },
                            )
                            Page.Apps -> ApplicationsScreen(width.imePadding(), appList, apps, state.settings,
                                appsTab, { appsTab = it },
                                vm::selectProfile, vm::setAllExcept, vm::setLocked, vm::setAllowed,
                                vm::setHideMode, vm::setNotifHidden, vm::setNotifShown, vm::forgetApps)
                            Page.Gallery -> GalleryGrid(width, gallery, state.gallery, tileSize, selectedMedia,
                                { selectedMedia = it }, openMedia, pickMedia)
                            Page.Settings -> SettingsScreen(width, settingsList, state, access,
                                { openGuide(it) }, permission, vm)
                        }
                    }
                }
            }
        }
    }

    if (editorOpen && session == null) {
        val current = state.settings.profiles.find { it.id == editing }
        val close = { editorOpen = false }
        LockGoSheet(if (current == null) stringResource(R.string.new_profile) else stringResource(R.string.rename_profile), close) {
            ProfileEditor(current, state.settings.profiles.size > 1, close,
                save = { vm.saveProfile(current, it) }, delete = vm::deleteProfile)
        }
    }
}

private enum class Fab { None, Menu, Selection }

/**
 * Floating toolbar navigation: round toggle buttons in a pill, the selected one stretches into a filled capsule.
 * Pressing morphs the shape and widens the button while its neighbours give way, like an expressive button group.
 */
@Composable
private fun PageNavigation(current: Page, haptics: () -> Unit, select: (Page) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { Page.entries.map { MutableInteractionSource() } }
    val pressed = interactions.map { it.collectIsPressedAsState().value }.indexOf(true)
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 8.dp, bottom = 12.dp), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = colors.surfaceBright, shadowElevation = 4.dp) {
            Row(Modifier.padding(8.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Page.entries.forEachIndexed { index, item ->
                    val selected = item == current
                    val give = when {
                        pressed < 0 -> 0.dp
                        index == pressed -> 12.dp
                        index == pressed - 1 || index == pressed + 1 ->
                            if (pressed == 0 || pressed == Page.entries.lastIndex) (-12).dp else (-6).dp
                        else -> 0.dp
                    }
                    val width by animateDpAsState(
                        (if (selected) 96.dp else 56.dp) + give,
                        MaterialTheme.motionScheme.fastSpatialSpec(), label = "navigation width")
                    val name = stringResource(item.label)
                    ToggleButton(
                        checked = selected,
                        onCheckedChange = { if (!selected) { haptics(); select(item) } },
                        modifier = Modifier.width(width.coerceAtLeast(40.dp)).height(56.dp)
                            .semantics { role = Role.Tab; contentDescription = name },
                        shapes = ToggleButtonShapes(
                            shape = CircleShape, pressedShape = RoundedCornerShape(14.dp), checkedShape = CircleShape),
                        colors = ToggleButtonDefaults.colors(
                            containerColor = colors.surfaceContainerHighest, contentColor = colors.onSurfaceVariant,
                            checkedContainerColor = colors.primary, checkedContentColor = colors.onPrimary),
                        contentPadding = PaddingValues(0.dp),
                        interactionSource = interactions[index],
                    ) {
                        Icon(painterResource(if (selected) item.selectedIcon else item.icon), null, Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun subtitle(page: Page, state: LocalState, apps: List<InstalledApp>?, tab: AppTab): String? = when (page) {
    Page.Apps -> apps?.let { list ->
        val profile = state.settings.profile
        if (tab == AppTab.Lock) {
            stringResource(R.string.locked_apps_count, list.count { profile.locksApp(it.packageName) }, list.size)
        } else {
            stringResource(R.string.hidden_apps_count, list.count { profile.locksApp(it.packageName) || profile.hidesFrom(it.packageName) }, list.size)
        }
    }
    Page.Gallery -> stringResource(R.string.gallery_count, state.gallery.size)
    else -> null
}

@Composable
private fun PageHeader(title: String, subtitle: String?, behavior: TopAppBarScrollBehavior) {
    val container = MaterialTheme.colorScheme.surfaceContainer
    LargeFlexibleTopAppBar(
        title = { Text(title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        subtitle = { if (subtitle != null) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = container, scrolledContainerColor = container),
        scrollBehavior = behavior,
    )
}

@Composable
private fun Dashboard(
    modifier: Modifier, scroll: ScrollState, state: LocalState, apps: List<InstalledApp>?, session: LendingSession?,
    health: String, missing: List<PermissionGuide>, select: (String) -> Unit, edit: (String?) -> Unit,
    setSilence: (Boolean) -> Unit, setMinutes: (Int) -> Unit, start: () -> Unit, end: () -> Unit,
    setup: () -> Unit, openApps: (AppTab) -> Unit,
) {
    val profile = state.settings.profile
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val running = session != null
    var wasRunning by remember { mutableStateOf(running) }

    LaunchedEffect(running) {
        if (running != wasRunning) { haptics.confirm(); wasRunning = running }
    }
    var help by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(false) }
    val tap = when {
        session != null -> end
        !profile.doesSomething -> ({ openApps(AppTab.Lock) })
        missing.isEmpty() -> start
        else -> setup
    }
    Column(modifier.verticalScroll(scroll).padding(pagePadding(extraBottom = 24.dp, extraTop = 8.dp))) {
        PowerHero(session, health, missing.size, empty = !profile.doesSomething, onTap = tap)
        Spacer(Modifier.height(12.dp))
        if (session == null && missing.isNotEmpty() && profile.doesSomething) {
            val missingTitles = missing.map { stringResource(it.title) }.joinToString(", ")
            val total = requiredCount(Needs.of(profile))
            SetupCard(stringResource(R.string.permissions_still_needed), missingTitles, total - missing.size, total, onClick = setup)
        }
        SectionLabel(stringResource(R.string.during_lending))
        val grow = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        val appear = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val vanish = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        AnimatedContent(
            targetState = session, contentKey = { it?.id },
            transitionSpec = { (fadeIn(appear) + scaleIn(grow, initialScale = 0.92f)) togetherWith fadeOut(vanish) },
            label = "lending content",
        ) { current ->
            Column(Modifier.fillMaxWidth()) {
                if (current != null) {
                    SegmentedGroup {
                        val allowed = current.allowed
                        InfoItem(0, 3, R.drawable.symbol_lock,
                            if (allowed == null) stringResource(R.string.locked_apps) else stringResource(R.string.locked_except_allowed),
                            if (allowed == null) appNames(current.packages, apps, stringResource(R.string.no_locked_apps)) else stringResource(R.string.system_apps_exempt), trailing = null)
                        InfoItem(1, 3, R.drawable.symbol_notifications_off, stringResource(R.string.hidden_notifications),
                            when {
                                current.hideMode == HideMode.AllExcept ->
                                    if (current.notifShown.isEmpty()) stringResource(R.string.all_notifications_short)
                                    else stringResource(R.string.all_notifications_except, appNames(current.notifShown, apps, ""))
                                current.hideMode == HideMode.Selected && current.notifHidden.isNotEmpty() -> appNames(current.notifHidden, apps, "")
                                current.locksApps -> stringResource(R.string.only_locked_app_notifications)
                                else -> stringResource(R.string.none_hidden)
                            }, trailing = null)
                        InfoItem(2, 3, R.drawable.symbol_volume_off, stringResource(R.string.phone_sounds),
                            if (current.silence) stringResource(R.string.silenced_dnd) else stringResource(R.string.unchanged), trailing = null)
                    }
                } else {
                    SegmentedGroup {
                        InfoItem(0, 4, R.drawable.symbol_shield, stringResource(R.string.who_is_borrowing), profile.localizedName(LocalContext.current), onClick = { picker = true })
                        InfoItem(1, 4, R.drawable.symbol_lock,
                            if (profile.allExcept) stringResource(R.string.lock_all_except) else stringResource(R.string.apps_to_lock),
                            if (profile.allExcept) appNames(profile.allowed, apps, stringResource(R.string.no_app_exceptions))
                            else appNames(profile.locked, apps, stringResource(R.string.no_apps_selected)),
                            onClick = { openApps(AppTab.Lock) })
                        InfoItem(2, 4, R.drawable.symbol_notifications_off, stringResource(R.string.hide_notifications),
                            when (profile.hideMode) {
                                HideMode.Off -> if (profile.locks) stringResource(R.string.only_locked_app_notifications) else stringResource(R.string.no_notifications_hidden_hint)
                                HideMode.Selected -> appNames(profile.notifHidden, apps, stringResource(R.string.no_apps_selected))
                                HideMode.AllExcept -> if (profile.notifShown.isEmpty()) stringResource(R.string.all_notifications) else
                                    stringResource(R.string.all_notifications_except, appNames(profile.notifShown, apps, ""))
                            },
                            onClick = { openApps(AppTab.Notifications) })
                        InfoItem(3, 4, R.drawable.symbol_timer, stringResource(R.string.timer_and_sounds),
                            stringResource(R.string.timer_sounds_summary,
                                if (profile.minutes > 0) stringResource(R.string.duration_minutes, profile.minutes) else stringResource(R.string.no_time_limit),
                                if (profile.silence) stringResource(R.string.silenced_lowercase) else stringResource(R.string.unchanged_lowercase)),
                            onClick = { options = true })
                    }
                    if (!profile.doesSomething) Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                        QuietButton(stringResource(R.string.how_it_works_short), { help = true })
                    }
                }
            }
        }
    }
    if (help) HowItWorksSheet { help = false }
    if (picker) LockGoSheet(stringResource(R.string.who_is_borrowing_phone), { picker = false }) {
        Profiles(state.settings, { select(it); picker = false }, { picker = false; edit(it) })
    }
    if (options) LockGoSheet(stringResource(R.string.timer_and_sounds), { options = false }) {
        Text(stringResource(R.string.lock_phone_after_time), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmallEmphasized,
            color = colors.primary)
        ConnectedChoice(
            options = (listOf(0, 15, 30, 60) + profile.minutes).distinct().sorted(),
            selected = profile.minutes,
            label = { if (it == 0) stringResource(R.string.no_time_limit_option) else stringResource(R.string.duration_minutes, it) },
            select = setMinutes,
        )
        Text(
            if (profile.minutes > 0) stringResource(R.string.timer_enabled_hint, profile.minutes)
            else stringResource(R.string.timer_disabled_hint),
            Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
        )
        SwitchItem(0, 1, stringResource(R.string.silence_phone), profile.silence, setSilence, icon = R.drawable.symbol_volume_off,
            detail = if (profile.silence) stringResource(R.string.silence_enabled_hint)
            else stringResource(R.string.silence_disabled_hint))
        ActionButton(stringResource(R.string.done), { options = false })
    }
}

@Composable
private fun PowerHero(session: LendingSession?, health: String, missing: Int, empty: Boolean, onTap: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val state = when { session != null -> 0; empty -> 3; missing == 0 -> 1; else -> 2 }
    val needsAttention = state >= 2
    val container = if (needsAttention) colors.tertiary else colors.primary
    val content = if (needsAttention) colors.onTertiary else colors.onPrimary
    val halo by androidx.compose.animation.animateColorAsState(
        if (needsAttention) colors.tertiaryContainer else colors.primaryContainer,
        MaterialTheme.motionScheme.slowEffectsSpec(), label = "halo color")
    val icon = when (state) { 0 -> R.drawable.symbol_lock; 1 -> R.drawable.symbol_lock_open; 3 -> R.drawable.symbol_apps; else -> R.drawable.symbol_settings }
    val label = when (state) {
        0 -> stringResource(R.string.end_lending)
        1 -> stringResource(R.string.lend_phone)
        3 -> stringResource(R.string.choose_apps)
        else -> stringResource(R.string.finish_setup)
    }
    val fill by androidx.compose.animation.animateColorAsState(container,
        MaterialTheme.motionScheme.defaultEffectsSpec(), label = "hero color")
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val quick = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(204.dp), contentAlignment = Alignment.Center) {
            MorphBadge(if (state == 0) MaterialShapes.SoftBurst else MaterialShapes.Cookie12Sided, 196.dp, halo, spinning = state == 0) {}
            val deadline = session?.deadline
            val total = session?.durationMillis
            if (deadline != null && total != null) CountdownRing(deadline, total)
            MorphBadge(if (state == 0) MaterialShapes.Circle else MaterialShapes.Cookie9Sided, 128.dp, fill) {
                AnimatedContent(icon, label = "power icon",
                    transitionSpec = { (scaleIn(spatial, initialScale = 0.4f) + fadeIn(effects)) togetherWith fadeOut(quick) }) {
                    Icon(painterResource(it), null, Modifier.size(54.dp), content)
                }
            }
        }
        AnimatedContent(state, label = "power title",
            transitionSpec = { (fadeIn(effects) + scaleIn(spatial, initialScale = 0.85f)) togetherWith fadeOut(quick) }) {
            Text(when (it) { 0 -> stringResource(R.string.phone_on_loan); 1 -> stringResource(R.string.ready_to_lend); 3 -> stringResource(R.string.start_by_selecting_apps); else -> stringResource(R.string.one_step_left) },
                style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center)
        }
        val deadline = session?.deadline
        if (deadline != null) Remaining(deadline)
        if (session != null) Text(stringResource(R.string.active_profile, session.name), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        if (health.isNotBlank()) Text(health, style = MaterialTheme.typography.bodySmall,
            color = colors.error, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        ActionButton(label, onTap, icon = icon, tonal = state == 0, height = ButtonDefaults.LargeContainerHeight)
    }
}

@Composable
private fun secondsLeft(deadline: Long): State<Long> = produceState(
    ((deadline - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0), deadline,
) {
    while (true) {
        value = ((deadline - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0)
        if (value == 0L) break
        delay(250)
    }
}

@Composable
private fun CountdownRing(deadline: Long, total: Long) {
    val seconds by secondsLeft(deadline)
    val progress by androidx.compose.animation.core.animateFloatAsState(
        (seconds * 1000f / total).coerceIn(0f, 1f), WavyProgressIndicatorDefaults.ProgressAnimationSpec, label = "countdown")
    CircularWavyProgressIndicator(progress = { progress }, modifier = Modifier.size(170.dp))
}

@Composable
private fun Remaining(deadline: Long) {
    val seconds by secondsLeft(deadline)
    Text(stringResource(R.string.countdown_time, seconds / 60, seconds % 60), style = MaterialTheme.typography.displaySmallEmphasized,
        color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Profiles(settings: ShieldSettings, select: (String) -> Unit, edit: (String?) -> Unit) {
    val haptics = rememberHaptics()
    val canAdd = settings.profiles.size < 24
    val count = settings.profiles.size + if (canAdd) 1 else 0
    SegmentedGroup {
        settings.profiles.forEachIndexed { index, item ->
            val selected = item.id == settings.profile.id
            val profileName = item.localizedName(LocalContext.current)
            SegmentedListItem(
                selected = selected, onClick = { if (!selected) haptics.tick(); select(item.id) },
                shapes = ListItemDefaults.segmentedShapes(index, count), colors = ListItemDefaults.segmentedColors(),
                leadingContent = { RadioButton(selected = selected, onClick = null) },
                supportingContent = { Text(profileSummary(item)) },
                trailingContent = { SymbolButton(R.drawable.symbol_edit, stringResource(R.string.edit_named_profile, profileName), { edit(item.id) }) },
            ) { Text(profileName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (canAdd) InfoItem(count - 1, count, R.drawable.symbol_add, stringResource(R.string.add_profile), onClick = { edit(null) }, trailing = null)
    }
}

@Composable
private fun profileSummary(profile: Profile): String {
    val parts = listOfNotNull(
        if (profile.allExcept) stringResource(R.string.profile_locks_with_exceptions)
        else profile.locked.size.takeIf { it > 0 }?.let { stringResource(R.string.profile_locked_count, it) },
        when (profile.hideMode) {
            HideMode.AllExcept -> stringResource(R.string.profile_hides_notifications)
            HideMode.Selected -> profile.notifHidden.size.takeIf { it > 0 }?.let { stringResource(R.string.profile_hidden_count, it) }
            HideMode.Off -> null
        },
        stringResource(R.string.no_sounds).takeIf { profile.silence },
        profile.minutes.takeIf { it > 0 }?.let { stringResource(R.string.profile_timer, it) },
    )
    return if (parts.isEmpty()) stringResource(R.string.profile_empty) else parts.joinToString(" · ")
}

@Composable
private fun appNames(packages: Set<String>, apps: List<InstalledApp>?, none: String): String {
    if (packages.isEmpty()) return none
    val names = apps?.filter { it.packageName in packages }?.map { it.name }.orEmpty()
    if (names.isEmpty()) return pluralStringResource(R.plurals.app_count, packages.size, packages.size)
    val shown = names.take(3).joinToString(", ")
    val rest = packages.size - minOf(names.size, 3)
    return if (rest > 0) pluralStringResource(R.plurals.app_names_more, rest, shown, rest) else shown
}
