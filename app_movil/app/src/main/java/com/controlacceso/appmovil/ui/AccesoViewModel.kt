package com.controlacceso.appmovil.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.controlacceso.appmovil.domain.EstadoPresencia
import com.controlacceso.appmovil.domain.EstadoSolicitud
import com.controlacceso.appmovil.domain.PuertaAcceso
import com.controlacceso.appmovil.domain.RepositorioAcceso
import com.controlacceso.appmovil.domain.ResultadoAcceso
import com.controlacceso.appmovil.domain.ResultadoOperacion
import com.controlacceso.appmovil.domain.SesionMovil
import com.controlacceso.appmovil.domain.SolicitudAcceso
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Pantalla que la navegación debe mostrar (C2: identificación → solicitud → resultado). */
enum class PantallaAcceso { IDENTIFICACION, SOLICITUD, RESULTADO }

/**
 * Estado inmutable que observa la interfaz. La app solo muestra lo que el sistema decide:
 * [resultadoFinal] siempre proviene del sistema (decisión del servidor o resultado físico del
 * nodo, como el interbloqueo), salvo [ResultadoAcceso.ERROR_SISTEMA], que la app usa para fallas
 * técnicas y nunca como "acceso denegado". [ResultadoAcceso.mensaje] da el texto a mostrar.
 */
data class EstadoUiAcceso(
    val pantalla: PantallaAcceso = PantallaAcceso.IDENTIFICACION,
    val sesion: SesionMovil? = null,
    val puertaSeleccionada: PuertaAcceso = PuertaAcceso.EXTERIOR,
    val presencia: EstadoPresencia? = null,
    val procesando: Boolean = false,
    val solicitud: SolicitudAcceso? = null,
    val resultadoFinal: ResultadoAcceso? = null,
    val mensaje: String? = null,
    val puedeReconsultar: Boolean = false
) {
    /** El botón de solicitud solo se habilita con presencia PIR activa en la puerta elegida (C3). */
    val puedeSolicitarAcceso: Boolean
        get() = pantalla == PantallaAcceso.SOLICITUD && !procesando &&
            presencia?.let { it.puerta == puertaSeleccionada && it.permiteSolicitarAcceso() } == true

    val solicitudExpirada: Boolean
        get() = solicitud?.estado == EstadoSolicitud.EXPIRADA
}

/**
 * Coordina el flujo de acceso con coroutines (C2, C3, C6) sobre el contrato [RepositorioAcceso].
 * No conoce Retrofit ni la topología de red: eso lo resuelve la implementación del repositorio (#8).
 */
class AccesoViewModel(
    private val repositorio: RepositorioAcceso,
    private val intervaloPresenciaMs: Long = 1_000L,
    private val intervaloConsultaMs: Long = 1_000L,
    private val tiempoMaximoSolicitudMs: Long = 20_000L,
    private val generarIdSolicitud: () -> UUID = UUID::randomUUID
) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoUiAcceso())
    val estado: StateFlow<EstadoUiAcceso> = _estado.asStateFlow()

    private var trabajoPresencia: Job? = null
    private var trabajoSolicitud: Job? = null

    // ---------- Identificación ----------

    fun iniciarSesion(identificador: String, clave: String, clavePublicaBiometrica: String? = null) {
        if (_estado.value.procesando) return
        if (identificador.isBlank() || clave.isBlank()) {
            _estado.update { it.copy(mensaje = "Escribe tu identificador y tu clave.") }
            return
        }
        _estado.update { it.copy(procesando = true, mensaje = null) }
        viewModelScope.launch {
            procesarInicioSesion(
                repositorio.iniciarSesion(identificador.trim(), clave, clavePublicaBiometrica)
            )
        }
    }

    /**
     * [firmarReto] lo provee la interfaz: muestra BiometricPrompt y firma el reto con la llave
     * del Android Keystore. Devuelve null si el usuario cancela. La biometría nunca sale del teléfono.
     */
    fun iniciarSesionBiometrica(credencialId: String, firmarReto: suspend (String) -> String?) {
        if (_estado.value.procesando) return
        _estado.update { it.copy(procesando = true, mensaje = null) }
        viewModelScope.launch {
            when (val reto = repositorio.solicitarRetoBiometrico(credencialId)) {
                is ResultadoOperacion.Exito -> {
                    val firma = firmarReto(reto.datos)
                    if (firma == null) {
                        _estado.update { it.copy(procesando = false, mensaje = "Ingreso biométrico cancelado.") }
                    } else {
                        procesarInicioSesion(repositorio.iniciarSesionBiometrica(reto.datos, firma))
                    }
                }
                else -> procesarInicioSesion(reto.sinDatos())
            }
        }
    }

    private fun procesarInicioSesion(resultado: ResultadoOperacion<SesionMovil>) {
        when (resultado) {
            is ResultadoOperacion.Exito -> {
                _estado.update {
                    EstadoUiAcceso(
                        pantalla = PantallaAcceso.SOLICITUD,
                        sesion = resultado.datos,
                        puertaSeleccionada = it.puertaSeleccionada
                    )
                }
                iniciarSondeoPresencia()
            }
            is ResultadoOperacion.SesionInvalida,
            is ResultadoOperacion.RechazoControlado ->
                _estado.update { it.copy(procesando = false, mensaje = "Identificador o clave incorrectos.") }
            is ResultadoOperacion.LimiteExcedido ->
                _estado.update {
                    it.copy(procesando = false, mensaje = "Demasiados intentos. Espera ${resultado.esperarSegundos} segundos.")
                }
            is ResultadoOperacion.FalloTecnico ->
                _estado.update {
                    it.copy(procesando = false, mensaje = "No se pudo conectar con el sistema. Intenta otro método de acceso.")
                }
        }
    }

    // ---------- Selección de puerta y presencia PIR ----------

    fun seleccionarPuerta(puerta: PuertaAcceso) {
        val actual = _estado.value
        if (actual.puertaSeleccionada == puerta || actual.procesando) return
        _estado.update { it.copy(puertaSeleccionada = puerta, presencia = null, mensaje = null) }
        if (actual.pantalla == PantallaAcceso.SOLICITUD) iniciarSondeoPresencia()
    }

    private fun iniciarSondeoPresencia() {
        trabajoPresencia?.cancel()
        trabajoPresencia = viewModelScope.launch {
            while (true) {
                val actual = _estado.value
                val sesion = actual.sesion ?: return@launch
                val puerta = actual.puertaSeleccionada
                var esperaMs = intervaloPresenciaMs
                when (val r = repositorio.consultarPresencia(sesion, puerta)) {
                    is ResultadoOperacion.Exito ->
                        _estado.update { if (it.puertaSeleccionada == puerta) it.copy(presencia = r.datos, mensaje = null) else it }
                    is ResultadoOperacion.SesionInvalida -> {
                        sesionVencida()
                        return@launch
                    }
                    is ResultadoOperacion.LimiteExcedido -> {
                        esperaMs = r.esperarSegundos.coerceIn(1L, 60L) * 1_000L
                        _estado.update { it.copy(mensaje = "Esperando para volver a consultar el sensor.") }
                    }
                    is ResultadoOperacion.FalloTecnico ->
                        _estado.update {
                            it.copy(
                                presencia = EstadoPresencia.Desconocida(puerta, r.mensaje),
                                mensaje = "El sensor de ${puerta.etiqueta.lowercase()} no está disponible."
                            )
                        }
                    is ResultadoOperacion.RechazoControlado ->
                        _estado.update {
                            it.copy(presencia = EstadoPresencia.Desconocida(puerta, r.mensaje), mensaje = r.mensaje)
                        }
                }
                delay(esperaMs)
            }
        }
    }

    // ---------- Solicitud de acceso ----------

    fun solicitarAcceso() {
        val actual = _estado.value
        val sesion = actual.sesion
        if (!actual.puedeSolicitarAcceso || sesion == null) return
        trabajoPresencia?.cancel()
        val solicitud = SolicitudAcceso(id = generarIdSolicitud(), puerta = actual.puertaSeleccionada)
        _estado.update {
            it.copy(
                pantalla = PantallaAcceso.RESULTADO, procesando = true, solicitud = solicitud,
                resultadoFinal = null, mensaje = "Enviando solicitud…", puedeReconsultar = false
            )
        }
        trabajoSolicitud = viewModelScope.launch {
            when (val envio = repositorio.enviarSolicitud(sesion, solicitud.id, solicitud.puerta)) {
                is ResultadoOperacion.Exito -> {
                    _estado.update { it.copy(solicitud = envio.datos) }
                    if (envio.datos.estaFinalizada()) finalizar(envio.datos) else seguirSolicitud(sesion, envio.datos)
                }
                is ResultadoOperacion.SesionInvalida -> sesionVencida()
                is ResultadoOperacion.LimiteExcedido ->
                    fallaTecnica("Demasiadas solicitudes. Espera ${envio.esperarSegundos} segundos.", reconsultar = false)
                is ResultadoOperacion.RechazoControlado ->
                    fallaTecnica("El sistema no aceptó la solicitud: ${envio.mensaje}", reconsultar = false)
                is ResultadoOperacion.FalloTecnico ->
                    // Con el mismo UUID, reconsultar nunca duplica el acceso (idempotencia).
                    fallaTecnica("El controlador no está disponible. Intenta otro método de acceso.", reconsultar = true)
            }
        }
    }

    /** Vuelve a consultar la MISMA solicitud (mismo UUID) tras una falla técnica o tiempo agotado. */
    fun reconsultarSolicitud() {
        val actual = _estado.value
        val sesion = actual.sesion ?: return
        val solicitud = actual.solicitud ?: return
        if (!actual.puedeReconsultar || actual.procesando) return
        _estado.update { it.copy(procesando = true, puedeReconsultar = false, mensaje = "Consultando…") }
        trabajoSolicitud = viewModelScope.launch { seguirSolicitud(sesion, solicitud) }
    }

    private suspend fun seguirSolicitud(sesion: SesionMovil, solicitud: SolicitudAcceso) {
        var terminado = false
        withTimeoutOrNull(tiempoMaximoSolicitudMs) {
            while (true) {
                var esperaMs = intervaloConsultaMs
                when (val r = repositorio.consultarSolicitud(sesion, solicitud.id, solicitud.puerta)) {
                    is ResultadoOperacion.Exito -> {
                        _estado.update { it.copy(solicitud = r.datos) }
                        if (r.datos.estaFinalizada()) {
                            finalizar(r.datos)
                            terminado = true
                            return@withTimeoutOrNull
                        }
                        _estado.update {
                            it.copy(
                                mensaje = if (r.datos.estado == EstadoSolicitud.OCUPADA) {
                                    "El controlador está ocupado. Tu solicitud sigue en cola."
                                } else {
                                    "Procesando…"
                                }
                            )
                        }
                    }
                    is ResultadoOperacion.SesionInvalida -> {
                        sesionVencida()
                        terminado = true
                        return@withTimeoutOrNull
                    }
                    is ResultadoOperacion.LimiteExcedido -> {
                        esperaMs = r.esperarSegundos.coerceIn(1L, 60L) * 1_000L
                        _estado.update { it.copy(mensaje = "Esperando para volver a consultar el estado.") }
                    }
                    is ResultadoOperacion.RechazoControlado -> {
                        fallaTecnica("Esta sesión no puede consultar la solicitud.", reconsultar = false)
                        terminado = true
                        return@withTimeoutOrNull
                    }
                    is ResultadoOperacion.FalloTecnico -> if (!r.reintentable) {
                        fallaTecnica("El controlador no está disponible. Intenta otro método de acceso.", reconsultar = true)
                        terminado = true
                        return@withTimeoutOrNull
                    }
                }
                delay(esperaMs)
            }
        }
        if (!terminado) {
            fallaTecnica("Aún no se pudo confirmar el resultado. Consulta el estado de la misma solicitud.", reconsultar = true)
        }
    }

    private fun finalizar(solicitud: SolicitudAcceso) {
        _estado.update {
            it.copy(
                procesando = false,
                solicitud = solicitud,
                // "complete" sin dictamen reconocible se trata como falla técnica, nunca como rechazo.
                resultadoFinal = if (solicitud.estado == EstadoSolicitud.COMPLETADA) {
                    solicitud.resultado ?: ResultadoAcceso.ERROR_SISTEMA
                } else {
                    null
                },
                mensaje = if (solicitud.estado == EstadoSolicitud.EXPIRADA) {
                    "La solicitud expiró sin respuesta. Puedes intentarlo de nuevo."
                } else {
                    null
                },
                puedeReconsultar = false
            )
        }
    }

    private fun fallaTecnica(mensaje: String, reconsultar: Boolean) {
        _estado.update {
            it.copy(
                procesando = false,
                resultadoFinal = ResultadoAcceso.ERROR_SISTEMA,
                mensaje = mensaje,
                puedeReconsultar = reconsultar
            )
        }
    }

    private fun sesionVencida() {
        detenerTrabajos()
        _estado.update {
            EstadoUiAcceso(
                puertaSeleccionada = it.puertaSeleccionada,
                mensaje = "La sesión venció. Vuelve a iniciar sesión."
            )
        }
    }

    // ---------- Retorno a estado estable ----------

    /** Regresa al estado de espera: cancela consultas, limpia la sesión y la revoca en el servidor. */
    fun volverAEspera() {
        val sesion = _estado.value.sesion
        detenerTrabajos()
        _estado.value = EstadoUiAcceso()
        if (sesion != null) {
            viewModelScope.launch { repositorio.cerrarSesion(sesion) }
        }
    }

    private fun detenerTrabajos() {
        trabajoPresencia?.cancel()
        trabajoSolicitud?.cancel()
        trabajoPresencia = null
        trabajoSolicitud = null
    }

    companion object {
        /** Fábrica para `viewModel(factory = AccesoViewModel.fabrica(repositorio))` en Compose. */
        fun fabrica(repositorio: RepositorioAcceso): ViewModelProvider.Factory = viewModelFactory {
            initializer { AccesoViewModel(repositorio) }
        }
    }
}

/** Convierte un resultado sin éxito a otro tipo para reutilizar el mismo manejo de errores. */
private fun ResultadoOperacion<*>.sinDatos(): ResultadoOperacion<Nothing> = when (this) {
    is ResultadoOperacion.Exito -> error("sinDatos() solo aplica a resultados sin éxito")
    is ResultadoOperacion.SesionInvalida -> this
    is ResultadoOperacion.RechazoControlado -> this
    is ResultadoOperacion.LimiteExcedido -> this
    is ResultadoOperacion.FalloTecnico -> this
}
