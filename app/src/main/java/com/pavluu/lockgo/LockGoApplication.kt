// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import com.pavluu.lockgo.data.LocalSettings
import com.pavluu.lockgo.shield.LockGoTileService
import com.pavluu.lockgo.shield.LockGoWidget
import com.pavluu.lockgo.shield.ShieldRuntime

class LockGoApplication : Application() {
    val settings by lazy { LocalSettings(this) }
    val shield by lazy { ShieldRuntime(this) }
    private var systemLanguage = AppLanguage.English

    override fun onCreate() {
        super.onCreate()
        systemLanguage = AppLanguage.system(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val language = AppLanguage.system(this)
        if (language != systemLanguage && AppLanguage.selected(this) == null) refreshLanguageLabels()
        systemLanguage = language
    }

    internal fun refreshLanguageLabels() {
        LockGoTileService.refresh(this)
        LockGoWidget.refresh(this)
    }
}

val Context.lockGo: LockGoApplication get() = applicationContext as LockGoApplication
