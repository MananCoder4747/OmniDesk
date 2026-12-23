package com.omnidesk.app.feature.settings

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal

/** Uses the phone's own fingerprint, face or screen lock. */
object AppLock {
    fun isOn(context: Context) = context.getSharedPreferences("settings", 0).getBoolean("lock", false)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences("settings", 0).edit().putBoolean("lock", on).apply()
    }

    fun authenticate(activity: Activity, onSuccess: () -> Unit, onError: (String) -> Unit) {
        BiometricPrompt.Builder(activity)
            .setTitle("Unlock OmniDesk")
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
            .build()
            .authenticate(
                CancellationSignal(),
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) =
                        onError(errString.toString())
                },
            )
    }
}
