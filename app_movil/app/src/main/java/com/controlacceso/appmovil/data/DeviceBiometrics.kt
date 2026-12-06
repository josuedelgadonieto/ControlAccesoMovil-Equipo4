package com.controlacceso.appmovil.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.controlacceso.appmovil.R
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

class DeviceBiometrics(context: Context) {
    private val prefs = context.getSharedPreferences("device_biometrics", Context.MODE_PRIVATE)
    private val keyStore get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun available(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        ) == BiometricManager.BIOMETRIC_SUCCESS

    fun linkedCredential(): BiometricCredential? {
        val id = prefs.getString("id", null) ?: return null
        val alias = prefs.getString("alias", null) ?: return null
        return BiometricCredential(id, alias)
    }

    fun createKey(): NewBiometricKey {
        val alias = "control_acceso_" + UUID.randomUUID()
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            spec.setUserAuthenticationValidityDurationSeconds(-1)
        }

        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        generator.initialize(spec.build())
        val publicKey = generator.generateKeyPair().public.encoded
        return NewBiometricKey(alias, Base64.encodeToString(publicKey, Base64.NO_WRAP))
    }

    fun save(id: String, alias: String) {
        val previous = linkedCredential()
        check(prefs.edit().putString("id", id).putString("alias", alias).commit())
        if (previous != null && previous.alias != alias) {
            discard(previous.alias)
        }
    }

    fun discard(alias: String) {
        runCatching { keyStore.deleteEntry(alias) }
    }

    suspend fun signWithBiometrics(activity: FragmentActivity, alias: String, challenge: String): String =
        suspendCancellableCoroutine { continuation ->
            val password = keyStore.getKey(alias, null) as? PrivateKey
            if (password == null) {
                continuation.resumeWithException(IllegalStateException("Biometric key not found; enable biometrics again."))
                return@suspendCancellableCoroutine
            }
            val signature = Signature.getInstance("SHA256withECDSA").apply { initSign(password) }
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (!continuation.isActive) return
                    try {
                        val operation = checkNotNull(result.cryptoObject?.signature)
                        operation.update(challenge.toByteArray(Charsets.US_ASCII))
                        continuation.resume(Base64.encodeToString(operation.sign(), Base64.NO_WRAP))
                    } catch (error: Exception) {
                        continuation.resumeWithException(error)
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(BiometricError(errString.toString()))
                    }
                }
            })
            continuation.invokeOnCancellation { executor.execute { prompt.cancelAuthentication() } }
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(activity.getString(R.string.biometric_prompt_title))
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText(activity.getString(R.string.biometric_prompt_use_password))
                .build()
            prompt.authenticate(info, BiometricPrompt.CryptoObject(signature))
        }
}

data class NewBiometricKey(val alias: String, val publicKey: String)
data class BiometricCredential(val id: String, val alias: String)
class BiometricError(message: String) : Exception(message)
