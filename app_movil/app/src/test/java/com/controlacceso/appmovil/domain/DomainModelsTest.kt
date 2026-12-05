package com.controlacceso.appmovil.domain

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainModelsTest {

    @Test
    fun puertaAccesoResuelveCodigosValidosEInvalidos() {
        assertEquals(PuertaAcceso.EXTERIOR, PuertaAcceso.desdeCodigo("exterior"))
        assertEquals(PuertaAcceso.INTERIOR, PuertaAcceso.desdeCodigo("INTERIOR"))
        assertNull(PuertaAcceso.desdeCodigo("bodega"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun usuarioIdentificadoRechazaIdentificadorVacio() {
        UsuarioIdentificado("   ")
    }

    @Test
    fun sesionMovilConstruyeEncabezadoBearer() {
        val sesion = SesionMovil(
            token = "tok_abc123",
            expiraIso = "2026-11-30T03:00:00Z",
            usuario = UsuarioIdentificado("1111")
        )
        assertEquals("Bearer tok_abc123", sesion.encabezadoAutorizacion())
    }

    @Test
    fun estadoPresenciaSoloHabilitaSolicitudCuandoEsActiva() {
        assertTrue(EstadoPresencia.Activa(PuertaAcceso.EXTERIOR).permiteSolicitarAcceso())
        assertFalse(EstadoPresencia.Inactiva(PuertaAcceso.EXTERIOR).permiteSolicitarAcceso())
        assertFalse(
            EstadoPresencia.Desconocida(PuertaAcceso.INTERIOR, "Sin conexión").permiteSolicitarAcceso()
        )
    }

    @Test
    fun consultaDePresenciaPuedeReportarSesionVencidaYLimiteExcedido() {
        val vencida: ResultadoOperacion<EstadoPresencia> =
            ResultadoOperacion.SesionInvalida("Token vencido")
        val limite: ResultadoOperacion<EstadoPresencia> =
            ResultadoOperacion.LimiteExcedido(esperarSegundos = 3)

        assertTrue(vencida is ResultadoOperacion.SesionInvalida)
        assertEquals(3L, (limite as ResultadoOperacion.LimiteExcedido).esperarSegundos)
    }

    @Test
    fun estadoSolicitudMapeaCodigosDelServidorIncluyendoPresent() {
        assertEquals(EstadoSolicitud.PRESENTE, EstadoSolicitud.desdeCodigo("present"))
        assertEquals(EstadoSolicitud.PENDIENTE, EstadoSolicitud.desdeCodigo("pending"))
        assertEquals(EstadoSolicitud.OCUPADA, EstadoSolicitud.desdeCodigo("busy"))
        assertEquals(EstadoSolicitud.COMPLETADA, EstadoSolicitud.desdeCodigo("complete"))
        assertEquals(EstadoSolicitud.EXPIRADA, EstadoSolicitud.desdeCodigo("expired"))
    }

    @Test
    fun estadoSolicitudDesconocidoNoSeConvierteEnPendiente() {
        assertNull(EstadoSolicitud.desdeCodigo("error_interno"))
        assertNull(EstadoSolicitud.desdeCodigo(null))
    }

    @Test
    fun solicitudAccesoActualizaEstadoYDetectaFinalizacion() {
        val inicial = SolicitudAcceso(id = UUID.randomUUID(), puerta = PuertaAcceso.INTERIOR)
        assertFalse(inicial.estaFinalizada())
        assertNull(inicial.resultado)

        val completada = inicial.conActualizacion(
            nuevoEstado = EstadoSolicitud.COMPLETADA,
            nuevoResultado = ResultadoAcceso.AUTORIZADO
        )
        assertTrue(completada.estaFinalizada())
        assertEquals(ResultadoAcceso.AUTORIZADO, completada.resultado)
        assertEquals(PuertaAcceso.INTERIOR, completada.puerta)
    }

    @Test
    fun resultadoAccesoMapeaVocabularioOficialDelSistema() {
        assertEquals(ResultadoAcceso.AUTORIZADO, ResultadoAcceso.desdeCodigo("autorizado"))
        assertEquals(ResultadoAcceso.SIN_PERMISO, ResultadoAcceso.desdeCodigo("sin_permiso"))
        assertEquals(ResultadoAcceso.NO_RECONOCIDO, ResultadoAcceso.desdeCodigo("no_reconocido"))
        assertEquals(ResultadoAcceso.ERROR_SISTEMA, ResultadoAcceso.desdeCodigo("error_sistema"))
        assertNull(ResultadoAcceso.desdeCodigo("desconocido"))
    }

    @Test
    fun resultadoAccesoAceptaVocabularioDelServidorCentralEquipo3() {
        assertEquals(ResultadoAcceso.AUTORIZADO, ResultadoAcceso.desdeCodigo("authorized"))
        assertEquals(ResultadoAcceso.AUTORIZADO, ResultadoAcceso.desdeCodigo("door opened"))
        assertEquals(ResultadoAcceso.SIN_PERMISO, ResultadoAcceso.desdeCodigo("no permission"))
        assertEquals(ResultadoAcceso.NO_RECONOCIDO, ResultadoAcceso.desdeCodigo(" Not Recognized "))
        assertEquals(ResultadoAcceso.ERROR_SISTEMA, ResultadoAcceso.desdeCodigo("system error"))
        assertNull(ResultadoAcceso.desdeCodigo(null))
        assertNull(ResultadoAcceso.desdeCodigo(""))
    }

    @Test
    fun resultadosFisicosDelNodoSeDistinguenDeLaDecisionDelServidor() {
        assertEquals(ResultadoAcceso.BLOQUEADO_INTERBLOQUEO, ResultadoAcceso.desdeCodigo("interlock blocked"))
        assertEquals(ResultadoAcceso.SIN_PRESENCIA, ResultadoAcceso.desdeCodigo("no presence"))
        assertEquals(ResultadoAcceso.FALLA_APERTURA, ResultadoAcceso.desdeCodigo("opening failed"))
        assertEquals(ResultadoAcceso.BLOQUEADO_INTERBLOQUEO, ResultadoAcceso.desdeCodigo("bloqueado_interbloqueo"))

        val fisicos = ResultadoAcceso.entries.filter { it.esResultadoFisico }.toSet()
        assertEquals(
            setOf(ResultadoAcceso.BLOQUEADO_INTERBLOQUEO, ResultadoAcceso.SIN_PRESENCIA, ResultadoAcceso.FALLA_APERTURA),
            fisicos
        )
    }

    @Test
    fun cadaResultadoTieneCodigosUnicosYMensajeParaElUsuario() {
        val codigos = ResultadoAcceso.entries.flatMap { listOf(it.codigoApi) + it.codigosAlternos }
            .map { it.lowercase() }
        assertEquals(codigos.size, codigos.toSet().size)
        ResultadoAcceso.entries.forEach { assertTrue(it.mensaje.isNotBlank()) }
    }
}
