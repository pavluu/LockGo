// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.shield

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.pavluu.lockgo.data.LocalState
import com.pavluu.lockgo.domain.LendingSession
import com.pavluu.lockgo.lockGo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class LockGoNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var active: LendingSession? = null
    private var connected = false

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            combine(lockGo.settings.states, lockGo.shield.session) { local: LocalState, session ->
                if (!local.disclosureAccepted) null else session
            }.distinctUntilChanged().collect { session ->
                active = session
                if (connected) removePosted()
            }
        }
    }

    override fun onListenerConnected() {
        connected = true
        lockGo.shield.listenerConnected = true
        removePosted()
    }

    override fun onListenerDisconnected() {
        connected = false
        lockGo.shield.listenerConnected = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val session = active
        if (!connected || session == null || sbn.packageName == packageName) return

        val hide = session.locks(sbn.packageName) ||
            (session.hides(sbn.packageName) && sbn.notification.category !in keep)
        if (hide) {
            lockGo.shield.hiddenNotifications.getOrPut(sbn.packageName) { mutableSetOf() }.add(sbn.key)
            runCatching { cancelNotification(sbn.key) }
        }
    }

    private val keep = setOf(Notification.CATEGORY_CALL, Notification.CATEGORY_ALARM, Notification.CATEGORY_NAVIGATION)

    private fun removePosted() {
        runCatching { activeNotifications?.forEach(::onNotificationPosted) }
    }

    override fun onDestroy() {
        lockGo.shield.listenerConnected = false
        scope.cancel()
        super.onDestroy()
    }
}
