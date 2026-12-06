// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.shield

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.pavluu.lockgo.R
import com.pavluu.lockgo.domain.LendingSession
import com.pavluu.lockgo.localizedText
import com.pavluu.lockgo.lockGo
import com.pavluu.lockgo.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val runtime get() = lockGo.shield
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var ownsRule = false
    private var lastLaunch = -2_000L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (runtime.session.value != null) return START_NOT_STICKY
        makeChannel()
        try {
            startForeground(ID, notification(localizedText(R.string.preparing_session)))
        } catch (_: RuntimeException) {
            runtime.clear(localizedText(R.string.foreground_service_failed))
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val pending = runtime.pending
        if (pending == null) {
            runtime.recoverQuietRule()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val error = Access.read(this).problem(this, Needs.of(pending))
        if (error != null || pending.silence && !runtime.quiet.activate()) {
            runtime.clear(error ?: localizedText(R.string.quiet_rule_failed))
            stopSelf(startId)
        } else {
            ownsRule = pending.silence
            runtime.started(pending)
            scope.launch { monitor(pending) }
        }
        return START_NOT_STICKY
    }

    private suspend fun monitor(session: LendingSession) {
        val usage = getSystemService(UsageStatsManager::class.java)
        val power = getSystemService(PowerManager::class.java)
        val keyguard = getSystemService(KeyguardManager::class.java)
        var since = System.currentTimeMillis() - 3_000
        var lastCheck = -2_000L
        var health = ""
        var displayed: String? = null
        var timerStatus = ""
        var timerPending = session.deadline
        var access = Access.read(this)
        while (scope.isActive && runtime.session.value?.id == session.id) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastCheck >= 2_000) {
                access = Access.read(this)
                health = when {
                    session.locksApps && (!access.usage || !access.overlay) -> localizedText(R.string.app_lock_limited)
                    session.locksApps && access.popups == false -> localizedText(R.string.require_popups)
                    !access.auth -> localizedText(R.string.authentication_unavailable)
                    session.needsListener && (!access.listener || !runtime.listenerConnected) ->
                        localizedText(R.string.listener_disconnected)
                    !access.notification -> localizedText(R.string.status_notification_disabled)
                    session.silence && (!access.dnd || !runtime.quiet.intact()) -> localizedText(R.string.quiet_rule_unavailable)
                    timerPending != null && !access.admin -> localizedText(R.string.timer_permission_missing)
                    else -> ""
                }
                lastCheck = now
            }
            if (timerPending?.let { now >= it } == true) {
                timerPending = null
                val result = runCatching { getSystemService(DevicePolicyManager::class.java).lockNow() }
                timerStatus = if (result.isSuccess) localizedText(R.string.timer_locked)
                else localizedText(R.string.timer_lock_failed)
                runtime.granted = null
            }
            runtime.message(listOf(health, timerStatus).filter(String::isNotEmpty).joinToString(" "))
            val line = runtime.status.value.ifBlank { session.name }
            if (line != displayed) {
                notifications.notify(ID, notification(line))
                displayed = line
            }

            val end = System.currentTimeMillis()
            if (!power.isInteractive || keyguard.isKeyguardLocked) {
                runtime.granted = null
                runtime.observedPackage = null
                since = end
            } else if (access.usage && access.overlay) {
                if (end < since || end - since > 4_000) since = end - 1_000
                val begin = since
                val latest = withContext(Dispatchers.IO) { resumedPackage(usage, begin, end) }
                if (runtime.session.value?.id != session.id) return
                since = end
                if (latest != null) {
                    val verificationWindow = runtime.gate != null &&
                        latest in setOf(packageName, "android", "com.android.systemui", "com.android.settings")
                    if (!verificationWindow) {
                        if (latest != runtime.observedPackage) runtime.granted = null
                        runtime.observedPackage = latest
                    }
                }
                val target = runtime.observedPackage
                if (target != null && session.locks(target) && runtime.granted != target &&
                    runtime.gate == null && now - lastLaunch >= 1_500) {
                    lastLaunch = now
                    val gate = Intent(this, AppGateActivity::class.java)
                        .putExtra(AppGateActivity.TARGET, target)
                        .putExtra(AppGateActivity.SESSION_ID, session.id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                    try {
                        startActivity(gate)
                    } catch (error: RuntimeException) {
                        Log.w("LockGo", "Android refused the authentication activity", error)
                    }
                }
            } else {
                runtime.granted = null
                runtime.observedPackage = null
                since = end
            }
            val remaining = timerPending?.minus(SystemClock.elapsedRealtime()) ?: 400
            delay(remaining.coerceIn(1, 400))
        }
    }

    private fun resumedPackage(usage: UsageStatsManager, start: Long, end: Long): String? =
        runCatching {
            val events = usage.queryEvents(start, end) ?: return@runCatching null
            val event = UsageEvents.Event()
            var latest: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED &&
                    event.className != AppGateActivity::class.java.name) latest = event.packageName
            }
            latest
        }.getOrNull()

    private fun makeChannel() {
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, localizedText(R.string.lending_status_channel), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
        )
    }

    private fun notification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(localizedText(R.string.lending_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(PendingIntent.getActivity(this, 21, Intent(this, ShieldActionActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .build()

    private fun postSummary() {
        val hidden = runtime.hiddenNotifications
        val total = hidden.values.sumOf { it.size }
        if (total > 0 && NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            val names = hidden.entries.sortedByDescending { it.value.size }.take(8).map { (name, keys) ->
                val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(name, 0)).toString() }
                    .getOrDefault(name)
                localizedText(R.string.notification_count_by_app, label, keys.size)
            }
            notifications.createNotificationChannel(
                NotificationChannel(SUMMARY_CHANNEL, localizedText(R.string.hidden_summary_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
            notifications.notify(SUMMARY_ID, NotificationCompat.Builder(this, SUMMARY_CHANNEL)
                .setSmallIcon(R.drawable.ic_shield)
                .setContentTitle(localizedText(R.string.hidden_summary_title, total))
                .setContentText(names.joinToString(", "))
                .setStyle(NotificationCompat.BigTextStyle().bigText(names.joinToString("\n")))
                .setContentIntent(PendingIntent.getActivity(this, 23, Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build())
        }
        hidden.clear()
    }

    override fun onDestroy() {
        postSummary()
        scope.cancel()
        val message = if (ownsRule && !runtime.quiet.release()) localizedText(R.string.turn_off_quiet_rule)
            else runtime.status.value
        runtime.clear(message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val ID = 11
        private const val SUMMARY_ID = 12
        private const val SUMMARY_CHANNEL = "lockgo_summary"
        private const val CHANNEL = "lockgo_shield"
    }
}
