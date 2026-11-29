"""Modelo POO: Clase RespuestaSistema.

Representa la respuesta emitida por el servidor/nodo central tras procesar una
SolicitudAcceso. Conserva los 4 estados oficiales de `src/access_logic.py` y
`src/gui.py` del repositorio original ControlAccesoLocal, asociados a sus wireframes:
- "autorizado"     -> 07_access_granted_result.png
- "sin_permiso"    -> 08_no_permission_result.png
- "no_reconocido"  -> 09_unrecognized_result.png
- "error_sistema"  -> 10_system_error_result.png
"""
from datetime import datetime


class RespuestaSistema:
    """Encapsula el dictamen del sistema central para su visualización en la app móvil."""

    AUTORIZADO: str = "autorizado"
    SIN_PERMISO: str = "sin_permiso"
    NO_RECONOCIDO: str = "no_reconocido"
    ERROR_SISTEMA: str = "error_sistema"

    MAPA_WIREFRAMES: dict[str, str] = {
        "autorizado": "07_access_granted_result.png",
        "sin_permiso": "08_no_permission_result.png",
        "no_reconocido": "09_unrecognized_result.png",
        "error_sistema": "10_system_error_result.png",
    }

    MAPA_SIMBOLOS: dict[str, str] = {
        "autorizado": "[OK]",
        "sin_permiso": "[X]",
        "no_reconocido": "[X]",
        "error_sistema": "[!]",
    }

    MAPA_TITULOS: dict[str, str] = {
        "autorizado": "ACCESO CONCEDIDO",
        "sin_permiso": "ACCESO DENEGADO",
        "no_reconocido": "ACCESO DENEGADO",
        "error_sistema": "ERROR DEL SISTEMA",
    }

    def __init__(
        self,
        codigo_resultado: str,
        autorizado: bool,
        mensaje: str,
        puerta: str,
        timestamp: str = "",
    ) -> None:
        codigo_limpio = (
            codigo_resultado
            if codigo_resultado in self.MAPA_WIREFRAMES
            else self.ERROR_SISTEMA
        )
        self._codigo_resultado: str = codigo_limpio
        self._autorizado: bool = bool(autorizado and codigo_limpio == self.AUTORIZADO)
        self._mensaje: str = mensaje
        self._puerta: str = puerta
        self._timestamp: str = timestamp or datetime.now().strftime("%H:%M:%S")
        self._wireframe_asociado: str = self.MAPA_WIREFRAMES[codigo_limpio]

    def obtener_codigo_resultado(self) -> str:
        """Retorna el código ('autorizado', 'sin_permiso', 'no_reconocido', 'error_sistema')."""
        return self._codigo_resultado

    def fue_autorizado(self) -> bool:
        """Indica si el servidor autorizó la apertura de la puerta."""
        return self._autorizado

    def obtener_mensaje(self) -> str:
        """Retorna el mensaje descriptivo del resultado."""
        return self._mensaje

    def obtener_puerta(self) -> str:
        """Retorna la puerta asociada a la respuesta."""
        return self._puerta

    def obtener_timestamp(self) -> str:
        """Retorna la hora del resultado en formato HH:MM:SS."""
        return self._timestamp

    def obtener_wireframe_asociado(self) -> str:
        """Retorna el nombre del archivo wireframe original correspondiente."""
        return self._wireframe_asociado

    def obtener_simbolo_estado(self) -> str:
        """Retorna el símbolo visual ('[OK]', '[X]', '[!]') idéntico a gui.py."""
        return self.MAPA_SIMBOLOS.get(self._codigo_resultado, "[!]")

    def obtener_titulo_estado(self) -> str:
        """Retorna el título principal del estado idéntico a gui.py."""
        return self.MAPA_TITULOS.get(self._codigo_resultado, "ERROR DEL SISTEMA")

    @classmethod
    def desde_json(cls, datos: dict) -> "RespuestaSistema":
        """Construye una instancia de RespuestaSistema a partir de un diccionario JSON.

        Soporta tanto 'codigo_resultado' como el alias 'resultado' usado en access_logic.py.
        """
        codigo_raw = datos.get("codigo_resultado") or datos.get("resultado") or cls.ERROR_SISTEMA
        codigo = str(codigo_raw).strip().lower()
        autorizado = bool(datos.get("autorizado", codigo == cls.AUTORIZADO))
        mensaje = str(
            datos.get("mensaje")
            or cls.MAPA_TITULOS.get(codigo, "Respuesta recibida del servidor")
        )
        puerta = str(datos.get("puerta", "PUERTA_EXTERIOR"))
        timestamp = str(datos.get("timestamp", datetime.now().strftime("%H:%M:%S")))
        return cls(
            codigo_resultado=codigo,
            autorizado=autorizado,
            mensaje=mensaje,
            puerta=puerta,
            timestamp=timestamp,
        )

    @classmethod
    def crear_error_red(cls, puerta: str, detalle_error: str) -> "RespuestaSistema":
        """Construye un objeto de error controlado cuando falla la comunicación en red."""
        return cls(
            codigo_resultado=cls.ERROR_SISTEMA,
            autorizado=False,
            mensaje=f"Intente más tarde\n({detalle_error})",
            puerta=puerta,
            timestamp=datetime.now().strftime("%H:%M:%S"),
        )
