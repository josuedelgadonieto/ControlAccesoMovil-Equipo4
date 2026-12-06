package com.controlacceso.appmovil.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.controlacceso.appmovil.R
import com.controlacceso.appmovil.domain.AccessResult
import kotlinx.coroutines.delay

@Composable
fun ResultScreen(
    result: String = "pending",
    statusMessage: UiText? = null,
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
        Text(stringResource(R.string.result_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(16.dp))
        Text(statusMessage?.asString() ?: stringResource(messageFor(result)))
        Spacer(modifier = Modifier.height(16.dp))

        if (onCheckStatus != null) {
            Button(onClick = onCheckStatus, enabled = !isProcessing) {
                Text(stringResource(R.string.result_check_status))
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(onClick = onReturnToStandby, enabled = !isProcessing) {
            Text(stringResource(R.string.result_back_to_start))
        }
    }
}

// FR-28: a technical failure is never shown as access denied. Known result codes use the same
// text as AccessResult, so physical results (interlock, no presence, opening failed) are shown too.
@StringRes
private fun messageFor(result: String): Int = when (result) {
    "expired" -> R.string.request_expired_retry
    else -> AccessResult.fromCode(result)?.messageRes ?: R.string.request_processing
}
