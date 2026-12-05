package com.controlacceso.appmovil.ui

import com.controlacceso.appmovil.domain.EstadoPresencia
import com.controlacceso.appmovil.domain.EstadoSolicitud
import com.controlacceso.appmovil.domain.PuertaAcceso
import com.controlacceso.appmovil.domain.SesionMovil
import com.controlacceso.appmovil.domain.SolicitudAcceso
import java.util.UUID
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reglas puras del estado de la interfaz: no necesitan coroutines ni repositorio. */
class EstadoUiAccesoTest {

    private val sesion = SesionMovil(token = "token-prueba", expiraIso = "2026-12-07T12:00:00Z")

    private fun enSolicitud(
        puerta: PuertaAcceso,
        presencia: EstadoPresencia?,
        procesando: Boolean = false
    ) = EstadoUiAcceso(
        pantalla = PantallaAcceso.SOLICITUD,
        sesion = sesion,
        puertaSeleccionada = puerta,
        presencia = presencia,
        procesando = procesando
    )

    @Test
    fun `presencia activa en la puerta elegida habilita la solicitud`() {
        assertTrue(enSolicitud(PuertaAcceso.EXTERIOR, EstadoPresencia.Activa(PuertaAcceso.EXTERIOR)).puedeSolicitarAcceso)
        assertTrue(enSolicitud(PuertaAcceso.INTERIOR, EstadoPresencia.Activa(PuertaAcceso.INTERIOR)).puedeSolicitarAcceso)
    }

    @Test
    fun `presencia activa de la otra puerta no habilita la puerta elegida`() {
        val estado = enSolicitud(PuertaAcceso.INTERIOR, EstadoPresencia.Activa(PuertaAcceso.EXTERIOR))
        assertFalse(estado.puedeSolicitarAcceso)
    }

    @Test
    fun `presencia inactiva, desconocida o sin consultar bloquea la solicitud`() {
        val puerta = PuertaAcceso.EXTERIOR
        assertFalse(enSolicitud(puerta, EstadoPresencia.Inactiva(puerta)).puedeSolicitarAcceso)
        assertFalse(enSolicitud(puerta, EstadoPresencia.Desconocida(puerta, "Sin conexión")).puedeSolicitarAcceso)
        assertFalse(enSolicitud(puerta, presencia = null).puedeSolicitarAcceso)
    }

    @Test
    fun `no se puede solicitar mientras procesa ni fuera de la pantalla de solicitud`() {
        val activa = EstadoPresencia.Activa(PuertaAcceso.EXTERIOR)
        assertFalse(enSolicitud(PuertaAcceso.EXTERIOR, activa, procesando = true).puedeSolicitarAcceso)
        assertFalse(EstadoUiAcceso(pantalla = PantallaAcceso.IDENTIFICACION, presencia = activa).puedeSolicitarAcceso)
        assertFalse(EstadoUiAcceso(pantalla = PantallaAcceso.RESULTADO, sesion = sesion, presencia = activa).puedeSolicitarAcceso)
    }

    @Test
    fun `solicitudExpirada solo es verdadero con estado EXPIRADA`() {
        val id = UUID.randomUUID()
        val puerta = PuertaAcceso.INTERIOR
        assertTrue(EstadoUiAcceso(solicitud = SolicitudAcceso(id, puerta, EstadoSolicitud.EXPIRADA)).solicitudExpirada)
        assertFalse(EstadoUiAcceso(solicitud = SolicitudAcceso(id, puerta, EstadoSolicitud.COMPLETADA)).solicitudExpirada)
        assertFalse(EstadoUiAcceso().solicitudExpirada)
    }
}
