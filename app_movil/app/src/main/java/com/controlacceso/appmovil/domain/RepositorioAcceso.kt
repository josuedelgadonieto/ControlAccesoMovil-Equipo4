package com.controlacceso.appmovil.domain

import java.util.UUID

/**
 * Resultado tipado de operaciones de red para manejo controlado de errores (C4, C5).
 */
sealed class ResultadoOperacion<out T> {
    data class Exito<T>(val datos: T) : ResultadoOperacion<T>()

    /** 401: token ausente, inválido o vencido. La UI debe volver a identificación. */
    data class SesionInvalida(val mensaje: String) : ResultadoOperacion<Nothing>()

    /** 403, 409, 422: el servidor rechazó la petición de forma controlada. */
    data class RechazoControlado(val codigoHttp: Int, val mensaje: String) : ResultadoOperacion<Nothing>()

    /** 429: se respeta el encabezado Retry-After antes de volver a consultar. */
    data class LimiteExcedido(val esperarSegundos: Long) : ResultadoOperacion<Nothing>()

    /** 503, IOException, SSLException o respuesta con estado desconocido. */
    data class FalloTecnico(
        val mensaje: String,
        val reintentable: Boolean = false
    ) : ResultadoOperacion<Nothing>()
}

/**
 * Contrato Orientado a Objetos (C6) entre el ViewModel y la capa de comunicación en red.
 * Permite desacoplar la UI de Retrofit y ejecutar pruebas unitarias JUnit sin dependencias físicas.
 *
 * Sobre el parámetro `puerta`: el cliente nunca decide permisos. La puerta solo indica
 * a qué destino se dirige la petición, y su uso exacto depende de la topología que se
 * acuerde con los Equipos 2 y 3 (issue #2, documentacion/contrato_integracion_propuesto.md):
 *  - Alternativa A (servidor central): se envía como parámetro `door`.
 *  - Alternativa B (un nodo por puerta): selecciona el host del nodo correspondiente.
 * Por eso `consultarSolicitud` también la recibe: con la Alternativa B la solicitud solo
 * existe en el nodo al que se envió.
 */
interface RepositorioAcceso {
    suspend fun iniciarSesion(
        identificador: String,
        clave: String,
        clavePublicaBiometrica: String? = null
    ): ResultadoOperacion<SesionMovil>

    suspend fun solicitarRetoBiometrico(credencialId: String): ResultadoOperacion<String>

    suspend fun iniciarSesionBiometrica(
        reto: String,
        firma: String
    ): ResultadoOperacion<SesionMovil>

    suspend fun cerrarSesion(sesion: SesionMovil): ResultadoOperacion<Unit>

    /**
     * Devuelve [ResultadoOperacion] (no solo [EstadoPresencia]) para que el ViewModel
     * distinga una sesión vencida (401) o un límite de peticiones (429) de un PIR inactivo,
     * igual que lo hacía AppNavigation.kt en la app original.
     */
    suspend fun consultarPresencia(
        sesion: SesionMovil,
        puerta: PuertaAcceso
    ): ResultadoOperacion<EstadoPresencia>

    suspend fun enviarSolicitud(
        sesion: SesionMovil,
        solicitudId: UUID,
        puerta: PuertaAcceso
    ): ResultadoOperacion<SolicitudAcceso>

    suspend fun consultarSolicitud(
        sesion: SesionMovil,
        solicitudId: UUID,
        puerta: PuertaAcceso
    ): ResultadoOperacion<SolicitudAcceso>
}
