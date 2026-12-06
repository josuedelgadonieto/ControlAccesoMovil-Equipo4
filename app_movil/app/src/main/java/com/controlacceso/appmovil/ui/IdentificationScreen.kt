package com.controlacceso.appmovil.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.controlacceso.appmovil.R
import com.controlacceso.appmovil.data.BiometricError
import com.controlacceso.appmovil.data.DeviceBiometrics
import kotlinx.coroutines.CancellationException

/**
 * Identification (C2): the user types the identifier (or the one linked to this phone is
 * filled in) and confirms it with the fingerprint or the screen lock. Team 3's server only receives the
 * identifier of a user already verified on the phone. The screen only shows [isProcessing]
 * and [message] from AccessUiState and calls the ViewModel; it never talks to the network.
 * [localError] covers phone-side failures (BiometricPrompt).
 */
@Composable
fun IdentificationScreen(
    isProcessing: Boolean,
    message: UiText?,
    biometrics: DeviceBiometrics,
    onLogIn: (identifier: String, verifyUser: suspend () -> Boolean) -> Unit
) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val available = activity != null && biometrics.available(context)
    var identifier by remember { mutableStateOf(biometrics.linkedIdentifier().orEmpty()) }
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

        if (!available) {
            Text(
                stringResource(R.string.identification_biometrics_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        (localError ?: message)?.let { text ->
            Text(text.asString(), color = MaterialTheme.colorScheme.error)
        }
        Spacer(modifier = Modifier.height(16.dp))

        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = !isProcessing && available && identifier.isNotBlank(),
            onClick = {
                val currentActivity = activity ?: return@Button
                localError = null
                onLogIn(identifier.trim()) {
                    try {
                        biometrics.verifyUser(currentActivity)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (problem: BiometricError) {
                        localError = problem.message?.let(UiText::Plain) ?: UiText.of(R.string.error_phone_biometrics)
                        false
                    } catch (_: Exception) {
                        localError = UiText.of(R.string.error_phone_biometrics)
                        false
                    }
                }
            }
        ) {
            Text(
                stringResource(
                    if (isProcessing) R.string.identification_verifying else R.string.identification_login
                )
            )
        }
    }
}
