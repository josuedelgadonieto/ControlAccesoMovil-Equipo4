package com.controlacceso.appmovil.domain

/**
 * Authenticated session issued by the server as a Bearer token.
 * The password is never stored in this model.
 */
data class MobileSession(
    val token: String,
    val expiresAtIso: String,
    val user: IdentifiedUser? = null,
    val biometricCredentialId: String? = null
) {
    init {
        require(token.isNotBlank()) { "El token de sesión no puede estar vacío." }
    }

    fun authorizationHeader(): String = "Bearer $token"
}
