// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pavluu.lockgo.domain.GalleryMedia
import com.pavluu.lockgo.domain.ShieldSettings
import com.pavluu.lockgo.domain.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val stateJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
private val Context.lockGoDataStore by preferencesDataStore("lockgo")
private val stateKey = stringPreferencesKey("state")

@Serializable
data class LocalState(
    val settings: ShieldSettings = ShieldSettings(),
    val disclosureAccepted: Boolean = false,
    val onboardingDone: Boolean = false,
    val theme: ThemeMode = ThemeMode.System,
    val gallery: List<GalleryMedia> = emptyList(),

    val allowScreenshots: Boolean = false,

    val haptics: Boolean = true,
)

class LocalSettings(context: Context) {
    private val store = context.applicationContext.lockGoDataStore
    val states = store.data.map { preferences ->
        preferences[stateKey]?.let(::decode) ?: LocalState()
    }

    private fun decode(json: String): LocalState =
        stateJson.decodeFromString<LocalState>(json).let { it.copy(settings = it.settings.migrated()) }

    suspend fun current() = states.first()

    suspend fun edit(transform: (LocalState) -> LocalState) {
        store.edit { preferences ->
            val previous = preferences[stateKey]?.let(::decode) ?: LocalState()
            preferences[stateKey] = stateJson.encodeToString(transform(previous))
        }
    }

    suspend fun editSettings(transform: (ShieldSettings) -> ShieldSettings) {
        edit { old ->
            val next = transform(old.settings)
            if (next == old.settings) old else old.copy(settings = next)
        }
    }
}
