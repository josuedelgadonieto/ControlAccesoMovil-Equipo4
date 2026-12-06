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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val SESSION = MobileSession(token = "token-prueba", expiresAtIso = "2026-12-07T12:00:00Z")
private val FIXED_ID: UUID = UUID.fromString("7f1c2a4e-0b7d-4c5e-9f00-000000000001")

/** In-memory repository: each system response can be set without network or Raspberry Pi. */
private class FakeRepository : AccessRepository {
    var clock: () -> Long = { 0L }
    var sessionResponse: OperationResult<MobileSession> = OperationResult.Success(SESSION)
    var challengeResponse: OperationResult<String> = OperationResult.Success("reto-123")
    var presence: (AccessDoor) -> OperationResult<PresenceState> =
        { OperationResult.Success(PresenceState.Active(it)) }
    var sendResponse: (UUID, AccessDoor) -> OperationResult<AccessRequest> =
        { id, door -> OperationResult.Success(AccessRequest(id, door)) }
    val statusResponses = ArrayDeque<OperationResult<AccessRequest>>()

    var sessionCalls = 0
    var receivedSignature: String? = null
    val presenceDoors = mutableListOf<AccessDoor>()
    val sent = mutableListOf<Pair<UUID, AccessDoor>>()
    val queried = mutableListOf<Pair<UUID, AccessDoor>>()
    val statusQueryTimes = mutableListOf<Long>()
    var closedSessions = 0

    override suspend fun logIn(identifier: String, password: String, biometricPublicKey: String?) =
        sessionResponse.also { sessionCalls++ }

    override suspend fun requestBiometricChallenge(credentialId: String) = challengeResponse

    override suspend fun logInBiometrically(challenge: String, signature: String): OperationResult<MobileSession> {
        receivedSignature = signature
        return sessionResponse
    }

    override suspend fun logOut(session: MobileSession): OperationResult<Unit> {
        closedSessions++
        return OperationResult.Success(Unit)
    }

    override suspend fun getPresence(session: MobileSession, door: AccessDoor) =
        presence(door).also { presenceDoors += door }

    override suspend fun sendRequest(session: MobileSession, requestId: UUID, door: AccessDoor) =
        sendResponse(requestId, door).also { sent += requestId to door }

    override suspend fun getRequestStatus(session: MobileSession, requestId: UUID, door: AccessDoor):
        OperationResult<AccessRequest> {
        queried += requestId to door
        statusQueryTimes += clock()
        return statusResponses.removeFirstOrNull()
            ?: OperationResult.Success(AccessRequest(requestId, door, RequestStatus.PENDING))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AccessViewModelTest {

    private lateinit var repository: FakeRepository
    private lateinit var vm: AccessViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        repository = FakeRepository()
        vm = AccessViewModel(repository, generateRequestId = { FIXED_ID })
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * Presence polling is an endless loop in viewModelScope. It is cancelled at the end of
     * each test (returnToIdle) so runTest does not wait for pending jobs.
     */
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

    private fun TestScope.enterWithPresence(door: AccessDoor = AccessDoor.EXTERIOR) {
        repository.clock = { testScheduler.currentTime }
        vm.selectDoor(door)
        vm.logIn("1112", "112233")
        runCurrent()
    }

    private fun complete(result: AccessResult, door: AccessDoor = AccessDoor.EXTERIOR) =
        OperationResult.Success(AccessRequest(FIXED_ID, door, RequestStatus.COMPLETED, result))

    // ---------- Identification ----------

    @Test
    fun `successful log in moves to request and polls the PIR of the selected door`() = vmTest {
        enterWithPresence(AccessDoor.INTERIOR)

        val status = vm.uiState.value
        assertEquals(AccessScreen.REQUEST, status.screen)
        assertEquals(SESSION, status.session)
        assertEquals(listOf(AccessDoor.INTERIOR), repository.presenceDoors)
        assertTrue(status.canRequestAccess)
    }

    @Test
    fun `empty input does not call the server`() = vmTest {
        vm.logIn("  ", "")
        runCurrent()

        assertEquals(0, repository.sessionCalls)
        assertEquals(AccessScreen.IDENTIFICATION, vm.uiState.value.screen)
        assertEquals(UiText.of(R.string.login_missing_fields), vm.uiState.value.message)
    }

    @Test
    fun `wrong password stays on identification`() = vmTest {
        repository.sessionResponse = OperationResult.ControlledRejection(401, "credenciales")
        vm.logIn("1112", "000000")
        runCurrent()

        val status = vm.uiState.value
        assertEquals(AccessScreen.IDENTIFICATION, status.screen)
        assertNull(status.session)
        assertFalse(status.isProcessing)
        assertEquals(UiText.of(R.string.login_invalid_credentials), status.message)
    }

    @Test
    fun `network failure on log in is not confused with a wrong password`() = vmTest {
        repository.sessionResponse = OperationResult.TechnicalFailure("timeout", retryable = true)
        vm.logIn("1112", "112233")
        runCurrent()

        assertEquals(UiText.of(R.string.login_connection_failed), vm.uiState.value.message)
    }

    @Test
    fun `biometrics signs the challenge and logs in`() = vmTest {
        vm.logInBiometrically("cred-1") { challenge -> "firma-de-$challenge" }
        runCurrent()

        assertEquals("firma-de-reto-123", repository.receivedSignature)
        assertEquals(AccessScreen.REQUEST, vm.uiState.value.screen)
    }

    @Test
    fun `cancelled biometrics does not log in`() = vmTest {
        vm.logInBiometrically("cred-1") { null }
        runCurrent()

        assertNull(repository.receivedSignature)
        assertEquals(AccessScreen.IDENTIFICATION, vm.uiState.value.screen)
        assertEquals(UiText.of(R.string.login_biometric_cancelled), vm.uiState.value.message)
    }

    // ---------- Presence and door ----------

    @Test
    fun `without PIR presence access cannot be requested`() = vmTest {
        repository.presence = { OperationResult.Success(PresenceState.Inactive(it)) }
        enterWithPresence()

        assertFalse(vm.uiState.value.canRequestAccess)
        vm.requestAccess()
        runCurrent()
        assertTrue(repository.sent.isEmpty())
        assertEquals(AccessScreen.REQUEST, vm.uiState.value.screen)
    }

    @Test
    fun `changing door polls the PIR of the new door`() = vmTest {
        enterWithPresence(AccessDoor.EXTERIOR)

        vm.selectDoor(AccessDoor.INTERIOR)
        assertNull("La presencia de la puerta anterior no debe habilitar la nueva", vm.uiState.value.presence)
        assertFalse(vm.uiState.value.canRequestAccess)

        runCurrent()
        assertEquals(AccessDoor.INTERIOR, repository.presenceDoors.last())
        assertEquals(AccessDoor.INTERIOR, vm.uiState.value.presence?.door)
        assertTrue(vm.uiState.value.canRequestAccess)
    }

    @Test
    fun `presence polling repeats every second`() = vmTest {
        enterWithPresence()
        advance(3_000)

        assertEquals(4, repository.presenceDoors.size)
    }

    @Test
    fun `expired session during polling returns to identification`() = vmTest {
        repository.presence = { OperationResult.InvalidSession("401") }
        enterWithPresence()

        val status = vm.uiState.value
        assertEquals(AccessScreen.IDENTIFICATION, status.screen)
        assertNull(status.session)
        assertEquals(UiText.of(R.string.session_expired), status.message)
    }

    @Test
    fun `unavailable PIR shows unknown presence`() = vmTest {
        repository.presence = { OperationResult.TechnicalFailure("503") }
        enterWithPresence()

        assertTrue(vm.uiState.value.presence is PresenceState.Unknown)
        assertFalse(vm.uiState.value.canRequestAccess)
    }

    // ---------- Request and result ----------

    @Test
    fun `authorized flow uses the same UUID and door when sending and polling`() = vmTest {
        repository.statusResponses.addLast(
            OperationResult.Success(AccessRequest(FIXED_ID, AccessDoor.INTERIOR, RequestStatus.BUSY))
        )
        repository.statusResponses.addLast(complete(AccessResult.AUTHORIZED, AccessDoor.INTERIOR))
        enterWithPresence(AccessDoor.INTERIOR)

        vm.requestAccess()
        runCurrent()
        assertEquals(AccessScreen.RESULT, vm.uiState.value.screen)
        assertEquals(UiText.of(R.string.request_controller_busy), vm.uiState.value.message)

        advance(1_000)
        val status = vm.uiState.value
        assertEquals(AccessResult.AUTHORIZED, status.finalResult)
        assertFalse(status.isProcessing)
        assertEquals(listOf(FIXED_ID to AccessDoor.INTERIOR), repository.sent)
        assertTrue(repository.queried.all { it == FIXED_ID to AccessDoor.INTERIOR })
    }

    @Test
    fun `requesting access stops presence polling`() = vmTest {
        repository.statusResponses.addLast(complete(AccessResult.AUTHORIZED))
        enterWithPresence()
        vm.requestAccess()
        runCurrent()
        val pirQueries = repository.presenceDoors.size

        advance(5_000)
        assertEquals(pirQueries, repository.presenceDoors.size)
    }

    @Test
    fun `no permission decision from the system is shown as is`() = vmTest {
        repository.statusResponses.addLast(complete(AccessResult.NO_PERMISSION))
        enterWithPresence()
        vm.requestAccess()
        runCurrent()

        assertEquals(AccessResult.NO_PERMISSION, vm.uiState.value.finalResult)
    }

    @Test
    fun `node interlock is shown as a physical result, not as missing permission`() = vmTest {
        repository.statusResponses.addLast(
            complete(AccessResult.INTERLOCK_BLOCKED, AccessDoor.INTERIOR)
        )
        enterWithPresence(AccessDoor.INTERIOR)
        vm.requestAccess()
        runCurrent()

        val status = vm.uiState.value
        assertEquals(AccessResult.INTERLOCK_BLOCKED, status.finalResult)
        assertTrue(status.finalResult!!.isPhysicalResult)
        assertFalse(status.isProcessing)
        assertFalse(status.canRetryStatus)

        // After the block, the app returns to a stable state and the user can try again.
        vm.returnToIdle()
        runCurrent()
        assertEquals(AccessUiState(), vm.uiState.value)
        assertEquals(1, repository.closedSessions)
    }

    @Test
    fun `complete without a decision is a technical failure, not a rejection`() = vmTest {
        repository.statusResponses.addLast(
            OperationResult.Success(AccessRequest(FIXED_ID, AccessDoor.EXTERIOR, RequestStatus.COMPLETED, null))
        )
        enterWithPresence()
        vm.requestAccess()
        runCurrent()

        assertEquals(AccessResult.SYSTEM_ERROR, vm.uiState.value.finalResult)
    }

    @Test
    fun `technical failure when sending is system error and retries with the same UUID`() = vmTest {
        repository.sendResponse = { _, _ -> OperationResult.TechnicalFailure("503") }
        enterWithPresence()
        vm.requestAccess()
        runCurrent()

        var status = vm.uiState.value
        assertEquals(AccessResult.SYSTEM_ERROR, status.finalResult)
        assertEquals(UiText.of(R.string.request_controller_unavailable), status.message)
        assertTrue(status.canRetryStatus)

        repository.statusResponses.addLast(complete(AccessResult.AUTHORIZED))
        vm.retryRequestStatus()
        runCurrent()

        status = vm.uiState.value
        assertEquals(AccessResult.AUTHORIZED, status.finalResult)
        assertEquals(1, repository.sent.size)
        assertEquals(FIXED_ID, repository.queried.single().first)
    }

    @Test
    fun `honors Retry-After while checking status`() = vmTest {
        repository.statusResponses.addLast(OperationResult.RateLimited(retryAfterSeconds = 3))
        repository.statusResponses.addLast(complete(AccessResult.AUTHORIZED))
        enterWithPresence()
        vm.requestAccess()
        runCurrent()

        advance(2_000)
        assertEquals(1, repository.queried.size)
        advance(1_000)
        assertEquals(2, repository.queried.size)
        assertEquals(3_000L, repository.statusQueryTimes[1] - repository.statusQueryTimes[0])
        assertEquals(AccessResult.AUTHORIZED, vm.uiState.value.finalResult)
    }

    @Test
    fun `retryable network failure keeps polling without showing an error`() = vmTest {
        repository.statusResponses.addLast(OperationResult.TechnicalFailure("IOException", retryable = true))
        repository.statusResponses.addLast(complete(AccessResult.NOT_RECOGNIZED))
        enterWithPresence()
        vm.requestAccess()
        runCurrent()
        assertNull(vm.uiState.value.finalResult)

        advance(1_000)
        assertEquals(AccessResult.NOT_RECOGNIZED, vm.uiState.value.finalResult)
    }

    @Test
    fun `timeout allows retrying the same request`() = vmTest {
        enterWithPresence()
        vm.requestAccess()
        runCurrent()

        advance(20_000)
        val status = vm.uiState.value
        assertEquals(AccessResult.SYSTEM_ERROR, status.finalResult)
        assertTrue(status.canRetryStatus)
        assertFalse(status.isProcessing)

        repository.statusResponses.addLast(complete(AccessResult.AUTHORIZED))
        vm.retryRequestStatus()
        runCurrent()
        assertEquals(AccessResult.AUTHORIZED, vm.uiState.value.finalResult)
        assertEquals(1, repository.sent.size)
        assertTrue(repository.queried.all { it.first == FIXED_ID })
    }

    @Test
    fun `expired request is reported without a decision`() = vmTest {
        repository.statusResponses.addLast(
            OperationResult.Success(AccessRequest(FIXED_ID, AccessDoor.EXTERIOR, RequestStatus.EXPIRED))
        )
        enterWithPresence()
        vm.requestAccess()
        runCurrent()

        val status = vm.uiState.value
        assertTrue(status.isRequestExpired)
        assertNull(status.finalResult)
        assertFalse(status.isProcessing)
    }

    // ---------- Retorno a estado estable ----------

    @Test
    fun `returning to idle clears state and logs out on the server`() = vmTest {
        repository.statusResponses.addLast(complete(AccessResult.AUTHORIZED))
        enterWithPresence(AccessDoor.INTERIOR)
        vm.requestAccess()
        runCurrent()

        vm.returnToIdle()
        runCurrent()
        assertEquals(AccessUiState(), vm.uiState.value)
        assertEquals(1, repository.closedSessions)

        val pirQueries = repository.presenceDoors.size
        advance(5_000)
        assertEquals("Tras volver a espera no debe quedar ningún sondeo activo", pirQueries, repository.presenceDoors.size)
    }
}
