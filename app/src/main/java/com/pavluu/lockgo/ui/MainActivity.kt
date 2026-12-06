// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.ui

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.pavluu.lockgo.LocalizedActivity
import com.pavluu.lockgo.R
import com.pavluu.lockgo.shield.LockGoDeviceAdmin
import com.pavluu.lockgo.shield.ShieldActionActivity
import com.pavluu.lockgo.shield.Xiaomi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

enum class PermissionStep { Usage, Overlay, Popups, Listener, Dnd, Notification, Admin, ScreenLock }

class MainActivity : LocalizedActivity() {
    private val vm by lazy { ViewModelProvider(this)[MainViewModel::class.java] }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refresh() }
    private val mediaPicker = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { media ->
        if (media.isNotEmpty()) vm.importMedia(media, ::openGalleryMedia)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockGoEdgeToEdge()

        if (!debuggable()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(vm.state, vm.session) { state, session -> state?.allowScreenshots == true && session == null }
                    .distinctUntilChanged()
                    .collect { allowed ->
                        if (allowed) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        else if (!debuggable()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
            }
        }
        setContent {
            DeviceLockGoTheme(this) {
                LockGoScreen(vm, ::openPermission, ::pickMedia, ::openGalleryMedia) {
                    startActivity(Intent(this, ShieldActionActivity::class.java))
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refresh()
    }

    private fun openGalleryMedia(media: List<Uri>) {
        if (media.isNotEmpty()) startActivity(ViewerActivity.intentFor(this, media))
    }

    private fun pickMedia() = mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))

    private fun openPermission(step: PermissionStep) {
        val intent = when (step) {
            PermissionStep.Popups -> return Xiaomi.openPermissions(this)
            PermissionStep.Usage -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            PermissionStep.Overlay -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            PermissionStep.Listener -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            PermissionStep.Dnd -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            PermissionStep.ScreenLock -> Intent(Settings.ACTION_SECURITY_SETTINGS)
            PermissionStep.Notification -> {
                if (Build.VERSION.SDK_INT >= 33 && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                    && !getPreferences(MODE_PRIVATE).getBoolean("asked_notifications", false)) {
                    getPreferences(MODE_PRIVATE).edit().putBoolean("asked_notifications", true).apply()
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    return
                }
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            PermissionStep.Admin -> if (vm.access.value.admin) Intent(Settings.ACTION_SECURITY_SETTINGS)
            else Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(this, LockGoDeviceAdmin::class.java))
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.device_admin_explanation))
        }
        runCatching { startActivity(intent) }
            .onFailure { vm.showNotice(getString(R.string.settings_screen_unavailable)) }
    }
}
