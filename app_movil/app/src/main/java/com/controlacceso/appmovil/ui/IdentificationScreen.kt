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
import com.controlacceso.appmovil.data.BiometricError
import com.controlacceso.appmovil.data.DeviceBiometrics
import com.controlacceso.appmovil.data.NewBiometricKey
import java.security.GeneralSecurityException
import java.security.ProviderException
import kotlinx.coroutines.CancellationException

/**
 * Identification (C2): ID + password, or biometrics on a linked phone. It only shows
 * [isProcessing] and [message] from AccessUiState and calls the ViewModel through the callbacks;
 * it never talks to the network. [localError] covers phone-side failures (Keystore, BiometricPrompt).
 */
@Composable
fun IdentificationScreen(
    isProcessing: Boolean,
    message: UiText?,
    biometrics: DeviceBiometrics,
    onLogIn: (identifier: String, password: String, newKey: NewBiometricKey?) -> Unit,
    onLogInBiometrically: (credentialId: String, signChallenge: suspend (String) -> String?) -> Unit
) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val available = activity != null && biometrics.available(context)
    val linkedCredential = remember(biometrics) { biometrics.linkedCredential() }
    var enableBiometrics by remember { mutableStateOf(false) }
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<UiText?>(null) }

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
            enabled = !isProcessing,
            singleLine = true
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.identification_password_label)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isProcessing,
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )

        if (available) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = enableBiometrics,
                    onCheckedChange = { enableBiometrics = it },
                    enabled = !isProcessing
                )
                Text(stringResource(R.string.identification_enable_biometrics))
            }
        } else {
            Text(
                stringResource(R.string.identification_biometrics_unavailable),
                style = MaterialTheme.typography.bodySmall
            )
        }

        (localError ?: message)?.let { text ->
            Text(text.asString(), color = MaterialTheme.colorScheme.error)
        }
        Spacer(modifier = Modifier.height(16.dp))

        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = !isProcessing && identifier.isNotBlank() && password.isNotBlank(),
            onClick = {
                localError = null
                val newKey = if (enableBiometrics && available) {
                    try {
                        biometrics.createKey()
                    } catch (_: GeneralSecurityException) {
                        localError = UiText.of(R.string.error_phone_key)
                        return@Button
                    } catch (_: ProviderException) {
                        localError = UiText.of(R.string.error_phone_biometrics)
                        return@Button
                    }
                } else {
                    null
                }
                onLogIn(identifier.trim(), password, newKey)
            }
        ) {
            Text(
                stringResource(
                    if (isProcessing) R.string.identification_verifying else R.string.identification_login_password
                )
            )
        }

        if (activity != null && available && linkedCredential != null) {
            OutlinedButton(
                onClick = {
                    password = ""
                    localError = null
                    onLogInBiometrically(linkedCredential.id) { challenge ->
                        try {
                            biometrics.signWithBiometrics(activity, linkedCredential.alias, challenge)
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (problem: BiometricError) {
                            localError = problem.message?.let(UiText::Plain) ?: UiText.of(R.string.error_phone_biometrics)
                            null
                        } catch (_: GeneralSecurityException) {
                            localError = UiText.of(R.string.error_phone_key)
                            null
                        } catch (_: ProviderException) {
                            localError = UiText.of(R.string.error_phone_biometrics)
                            null
                        } catch (_: Exception) {
                            localError = UiText.of(R.string.error_biometric_login_incomplete)
                            null
                        }
                    }
                },
                enabled = !isProcessing,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.identification_login_biometrics))
            }
        }
    }
}
