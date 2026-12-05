"""Servidor simulado externo para probar la app móvil sin los nodos reales (issue #2).

Implementa el contrato de ``documentacion/mobile_api_contract.md`` extendido a dos
puertas según ``documentacion/contrato_integracion_propuesto.md``:

* ``--modo central`` (Alternativa A): un solo servidor; la puerta viaja como
  ``?door=`` en ``GET /presence`` y como ``"door"`` en ``POST /access-requests``.
* ``--modo nodo --puerta exterior|interior`` (Alternativa B): una instancia por
  puerta, cada una en su propio puerto, con los endpoints sin cambios.

Toda la lógica de permisos vive aquí, del lado del servidor. La app móvil nunca
decide permisos. Este archivo es temporal: se elimina al integrar con los
Equipos 2 y 3 (ver ``mock_server/README.md``).

Solo usa la biblioteca estándar de Python 3.10 o superior.
"""
from __future__ import annotations

import argparse
import json
import re
import secrets
import ssl
import threading
import time
import uuid
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Callable
from urllib.parse import parse_qs, urlparse

PUERTAS = ("exterior", "interior")
RESULTADOS = (
    "autorizado", "sin_permiso", "no_reconocido", "error_sistema",
    # Resultados físicos del nodo: había permiso, pero la puerta no se abrió.
    "bloqueado_interbloqueo", "sin_presencia", "falla_apertura",
)
DURACION_SESION = timedelta(minutes=10)
LIMITE_COLA_SEGUNDOS = 10.0
PATRON_CREDENCIAL = re.compile(r"^[A-Za-z0-9_-]{32}$")


class ErrorApi(Exception):
    """Respuesta de error del contrato: código HTTP, mensaje y encabezados extra."""

    def __init__(self, estado: int, mensaje: str, encabezados: dict[str, str] | None = None):
        super().__init__(mensaje)
        self.estado = estado
        self.mensaje = mensaje
        self.encabezados = encabezados or {}


@dataclass(frozen=True)
class UsuarioSimulado:
    identificador: str
    clave: str
    nombre: str
    puertas_permitidas: frozenset[str]
    activo: bool = True


@dataclass
class SesionSimulada:
    token: str
    usuario: UsuarioSimulado
    expira: datetime


@dataclass
class SolicitudSimulada:
    request_id: str
    token: str
    puerta: str
    aceptada: float
    inicio: float
    fin: float
    resultado: str

    def estado(self, ahora: float) -> str:
        """Máquina de estados del contrato: busy → pending → complete, o expired."""
        if self.inicio - self.aceptada > LIMITE_COLA_SEGUNDOS:
            return "expired" if ahora >= self.aceptada + LIMITE_COLA_SEGUNDOS else "busy"
        if ahora < self.inicio:
            return "busy"
        if ahora < self.fin:
            return "pending"
        return "complete"

    def como_json(self, ahora: float) -> dict:
        estado = self.estado(ahora)
        return {
            "request_id": self.request_id,
            "state": estado,
            "result": self.resultado if estado == "complete" else None,
        }


def catalogo_por_defecto() -> dict[str, UsuarioSimulado]:
    """Usuarios de prueba. Los permisos por puerta los resuelve el servidor."""
    usuarios = [
        UsuarioSimulado("1111", "123123", "Usuario general", frozenset({"exterior"})),
        UsuarioSimulado("1112", "112233", "Técnico", frozenset(PUERTAS)),
        UsuarioSimulado("1113", "332211", "Administrador", frozenset(PUERTAS)),
        UsuarioSimulado("1121", "321321", "Usuario sin permisos", frozenset()),
        UsuarioSimulado("1131", "000000", "Cuenta inactiva", frozenset(PUERTAS), activo=False),
    ]
    return {u.identificador: u for u in usuarios}


@dataclass
class FalloForzado:
    estado: int
    veces: int
    retry_after: int = 1


@dataclass
class EstadoSimulador:
    """Estado y reglas del sistema simulado, independiente de HTTP para poder probarlo."""

    modo: str = "central"
    puerta_nodo: str | None = None
    duracion_operacion: float = 1.5
    reloj: Callable[[], float] = time.monotonic
    reloj_utc: Callable[[], datetime] = lambda: datetime.now(timezone.utc)
    usuarios: dict[str, UsuarioSimulado] = field(default_factory=catalogo_por_defecto)
    presencia: dict[str, bool] = field(default_factory=lambda: {p: True for p in PUERTAS})
    # Estado físico de cada puerta para simular el interbloqueo del Equipo 1.
    puertas_abiertas: dict[str, bool] = field(default_factory=lambda: {p: False for p in PUERTAS})
    sesiones: dict[str, SesionSimulada] = field(default_factory=dict)
    solicitudes: dict[str, SolicitudSimulada] = field(default_factory=dict)
    retos: dict[str, float] = field(default_factory=dict)
    fallos: dict[str, FalloForzado] = field(default_factory=dict)
    resultado_forzado: str | None = None
    fin_cola: float = 0.0
    candado: threading.Lock = field(default_factory=threading.Lock)

    def __post_init__(self) -> None:
        if self.modo not in ("central", "nodo"):
            raise ValueError("modo debe ser 'central' o 'nodo'")
        if self.modo == "nodo" and self.puerta_nodo not in PUERTAS:
            raise ValueError("en modo nodo se requiere --puerta exterior|interior")

    # --- Puertas y fallos forzados -------------------------------------------------

    def resolver_puerta(self, door: str | None) -> str:
        """Alternativa A exige ``door``; la B usa la puerta del nodo y valida si llega."""
        if door is not None:
            door = door.strip().lower()
            if door not in PUERTAS:
                raise ErrorApi(422, "door debe ser 'exterior' o 'interior'")
        if self.modo == "central":
            if door is None:
                raise ErrorApi(422, "door es obligatorio en el servidor central")
            return door
        if door is not None and door != self.puerta_nodo:
            raise ErrorApi(422, f"este nodo atiende solo la puerta {self.puerta_nodo}")
        return self.puerta_nodo

    def aplicar_fallo_forzado(self, endpoint: str) -> None:
        fallo = self.fallos.get(endpoint)
        if fallo is None or fallo.veces <= 0:
            return
        fallo.veces -= 1
        if fallo.veces == 0:
            del self.fallos[endpoint]
        encabezados = {"Retry-After": str(fallo.retry_after)} if fallo.estado == 429 else {}
        raise ErrorApi(fallo.estado, f"fallo simulado {fallo.estado}", encabezados)

    # --- Sesiones -----------------------------------------------------------------

    def _nueva_sesion(self, usuario: UsuarioSimulado) -> SesionSimulada:
        sesion = SesionSimulada(
            token=secrets.token_urlsafe(24),
            usuario=usuario,
            expira=self.reloj_utc() + DURACION_SESION,
        )
        self.sesiones[sesion.token] = sesion
        return sesion

    @staticmethod
    def _json_sesion(sesion: SesionSimulada, credencial: str | None = None) -> dict:
        datos = {"token": sesion.token, "expira": sesion.expira.isoformat().replace("+00:00", "Z")}
        if credencial:
            datos["biometric_credential_id"] = credencial
        return datos

    def iniciar_sesion(self, cuerpo: dict) -> dict:
        self.aplicar_fallo_forzado("sessions")
        identificador = cuerpo.get("identificador")
        clave = cuerpo.get("clave")
        if not isinstance(identificador, str) or not isinstance(clave, str) or not identificador or not clave:
            raise ErrorApi(422, "identificador y clave son obligatorios")
        usuario = self.usuarios.get(identificador)
        if usuario is None or not secrets.compare_digest(usuario.clave, clave) or not usuario.activo:
            raise ErrorApi(401, "credenciales inválidas")
        credencial = None
        if cuerpo.get("biometric_public_key"):
            credencial = secrets.token_urlsafe(24)[:32]
        return self._json_sesion(self._nueva_sesion(usuario), credencial)

    def sesion_desde_encabezado(self, autorizacion: str | None) -> SesionSimulada:
        if not autorizacion or not autorizacion.startswith("Bearer "):
            raise ErrorApi(401, "se requiere un token Bearer", {"WWW-Authenticate": "Bearer"})
        sesion = self.sesiones.get(autorizacion[len("Bearer "):].strip())
        if sesion is None or sesion.expira <= self.reloj_utc():
            raise ErrorApi(401, "sesión inválida o vencida", {"WWW-Authenticate": "Bearer"})
        return sesion

    def cerrar_sesion(self, autorizacion: str | None) -> None:
        if not autorizacion or not autorizacion.startswith("Bearer "):
            raise ErrorApi(401, "se requiere un token Bearer", {"WWW-Authenticate": "Bearer"})
        self.sesiones.pop(autorizacion[len("Bearer "):].strip(), None)

    def solicitar_reto_biometrico(self, cuerpo: dict) -> dict:
        credencial = cuerpo.get("credential_id")
        if not isinstance(credencial, str) or not PATRON_CREDENCIAL.match(credencial):
            raise ErrorApi(422, "credential_id inválido")
        reto = secrets.token_urlsafe(24)[:32]
        self.retos[reto] = self.reloj() + 60
        return {"challenge": reto}

    def iniciar_sesion_biometrica(self, cuerpo: dict) -> dict:
        # Verificar firmas ECDSA P-256 requiere bibliotecas fuera de la estándar.
        # El simulador responde 503 para que la app ofrezca el ingreso con clave.
        if not isinstance(cuerpo.get("challenge"), str) or not isinstance(cuerpo.get("signature"), str):
            raise ErrorApi(422, "challenge y signature son obligatorios")
        raise ErrorApi(503, "biometría no disponible en el servidor simulado; usa ID y clave")

    # --- Presencia y solicitudes ----------------------------------------------------

    def consultar_presencia(self, autorizacion: str | None, door: str | None) -> dict:
        self.sesion_desde_encabezado(autorizacion)
        puerta = self.resolver_puerta(door)
        self.aplicar_fallo_forzado("presence")
        return {"present": self.presencia[puerta]}

    def _validar_uuid(self, valor: object) -> str:
        try:
            return str(uuid.UUID(str(valor)))
        except ValueError:
            raise ErrorApi(422, "request_id debe ser un UUID") from None

    def _decidir_resultado(self, sesion: SesionSimulada, puerta: str) -> str:
        if self.resultado_forzado:
            resultado, self.resultado_forzado = self.resultado_forzado, None
            return resultado
        if puerta not in sesion.usuario.puertas_permitidas:
            return "sin_permiso"
        # Interbloqueo: con permiso, la puerta no abre si la otra de la antecámara sigue abierta.
        otra = next(p for p in PUERTAS if p != puerta)
        return "bloqueado_interbloqueo" if self.puertas_abiertas[otra] else "autorizado"

    def enviar_solicitud(self, autorizacion: str | None, cuerpo: dict) -> tuple[int, dict]:
        sesion = self.sesion_desde_encabezado(autorizacion)
        request_id = self._validar_uuid(cuerpo.get("request_id"))
        puerta = self.resolver_puerta(cuerpo.get("door"))
        ahora = self.reloj()
        existente = self.solicitudes.get(request_id)
        if existente is not None:
            if existente.token != sesion.token:
                raise ErrorApi(403, "el UUID pertenece a otra sesión")
            return 409, existente.como_json(ahora)
        self.aplicar_fallo_forzado("access-requests")
        if not self.presencia[puerta]:
            raise ErrorApi(403, "no hay presencia en el PIR de la puerta")
        inicio = max(ahora, self.fin_cola)
        solicitud = SolicitudSimulada(
            request_id=request_id,
            token=sesion.token,
            puerta=puerta,
            aceptada=ahora,
            inicio=inicio,
            fin=inicio + self.duracion_operacion,
            resultado=self._decidir_resultado(sesion, puerta),
        )
        if inicio - ahora <= LIMITE_COLA_SEGUNDOS:
            self.fin_cola = solicitud.fin
        self.solicitudes[request_id] = solicitud
        return 202, solicitud.como_json(ahora)

    def consultar_solicitud(self, autorizacion: str | None, request_id: str) -> dict:
        sesion = self.sesion_desde_encabezado(autorizacion)
        request_id = self._validar_uuid(request_id)
        self.aplicar_fallo_forzado("access-requests/{id}")
        solicitud = self.solicitudes.get(request_id)
        if solicitud is None:
            raise ErrorApi(404, "solicitud no encontrada")
        if solicitud.token != sesion.token:
            raise ErrorApi(403, "el UUID pertenece a otra sesión")
        return solicitud.como_json(self.reloj())

    # --- Control del operador (/_sim) ---------------------------------------------

    def controlar(self, ruta: str, cuerpo: dict) -> dict:
        if ruta == "/_sim/presencia":
            puerta = self.resolver_puerta(cuerpo.get("door")) if self.modo == "central" or cuerpo.get("door") else self.puerta_nodo
            if not isinstance(cuerpo.get("present"), bool):
                raise ErrorApi(422, "present debe ser true o false")
            self.presencia[puerta] = cuerpo["present"]
        elif ruta == "/_sim/puerta":
            # Aquí sí se acepta cualquier puerta, también en modo nodo: el interbloqueo
            # depende del estado de la OTRA puerta, no de la que atiende el nodo.
            puerta = str(cuerpo.get("door") or self.puerta_nodo or "").strip().lower()
            if puerta not in PUERTAS:
                raise ErrorApi(422, "door debe ser 'exterior' o 'interior'")
            if not isinstance(cuerpo.get("open"), bool):
                raise ErrorApi(422, "open debe ser true o false")
            self.puertas_abiertas[puerta] = cuerpo["open"]
        elif ruta == "/_sim/resultado":
            resultado = cuerpo.get("result")
            if resultado not in RESULTADOS:
                raise ErrorApi(422, f"result debe ser uno de {', '.join(RESULTADOS)}")
            self.resultado_forzado = resultado
        elif ruta == "/_sim/fallo":
            endpoint = cuerpo.get("endpoint")
            estado = cuerpo.get("status")
            if endpoint not in ("sessions", "presence", "access-requests", "access-requests/{id}"):
                raise ErrorApi(422, "endpoint desconocido")
            if estado not in (429, 503):
                raise ErrorApi(422, "status debe ser 429 o 503")
            self.fallos[endpoint] = FalloForzado(estado, int(cuerpo.get("veces", 1)), int(cuerpo.get("retry_after", 1)))
        elif ruta != "/_sim/estado":
            raise ErrorApi(404, "ruta de control desconocida")
        return {
            "modo": self.modo,
            "puerta_nodo": self.puerta_nodo,
            "presencia": self.presencia,
            "puertas_abiertas": self.puertas_abiertas,
            "resultado_forzado": self.resultado_forzado,
            "fallos": {k: v.__dict__ for k, v in self.fallos.items()},
        }


def crear_manejador(estado: EstadoSimulador) -> type[BaseHTTPRequestHandler]:
    """Traduce HTTP a llamadas sobre ``EstadoSimulador``."""

    class ManejadorHttp(BaseHTTPRequestHandler):
        server_version = "ServidorSimuladoEquipo4/1.0"

        def log_message(self, formato: str, *args) -> None:
            print(f"[{self.log_date_time_string()}] {formato % args}")

        def _responder(self, codigo: int, datos: dict | None, encabezados: dict[str, str] | None = None) -> None:
            cuerpo = b"" if datos is None else json.dumps(datos, ensure_ascii=False).encode("utf-8")
            self.send_response(codigo)
            for nombre, valor in (encabezados or {}).items():
                self.send_header(nombre, valor)
            if datos is not None:
                self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(cuerpo)))
            self.end_headers()
            self.wfile.write(cuerpo)

        def _leer_json(self) -> dict:
            largo = int(self.headers.get("Content-Length") or 0)
            if largo == 0:
                return {}
            try:
                datos = json.loads(self.rfile.read(largo).decode("utf-8"))
            except (json.JSONDecodeError, UnicodeDecodeError):
                raise ErrorApi(422, "el cuerpo debe ser JSON válido") from None
            if not isinstance(datos, dict):
                raise ErrorApi(422, "el cuerpo debe ser un objeto JSON")
            return datos

        def _atender(self, metodo: str) -> None:
            url = urlparse(self.path)
            ruta = url.path.rstrip("/") or "/"
            consulta = parse_qs(url.query)
            auth = self.headers.get("Authorization")
            try:
                with estado.candado:
                    if metodo == "POST" and ruta == "/sessions":
                        self._responder(200, estado.iniciar_sesion(self._leer_json()))
                    elif metodo == "DELETE" and ruta == "/sessions":
                        estado.cerrar_sesion(auth)
                        self._responder(204, None)
                    elif metodo == "POST" and ruta == "/sessions/biometric/challenge":
                        self._responder(200, estado.solicitar_reto_biometrico(self._leer_json()))
                    elif metodo == "POST" and ruta == "/sessions/biometric":
                        self._responder(200, estado.iniciar_sesion_biometrica(self._leer_json()))
                    elif metodo == "GET" and ruta == "/presence":
                        door = consulta.get("door", [None])[0]
                        self._responder(200, estado.consultar_presencia(auth, door))
                    elif metodo == "POST" and ruta == "/access-requests":
                        codigo, datos = estado.enviar_solicitud(auth, self._leer_json())
                        self._responder(codigo, datos)
                    elif metodo == "GET" and ruta.startswith("/access-requests/"):
                        self._responder(200, estado.consultar_solicitud(auth, ruta.rsplit("/", 1)[1]))
                    elif ruta.startswith("/_sim/") and metodo in ("GET", "POST"):
                        self._responder(200, estado.controlar(ruta, self._leer_json() if metodo == "POST" else {}))
                    else:
                        raise ErrorApi(404, "ruta no encontrada")
            except ErrorApi as error:
                self._responder(error.estado, {"error": error.mensaje}, error.encabezados)

        def do_GET(self) -> None:  # noqa: N802 (nombre impuesto por http.server)
            self._atender("GET")

        def do_POST(self) -> None:  # noqa: N802
            self._atender("POST")

        def do_DELETE(self) -> None:  # noqa: N802
            self._atender("DELETE")

    return ManejadorHttp


def crear_servidor(estado: EstadoSimulador, host: str, puerto: int) -> ThreadingHTTPServer:
    return ThreadingHTTPServer((host, puerto), crear_manejador(estado))


def main(argumentos: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="Servidor simulado del Equipo 4 (temporal)")
    parser.add_argument("--modo", choices=("central", "nodo"), default="central",
                        help="central = Alternativa A; nodo = Alternativa B")
    parser.add_argument("--puerta", choices=PUERTAS, help="puerta que atiende el nodo (solo --modo nodo)")
    parser.add_argument("--host", default="127.0.0.1",
                        help="usa 0.0.0.0 para que el celular lo alcance en la red local")
    parser.add_argument("--puerto", type=int, default=8000)
    parser.add_argument("--duracion", type=float, default=1.5, help="segundos que tarda cada operación")
    parser.add_argument("--cert", help="certificado TLS (PEM) para servir HTTPS")
    parser.add_argument("--key", help="llave privada TLS (PEM)")
    args = parser.parse_args(argumentos)

    estado = EstadoSimulador(modo=args.modo, puerta_nodo=args.puerta, duracion_operacion=args.duracion)
    servidor = crear_servidor(estado, args.host, args.puerto)
    esquema = "http"
    if args.cert and args.key:
        contexto = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        contexto.minimum_version = ssl.TLSVersion.TLSv1_2
        contexto.load_cert_chain(args.cert, args.key)
        servidor.socket = contexto.wrap_socket(servidor.socket, server_side=True)
        esquema = "https"
    destino = f"puerta {args.puerta}" if args.modo == "nodo" else "ambas puertas (?door=)"
    print(f"Servidor simulado en {esquema}://{args.host}:{args.puerto}/ — modo {args.modo}, {destino}")
    try:
        servidor.serve_forever()
    except KeyboardInterrupt:
        print("\nServidor detenido.")
    finally:
        servidor.server_close()


if __name__ == "__main__":
    main()
