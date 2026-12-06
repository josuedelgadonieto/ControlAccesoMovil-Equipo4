package com.controlacceso.appmovil.ui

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

/** Time a final result stays on screen before returning to idle by itself (C5). */
const val RESULT_AUTO_RETURN_MS = 6_000L

/**
 * Result (C5): shows the system decision ([finalResult]) or the progress/technical [message].
 * FR-28: a technical failure is never shown as access denied, and physical results (interlock,
 * no presence, opening failed) use their own AccessResult text.
 */
@Composable
fun ResultScreen(
    finalResult: AccessResult?,
    message: UiText?,
    isProcessing: Boolean,
    canRetryStatus: Boolean,
    onCheckStatus: () -> Unit,
    onReturnToIdle: () -> Unit
) {
    // LAC-86: with a final result (not processing, and "Check status" is not offered),
    // it returns to idle by itself after a few seconds, closing the session.
    LaunchedEffect(isProcessing, canRetryStatus) {
        if (!isProcessing && !canRetryStatus) {
            delay(RESULT_AUTO_RETURN_MS)
            onReturnToIdle()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(R.string.result_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(16.dp))
        Text(message?.asString() ?: stringResource(finalResult?.messageRes ?: R.string.request_processing))
        Spacer(modifier = Modifier.height(16.dp))

        if (canRetryStatus) {
            Button(onClick = onCheckStatus, enabled = !isProcessing) {
                Text(stringResource(R.string.result_check_status))
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(onClick = onReturnToIdle, enabled = !isProcessing) {
            Text(stringResource(R.string.result_back_to_start))
        }
    }
}
