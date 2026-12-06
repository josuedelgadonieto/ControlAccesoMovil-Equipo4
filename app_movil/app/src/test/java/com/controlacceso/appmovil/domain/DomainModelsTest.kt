package com.controlacceso.appmovil.domain

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainModelsTest {

    @Test
    fun accessDoorResolvesValidAndInvalidCodes() {
        assertEquals(AccessDoor.EXTERIOR, AccessDoor.fromCode("exterior"))
        assertEquals(AccessDoor.INTERIOR, AccessDoor.fromCode("INTERIOR"))
        assertNull(AccessDoor.fromCode("bodega"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun identifiedUserRejectsBlankIdentifier() {
        IdentifiedUser("   ")
    }

    @Test
    fun mobileSessionBuildsBearerHeader() {
        val session = MobileSession(
            token = "tok_abc123",
            expiresAtIso = "2026-11-30T03:00:00Z",
            user = IdentifiedUser("1111")
        )
        assertEquals("Bearer tok_abc123", session.authorizationHeader())
    }

    @Test
    fun presenceStateEnablesRequestOnlyWhenActive() {
        assertTrue(PresenceState.Active(AccessDoor.EXTERIOR).allowsAccessRequest())
        assertFalse(PresenceState.Inactive(AccessDoor.EXTERIOR).allowsAccessRequest())
        assertFalse(
            PresenceState.Unknown(AccessDoor.INTERIOR, "Sin conexión").allowsAccessRequest()
        )
    }

    @Test
    fun presenceQueryCanReportExpiredSessionAndRateLimit() {
        val expired: OperationResult<PresenceState> =
            OperationResult.InvalidSession("Token vencido")
        val limit: OperationResult<PresenceState> =
            OperationResult.RateLimited(retryAfterSeconds = 3)

        assertTrue(expired is OperationResult.InvalidSession)
        assertEquals(3L, (limit as OperationResult.RateLimited).retryAfterSeconds)
    }

    @Test
    fun requestStatusMapsServerCodesIncludingPresent() {
        assertEquals(RequestStatus.PRESENT, RequestStatus.fromCode("present"))
        assertEquals(RequestStatus.PENDING, RequestStatus.fromCode("pending"))
        assertEquals(RequestStatus.BUSY, RequestStatus.fromCode("busy"))
        assertEquals(RequestStatus.COMPLETED, RequestStatus.fromCode("complete"))
        assertEquals(RequestStatus.EXPIRED, RequestStatus.fromCode("expired"))
    }

    @Test
    fun unknownRequestStatusIsNotTurnedIntoPending() {
        assertNull(RequestStatus.fromCode("error_interno"))
        assertNull(RequestStatus.fromCode(null))
    }

    @Test
    fun accessRequestUpdatesStatusAndDetectsCompletion() {
        val initial = AccessRequest(id = UUID.randomUUID(), door = AccessDoor.INTERIOR)
        assertFalse(initial.isFinished())
        assertNull(initial.result)

        val completed = initial.withUpdate(
            newStatus = RequestStatus.COMPLETED,
            newResult = AccessResult.AUTHORIZED
        )
        assertTrue(completed.isFinished())
        assertEquals(AccessResult.AUTHORIZED, completed.result)
        assertEquals(AccessDoor.INTERIOR, completed.door)
    }

    @Test
    fun accessResultMapsOfficialSystemVocabulary() {
        assertEquals(AccessResult.AUTHORIZED, AccessResult.fromCode("autorizado"))
        assertEquals(AccessResult.NO_PERMISSION, AccessResult.fromCode("sin_permiso"))
        assertEquals(AccessResult.NOT_RECOGNIZED, AccessResult.fromCode("no_reconocido"))
        assertEquals(AccessResult.SYSTEM_ERROR, AccessResult.fromCode("error_sistema"))
        assertNull(AccessResult.fromCode("desconocido"))
    }

    @Test
    fun accessResultAcceptsTeam3CentralServerVocabulary() {
        assertEquals(AccessResult.AUTHORIZED, AccessResult.fromCode("authorized"))
        assertEquals(AccessResult.AUTHORIZED, AccessResult.fromCode("door opened"))
        assertEquals(AccessResult.NO_PERMISSION, AccessResult.fromCode("no permission"))
        assertEquals(AccessResult.NOT_RECOGNIZED, AccessResult.fromCode(" Not Recognized "))
        assertEquals(AccessResult.SYSTEM_ERROR, AccessResult.fromCode("system error"))
        assertNull(AccessResult.fromCode(null))
        assertNull(AccessResult.fromCode(""))
    }

    @Test
    fun nodePhysicalResultsAreDistinctFromServerDecision() {
        assertEquals(AccessResult.INTERLOCK_BLOCKED, AccessResult.fromCode("interlock blocked"))
        assertEquals(AccessResult.NO_PRESENCE, AccessResult.fromCode("no presence"))
        assertEquals(AccessResult.OPENING_FAILED, AccessResult.fromCode("opening failed"))
        assertEquals(AccessResult.INTERLOCK_BLOCKED, AccessResult.fromCode("bloqueado_interbloqueo"))

        val physical = AccessResult.entries.filter { it.isPhysicalResult }.toSet()
        assertEquals(
            setOf(AccessResult.INTERLOCK_BLOCKED, AccessResult.NO_PRESENCE, AccessResult.OPENING_FAILED),
            physical
        )
    }

    @Test
    fun eachResultHasUniqueCodesAndUserMessage() {
        val codes = AccessResult.entries.flatMap { listOf(it.apiCode) + it.alternativeCodes }
            .map { it.lowercase() }
        assertEquals(codes.size, codes.toSet().size)
        val messages = AccessResult.entries.map { it.messageRes }
        assertTrue(messages.all { it != 0 })
        assertEquals("each result has its own text", messages.size, messages.toSet().size)
    }
}
