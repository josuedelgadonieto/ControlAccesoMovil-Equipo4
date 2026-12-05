"""Pruebas del servidor simulado: ``python -m unittest discover -s mock_server -v``."""
from __future__ import annotations

import json
import threading
import unittest
import uuid
from datetime import datetime, timedelta, timezone
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from servidor_simulado import ErrorApi, EstadoSimulador, crear_servidor


class RelojFalso:
    def __init__(self) -> None:
        self.segundos = 1000.0
        self.utc = datetime(2026, 12, 1, 12, 0, tzinfo=timezone.utc)

    def avanzar(self, segundos: float) -> None:
        self.segundos += segundos
        self.utc += timedelta(seconds=segundos)


def crear_estado(reloj: RelojFalso, **kwargs) -> EstadoSimulador:
    return EstadoSimulador(reloj=lambda: reloj.segundos, reloj_utc=lambda: reloj.utc, **kwargs)


class PruebasLogicaSimulador(unittest.TestCase):
    def setUp(self) -> None:
        self.reloj = RelojFalso()
        self.estado = crear_estado(self.reloj, duracion_operacion=2.0)

    def bearer(self, identificador: str = "1111", clave: str = "123123") -> str:
        return "Bearer " + self.estado.iniciar_sesion({"identificador": identificador, "clave": clave})["token"]

    def assertError(self, estado: int, funcion, *args) -> ErrorApi:
        with self.assertRaises(ErrorApi) as contexto:
            funcion(*args)
        self.assertEqual(estado, contexto.exception.estado)
        return contexto.exception

    def test_login_valido_regresa_token_y_expiracion_a_10_minutos(self) -> None:
        sesion = self.estado.iniciar_sesion({"identificador": "1111", "clave": "123123"})
        self.assertTrue(sesion["token"])
        self.assertEqual("2026-12-01T12:10:00Z", sesion["expira"])

    def test_login_rechaza_clave_incorrecta_cuenta_inactiva_y_datos_faltantes(self) -> None:
        self.assertError(401, self.estado.iniciar_sesion, {"identificador": "1111", "clave": "000000"})
        self.assertError(401, self.estado.iniciar_sesion, {"identificador": "1131", "clave": "000000"})
        self.assertError(422, self.estado.iniciar_sesion, {"identificador": "1111"})

    def test_login_con_llave_biometrica_devuelve_credencial(self) -> None:
        sesion = self.estado.iniciar_sesion(
            {"identificador": "1111", "clave": "123123", "biometric_public_key": "AAAA"}
        )
        self.assertEqual(32, len(sesion["biometric_credential_id"]))

    def test_sesion_vencida_responde_401_con_www_authenticate(self) -> None:
        auth = self.bearer()
        self.reloj.avanzar(601)
        error = self.assertError(401, self.estado.consultar_presencia, auth, "exterior")
        self.assertEqual("Bearer", error.encabezados["WWW-Authenticate"])

    def test_central_exige_door_valido(self) -> None:
        auth = self.bearer()
        self.assertError(422, self.estado.consultar_presencia, auth, None)
        self.assertError(422, self.estado.consultar_presencia, auth, "bodega")
        self.assertEqual({"present": True}, self.estado.consultar_presencia(auth, "INTERIOR"))

    def test_presencia_es_independiente_por_puerta(self) -> None:
        auth = self.bearer()
        self.estado.controlar("/_sim/presencia", {"door": "interior", "present": False})
        self.assertTrue(self.estado.consultar_presencia(auth, "exterior")["present"])
        self.assertFalse(self.estado.consultar_presencia(auth, "interior")["present"])

    def test_sin_presencia_la_solicitud_se_rechaza_con_403(self) -> None:
        auth = self.bearer()
        self.estado.controlar("/_sim/presencia", {"door": "exterior", "present": False})
        self.assertError(403, self.estado.enviar_solicitud, auth,
                         {"request_id": str(uuid.uuid4()), "door": "exterior"})

    def test_el_servidor_decide_permiso_por_puerta(self) -> None:
        general = self.bearer("1111", "123123")
        exterior = str(uuid.uuid4())
        interior = str(uuid.uuid4())
        self.estado.enviar_solicitud(general, {"request_id": exterior, "door": "exterior"})
        self.estado.enviar_solicitud(general, {"request_id": interior, "door": "interior"})
        self.reloj.avanzar(10)
        self.assertEqual("autorizado", self.estado.consultar_solicitud(general, exterior)["result"])
        self.assertEqual("sin_permiso", self.estado.consultar_solicitud(general, interior)["result"])

    def test_ciclo_de_estados_pending_complete_y_busy_en_cola(self) -> None:
        auth = self.bearer("1112", "112233")
        primera, segunda = str(uuid.uuid4()), str(uuid.uuid4())
        codigo, datos = self.estado.enviar_solicitud(auth, {"request_id": primera, "door": "exterior"})
        self.assertEqual((202, "pending", None), (codigo, datos["state"], datos["result"]))
        _, datos = self.estado.enviar_solicitud(auth, {"request_id": segunda, "door": "interior"})
        self.assertEqual("busy", datos["state"])
        self.reloj.avanzar(2.5)
        self.assertEqual("complete", self.estado.consultar_solicitud(auth, primera)["state"])
        self.assertEqual("pending", self.estado.consultar_solicitud(auth, segunda)["state"])
        self.reloj.avanzar(2)
        self.assertEqual("autorizado", self.estado.consultar_solicitud(auth, segunda)["result"])

    def test_solicitud_que_espera_mas_de_10_segundos_expira(self) -> None:
        self.estado.duracion_operacion = 11
        auth = self.bearer("1112", "112233")
        self.estado.enviar_solicitud(auth, {"request_id": str(uuid.uuid4()), "door": "exterior"})
        tardia = str(uuid.uuid4())
        self.estado.enviar_solicitud(auth, {"request_id": tardia, "door": "exterior"})
        self.reloj.avanzar(10.5)
        self.assertEqual({"request_id": tardia, "state": "expired", "result": None},
                         self.estado.consultar_solicitud(auth, tardia))

    def test_uuid_repetido_da_409_y_de_otra_sesion_da_403(self) -> None:
        auth, otra = self.bearer(), self.bearer("1112", "112233")
        request_id = str(uuid.uuid4())
        self.estado.enviar_solicitud(auth, {"request_id": request_id, "door": "exterior"})
        codigo, datos = self.estado.enviar_solicitud(auth, {"request_id": request_id, "door": "exterior"})
        self.assertEqual((409, request_id), (codigo, datos["request_id"]))
        self.assertError(403, self.estado.enviar_solicitud, otra, {"request_id": request_id, "door": "exterior"})
        self.assertError(403, self.estado.consultar_solicitud, otra, request_id)

    def test_uuid_invalido_da_422_y_desconocido_da_404(self) -> None:
        auth = self.bearer()
        self.assertError(422, self.estado.enviar_solicitud, auth, {"request_id": "abc", "door": "exterior"})
        self.assertError(404, self.estado.consultar_solicitud, auth, str(uuid.uuid4()))

    def test_fallos_forzados_429_con_retry_after_y_503(self) -> None:
        auth = self.bearer()
        self.estado.controlar("/_sim/fallo", {"endpoint": "presence", "status": 429, "retry_after": 3})
        error = self.assertError(429, self.estado.consultar_presencia, auth, "exterior")
        self.assertEqual("3", error.encabezados["Retry-After"])
        self.assertTrue(self.estado.consultar_presencia(auth, "exterior")["present"])
        self.estado.controlar("/_sim/fallo", {"endpoint": "access-requests", "status": 503})
        self.assertError(503, self.estado.enviar_solicitud, auth,
                         {"request_id": str(uuid.uuid4()), "door": "exterior"})

    def test_resultado_forzado_aplica_solo_a_la_siguiente_solicitud(self) -> None:
        auth = self.bearer()
        self.estado.controlar("/_sim/resultado", {"result": "no_reconocido"})
        forzada, normal = str(uuid.uuid4()), str(uuid.uuid4())
        self.estado.enviar_solicitud(auth, {"request_id": forzada, "door": "exterior"})
        self.estado.enviar_solicitud(auth, {"request_id": normal, "door": "exterior"})
        self.reloj.avanzar(10)
        self.assertEqual("no_reconocido", self.estado.consultar_solicitud(auth, forzada)["result"])
        self.assertEqual("autorizado", self.estado.consultar_solicitud(auth, normal)["result"])

    def test_interbloqueo_bloquea_si_la_otra_puerta_sigue_abierta(self) -> None:
        auth = self.bearer("1112", "112233")  # permiso en ambas puertas
        self.estado.controlar("/_sim/puerta", {"door": "exterior", "open": True})
        bloqueada = str(uuid.uuid4())
        self.estado.enviar_solicitud(auth, {"request_id": bloqueada, "door": "interior"})
        self.reloj.avanzar(10)
        self.assertEqual("bloqueado_interbloqueo", self.estado.consultar_solicitud(auth, bloqueada)["result"])

        self.estado.controlar("/_sim/puerta", {"door": "exterior", "open": False})
        libre = str(uuid.uuid4())
        self.estado.enviar_solicitud(auth, {"request_id": libre, "door": "interior"})
        self.reloj.avanzar(10)
        self.assertEqual("autorizado", self.estado.consultar_solicitud(auth, libre)["result"])

    def test_interbloqueo_no_oculta_la_falta_de_permiso(self) -> None:
        auth = "Bearer " + self.estado.iniciar_sesion({"identificador": "1111", "clave": "123123"})["token"]
        self.estado.controlar("/_sim/puerta", {"door": "exterior", "open": True})
        request_id = str(uuid.uuid4())
        self.estado.enviar_solicitud(auth, {"request_id": request_id, "door": "interior"})
        self.reloj.avanzar(10)
        self.assertEqual("sin_permiso", self.estado.consultar_solicitud(auth, request_id)["result"])

    def test_resultados_fisicos_se_pueden_forzar_y_puerta_invalida_da_422(self) -> None:
        for resultado in ("bloqueado_interbloqueo", "sin_presencia", "falla_apertura"):
            self.assertEqual(resultado, self.estado.controlar("/_sim/resultado", {"result": resultado})["resultado_forzado"])
        self.assertError(422, self.estado.controlar, "/_sim/puerta", {"door": "bodega", "open": True})
        self.assertError(422, self.estado.controlar, "/_sim/puerta", {"door": "exterior", "open": "si"})

    def test_biometria_no_disponible_en_simulador_responde_503(self) -> None:
        reto = self.estado.solicitar_reto_biometrico({"credential_id": "A" * 32})["challenge"]
        self.assertError(503, self.estado.iniciar_sesion_biometrica, {"challenge": reto, "signature": "AA=="})
        self.assertError(422, self.estado.solicitar_reto_biometrico, {"credential_id": "corto"})


class PruebasModoNodo(unittest.TestCase):
    def test_nodo_usa_su_puerta_y_rechaza_la_otra(self) -> None:
        reloj = RelojFalso()
        estado = crear_estado(reloj, modo="nodo", puerta_nodo="interior")
        auth = "Bearer " + estado.iniciar_sesion({"identificador": "1111", "clave": "123123"})["token"]
        self.assertEqual({"present": True}, estado.consultar_presencia(auth, None))
        with self.assertRaises(ErrorApi) as contexto:
            estado.consultar_presencia(auth, "exterior")
        self.assertEqual(422, contexto.exception.estado)
        request_id = str(uuid.uuid4())
        estado.enviar_solicitud(auth, {"request_id": request_id})
        reloj.avanzar(10)
        self.assertEqual("sin_permiso", estado.consultar_solicitud(auth, request_id)["result"])

    def test_nodo_sin_puerta_no_arranca(self) -> None:
        with self.assertRaises(ValueError):
            EstadoSimulador(modo="nodo")


class PruebasHttp(unittest.TestCase):
    """Flujo completo por HTTP real, como lo haría la app."""

    def setUp(self) -> None:
        self.estado = EstadoSimulador(duracion_operacion=0.05)
        self.servidor = crear_servidor(self.estado, "127.0.0.1", 0)
        self.base = f"http://127.0.0.1:{self.servidor.server_address[1]}"
        self.hilo = threading.Thread(target=self.servidor.serve_forever, daemon=True)
        self.hilo.start()

    def tearDown(self) -> None:
        self.servidor.shutdown()
        self.servidor.server_close()

    def llamar(self, metodo: str, ruta: str, cuerpo: dict | None = None, token: str | None = None):
        datos = None if cuerpo is None else json.dumps(cuerpo).encode()
        peticion = Request(self.base + ruta, data=datos, method=metodo)
        if datos is not None:
            peticion.add_header("Content-Type", "application/json")
        if token:
            peticion.add_header("Authorization", f"Bearer {token}")
        try:
            with urlopen(peticion, timeout=5) as respuesta:
                texto = respuesta.read().decode()
                return respuesta.status, json.loads(texto) if texto else None, respuesta.headers
        except HTTPError as error:
            return error.code, json.loads(error.read().decode() or "null"), error.headers

    def test_flujo_completo_de_acceso(self) -> None:
        codigo, sesion, _ = self.llamar("POST", "/sessions", {"identificador": "1112", "clave": "112233"})
        self.assertEqual(200, codigo)
        token = sesion["token"]
        self.assertEqual((200, {"present": True}), self.llamar("GET", "/presence?door=interior", token=token)[:2])
        request_id = str(uuid.uuid4())
        codigo, datos, _ = self.llamar("POST", "/access-requests", {"request_id": request_id, "door": "interior"}, token)
        self.assertEqual(202, codigo)
        resultado = datos
        for _ in range(50):
            _, resultado, _ = self.llamar("GET", f"/access-requests/{request_id}", token=token)
            if resultado["state"] == "complete":
                break
            threading.Event().wait(0.02)
        self.assertEqual("autorizado", resultado["result"])
        self.assertEqual(204, self.llamar("DELETE", "/sessions", token=token)[0])
        self.assertEqual(401, self.llamar("GET", "/presence?door=interior", token=token)[0])

    def test_errores_http_del_contrato(self) -> None:
        codigo, datos, encabezados = self.llamar("GET", "/presence?door=exterior")
        self.assertEqual((401, "Bearer"), (codigo, encabezados["WWW-Authenticate"]))
        self.assertIn("error", datos)
        self.assertEqual(404, self.llamar("GET", "/no-existe")[0])
        peticion = Request(self.base + "/sessions", data=b"{no json", method="POST")
        with self.assertRaises(HTTPError) as contexto:
            urlopen(peticion, timeout=5)
        self.assertEqual(422, contexto.exception.code)

    def test_control_del_operador_cambia_presencia(self) -> None:
        _, sesion, _ = self.llamar("POST", "/sessions", {"identificador": "1111", "clave": "123123"})
        self.llamar("POST", "/_sim/presencia", {"door": "exterior", "present": False})
        self.assertEqual({"present": False}, self.llamar("GET", "/presence?door=exterior", token=sesion["token"])[1])
        self.assertFalse(self.llamar("GET", "/_sim/estado")[1]["presencia"]["exterior"])


if __name__ == "__main__":
    unittest.main()
