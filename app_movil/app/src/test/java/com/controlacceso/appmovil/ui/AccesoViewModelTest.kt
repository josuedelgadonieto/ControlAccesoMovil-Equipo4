package com.controlacceso.appmovil.ui

import com.controlacceso.appmovil.domain.EstadoPresencia
import com.controlacceso.appmovil.domain.EstadoSolicitud
import com.controlacceso.appmovil.domain.PuertaAcceso
import com.controlacceso.appmovil.domain.RepositorioAcceso
import com.controlacceso.appmovil.domain.ResultadoAcceso
import com.controlacceso.appmovil.domain.ResultadoOperacion
import com.controlacceso.appmovil.domain.SesionMovil
import com.controlacceso.appmovil.domain.SolicitudAcceso
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val SESION = SesionMovil(token = "token-prueba", expiraIso = "2026-12-07T12:00:00Z")
private val ID_FIJO: UUID = UUID.fromString("7f1c2a4e-0b7d-4c5e-9f00-000000000001")

/** Repositorio en memoria: permite programar cada respuesta del sistema sin red ni Raspberry Pi. */
private class RepositorioFalso : RepositorioAcceso {
    var reloj: () -> Long = { 0L }
    var respuestaSesion: ResultadoOperacion<SesionMovil> = ResultadoOperacion.Exito(SESION)
    var respuestaReto: ResultadoOperacion<String> = ResultadoOperacion.Exito("reto-123")
    var presencia: (PuertaAcceso) -> ResultadoOperacion<EstadoPresencia> =
        { ResultadoOperacion.Exito(EstadoPresencia.Activa(it)) }
    var respuestaEnvio: (UUID, PuertaAcceso) -> ResultadoOperacion<SolicitudAcceso> =
        { id, puerta -> ResultadoOperacion.Exito(SolicitudAcceso(id, puerta)) }
    val respuestasConsulta = ArrayDeque<ResultadoOperacion<SolicitudAcceso>>()

    var llamadasSesion = 0
    var firmaRecibida: String? = null
    val puertasPresencia = mutableListOf<PuertaAcceso>()
    val enviadas = mutableListOf<Pair<UUID, PuertaAcceso>>()
    val consultadas = mutableListOf<Pair<UUID, PuertaAcceso>>()
    val tiemposConsulta = mutableListOf<Long>()
    var sesionesCerradas = 0

    override suspend fun iniciarSesion(identificador: String, clave: String, clavePublicaBiometrica: String?) =
        respuestaSesion.also { llamadasSesion++ }

    override suspend fun solicitarRetoBiometrico(credencialId: String) = respuestaReto

    override suspend fun iniciarSesionBiometrica(reto: String, firma: String): ResultadoOperacion<SesionMovil> {
        firmaRecibida = firma
        return respuestaSesion
    }

    override suspend fun cerrarSesion(sesion: SesionMovil): ResultadoOperacion<Unit> {
        sesionesCerradas++
        return ResultadoOperacion.Exito(Unit)
    }

    override suspend fun consultarPresencia(sesion: SesionMovil, puerta: PuertaAcceso) =
        presencia(puerta).also { puertasPresencia += puerta }

    override suspend fun enviarSolicitud(sesion: SesionMovil, solicitudId: UUID, puerta: PuertaAcceso) =
        respuestaEnvio(solicitudId, puerta).also { enviadas += solicitudId to puerta }

    override suspend fun consultarSolicitud(sesion: SesionMovil, solicitudId: UUID, puerta: PuertaAcceso):
        ResultadoOperacion<SolicitudAcceso> {
        consultadas += solicitudId to puerta
        tiemposConsulta += reloj()
        return respuestasConsulta.removeFirstOrNull()
            ?: ResultadoOperacion.Exito(SolicitudAcceso(solicitudId, puerta, EstadoSolicitud.PENDIENTE))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AccesoViewModelTest {

    private lateinit var repositorio: RepositorioFalso
    private lateinit var vm: AccesoViewModel

    @Before
    fun preparar() {
        Dispatchers.setMain(StandardTestDispatcher())
        repositorio = RepositorioFalso()
        vm = AccesoViewModel(repositorio, generarIdSolicitud = { ID_FIJO })
    }

    @After
    fun limpiar() {
        Dispatchers.resetMain()
    }

    /**
     * El sondeo de presencia es un ciclo infinito en viewModelScope. Se cancela al final de
     * cada prueba (volverAEspera) para que runTest no quede esperando tareas pendientes.
     */
    private fun prueba(cuerpo: suspend TestScope.() -> Unit) = runTest(timeout = 10.seconds) {
        try {
            cuerpo()
        } finally {
            vm.volverAEspera()
            runCurrent()
        }
    }

    private fun TestScope.avanzar(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun TestScope.entrarConPresencia(puerta: PuertaAcceso = PuertaAcceso.EXTERIOR) {
        repositorio.reloj = { testScheduler.currentTime }
        vm.seleccionarPuerta(puerta)
        vm.iniciarSesion("1112", "112233")
        runCurrent()
    }

    private fun completa(resultado: ResultadoAcceso, puerta: PuertaAcceso = PuertaAcceso.EXTERIOR) =
        ResultadoOperacion.Exito(SolicitudAcceso(ID_FIJO, puerta, EstadoSolicitud.COMPLETADA, resultado))

    // ---------- Identificación ----------

    @Test
    fun `inicio de sesion exitoso pasa a solicitud y consulta el PIR de la puerta elegida`() = prueba {
        entrarConPresencia(PuertaAcceso.INTERIOR)

        val estado = vm.estado.value
        assertEquals(PantallaAcceso.SOLICITUD, estado.pantalla)
        assertEquals(SESION, estado.sesion)
        assertEquals(listOf(PuertaAcceso.INTERIOR), repositorio.puertasPresencia)
        assertTrue(estado.puedeSolicitarAcceso)
    }

    @Test
    fun `datos vacios no llaman al servidor`() = prueba {
        vm.iniciarSesion("  ", "")
        runCurrent()

        assertEquals(0, repositorio.llamadasSesion)
        assertEquals(PantallaAcceso.IDENTIFICACION, vm.estado.value.pantalla)
        assertEquals("Escribe tu identificador y tu clave.", vm.estado.value.mensaje)
    }

    @Test
    fun `clave incorrecta se queda en identificacion`() = prueba {
        repositorio.respuestaSesion = ResultadoOperacion.RechazoControlado(401, "credenciales")
        vm.iniciarSesion("1112", "000000")
        runCurrent()

        val estado = vm.estado.value
        assertEquals(PantallaAcceso.IDENTIFICACION, estado.pantalla)
        assertNull(estado.sesion)
        assertFalse(estado.procesando)
        assertEquals("Identificador o clave incorrectos.", estado.mensaje)
    }

    @Test
    fun `falla de red al iniciar sesion no se confunde con clave incorrecta`() = prueba {
        repositorio.respuestaSesion = ResultadoOperacion.FalloTecnico("timeout", reintentable = true)
        vm.iniciarSesion("1112", "112233")
        runCurrent()

        assertTrue(vm.estado.value.mensaje!!.startsWith("No se pudo conectar"))
    }

    @Test
    fun `biometria firma el reto y abre sesion`() = prueba {
        vm.iniciarSesionBiometrica("cred-1") { reto -> "firma-de-$reto" }
        runCurrent()

        assertEquals("firma-de-reto-123", repositorio.firmaRecibida)
        assertEquals(PantallaAcceso.SOLICITUD, vm.estado.value.pantalla)
    }

    @Test
    fun `biometria cancelada no abre sesion`() = prueba {
        vm.iniciarSesionBiometrica("cred-1") { null }
        runCurrent()

        assertNull(repositorio.firmaRecibida)
        assertEquals(PantallaAcceso.IDENTIFICACION, vm.estado.value.pantalla)
        assertEquals("Ingreso biométrico cancelado.", vm.estado.value.mensaje)
    }

    // ---------- Presencia y puerta ----------

    @Test
    fun `sin presencia en el PIR no se puede solicitar acceso`() = prueba {
        repositorio.presencia = { ResultadoOperacion.Exito(EstadoPresencia.Inactiva(it)) }
        entrarConPresencia()

        assertFalse(vm.estado.value.puedeSolicitarAcceso)
        vm.solicitarAcceso()
        runCurrent()
        assertTrue(repositorio.enviadas.isEmpty())
        assertEquals(PantallaAcceso.SOLICITUD, vm.estado.value.pantalla)
    }

    @Test
    fun `cambiar de puerta consulta el PIR de la nueva puerta`() = prueba {
        entrarConPresencia(PuertaAcceso.EXTERIOR)

        vm.seleccionarPuerta(PuertaAcceso.INTERIOR)
        assertNull("La presencia de la puerta anterior no debe habilitar la nueva", vm.estado.value.presencia)
        assertFalse(vm.estado.value.puedeSolicitarAcceso)

        runCurrent()
        assertEquals(PuertaAcceso.INTERIOR, repositorio.puertasPresencia.last())
        assertEquals(PuertaAcceso.INTERIOR, vm.estado.value.presencia?.puerta)
        assertTrue(vm.estado.value.puedeSolicitarAcceso)
    }

    @Test
    fun `el sondeo de presencia se repite cada segundo`() = prueba {
        entrarConPresencia()
        avanzar(3_000)

        assertEquals(4, repositorio.puertasPresencia.size)
    }

    @Test
    fun `sesion vencida durante el sondeo regresa a identificacion`() = prueba {
        repositorio.presencia = { ResultadoOperacion.SesionInvalida("401") }
        entrarConPresencia()

        val estado = vm.estado.value
        assertEquals(PantallaAcceso.IDENTIFICACION, estado.pantalla)
        assertNull(estado.sesion)
        assertEquals("La sesión venció. Vuelve a iniciar sesión.", estado.mensaje)
    }

    @Test
    fun `PIR no disponible muestra presencia desconocida`() = prueba {
        repositorio.presencia = { ResultadoOperacion.FalloTecnico("503") }
        entrarConPresencia()

        assertTrue(vm.estado.value.presencia is EstadoPresencia.Desconocida)
        assertFalse(vm.estado.value.puedeSolicitarAcceso)
    }

    // ---------- Solicitud y resultado ----------

    @Test
    fun `flujo autorizado usa el mismo UUID y la misma puerta en envio y consultas`() = prueba {
        repositorio.respuestasConsulta.addLast(
            ResultadoOperacion.Exito(SolicitudAcceso(ID_FIJO, PuertaAcceso.INTERIOR, EstadoSolicitud.OCUPADA))
        )
        repositorio.respuestasConsulta.addLast(completa(ResultadoAcceso.AUTORIZADO, PuertaAcceso.INTERIOR))
        entrarConPresencia(PuertaAcceso.INTERIOR)

        vm.solicitarAcceso()
        runCurrent()
        assertEquals(PantallaAcceso.RESULTADO, vm.estado.value.pantalla)
        assertEquals("El controlador está ocupado. Tu solicitud sigue en cola.", vm.estado.value.mensaje)

        avanzar(1_000)
        val estado = vm.estado.value
        assertEquals(ResultadoAcceso.AUTORIZADO, estado.resultadoFinal)
        assertFalse(estado.procesando)
        assertEquals(listOf(ID_FIJO to PuertaAcceso.INTERIOR), repositorio.enviadas)
        assertTrue(repositorio.consultadas.all { it == ID_FIJO to PuertaAcceso.INTERIOR })
    }

    @Test
    fun `al solicitar acceso se detiene el sondeo de presencia`() = prueba {
        repositorio.respuestasConsulta.addLast(completa(ResultadoAcceso.AUTORIZADO))
        entrarConPresencia()
        vm.solicitarAcceso()
        runCurrent()
        val consultasPir = repositorio.puertasPresencia.size

        avanzar(5_000)
        assertEquals(consultasPir, repositorio.puertasPresencia.size)
    }

    @Test
    fun `dictamen sin_permiso del sistema se muestra tal cual`() = prueba {
        repositorio.respuestasConsulta.addLast(completa(ResultadoAcceso.SIN_PERMISO))
        entrarConPresencia()
        vm.solicitarAcceso()
        runCurrent()

        assertEquals(ResultadoAcceso.SIN_PERMISO, vm.estado.value.resultadoFinal)
    }

    @Test
    fun `interbloqueo del nodo se muestra como resultado fisico y no como falta de permiso`() = prueba {
        repositorio.respuestasConsulta.addLast(
            completa(ResultadoAcceso.BLOQUEADO_INTERBLOQUEO, PuertaAcceso.INTERIOR)
        )
        entrarConPresencia(PuertaAcceso.INTERIOR)
        vm.solicitarAcceso()
        runCurrent()

        val estado = vm.estado.value
        assertEquals(ResultadoAcceso.BLOQUEADO_INTERBLOQUEO, estado.resultadoFinal)
        assertTrue(estado.resultadoFinal!!.esResultadoFisico)
        assertFalse(estado.procesando)
        assertFalse(estado.puedeReconsultar)

        // Tras el bloqueo, la app vuelve a un estado estable y se puede intentar de nuevo.
        vm.volverAEspera()
        runCurrent()
        assertEquals(EstadoUiAcceso(), vm.estado.value)
        assertEquals(1, repositorio.sesionesCerradas)
    }

    @Test
    fun `completa sin dictamen se trata como falla tecnica y no como rechazo`() = prueba {
        repositorio.respuestasConsulta.addLast(
            ResultadoOperacion.Exito(SolicitudAcceso(ID_FIJO, PuertaAcceso.EXTERIOR, EstadoSolicitud.COMPLETADA, null))
        )
        entrarConPresencia()
        vm.solicitarAcceso()
        runCurrent()

        assertEquals(ResultadoAcceso.ERROR_SISTEMA, vm.estado.value.resultadoFinal)
    }

    @Test
    fun `falla tecnica al enviar es error_sistema y se reconsulta con el mismo UUID`() = prueba {
        repositorio.respuestaEnvio = { _, _ -> ResultadoOperacion.FalloTecnico("503") }
        entrarConPresencia()
        vm.solicitarAcceso()
        runCurrent()

        var estado = vm.estado.value
        assertEquals(ResultadoAcceso.ERROR_SISTEMA, estado.resultadoFinal)
        assertEquals("El controlador no está disponible. Intenta otro método de acceso.", estado.mensaje)
        assertTrue(estado.puedeReconsultar)

        repositorio.respuestasConsulta.addLast(completa(ResultadoAcceso.AUTORIZADO))
        vm.reconsultarSolicitud()
        runCurrent()

        estado = vm.estado.value
        assertEquals(ResultadoAcceso.AUTORIZADO, estado.resultadoFinal)
        assertEquals(1, repositorio.enviadas.size)
        assertEquals(ID_FIJO, repositorio.consultadas.single().first)
    }

    @Test
    fun `respeta Retry-After al consultar el estado`() = prueba {
        repositorio.respuestasConsulta.addLast(ResultadoOperacion.LimiteExcedido(esperarSegundos = 3))
        repositorio.respuestasConsulta.addLast(completa(ResultadoAcceso.AUTORIZADO))
        entrarConPresencia()
        vm.solicitarAcceso()
        runCurrent()

        avanzar(2_000)
        assertEquals(1, repositorio.consultadas.size)
        avanzar(1_000)
        assertEquals(2, repositorio.consultadas.size)
        assertEquals(3_000L, repositorio.tiemposConsulta[1] - repositorio.tiemposConsulta[0])
        assertEquals(ResultadoAcceso.AUTORIZADO, vm.estado.value.resultadoFinal)
    }

    @Test
    fun `falla de red reintentable sigue consultando sin mostrar error`() = prueba {
        repositorio.respuestasConsulta.addLast(ResultadoOperacion.FalloTecnico("IOException", reintentable = true))
        repositorio.respuestasConsulta.addLast(completa(ResultadoAcceso.NO_RECONOCIDO))
        entrarConPresencia()
        vm.solicitarAcceso()
        runCurrent()
        assertNull(vm.estado.value.resultadoFinal)

        avanzar(1_000)
        assertEquals(ResultadoAcceso.NO_RECONOCIDO, vm.estado.value.resultadoFinal)
    }

    @Test
    fun `tiempo agotado permite reconsultar la misma solicitud`() = prueba {
        entrarConPresencia()
        vm.solicitarAcceso()
        runCurrent()

        avanzar(20_000)
        val estado = vm.estado.value
        assertEquals(ResultadoAcceso.ERROR_SISTEMA, estado.resultadoFinal)
        assertTrue(estado.puedeReconsultar)
        assertFalse(estado.procesando)

        repositorio.respuestasConsulta.addLast(completa(ResultadoAcceso.AUTORIZADO))
        vm.reconsultarSolicitud()
        runCurrent()
        assertEquals(ResultadoAcceso.AUTORIZADO, vm.estado.value.resultadoFinal)
        assertEquals(1, repositorio.enviadas.size)
        assertTrue(repositorio.consultadas.all { it.first == ID_FIJO })
    }

    @Test
    fun `solicitud expirada se informa sin dictamen`() = prueba {
        repositorio.respuestasConsulta.addLast(
            ResultadoOperacion.Exito(SolicitudAcceso(ID_FIJO, PuertaAcceso.EXTERIOR, EstadoSolicitud.EXPIRADA))
        )
        entrarConPresencia()
        vm.solicitarAcceso()
        runCurrent()

        val estado = vm.estado.value
        assertTrue(estado.solicitudExpirada)
        assertNull(estado.resultadoFinal)
        assertFalse(estado.procesando)
    }

    // ---------- Retorno a estado estable ----------

    @Test
    fun `volver a espera limpia el estado y cierra la sesion en el servidor`() = prueba {
        repositorio.respuestasConsulta.addLast(completa(ResultadoAcceso.AUTORIZADO))
        entrarConPresencia(PuertaAcceso.INTERIOR)
        vm.solicitarAcceso()
        runCurrent()

        vm.volverAEspera()
        runCurrent()
        assertEquals(EstadoUiAcceso(), vm.estado.value)
        assertEquals(1, repositorio.sesionesCerradas)

        val consultasPir = repositorio.puertasPresencia.size
        avanzar(5_000)
        assertEquals("Tras volver a espera no debe quedar ningún sondeo activo", consultasPir, repositorio.puertasPresencia.size)
    }
}
