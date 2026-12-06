package com.controlacceso.appmovil.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay

@Composable
fun ResultScreen(
    result: String = "pending",
    statusMessage: String? = null,
    isProcessing: Boolean = false,
    onCheckStatus: (() -> Unit)? = null,
    onReturnToStandby: () -> Unit
) {
    // LAC-86: with a final result (not processing, and "Check status" is not
    // offered), it returns to the start screen by itself after a few seconds.
    LaunchedEffect(isProcessing, onCheckStatus) {
        if (!isProcessing && onCheckStatus == null) {
            delay(6_000L)
            onReturnToStandby()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Resultado", style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(16.dp))
        Text(statusMessage ?: messageFor(result))
        Spacer(modifier = Modifier.height(16.dp))

        if (onCheckStatus != null) {
            Button(onClick = onCheckStatus, enabled = !isProcessing) {
                Text("Consultar estado")
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(onClick = onReturnToStandby, enabled = !isProcessing) {
            Text("Volver al inicio")
        }
    }
}

// FR-28: a technical failure is never shown as access denied.
private fun messageFor(result: String): String = when (result) {
    "autorizado" -> "Acceso autorizado"
    "sin_permiso" -> "Acceso denegado"
    "no_reconocido" -> "Usuario no reconocido"
    "error_sistema" -> "Falla técnica, intenta otro método"
    "expired" -> "La solicitud expiró, intenta de nuevo"
    else -> "Procesando…"
}