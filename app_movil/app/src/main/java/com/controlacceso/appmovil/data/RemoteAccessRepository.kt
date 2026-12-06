package com.controlacceso.appmovil.data

import com.controlacceso.appmovil.domain.PresenceState
import com.controlacceso.appmovil.domain.RequestStatus
import com.controlacceso.appmovil.domain.AccessDoor
import com.controlacceso.appmovil.domain.AccessRepository
import com.controlacceso.appmovil.domain.AccessResult
import com.controlacceso.appmovil.domain.OperationResult
import com.controlacceso.appmovil.domain.MobileSession
import com.controlacceso.appmovil.domain.AccessRequest
import com.controlacceso.appmovil.domain.IdentifiedUser
import com.google.gson.Gson
import retrofit2.Response
import java.io.IOException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException

/**
 * Remote implementation of [AccessRepository] on Retrofit/OkHttp (C4, C6).
 * Maps HTTP codes, JSON responses and network exceptions to the typed domain,
 * without local catalogs or permission logic.
 */
class RemoteAccessRepository(
    private val authService: ApiService,
    private val serviceForDoor: (AccessDoor) -> ApiService,
    private val sendDoorInRequest: Boolean,
    private val gson: Gson = Gson()
) : AccessRepository {

    override suspend fun logIn(
        identifier: String,
        password: String,
        biometricPublicKey: String?
    ): OperationResult<MobileSession> = runSafely(retryableOnIo = false) {
        val response = authService.login(
            LoginRequest(
                identifier = identifier,
                password = password,
                biometricPublicKey = biometricPublicKey
            )
        )
        when (response.code()) {
            200 -> {
                val body = response.body()
                if (body == null || body.token.isBlank()) {
                    OperationResult.TechnicalFailure(
                        "El servidor devolvió una sesión incompleta.",
                        retryable = false
                    )
                } else if (biometricPublicKey != null && body.biometricCredentialId.isNullOrBlank()) {
                    OperationResult.TechnicalFailure(
                        "El servidor no confirmó el vínculo biométrico.",
                        retryable = false
                    )
                } else {
                    val user = runCatching { IdentifiedUser(identifier.trim()) }.getOrNull()
                    OperationResult.Success(
                        MobileSession(
                            token = body.token,
                            expiresAtIso = body.expiresAt,
                            user = user,
                            biometricCredentialId = body.biometricCredentialId
                        )
                    )
                }
            }
            401 -> OperationResult.InvalidSession(
                readError(response) ?: "Identificador o clave incorrectos."
            )
            422 -> OperationResult.ControlledRejection(
                422,
                readError(response) ?: "Datos de inicio de sesión inválidos."
            )
            429 -> OperationResult.RateLimited(readRetryAfter(response))
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "Servicio de autenticación no disponible.",
                retryable = false
            )
        }
    }

    override suspend fun requestBiometricChallenge(
        credentialId: String
    ): OperationResult<String> = runSafely(retryableOnIo = false) {
        val response = authService.createBiometricChallenge(
            BiometricChallengeRequest(credentialId = credentialId)
        )
        when (response.code()) {
            200 -> {
                val challenge = response.body()?.challenge
                if (challenge.isNullOrBlank()) {
                    OperationResult.TechnicalFailure(
                        "El servidor no devolvió un reto biométrico válido.",
                        retryable = false
                    )
                } else {
                    OperationResult.Success(challenge)
                }
            }
            422 -> OperationResult.ControlledRejection(
                422,
                readError(response) ?: "Credencial biométrica inválida."
            )
            429 -> OperationResult.RateLimited(readRetryAfter(response))
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "El servicio biométrico no está disponible.",
                retryable = false
            )
        }
    }

    override suspend fun logInBiometrically(
        challenge: String,
        signature: String
    ): OperationResult<MobileSession> = runSafely(retryableOnIo = false) {
        val response = authService.loginBiometrically(
            BiometricSessionRequest(challenge = challenge, signature = signature)
        )
        when (response.code()) {
            200 -> {
                val body = response.body()
                if (body == null || body.token.isBlank()) {
                    OperationResult.TechnicalFailure(
                        "El servidor devolvió una sesión biométrica incompleta.",
                        retryable = false
                    )
                } else {
                    OperationResult.Success(
                        MobileSession(
                            token = body.token,
                            expiresAtIso = body.expiresAt
                        )
                    )
                }
            }
            401 -> OperationResult.InvalidSession(
                readError(response) ?: "La credencial biométrica no es válida."
            )
            422 -> OperationResult.ControlledRejection(
                422,
                readError(response) ?: "Firma biométrica con formato inválido."
            )
            429 -> OperationResult.RateLimited(readRetryAfter(response))
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "El servicio biométrico no está disponible.",
                retryable = false
            )
        }
    }

    override suspend fun logOut(
        session: MobileSession
    ): OperationResult<Unit> = runSafely(retryableOnIo = false) {
        val response = authService.logout(session.authorizationHeader())
        when (response.code()) {
            200, 204 -> OperationResult.Success(Unit)
            401 -> OperationResult.InvalidSession(
                readError(response) ?: "La sesión ya no estaba activa."
            )
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "No se pudo cerrar la sesión en el servidor.",
                retryable = false
            )
        }
    }

    override suspend fun getPresence(
        session: MobileSession,
        door: AccessDoor
    ): OperationResult<PresenceState> = runSafely(retryableOnIo = true) {
        val doorParam = if (sendDoorInRequest) door.apiCode else null
        val response = serviceForDoor(door).getPresence(
            bearerToken = session.authorizationHeader(),
            door = doorParam
        )
        when (response.code()) {
            200 -> {
                val body = response.body()
                if (body == null) {
                    OperationResult.TechnicalFailure(
                        "El sensor devolvió una respuesta vacía.",
                        retryable = true
                    )
                } else {
                    val presence = if (body.present) {
                        PresenceState.Active(door)
                    } else {
                        PresenceState.Inactive(door)
                    }
                    OperationResult.Success(presence)
                }
            }
            401 -> OperationResult.InvalidSession(
                readError(response) ?: "La sesión venció."
            )
            422 -> OperationResult.ControlledRejection(
                422,
                readError(response) ?: "Parámetro de puerta inválido al consultar presencia."
            )
            429 -> OperationResult.RateLimited(readRetryAfter(response))
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "El sensor de presencia no está disponible.",
                retryable = true
            )
        }
    }

    override suspend fun sendRequest(
        session: MobileSession,
        requestId: UUID,
        door: AccessDoor
    ): OperationResult<AccessRequest> = runSafely(retryableOnIo = true) {
        val doorField = if (sendDoorInRequest) door.apiCode else null
        val response = serviceForDoor(door).createAccessRequest(
            bearerToken = session.authorizationHeader(),
            request = AccessRequestCreate(
                requestId = requestId.toString(),
                door = doorField
            )
        )
        when (response.code()) {
            200, 202 -> {
                val body = response.body()
                if (body == null) {
                    OperationResult.TechnicalFailure(
                        "El servidor no confirmó el estado de la solicitud.",
                        retryable = true
                    )
                } else {
                    mapRequest(body, requestId, door)
                }
            }
            // In Retrofit, a 409 Conflict comes in errorBody(), not in body().
            409 -> {
                val errorBodyText = runCatching { response.errorBody()?.string() }.getOrNull()
                val existingStatus = errorBodyText?.let {
                    runCatching { gson.fromJson(it, AccessRequestStatus::class.java) }.getOrNull()
                }
                if (existingStatus != null && !existingStatus.state.isNullOrBlank()) {
                    mapRequest(existingStatus, requestId, door)
                } else {
                    OperationResult.Success(
                        AccessRequest(
                            id = requestId,
                            door = door,
                            status = RequestStatus.PENDING
                        )
                    )
                }
            }
            401 -> OperationResult.InvalidSession(
                readError(response) ?: "La sesión venció."
            )
            403, 422 -> OperationResult.ControlledRejection(
                response.code(),
                readError(response) ?: "La solicitud fue rechazada por el servidor."
            )
            429 -> OperationResult.RateLimited(readRetryAfter(response))
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "El controlador no está disponible.",
                retryable = true
            )
        }
    }

    override suspend fun getRequestStatus(
        session: MobileSession,
        requestId: UUID,
        door: AccessDoor
    ): OperationResult<AccessRequest> = runSafely(retryableOnIo = true) {
        val response = serviceForDoor(door).getAccessRequestStatus(
            bearerToken = session.authorizationHeader(),
            requestId = requestId.toString()
        )
        when (response.code()) {
            200 -> {
                val body = response.body()
                if (body == null) {
                    OperationResult.TechnicalFailure(
                        "El servidor devolvió un estado vacío.",
                        retryable = false
                    )
                } else {
                    mapRequest(body, requestId, door)
                }
            }
            401 -> OperationResult.InvalidSession(
                readError(response) ?: "La sesión venció."
            )
            403, 404, 422 -> OperationResult.ControlledRejection(
                response.code(),
                readError(response) ?: "No fue posible consultar la solicitud."
            )
            429 -> OperationResult.RateLimited(readRetryAfter(response))
            else -> OperationResult.TechnicalFailure(
                readError(response) ?: "El controlador no está disponible.",
                retryable = false
            )
        }
    }

    private fun mapRequest(
        dto: AccessRequestStatus,
        requestId: UUID,
        door: AccessDoor
    ): OperationResult<AccessRequest> {
        val status = RequestStatus.fromCode(dto.state)
            ?: return OperationResult.TechnicalFailure(
                "El servidor devolvió un estado desconocido: ${dto.state}",
                retryable = false
            )
        val result = dto.result?.let { AccessResult.fromCode(it) }
        return OperationResult.Success(
            AccessRequest(
                id = requestId,
                door = door,
                status = status,
                result = result
            )
        )
    }

    private suspend fun <T> runSafely(
        retryableOnIo: Boolean,
        block: suspend () -> OperationResult<T>
    ): OperationResult<T> = try {
        block()
    } catch (_: UnknownHostException) {
        OperationResult.TechnicalFailure(
            "No se encontró el servidor en la red local.",
            retryable = retryableOnIo
        )
    } catch (_: SSLException) {
        OperationResult.TechnicalFailure(
            "No se pudo verificar la conexión HTTPS con el servidor.",
            retryable = false
        )
    } catch (_: IOException) {
        OperationResult.TechnicalFailure(
            "No se pudo conectar con el servidor.",
            retryable = retryableOnIo
        )
    }

    private fun readError(response: Response<*>): String? {
        val raw = runCatching { response.errorBody()?.string() }.getOrNull() ?: return null
        return runCatching { gson.fromJson(raw, ErrorResponse::class.java)?.error }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun readRetryAfter(response: Response<*>): Long =
        response.headers()["Retry-After"]?.toLongOrNull()?.coerceIn(1L, 60L) ?: 1L

    companion object {
        fun fromTopology(
            topology: NetworkTopology,
            createService: (String) -> ApiService = ApiClient::createService
        ): RemoteAccessRepository = when (topology) {
            is NetworkTopology.CentralServer -> {
                val service = createService(topology.normalizedUrl)
                RemoteAccessRepository(
                    authService = service,
                    serviceForDoor = { service },
                    sendDoorInRequest = true
                )
            }
            is NetworkTopology.NodePerDoor -> {
                val servicesByUrl = mutableMapOf<String, ApiService>()
                fun serviceFor(url: String): ApiService =
                    servicesByUrl.getOrPut(url) { createService(url) }

                val authService = serviceFor(topology.normalizedAuthUrl)
                val exteriorService = serviceFor(topology.normalizedExteriorUrl)
                val interiorService = serviceFor(topology.normalizedInteriorUrl)
                RemoteAccessRepository(
                    authService = authService,
                    serviceForDoor = { door ->
                        when (door) {
                            AccessDoor.EXTERIOR -> exteriorService
                            AccessDoor.INTERIOR -> interiorService
                        }
                    },
                    sendDoorInRequest = false
                )
            }
        }
    }
}
