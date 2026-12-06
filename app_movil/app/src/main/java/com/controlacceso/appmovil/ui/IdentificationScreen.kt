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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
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
    var error by remember { mutableStateOf<String?>(null) }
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
                error = "No se encontró raspberrypi.local en la red."
            } catch (_: SSLException) {
                error = "No se pudo verificar la conexión HTTPS con la Raspberry Pi."
            } catch (_: IOException) {
                error = "No se pudo conectar con la Raspberry Pi."
            } catch (problem: BiometricError) {
                error = problem.message
            } catch (_: GeneralSecurityException) {
                error = "No se pudo usar la clave del teléfono. Ingresa con tu contraseña para volver a activar la biometría."
            } catch (_: ProviderException) {
                error = "El teléfono no pudo usar la biometría. Puedes ingresar con tu contraseña."
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: IllegalStateException) {
                error = "No se pudo completar el inicio biométrico. Puedes ingresar con tu contraseña."
            } finally {
                loading = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Identificación", style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = identifier,
            onValueChange = { identifier = it },
            label = { Text("Identificador") },
            modifier = Modifier.fillMaxWidth(),
            enabled = !loading,
            singleLine = true
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Clave") },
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
                Text("Activar biometría en este teléfono")
            }
        } else {
            Text(
                "La biometría fuerte no está disponible en este teléfono.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        error?.let { message -> Text(message, color = MaterialTheme.colorScheme.error) }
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
                                error = "El servidor no confirmó el vínculo biométrico. Puedes entrar con tu contraseña."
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
            Text(if (loading) "Verificando…" else "Ingresar con ID y contraseña")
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
                Text("Ingresar con biometría")
            }
        }
    }
}

private fun loginMessage(code: Int, biometric: Boolean): String = when (code) {
    401 -> if (biometric) "La credencial biométrica no es válida. Reintenta o usa tu contraseña."
           else "Identificador o clave incorrectos."
    429 -> "Demasiados intentos. Espera antes de volver a intentar."
    503 -> "El servicio de autenticación no está disponible."
    else -> "No se pudo iniciar sesión."
}
