// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.fragment.app.FragmentActivity
import com.pavluu.lockgo.domain.Profile
import java.util.Locale

internal enum class AppLanguage(val locale: Locale, @StringRes val label: Int) {
    Czech(Locale.forLanguageTag("cs-CZ"), R.string.language_czech),
    German(Locale.GERMANY, R.string.language_german),
    English(Locale.US, R.string.language_english);

    companion object {
        private const val LANGUAGE_TAG = "language_tag"

        private fun preferences(context: Context) =
            context.getSharedPreferences("lockgo_language", Context.MODE_PRIVATE)

        fun selected(context: Context): AppLanguage? {
            val tag = preferences(context).getString(LANGUAGE_TAG, null)
            return entries.firstOrNull { it.locale.toLanguageTag() == tag }
        }

        fun effective(context: Context): AppLanguage = selected(context) ?: system(context)

        fun system(context: Context): AppLanguage {
            val locales = context.applicationContext.resources.configuration.locales
            val language = if (locales.isEmpty) null else locales[0].language
            return entries.firstOrNull { it.locale.language == language } ?: English
        }

        fun select(context: Context, language: AppLanguage?) {
            preferences(context).edit().putString(LANGUAGE_TAG, language?.locale?.toLanguageTag()).apply()
        }
    }
}

private fun Context.withAppLanguage(): Context {
    val locale = AppLanguage.effective(this).locale
    val current = resources.configuration.locales
    if (current.size() == 1 && current[0] == locale) return this
    return createConfigurationContext(Configuration().apply { setLocales(LocaleList(locale)) })
}

internal fun Context.localizedText(@StringRes res: Int, vararg args: Any?): String {
    val context = withAppLanguage()
    return if (args.isEmpty()) context.getString(res) else context.getString(res, *args)
}

internal fun Profile.localizedName(context: Context): String {
    val defaultLabel = when (id) {
        "friend" -> if (localizedDefaultName ?: (name == "Půjčuji kamarádovi")) R.string.profile_friend else null
        "kids" -> if (localizedDefaultName ?: (name == "Režim pro děti")) R.string.profile_kids else null
        else -> null
    }
    return defaultLabel?.let { context.localizedText(it) } ?: name
}

abstract class LocalizedActivity : FragmentActivity() {
    /** True only for debug builds; used to allow screen recording while preparing store review videos. */
    protected fun debuggable(): Boolean =
        (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withAppLanguage())
    }

    override fun onResume() {
        super.onResume()
        if (resources.configuration.locales[0] != AppLanguage.effective(this).locale) recreate()
    }
}
