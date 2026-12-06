package com.controlacceso.appmovil.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.controlacceso.appmovil.R

@Composable
fun RequestScreen(
    presenceDetected: Boolean = false,
    presenceMessage: UiText? = null,
    onRequestAccess: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = stringResource(R.string.request_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = presenceMessage?.asString() ?: stringResource(
                if (presenceDetected) R.string.request_presence_detected else R.string.request_waiting_presence
            )
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onRequestAccess,
            enabled = presenceDetected,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.request_button))
        }
    }
}
