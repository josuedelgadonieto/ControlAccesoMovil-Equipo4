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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val SESION_STUB = SesionMovil(token = "token-stub", expiraIso = "2026-12-07T12:00:00Z")
private val ID_STUB: UUID = UUID.fromString("5d0a9c1e-3b2f-4a6d-8e00-000000000005")

private const val MENSAJE_SESION_VENCIDA = "La sesión venció. Vuelve a iniciar sesión."
private const val MENSAJE_CONTROLADOR = "El controlador no está disponible. Intenta otro método de acceso."

/** Doble de [RepositorioAcceso]: cada respuesta del sistema se programa desde la prueba. */
private class StubRepositorioAcceso : RepositorioAcceso {
    var respuestaSesion: ResultadoOperacion<SesionMovil> = ResultadoOperacion.Exito(SESION_STUB)
    var respuestaReto: ResultadoOperacion<String> = ResultadoOperacion.Exito("reto-stub")
    var presencia: (PuertaAcceso) -> ResultadoOperacion<EstadoPresencia> =
        { ResultadoOperacion.Exito(EstadoPresencia.Activa(it)) }
    var respuestaEnvio: ResultadoOperacion<SolicitudAcceso>? = null
    val respuestasConsulta = ArrayDeque<ResultadoOperacion<SolicitudAcceso>>()

    var retoFirmado = false
    val puertasPresencia = mutableListOf<PuertaAcceso>()
    val enviadas = mutableListOf<UUID>()
    val consultadas = mutableListOf<UUID>()
    var sesionesCerradas = 0

    override suspend fun iniciarSesion(identificador: String, clave: String, clavePublicaBiometrica: String?) =
        respuestaSesion

    override suspend fun solicitarRetoBiometrico(credencialId: String) = respuestaReto

    override suspend fun iniciarSesionBiometrica(reto: String, firma: String): ResultadoOperacion<SesionMovil> {
        retoFirmado = true
        return respuestaSesion
    }

    override suspend fun cerrarSesion(sesion: SesionMovil): ResultadoOperacion<Unit> {
        sesionesCerradas++
        return ResultadoOperacion.Exito(Unit)
    }

    override suspend fun consultarPresencia(sesion: SesionMovil, puerta: PuertaAcceso) =
        presencia(puerta).also { puertasPresencia += puerta }

    override suspend fun enviarSolicitud(sesion: SesionMovil, solicitudId: UUID, puerta: PuertaAcceso):
        ResultadoOperacion<SolicitudAcceso> {
        enviadas += solicitudId
        return respuestaEnvio ?: ResultadoOperacion.Exito(SolicitudAcceso(solicitudId, puerta))
    }

    override suspend fun consultarSolicitud(sesion: SesionMovil, solicitudId: UUID, puerta: PuertaAcceso):
        ResultadoOperacion<SolicitudAcceso> {
        consultadas += solicitudId
        return respuestasConsulta.removeFirstOrNull()
            ?: ResultadoOperacion.Exito(SolicitudAcceso(solicitudId, puerta, EstadoSolicitud.PENDIENTE))
    }
}

/**
 * Complementa AccesoViewModelTest (#1) con los casos de #5: bloqueo por presencia en cada
 * puerta, cambio entre puertas y manejo controlado de IOException, 401, 403, 429 y 503,
 * siempre con retorno a un estado estable.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccesoViewModelErroresTest {

    private lateinit var repositorio: StubRepositorioAcceso
    private lateinit var vm: AccesoViewModel

    @Before
    fun preparar() {
        Dispatchers.setMain(StandardTestDispatcher())
        repositorio = StubRepositorioAcceso()
        vm = AccesoViewModel(repositorio, generarIdSolicitud = { ID_STUB })
    }

    @After
    fun limpiar() {
        Dispatchers.resetMain()
    }

    /** Cancela el sondeo infinito al terminar para que runTest no quede esperando. */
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

    private fun TestScope.entrar(puerta: PuertaAcceso = PuertaAcceso.EXTERIOR) {
        vm.seleccionarPuerta(puerta)
        vm.iniciarSesion("1112", "112233")
        runCurrent()
    }

    private fun TestScope.entrarYSolicitar(puerta: PuertaAcceso = PuertaAcceso.EXTERIOR) {
        entrar(puerta)
        vm.solicitarAcceso()
        runCurrent()
    }

    private fun assertRegresoAIdentificacion() {
        val estado = vm.estado.value
        assertEquals(PantallaAcceso.IDENTIFICACION, estado.pantalla)
        assertNull(estado.sesion)
        assertNull(estado.solicitud)
        assertFalse(estado.procesando)
        assertEquals(MENSAJE_SESION_VENCIDA, estado.mensaje)
    }

    // ---------- Presencia PIR por puerta (C3) ----------

    @Test
    fun `cada puerta se habilita solo con su propio PIR`() = prueba {
        repositorio.presencia = { puerta ->
            ResultadoOperacion.Exito(
                if (puerta == PuertaAcceso.EXTERIOR) EstadoPresencia.Activa(puerta) else EstadoPresencia.Inactiva(puerta)
            )
        }
        entrar(PuertaAcceso.EXTERIOR)
        assertTrue(vm.estado.value.puedeSolicitarAcceso)

        vm.seleccionarPuerta(PuertaAcceso.INTERIOR)
        runCurrent()
        assertEquals(EstadoPresencia.Inactiva(PuertaAcceso.INTERIOR), vm.estado.value.presencia)
        assertFalse(vm.estado.value.puedeSolicitarAcceso)

        vm.solicitarAcceso()
        runCurrent()
        assertTrue(repositorio.enviadas.isEmpty())

        vm.seleccionarPuerta(PuertaAcceso.EXTERIOR)
        runCurrent()
        assertTrue(vm.estado.value.puedeSolicitarAcceso)
    }

    @Test
    fun `seleccionar puerta antes de iniciar sesion no consulta el PIR`() = prueba {
        vm.seleccionarPuerta(PuertaAcceso.INTERIOR)
        runCurrent()

        assertEquals(PuertaAcceso.INTERIOR, vm.estado.value.puertaSeleccionada)
        assertTrue(repositorio.puertasPresencia.isEmpty())
    }

    @Test
    fun `seleccionar la misma puerta no reinicia el sondeo`() = prueba {
        entrar(PuertaAcceso.EXTERIOR)
        val consultas = repositorio.puertasPresencia.size

        vm.seleccionarPuerta(PuertaAcceso.EXTERIOR)
        runCurrent()
        assertEquals(consultas, repositorio.puertasPresencia.size)
    }

    @Test
    fun `no se puede cambiar de puerta mientras se procesa la solicitud`() = prueba {
        entrarYSolicitar(PuertaAcceso.EXTERIOR)
        assertTrue(vm.estado.value.procesando)

        vm.seleccionarPuerta(PuertaAcceso.INTERIOR)
        assertEquals(PuertaAcceso.EXTERIOR, vm.estado.value.puertaSeleccionada)
    }

    @Test
    fun `rechazo controlado del PIR deja la presencia desconocida`() = prueba {
        repositorio.presencia = { ResultadoOperacion.RechazoControlado(403, "Puerta no disponible") }
        entrar()

        val estado = vm.estado.value
        assertTrue(estado.presencia is EstadoPresencia.Desconocida)
        assertEquals("Puerta no disponible", estado.mensaje)
        assertFalse(estado.puedeSolicitarAcceso)
    }

    @Test
    fun `429 en el PIR respeta Retry-After antes de volver a consultar`() = prueba {
        var llamadas = 0
        repositorio.presencia = { puerta ->
            if (llamadas++ == 0) {
                ResultadoOperacion.LimiteExcedido(esperarSegundos = 5)
            } else {
                ResultadoOperacion.Exito(EstadoPresencia.Activa(puerta))
            }
        }
        entrar()
        assertEquals("Esperando para volver a consultar el sensor.", vm.estado.value.mensaje)
        assertFalse(vm.estado.value.puedeSolicitarAcceso)

        avanzar(4_000)
        assertEquals(1, repositorio.puertasPresencia.size)
        avanzar(1_000)
        assertEquals(2, repositorio.puertasPresencia.size)
        assertTrue(vm.estado.value.puedeSolicitarAcceso)
        assertNull(vm.estado.value.mensaje)
    }

    @Test
    fun `sesion vencida en el PIR no deja ningun sondeo activo`() = prueba {
        repositorio.presencia = { ResultadoOperacion.SesionInvalida("401") }
        entrar(PuertaAcceso.INTERIOR)
        assertRegresoAIdentificacion()
        assertEquals("La puerta elegida se conserva", PuertaAcceso.INTERIOR, vm.estado.value.puertaSeleccionada)

        avanzar(5_000)
        assertEquals(1, repositorio.puertasPresencia.size)
    }

    // ---------- Inicio de sesión ----------

    @Test
    fun `limite de intentos al iniciar sesion informa la espera`() = prueba {
        repositorio.respuestaSesion = ResultadoOperacion.LimiteExcedido(esperarSegundos = 30)
        vm.iniciarSesion("1112", "112233")
        runCurrent()

        assertEquals(PantallaAcceso.IDENTIFICACION, vm.estado.value.pantalla)
        assertEquals("Demasiados intentos. Espera 30 segundos.", vm.estado.value.mensaje)
        assertFalse(vm.estado.value.procesando)
    }

    @Test
    fun `falla de red al pedir el reto biometrico no pide firma ni abre sesion`() = prueba {
        repositorio.respuestaReto = ResultadoOperacion.FalloTecnico("IOException")
        var firmaSolicitada = false
        vm.iniciarSesionBiometrica("cred-1") { firmaSolicitada = true; "firma" }
        runCurrent()

        assertFalse(firmaSolicitada)
        assertFalse(repositorio.retoFirmado)
        assertEquals(PantallaAcceso.IDENTIFICACION, vm.estado.value.pantalla)
        assertTrue(vm.estado.value.mensaje!!.startsWith("No se pudo conectar"))
    }

    // ---------- Envío de la solicitud (C4, C5) ----------

    @Test
    fun `401 al enviar la solicitud regresa a identificacion`() = prueba {
        repositorio.respuestaEnvio = ResultadoOperacion.SesionInvalida("401")
        entrarYSolicitar()

        assertRegresoAIdentificacion()
        assertTrue(repositorio.consultadas.isEmpty())
    }

    @Test
    fun `403 al enviar es falla controlada sin reconsulta`() = prueba {
        repositorio.respuestaEnvio = ResultadoOperacion.RechazoControlado(403, "sin presencia")
        entrarYSolicitar()

        val estado = vm.estado.value
        assertEquals(ResultadoAcceso.ERROR_SISTEMA, estado.resultadoFinal)
        assertEquals("El sistema no aceptó la solicitud: sin presencia", estado.mensaje)
        assertFalse(estado.puedeReconsultar)
        assertFalse(estado.procesando)
    }

    @Test
    fun `429 al enviar es falla tecnica sin reconsulta`() = prueba {
        repositorio.respuestaEnvio = ResultadoOperacion.LimiteExcedido(esperarSegundos = 7)
        entrarYSolicitar()

        val estado = vm.estado.value
        assertEquals(ResultadoAcceso.ERROR_SISTEMA, estado.resultadoFinal)
        assertEquals("Demasiadas solicitudes. Espera 7 segundos.", estado.mensaje)
        assertFalse(estado.puedeReconsultar)
    }

    // ---------- Seguimiento de la solicitud (C4, C5) ----------

    @Test
    fun `IOException al consultar el estado es error_sistema y nunca sin_permiso`() = prueba {
        repositorio.respuestasConsulta.addLast(ResultadoOperacion.FalloTecnico("IOException", reintentable = false))
        entrarYSolicitar()

        val estado = vm.estado.value
        assertEquals(ResultadoAcceso.ERROR_SISTEMA, estado.resultadoFinal)
        assertNotEquals(ResultadoAcceso.SIN_PERMISO, estado.resultadoFinal)
        assertEquals(MENSAJE_CONTROLADOR, estado.mensaje)
        assertTrue(estado.puedeReconsultar)
        assertFalse(estado.procesando)
    }

    @Test
    fun `503 al consultar el estado deja de consultar hasta que el usuario lo pida`() = prueba {
        repositorio.respuestasConsulta.addLast(ResultadoOperacion.FalloTecnico("503"))
        entrarYSolicitar()
        assertEquals(1, repositorio.consultadas.size)

        avanzar(5_000)
        assertEquals(1, repositorio.consultadas.size)
        assertTrue(vm.estado.value.puedeReconsultar)
    }

    @Test
    fun `401 al consultar el estado regresa a identificacion y detiene las consultas`() = prueba {
        repositorio.respuestasConsulta.addLast(ResultadoOperacion.SesionInvalida("401"))
        entrarYSolicitar()
        assertRegresoAIdentificacion()

        val consultasPir = repositorio.puertasPresencia.size
        avanzar(5_000)
        assertEquals(1, repositorio.consultadas.size)
        assertEquals(consultasPir, repositorio.puertasPresencia.size)
    }

    @Test
    fun `403 al consultar el estado es falla controlada sin reconsulta`() = prueba {
        repositorio.respuestasConsulta.addLast(ResultadoOperacion.RechazoControlado(403, "otra sesión"))
        entrarYSolicitar()

        val estado = vm.estado.value
        assertEquals(ResultadoAcceso.ERROR_SISTEMA, estado.resultadoFinal)
        assertEquals("Esta sesión no puede consultar la solicitud.", estado.mensaje)
        assertFalse(estado.puedeReconsultar)
    }

    @Test
    fun `con un dictamen final no se permite reconsultar`() = prueba {
        repositorio.respuestasConsulta.addLast(
            ResultadoOperacion.Exito(
                SolicitudAcceso(ID_STUB, PuertaAcceso.EXTERIOR, EstadoSolicitud.COMPLETADA, ResultadoAcceso.AUTORIZADO)
            )
        )
        entrarYSolicitar()
        assertEquals(ResultadoAcceso.AUTORIZADO, vm.estado.value.resultadoFinal)

        vm.reconsultarSolicitud()
        runCurrent()
        assertEquals(1, repositorio.consultadas.size)
    }

    @Test
    fun `solicitud expirada informa que se puede intentar de nuevo`() = prueba {
        repositorio.respuestasConsulta.addLast(
            ResultadoOperacion.Exito(SolicitudAcceso(ID_STUB, PuertaAcceso.INTERIOR, EstadoSolicitud.EXPIRADA))
        )
        entrarYSolicitar(PuertaAcceso.INTERIOR)

        val estado = vm.estado.value
        assertTrue(estado.solicitudExpirada)
        assertNull(estado.resultadoFinal)
        assertEquals("La solicitud expiró sin respuesta. Puedes intentarlo de nuevo.", estado.mensaje)
        assertFalse(estado.puedeReconsultar)
    }

    // ---------- Retorno a estado estable (C5) ----------

    @Test
    fun `tras una falla tecnica volver a espera limpia el estado y cierra la sesion`() = prueba {
        repositorio.respuestaEnvio = ResultadoOperacion.FalloTecnico("503")
        entrarYSolicitar()
        assertEquals(ResultadoAcceso.ERROR_SISTEMA, vm.estado.value.resultadoFinal)

        vm.volverAEspera()
        runCurrent()
        assertEquals(EstadoUiAcceso(), vm.estado.value)
        assertEquals(1, repositorio.sesionesCerradas)

        val consultasPir = repositorio.puertasPresencia.size
        avanzar(5_000)
        assertEquals(consultasPir, repositorio.puertasPresencia.size)
        assertTrue(repositorio.consultadas.isEmpty())
    }

    @Test
    fun `volver a espera durante el seguimiento cancela las consultas pendientes`() = prueba {
        entrarYSolicitar()
        assertTrue(vm.estado.value.procesando)
        val consultas = repositorio.consultadas.size

        vm.volverAEspera()
        runCurrent()
        avanzar(5_000)
        assertEquals(consultas, repositorio.consultadas.size)
        assertEquals(PantallaAcceso.IDENTIFICACION, vm.estado.value.pantalla)
        assertEquals(1, repositorio.sesionesCerradas)
    }

    @Test
    fun `sesion vencida no revoca la sesion en el servidor porque ya no es valida`() = prueba {
        repositorio.respuestaEnvio = ResultadoOperacion.SesionInvalida("401")
        entrarYSolicitar()

        assertRegresoAIdentificacion()
        assertEquals(0, repositorio.sesionesCerradas)
    }
}
