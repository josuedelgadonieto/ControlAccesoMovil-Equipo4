"""Controlador POO: Clase ControladorAccesoMovil.

Coordina el ciclo de vida de una operación de acceso desde la aplicación móvil,
adaptando el flujo original de `src/access_flow.py` y `src/gui.py`:
1. Estado de espera de presencia PIR (`01_presence_standby.png`).
2. Habilitación al detectar presencia en el PIR de la puerta seleccionada (`02_presence_detected.png`).
3. Selección de rol de usuario (`03_role_selection.png`).
4. Captura de credenciales y puerta destino (`04`, `05`, `06`).
5. Empaquetado de `SolicitudAcceso` y envío por red mediante `ServicioRedAcceso`.
6. Recepción de `RespuestaSistema` (`07`, `08`, `09`, `10`).
7. Retorno automático al estado estable (`regresar_estado_estable()`).
"""
from typing import Optional
from src.models.usuario_sesion import UsuarioSesion
from src.models.solicitud_acceso import SolicitudAcceso
from src.models.respuesta_sistema import RespuestaSistema
from src.services.servicio_red import ServicioRedAcceso


class ControladorAccesoMovil:
    """Orquesta las transiciones de estado y la comunicación entre la Vista y el Servicio de Red."""

    ESTADO_STANDBY_PIR: str = "STANDBY_PIR"
    ESTADO_PRESENCIA_DETECTADA: str = "PRESENCIA_DETECTADA"
    ESTADO_SELECCION_ROL: str = "SELECCION_ROL"
    ESTADO_LOGIN: str = "LOGIN"
    ESTADO_RESULTADO: str = "RESULTADO"

    WIREFRAMES_LOGIN_POR_ROL: dict[str, str] = {
        "general": "04_general_user_login.png",
        "technical": "05_technical_service_login.png",
        "admin": "06_admin_login.png",
    }

    def __init__(self, servicio_red: ServicioRedAcceso) -> None:
        self._sesion_actual: UsuarioSesion = UsuarioSesion()
        self._servicio_red: ServicioRedAcceso = servicio_red
        self._puerta_seleccionada: str = SolicitudAcceso.PUERTA_EXTERIOR
        self._presencia_pir_detectada: bool = False
        self._error_pir_red: bool = False
        self._estado_vista_actual: str = self.ESTADO_STANDBY_PIR
        self._ultima_respuesta: Optional[RespuestaSistema] = None
        self._historial_intentos: list[RespuestaSistema] = []
        self._operacion_en_curso: bool = False
        self.verificar_sensor_pir()

    def obtener_sesion_actual(self) -> UsuarioSesion:
        """Retorna el objeto UsuarioSesion de la sesión actual."""
        return self._sesion_actual

    def obtener_servicio_red(self) -> ServicioRedAcceso:
        """Retorna la instancia de ServicioRedAcceso utilizada."""
        return self._servicio_red

    def obtener_puerta_seleccionada(self) -> str:
        """Retorna el código de la puerta seleccionada actualmente."""
        return self._puerta_seleccionada

    def seleccionar_puerta(self, puerta: str) -> bool:
        """Cambia la puerta seleccionada ('PUERTA_EXTERIOR' o 'PUERTA_INTERIOR') y verifica su PIR."""
        if puerta not in SolicitudAcceso.PUERTAS_VALIDAS:
            return False
        self._puerta_seleccionada = puerta
        self.verificar_sensor_pir()
        return True

    def esta_presencia_detectada(self) -> bool:
        """Indica si el sensor PIR de la puerta seleccionada detecta presencia."""
        return self._presencia_pir_detectada

    def hay_error_pir_red(self) -> bool:
        """Indica si hubo un error de red al consultar el sensor PIR."""
        return self._error_pir_red

    def esta_operacion_en_curso(self) -> bool:
        """Indica si ya existe una validación activa en curso (RNF-10)."""
        return self._operacion_en_curso

    def obtener_estado_vista(self) -> str:
        """Retorna el identificador del estado visual actual."""
        return self._estado_vista_actual

    def obtener_wireframe_actual(self) -> str:
        """Retorna el nombre del archivo wireframe original asociado al estado actual."""
        if self._estado_vista_actual == self.ESTADO_STANDBY_PIR:
            return "01_presence_standby.png"
        if self._estado_vista_actual == self.ESTADO_PRESENCIA_DETECTADA:
            return "02_presence_detected.png"
        if self._estado_vista_actual == self.ESTADO_SELECCION_ROL:
            return "03_role_selection.png"
        if self._estado_vista_actual == self.ESTADO_LOGIN:
            rol = self._sesion_actual.obtener_rol()
            return self.WIREFRAMES_LOGIN_POR_ROL.get(rol, "04_general_user_login.png")
        if self._estado_vista_actual == self.ESTADO_RESULTADO and self._ultima_respuesta:
            return self._ultima_respuesta.obtener_wireframe_asociado()
        return "01_presence_standby.png"

    def obtener_ultima_respuesta(self) -> Optional[RespuestaSistema]:
        """Retorna la última RespuestaSistema recibida."""
        return self._ultima_respuesta

    def obtener_historial_intentos(self) -> list[RespuestaSistema]:
        """Retorna la lista histórica de respuestas recibidas en la sesión."""
        return list(self._historial_intentos)

    def verificar_sensor_pir(self) -> bool:
        """Consulta al sistema el estado del sensor PIR para la puerta seleccionada.

        Si el controlador está en la pantalla inicial, actualiza automáticamente entre
        STANDBY_PIR (01_presence_standby.png) y PRESENCIA_DETECTADA (02_presence_detected.png).
        """
        presencia, error_red = self._servicio_red.consultar_presencia_pir(
            self._puerta_seleccionada
        )
        self._presencia_pir_detectada = presencia
        self._error_pir_red = error_red

        if self._estado_vista_actual in (
            self.ESTADO_STANDBY_PIR,
            self.ESTADO_PRESENCIA_DETECTADA,
        ):
            self._estado_vista_actual = (
                self.ESTADO_PRESENCIA_DETECTADA
                if presencia
                else self.ESTADO_STANDBY_PIR
            )
        return presencia

    def avanzar_a_seleccion_rol(self) -> bool:
        """Avanza a la pantalla de selección de rol únicamente si el PIR detecta presencia."""
        if not self.verificar_sensor_pir():
            self._estado_vista_actual = self.ESTADO_STANDBY_PIR
            return False
        self._estado_vista_actual = self.ESTADO_SELECCION_ROL
        return True

    def seleccionar_rol_usuario(self, rol: str) -> bool:
        """Guarda el rol elegido ('general', 'technical', 'admin') y pasa a la pantalla de Login."""
        if not self._presencia_pir_detectada:
            self._estado_vista_actual = self.ESTADO_STANDBY_PIR
            return False
        try:
            self._sesion_actual.establecer_rol(rol)
            self._estado_vista_actual = self.ESTADO_LOGIN
            return True
        except ValueError:
            return False

    def volver_a_seleccion_rol(self) -> None:
        """Cancela la captura actual de login y regresa a la pantalla de selección de rol."""
        self._sesion_actual.establecer_identificador("")
        self._sesion_actual.establecer_clave("")
        if self.verificar_sensor_pir():
            self._estado_vista_actual = self.ESTADO_SELECCION_ROL
        else:
            self._estado_vista_actual = self.ESTADO_STANDBY_PIR

    def procesar_solicitud_acceso(
        self, identificador: str, clave: str
    ) -> RespuestaSistema:
        """Empaqueta los datos en una SolicitudAcceso y la envía mediante ServicioRedAcceso.

        Verifica primero exclusión mutua (RNF-10) y que el sensor PIR siga activo.
        """
        if self._operacion_en_curso:
            return RespuestaSistema.crear_error_red(
                puerta=self._puerta_seleccionada,
                detalle_error="Ya hay una solicitud de acceso en proceso",
            )

        self._operacion_en_curso = True
        try:
            if not self.verificar_sensor_pir():
                if self._error_pir_red:
                    respuesta_error = RespuestaSistema.crear_error_red(
                        puerta=self._puerta_seleccionada,
                        detalle_error="No se pudo verificar el sensor PIR en la red local",
                    )
                else:
                    respuesta_error = RespuestaSistema(
                        codigo_resultado=RespuestaSistema.SIN_PERMISO,
                        autorizado=False,
                        mensaje="Sensor PIR sin presencia activa.\nAcérquese a la puerta solicitada.",
                        puerta=self._puerta_seleccionada,
                    )
                self._registrar_resultado_y_cambiar_estado(respuesta_error)
                return respuesta_error

            self._sesion_actual.establecer_identificador(identificador)
            self._sesion_actual.establecer_clave(clave)

            if not self._sesion_actual.validar_formato_credenciales():
                respuesta_invalida = RespuestaSistema(
                    codigo_resultado=RespuestaSistema.NO_RECONOCIDO,
                    autorizado=False,
                    mensaje="Formato inválido: Ingrese ID y clave de 4 a 6 caracteres",
                    puerta=self._puerta_seleccionada,
                )
                self._registrar_resultado_y_cambiar_estado(respuesta_invalida)
                return respuesta_invalida

            solicitud = SolicitudAcceso(
                usuario=self._sesion_actual,
                puerta_destino=self._puerta_seleccionada,
                metodo_captura="app_movil",
            )
            respuesta = self._servicio_red.enviar_solicitud_acceso(solicitud)
            self._registrar_resultado_y_cambiar_estado(respuesta)
            return respuesta
        finally:
            self._operacion_en_curso = False

    def regresar_estado_estable(self) -> None:
        """Limpia credenciales y retorna la aplicación al estado inicial estable (RF-04 / RF-18)."""
        self._sesion_actual.limpiar_credenciales()
        self._ultima_respuesta = None
        self._estado_vista_actual = self.ESTADO_STANDBY_PIR
        self.verificar_sensor_pir()

    def _registrar_resultado_y_cambiar_estado(
        self, respuesta: RespuestaSistema
    ) -> None:
        """Almacena la respuesta y posiciona la vista en el estado RESULTADO."""
        self._ultima_respuesta = respuesta
        self._historial_intentos.insert(0, respuesta)
        if len(self._historial_intentos) > 15:
            self._historial_intentos.pop()
        self._estado_vista_actual = self.ESTADO_RESULTADO
