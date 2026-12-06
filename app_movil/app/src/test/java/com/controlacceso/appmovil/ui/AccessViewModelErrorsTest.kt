package com.controlacceso.appmovil.ui

import com.controlacceso.appmovil.R
import com.controlacceso.appmovil.domain.PresenceState
import com.controlacceso.appmovil.domain.RequestStatus
import com.controlacceso.appmovil.domain.AccessDoor
import com.controlacceso.appmovil.domain.AccessRepository
import com.controlacceso.appmovil.domain.AccessResult
import com.controlacceso.appmovil.domain.OperationResult
import com.controlacceso.appmovil.domain.MobileSession
import com.controlacceso.appmovil.domain.AccessRequest
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val STUB_SESSION = MobileSession(token = "token-stub", expiresAtIso = "2026-12-07T12:00:00Z")
private val ID_STUB: UUID = UUID.fromString("5d0a9c1e-3b2f-4a6d-8e00-000000000005")

private val SESSION_EXPIRED_MESSAGE = UiText.of(R.string.session_expired)
private val CONTROLLER_MESSAGE = UiText.of(R.string.request_controller_unavailable)

/** Test double of [AccessRepository]: each system response is set from the test. */
private class StubAccessRepository : AccessRepository {
    var sessionResponse: OperationResult<MobileSession> = OperationResult.Success(STUB_SESSION)
    var challengeResponse: OperationResult<String> = OperationResult.Success("reto-stub")
    var presence: (AccessDoor) -> OperationResult<PresenceState> =
        { OperationResult.Success(PresenceState.Active(it)) }
    var sendResponse: OperationResult<AccessRequest>? = null
    val statusResponses = ArrayDeque<OperationResult<AccessRequest>>()

    var signedChallenge = false
    val presenceDoors = mutableListOf<AccessDoor>()
    val sent = mutableListOf<UUID>()
    val queried = mutableListOf<UUID>()
    var closedSessions = 0

    override suspend fun logIn(identifier: String, password: String, biometricPublicKey: String?) =
        sessionResponse

    override suspend fun requestBiometricChallenge(credentialId: String) = challengeResponse

    override suspend fun logInBiometrically(challenge: String, signature: String): OperationResult<MobileSession> {
        signedChallenge = true
        return sessionResponse
    }

    override suspend fun logOut(session: MobileSession): OperationResult<Unit> {
        closedSessions++
        return OperationResult.Success(Unit)
    }

    override suspend fun getPresence(session: MobileSession, door: AccessDoor) =
        presence(door).also { presenceDoors += door }

    override suspend fun sendRequest(session: MobileSession, requestId: UUID, door: AccessDoor):
        OperationResult<AccessRequest> {
        sent += requestId
        return sendResponse ?: OperationResult.Success(AccessRequest(requestId, door))
    }

    override suspend fun getRequestStatus(session: MobileSession, requestId: UUID, door: AccessDoor):
        OperationResult<AccessRequest> {
        queried += requestId
        return statusResponses.removeFirstOrNull()
            ?: OperationResult.Success(AccessRequest(requestId, door, RequestStatus.PENDING))
    }
}

/**
 * Complements AccessViewModelTest (#1) with the cases of #5: presence gating on each
 * door, switching doors and controlled handling of IOException, 401, 403, 429 and 503,
 * always returning to a stable state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccessViewModelErrorsTest {

    private lateinit var repository: StubAccessRepository
    private lateinit var vm: AccessViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        repository = StubAccessRepository()
        vm = AccessViewModel(repository, generateRequestId = { ID_STUB })
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Cancels the endless polling at the end so runTest does not keep waiting. */
    private fun vmTest(body: suspend TestScope.() -> Unit) = runTest(timeout = 10.seconds) {
        try {
            body()
        } finally {
            vm.returnToIdle()
            runCurrent()
        }
    }

    private fun TestScope.advance(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun TestScope.enter(door: AccessDoor = AccessDoor.EXTERIOR) {
        vm.selectDoor(door)
        vm.logIn("1112", "112233")
        runCurrent()
    }

    private fun TestScope.enterAndRequest(door: AccessDoor = AccessDoor.EXTERIOR) {
        enter(door)
        vm.requestAccess()
        runCurrent()
    }

    private fun assertBackToIdentification() {
        val status = vm.uiState.value
        assertEquals(AccessScreen.IDENTIFICATION, status.screen)
        assertNull(status.session)
        assertNull(status.request)
        assertFalse(status.isProcessing)
        assertEquals(SESSION_EXPIRED_MESSAGE, status.message)
    }

    // ---------- PIR presence per door (C3) ----------

    @Test
    fun `each door is enabled only by its own PIR`() = vmTest {
        repository.presence = { door ->
            OperationResult.Success(
                if (door == AccessDoor.EXTERIOR) PresenceState.Active(door) else PresenceState.Inactive(door)
            )
        }
        enter(AccessDoor.EXTERIOR)
        assertTrue(vm.uiState.value.canRequestAccess)

        vm.selectDoor(AccessDoor.INTERIOR)
        runCurrent()
        assertEquals(PresenceState.Inactive(AccessDoor.INTERIOR), vm.uiState.value.presence)
        assertFalse(vm.uiState.value.canRequestAccess)

        vm.requestAccess()
        runCurrent()
        assertTrue(repository.sent.isEmpty())

        vm.selectDoor(AccessDoor.EXTERIOR)
        runCurrent()
        assertTrue(vm.uiState.value.canRequestAccess)
    }

    @Test
    fun `selecting a door before log in does not poll the PIR`() = vmTest {
        vm.selectDoor(AccessDoor.INTERIOR)
        runCurrent()

        assertEquals(AccessDoor.INTERIOR, vm.uiState.value.selectedDoor)
        assertTrue(repository.presenceDoors.isEmpty())
    }

    @Test
    fun `selecting the same door does not restart polling`() = vmTest {
        enter(AccessDoor.EXTERIOR)
        val queries = repository.presenceDoors.size

        vm.selectDoor(AccessDoor.EXTERIOR)
        runCurrent()
        assertEquals(queries, repository.presenceDoors.size)
    }

    @Test
    fun `door cannot change while the request is processing`() = vmTest {
        enterAndRequest(AccessDoor.EXTERIOR)
        assertTrue(vm.uiState.value.isProcessing)

        vm.selectDoor(AccessDoor.INTERIOR)
        assertEquals(AccessDoor.EXTERIOR, vm.uiState.value.selectedDoor)
    }

    @Test
    fun `controlled rejection from the PIR leaves presence unknown`() = vmTest {
        repository.presence = { OperationResult.ControlledRejection(403, "Puerta no disponible") }
        enter()

        val status = vm.uiState.value
        assertTrue(status.presence is PresenceState.Unknown)
        assertEquals(UiText.Plain("Puerta no disponible"), status.message)
        assertFalse(status.canRequestAccess)
    }

    @Test
    fun `429 on the PIR honors Retry-After before polling again`() = vmTest {
        var calls = 0
        repository.presence = { door ->
            if (calls++ == 0) {
                OperationResult.RateLimited(retryAfterSeconds = 5)
            } else {
                OperationResult.Success(PresenceState.Active(door))
            }
        }
        enter()
        assertEquals(UiText.of(R.string.presence_waiting_retry), vm.uiState.value.message)
        assertFalse(vm.uiState.value.canRequestAccess)

        advance(4_000)
        assertEquals(1, repository.presenceDoors.size)
        advance(1_000)
        assertEquals(2, repository.presenceDoors.size)
        assertTrue(vm.uiState.value.canRequestAccess)
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun `expired session on the PIR leaves no active polling`() = vmTest {
        repository.presence = { OperationResult.InvalidSession("401") }
        enter(AccessDoor.INTERIOR)
        assertBackToIdentification()
        assertEquals("La puerta elegida se conserva", AccessDoor.INTERIOR, vm.uiState.value.selectedDoor)

        advance(5_000)
        assertEquals(1, repository.presenceDoors.size)
    }

    // ---------- Log in ----------

    @Test
    fun `rate limit on log in reports the wait`() = vmTest {
        repository.sessionResponse = OperationResult.RateLimited(retryAfterSeconds = 30)
        vm.logIn("1112", "112233")
        runCurrent()

        assertEquals(AccessScreen.IDENTIFICATION, vm.uiState.value.screen)
        assertEquals(UiText.of(R.string.login_too_many_attempts_seconds, 30L), vm.uiState.value.message)
        assertFalse(vm.uiState.value.isProcessing)
    }

    @Test
    fun `network failure requesting the biometric challenge neither signs nor logs in`() = vmTest {
        repository.challengeResponse = OperationResult.TechnicalFailure("IOException")
        var signatureRequested = false
        vm.logInBiometrically("cred-1") { signatureRequested = true; "firma" }
        runCurrent()

        assertFalse(signatureRequested)
        assertFalse(repository.signedChallenge)
        assertEquals(AccessScreen.IDENTIFICATION, vm.uiState.value.screen)
        assertEquals(UiText.of(R.string.login_connection_failed), vm.uiState.value.message)
    }

    // ---------- Sending the request (C4, C5) ----------

    @Test
    fun `401 when sending the request returns to identification`() = vmTest {
        repository.sendResponse = OperationResult.InvalidSession("401")
        enterAndRequest()

        assertBackToIdentification()
        assertTrue(repository.queried.isEmpty())
    }

    @Test
    fun `403 when sending is a controlled failure without retry`() = vmTest {
        repository.sendResponse = OperationResult.ControlledRejection(403, "sin presencia")
        enterAndRequest()

        val status = vm.uiState.value
        assertEquals(AccessResult.SYSTEM_ERROR, status.finalResult)
        assertEquals(UiText.of(R.string.request_not_accepted, "sin presencia"), status.message)
        assertFalse(status.canRetryStatus)
        assertFalse(status.isProcessing)
    }

    @Test
    fun `429 when sending is a technical failure without retry`() = vmTest {
        repository.sendResponse = OperationResult.RateLimited(retryAfterSeconds = 7)
        enterAndRequest()

        val status = vm.uiState.value
        assertEquals(AccessResult.SYSTEM_ERROR, status.finalResult)
        assertEquals(UiText.of(R.string.request_too_many_seconds, 7L), status.message)
        assertFalse(status.canRetryStatus)
    }

    // ---------- Following the request (C4, C5) ----------

    @Test
    fun `IOException while checking status is system error and never no permission`() = vmTest {
        repository.statusResponses.addLast(OperationResult.TechnicalFailure("IOException", retryable = false))
        enterAndRequest()

        val status = vm.uiState.value
        assertEquals(AccessResult.SYSTEM_ERROR, status.finalResult)
        assertNotEquals(AccessResult.NO_PERMISSION, status.finalResult)
        assertEquals(CONTROLLER_MESSAGE, status.message)
        assertTrue(status.canRetryStatus)
        assertFalse(status.isProcessing)
    }

    @Test
    fun `503 while checking status stops polling until the user asks`() = vmTest {
        repository.statusResponses.addLast(OperationResult.TechnicalFailure("503"))
        enterAndRequest()
        assertEquals(1, repository.queried.size)

        advance(5_000)
        assertEquals(1, repository.queried.size)
        assertTrue(vm.uiState.value.canRetryStatus)
    }

    @Test
    fun `401 while checking status returns to identification and stops polling`() = vmTest {
        repository.statusResponses.addLast(OperationResult.InvalidSession("401"))
        enterAndRequest()
        assertBackToIdentification()

        val pirQueries = repository.presenceDoors.size
        advance(5_000)
        assertEquals(1, repository.queried.size)
        assertEquals(pirQueries, repository.presenceDoors.size)
    }

    @Test
    fun `403 while checking status is a controlled failure without retry`() = vmTest {
        repository.statusResponses.addLast(OperationResult.ControlledRejection(403, "otra sesión"))
        enterAndRequest()

        val status = vm.uiState.value
        assertEquals(AccessResult.SYSTEM_ERROR, status.finalResult)
        assertEquals(UiText.of(R.string.request_status_forbidden), status.message)
        assertFalse(status.canRetryStatus)
    }

    @Test
    fun `a final decision does not allow retrying`() = vmTest {
        repository.statusResponses.addLast(
            OperationResult.Success(
                AccessRequest(ID_STUB, AccessDoor.EXTERIOR, RequestStatus.COMPLETED, AccessResult.AUTHORIZED)
            )
        )
        enterAndRequest()
        assertEquals(AccessResult.AUTHORIZED, vm.uiState.value.finalResult)

        vm.retryRequestStatus()
        runCurrent()
        assertEquals(1, repository.queried.size)
    }

    @Test
    fun `expired request says it can be tried again`() = vmTest {
        repository.statusResponses.addLast(
            OperationResult.Success(AccessRequest(ID_STUB, AccessDoor.INTERIOR, RequestStatus.EXPIRED))
        )
        enterAndRequest(AccessDoor.INTERIOR)

        val status = vm.uiState.value
        assertTrue(status.isRequestExpired)
        assertNull(status.finalResult)
        assertEquals(UiText.of(R.string.request_expired_retry), status.message)
        assertFalse(status.canRetryStatus)
    }

    // ---------- Retorno a estado estable (C5) ----------

    @Test
    fun `after a technical failure returning to idle clears state and logs out`() = vmTest {
        repository.sendResponse = OperationResult.TechnicalFailure("503")
        enterAndRequest()
        assertEquals(AccessResult.SYSTEM_ERROR, vm.uiState.value.finalResult)

        vm.returnToIdle()
        runCurrent()
        assertEquals(AccessUiState(), vm.uiState.value)
        assertEquals(1, repository.closedSessions)

        val pirQueries = repository.presenceDoors.size
        advance(5_000)
        assertEquals(pirQueries, repository.presenceDoors.size)
        assertTrue(repository.queried.isEmpty())
    }

    @Test
    fun `returning to idle while following cancels pending queries`() = vmTest {
        enterAndRequest()
        assertTrue(vm.uiState.value.isProcessing)
        val queries = repository.queried.size

        vm.returnToIdle()
        runCurrent()
        advance(5_000)
        assertEquals(queries, repository.queried.size)
        assertEquals(AccessScreen.IDENTIFICATION, vm.uiState.value.screen)
        assertEquals(1, repository.closedSessions)
    }

    @Test
    fun `expired session is not revoked on the server because it is no longer valid`() = vmTest {
        repository.sendResponse = OperationResult.InvalidSession("401")
        enterAndRequest()

        assertBackToIdentification()
        assertEquals(0, repository.closedSessions)
    }
}
