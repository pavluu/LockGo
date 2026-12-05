// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.pavluu.lockgo.ui

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pavluu.lockgo.R
import com.pavluu.lockgo.domain.HideMode
import com.pavluu.lockgo.domain.InstalledApp
import com.pavluu.lockgo.domain.ShieldSettings
import com.pavluu.lockgo.localizedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object IconCache {
    private val cache = android.util.LruCache<String, ImageBitmap>(96)
    fun get(key: String): ImageBitmap? = cache.get(key)
    fun put(key: String, value: ImageBitmap) { cache.put(key, value) }
}

private enum class AppFilter { All, On, Off }

internal enum class AppTab { Lock, Notifications }

@Composable
internal fun ApplicationsScreen(
    modifier: Modifier, scroll: LazyListState, apps: List<InstalledApp>?, settings: ShieldSettings,
    tab: AppTab, setTab: (AppTab) -> Unit,
    select: (String) -> Unit, setAllExcept: (Boolean) -> Unit, setLocked: (String, Boolean) -> Unit,
    setAllowed: (String, Boolean) -> Unit, setHideMode: (HideMode) -> Unit,
    setNotifHidden: (String, Boolean) -> Unit, setNotifShown: (String, Boolean) -> Unit,
    forget: (Set<String>) -> Unit,
) {
    val haptics = rememberHaptics()
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppFilter.All) }
    val profile = settings.profile
    val inverted = profile.allExcept
    val colors = MaterialTheme.colorScheme
    val locking = tab == AppTab.Lock
    val hideMode = profile.hideMode

    fun isOn(app: InstalledApp): Boolean =
        if (locking) profile.locksApp(app.packageName) else profile.hidesFrom(app.packageName) || profile.locksApp(app.packageName)
    val matching = remember(apps, search, filter, profile, tab) {
        apps.orEmpty().filter { app ->
            val on = isOn(app)
            val matchesFilter = when (filter) {
                AppFilter.All -> true
                AppFilter.On -> on
                AppFilter.Off -> !on
            }
            matchesFilter && (search.isBlank() || app.name.contains(search.trim(), true)
                || app.packageName.contains(search.trim(), true))
        }
    }
    val unavailable = remember(apps, profile) {
        if (apps == null) emptySet()
        else (profile.locked + profile.allowed + profile.notifHidden + profile.notifShown) - apps.map(InstalledApp::packageName).toSet()
    }

    val listVisible = locking || hideMode != HideMode.Off
    var help by rememberSaveable { mutableStateOf(false) }

    LazyColumn(modifier, state = scroll, contentPadding = pagePadding(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        item("profile") {
            Column {
                SectionLabel(stringResource(R.string.profile))
                val profileColors = toggleButtonColors(colors.secondary, colors.onSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(settings.profiles, key = { it.id }) { item ->
                        val selected = item.id == profile.id
                        ToggleButton(
                            checked = selected, onCheckedChange = { if (!selected) { haptics.tick(); select(item.id) } },
                            modifier = Modifier.semantics { role = Role.RadioButton }, colors = profileColors,
                        ) { Text(item.localizedName(LocalContext.current), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
        item("tab") {
            ConnectedChoice(AppTab.entries, tab, modifier = Modifier.padding(top = 12.dp),
                label = { if (it == AppTab.Lock) stringResource(R.string.app_lock) else stringResource(R.string.hide_notifications) },
                select = { filter = AppFilter.All; setTab(it) })
        }
        item("mode") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                if (locking) {
                    ConnectedChoice(listOf(false, true), inverted,
                        label = { if (it) stringResource(R.string.all_except_selected) else stringResource(R.string.selected_only) }, select = setAllExcept)
                } else {
                    ConnectedChoice(HideMode.entries, hideMode, select = setHideMode, label = {
                        when (it) {
                            HideMode.Off -> stringResource(R.string.none)
                            HideMode.Selected -> stringResource(R.string.selected)
                            HideMode.AllExcept -> stringResource(R.string.all_except)
                        }
                    })
                }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            locking && inverted -> stringResource(R.string.lock_all_hint)
                            locking -> stringResource(R.string.lock_selected_hint)
                            hideMode == HideMode.Off -> stringResource(R.string.hide_off_hint)
                            hideMode == HideMode.Selected -> stringResource(R.string.hide_selected_hint)
                            else -> stringResource(R.string.hide_all_hint)
                        },
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
                    QuietButton(stringResource(R.string.more), { help = true })
                }
            }
        }
        if (!listVisible) item("off-hint") {
            InfoItem(0, 1, R.drawable.symbol_notifications_off, stringResource(R.string.notification_hiding_off),
                stringResource(R.string.notification_mode_hint), trailing = null)
        }
        if (listVisible) item("search") {
            SearchBar(
                inputField = {
                    SearchBarDefaults.InputField(
                        query = search, onQueryChange = { search = it }, onSearch = {},
                        expanded = false, onExpandedChange = {},
                        placeholder = { Text(stringResource(R.string.search_apps)) },
                        leadingIcon = { Symbol(R.drawable.symbol_search) },
                        trailingIcon = if (search.isNotEmpty()) ({
                            SymbolButton(R.drawable.symbol_close, stringResource(R.string.clear_search), { search = "" })
                        }) else null,
                    )
                },
                expanded = false, onExpandedChange = {}, windowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {}
        }
        if (listVisible) item("filter") {
            ConnectedChoice(AppFilter.entries, filter, label = {
                when (it) {
                    AppFilter.All -> stringResource(R.string.all)
                    AppFilter.On -> if (locking) stringResource(R.string.locked_filter) else stringResource(R.string.hidden_filter)
                    AppFilter.Off -> if (locking) stringResource(R.string.unlocked_filter) else stringResource(R.string.visible_filter)
                }
            }, select = { filter = it }, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
        }
        if (listVisible && apps == null) item("loading") {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
        } else if (listVisible && matching.isEmpty()) item("empty") {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MorphBadge(MaterialShapes.Clover4Leaf, 112.dp, colors.secondaryContainer) {
                    Symbol(R.drawable.symbol_search)
                }
                Text(if (search.isBlank()) stringResource(R.string.empty_filter) else stringResource(R.string.no_search_results),
                    style = MaterialTheme.typography.titleMediumEmphasized, textAlign = TextAlign.Center)
                if (search.isNotBlank()) QuietButton(stringResource(R.string.clear_search), { search = "" })
            }
        }

        if (listVisible) matching.groupBy { letterOf(it.name) }.forEach { (letter, group) ->
            item("letter-$letter") { SectionLabel(letter, Modifier.animateItem()) }
            itemsIndexed(group, key = { _, app -> app.packageName }, contentType = { _, _ -> "app" }) { index, app ->
                val name = app.packageName
                if (locking) {
                    AppRow(
                        app, index, group.size, profile.locksApp(name), enabled = true,
                        detail = if (profile.locksApp(name)) stringResource(R.string.locked_app_status) else null, modifier = Modifier.animateItem(),

                        setOn = { on -> if (inverted) setAllowed(name, !on) else setLocked(name, on) },
                    )
                } else {
                    val forced = profile.locksApp(name)
                    val hidden = forced || profile.hidesFrom(name)
                    AppRow(
                        app, index, group.size, hidden, enabled = !forced,
                        detail = when {
                            forced -> stringResource(R.string.hidden_by_app_lock)
                            hidden -> stringResource(R.string.hidden_filter)
                            else -> null
                        },
                        modifier = Modifier.animateItem(),

                        setOn = { on -> if (hideMode == HideMode.AllExcept) setNotifShown(name, !on) else setNotifHidden(name, on) },
                    )
                }
            }
        }
        if (unavailable.isNotEmpty() && filter == AppFilter.All && search.isBlank() && listVisible) item("unavailable") {
            Box(Modifier.padding(top = 16.dp)) {
                InfoItem(0, 1, R.drawable.symbol_info, stringResource(R.string.missing_selected_apps, unavailable.size),
                    trailing = { QuietButton(stringResource(R.string.remove), { forget(unavailable) }) })
            }
        }
    }
    if (help) LockGoSheet(if (locking) stringResource(R.string.app_lock) else stringResource(R.string.hide_notifications), { help = false }) {
        Text(
            stringResource(if (locking) R.string.app_lock_help else R.string.hide_notifications_help),
            Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant,
        )
        QuietButton(stringResource(R.string.acknowledge), { help = false }, Modifier.align(Alignment.End))
    }
}

private fun letterOf(name: String): String =
    name.firstOrNull()?.let { if (it.isLetter()) it.uppercase() else "#" } ?: "#"

@Composable
private fun AppRow(
    app: InstalledApp, index: Int, count: Int, on: Boolean, enabled: Boolean, detail: String?,
    modifier: Modifier, setOn: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val icon by produceState<ImageBitmap?>(IconCache.get(app.packageName), app.packageName) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val drawable: Drawable = context.packageManager.getApplicationIcon(app.packageName)
                    drawable.toImageBitmap(96).also { IconCache.put(app.packageName, it) }
                }.getOrNull()
            }
        }
    }
    SegmentedListItem(
        checked = on, onCheckedChange = { haptics.toggle(it); setOn(it) }, enabled = enabled,
        shapes = ListItemDefaults.segmentedShapes(index, count), colors = ListItemDefaults.segmentedColors(),
        modifier = modifier,
        leadingContent = {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                val image = icon
                if (image != null) Image(image, null, Modifier.fillMaxSize())
                else Text(app.name.firstOrNull()?.uppercase() ?: "•", style = MaterialTheme.typography.titleMedium)
            }
        },
        supportingContent = detail?.let { { Text(it) } },
        trailingContent = { LockSwitch(on, enabled) },
    ) { Text(app.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}
