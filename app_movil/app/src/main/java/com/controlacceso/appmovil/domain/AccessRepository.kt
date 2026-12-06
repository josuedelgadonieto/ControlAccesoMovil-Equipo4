package com.controlacceso.appmovil.domain

import java.util.UUID

/**
 * Typed result of network operations for controlled error handling (C4, C5).
 */
sealed class OperationResult<out T> {
    data class Success<T>(val data: T) : OperationResult<T>()

    /** 401: missing, invalid or expired token. The UI must return to identification. */
    data class InvalidSession(val message: String) : OperationResult<Nothing>()

    /** 403, 409, 422: the server rejected the request in a controlled way. */
    data class ControlledRejection(val httpCode: Int, val message: String) : OperationResult<Nothing>()

    /** 429: the Retry-After header is honored before polling again. */
    data class RateLimited(val retryAfterSeconds: Long) : OperationResult<Nothing>()

    /** 503, IOException, SSLException or a response with an unknown status. */
    data class TechnicalFailure(
        val message: String,
        val retryable: Boolean = false
    ) : OperationResult<Nothing>()
}

/**
 * Object-oriented contract (C6) between the ViewModel and the network layer.
 * Decouples the UI from Retrofit and allows JUnit tests without physical dependencies.
 *
 * About the `door` parameter: the client never decides permissions. The door only says
 * where the request goes, and its exact use depends on the topology agreed with
 * Teams 2 and 3 (issue #2, documentacion/contrato_integracion_propuesto.md):
 *  - Alternative A (central server): sent as the `door` parameter.
 *  - Alternative B (one node per door): selects the host of that node.
 * That is why `getRequestStatus` also receives it: with Alternative B the request only
 * exists on the node it was sent to.
 */
interface AccessRepository {
    suspend fun logIn(
        identifier: String,
        password: String,
        biometricPublicKey: String? = null
    ): OperationResult<MobileSession>

    suspend fun requestBiometricChallenge(credentialId: String): OperationResult<String>

    suspend fun logInBiometrically(
        challenge: String,
        signature: String
    ): OperationResult<MobileSession>

    suspend fun logOut(session: MobileSession): OperationResult<Unit>

    /**
     * Returns [OperationResult] (not only [PresenceState]) so the ViewModel can tell
     * an expired session (401) or a rate limit (429) from an inactive PIR,
     * as AppNavigation.kt did in the original app.
     */
    suspend fun getPresence(
        session: MobileSession,
        door: AccessDoor
    ): OperationResult<PresenceState>

    suspend fun sendRequest(
        session: MobileSession,
        requestId: UUID,
        door: AccessDoor
    ): OperationResult<AccessRequest>

    suspend fun getRequestStatus(
        session: MobileSession,
        requestId: UUID,
        door: AccessDoor
    ): OperationResult<AccessRequest>
}
