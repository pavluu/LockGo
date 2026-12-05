// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.domain

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Profile(
    val id: String,
    val name: String,
    val minutes: Int = 0,

    val locked: Set<String> = emptySet(),

    val hidden: Set<String> = emptySet(),

    val hideMode: HideMode = HideMode.Off,

    val notifHidden: Set<String> = emptySet(),

    val notifShown: Set<String> = emptySet(),

    val allExcept: Boolean = false,
    val allowed: Set<String> = emptySet(),

    val silence: Boolean = false,

    @EncodeDefault(EncodeDefault.Mode.NEVER) val packages: Set<String>? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val notificationPackages: Set<String>? = null,
    val localizedDefaultName: Boolean? = null,
) {
    val locks: Boolean get() = allExcept || locked.isNotEmpty()

    val hidesNotifications: Boolean get() = hideMode == HideMode.AllExcept || (hideMode == HideMode.Selected && notifHidden.isNotEmpty())

    val doesSomething: Boolean get() = locks || hidesNotifications || silence || minutes > 0

    fun locksApp(packageName: String): Boolean = if (allExcept) packageName !in allowed else packageName in locked

    fun hidesFrom(packageName: String): Boolean = when (hideMode) {
        HideMode.Off -> false
        HideMode.Selected -> packageName in notifHidden
        HideMode.AllExcept -> packageName !in notifShown
    }
}

@Serializable
enum class HideMode { Off, Selected, AllExcept }

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ShieldSettings(
    val profiles: List<Profile> = listOf(
        Profile("friend", "", localizedDefaultName = true),
        Profile("kids", "", minutes = 15, localizedDefaultName = true),
    ),
    val selectedProfile: String = "friend",
    val pinViewer: Boolean = false,

    @EncodeDefault(EncodeDefault.Mode.NEVER) val packages: Set<String>? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val notificationPackages: Set<String>? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val lockAllExcept: Boolean? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val allowedPackages: Set<String>? = null,
) {
    val profile: Profile
        get() = profiles.firstOrNull { it.id == selectedProfile } ?: profiles.first()

    fun updateSelected(transform: (Profile) -> Profile): ShieldSettings {
        val id = profile.id
        return copy(profiles = profiles.map { if (it.id == id) transform(it) else it })
    }

    fun migrated(): ShieldSettings {
        val old = packages != null || notificationPackages != null || lockAllExcept != null ||
            allowedPackages != null || profiles.any { it.packages != null || it.notificationPackages != null }
        if (!old) return this
        return copy(
            profiles = profiles.map {
                it.copy(
                    locked = it.packages ?: packages ?: it.locked,
                    hidden = it.notificationPackages
                        ?: (if (it.packages == null) notificationPackages else null) ?: it.hidden,
                    allExcept = lockAllExcept ?: it.allExcept,
                    allowed = allowedPackages ?: it.allowed,
                    packages = null,
                    notificationPackages = null,
                )
            },
            packages = null,
            notificationPackages = null,
            lockAllExcept = null,
            allowedPackages = null,
        )
    }
}

@Serializable
enum class ThemeMode { Dark, Light, System }

@Serializable
data class GalleryMedia(val uri: String, val mime: String)

data class InstalledApp(val name: String, val packageName: String)

data class LendingSession(
    val id: String,
    val name: String,
    val packages: Set<String>,
    val silence: Boolean,
    val deadline: Long?,

    val durationMillis: Long? = null,

    val allowed: Set<String>? = null,

    val exempt: Set<String> = emptySet(),
    val hideMode: HideMode = HideMode.Off,
    val notifHidden: Set<String> = emptySet(),
    val notifShown: Set<String> = emptySet(),

    val notifExempt: Set<String> = emptySet(),
) {
    val locksApps: Boolean get() = allowed != null || packages.isNotEmpty()

    val hidesNotifications: Boolean get() = hideMode == HideMode.AllExcept || (hideMode == HideMode.Selected && notifHidden.isNotEmpty())

    val needsListener: Boolean get() = locksApps || hidesNotifications

    fun hides(packageName: String): Boolean = when (hideMode) {
        HideMode.Off -> false
        HideMode.Selected -> packageName in notifHidden
        HideMode.AllExcept -> packageName !in notifShown && packageName !in notifExempt
    }

    fun locks(packageName: String): Boolean =
        if (allowed == null) packageName in packages else packageName !in allowed && packageName !in exempt

    fun mutes(packageName: String): Boolean = locks(packageName) || hides(packageName)
}
