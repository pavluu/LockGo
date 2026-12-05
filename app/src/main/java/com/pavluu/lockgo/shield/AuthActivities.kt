// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.shield

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.pavluu.lockgo.LocalizedActivity
import com.pavluu.lockgo.R
import com.pavluu.lockgo.lockGo
import com.pavluu.lockgo.ui.DeviceLockGoTheme
import com.pavluu.lockgo.ui.Haptics
import com.pavluu.lockgo.ui.MainActivity
import com.pavluu.lockgo.ui.StatusScreen
import com.pavluu.lockgo.ui.lockGoEdgeToEdge
import com.pavluu.lockgo.ui.toImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class AppGateActivity : LocalizedActivity() {
    private var target: String? = null
    private var completed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockGoEdgeToEdge()
        if (!debuggable()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val name = intent.getStringExtra(TARGET)
        val info = name?.let { runCatching { packageManager.getApplicationInfo(it, 0) }.getOrNull() }
        val label = info?.let { runCatching { packageManager.getApplicationLabel(it).toString() }.getOrNull() }
        val icon = info?.let { runCatching { packageManager.getApplicationIcon(it).toImageBitmap() }.getOrNull() }
        setContent {
            DeviceLockGoTheme(this) {
                StatusScreen(
                    if (label != null) getString(R.string.named_app_locked, label) else getString(R.string.app_locked),
                    getString(R.string.verify_to_open_app), getString(R.string.back_to_home_screen), ::home, icon,
                )
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = home()
        })
        val runtime = lockGo.shield
        val session = runtime.session.value
        if (session == null || name == null || session.id != intent.getStringExtra(SESSION_ID) ||
            !session.locks(name) || runtime.gate != null || runtime.observedPackage != name) {
            finish()
            return
        }
        target = name
        runtime.gate = name
        val auth = BiometricAuthManager(this)
        val haptics = Haptics(window.decorView)
        auth.authenticate(getString(R.string.unlock_app)) { ok, _ ->
            if (isFinishing || isDestroyed) return@authenticate
            if (ok && runtime.session.value?.id == session.id && runtime.observedPackage == name) {
                haptics.confirm()
                runtime.granted = name
                completed = true
                finishAndRemoveTask()
            } else {
                haptics.reject()
                home()
            }
        }
    }

    private fun home() {
        if (completed) return
        completed = true
        lockGo.shield.observedPackage = null
        lockGo.shield.granted = null
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
            .onSuccess { finishAndRemoveTask() }
            .onFailure { completed = false }
    }

    override fun onDestroy() {
        if (target != null && lockGo.shield.gate == target) lockGo.shield.gate = null
        super.onDestroy()
    }

    companion object {
        const val TARGET = "target"
        const val SESSION_ID = "session"
    }
}

class ShieldActionActivity : LocalizedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockGoEdgeToEdge()
        if (!debuggable()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent { DeviceLockGoTheme(this) { StatusScreen("LockGo", getString(R.string.please_wait), getString(R.string.back), ::finish) } }
        val runtime = lockGo.shield
        val active = runtime.session.value
        if (active != null) {
            val auth = BiometricAuthManager(this)
            val haptics = Haptics(window.decorView)
            auth.authenticate(getString(R.string.end_lending)) { ok, error ->
                if (isFinishing || isDestroyed) return@authenticate
                if (ok) {
                    haptics.confirm()
                    runtime.afterAuthorizedStop(active.id)
                    finishAndRemoveTask()
                } else if (!BiometricAuthManager.available(this)) {
                    notice(error.orEmpty(), false)
                } else finishAndRemoveTask()
            }
            return
        }
        lifecycleScope.launch {
            try {
                runtime.recoverQuietRule()
                val local = lockGo.settings.current()
                if (!local.disclosureAccepted) {
                    notice(getString(R.string.complete_permissions_first), true)
                    return@launch
                }
                val message = runtime.start(local.settings.profile)
                if (message != null) {
                    notice(message, runtime.pending == null)
                    return@launch
                }
                val running = withTimeoutOrNull(4_000) { runtime.session.first { it != null } }
                if (running != null) finishAndRemoveTask()
                else notice(runtime.status.value.ifBlank { getString(R.string.service_not_started) }, true)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                notice(getString(R.string.settings_unavailable), true)
            }
        }
    }

    private fun notice(message: String, openApp: Boolean) {
        setContent {
            DeviceLockGoTheme(this) {
                StatusScreen(
                    title = "LockGo",
                    description = message,
                    action = if (openApp) getString(R.string.open_lockgo_settings) else getString(R.string.back),
                    perform = {
                        if (openApp) startActivity(Intent(this, MainActivity::class.java))
                        finishAndRemoveTask()
                    },
                )
            }
        }
    }
}
