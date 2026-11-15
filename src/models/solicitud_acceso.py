"""Modelo POO: Clase SolicitudAcceso.

Empaqueta la petición de apertura que se envía por red local hacia el nodo central.
Soporta explícitamente las dos puertas requeridas por el proyecto final:
- PUERTA_EXTERIOR
- PUERTA_INTERIOR
"""
from datetime import datetime
import uuid
from src.models.usuario_sesion import UsuarioSesion


class SolicitudAcceso:
    """Representa una transacción de solicitud de acceso hacia una puerta específica."""

    PUERTA_EXTERIOR: str = "PUERTA_EXTERIOR"
    PUERTA_INTERIOR: str = "PUERTA_INTERIOR"

    PUERTAS_VALIDAS: dict[str, str] = {
        "PUERTA_EXTERIOR": "Puerta Exterior (Acceso Principal)",
        "PUERTA_INTERIOR": "Puerta Interior (Laboratorio / Área Restringida)",
    }

    def __init__(
        self,
        usuario: UsuarioSesion,
        puerta_destino: str,
        metodo_captura: str = "app_movil",
    ) -> None:
        if puerta_destino not in self.PUERTAS_VALIDAS:
            raise ValueError(f"Puerta inválida: {puerta_destino}")

        self._id_solicitud: str = str(uuid.uuid4())[:8]
        self._usuario: UsuarioSesion = usuario
        self._puerta_destino: str = puerta_destino
        self._timestamp: str = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
        self._metodo_captura: str = metodo_captura

    def obtener_id_solicitud(self) -> str:
        """Retorna el identificador único de la solicitud."""
        return self._id_solicitud

    def obtener_usuario(self) -> UsuarioSesion:
        """Retorna la referencia al objeto UsuarioSesion asociado."""
        return self._usuario

    def obtener_puerta_destino(self) -> str:
        """Retorna el código de la puerta solicitada ('PUERTA_EXTERIOR' o 'PUERTA_INTERIOR')."""
        return self._puerta_destino

    def obtener_nombre_puerta(self) -> str:
        """Retorna la descripción legible de la puerta."""
        return self.PUERTAS_VALIDAS.get(self._puerta_destino, self._puerta_destino)

    def obtener_timestamp(self) -> str:
        """Retorna la marca de tiempo de creación de la solicitud."""
        return self._timestamp

    def obtener_metodo_captura(self) -> str:
        """Retorna el mecanismo de autenticación reportado al servidor."""
        return self._metodo_captura

    def es_solicitud_valida(self) -> bool:
        """Verifica que las credenciales tengan formato válido y la puerta sea válida."""
        return (
            self._usuario is not None
            and self._usuario.validar_formato_credenciales()
            and self._puerta_destino in self.PUERTAS_VALIDAS
        )

    def serializar_json(self) -> dict:
        """Convierte la solicitud en un diccionario JSON listo para transmisión HTTP.

        Nota de arquitectura: La aplicación móvil NO evalúa permisos localmente;
        únicamente transmite la estructura serializada al nodo validador.
        """
        return {
            "id_solicitud": self._id_solicitud,
            "identificador": self._usuario.obtener_identificador(),
            "clave": self._usuario.obtener_clave(),
            "rol_seleccionado": self._usuario.obtener_rol(),
            "puerta": self._puerta_destino,
            "metodo_captura": self._metodo_captura,
            "timestamp": self._timestamp,
        }
