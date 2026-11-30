"""Servicio POO: Clase ServicioRedAcceso.

Cliente HTTP REST encargado de comunicarse en red local con el servidor/nodo
central de control de acceso. Cumple con las restricciones de la rúbrica:
1. Consulta el estado de presencia del sensor PIR de cada puerta antes de permitir la captura.
2. Envía el objeto SolicitudAcceso serializado en JSON por red local.
3. NUNCA decide permisos localmente ni controla directamente actuadores/motores.
4. Maneja de forma controlada fallos de red, timeouts o respuestas inválidas devolviendo
   un objeto RespuestaSistema con código 'error_sistema' (10_system_error_result.png).
"""
from datetime import datetime
import json
import time
import urllib.request
import urllib.error

try:
    import requests
except ImportError:
    requests = None

from src.models.solicitud_acceso import SolicitudAcceso
from src.models.respuesta_sistema import RespuestaSistema


class ServicioRedAcceso:
    """Gestiona las peticiones HTTP JSON hacia el nodo central de Control de Acceso."""

    ESCENARIOS_SIMULACION: dict[str, str] = {
        "auto": "Simulación de Nodo Remoto (según catálogo del servidor)",
        "autorizado": "Forzar Respuesta Remota: ACCESO CONCEDIDO (07)",
        "sin_permiso": "Forzar Respuesta Remota: SIN PERMISO (08)",
        "no_reconocido": "Forzar Respuesta Remota: NO RECONOCIDO (09)",
        "error_sistema": "Forzar Fallo de Red / Timeout HTTP (10)",
    }

    def __init__(
        self,
        url_base: str = "http://127.0.0.1:8000",
        timeout_segundos: float = 2.0,
        modo_simulacion: bool = True,
    ) -> None:
        self._url_base: str = url_base.rstrip("/")
        self._timeout_segundos: float = timeout_segundos
        self._modo_simulacion: bool = modo_simulacion
        self._ruta_pir: str = "/api/v1/pir/{puerta}"
        self._ruta_acceso: str = "/api/v1/acceso"
        self._estado_pir_simulado: dict[str, bool] = {
            SolicitudAcceso.PUERTA_EXTERIOR: True,
            SolicitudAcceso.PUERTA_INTERIOR: True,
        }
        self._escenario_simulado: str = "auto"

    def configurar_rutas_api(
        self,
        ruta_pir: str = "/api/v1/pir/{puerta}",
        ruta_acceso: str = "/api/v1/acceso",
    ) -> None:
        """Permite adaptar las rutas de endpoints HTTP al integrar con el servidor central."""
        if ruta_pir and "{puerta}" in ruta_pir:
            self._ruta_pir = "/" + ruta_pir.lstrip("/")
        if ruta_acceso:
            self._ruta_acceso = "/" + ruta_acceso.lstrip("/")

    def configurar_conexion(self, url_base: str, timeout_segundos: float = 2.0) -> None:
        """Actualiza la URL del servidor en red local y el tiempo máximo de espera (RNF-06)."""
        self._url_base = str(url_base or "http://127.0.0.1:8000").strip().rstrip("/")
        self._timeout_segundos = max(0.5, float(timeout_segundos))

    def obtener_url_base(self) -> str:
        """Retorna la URL base configurada del servidor central."""
        return self._url_base

    def obtener_timeout_segundos(self) -> float:
        """Retorna el timeout configurado en segundos."""
        return self._timeout_segundos

    def establecer_modo_simulacion(self, activo: bool) -> None:
        """Activa o desactiva el modo de simulación de transporte para demostración."""
        self._modo_simulacion = bool(activo)

    def es_modo_simulacion(self) -> bool:
        """Indica si el cliente opera con respuestas simuladas o red HTTP real."""
        return self._modo_simulacion

    def configurar_pir_simulado(self, puerta: str, activo: bool) -> None:
        """Permite simular en demostración si el sensor PIR de una puerta detecta presencia."""
        if puerta in self._estado_pir_simulado:
            self._estado_pir_simulado[puerta] = bool(activo)

    def obtener_pir_simulado(self, puerta: str) -> bool:
        """Retorna el estado simulado del sensor PIR para la puerta indicada."""
        return bool(self._estado_pir_simulado.get(puerta, False))

    def establecer_escenario_simulado(self, escenario: str) -> None:
        """Define el escenario de respuesta del nodo simulado."""
        if escenario in self.ESCENARIOS_SIMULACION:
            self._escenario_simulado = escenario

    def obtener_escenario_simulado(self) -> str:
        """Retorna el escenario simulado actual."""
        return self._escenario_simulado

    def verificar_conexion_servidor(self) -> tuple[bool, str]:
        """Ejecuta un diagnóstico rápido (Healthcheck) hacia el nodo central en red local."""
        if self._modo_simulacion:
            if self._escenario_simulado == "error_sistema":
                return False, "Fallo de red simulado activo"
            return True, "Modo simulación activo (Nodo emulado OK)"

        inicio = time.perf_counter()
        try:
            self._ejecutar_get_json(f"{self._url_base}/api/v1/health")
            ms = int((time.perf_counter() - inicio) * 1000)
            return True, f"Conectado a {self._url_base} ({ms} ms)"
        except Exception:
            try:
                ruta_respaldo = self._ruta_pir.format(
                    puerta=SolicitudAcceso.PUERTA_EXTERIOR
                )
                self._ejecutar_get_json(f"{self._url_base}{ruta_respaldo}")
                ms = int((time.perf_counter() - inicio) * 1000)
                return True, f"Conectado a {self._url_base} ({ms} ms)"
            except Exception as error:
                return False, f"Inalcanzable ({self._url_base}): {error}"

    def consultar_presencia_pir(self, puerta: str) -> tuple[bool, bool]:
        """Consulta al sistema si el sensor PIR de la puerta seleccionada detecta presencia (RF-08).

        Retorna:
            tuple[bool, bool]: (presencia_detectada, error_comunicacion)
        """
        if self._modo_simulacion:
            if self._escenario_simulado == "error_sistema":
                return False, True
            return self.obtener_pir_simulado(puerta), False

        ruta = self._ruta_pir.format(puerta=puerta)
        endpoint = f"{self._url_base}{ruta}"
        try:
            datos = self._ejecutar_get_json(endpoint)
            presencia = bool(
                datos.get(
                    "presencia_detectada",
                    datos.get("pir_activo", datos.get("activo", False)),
                )
            )
            return presencia, False
        except Exception:
            return False, True

    def enviar_solicitud_acceso(self, solicitud: SolicitudAcceso) -> RespuestaSistema:
        """Envía la SolicitudAcceso en JSON al nodo central y retorna la RespuestaSistema.

        La aplicación móvil NO evalúa permisos localmente; únicamente transmite la
        solicitud y procesa la respuesta o captura errores de red de forma controlada.
        """
        puerta = solicitud.obtener_puerta_destino()
        payload = solicitud.serializar_json()

        if self._modo_simulacion:
            return self._simular_respuesta_nodo_remoto(payload)

        endpoint = f"{self._url_base}{self._ruta_acceso}"
        try:
            datos_respuesta = self._ejecutar_post_json(endpoint, payload)
            return RespuestaSistema.desde_json(datos_respuesta)
        except Exception as error:
            return RespuestaSistema.crear_error_red(
                puerta=puerta,
                detalle_error=f"Sin conexión al nodo {self._url_base}: {error}",
            )

    def _ejecutar_get_json(self, url: str) -> dict:
        """Ejecuta una petición HTTP GET usando requests o urllib como respaldo."""
        if requests is not None:
            resp = requests.get(url, timeout=self._timeout_segundos)
            resp.raise_for_status()
            return resp.json()

        req = urllib.request.Request(url, method="GET")
        with urllib.request.urlopen(req, timeout=self._timeout_segundos) as response:
            return json.loads(response.read().decode("utf-8"))

    def _ejecutar_post_json(self, url: str, payload: dict) -> dict:
        """Ejecuta una petición HTTP POST JSON usando requests o urllib como respaldo."""
        if requests is not None:
            resp = requests.post(url, json=payload, timeout=self._timeout_segundos)
            resp.raise_for_status()
            return resp.json()

        data_bytes = json.dumps(payload).encode("utf-8")
        req = urllib.request.Request(
            url,
            data=data_bytes,
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        with urllib.request.urlopen(req, timeout=self._timeout_segundos) as response:
            return json.loads(response.read().decode("utf-8"))

    def _simular_respuesta_nodo_remoto(self, payload: dict) -> RespuestaSistema:
        """Emula la respuesta JSON que devolvería el servidor central en modo demostración."""
        puerta = str(payload.get("puerta", SolicitudAcceso.PUERTA_EXTERIOR))
        identificador = str(payload.get("identificador", ""))
        clave = str(payload.get("clave", ""))
        rol = str(payload.get("rol_seleccionado", "general"))
        hora = datetime.now().strftime("%H:%M:%S")
        etiqueta_puerta = SolicitudAcceso.PUERTAS_VALIDAS.get(puerta, puerta)

        if self._escenario_simulado == "error_sistema":
            return RespuestaSistema.crear_error_red(
                puerta=puerta,
                detalle_error="Timeout simulado en red local (2.0s excedidos)",
            )
        if self._escenario_simulado == "autorizado":
            return RespuestaSistema(
                codigo_resultado=RespuestaSistema.AUTORIZADO,
                autorizado=True,
                mensaje=f"Bienvenido {identificador}\n{etiqueta_puerta}",
                puerta=puerta,
                timestamp=hora,
            )
        if self._escenario_simulado == "sin_permiso":
            return RespuestaSistema(
                codigo_resultado=RespuestaSistema.SIN_PERMISO,
                autorizado=False,
                mensaje=f"Usuario sin permisos\n({etiqueta_puerta})",
                puerta=puerta,
                timestamp=hora,
            )
        if self._escenario_simulado == "no_reconocido":
            return RespuestaSistema(
                codigo_resultado=RespuestaSistema.NO_RECONOCIDO,
                autorizado=False,
                mensaje="Usuario no reconocido",
                puerta=puerta,
                timestamp=hora,
            )

        # Escenario 'auto': emula la base de datos remota del servidor mock + db_squema.sql
        catalogo_remoto_simulado = {
            # Usuarios originales de scripts_db/db_squema.sql (ControlAccesoLocal)
            ("1111", "123123"): {
                "nombre": "Usuario General Prueba",
                "rol": "general",
                "activo": True,
                "puertas": [SolicitudAcceso.PUERTA_EXTERIOR],
            },
            ("1112", "112233"): {
                "nombre": "Administrador Prueba",
                "rol": "admin",
                "activo": True,
                "puertas": [
                    SolicitudAcceso.PUERTA_EXTERIOR,
                    SolicitudAcceso.PUERTA_INTERIOR,
                ],
            },
            ("1113", "332211"): {
                "nombre": "Servicio Técnico Prueba",
                "rol": "technical",
                "activo": True,
                "puertas": [
                    SolicitudAcceso.PUERTA_EXTERIOR,
                    SolicitudAcceso.PUERTA_INTERIOR,
                ],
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
                "puertas": [SolicitudAcceso.PUERTA_EXTERIOR],
            },
            ("2001", "5678"): {
                "nombre": "Soporte Técnico 2001",
                "rol": "technical",
                "activo": True,
                "puertas": [
                    SolicitudAcceso.PUERTA_EXTERIOR,
                    SolicitudAcceso.PUERTA_INTERIOR,
                ],
            },
            ("9001", "0000"): {
                "nombre": "Administrador 9001",
                "rol": "admin",
                "activo": True,
                "puertas": [
                    SolicitudAcceso.PUERTA_EXTERIOR,
                    SolicitudAcceso.PUERTA_INTERIOR,
                ],
            },
        }

        registro = catalogo_remoto_simulado.get((identificador, clave))
        if registro is None:
            return RespuestaSistema(
                codigo_resultado=RespuestaSistema.NO_RECONOCIDO,
                autorizado=False,
                mensaje="Usuario no reconocido",
                puerta=puerta,
                timestamp=hora,
            )

        es_admin = registro["rol"] == "admin"
        rol_coincide = es_admin or registro["rol"] == rol
        tiene_permiso_puerta = puerta in registro["puertas"]

        if not registro.get("activo", True) or not rol_coincide or not tiene_permiso_puerta:
            return RespuestaSistema(
                codigo_resultado=RespuestaSistema.SIN_PERMISO,
                autorizado=False,
                mensaje=f"Usuario sin permisos\n({etiqueta_puerta})",
                puerta=puerta,
                timestamp=hora,
            )

        return RespuestaSistema(
            codigo_resultado=RespuestaSistema.AUTORIZADO,
            autorizado=True,
            mensaje=f"Bienvenido\n{registro['nombre']}\n[{etiqueta_puerta}]",
            puerta=puerta,
            timestamp=hora,
        )
