// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pavluu.lockgo.R
import com.pavluu.lockgo.data.LocalState
import com.pavluu.lockgo.domain.GalleryMedia
import com.pavluu.lockgo.domain.HideMode
import com.pavluu.lockgo.domain.InstalledApp
import com.pavluu.lockgo.domain.Profile
import com.pavluu.lockgo.domain.ShieldSettings
import com.pavluu.lockgo.domain.ThemeMode
import com.pavluu.lockgo.localizedText
import com.pavluu.lockgo.lockGo
import com.pavluu.lockgo.shield.Access
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val local = app.lockGo.settings
    private val shield = app.lockGo.shield
    private val accessState = MutableStateFlow(Access.read(app))
    private val installed = MutableStateFlow<List<InstalledApp>?>(null)
    private val notices = MutableStateFlow<String?>(null)
    val state = local.states.catch {
        notices.value = app.localizedText(R.string.reopen_after_settings_error)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val access = accessState.asStateFlow()
    val apps = installed.asStateFlow()
    val notice = notices.asStateFlow()
    val session = shield.session
    val protectionStatus = shield.status

    fun refresh() {
        accessState.value = Access.read(app)
        shield.recoverQuietRule()
        operate {
            if (local.current().disclosureAccepted) {
                installed.value = withContext(Dispatchers.IO) { loadApps() }
            }
        }
    }

    private fun loadApps(): List<InstalledApp> {
        val manager = app.packageManager
        val homes = manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }.toSet()
        val excluded = homes + setOf(app.packageName, "android", "com.android.settings", "com.android.systemui")
        return manager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0,
        ).filter { it.activityInfo.packageName !in excluded }
            .distinctBy { it.activityInfo.packageName }
            .map { InstalledApp(it.loadLabel(manager).toString(), it.activityInfo.packageName) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    fun acceptDisclosure() = operate {
        local.edit { it.copy(disclosureAccepted = true) }
        installed.value = withContext(Dispatchers.IO) { loadApps() }
    }

    fun finishOnboarding() = operate { local.edit { it.copy(onboardingDone = true) } }

    fun setLocked(name: String, on: Boolean) = changeProfile { it.copy(locked = it.locked.toggled(name, on)) }

    fun setAllowed(name: String, on: Boolean) = changeProfile { it.copy(allowed = it.allowed.toggled(name, on)) }

    fun setAllExcept(on: Boolean) = changeProfile { it.copy(allExcept = on) }

    fun setHideMode(mode: HideMode) = changeProfile { it.copy(hideMode = mode) }

    fun setNotifHidden(name: String, on: Boolean) = changeProfile { it.copy(notifHidden = it.notifHidden.toggled(name, on)) }

    fun setNotifShown(name: String, on: Boolean) = changeProfile { it.copy(notifShown = it.notifShown.toggled(name, on)) }

    fun setSilence(on: Boolean) = changeProfile { it.copy(silence = on) }

    fun setMinutes(minutes: Int) = changeProfile { it.copy(minutes = minutes.coerceIn(0, 480)) }

    fun forgetApps(names: Set<String>) = changeProfile {
        it.copy(locked = it.locked - names, allowed = it.allowed - names,
            notifHidden = it.notifHidden - names, notifShown = it.notifShown - names)
    }

    private fun Set<String>.toggled(name: String, on: Boolean): Set<String> = when {
        !on -> this - name
        name !in this && size >= 500 -> {
            notices.value = app.localizedText(R.string.app_list_limit)
            this
        }
        else -> this + name
    }

    private fun changeProfile(transform: (Profile) -> Profile) = change { it.updateSelected(transform) }

    fun setTheme(value: ThemeMode) = operate { local.edit { it.copy(theme = value) } }

    fun setAllowScreenshots(on: Boolean) = operate { local.edit { it.copy(allowScreenshots = on) } }

    fun setHaptics(on: Boolean) = operate { local.edit { it.copy(haptics = on) } }

    private val galleryEdit = Mutex()

    fun importMedia(uris: List<Uri>, temporary: (List<Uri>) -> Unit) = operate {
        galleryEdit.withLock {
            if (session.value != null) return@withLock
            val previous = local.current().gallery
            val known = previous.map(GalleryMedia::uri).toSet()
            val candidates = uris.distinct().filter { it.toString() !in known }
            val resolver = app.contentResolver
            val available = candidates.take((30 - previous.size).coerceAtLeast(0))
            val (items, fallback) = withContext(Dispatchers.IO) {
                val added = mutableListOf<GalleryMedia>()
                val oneOff = mutableListOf<Uri>()
                for (uri in available) {
                    if (uri.scheme != "content") continue
                    val mime = runCatching { resolver.getType(uri) }.getOrNull() ?: continue
                    if (!mime.startsWith("image/") && !mime.startsWith("video/")) continue
                    try {
                        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        added += GalleryMedia(uri.toString(), mime)
                    } catch (_: SecurityException) {
                        oneOff += uri
                    }
                }
                added to oneOff
            }
            try {
                local.edit { it.copy(gallery = it.gallery + items) }
            } catch (error: Exception) {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                    items.forEach { releaseMediaGrant(Uri.parse(it.uri)) }
                }
                throw error
            }
            if (fallback.isNotEmpty()) {
                notices.value = app.localizedText(R.string.temporary_media_access)
                temporary(fallback)
            } else if (candidates.size > available.size) {
                notices.value = app.localizedText(R.string.gallery_limit)
            } else if (items.isEmpty() && available.isNotEmpty()) {
                notices.value = app.localizedText(R.string.media_load_failed)
            }
        }
    }

    fun removeMedia(item: GalleryMedia) = operate {
        galleryEdit.withLock {
            if (session.value != null) return@withLock
            local.edit { it.copy(gallery = it.gallery.filterNot { saved -> saved.uri == item.uri }) }
            withContext(Dispatchers.IO) { releaseMediaGrant(Uri.parse(item.uri)) }
        }
    }

    private fun releaseMediaGrant(uri: Uri) {
        runCatching { app.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    fun pinViewer(enabled: Boolean) = change { it.copy(pinViewer = enabled) }
    fun selectProfile(id: String) = change { it.copy(selectedProfile = id) }

    fun saveProfile(old: Profile?, name: String) = change { settings ->
        when {
            old != null -> settings.copy(profiles = settings.profiles.map { if (it.id == old.id) it.copy(name = name, localizedDefaultName = false) else it })
            settings.profiles.size >= 24 -> settings
            else -> {
                val profile = Profile(UUID.randomUUID().toString(), name)
                settings.copy(profiles = settings.profiles + profile, selectedProfile = profile.id)
            }
        }
    }

    fun deleteProfile(id: String) = change {
        val profiles = it.profiles.filterNot { profile -> profile.id == id }
        if (profiles.isEmpty()) it else it.copy(profiles = profiles,
            selectedProfile = if (id == it.selectedProfile) profiles.first().id else it.selectedProfile)
    }

    fun start() = operate {
        val current = local.current()
        if (!current.disclosureAccepted) return@operate
        shield.start(current.settings.profile)?.let { notices.value = it }
    }

    fun consumeNotice() { notices.value = null }
    fun showNotice(message: String) { notices.value = message }

    private fun change(transform: (ShieldSettings) -> ShieldSettings) = operate {
        if (session.value != null) return@operate
        local.editSettings(transform)
    }

    private fun operate(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                notices.value = app.localizedText(R.string.save_change_failed)
            }
        }
    }
}
