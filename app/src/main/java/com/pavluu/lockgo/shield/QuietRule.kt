// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.shield

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.service.notification.Condition
import android.service.notification.ZenPolicy
import android.util.Log
import com.pavluu.lockgo.R
import com.pavluu.lockgo.localizedText
import com.pavluu.lockgo.ui.MainActivity

class QuietRule(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val prefs = context.getSharedPreferences("lockgo_rule", Context.MODE_PRIVATE)
    private val uri = Uri.parse("condition://" + context.packageName + "/lending")
    private val configuration = ComponentName(context, MainActivity::class.java)

    @Suppress("DEPRECATION")
    fun activate(): Boolean {
        if (!manager.isNotificationPolicyAccessGranted || !release()) return false
        return try {
            val rule = AutomaticZenRule(context.localizedText(R.string.quiet_rule_name), null, configuration, uri,
                ZenPolicy.Builder().disallowAllSounds().allowAlarms(true).hideAllVisualEffects()
                    .showInNotificationList(true).build(),
                NotificationManager.INTERRUPTION_FILTER_PRIORITY, true)
            val id = manager.addAutomaticZenRule(rule) ?: return false
            if (!prefs.edit().putString("rule_id", id).commit()) {
                manager.removeAutomaticZenRule(id)
                return false
            }
            manager.setAutomaticZenRuleState(id, Condition(uri, context.localizedText(R.string.lending_session), Condition.STATE_TRUE))
            true
        } catch (error: RuntimeException) {
            Log.w("LockGo", "Could not activate the lending rule", error)
            release()
            false
        }
    }

    fun release(): Boolean {
        if (!manager.isNotificationPolicyAccessGranted) return prefs.getString("rule_id", null) == null
        return try {
            val owned = manager.automaticZenRules.filterValues { it.conditionId == uri && it.configurationActivity == configuration }
            owned.keys.forEach { id ->
                if (!manager.removeAutomaticZenRule(id) && manager.getAutomaticZenRule(id) != null) return false
            }
            prefs.edit().remove("rule_id").commit()
        } catch (error: RuntimeException) {
            Log.w("LockGo", "Could not release the lending rule", error)
            false
        }
    }

    fun intact(): Boolean {
        val id = prefs.getString("rule_id", null) ?: return false
        return runCatching { manager.getAutomaticZenRule(id)?.isEnabled == true &&
            manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL }.getOrDefault(false)
    }
}
