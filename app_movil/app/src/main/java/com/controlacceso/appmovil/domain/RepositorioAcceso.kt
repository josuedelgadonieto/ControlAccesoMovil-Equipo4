package com.controlacceso.appmovil.domain

import java.util.UUID

/**
 * Resultado tipado de operaciones de red para manejo controlado de errores (C4, C5).
 */
sealed class ResultadoOperacion<out T> {
    data class Exito<T>(val datos: T) : ResultadoOperacion<T>()
    data class SesionInvalida(val mensaje: String) : ResultadoOperacion<Nothing>()
    data class RechazoControlado(val codigoHttp: Int, val mensaje: String) : ResultadoOperacion<Nothing>()
    data class LimiteExcedido(val esperarSegundos: Long) : ResultadoOperacion<Nothing>()
    data class FalloTecnico(
        val mensaje: String,
        val reintentable: Boolean = false
    ) : ResultadoOperacion<Nothing>()
}

/**
 * Contrato Orientado a Objetos (C6) entre el ViewModel y la capa de comunicación en red.
 * Permite desacoplar la UI de Retrofit y ejecutar pruebas unitarias JUnit sin dependencias físicas.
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

    suspend fun consultarPresencia(
        sesion: SesionMovil,
        puerta: PuertaAcceso
    ): EstadoPresencia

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
