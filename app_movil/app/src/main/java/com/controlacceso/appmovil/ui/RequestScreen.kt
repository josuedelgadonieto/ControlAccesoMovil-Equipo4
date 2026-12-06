package com.controlacceso.appmovil.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.controlacceso.appmovil.R
import com.controlacceso.appmovil.domain.AccessDoor
import com.controlacceso.appmovil.domain.PresenceState

/**
 * Access request (C2, C3): the user picks the exterior or interior door and the
 * "Request access" button is enabled only when the PIR of that door reports active presence
 * ([canRequestAccess] comes from AccessUiState).
 */
@Composable
fun RequestScreen(
    selectedDoor: AccessDoor,
    presence: PresenceState?,
    message: UiText?,
    canRequestAccess: Boolean,
    isProcessing: Boolean,
    onSelectDoor: (AccessDoor) -> Unit,
    onRequestAccess: () -> Unit,
    onReturnToIdle: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = stringResource(R.string.request_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(16.dp))

        Text(stringResource(R.string.request_select_door), style = MaterialTheme.typography.titleSmall)
        Column(modifier = Modifier.selectableGroup()) {
            AccessDoor.entries.forEach { door ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = door == selectedDoor,
                            enabled = !isProcessing,
                            role = Role.RadioButton,
                            onClick = { onSelectDoor(door) }
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = door == selectedDoor, onClick = null, enabled = !isProcessing)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(door.labelRes))
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = message?.asString() ?: stringResource(
                if (presence is PresenceState.Active) R.string.request_presence_detected else R.string.request_waiting_presence
            )
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onRequestAccess,
            enabled = canRequestAccess,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.request_button))
        }
        TextButton(onClick = onReturnToIdle, enabled = !isProcessing) {
            Text(stringResource(R.string.result_back_to_start))
        }
    }
}
