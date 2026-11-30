"""Servidor Mock de Red Local para demostración independiente del Equipo 4.

Expone los endpoints REST esperados por `ServicioRedAcceso`:
- GET  /api/v1/pir/{puerta}        -> Devuelve si el sensor PIR detecta presencia en la puerta.
- POST /api/v1/pir/{puerta}        -> Permite cambiar el estado del sensor PIR en pruebas.
- POST /api/v1/acceso              -> Recibe SolicitudAcceso en JSON, valida permisos por puerta
                                      y rol, y devuelve un JSON compatible con RespuestaSistema.

Funciona con FastAPI/Uvicorn si están instalados o mediante `http.server` de la
biblioteca estándar de Python para que siempre pueda ejecutarse sin dependencias externas.
"""
from datetime import datetime
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
from urllib.parse import urlparse


class NodoCentralSimulado:
    """Encapsula el estado y catálogo del nodo validador en red local para pruebas."""

    def __init__(self) -> None:
        self._estado_pir: dict[str, bool] = {
            "PUERTA_EXTERIOR": True,
            "PUERTA_INTERIOR": True,
        }
        self._usuarios: dict[tuple[str, str], dict] = {
            # Usuarios oficiales de scripts_db/db_squema.sql (ControlAccesoLocal)
            ("1111", "123123"): {
                "nombre": "Usuario General Prueba",
                "rol": "general",
                "activo": True,
                "puertas": ["PUERTA_EXTERIOR"],
            },
            ("1112", "112233"): {
                "nombre": "Administrador Prueba",
                "rol": "admin",
                "activo": True,
                "puertas": ["PUERTA_EXTERIOR", "PUERTA_INTERIOR"],
            },
            ("1113", "332211"): {
                "nombre": "Servicio Técnico Prueba",
                "rol": "technical",
                "activo": True,
                "puertas": ["PUERTA_EXTERIOR", "PUERTA_INTERIOR"],
            },
            ("1121", "321321"): {
                "nombre": "Usuario Sin Permisos",
                "rol": "general",
                "activo": True,
                "puertas": [],
            },
            # Usuarios cortos de demostración rápida Equipo 4
            ("1001", "1234"): {
                "nombre": "Usuario General 1001",
                "rol": "general",
                "activo": True,
                "puertas": ["PUERTA_EXTERIOR"],
            },
            ("2001", "5678"): {
                "nombre": "Servicio Técnico 2001",
                "rol": "technical",
                "activo": True,
                "puertas": ["PUERTA_EXTERIOR", "PUERTA_INTERIOR"],
            },
            ("9001", "0000"): {
                "nombre": "Administrador 9001",
                "rol": "admin",
                "activo": True,
                "puertas": ["PUERTA_EXTERIOR", "PUERTA_INTERIOR"],
            },
        }

    def consultar_pir(self, puerta: str) -> dict:
        activa = bool(self._estado_pir.get(puerta, False))
        return {
            "puerta": puerta,
            "presencia_detectada": activa,
            "timestamp": datetime.now().strftime("%H:%M:%S"),
        }

    def configurar_pir(self, puerta: str, activa: bool) -> dict:
        if puerta in self._estado_pir:
            self._estado_pir[puerta] = bool(activa)
        return self.consultar_pir(puerta)

    def evaluar_solicitud(self, datos: dict) -> dict:
        identificador = str(datos.get("identificador", "")).strip()
        clave = str(datos.get("clave", "")).strip()
        rol_seleccionado = str(datos.get("rol_seleccionado", "general")).strip()
        puerta = str(datos.get("puerta", "PUERTA_EXTERIOR")).strip()
        hora = datetime.now().strftime("%H:%M:%S")

        if not self._estado_pir.get(puerta, False):
            return {
                "codigo_resultado": "sin_permiso",
                "autorizado": False,
                "mensaje": f"Sensor PIR inactivo en {puerta}",
                "puerta": puerta,
                "timestamp": hora,
            }

        usuario = self._usuarios.get((identificador, clave))
        if usuario is None:
            return {
                "codigo_resultado": "no_reconocido",
                "autorizado": False,
                "mensaje": "Usuario no reconocido",
                "puerta": puerta,
                "timestamp": hora,
            }

        es_admin = usuario["rol"] == "admin"
        rol_valido = es_admin or usuario["rol"] == rol_seleccionado
        tiene_permiso_puerta = puerta in usuario["puertas"]

        if not usuario.get("activo") or not rol_valido or not tiene_permiso_puerta:
            return {
                "codigo_resultado": "sin_permiso",
                "autorizado": False,
                "mensaje": f"Usuario sin permisos para {puerta}",
                "puerta": puerta,
                "timestamp": hora,
            }

        return {
            "codigo_resultado": "autorizado",
            "autorizado": True,
            "mensaje": f"Bienvenido\n{usuario['nombre']}\n({puerta})",
            "puerta": puerta,
            "timestamp": hora,
        }


NODO_SIMULADO = NodoCentralSimulado()

# Integración opcional con FastAPI si se ejecuta mediante uvicorn
try:
    from fastapi import FastAPI, Body

    app = FastAPI(
        title="Servidor Simulado de Control de Acceso - Equipo 4",
        version="1.0.0",
    )

    @app.get("/api/v1/health")
    def get_health():
        return {"status": "ok", "servicio": "NodoCentralSimulado-Equipo4"}

    @app.get("/api/v1/pir/{puerta}")
    def get_pir(puerta: str):
        return NODO_SIMULADO.consultar_pir(puerta)

    @app.post("/api/v1/pir/{puerta}")
    def set_pir(puerta: str, payload: dict = Body(...)):
        activa = bool(payload.get("presencia_detectada", True))
        return NODO_SIMULADO.configurar_pir(puerta, activa)

    @app.post("/api/v1/acceso")
    def post_acceso(payload: dict = Body(...)):
        return NODO_SIMULADO.evaluar_solicitud(payload)

except ImportError:
    app = None


class ManejadorHTTP(BaseHTTPRequestHandler):
    """Servidor HTTP ligero basado en la biblioteca estándar de Python."""

    def _enviar_json(self, status_code: int, payload: dict) -> None:
        cuerpo = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status_code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(cuerpo)))
        self.end_headers()
        self.wfile.write(cuerpo)

    def do_GET(self) -> None:
        ruta = urlparse(self.path).path
        if ruta == "/api/v1/health":
            self._enviar_json(
                200, {"status": "ok", "servicio": "NodoCentralSimulado-Equipo4"}
            )
            return
        if ruta.startswith("/api/v1/pir/"):
            puerta = ruta.split("/api/v1/pir/")[-1]
            self._enviar_json(200, NODO_SIMULADO.consultar_pir(puerta))
            return
        self._enviar_json(404, {"error": "Endpoint no encontrado"})

    def do_POST(self) -> None:
        ruta = urlparse(self.path).path
        longitud = int(self.headers.get("Content-Length", 0))
        cuerpo_raw = self.rfile.read(longitud).decode("utf-8") if longitud > 0 else "{}"
        datos = json.loads(cuerpo_raw or "{}")

        if ruta == "/api/v1/acceso":
            resultado = NODO_SIMULADO.evaluar_solicitud(datos)
            self._enviar_json(200, resultado)
            return

        if ruta.startswith("/api/v1/pir/"):
            puerta = ruta.split("/api/v1/pir/")[-1]
            activa = bool(datos.get("presencia_detectada", True))
            self._enviar_json(200, NODO_SIMULADO.configurar_pir(puerta, activa))
            return

        self._enviar_json(404, {"error": "Endpoint no encontrado"})


def iniciar_servidor_http(host: str = "127.0.0.1", port: int = 8000) -> None:
    servidor = HTTPServer((host, port), ManejadorHTTP)
    print(f"[SERVIDOR SIMULADO EQUIPO 4] Escuchando en http://{host}:{port}")
    print("  • GET  /api/v1/pir/PUERTA_EXTERIOR")
    print("  • GET  /api/v1/pir/PUERTA_INTERIOR")
    print("  • POST /api/v1/acceso")
    try:
        servidor.serve_forever()
    except KeyboardInterrupt:
        print("\n[SERVIDOR SIMULADO] Detenido.")
        servidor.server_close()


if __name__ == "__main__":
    iniciar_servidor_http()
