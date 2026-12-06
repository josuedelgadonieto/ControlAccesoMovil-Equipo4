package com.controlacceso.appmovil.data

import com.controlacceso.appmovil.domain.EstadoPresencia
import com.controlacceso.appmovil.domain.EstadoSolicitud
import com.controlacceso.appmovil.domain.PuertaAcceso
import com.controlacceso.appmovil.domain.RepositorioAcceso
import com.controlacceso.appmovil.domain.ResultadoAcceso
import com.controlacceso.appmovil.domain.ResultadoOperacion
import com.controlacceso.appmovil.domain.SesionMovil
import com.controlacceso.appmovil.domain.SolicitudAcceso
import com.controlacceso.appmovil.domain.UsuarioIdentificado
import com.google.gson.Gson
import retrofit2.Response
import java.io.IOException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException

/**
 * Implementación remota de [RepositorioAcceso] sobre Retrofit/OkHttp (C4, C6).
 * Traduce códigos HTTP, respuestas JSON y excepciones de red al dominio tipado,
 * sin contener catálogos locales ni lógica de permisos.
 */
class RepositorioAccesoRemoto(
    private val servicioAutenticacion: ApiService,
    private val servicioPorPuerta: (PuertaAcceso) -> ApiService,
    private val enviarPuertaEnPeticion: Boolean,
    private val gson: Gson = Gson()
) : RepositorioAcceso {

    override suspend fun iniciarSesion(
        identificador: String,
        clave: String,
        clavePublicaBiometrica: String?
    ): ResultadoOperacion<SesionMovil> = ejecutarSeguro(reintentableEnIo = false) {
        val respuesta = servicioAutenticacion.login(
            LoginRequest(
                identificador = identificador,
                clave = clave,
                biometricPublicKey = clavePublicaBiometrica
            )
        )
        when (respuesta.code()) {
            200 -> {
                val cuerpo = respuesta.body()
                if (cuerpo == null || cuerpo.token.isBlank()) {
                    ResultadoOperacion.FalloTecnico(
                        "El servidor devolvió una sesión incompleta.",
                        reintentable = false
                    )
                } else if (clavePublicaBiometrica != null && cuerpo.biometricCredentialId.isNullOrBlank()) {
                    ResultadoOperacion.FalloTecnico(
                        "El servidor no confirmó el vínculo biométrico.",
                        reintentable = false
                    )
                } else {
                    val usuario = runCatching { UsuarioIdentificado(identificador.trim()) }.getOrNull()
                    ResultadoOperacion.Exito(
                        SesionMovil(
                            token = cuerpo.token,
                            expiraIso = cuerpo.expira,
                            usuario = usuario,
                            credencialBiometricaId = cuerpo.biometricCredentialId
                        )
                    )
                }
            }
            401 -> ResultadoOperacion.SesionInvalida(
                leerError(respuesta) ?: "Identificador o clave incorrectos."
            )
            422 -> ResultadoOperacion.RechazoControlado(
                422,
                leerError(respuesta) ?: "Datos de inicio de sesión inválidos."
            )
            429 -> ResultadoOperacion.LimiteExcedido(leerRetryAfter(respuesta))
            else -> ResultadoOperacion.FalloTecnico(
                leerError(respuesta) ?: "Servicio de autenticación no disponible.",
                reintentable = false
            )
        }
    }

    override suspend fun solicitarRetoBiometrico(
        credencialId: String
    ): ResultadoOperacion<String> = ejecutarSeguro(reintentableEnIo = false) {
        val respuesta = servicioAutenticacion.createBiometricChallenge(
            BiometricChallengeRequest(credentialId = credencialId)
        )
        when (respuesta.code()) {
            200 -> {
                val reto = respuesta.body()?.challenge
                if (reto.isNullOrBlank()) {
                    ResultadoOperacion.FalloTecnico(
                        "El servidor no devolvió un reto biométrico válido.",
                        reintentable = false
                    )
                } else {
                    ResultadoOperacion.Exito(reto)
                }
            }
            422 -> ResultadoOperacion.RechazoControlado(
                422,
                leerError(respuesta) ?: "Credencial biométrica inválida."
            )
            429 -> ResultadoOperacion.LimiteExcedido(leerRetryAfter(respuesta))
            else -> ResultadoOperacion.FalloTecnico(
                leerError(respuesta) ?: "El servicio biométrico no está disponible.",
                reintentable = false
            )
        }
    }

    override suspend fun iniciarSesionBiometrica(
        reto: String,
        firma: String
    ): ResultadoOperacion<SesionMovil> = ejecutarSeguro(reintentableEnIo = false) {
        val respuesta = servicioAutenticacion.loginBiometrically(
            BiometricSessionRequest(challenge = reto, signature = firma)
        )
        when (respuesta.code()) {
            200 -> {
                val cuerpo = respuesta.body()
                if (cuerpo == null || cuerpo.token.isBlank()) {
                    ResultadoOperacion.FalloTecnico(
                        "El servidor devolvió una sesión biométrica incompleta.",
                        reintentable = false
                    )
                } else {
                    ResultadoOperacion.Exito(
                        SesionMovil(
                            token = cuerpo.token,
                            expiraIso = cuerpo.expira
                        )
                    )
                }
            }
            401 -> ResultadoOperacion.SesionInvalida(
                leerError(respuesta) ?: "La credencial biométrica no es válida."
            )
            422 -> ResultadoOperacion.RechazoControlado(
                422,
                leerError(respuesta) ?: "Firma biométrica con formato inválido."
            )
            429 -> ResultadoOperacion.LimiteExcedido(leerRetryAfter(respuesta))
            else -> ResultadoOperacion.FalloTecnico(
                leerError(respuesta) ?: "El servicio biométrico no está disponible.",
                reintentable = false
            )
        }
    }

    override suspend fun cerrarSesion(
        sesion: SesionMovil
    ): ResultadoOperacion<Unit> = ejecutarSeguro(reintentableEnIo = false) {
        val respuesta = servicioAutenticacion.logout(sesion.encabezadoAutorizacion())
        when (respuesta.code()) {
            200, 204 -> ResultadoOperacion.Exito(Unit)
            401 -> ResultadoOperacion.SesionInvalida(
                leerError(respuesta) ?: "La sesión ya no estaba activa."
            )
            else -> ResultadoOperacion.FalloTecnico(
                leerError(respuesta) ?: "No se pudo cerrar la sesión en el servidor.",
                reintentable = false
            )
        }
    }

    override suspend fun consultarPresencia(
        sesion: SesionMovil,
        puerta: PuertaAcceso
    ): ResultadoOperacion<EstadoPresencia> = ejecutarSeguro(reintentableEnIo = true) {
        val puertaParam = if (enviarPuertaEnPeticion) puerta.codigoApi else null
        val respuesta = servicioPorPuerta(puerta).getPresence(
            bearerToken = sesion.encabezadoAutorizacion(),
            door = puertaParam
        )
        when (respuesta.code()) {
            200 -> {
                val cuerpo = respuesta.body()
                if (cuerpo == null) {
                    ResultadoOperacion.FalloTecnico(
                        "El sensor devolvió una respuesta vacía.",
                        reintentable = true
                    )
                } else {
                    val presencia = if (cuerpo.present) {
                        EstadoPresencia.Activa(puerta)
                    } else {
                        EstadoPresencia.Inactiva(puerta)
                    }
                    ResultadoOperacion.Exito(presencia)
                }
            }
            401 -> ResultadoOperacion.SesionInvalida(
                leerError(respuesta) ?: "La sesión venció."
            )
            422 -> ResultadoOperacion.RechazoControlado(
                422,
                leerError(respuesta) ?: "Parámetro de puerta inválido al consultar presencia."
            )
            429 -> ResultadoOperacion.LimiteExcedido(leerRetryAfter(respuesta))
            else -> ResultadoOperacion.FalloTecnico(
                leerError(respuesta) ?: "El sensor de presencia no está disponible.",
                reintentable = true
            )
        }
    }

    override suspend fun enviarSolicitud(
        sesion: SesionMovil,
        solicitudId: UUID,
        puerta: PuertaAcceso
    ): ResultadoOperacion<SolicitudAcceso> = ejecutarSeguro(reintentableEnIo = true) {
        val puertaCampo = if (enviarPuertaEnPeticion) puerta.codigoApi else null
        val respuesta = servicioPorPuerta(puerta).createAccessRequest(
            bearerToken = sesion.encabezadoAutorizacion(),
            request = AccessRequestCreate(
                requestId = solicitudId.toString(),
                door = puertaCampo
            )
        )
        when (respuesta.code()) {
            200, 202 -> {
                val cuerpo = respuesta.body()
                if (cuerpo == null) {
                    ResultadoOperacion.FalloTecnico(
                        "El servidor no confirmó el estado de la solicitud.",
                        reintentable = true
                    )
                } else {
                    mapearSolicitud(cuerpo, solicitudId, puerta)
                }
            }
            // En Retrofit, un 409 Conflict se entrega en errorBody(), no en body().
            409 -> {
                val cuerpoError = runCatching { respuesta.errorBody()?.string() }.getOrNull()
                val estadoExistente = cuerpoError?.let {
                    runCatching { gson.fromJson(it, AccessRequestStatus::class.java) }.getOrNull()
                }
                if (estadoExistente != null && !estadoExistente.state.isNullOrBlank()) {
                    mapearSolicitud(estadoExistente, solicitudId, puerta)
                } else {
                    ResultadoOperacion.Exito(
                        SolicitudAcceso(
                            id = solicitudId,
                            puerta = puerta,
                            estado = EstadoSolicitud.PENDIENTE
                        )
                    )
                }
            }
            401 -> ResultadoOperacion.SesionInvalida(
                leerError(respuesta) ?: "La sesión venció."
            )
            403, 422 -> ResultadoOperacion.RechazoControlado(
                respuesta.code(),
                leerError(respuesta) ?: "La solicitud fue rechazada por el servidor."
            )
            429 -> ResultadoOperacion.LimiteExcedido(leerRetryAfter(respuesta))
            else -> ResultadoOperacion.FalloTecnico(
                leerError(respuesta) ?: "El controlador no está disponible.",
                reintentable = true
            )
        }
    }

    override suspend fun consultarSolicitud(
        sesion: SesionMovil,
        solicitudId: UUID,
        puerta: PuertaAcceso
    ): ResultadoOperacion<SolicitudAcceso> = ejecutarSeguro(reintentableEnIo = true) {
        val respuesta = servicioPorPuerta(puerta).getAccessRequestStatus(
            bearerToken = sesion.encabezadoAutorizacion(),
            requestId = solicitudId.toString()
        )
        when (respuesta.code()) {
            200 -> {
                val cuerpo = respuesta.body()
                if (cuerpo == null) {
                    ResultadoOperacion.FalloTecnico(
                        "El servidor devolvió un estado vacío.",
                        reintentable = false
                    )
                } else {
                    mapearSolicitud(cuerpo, solicitudId, puerta)
                }
            }
            401 -> ResultadoOperacion.SesionInvalida(
                leerError(respuesta) ?: "La sesión venció."
            )
            403, 404, 422 -> ResultadoOperacion.RechazoControlado(
                respuesta.code(),
                leerError(respuesta) ?: "No fue posible consultar la solicitud."
            )
            429 -> ResultadoOperacion.LimiteExcedido(leerRetryAfter(respuesta))
            else -> ResultadoOperacion.FalloTecnico(
                leerError(respuesta) ?: "El controlador no está disponible.",
                reintentable = false
            )
        }
    }

    private fun mapearSolicitud(
        dto: AccessRequestStatus,
        solicitudId: UUID,
        puerta: PuertaAcceso
    ): ResultadoOperacion<SolicitudAcceso> {
        val estado = EstadoSolicitud.desdeCodigo(dto.state)
            ?: return ResultadoOperacion.FalloTecnico(
                "El servidor devolvió un estado desconocido: ${dto.state}",
                reintentable = false
            )
        val resultado = dto.result?.let { ResultadoAcceso.desdeCodigo(it) }
        return ResultadoOperacion.Exito(
            SolicitudAcceso(
                id = solicitudId,
                puerta = puerta,
                estado = estado,
                resultado = resultado
            )
        )
    }

    private suspend fun <T> ejecutarSeguro(
        reintentableEnIo: Boolean,
        bloque: suspend () -> ResultadoOperacion<T>
    ): ResultadoOperacion<T> = try {
        bloque()
    } catch (_: UnknownHostException) {
        ResultadoOperacion.FalloTecnico(
            "No se encontró el servidor en la red local.",
            reintentable = reintentableEnIo
        )
    } catch (_: SSLException) {
        ResultadoOperacion.FalloTecnico(
            "No se pudo verificar la conexión HTTPS con el servidor.",
            reintentable = false
        )
    } catch (_: IOException) {
        ResultadoOperacion.FalloTecnico(
            "No se pudo conectar con el servidor.",
            reintentable = reintentableEnIo
        )
    }

    private fun leerError(respuesta: Response<*>): String? {
        val raw = runCatching { respuesta.errorBody()?.string() }.getOrNull() ?: return null
        return runCatching { gson.fromJson(raw, ErrorResponse::class.java)?.error }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun leerRetryAfter(respuesta: Response<*>): Long =
        respuesta.headers()["Retry-After"]?.toLongOrNull()?.coerceIn(1L, 60L) ?: 1L

    companion object {
        fun desdeTopologia(
            topologia: TopologiaRed,
            crearServicio: (String) -> ApiService = ApiClient::crearServicio
        ): RepositorioAccesoRemoto = when (topologia) {
            is TopologiaRed.ServidorCentral -> {
                val servicio = crearServicio(topologia.urlNormalizada)
                RepositorioAccesoRemoto(
                    servicioAutenticacion = servicio,
                    servicioPorPuerta = { servicio },
                    enviarPuertaEnPeticion = true
                )
            }
            is TopologiaRed.NodosPorPuerta -> {
                val serviciosPorUrl = mutableMapOf<String, ApiService>()
                fun obtenerOpciones(url: String): ApiService =
                    serviciosPorUrl.getOrPut(url) { crearServicio(url) }

                val servicioAuth = obtenerOpciones(topologia.urlAutenticacionNormalizada)
                val servicioExterior = obtenerOpciones(topologia.urlExteriorNormalizada)
                val servicioInterior = obtenerOpciones(topologia.urlInteriorNormalizada)
                RepositorioAccesoRemoto(
                    servicioAutenticacion = servicioAuth,
                    servicioPorPuerta = { puerta ->
                        when (puerta) {
                            PuertaAcceso.EXTERIOR -> servicioExterior
                            PuertaAcceso.INTERIOR -> servicioInterior
                        }
                    },
                    enviarPuertaEnPeticion = false
                )
            }
        }
    }
}
