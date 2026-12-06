package com.controlacceso.appmovil.ui

import com.controlacceso.appmovil.domain.PresenceState
import com.controlacceso.appmovil.domain.RequestStatus
import com.controlacceso.appmovil.domain.AccessDoor
import com.controlacceso.appmovil.domain.MobileSession
import com.controlacceso.appmovil.domain.AccessRequest
import java.util.UUID
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure UI state rules: no coroutines or repository needed. */
class AccessUiStateTest {

    private val session = MobileSession(token = "token-prueba", expiresAtIso = "2026-12-07T12:00:00Z")

    private fun onRequestScreen(
        door: AccessDoor,
        presence: PresenceState?,
        isProcessing: Boolean = false
    ) = AccessUiState(
        screen = AccessScreen.REQUEST,
        session = session,
        selectedDoor = door,
        presence = presence,
        isProcessing = isProcessing
    )

    @Test
    fun `active presence on the selected door enables the request`() {
        assertTrue(onRequestScreen(AccessDoor.EXTERIOR, PresenceState.Active(AccessDoor.EXTERIOR)).canRequestAccess)
        assertTrue(onRequestScreen(AccessDoor.INTERIOR, PresenceState.Active(AccessDoor.INTERIOR)).canRequestAccess)
    }

    @Test
    fun `active presence on the other door does not enable the selected door`() {
        val status = onRequestScreen(AccessDoor.INTERIOR, PresenceState.Active(AccessDoor.EXTERIOR))
        assertFalse(status.canRequestAccess)
    }

    @Test
    fun `inactive, unknown or unchecked presence blocks the request`() {
        val door = AccessDoor.EXTERIOR
        assertFalse(onRequestScreen(door, PresenceState.Inactive(door)).canRequestAccess)
        assertFalse(onRequestScreen(door, PresenceState.Unknown(door, "Sin conexión")).canRequestAccess)
        assertFalse(onRequestScreen(door, presence = null).canRequestAccess)
    }

    @Test
    fun `cannot request while processing or outside the request screen`() {
        val active = PresenceState.Active(AccessDoor.EXTERIOR)
        assertFalse(onRequestScreen(AccessDoor.EXTERIOR, active, isProcessing = true).canRequestAccess)
        assertFalse(AccessUiState(screen = AccessScreen.IDENTIFICATION, presence = active).canRequestAccess)
        assertFalse(AccessUiState(screen = AccessScreen.RESULT, session = session, presence = active).canRequestAccess)
    }

    @Test
    fun `isRequestExpired is true only with status EXPIRED`() {
        val id = UUID.randomUUID()
        val door = AccessDoor.INTERIOR
        assertTrue(AccessUiState(request = AccessRequest(id, door, RequestStatus.EXPIRED)).isRequestExpired)
        assertFalse(AccessUiState(request = AccessRequest(id, door, RequestStatus.COMPLETED)).isRequestExpired)
        assertFalse(AccessUiState().isRequestExpired)
    }
}
