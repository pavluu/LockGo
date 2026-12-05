// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.pavluu.lockgo.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pavluu.lockgo.AppLanguage
import com.pavluu.lockgo.R
import com.pavluu.lockgo.data.LocalState
import com.pavluu.lockgo.domain.Profile
import com.pavluu.lockgo.domain.ThemeMode
import com.pavluu.lockgo.lockGo
import com.pavluu.lockgo.localizedName
import com.pavluu.lockgo.shield.Access
import com.pavluu.lockgo.shield.Needs
import java.text.Collator

@Composable
internal fun SettingsScreen(
    modifier: Modifier, scroll: LazyListState, state: LocalState, access: Access,
    openGuide: (PermissionStep) -> Unit, request: (PermissionStep) -> Unit, vm: MainViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val needs = Needs.of(state.settings.profile)
    val missing = access.missing(needs)
    var help by rememberSaveable { mutableStateOf(false) }
    var languagePicker by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val activity = LocalActivity.current
    val selectedLanguage = AppLanguage.selected(context)
    LazyColumn(modifier, state = scroll, contentPadding = pagePadding(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        item("language") {
            val language = selectedLanguage ?: AppLanguage.system(context)
            val name = stringResource(language.label)
            InfoItem(0, 1, R.drawable.symbol_settings, stringResource(R.string.language),
                if (selectedLanguage != null) name else stringResource(R.string.language_system_detail, name),
                onClick = { languagePicker = true })
        }
        if (missing.isNotEmpty()) item("summary") {
            InfoItem(0, 1, R.drawable.symbol_settings, stringResource(R.string.finish_setup),
                stringResource(R.string.missing_permissions_count, missing.size),
                onClick = { request(missing.first().step) },
                colors = ListItemDefaults.segmentedColors(containerColor = colors.tertiaryContainer))
        }
        item("perm-label") { SectionLabel(stringResource(R.string.required_permissions)) }
        itemsIndexed(permissionGuides, key = { _, guide -> guide.step.name }) { index, guide ->
            val granted = access.granted(guide.step)
            val title = stringResource(guide.title)

            InfoItem(index, permissionGuides.size, if (granted) R.drawable.symbol_check else guide.icon, title,
                when {
                    granted -> stringResource(R.string.permission_granted)
                    guide in missing -> stringResource(R.string.profile_permission_missing)
                    guide.usedFor != null -> stringResource(R.string.permission_feature_required, stringResource(guide.usedFor))
                    else -> stringResource(R.string.permission_missing)
                },
                onClick = { request(guide.step) },
                trailing = { SymbolButton(R.drawable.symbol_info, stringResource(R.string.about_permission, title), { openGuide(guide.step) }) })
        }
        item("look-label") { SectionLabel(stringResource(R.string.appearance)) }
        item("look") {
            ConnectedChoice(listOf(ThemeMode.System, ThemeMode.Light, ThemeMode.Dark), state.theme, label = {
                when (it) {
                    ThemeMode.Dark -> stringResource(R.string.dark_theme)
                    ThemeMode.Light -> stringResource(R.string.light_theme)
                    ThemeMode.System -> stringResource(R.string.system_theme)
                }
            }, select = vm::setTheme)
        }
        item("feel-label") { SectionLabel(stringResource(R.string.controls_and_privacy)) }
        item("feel") {
            SegmentedGroup {
                SwitchItem(0, 2, stringResource(R.string.haptic_feedback), state.haptics, vm::setHaptics,
                    icon = R.drawable.symbol_vibration,
                    detail = stringResource(R.string.haptic_feedback_hint))
                SwitchItem(1, 2, stringResource(R.string.allow_screenshots), state.allowScreenshots, vm::setAllowScreenshots,
                    icon = R.drawable.symbol_screenshot,
                    detail = if (state.allowScreenshots) stringResource(R.string.screenshots_allowed_hint)
                    else stringResource(R.string.screenshots_blocked_hint))
            }
        }
        item("gallery-label") { SectionLabel(stringResource(R.string.gallery)) }
        item("pin") {
            SwitchItem(0, 1, stringResource(R.string.pin_photo_viewer), state.settings.pinViewer, vm::pinViewer,
                icon = R.drawable.symbol_push_pin, detail = stringResource(R.string.pin_photo_viewer_hint))
        }
        item("help-label") { SectionLabel(stringResource(R.string.help)) }
        item("help") {
            InfoItem(0, 1, R.drawable.symbol_info, stringResource(R.string.how_lockgo_works), stringResource(R.string.help_intro),
                onClick = { help = true })
        }
    }
    if (languagePicker) LanguagePicker(selectedLanguage, close = { languagePicker = false }) { language ->
        languagePicker = false
        if (language != selectedLanguage) {
            AppLanguage.select(context, language)
            context.lockGo.refreshLanguageLabels()
            activity?.recreate()
        }
    }
    if (help) HowItWorksSheet { help = false }
}

@Composable
private fun LanguagePicker(
    selected: AppLanguage?,
    close: () -> Unit,
    select: (AppLanguage?) -> Unit,
) {
    val context = LocalContext.current
    val collator = Collator.getInstance(AppLanguage.effective(context).locale)
    val languages = AppLanguage.entries.map { it to stringResource(it.label) }
        .sortedWith { first, second -> collator.compare(first.second, second.second) }
    val options = listOf(null to stringResource(R.string.language_system)) + languages

    LockGoSheet(stringResource(R.string.language), close) {
        SegmentedGroup {
            options.forEachIndexed { index, (language, label) ->
                SegmentedListItem(
                    selected = selected == language,
                    onClick = { select(language) },
                    shapes = ListItemDefaults.segmentedShapes(index, options.size),
                    colors = ListItemDefaults.segmentedColors(),
                    leadingContent = { RadioButton(selected = selected == language, onClick = null) },
                ) { Text(label) }
            }
        }
    }
}

@Composable
internal fun HowItWorksSheet(close: () -> Unit) {
    LockGoSheet(stringResource(R.string.how_lockgo_works), close) {
        SegmentedGroup {
            InfoItem(0, 6, R.drawable.symbol_apps, stringResource(R.string.help_choose_apps),
                stringResource(R.string.help_choose_apps_detail))
            InfoItem(1, 6, R.drawable.symbol_notifications_off, stringResource(R.string.help_hide_notifications),
                stringResource(R.string.help_hide_notifications_detail))
            InfoItem(2, 6, R.drawable.symbol_volume_off, stringResource(R.string.help_silence_phone),
                stringResource(R.string.help_silence_phone_detail))
            InfoItem(3, 6, R.drawable.symbol_photo_library, stringResource(R.string.help_show_photos),
                stringResource(R.string.help_show_photos_detail))
            InfoItem(4, 6, R.drawable.symbol_timer, stringResource(R.string.help_timer),
                stringResource(R.string.help_timer_detail))
            InfoItem(5, 6, R.drawable.symbol_lock_open, stringResource(R.string.help_end_lending),
                stringResource(R.string.help_end_lending_detail))
        }
    }
}

@Composable
internal fun ColumnScope.ProfileEditor(
    profile: Profile?, canDelete: Boolean, close: () -> Unit, save: (String) -> Unit, delete: (String) -> Unit,
) {
    val profileName = profile?.localizedName(LocalContext.current).orEmpty()
    var name by rememberSaveable(profile?.id) { mutableStateOf(profileName) }
    OutlinedTextField(name, { name = it.take(48) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.profile_name)) },
        singleLine = true, shape = MaterialTheme.shapes.large)
    if (profile == null) Text(stringResource(R.string.profile_name_hint),
        Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    ActionButton(stringResource(R.string.save), { save(name.trim()); close() }, icon = R.drawable.symbol_check, enabled = name.isNotBlank())
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (canDelete && profile != null) QuietButton(stringResource(R.string.delete_profile), { delete(profile.id); close() }, danger = true)
        else Spacer(Modifier.width(1.dp))
        QuietButton(stringResource(R.string.cancel), close)
    }
}
