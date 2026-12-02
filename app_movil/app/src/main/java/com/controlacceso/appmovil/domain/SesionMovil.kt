package com.controlacceso.appmovil.domain

/**
 * Sesión autenticada emitida por el servidor mediante Bearer token.
 * La contraseña nunca se almacena dentro de este modelo.
 */
data class SesionMovil(
    val token: String,
    val expiraIso: String,
    val usuario: UsuarioIdentificado? = null,
    val credencialBiometricaId: String? = null
) {
    init {
        require(token.isNotBlank()) { "El token de sesión no puede estar vacío." }
    }

    fun encabezadoAutorizacion(): String = "Bearer $token"
}
