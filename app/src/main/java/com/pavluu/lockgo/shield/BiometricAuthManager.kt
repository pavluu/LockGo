// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.shield

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.pavluu.lockgo.R

class BiometricAuthManager(private val activity: FragmentActivity) {
    companion object {
        private const val methods = BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

        fun available(context: Context): Boolean =
            BiometricManager.from(context).canAuthenticate(methods) == BiometricManager.BIOMETRIC_SUCCESS
    }

    private var running = false
    private var callback: ((Boolean, String?) -> Unit)? = null
    private val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = complete(true, null)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) =
                complete(false, errString.toString())
        })

    private fun complete(success: Boolean, message: String?) {
        val handler = callback
        running = false
        callback = null
        handler?.invoke(success, message)
    }

    fun authenticate(title: String, onResult: (Boolean, String?) -> Unit) {
        if (running) return
        if (!available(activity)) {
            onResult(false, activity.getString(R.string.set_up_authentication))
            return
        }
        running = true
        callback = onResult
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title)
            .setSubtitle(activity.getString(R.string.use_device_authentication))
            .setAllowedAuthenticators(methods).build())
    }
}
