package com.controlacceso.appmovil.domain

/**
 * User identified in the active session of the mobile client.
 * Role and door permissions are resolved only by the central server.
 */
data class IdentifiedUser(
    val identifier: String
) {
    init {
        require(identifier.isNotBlank()) {
            "El identificador del usuario no puede estar vacío."
        }
    }
}
