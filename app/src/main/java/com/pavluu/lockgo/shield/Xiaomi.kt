// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.shield

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log

/**
 * MIUI and HyperOS silently drop activities started from the background, including our authentication screen,
 * unless the vendor permission "Display pop-up windows while running in the background" is on.
 */
object Xiaomi {
    val present: Boolean = listOf(Build.MANUFACTURER, Build.BRAND)
        .any { it.lowercase() in setOf("xiaomi", "redmi", "poco") }

    private const val OP_BACKGROUND_POPUP = 10021
    private const val SECURITY = "com.miui.securitycenter"

    /** null when the system does not let us read the vendor permission. */
    fun popupsAllowed(context: Context): Boolean? {
        if (!present) return true
        return runCatching {
            val ops = context.getSystemService(AppOpsManager::class.java)
            val int = Int::class.javaPrimitiveType!!
            val check = AppOpsManager::class.java.getMethod("checkOpNoThrow", int, int, String::class.java)
            check.invoke(ops, OP_BACKGROUND_POPUP, Process.myUid(), context.packageName) as Int == AppOpsManager.MODE_ALLOWED
        }.onFailure { Log.w("LockGo", "Cannot read the Xiaomi pop-up permission", it) }.getOrNull()
    }

    fun openPermissions(context: Context) = open(
        context,
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName(SECURITY, "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName),
    )

    fun openAutostart(context: Context) = open(
        context,
        Intent().setComponent(ComponentName(SECURITY, "com.miui.permcenter.autostart.AutoStartManagementActivity")),
    )

    /** Vendor screens differ between versions, so fall back to the standard app info page. */
    private fun open(context: Context, intent: Intent) {
        if (runCatching { context.startActivity(intent) }.isSuccess) return
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }
    }
}
