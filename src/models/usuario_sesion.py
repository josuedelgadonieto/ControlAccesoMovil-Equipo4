"""Modelo POO: Clase UsuarioSesion.

Recupera y adapta los tres roles oficiales del proyecto original ControlAccesoLocal
(src/access_logic.py y src/gui.py):
- "general"   -> "USUARIO GENERAL"
- "technical" -> "SERVICIO TECNICO"
- "admin"     -> "ADMINISTRADOR"
"""


class UsuarioSesion:
    """Representa los datos de identificación capturados en la sesión móvil activa."""

    ROLES_VALIDOS: dict[str, str] = {
        "general": "USUARIO GENERAL",
        "technical": "SERVICIO TECNICO",
        "admin": "ADMINISTRADOR",
    }

    def __init__(
        self,
        identificador: str = "",
        clave: str = "",
        rol: str = "general",
    ) -> None:
        self._identificador: str = identificador.strip()
        self._clave: str = clave.strip()
        self._rol: str = rol if rol in self.ROLES_VALIDOS else "general"

    def obtener_identificador(self) -> str:
        """Retorna el identificador o matrícula del usuario."""
        return self._identificador

    def establecer_identificador(self, identificador: str) -> None:
        """Actualiza el identificador del usuario eliminando espacios."""
        self._identificador = str(identificador or "").strip()

    def obtener_clave(self) -> str:
        """Retorna la clave o PIN capturado."""
        return self._clave

    def establecer_clave(self, clave: str) -> None:
        """Actualiza la clave o PIN capturado."""
        self._clave = str(clave or "").strip()

    def obtener_rol(self) -> str:
        """Retorna la clave interna del rol ('general', 'technical', 'admin')."""
        return self._rol

    def establecer_rol(self, rol: str) -> None:
        """Establece el rol si pertenece a los roles válidos del sistema."""
        if rol not in self.ROLES_VALIDOS:
            raise ValueError(f"Rol inválido: {rol}. Use uno de {list(self.ROLES_VALIDOS.keys())}")
        self._rol = rol

    def obtener_etiqueta_rol(self) -> str:
        """Retorna el nombre legible del rol para mostrar en pantalla."""
        return self.ROLES_VALIDOS.get(self._rol, "USUARIO GENERAL")

    def validar_formato_credenciales(self) -> bool:
        """Valida que exista identificador y que la clave tenga entre 4 y 6 caracteres (RF-02)."""
        id_valido = len(self._identificador) > 0
        clave_valida = 4 <= len(self._clave) <= 6
        rol_valido = self._rol in self.ROLES_VALIDOS
        return id_valido and clave_valida and rol_valido

    def limpiar_credenciales(self) -> None:
        """Limpia los datos sensibles al volver al estado estable (RF-04 / RF-18)."""
        self._identificador = ""
        self._clave = ""
        self._rol = "general"
