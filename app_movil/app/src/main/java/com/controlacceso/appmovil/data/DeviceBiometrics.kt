package com.controlacceso.appmovil.data

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.controlacceso.appmovil.R
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Identity check on the phone before logging in (C2). Team 3's server trusts the identifier
 * of a user "already verified on the phone", so the app asks BiometricPrompt for the
 * fingerprint or, if the phone has none usable, its screen lock (PIN, pattern or password).
 * Weak biometrics are accepted because no key is used: the Moto e13 used for testing has no
 * Class 3 biometric. Nothing of this check leaves the phone.
 *
 * It also remembers the identifier linked to this phone, so the next log in only needs
 * the fingerprint.
 */
class DeviceBiometrics(context: Context) {
    private val prefs = context.getSharedPreferences("device_biometrics", Context.MODE_PRIVATE)

    fun available(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    /** Identifier that last logged in on this phone, or null. */
    fun linkedIdentifier(): String? = prefs.getString(KEY_IDENTIFIER, null)

    fun link(identifier: String) {
        prefs.edit().putString(KEY_IDENTIFIER, identifier).apply()
    }

    /**
     * Shows BiometricPrompt. Returns true if the user was verified and false if they
     * cancelled. Throws [BiometricError] if the phone could not check it (lockout, no lock…).
     */
    suspend fun verifyUser(activity: FragmentActivity): Boolean =
        suspendCancellableCoroutine { continuation ->
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (continuation.isActive) continuation.resume(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!continuation.isActive) return
                    if (errorCode in CANCEL_CODES) {
                        continuation.resume(false)
                    } else {
                        continuation.resumeWithException(BiometricError(errString.toString()))
                    }
                }
                // onAuthenticationFailed (finger not recognized) keeps the prompt open.
            })
            continuation.invokeOnCancellation { executor.execute { prompt.cancelAuthentication() } }
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(activity.getString(R.string.biometric_prompt_title))
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build()
            prompt.authenticate(info)
        }

    private companion object {
        const val KEY_IDENTIFIER = "identifier"
        // BIOMETRIC_WEAK | DEVICE_CREDENTIAL works on every API level from minSdk 24;
        // with DEVICE_CREDENTIAL the prompt shows its own cancel option.
        const val AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val CANCEL_CODES = setOf(
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED
        )
    }
}

class BiometricError(message: String) : Exception(message)
