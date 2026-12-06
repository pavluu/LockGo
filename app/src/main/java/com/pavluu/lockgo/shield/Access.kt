// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.shield

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pavluu.lockgo.R
import com.pavluu.lockgo.domain.LendingSession
import com.pavluu.lockgo.domain.Profile
import com.pavluu.lockgo.localizedText

data class Needs(val locking: Boolean, val hiding: Boolean, val silence: Boolean, val timer: Boolean) {
    companion object {
        fun of(profile: Profile) = Needs(profile.locks, profile.locks || profile.hidesNotifications, profile.silence, profile.minutes > 0)

        fun of(session: LendingSession) = Needs(
            session.locksApps, session.needsListener, session.silence, session.deadline != null,
        )
    }
}

data class Access(
    val usage: Boolean,
    val overlay: Boolean,
    val listener: Boolean,
    val dnd: Boolean,
    val notification: Boolean,
    val admin: Boolean,
    val auth: Boolean,
    /** Xiaomi background pop-ups; null when it cannot be read. */
    val popups: Boolean? = true,
) {
    fun problem(context: Context, needs: Needs): String? = when {
        !auth -> context.localizedText(R.string.require_screen_lock)
        !notification -> context.localizedText(R.string.require_notifications)
        needs.locking && (!usage || !overlay) -> context.localizedText(R.string.require_app_access)
        needs.locking && popups == false -> context.localizedText(R.string.require_popups)
        needs.hiding && !listener -> context.localizedText(R.string.require_notification_access)
        needs.silence && !dnd -> context.localizedText(R.string.require_dnd)
        needs.timer && !admin -> context.localizedText(R.string.require_timer_access)
        else -> null
    }

    companion object {
        fun read(context: Context): Access {
            val ops = context.getSystemService(AppOpsManager::class.java)
            val manager = context.getSystemService(NotificationManager::class.java)
            val admin = context.getSystemService(DevicePolicyManager::class.java)
            val usageMode = if (Build.VERSION.SDK_INT >= 36) {
                ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
            return Access(
                usage = usageMode == AppOpsManager.MODE_ALLOWED,
                overlay = Settings.canDrawOverlays(context),
                listener = manager.isNotificationListenerAccessGranted(ComponentName(context, LockGoNotificationListener::class.java)),
                dnd = manager.isNotificationPolicyAccessGranted,
                notification = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                    (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED),
                admin = admin.isAdminActive(ComponentName(context, LockGoDeviceAdmin::class.java)),
                auth = BiometricAuthManager.available(context),
                popups = Xiaomi.popupsAllowed(context),
            )
        }
    }
}

class LockGoDeviceAdmin : android.app.admin.DeviceAdminReceiver()
