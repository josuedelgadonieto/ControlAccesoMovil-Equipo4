package com.controlacceso.appmovil.data

import com.controlacceso.appmovil.domain.PresenceState
import com.controlacceso.appmovil.domain.RequestStatus
import com.controlacceso.appmovil.domain.AccessDoor
import com.controlacceso.appmovil.domain.AccessResult
import com.controlacceso.appmovil.domain.OperationResult
import com.controlacceso.appmovil.domain.MobileSession
import java.io.IOException
import java.util.UUID
import javax.net.ssl.SSLException
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

private val TEST_SESSION = MobileSession(token = "tok-123", expiresAtIso = "2026-12-07T12:00:00Z")
private val REQUEST_ID: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555")
private val JSON_MEDIA = "application/json".toMediaType()

private fun <T> errorJson(code: Int, json: String, retryAfter: String? = null): Response<T> {
    val builder = okhttp3.Response.Builder()
        .code(code)
        .message("Error $code")
        .protocol(Protocol.HTTP_1_1)
        .request(Request.Builder().url("https://raspberrypi.local:8000/").build())
    if (retryAfter != null) {
        builder.header("Retry-After", retryAfter)
    }
    return Response.error(json.toResponseBody(JSON_MEDIA), builder.build())
}

private class FakeApiService(val name: String = "central") : ApiService {
    var onLogin: suspend (LoginRequest) -> Response<SessionResponse> = {
        Response.success(SessionResponse(token = "tok-ok", expiresAt = "2026-12-07T12:00:00Z"))
    }
    var onChallenge: suspend (BiometricChallengeRequest) -> Response<BiometricChallenge> = {
        Response.success(BiometricChallenge(challenge = "reto-abc"))
    }
    var onLoginBiometric: suspend (BiometricSessionRequest) -> Response<SessionResponse> = {
        Response.success(SessionResponse(token = "tok-bio", expiresAt = "2026-12-07T12:00:00Z"))
    }
    var onLogout: suspend (String) -> Response<Unit> = {
        Response.success(204, Unit)
    }
    var onPresence: suspend (String, String?) -> Response<PresenceResponse> = { _, _ ->
        Response.success(PresenceResponse(present = true))
    }
    var onCreateRequest: suspend (String, AccessRequestCreate) -> Response<AccessRequestStatus> = { _, req ->
        Response.success(
            202,
            AccessRequestStatus(requestId = req.requestId, state = "pending", result = null)
        )
    }
    var onGetStatus: suspend (String, String) -> Response<AccessRequestStatus> = { _, reqId ->
        Response.success(
            AccessRequestStatus(requestId = reqId, state = "complete", result = "autorizado")
        )
    }

    val presenceDoors = mutableListOf<String?>()
    val sentRequests = mutableListOf<AccessRequestCreate>()
    var loginCalls = 0
    var presenceCalls = 0
    var statusCalls = 0

    override suspend fun login(request: LoginRequest): Response<SessionResponse> {
        loginCalls++
        return onLogin(request)
    }

    override suspend fun createBiometricChallenge(request: BiometricChallengeRequest): Response<BiometricChallenge> =
        onChallenge(request)

    override suspend fun loginBiometrically(request: BiometricSessionRequest): Response<SessionResponse> =
        onLoginBiometric(request)

    override suspend fun logout(bearerToken: String): Response<Unit> = onLogout(bearerToken)

    override suspend fun getPresence(bearerToken: String, door: String?): Response<PresenceResponse> {
        presenceCalls++
        presenceDoors.add(door)
        return onPresence(bearerToken, door)
    }

    override suspend fun createAccessRequest(
        bearerToken: String,
        request: AccessRequestCreate
    ): Response<AccessRequestStatus> {
        sentRequests.add(request)
        return onCreateRequest(bearerToken, request)
    }

    override suspend fun getAccessRequestStatus(
        bearerToken: String,
        requestId: String
    ): Response<AccessRequestStatus> {
        statusCalls++
        return onGetStatus(bearerToken, requestId)
    }
}

class RemoteAccessRepositoryTest {

    @Test
    fun `alternative A sends door in presence and request to the central server`() = runTest {
        val central = FakeApiService("central")
        val repo = RemoteAccessRepository.fromTopology(
            topology = NetworkTopology.CentralServer("https://servidor-central.local:8443"),
            createService = { central }
        )

        val pres = repo.getPresence(TEST_SESSION, AccessDoor.INTERIOR)
        assertTrue(pres is OperationResult.Success)
        assertEquals(PresenceState.Active(AccessDoor.INTERIOR), (pres as OperationResult.Success).data)
        assertEquals(listOf("interior"), central.presenceDoors)

        val env = repo.sendRequest(TEST_SESSION, REQUEST_ID, AccessDoor.EXTERIOR)
        assertTrue(env is OperationResult.Success)
        assertEquals("exterior", central.sentRequests.single().door)
        assertEquals(REQUEST_ID.toString(), central.sentRequests.single().requestId)
    }

    @Test
    fun `alternative B routes each door to its node without a door parameter`() = runTest {
        val srvAuth = FakeApiService("auth")
        val srvExt = FakeApiService("exterior")
        val srvInt = FakeApiService("interior")
        val servicesByUrl = mapOf(
            "https://auth.local:8443/" to srvAuth,
            "https://nodo-ext.local:8443/" to srvExt,
            "https://nodo-int.local:8443/" to srvInt
        )
        val repo = RemoteAccessRepository.fromTopology(
            topology = NetworkTopology.NodePerDoor(
                authUrl = "https://auth.local:8443",
                exteriorNodeUrl = "https://nodo-ext.local:8443",
                interiorNodeUrl = "https://nodo-int.local:8443"
            ),
            createService = { url -> servicesByUrl.getValue(url) }
        )

        val session = repo.logIn("1111", "123123")
        assertTrue(session is OperationResult.Success)
        assertEquals(1, srvAuth.loginCalls)

        repo.getPresence(TEST_SESSION, AccessDoor.EXTERIOR)
        repo.sendRequest(TEST_SESSION, REQUEST_ID, AccessDoor.INTERIOR)
        repo.getRequestStatus(TEST_SESSION, REQUEST_ID, AccessDoor.INTERIOR)

        assertEquals(1, srvExt.presenceCalls)
        assertEquals(listOf<String?>(null), srvExt.presenceDoors)
        assertEquals(0, srvInt.presenceCalls)
        assertNull(srvInt.sentRequests.single().door)
        assertEquals(1, srvInt.statusCalls)
    }

    @Test
    fun `logIn handles 200, 401, 429 with Retry-After, 503 and incomplete biometric link`() = runTest {
        val api = FakeApiService()
        val repo = RemoteAccessRepository.fromTopology(
            NetworkTopology.CentralServer("https://central.local:8443"),
            createService = { api }
        )

        api.onLogin = { Response.success(SessionResponse("tk", "2026-12-07T00:00:00Z", "cred_32_chars_aaaaaaaaaaaaaaaaaa")) }
        val ok = repo.logIn("1112", "112233", "pubKey")
        assertTrue(ok is OperationResult.Success)
        assertEquals("cred_32_chars_aaaaaaaaaaaaaaaaaa", (ok as OperationResult.Success).data.biometricCredentialId)

        api.onLogin = { Response.success(SessionResponse("tk", "2026-12-07T00:00:00Z", null)) }
        val withoutCredential = repo.logIn("1112", "112233", "pubKey")
        assertTrue(withoutCredential is OperationResult.TechnicalFailure)

        api.onLogin = { errorJson(401, """{"error":"Credenciales inválidas"}""") }
        val invalid = repo.logIn("1112", "mal")
        assertTrue(invalid is OperationResult.InvalidSession)
        assertEquals("Credenciales inválidas", (invalid as OperationResult.InvalidSession).message)

        api.onLogin = { errorJson(429, """{"error":"Límite"}""", retryAfter = "5") }
        val limit = repo.logIn("1112", "112233")
        assertEquals(OperationResult.RateLimited(5L), limit)

        api.onLogin = { errorJson(503, """{"error":"BD caída"}""") }
        val failure = repo.logIn("1112", "112233")
        assertTrue(failure is OperationResult.TechnicalFailure)
    }

    @Test
    fun `sendRequest 409 conflict reads the status from errorBody to keep idempotency`() = runTest {
        val api = FakeApiService()
        api.onCreateRequest = { _, req ->
            errorJson(
                409,
                """{"request_id":"${req.requestId}","state":"busy","result":null}"""
            )
        }
        val repo = RemoteAccessRepository.fromTopology(
            NetworkTopology.CentralServer("https://central.local:8443"),
            createService = { api }
        )

        val res = repo.sendRequest(TEST_SESSION, REQUEST_ID, AccessDoor.INTERIOR)
        assertTrue(res is OperationResult.Success)
        val request = (res as OperationResult.Success).data
        assertEquals(RequestStatus.BUSY, request.status)
        assertEquals(AccessDoor.INTERIOR, request.door)
    }

    @Test
    fun `getRequestStatus rejects an unknown state as a non-retryable TechnicalFailure`() = runTest {
        val api = FakeApiService()
        api.onGetStatus = { _, id ->
            Response.success(AccessRequestStatus(requestId = id, state = "raro", result = null))
        }
        val repo = RemoteAccessRepository.fromTopology(
            NetworkTopology.CentralServer("https://central.local:8443"),
            createService = { api }
        )

        val res = repo.getRequestStatus(TEST_SESSION, REQUEST_ID, AccessDoor.EXTERIOR)
        assertTrue(res is OperationResult.TechnicalFailure)
        assertEquals(false, (res as OperationResult.TechnicalFailure).retryable)
    }

    @Test
    fun `getRequestStatus maps physical results and Team 3 vocabulary`() = runTest {
        val api = FakeApiService()
        val repo = RemoteAccessRepository.fromTopology(
            NetworkTopology.CentralServer("https://central.local:8443"),
            createService = { api }
        )

        val cases = mapOf(
            "door opened" to AccessResult.AUTHORIZED,
            "interlock blocked" to AccessResult.INTERLOCK_BLOCKED,
            "no presence" to AccessResult.NO_PRESENCE,
            "opening failed" to AccessResult.OPENING_FAILED
        )
        for ((wireCode, expectedResult) in cases) {
            api.onGetStatus = { _, id ->
                Response.success(AccessRequestStatus(id, "complete", wireCode))
            }
            val res = repo.getRequestStatus(TEST_SESSION, REQUEST_ID, AccessDoor.INTERIOR)
            assertEquals(expectedResult, (res as OperationResult.Success).data.result)
            assertTrue(res.data.isFinished())
        }
    }

    @Test
    fun `IOException and SSLException are caught as a controlled TechnicalFailure`() = runTest {
        val api = FakeApiService()
        val repo = RemoteAccessRepository.fromTopology(
            NetworkTopology.CentralServer("https://central.local:8443"),
            createService = { api }
        )

        api.onPresence = { _, _ -> throw IOException("Timeout de red") }
        val ioFailure = repo.getPresence(TEST_SESSION, AccessDoor.EXTERIOR)
        assertTrue(ioFailure is OperationResult.TechnicalFailure)
        assertTrue((ioFailure as OperationResult.TechnicalFailure).retryable)

        api.onGetStatus = { _, _ -> throw SSLException("Certificado no confiable") }
        val sslFailure = repo.getRequestStatus(TEST_SESSION, REQUEST_ID, AccessDoor.EXTERIOR)
        assertTrue(sslFailure is OperationResult.TechnicalFailure)
        assertEquals(false, (sslFailure as OperationResult.TechnicalFailure).retryable)
    }

    @Test
    fun `networkTopology normalizes URLs and tells central from nodes mode`() {
        val central = NetworkTopology.fromConfig(
            mode = "central",
            centralUrl = "https://servidor.local:8443",
            exteriorUrl = "https://ext.local:8443",
            interiorUrl = "https://int.local:8443"
        )
        assertTrue(central is NetworkTopology.CentralServer)
        assertEquals("https://servidor.local:8443/", (central as NetworkTopology.CentralServer).normalizedUrl)

        val nodes = NetworkTopology.fromConfig(
            mode = "nodes",
            centralUrl = "https://auth.local:8443",
            exteriorUrl = "https://ext.local:8443",
            interiorUrl = "https://int.local:8443/"
        )
        assertTrue(nodes is NetworkTopology.NodePerDoor)
        assertEquals("https://ext.local:8443/", (nodes as NetworkTopology.NodePerDoor).urlFor(AccessDoor.EXTERIOR))
        assertEquals("https://int.local:8443/", nodes.urlFor(AccessDoor.INTERIOR))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `networkTopology rejects URL without http or https scheme`() {
        NetworkTopology.normalizeUrl("raspberrypi.local:8000")
    }
}
