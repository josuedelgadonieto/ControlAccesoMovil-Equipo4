package com.controlacceso.appmovil.data

import com.controlacceso.appmovil.domain.AccessDoor
import com.controlacceso.appmovil.domain.AccessResult
import com.controlacceso.appmovil.domain.MobileSession
import com.controlacceso.appmovil.domain.OperationResult
import com.controlacceso.appmovil.domain.PresenceState
import com.controlacceso.appmovil.domain.RequestStatus
import java.io.IOException
import java.util.UUID
import javax.net.ssl.SSLException
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

private val TEST_SESSION = MobileSession(token = "tok-123")
private val REQUEST_ID: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555")
private val JSON_MEDIA = "application/json".toMediaType()

/** Error answer with FastAPI's body, as Team 3's server sends it. */
private fun <T> errorJson(code: Int, json: String): Response<T> {
    val raw = okhttp3.Response.Builder()
        .code(code)
        .message("Error $code")
        .protocol(Protocol.HTTP_1_1)
        .request(Request.Builder().url("https://servidor-central.local:8443/").build())
        .build()
    return Response.error(json.toResponseBody(JSON_MEDIA), raw)
}

private class FakeApiService : ApiService {
    var onLogin: suspend (LoginRequest) -> Response<LoginResponse> = {
        Response.success(LoginResponse(sessionToken = "tok-ok"))
    }
    var onLogout: suspend (LogoutRequest) -> Response<Unit> = { Response.success(Unit) }
    var onPresence: suspend (String) -> Response<PresenceResponse> = { door ->
        Response.success(PresenceResponse(door = door, present = true))
    }
    var onRequestAccess: suspend (MobileAccessRequest) -> Response<MobileAccessResponse> = { req ->
        Response.success(MobileAccessResponse(req.requestId, req.door, "authorized"))
    }
    var onStatus: suspend (String) -> Response<MobileAccessResponse> = { id ->
        Response.success(MobileAccessResponse(id, "EXTERIOR", "door opened"))
    }

    val logins = mutableListOf<LoginRequest>()
    val logouts = mutableListOf<LogoutRequest>()
    val presenceDoors = mutableListOf<String>()
    val accessRequests = mutableListOf<MobileAccessRequest>()
    val statusIds = mutableListOf<String>()

    override suspend fun login(request: LoginRequest) = onLogin(request).also { logins += request }
    override suspend fun logout(request: LogoutRequest) = onLogout(request).also { logouts += request }
    override suspend fun getPresence(door: String) = onPresence(door).also { presenceDoors += door }
    override suspend fun requestAccess(request: MobileAccessRequest) =
        onRequestAccess(request).also { accessRequests += request }
    override suspend fun getAccessStatus(requestId: String) = onStatus(requestId).also { statusIds += requestId }
}

class RemoteAccessRepositoryTest {

    private val api = FakeApiService()
    private val repo = RemoteAccessRepository(api)

    @Test
    fun `logIn sends only the identifier and keeps the session token`() = runTest {
        val result = repo.logIn("1112")

        assertEquals(listOf(LoginRequest("1112")), api.logins)
        val session = (result as OperationResult.Success).data
        assertEquals("tok-ok", session.token)
        assertEquals("1112", session.user?.identifier)
    }

    @Test
    fun `logIn maps 401 with FastAPI detail, 422, 503 and an empty token`() = runTest {
        api.onLogin = { errorJson(401, """{"detail": "Unknown user."}""") }
        assertEquals(OperationResult.InvalidSession("Unknown user."), repo.logIn("9999"))

        api.onLogin = { errorJson(422, """{"detail": [{"loc": ["body", "identifier"], "msg": "Field required"}]}""") }
        assertEquals(OperationResult.ControlledRejection(422, "Field required"), repo.logIn("x"))

        api.onLogin = { errorJson(503, """{"detail": "El servidor no pudo procesar el login; reintentar."}""") }
        assertTrue(repo.logIn("1112") is OperationResult.TechnicalFailure)

        api.onLogin = { Response.success(LoginResponse(sessionToken = null)) }
        assertTrue(repo.logIn("1112") is OperationResult.TechnicalFailure)
    }

    @Test
    fun `logOut sends the session token in the body`() = runTest {
        assertEquals(OperationResult.Success(Unit), repo.logOut(TEST_SESSION))
        assertEquals(listOf(LogoutRequest("tok-123")), api.logouts)
    }

    @Test
    fun `getPresence uses Team 3 door codes`() = runTest {
        assertEquals(OperationResult.Success(PresenceState.Active(AccessDoor.INTERIOR)), repo.getPresence(AccessDoor.INTERIOR))

        api.onPresence = { door -> Response.success(PresenceResponse(door, present = false)) }
        assertEquals(OperationResult.Success(PresenceState.Inactive(AccessDoor.EXTERIOR)), repo.getPresence(AccessDoor.EXTERIOR))
        assertEquals(listOf("INTERIOR", "EXTERIOR"), api.presenceDoors)

        api.onPresence = { errorJson(422, """{"detail": "door debe ser EXTERIOR o INTERIOR."}""") }
        assertTrue(repo.getPresence(AccessDoor.EXTERIOR) is OperationResult.ControlledRejection)
    }

    @Test
    fun `authorized is not final, the request stays pending until the node reports`() = runTest {
        val sent = repo.sendRequest(TEST_SESSION, REQUEST_ID, AccessDoor.INTERIOR)

        assertEquals(
            listOf(MobileAccessRequest(sessionToken = "tok-123", door = "INTERIOR", requestId = REQUEST_ID.toString())),
            api.accessRequests
        )
        val request = (sent as OperationResult.Success).data
        assertEquals(RequestStatus.PENDING, request.status)
        assertEquals(null, request.result)
        assertEquals(REQUEST_ID, request.id)
    }

    @Test
    fun `a rejection from the server is final right away`() = runTest {
        api.onRequestAccess = { req -> Response.success(MobileAccessResponse(req.requestId, req.door, "no permission")) }

        val request = (repo.sendRequest(TEST_SESSION, REQUEST_ID, AccessDoor.INTERIOR) as OperationResult.Success).data

        assertEquals(RequestStatus.COMPLETED, request.status)
        assertEquals(AccessResult.NO_PERMISSION, request.result)
    }

    @Test
    fun `getRequestStatus maps every physical result of the node`() = runTest {
        val expected = mapOf(
            "door opened" to AccessResult.DOOR_OPENED,
            "interlock blocked" to AccessResult.INTERLOCK_BLOCKED,
            "alarm active" to AccessResult.ALARM_ACTIVE,
            "opening failed" to AccessResult.OPENING_FAILED,
            "no presence" to AccessResult.NO_PRESENCE
        )
        for ((code, result) in expected) {
            api.onStatus = { id -> Response.success(MobileAccessResponse(id, "INTERIOR", code)) }
            val request = (repo.getRequestStatus(REQUEST_ID, AccessDoor.INTERIOR) as OperationResult.Success).data
            assertEquals(RequestStatus.COMPLETED, request.status)
            assertEquals(result, request.result)
        }
        assertEquals(REQUEST_ID.toString(), api.statusIds.first())
    }

    @Test
    fun `sendRequest maps 401, 400 and a retryable 503`() = runTest {
        api.onRequestAccess = { errorJson(401, """{"detail": "Session is missing, unknown, or expired."}""") }
        assertTrue(repo.sendRequest(TEST_SESSION, REQUEST_ID, AccessDoor.EXTERIOR) is OperationResult.InvalidSession)

        api.onRequestAccess = { errorJson(400, """{"detail": "requestId was already used for a different request."}""") }
        assertEquals(
            OperationResult.ControlledRejection(400, "requestId was already used for a different request."),
            repo.sendRequest(TEST_SESSION, REQUEST_ID, AccessDoor.EXTERIOR)
        )

        api.onRequestAccess = { errorJson(503, """{"detail": "reintentar"}""") }
        val failure = repo.sendRequest(TEST_SESSION, REQUEST_ID, AccessDoor.EXTERIOR) as OperationResult.TechnicalFailure
        assertTrue(failure.retryable)
    }

    @Test
    fun `unknown requestId is a controlled rejection and an unknown result a technical failure`() = runTest {
        api.onStatus = { errorJson(404, """{"detail": "requestId desconocido."}""") }
        assertEquals(
            OperationResult.ControlledRejection(404, "requestId desconocido."),
            repo.getRequestStatus(REQUEST_ID, AccessDoor.EXTERIOR)
        )

        api.onStatus = { id -> Response.success(MobileAccessResponse(id, "EXTERIOR", "autorizado")) }
        assertTrue(repo.getRequestStatus(REQUEST_ID, AccessDoor.EXTERIOR) is OperationResult.TechnicalFailure)

        api.onStatus = { id -> Response.success(MobileAccessResponse(id, "EXTERIOR", null)) }
        assertTrue(repo.getRequestStatus(REQUEST_ID, AccessDoor.EXTERIOR) is OperationResult.TechnicalFailure)
    }

    @Test
    fun `IOException and SSLException are caught as a controlled TechnicalFailure`() = runTest {
        api.onPresence = { throw IOException("network down") }
        val io = repo.getPresence(AccessDoor.EXTERIOR) as OperationResult.TechnicalFailure
        assertTrue(io.retryable)

        api.onStatus = { throw SSLException("bad certificate") }
        val ssl = repo.getRequestStatus(REQUEST_ID, AccessDoor.EXTERIOR) as OperationResult.TechnicalFailure
        assertTrue(!ssl.retryable)
    }

    @Test
    fun `normalizeUrl adds the final slash and rejects a URL without scheme`() {
        assertEquals("https://servidor-central.local:8443/", ApiClient.normalizeUrl(" https://servidor-central.local:8443 "))
        val error = runCatching { ApiClient.normalizeUrl("servidor-central.local:8443") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
