package com.controlacceso.appmovil.data

import com.controlacceso.appmovil.domain.EstadoPresencia
import com.controlacceso.appmovil.domain.EstadoSolicitud
import com.controlacceso.appmovil.domain.PuertaAcceso
import com.controlacceso.appmovil.domain.ResultadoAcceso
import com.controlacceso.appmovil.domain.ResultadoOperacion
import com.controlacceso.appmovil.domain.SesionMovil
import java.io.IOException
import java.util.UUID
import javax.net.ssl.SSLException
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

private val SESION_PRUEBA = SesionMovil(token = "tok-123", expiraIso = "2026-12-07T12:00:00Z")
private val ID_SOLICITUD: UUID = UUID.fromString("11111111-2222-3333-4444-555555555555")
private val JSON_MEDIA = "application/json".toMediaType()

private fun <T> errorJson(codigo: Int, json: String, retryAfter: String? = null): Response<T> {
    val builder = okhttp3.Response.Builder()
        .code(codigo)
        .message("Error $codigo")
        .protocol(Protocol.HTTP_1_1)
        .request(Request.Builder().url("https://raspberrypi.local:8000/").build())
    if (retryAfter != null) {
        builder.header("Retry-After", retryAfter)
    }
    return Response.error(json.toResponseBody(JSON_MEDIA), builder.build())
}

private class ApiServiceFalso(val nombre: String = "central") : ApiService {
    var onLogin: suspend (LoginRequest) -> Response<SessionResponse> = {
        Response.success(SessionResponse(token = "tok-ok", expira = "2026-12-07T12:00:00Z"))
    }
    var onChallenge: suspend (BiometricChallengeRequest) -> Response<BiometricChallenge> = {
        Response.success(BiometricChallenge(challenge = "reto-abc"))
    }
    var onLoginBiometric: suspend (BiometricSessionRequest) -> Response<SessionResponse> = {
        Response.success(SessionResponse(token = "tok-bio", expira = "2026-12-07T12:00:00Z"))
    }
    var onLogout: suspend (String) -> Response<Unit> = {
        Response.success(204, Unit)
    }
    var onPresence: suspend (String, String?) -> Response<PresenceResponse> = { _, _ ->
        Response.success(PresenceResponse(present = true))
    }
    var onCreateRequest: suspend (String, AccessRequestCreate) -> Response<AccessRequestStatus> = { _, req ->
        Response.success(
            202,
            AccessRequestStatus(requestId = req.requestId, state = "pending", result = null)
        )
    }
    var onGetStatus: suspend (String, String) -> Response<AccessRequestStatus> = { _, reqId ->
        Response.success(
            AccessRequestStatus(requestId = reqId, state = "complete", result = "autorizado")
        )
    }

    val puertasPresencia = mutableListOf<String?>()
    val solicitudesEnviadas = mutableListOf<AccessRequestCreate>()
    var llamadasLogin = 0
    var llamadasPresencia = 0
    var llamadasConsulta = 0

    override suspend fun login(request: LoginRequest): Response<SessionResponse> {
        llamadasLogin++
        return onLogin(request)
    }

    override suspend fun createBiometricChallenge(request: BiometricChallengeRequest): Response<BiometricChallenge> =
        onChallenge(request)

    override suspend fun loginBiometrically(request: BiometricSessionRequest): Response<SessionResponse> =
        onLoginBiometric(request)

    override suspend fun logout(bearerToken: String): Response<Unit> = onLogout(bearerToken)

    override suspend fun getPresence(bearerToken: String, door: String?): Response<PresenceResponse> {
        llamadasPresencia++
        puertasPresencia.add(door)
        return onPresence(bearerToken, door)
    }

    override suspend fun createAccessRequest(
        bearerToken: String,
        request: AccessRequestCreate
    ): Response<AccessRequestStatus> {
        solicitudesEnviadas.add(request)
        return onCreateRequest(bearerToken, request)
    }

    override suspend fun getAccessRequestStatus(
        bearerToken: String,
        requestId: String
    ): Response<AccessRequestStatus> {
        llamadasConsulta++
        return onGetStatus(bearerToken, requestId)
    }
}

class RepositorioAccesoRemotoTest {

    @Test
    fun `alternativa A envia door en presencia y en solicitud hacia el servidor central`() = runTest {
        val central = ApiServiceFalso("central")
        val repo = RepositorioAccesoRemoto.desdeTopologia(
            topologia = TopologiaRed.ServidorCentral("https://servidor-central.local:8443"),
            crearServicio = { central }
        )

        val pres = repo.consultarPresencia(SESION_PRUEBA, PuertaAcceso.INTERIOR)
        assertTrue(pres is ResultadoOperacion.Exito)
        assertEquals(EstadoPresencia.Activa(PuertaAcceso.INTERIOR), (pres as ResultadoOperacion.Exito).datos)
        assertEquals(listOf("interior"), central.puertasPresencia)

        val env = repo.enviarSolicitud(SESION_PRUEBA, ID_SOLICITUD, PuertaAcceso.EXTERIOR)
        assertTrue(env is ResultadoOperacion.Exito)
        assertEquals("exterior", central.solicitudesEnviadas.single().door)
        assertEquals(ID_SOLICITUD.toString(), central.solicitudesEnviadas.single().requestId)
    }

    @Test
    fun `alternativa B enruta cada puerta a su nodo sin enviar parametro door`() = runTest {
        val srvAuth = ApiServiceFalso("auth")
        val srvExt = ApiServiceFalso("exterior")
        val srvInt = ApiServiceFalso("interior")
        val mapa = mapOf(
            "https://auth.local:8443/" to srvAuth,
            "https://nodo-ext.local:8443/" to srvExt,
            "https://nodo-int.local:8443/" to srvInt
        )
        val repo = RepositorioAccesoRemoto.desdeTopologia(
            topologia = TopologiaRed.NodosPorPuerta(
                urlAutenticacion = "https://auth.local:8443",
                urlNodoExterior = "https://nodo-ext.local:8443",
                urlNodoInterior = "https://nodo-int.local:8443"
            ),
            crearServicio = { url -> mapa.getValue(url) }
        )

        val sesion = repo.iniciarSesion("1111", "123123")
        assertTrue(sesion is ResultadoOperacion.Exito)
        assertEquals(1, srvAuth.llamadasLogin)

        repo.consultarPresencia(SESION_PRUEBA, PuertaAcceso.EXTERIOR)
        repo.enviarSolicitud(SESION_PRUEBA, ID_SOLICITUD, PuertaAcceso.INTERIOR)
        repo.consultarSolicitud(SESION_PRUEBA, ID_SOLICITUD, PuertaAcceso.INTERIOR)

        assertEquals(1, srvExt.llamadasPresencia)
        assertEquals(listOf<String?>(null), srvExt.puertasPresencia)
        assertEquals(0, srvInt.llamadasPresencia)
        assertNull(srvInt.solicitudesEnviadas.single().door)
        assertEquals(1, srvInt.llamadasConsulta)
    }

    @Test
    fun `iniciarSesion maneja 200, 401, 429 con Retry-After, 503 y vinculo biometrico incompleto`() = runTest {
        val api = ApiServiceFalso()
        val repo = RepositorioAccesoRemoto.desdeTopologia(
            TopologiaRed.ServidorCentral("https://central.local:8443"),
            crearServicio = { api }
        )

        api.onLogin = { Response.success(SessionResponse("tk", "2026-12-07T00:00:00Z", "cred_32_chars_aaaaaaaaaaaaaaaaaa")) }
        val ok = repo.iniciarSesion("1112", "112233", "pubKey")
        assertTrue(ok is ResultadoOperacion.Exito)
        assertEquals("cred_32_chars_aaaaaaaaaaaaaaaaaa", (ok as ResultadoOperacion.Exito).datos.credencialBiometricaId)

        api.onLogin = { Response.success(SessionResponse("tk", "2026-12-07T00:00:00Z", null)) }
        val sinCredencial = repo.iniciarSesion("1112", "112233", "pubKey")
        assertTrue(sinCredencial is ResultadoOperacion.FalloTecnico)

        api.onLogin = { errorJson(401, """{"error":"Credenciales inválidas"}""") }
        val invalida = repo.iniciarSesion("1112", "mal")
        assertTrue(invalida is ResultadoOperacion.SesionInvalida)
        assertEquals("Credenciales inválidas", (invalida as ResultadoOperacion.SesionInvalida).mensaje)

        api.onLogin = { errorJson(429, """{"error":"Límite"}""", retryAfter = "5") }
        val limite = repo.iniciarSesion("1112", "112233")
        assertEquals(ResultadoOperacion.LimiteExcedido(5L), limite)

        api.onLogin = { errorJson(503, """{"error":"BD caída"}""") }
        val fallo = repo.iniciarSesion("1112", "112233")
        assertTrue(fallo is ResultadoOperacion.FalloTecnico)
    }

    @Test
    fun `enviarSolicitud 409 conflict lee el estado desde errorBody para mantener idempotencia`() = runTest {
        val api = ApiServiceFalso()
        api.onCreateRequest = { _, req ->
            errorJson(
                409,
                """{"request_id":"${req.requestId}","state":"busy","result":null}"""
            )
        }
        val repo = RepositorioAccesoRemoto.desdeTopologia(
            TopologiaRed.ServidorCentral("https://central.local:8443"),
            crearServicio = { api }
        )

        val res = repo.enviarSolicitud(SESION_PRUEBA, ID_SOLICITUD, PuertaAcceso.INTERIOR)
        assertTrue(res is ResultadoOperacion.Exito)
        val solicitud = (res as ResultadoOperacion.Exito).datos
        assertEquals(EstadoSolicitud.OCUPADA, solicitud.estado)
        assertEquals(PuertaAcceso.INTERIOR, solicitud.puerta)
    }

    @Test
    fun `consultarSolicitud rechaza estado desconocido como FalloTecnico no reintentable`() = runTest {
        val api = ApiServiceFalso()
        api.onGetStatus = { _, id ->
            Response.success(AccessRequestStatus(requestId = id, state = "raro", result = null))
        }
        val repo = RepositorioAccesoRemoto.desdeTopologia(
            TopologiaRed.ServidorCentral("https://central.local:8443"),
            crearServicio = { api }
        )

        val res = repo.consultarSolicitud(SESION_PRUEBA, ID_SOLICITUD, PuertaAcceso.EXTERIOR)
        assertTrue(res is ResultadoOperacion.FalloTecnico)
        assertEquals(false, (res as ResultadoOperacion.FalloTecnico).reintentable)
    }

    @Test
    fun `consultarSolicitud traduce resultados fisicos y vocabulario del Equipo 3`() = runTest {
        val api = ApiServiceFalso()
        val repo = RepositorioAccesoRemoto.desdeTopologia(
            TopologiaRed.ServidorCentral("https://central.local:8443"),
            crearServicio = { api }
        )

        val casos = mapOf(
            "door opened" to ResultadoAcceso.AUTORIZADO,
            "interlock blocked" to ResultadoAcceso.BLOQUEADO_INTERBLOQUEO,
            "no presence" to ResultadoAcceso.SIN_PRESENCIA,
            "opening failed" to ResultadoAcceso.FALLA_APERTURA
        )
        for ((codigoWire, esperado) in casos) {
            api.onGetStatus = { _, id ->
                Response.success(AccessRequestStatus(id, "complete", codigoWire))
            }
            val res = repo.consultarSolicitud(SESION_PRUEBA, ID_SOLICITUD, PuertaAcceso.INTERIOR)
            assertEquals(esperado, (res as ResultadoOperacion.Exito).datos.resultado)
            assertTrue(res.datos.estaFinalizada())
        }
    }

    @Test
    fun `excepciones IOException y SSLException se capturan como FalloTecnico controlado`() = runTest {
        val api = ApiServiceFalso()
        val repo = RepositorioAccesoRemoto.desdeTopologia(
            TopologiaRed.ServidorCentral("https://central.local:8443"),
            crearServicio = { api }
        )

        api.onPresence = { _, _ -> throw IOException("Timeout de red") }
        val falloIo = repo.consultarPresencia(SESION_PRUEBA, PuertaAcceso.EXTERIOR)
        assertTrue(falloIo is ResultadoOperacion.FalloTecnico)
        assertTrue((falloIo as ResultadoOperacion.FalloTecnico).reintentable)

        api.onGetStatus = { _, _ -> throw SSLException("Certificado no confiable") }
        val falloSsl = repo.consultarSolicitud(SESION_PRUEBA, ID_SOLICITUD, PuertaAcceso.EXTERIOR)
        assertTrue(falloSsl is ResultadoOperacion.FalloTecnico)
        assertEquals(false, (falloSsl as ResultadoOperacion.FalloTecnico).reintentable)
    }

    @Test
    fun `topologiaRed normaliza URLs y distingue modo central o nodos`() {
        val central = TopologiaRed.desdeConfiguracion(
            modo = "central",
            urlCentral = "https://servidor.local:8443",
            urlExterior = "https://ext.local:8443",
            urlInterior = "https://int.local:8443"
        )
        assertTrue(central is TopologiaRed.ServidorCentral)
        assertEquals("https://servidor.local:8443/", (central as TopologiaRed.ServidorCentral).urlNormalizada)

        val nodos = TopologiaRed.desdeConfiguracion(
            modo = "nodos",
            urlCentral = "https://auth.local:8443",
            urlExterior = "https://ext.local:8443",
            urlInterior = "https://int.local:8443/"
        )
        assertTrue(nodos is TopologiaRed.NodosPorPuerta)
        assertEquals("https://ext.local:8443/", (nodos as TopologiaRed.NodosPorPuerta).urlPara(PuertaAcceso.EXTERIOR))
        assertEquals("https://int.local:8443/", nodos.urlPara(PuertaAcceso.INTERIOR))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `topologiaRed rechaza URL sin esquema http o https`() {
        TopologiaRed.normalizarUrl("raspberrypi.local:8000")
    }
}
