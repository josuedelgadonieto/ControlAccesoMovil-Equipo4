package com.controlacceso.appmovil.data

import com.controlacceso.appmovil.domain.AccessDoor
import com.controlacceso.appmovil.domain.AccessRepository
import com.controlacceso.appmovil.domain.AccessRequest
import com.controlacceso.appmovil.domain.AccessResult
import com.controlacceso.appmovil.domain.IdentifiedUser
import com.controlacceso.appmovil.domain.MobileSession
import com.controlacceso.appmovil.domain.OperationResult
import com.controlacceso.appmovil.domain.PresenceState
import com.controlacceso.appmovil.domain.RequestStatus
import com.google.gson.JsonParser
import retrofit2.Response
import java.io.IOException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException

/**
 * Remote implementation of [AccessRepository] on Retrofit/OkHttp (C4, C6) for Team 3's
 * central server (CSIM-19). Maps HTTP codes, JSON answers and network exceptions to the
 * typed domain, without local catalogs or permission logic.
 */
class RemoteAccessRepository(
    private val service: ApiService
) : AccessRepository {

    override suspend fun logIn(
        identifier: String
    ): OperationResult<MobileSession> = runSafely(retryableOnIo = false) {
        val response = service.login(LoginRequest(identifier = identifier))
        when (response.code()) {
            200 -> {
                val token = response.body()?.sessionToken
                if (token.isNullOrBlank()) {
                    OperationResult.TechnicalFailure("The server returned an incomplete session.")
                } else {
                    val user = runCatching { IdentifiedUser(identifier.trim()) }.getOrNull()
                    OperationResult.Success(MobileSession(token = token, user = user))
                }
            }
            // Unknown or deactivated user.
            401 -> OperationResult.InvalidSession(readError(response) ?: "Unknown user.")
            400, 422 -> OperationResult.ControlledRejection(
                response.code(),
                readError(response) ?: "Invalid log in data."
            )
            429 -> OperationResult.RateLimited(readRetryAfter(response))
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "The authentication service is not available."
            )
        }
    }

    override suspend fun logOut(
        session: MobileSession
    ): OperationResult<Unit> = runSafely(retryableOnIo = false) {
        val response = service.logout(LogoutRequest(sessionToken = session.token))
        when (response.code()) {
            200, 204 -> OperationResult.Success(Unit)
            401 -> OperationResult.InvalidSession(readError(response) ?: "The session was no longer active.")
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "Could not close the session on the server."
            )
        }
    }

    override suspend fun getPresence(
        door: AccessDoor
    ): OperationResult<PresenceState> = runSafely(retryableOnIo = true) {
        val response = service.getPresence(door = door.apiCode)
        when (response.code()) {
            200 -> {
                val body = response.body()
                if (body == null) {
                    OperationResult.TechnicalFailure("The sensor returned an empty answer.", retryable = true)
                } else {
                    OperationResult.Success(
                        if (body.present) PresenceState.Active(door) else PresenceState.Inactive(door)
                    )
                }
            }
            400, 422 -> OperationResult.ControlledRejection(
                response.code(),
                readError(response) ?: "Invalid door when checking presence."
            )
            429 -> OperationResult.RateLimited(readRetryAfter(response))
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "The presence sensor is not available.",
                retryable = true
            )
        }
    }

    override suspend fun sendRequest(
        session: MobileSession,
        requestId: UUID,
        door: AccessDoor
    ): OperationResult<AccessRequest> = runSafely(retryableOnIo = true) {
        val response = service.requestAccess(
            MobileAccessRequest(
                sessionToken = session.token,
                door = door.apiCode,
                requestId = requestId.toString()
            )
        )
        when (response.code()) {
            200, 201, 202 -> mapAttempt(response.body(), requestId, door)
            401 -> OperationResult.InvalidSession(readError(response) ?: "The session expired.")
            // 400: invalid door or a requestId already used for a different request.
            400, 403, 422 -> OperationResult.ControlledRejection(
                response.code(),
                readError(response) ?: "The server rejected the request."
            )
            429 -> OperationResult.RateLimited(readRetryAfter(response))
            // 503: the server could not record it; checking the same requestId is safe.
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "The central server is not available.",
                retryable = true
            )
        }
    }

    override suspend fun getRequestStatus(
        requestId: UUID,
        door: AccessDoor
    ): OperationResult<AccessRequest> = runSafely(retryableOnIo = true) {
        val response = service.getAccessStatus(requestId.toString())
        when (response.code()) {
            200 -> mapAttempt(response.body(), requestId, door)
            401 -> OperationResult.InvalidSession(readError(response) ?: "The session expired.")
            // 404: the server has no record of this requestId.
            403, 404, 422 -> OperationResult.ControlledRejection(
                response.code(),
                readError(response) ?: "Could not check the request."
            )
            429 -> OperationResult.RateLimited(readRetryAfter(response))
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "The central server is not available."
            )
        }
    }

    /**
     * "authorized" is only the server's decision: the request stays [RequestStatus.PENDING]
     * until the node reports the physical result. Any other known result is final.
     */
    private fun mapAttempt(
        dto: MobileAccessResponse?,
        requestId: UUID,
        door: AccessDoor
    ): OperationResult<AccessRequest> {
        val code = dto?.result?.trim()
        if (code.isNullOrEmpty()) {
            return OperationResult.TechnicalFailure("The server did not return a result.")
        }
        val answeredDoor = AccessDoor.fromCode(dto.door) ?: door
        if (code.equals(AccessResult.AUTHORIZED_CODE, ignoreCase = true)) {
            return OperationResult.Success(AccessRequest(requestId, answeredDoor, RequestStatus.PENDING))
        }
        val result = AccessResult.fromCode(code)
            ?: return OperationResult.TechnicalFailure("The server returned an unknown result: $code")
        return OperationResult.Success(AccessRequest(requestId, answeredDoor, RequestStatus.COMPLETED, result))
    }

    private suspend fun <T> runSafely(
        retryableOnIo: Boolean,
        block: suspend () -> OperationResult<T>
    ): OperationResult<T> = try {
        block()
    } catch (_: UnknownHostException) {
        OperationResult.TechnicalFailure("The central server was not found on the network.", retryableOnIo)
    } catch (_: SSLException) {
        OperationResult.TechnicalFailure("Could not verify the HTTPS connection with the server.")
    } catch (_: IOException) {
        OperationResult.TechnicalFailure("Could not connect to the central server.", retryableOnIo)
    }

    /** Reads FastAPI's error body: `{"detail": "..."}` or, on validation errors, a list. */
    private fun readError(response: Response<*>): String? {
        val raw = runCatching { response.errorBody()?.string() }.getOrNull() ?: return null
        return runCatching {
            val detail = JsonParser.parseString(raw).asJsonObject.get("detail")
            when {
                detail == null || detail.isJsonNull -> null
                detail.isJsonPrimitive -> detail.asString
                detail.isJsonArray && detail.asJsonArray.size() > 0 ->
                    detail.asJsonArray[0].asJsonObject.get("msg")?.asString
                else -> null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun readRetryAfter(response: Response<*>): Long =
        response.headers()["Retry-After"]?.toLongOrNull()?.coerceIn(1L, 60L) ?: 1L
}
