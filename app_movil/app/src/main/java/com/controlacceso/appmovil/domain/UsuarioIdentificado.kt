package com.controlacceso.appmovil.domain

/**
 * Representa al usuario identificado en la sesión activa del cliente móvil.
 * El rol y los permisos de puerta se resuelven exclusivamente en el servidor central.
 */
data class UsuarioIdentificado(
    val identificador: String
) {
    init {
        require(identificador.isNotBlank()) {
            "El identificador del usuario no puede estar vacío."
        }
    }
}
