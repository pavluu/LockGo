// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.shield

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.pavluu.lockgo.R
import com.pavluu.lockgo.domain.HideMode
import com.pavluu.lockgo.domain.LendingSession
import com.pavluu.lockgo.domain.Profile
import com.pavluu.lockgo.localizedName
import com.pavluu.lockgo.localizedText
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class ShieldRuntime(private val context: Context) {
    private val sessionState = MutableStateFlow<LendingSession?>(null)
    private val statusState = MutableStateFlow("")
    val session = sessionState.asStateFlow()
    val status = statusState.asStateFlow()
    internal val quiet = QuietRule(context)
    internal var pending: LendingSession? = null
        private set
    internal var gate: String? = null
    internal var granted: String? = null
    internal var observedPackage: String? = null
    internal var listenerConnected = false

    internal val hiddenNotifications = mutableMapOf<String, MutableSet<String>>()

    fun start(profile: Profile): String? {
        if (session.value != null || pending != null) return context.localizedText(R.string.lending_already_active)
        if (!profile.doesSomething) return context.localizedText(R.string.profile_not_configured, profile.localizedName(context))
        Access.read(context).problem(context, Needs.of(profile))?.let { return it }
        val timed = profile.minutes > 0
        pending = LendingSession(
            id = UUID.randomUUID().toString(),
            name = profile.localizedName(context),
            packages = if (profile.allExcept) emptySet() else profile.locked - context.packageName,
            silence = profile.silence,
            deadline = if (timed) SystemClock.elapsedRealtime() + profile.minutes * 60_000L else null,
            durationMillis = if (timed) profile.minutes * 60_000L else null,
            allowed = if (profile.allExcept) profile.allowed + context.packageName else null,
            exempt = if (profile.allExcept) neverLocked() else emptySet(),
            hideMode = profile.hideMode,
            notifHidden = profile.notifHidden - context.packageName,
            notifShown = profile.notifShown,
            notifExempt = if (profile.hideMode == HideMode.AllExcept) neverLocked() else emptySet(),
        )
        return try {
            ContextCompat.startForegroundService(context, Intent(context, AppMonitorService::class.java))
            null
        } catch (_: IllegalStateException) {
            pending = null
            context.localizedText(R.string.start_service_refused)
        } catch (_: SecurityException) {
            pending = null
            context.localizedText(R.string.permission_revoked)
        }
    }

    private fun neverLocked(): Set<String> {
        val manager = context.packageManager
        val homes = manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }
        val dialer = runCatching { context.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        return (homes + listOfNotNull(dialer) +
            listOf(context.packageName, "android", "com.android.settings", "com.android.systemui",
                "com.android.phone", "com.android.server.telecom", "com.android.emergency")).toSet()
    }

    internal fun started(session: LendingSession) {
        pending = null
        hiddenNotifications.clear()
        sessionState.value = session
        message("")
        refresh()
    }

    internal fun clear(message: String = "") {
        pending = null
        sessionState.value = null
        gate = null
        granted = null
        observedPackage = null
        message(message)
        refresh()
    }

    fun afterAuthorizedStop(expectedId: String) {
        if (session.value?.id != expectedId) return
        val released = !session.value!!.silence || quiet.release()
        clear(if (released) "" else context.localizedText(R.string.turn_off_quiet_rule))
        context.stopService(Intent(context, AppMonitorService::class.java))
    }

    fun recoverQuietRule() {
        if (session.value == null && pending == null && !quiet.release()) {
            message(context.localizedText(R.string.check_quiet_rule))
        }
    }

    internal fun message(text: String) { statusState.value = text }

    private fun refresh() {
        LockGoTileService.refresh(context)
        LockGoWidget.refresh(context)
    }
}
