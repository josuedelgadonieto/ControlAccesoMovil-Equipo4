package com.controlacceso.appmovil.domain

import java.util.UUID

/**
 * Transacción de solicitud de acceso dirigida a una puerta específica (Exterior o Interior).
 * Conserva el UUID de idempotencia para consultar su estado en caso de pérdida temporal de red.
 */
data class SolicitudAcceso(
    val id: UUID,
    val puerta: PuertaAcceso,
    val estado: EstadoSolicitud = EstadoSolicitud.PENDIENTE,
    val resultado: ResultadoAcceso? = null
) {
    fun estaFinalizada(): Boolean =
        estado == EstadoSolicitud.COMPLETADA || estado == EstadoSolicitud.EXPIRADA

    fun conActualizacion(
        nuevoEstado: EstadoSolicitud,
        nuevoResultado: ResultadoAcceso?
    ): SolicitudAcceso = copy(estado = nuevoEstado, resultado = nuevoResultado)
}
