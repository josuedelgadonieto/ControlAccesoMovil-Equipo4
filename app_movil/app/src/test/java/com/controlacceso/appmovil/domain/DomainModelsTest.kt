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
        assertEquals(AccessDoor.EXTERIOR, AccessDoor.fromCode("EXTERIOR"))
        assertEquals(AccessDoor.INTERIOR, AccessDoor.fromCode(" interior "))
        assertEquals("EXTERIOR", AccessDoor.EXTERIOR.apiCode)
        assertNull(AccessDoor.fromCode("bodega"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun identifiedUserRejectsBlankIdentifier() {
        IdentifiedUser("   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun mobileSessionRejectsBlankToken() {
        MobileSession(token = " ", user = IdentifiedUser("1111"))
    }

    @Test
    fun presenceStateEnablesRequestOnlyWhenActive() {
        assertTrue(PresenceState.Active(AccessDoor.EXTERIOR).allowsAccessRequest())
        assertFalse(PresenceState.Inactive(AccessDoor.EXTERIOR).allowsAccessRequest())
        assertFalse(
            PresenceState.Unknown(AccessDoor.INTERIOR, "No connection").allowsAccessRequest()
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
    fun accessRequestUpdatesStatusAndDetectsCompletion() {
        val initial = AccessRequest(id = UUID.randomUUID(), door = AccessDoor.INTERIOR)
        assertFalse(initial.isFinished())
        assertNull(initial.result)

        val completed = initial.withUpdate(
            newStatus = RequestStatus.COMPLETED,
            newResult = AccessResult.DOOR_OPENED
        )
        assertTrue(completed.isFinished())
        assertEquals(AccessResult.DOOR_OPENED, completed.result)
        assertEquals(AccessDoor.INTERIOR, completed.door)
    }

    @Test
    fun accessResultMapsTeam3Vocabulary() {
        assertEquals(AccessResult.DOOR_OPENED, AccessResult.fromCode("door opened"))
        assertEquals(AccessResult.NO_PERMISSION, AccessResult.fromCode("no permission"))
        assertEquals(AccessResult.NOT_RECOGNIZED, AccessResult.fromCode(" Not Recognized "))
        assertEquals(AccessResult.SYSTEM_ERROR, AccessResult.fromCode("system error"))
        assertNull(AccessResult.fromCode(null))
        assertNull(AccessResult.fromCode(""))
        assertNull(AccessResult.fromCode("autorizado"))
    }

    @Test
    fun authorizedIsNotAFinalResult() {
        // "authorized" only means the server ordered the node to open; the node reports later.
        assertNull(AccessResult.fromCode(AccessResult.AUTHORIZED_CODE))
    }

    @Test
    fun nodePhysicalResultsAreDistinctFromServerDecision() {
        assertEquals(AccessResult.INTERLOCK_BLOCKED, AccessResult.fromCode("interlock blocked"))
        assertEquals(AccessResult.ALARM_ACTIVE, AccessResult.fromCode("alarm active"))
        assertEquals(AccessResult.NO_PRESENCE, AccessResult.fromCode("no presence"))
        assertEquals(AccessResult.OPENING_FAILED, AccessResult.fromCode("opening failed"))

        val physical = AccessResult.entries.filter { it.isPhysicalResult }.toSet()
        assertEquals(
            setOf(
                AccessResult.DOOR_OPENED,
                AccessResult.INTERLOCK_BLOCKED,
                AccessResult.ALARM_ACTIVE,
                AccessResult.NO_PRESENCE,
                AccessResult.OPENING_FAILED
            ),
            physical
        )
    }

    @Test
    fun eachResultHasUniqueCodeAndUserMessage() {
        val codes = AccessResult.entries.map { it.apiCode.lowercase() }
        assertEquals(codes.size, codes.toSet().size)
        val messages = AccessResult.entries.map { it.messageRes }
        assertTrue(messages.all { it != 0 })
        assertEquals("each result has its own text", messages.size, messages.toSet().size)
    }
}
