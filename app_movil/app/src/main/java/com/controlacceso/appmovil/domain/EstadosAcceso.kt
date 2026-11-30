package com.controlacceso.appmovil.domain

/**
 * Estado del sensor PIR reportado por el sistema para la puerta seleccionada (C3).
 */
sealed class EstadoPresencia {
    abstract val puerta: PuertaAcceso

    data class Activa(override val puerta: PuertaAcceso) : EstadoPresencia()
    data class Inactiva(override val puerta: PuertaAcceso) : EstadoPresencia()
    data class Desconocida(
        override val puerta: PuertaAcceso,
        val motivo: String
    ) : EstadoPresencia()

    fun permiteSolicitarAcceso(): Boolean = this is Activa
}

/**
 * Ciclo de vida de una solicitud de acceso reportado por la API del sistema.
 */
enum class EstadoSolicitud(val codigoApi: String) {
    PENDING("pending"),
    BUSY("busy"),
    COMPLETE("complete"),
    EXPIRED("expired");

    companion object {
        fun desdeCodigo(codigo: String?): EstadoSolicitud =
            entries.firstOrNull { it.codigoApi.equals(codigo?.trim(), ignoreCase = true) } ?: PENDING
    }
}

/**
 * Dictamen final emitido por el sistema central (la app móvil nunca decide permisos).
 */
enum class ResultadoAcceso(val codigoApi: String) {
    AUTORIZADO("autorizado"),
    SIN_PERMISO("sin_permiso"),
    NO_RECONOCIDO("no_reconocido"),
    ERROR_SISTEMA("error_sistema");

    companion object {
        fun desdeCodigo(codigo: String?): ResultadoAcceso? =
            entries.firstOrNull { it.codigoApi.equals(codigo?.trim(), ignoreCase = true) }
    }
}
