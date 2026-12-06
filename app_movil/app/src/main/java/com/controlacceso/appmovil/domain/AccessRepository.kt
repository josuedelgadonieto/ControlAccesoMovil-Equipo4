package com.controlacceso.appmovil.domain

import java.util.UUID

/**
 * Typed result of network operations for controlled error handling (C4, C5).
 */
sealed class OperationResult<out T> {
    data class Success<T>(val data: T) : OperationResult<T>()

    /** 401: missing, invalid or expired token. The UI must return to identification. */
    data class InvalidSession(val message: String) : OperationResult<Nothing>()

    /** 400, 404, 422: the server rejected the request in a controlled way. */
    data class ControlledRejection(val httpCode: Int, val message: String) : OperationResult<Nothing>()

    /** 429: the Retry-After header is honored before polling again. */
    data class RateLimited(val retryAfterSeconds: Long) : OperationResult<Nothing>()

    /** 503, IOException, SSLException or a response the app cannot read. */
    data class TechnicalFailure(
        val message: String,
        val retryable: Boolean = false
    ) : OperationResult<Nothing>()
}

/**
 * Object-oriented contract (C6) between the ViewModel and the network layer.
 * Decouples the UI from Retrofit and allows JUnit tests without physical dependencies.
 *
 * It follows Team 3's central server (CSIM-19, docs/integration_proposal.md): the app only
 * talks to that server, which decides and then orders the door node to open. The client
 * never decides permissions; the door only says which door the request is for.
 */
interface AccessRepository {
    /** The caller must verify the user on the phone (fingerprint) before calling it. */
    suspend fun logIn(identifier: String): OperationResult<MobileSession>

    suspend fun logOut(session: MobileSession): OperationResult<Unit>

    /**
     * Returns [OperationResult] (not only [PresenceState]) so the ViewModel can tell
     * a failure or a rate limit from an inactive PIR.
     */
    suspend fun getPresence(door: AccessDoor): OperationResult<PresenceState>

    /**
     * Sends the request with the app's own [requestId]. A [RequestStatus.PENDING] answer means
     * the server authorized it and the door node still has to report the physical result.
     */
    suspend fun sendRequest(
        session: MobileSession,
        requestId: UUID,
        door: AccessDoor
    ): OperationResult<AccessRequest>

    /** Reads the same request again by its [requestId] until the node reports the result. */
    suspend fun getRequestStatus(
        requestId: UUID,
        door: AccessDoor
    ): OperationResult<AccessRequest>
}
