package com.controlacceso.appmovil.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.controlacceso.appmovil.R
import com.controlacceso.appmovil.data.ApiClient
import com.controlacceso.appmovil.data.BiometricChallengeRequest
import com.controlacceso.appmovil.data.BiometricSessionRequest
import com.controlacceso.appmovil.data.DeviceBiometrics
import com.controlacceso.appmovil.data.BiometricError
import com.controlacceso.appmovil.data.LoginRequest
import java.io.IOException
import java.net.UnknownHostException
import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun IdentificationScreen(onLoggedIn: (String) -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val biometrics = remember(context) { DeviceBiometrics(context) }
    val available = activity != null && biometrics.available(context)
    var linkedCredential by remember(biometrics) { mutableStateOf(biometrics.linkedCredential()) }
    var enableBiometrics by remember { mutableStateOf(false) }
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<UiText?>(null) }
    val scope = rememberCoroutineScope()

    fun start(operation: suspend () -> String?) {
        if (loading) return
        loading = true
        error = null
        scope.launch {
            try {
                val token = operation()
                if (!token.isNullOrBlank()) {
                    password = ""
                    onLoggedIn(token)
                }
            } catch (_: UnknownHostException) {
                error = UiText.of(R.string.error_host_not_found)
            } catch (_: SSLException) {
                error = UiText.of(R.string.error_https_verification)
            } catch (_: IOException) {
                error = UiText.of(R.string.error_raspberry_unreachable)
            } catch (problem: BiometricError) {
                error = problem.message?.let(UiText::Plain) ?: UiText.of(R.string.error_phone_biometrics)
            } catch (_: GeneralSecurityException) {
                error = UiText.of(R.string.error_phone_key)
            } catch (_: ProviderException) {
                error = UiText.of(R.string.error_phone_biometrics)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: IllegalStateException) {
                error = UiText.of(R.string.error_biometric_login_incomplete)
            } finally {
                loading = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(R.string.identification_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = identifier,
            onValueChange = { identifier = it },
            label = { Text(stringResource(R.string.identification_identifier_label)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !loading,
            singleLine = true
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.identification_password_label)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !loading,
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )

        if (available) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = enableBiometrics,
                    onCheckedChange = { enableBiometrics = it },
                    enabled = !loading
                )
                Text(stringResource(R.string.identification_enable_biometrics))
            }
        } else {
            Text(
                stringResource(R.string.identification_biometrics_unavailable),
                style = MaterialTheme.typography.bodySmall
            )
        }

        error?.let { message -> Text(message.asString(), color = MaterialTheme.colorScheme.error) }
        Spacer(modifier = Modifier.height(16.dp))

        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = !loading && identifier.isNotBlank() && password.isNotBlank(),
            onClick = {
                start {
                    val newKey = if (enableBiometrics && available) biometrics.createKey() else null
                    var saved = false
                    try {
                        val response = ApiClient.service.login(
                            LoginRequest(identifier.trim(), password, newKey?.publicKey)
                        )
                        val session = response.body()
                        if (!response.isSuccessful || session?.token.isNullOrBlank()) {
                            error = loginMessage(response.code(), biometric = false)
                            return@start null
                        }
                        if (newKey != null) {
                            val id = session?.biometricCredentialId
                            if (id.isNullOrBlank()) {
                                error = UiText.of(R.string.login_biometric_link_not_confirmed)
                                enableBiometrics = false
                                return@start null
                            }
                            biometrics.save(id, newKey.alias)
                            saved = true
                            linkedCredential = biometrics.linkedCredential()
                        }
                        session?.token
                    } finally {
                        if (newKey != null && !saved) biometrics.discard(newKey.alias)
                    }
                }
            }
        ) {
            Text(stringResource(if (loading) R.string.identification_verifying else R.string.identification_login_password))
        }

        val credential = linkedCredential
        if (activity != null && available && credential != null) {
            OutlinedButton(
                onClick = {
                    password = ""
                    start {
                        val challenge = ApiClient.service.createBiometricChallenge(
                            BiometricChallengeRequest(credential.id)
                        )
                        val challengeValue = challenge.body()?.challenge
                        if (!challenge.isSuccessful || challengeValue.isNullOrBlank()) {
                            error = loginMessage(challenge.code(), biometric = true)
                            return@start null
                        }
                        val signature = biometrics.signWithBiometrics(activity, credential.alias, challengeValue)
                        val response = ApiClient.service.loginBiometrically(
                            BiometricSessionRequest(challengeValue, signature)
                        )
                        val token = response.body()?.token
                        if (!response.isSuccessful || token.isNullOrBlank()) {
                            error = loginMessage(response.code(), biometric = true)
                            return@start null
                        }
                        token
                    }
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.identification_login_biometrics))
            }
        }
    }
}

private fun loginMessage(code: Int, biometric: Boolean): UiText = UiText.of(
    when (code) {
        401 -> if (biometric) R.string.login_invalid_biometric_credential else R.string.login_invalid_credentials
        429 -> R.string.login_too_many_attempts
        503 -> R.string.login_auth_unavailable
        else -> R.string.login_failed
    }
)
