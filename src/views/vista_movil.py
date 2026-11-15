"""Vista POO: Clase VistaAplicacionMovil.

Implementa la interfaz gráfica móvil en Flet (Android APK / Desktop) adaptando
fielmente las pantallas, colores y estados del proyecto previo ControlAccesoLocal:
- 01_presence_standby.png        -> Estado de espera de presencia PIR (bloqueado)
- 02_presence_detected.png       -> Presencia PIR detectada (habilita continuar)
- 03_role_selection.png          -> Selección de rol (Usuario General, Servicio Técnico, Administrador)
- 04_general_user_login.png      -> Login Usuario General + Selección de Puerta
- 05_technical_service_login.png -> Login Servicio Técnico + Selección de Puerta
- 06_admin_login.png             -> Login Administrador + Selección de Puerta
- 07_access_granted_result.png   -> Resultado: ACCESO CONCEDIDO [OK]
- 08_no_permission_result.png    -> Resultado: ACCESO DENEGADO (Sin permisos) [X]
- 09_unrecognized_result.png     -> Resultado: ACCESO DENEGADO (No reconocido) [X]
- 10_system_error_result.png     -> Resultado: ERROR DEL SISTEMA (Fallo de red/timeout) [!]
"""
import os
import threading
from typing import Optional

try:
    import flet as ft
except ImportError:
    ft = None

from src.controllers.controlador_acceso import ControladorAccesoMovil
from src.models.solicitud_acceso import SolicitudAcceso
from src.models.respuesta_sistema import RespuestaSistema


class VistaAplicacionMovil:
    """Vista Orientada a Objetos en Flet para el subsistema móvil del Equipo 4."""

    # Paleta oficial recuperada de src/gui.py y wireframes de ControlAccesoLocal
    COLOR_PRIMARY: str = "#1a5490"
    COLOR_SUCCESS: str = "#27ae60"
    COLOR_DANGER: str = "#e74c3c"
    COLOR_WARNING: str = "#f39c12"
    COLOR_DARK_BG: str = "#1e1e1e"
    COLOR_CARD_BG: str = "#262626"
    COLOR_LIGHT_BOX: str = "#ecf0f1"
    COLOR_TEXT_LIGHT: str = "#ffffff"
    COLOR_TEXT_MUTED: str = "#b0b8c0"

    TIEMPO_RETORNO_SEGUNDOS: float = 3.5

    def __init__(self, controlador: ControladorAccesoMovil) -> None:
        self._controlador: ControladorAccesoMovil = controlador
        self._page: Optional["ft.Page"] = None
        self._timer_retorno: Optional[threading.Timer] = None
        self._mostrar_panel_simulacion: bool = False
        self._mostrar_preview_wireframe: bool = False
        self._mensaje_validacion_local: str = ""
        self._valor_id_temp: str = ""
        self._valor_clave_temp: str = ""

    def obtener_controlador(self) -> ControladorAccesoMovil:
        """Retorna el controlador asociado a la vista."""
        return self._controlador

    def inicializar_componentes(self, page: "ft.Page") -> None:
        """Configura la ventana móvil de Flet y renderiza el estado inicial."""
        self._page = page
        self._page.title = "Control de Acceso Móvil - Equipo 4"
        self._page.bgcolor = self.COLOR_DARK_BG
        self._page.padding = 0
        if hasattr(self._page, "window") and self._page.window is not None:
            self._page.window.width = 430
            self._page.window.height = 840
        else:
            self._page.window_width = 430
            self._page.window_height = 840
        self._page.scroll = "auto"

        self._controlador.verificar_sensor_pir()
        self.actualizar_interfaz()

    def actualizar_interfaz(self) -> None:
        """Reconstruye los controles de la página según el estado actual del controlador."""
        if self._page is None or ft is None:
            return

        self._page.controls.clear()

        estado = self._controlador.obtener_estado_vista()
        if estado in (
            ControladorAccesoMovil.ESTADO_STANDBY_PIR,
            ControladorAccesoMovil.ESTADO_PRESENCIA_DETECTADA,
        ):
            contenido_principal = self._construir_pantalla_presencia()
        elif estado == ControladorAccesoMovil.ESTADO_SELECCION_ROL:
            contenido_principal = self._construir_pantalla_seleccion_rol()
        elif estado == ControladorAccesoMovil.ESTADO_LOGIN:
            contenido_principal = self._construir_pantalla_login()
        elif estado == ControladorAccesoMovil.ESTADO_RESULTADO:
            contenido_principal = self._construir_pantalla_resultado()
        else:
            contenido_principal = self._construir_pantalla_presencia()

        layout = ft.Container(
            bgcolor=self.COLOR_DARK_BG,
            padding=16,
            content=ft.Column(
                spacing=12,
                horizontal_alignment="center",
                controls=[
                    self._construir_encabezado_superior(),
                    self._construir_selector_puerta_y_pir(),
                    self._construir_panel_simulacion_y_red(),
                    contenido_principal,
                    self._construir_tarjeta_trazabilidad_wireframe(),
                    self._construir_historial_reciente(),
                ],
            ),
        )

        self._page.controls.append(layout)
        self._page.update()

    # =========================================================================
    # SECCIONES TRANSVERSALES (ENCABEZADO, SELECTOR DE PUERTA Y SIMULACIÓN)
    # =========================================================================

    def _construir_encabezado_superior(self) -> "ft.Control":
        servicio = self._controlador.obtener_servicio_red()
        modo_txt = (
            "MODO SIMULACIÓN"
            if servicio.es_modo_simulacion()
            else f"RED LAN ({servicio.obtener_url_base()})"
        )
        color_modo = self.COLOR_WARNING if servicio.es_modo_simulacion() else self.COLOR_SUCCESS

        return ft.Container(
            bgcolor=self.COLOR_CARD_BG,
            border_radius=10,
            padding=12,
            content=ft.Row(
                alignment="spaceBetween",
                vertical_alignment="center",
                controls=[
                    ft.Column(
                        spacing=2,
                        controls=[
                            ft.Text(
                                "CONTROL DE ACCESO LOCAL",
                                size=14,
                                weight="bold",
                                color=self.COLOR_TEXT_LIGHT,
                            ),
                            ft.Text(
                                f"Equipo 4 • App Móvil POO • {modo_txt}",
                                size=11,
                                color=color_modo,
                            ),
                        ],
                    ),
                    ft.OutlinedButton(
                        text="Config / Simular",
                        on_click=self._alternar_panel_simulacion,
                    ),
                ],
            ),
        )

    def _construir_selector_puerta_y_pir(self) -> "ft.Control":
        puerta_actual = self._controlador.obtener_puerta_seleccionada()
        pir_activo = self._controlador.esta_presencia_detectada()

        color_ext = (
            self.COLOR_PRIMARY
            if puerta_actual == SolicitudAcceso.PUERTA_EXTERIOR
            else "#3a3a3a"
        )
        color_int = (
            self.COLOR_PRIMARY
            if puerta_actual == SolicitudAcceso.PUERTA_INTERIOR
            else "#3a3a3a"
        )

        texto_pir = (
            "SENSOR PIR: PRESENCIA DETECTADA"
            if pir_activo
            else "SENSOR PIR: SIN PRESENCIA (ESPERA)"
        )
        color_pir = self.COLOR_SUCCESS if pir_activo else self.COLOR_WARNING

        return ft.Container(
            bgcolor=self.COLOR_CARD_BG,
            border_radius=10,
            padding=12,
            content=ft.Column(
                spacing=8,
                horizontal_alignment="center",
                controls=[
                    ft.Text(
                        "SELECCIÓN DE PUERTA A SOLICITAR",
                        size=11,
                        weight="bold",
                        color=self.COLOR_TEXT_MUTED,
                    ),
                    ft.Row(
                        alignment="center",
                        spacing=8,
                        controls=[
                            ft.ElevatedButton(
                                text="Puerta Exterior",
                                bgcolor=color_ext,
                                color=self.COLOR_TEXT_LIGHT,
                                on_click=lambda _: self._evento_cambiar_puerta(
                                    SolicitudAcceso.PUERTA_EXTERIOR
                                ),
                            ),
                            ft.ElevatedButton(
                                text="Puerta Interior",
                                bgcolor=color_int,
                                color=self.COLOR_TEXT_LIGHT,
                                on_click=lambda _: self._evento_cambiar_puerta(
                                    SolicitudAcceso.PUERTA_INTERIOR
                                ),
                            ),
                        ],
                    ),
                    ft.Container(
                        bgcolor="#141414",
                        border_radius=6,
                        padding=8,
                        content=ft.Row(
                            alignment="spaceBetween",
                            vertical_alignment="center",
                            controls=[
                                ft.Text(
                                    texto_pir,
                                    size=11,
                                    weight="bold",
                                    color=color_pir,
                                ),
                                ft.OutlinedButton(
                                    text="Verificar PIR",
                                    on_click=self._evento_verificar_pir,
                                ),
                            ],
                        ),
                    ),
                ],
            ),
        )

    def _construir_panel_simulacion_y_red(self) -> "ft.Control":
        if not self._mostrar_panel_simulacion:
            return ft.Container()

        servicio = self._controlador.obtener_servicio_red()
        pir_ext = servicio.obtener_pir_simulado(SolicitudAcceso.PUERTA_EXTERIOR)
        pir_int = servicio.obtener_pir_simulado(SolicitudAcceso.PUERTA_INTERIOR)

        campo_url = ft.TextField(
            label="URL Servidor Nodo Central (HTTP REST)",
            value=servicio.obtener_url_base(),
            text_size=12,
            color=self.COLOR_TEXT_LIGHT,
            on_change=lambda e: servicio.configurar_conexion(e.control.value),
        )

        selector_escenario = ft.Dropdown(
            label="Respuesta Simulada del Servidor",
            value=servicio.obtener_escenario_simulado(),
            options=[
                ft.dropdown.Option(clave, etiqueta)
                for clave, etiqueta in ServicioRedAcceso_escenarios()
            ],
            on_change=self._evento_cambiar_escenario_simulado,
        )

        return ft.Container(
            bgcolor="#2c3e50",
            border_radius=10,
            padding=12,
            content=ft.Column(
                spacing=8,
                controls=[
                    ft.Text(
                        "PANEL DE RED LOCAL Y DEMOSTRACIÓN (EQUIPO 4)",
                        size=12,
                        weight="bold",
                        color=self.COLOR_TEXT_LIGHT,
                    ),
                    ft.Row(
                        alignment="spaceBetween",
                        controls=[
                            ft.Text(
                                "Modo Simulación Integrado:",
                                size=12,
                                color=self.COLOR_TEXT_LIGHT,
                            ),
                            ft.Switch(
                                value=servicio.es_modo_simulacion(),
                                on_change=self._evento_cambiar_modo_simulacion,
                            ),
                        ],
                    ),
                    campo_url,
                    ft.Text(
                        "Simular Sensor PIR por Puerta:",
                        size=11,
                        weight="bold",
                        color=self.COLOR_TEXT_MUTED,
                    ),
                    ft.Row(
                        alignment="spaceBetween",
                        controls=[
                            ft.ElevatedButton(
                                text=f"PIR Exterior: {'ACTIVO' if pir_ext else 'INACTIVO'}",
                                bgcolor=self.COLOR_SUCCESS if pir_ext else self.COLOR_DANGER,
                                color=self.COLOR_TEXT_LIGHT,
                                on_click=lambda _: self._evento_toggle_pir_simulado(
                                    SolicitudAcceso.PUERTA_EXTERIOR
                                ),
                            ),
                            ft.ElevatedButton(
                                text=f"PIR Interior: {'ACTIVO' if pir_int else 'INACTIVO'}",
                                bgcolor=self.COLOR_SUCCESS if pir_int else self.COLOR_DANGER,
                                color=self.COLOR_TEXT_LIGHT,
                                on_click=lambda _: self._evento_toggle_pir_simulado(
                                    SolicitudAcceso.PUERTA_INTERIOR
                                ),
                            ),
                        ],
                    ),
                    selector_escenario,
                    ft.Text(
                        "Credenciales de prueba en servidor: "
                        "General (1001 / 1234, solo Exterior) | "
                        "Técnico (2001 / 5678, ambas) | "
                        "Admin (9001 / 0000, ambas)",
                        size=11,
                        color=self.COLOR_LIGHT_BOX,
                    ),
                ],
            ),
        )

    # =========================================================================
    # PANTALLAS PRINCIPALES ADAPTADAS DE LOS WIREFRAMES (01 A 10)
    # =========================================================================

    def _construir_pantalla_presencia(self) -> "ft.Control":
        """Pantallas 01_presence_standby.png y 02_presence_detected.png."""
        pir_activo = self._controlador.esta_presencia_detectada()
        puerta_nombre = SolicitudAcceso.PUERTAS_VALIDAS.get(
            self._controlador.obtener_puerta_seleccionada(), "Puerta"
        )

        texto_estado = (
            "Presencia detectada" if pir_activo else "Detectando presencia..."
        )
        color_estado = self.COLOR_SUCCESS if pir_activo else self.COLOR_WARNING
        color_circulo = self.COLOR_SUCCESS if pir_activo else "#cfd4d8"
        texto_instruccion = (
            f"Sensor PIR activo en {puerta_nombre}.\nPresione 'Continuar' para seleccionar su rol."
            if pir_activo
            else f"Esperando presencia en el sensor PIR de:\n{puerta_nombre}\n(Solicitud bloqueada hasta detectar presencia)"
        )

        return ft.Container(
            bgcolor=self.COLOR_CARD_BG,
            border_radius=12,
            padding=24,
            content=ft.Column(
                spacing=20,
                horizontal_alignment="center",
                controls=[
                    ft.Container(
                        bgcolor=self.COLOR_LIGHT_BOX,
                        padding=10,
                        border_radius=4,
                        content=ft.Text(
                            "SISTEMA DE CONTROL DE ACCESO",
                            size=18,
                            weight="bold",
                            color=self.COLOR_PRIMARY,
                            text_align="center",
                        ),
                    ),
                    ft.Container(
                        bgcolor=self.COLOR_LIGHT_BOX,
                        padding=8,
                        border_radius=4,
                        content=ft.Text(
                            texto_estado,
                            size=15,
                            weight="bold",
                            color=color_estado,
                            text_align="center",
                        ),
                    ),
                    ft.Container(
                        width=96,
                        height=96,
                        bgcolor=self.COLOR_LIGHT_BOX,
                        border_radius=8,
                        alignment=ft.alignment.center if hasattr(ft, "alignment") else None,
                        padding=18,
                        content=ft.Container(
                            width=60,
                            height=60,
                            bgcolor=color_circulo,
                            border_radius=30,
                            border=ft.border.all(4, self.COLOR_PRIMARY)
                            if hasattr(ft, "border")
                            else None,
                        ),
                    ),
                    ft.Text(
                        texto_instruccion,
                        size=12,
                        color=self.COLOR_TEXT_LIGHT,
                        text_align="center",
                    ),
                    ft.ElevatedButton(
                        text="Continuar a Selección de Rol",
                        bgcolor=self.COLOR_PRIMARY if pir_activo else "#555555",
                        color=self.COLOR_TEXT_LIGHT,
                        disabled=not pir_activo,
                        on_click=self._evento_avanzar_a_roles,
                    ),
                ],
            ),
        )

    def _construir_pantalla_seleccion_rol(self) -> "ft.Control":
        """Pantalla 03_role_selection.png."""
        return ft.Container(
            bgcolor=self.COLOR_CARD_BG,
            border_radius=12,
            padding=24,
            content=ft.Column(
                spacing=16,
                horizontal_alignment="center",
                controls=[
                    ft.Container(
                        bgcolor=self.COLOR_LIGHT_BOX,
                        padding=10,
                        border_radius=4,
                        content=ft.Text(
                            "Seleccione su rol",
                            size=20,
                            weight="bold",
                            color=self.COLOR_PRIMARY,
                        ),
                    ),
                    ft.Container(
                        bgcolor=self.COLOR_LIGHT_BOX,
                        padding=6,
                        border_radius=4,
                        content=ft.Text(
                            "Seleccione el tipo de usuario para continuar",
                            size=12,
                            color="#2c3e50",
                        ),
                    ),
                    ft.ElevatedButton(
                        text="USUARIO GENERAL",
                        width=280,
                        height=48,
                        bgcolor=self.COLOR_PRIMARY,
                        color=self.COLOR_TEXT_LIGHT,
                        on_click=lambda _: self._evento_seleccionar_rol("general"),
                    ),
                    ft.ElevatedButton(
                        text="SERVICIO TECNICO",
                        width=280,
                        height=48,
                        bgcolor=self.COLOR_PRIMARY,
                        color=self.COLOR_TEXT_LIGHT,
                        on_click=lambda _: self._evento_seleccionar_rol("technical"),
                    ),
                    ft.ElevatedButton(
                        text="ADMINISTRADOR",
                        width=280,
                        height=48,
                        bgcolor=self.COLOR_PRIMARY,
                        color=self.COLOR_TEXT_LIGHT,
                        on_click=lambda _: self._evento_seleccionar_rol("admin"),
                    ),
                    ft.Row(
                        alignment="start",
                        controls=[
                            ft.OutlinedButton(
                                text="<- Atrás",
                                on_click=lambda _: self._evento_regresar_inicio(),
                            )
                        ],
                    ),
                ],
            ),
        )

    def _construir_pantalla_login(self) -> "ft.Control":
        """Pantallas 04_general_user_login.png, 05_technical_service_login.png y 06_admin_login.png."""
        sesion = self._controlador.obtener_sesion_actual()
        etiqueta_rol = sesion.obtener_etiqueta_rol()
        puerta_nombre = SolicitudAcceso.PUERTAS_VALIDAS.get(
            self._controlador.obtener_puerta_seleccionada(), ""
        )
        pir_activo = self._controlador.esta_presencia_detectada()

        self._campo_id = ft.TextField(
            label="Identificador (ej. 1001, 2001, 9001)",
            value=self._valor_id_temp,
            color=self.COLOR_TEXT_LIGHT,
            on_change=self._actualizar_id_temp,
        )
        self._campo_clave = ft.TextField(
            label="Contraseña / PIN (4 a 6 dígitos)",
            value=self._valor_clave_temp,
            password=True,
            can_reveal_password=True,
            color=self.COLOR_TEXT_LIGHT,
            on_change=self._actualizar_clave_temp,
        )

        controles_login = [
            ft.Container(
                bgcolor=self.COLOR_LIGHT_BOX,
                padding=10,
                border_radius=4,
                content=ft.Text(
                    f"Login - {etiqueta_rol}",
                    size=18,
                    weight="bold",
                    color=self.COLOR_PRIMARY,
                    text_align="center",
                ),
            ),
            ft.Text(
                f" Destino: {puerta_nombre}",
                size=12,
                weight="bold",
                color=self.COLOR_SUCCESS if pir_activo else self.COLOR_DANGER,
            ),
            self._campo_id,
            self._campo_clave,
            ft.Row(
                alignment="center",
                spacing=6,
                controls=[
                    ft.OutlinedButton(
                        text="Demo 1001",
                        on_click=lambda _: self._autocompletar_demo("1001", "1234"),
                    ),
                    ft.OutlinedButton(
                        text="Demo 2001",
                        on_click=lambda _: self._autocompletar_demo("2001", "5678"),
                    ),
                    ft.OutlinedButton(
                        text="Demo 9001",
                        on_click=lambda _: self._autocompletar_demo("9001", "0000"),
                    ),
                ],
            ),
        ]

        if self._mensaje_validacion_local:
            controles_login.append(
                ft.Text(
                    self._mensaje_validacion_local,
                    size=12,
                    color=self.COLOR_WARNING,
                    text_align="center",
                )
            )

        controles_login.append(
            ft.Row(
                alignment="center",
                spacing=12,
                controls=[
                    ft.ElevatedButton(
                        text="Validar",
                        bgcolor=self.COLOR_SUCCESS if pir_activo else "#555555",
                        color=self.COLOR_TEXT_LIGHT,
                        disabled=not pir_activo,
                        on_click=self._evento_enviar_solicitud,
                    ),
                    ft.ElevatedButton(
                        text="Cancelar",
                        bgcolor="#7f8c8d",
                        color=self.COLOR_TEXT_LIGHT,
                        on_click=self._evento_cancelar_login,
                    ),
                ],
            )
        )

        return ft.Container(
            bgcolor=self.COLOR_CARD_BG,
            border_radius=12,
            padding=24,
            content=ft.Column(
                spacing=14,
                horizontal_alignment="center",
                controls=controles_login,
            ),
        )

    def _construir_pantalla_resultado(self) -> "ft.Control":
        """Pantallas 07_access_granted_result.png a 10_system_error_result.png."""
        respuesta = self._controlador.obtener_ultima_respuesta()
        if respuesta is None:
            return self._construir_pantalla_presencia()

        codigo = respuesta.obtener_codigo_resultado()
        if codigo == RespuestaSistema.AUTORIZADO:
            color_estado = self.COLOR_SUCCESS
        elif codigo == RespuestaSistema.ERROR_SISTEMA:
            color_estado = self.COLOR_WARNING
        else:
            color_estado = self.COLOR_DANGER

        return ft.Container(
            bgcolor=self.COLOR_CARD_BG,
            border_radius=12,
            padding=24,
            content=ft.Column(
                spacing=16,
                horizontal_alignment="center",
                controls=[
                    ft.Container(
                        bgcolor=self.COLOR_LIGHT_BOX,
                        padding=14,
                        border_radius=6,
                        content=ft.Text(
                            respuesta.obtener_simbolo_estado(),
                            size=44,
                            weight="bold",
                            color=color_estado,
                            text_align="center",
                        ),
                    ),
                    ft.Container(
                        bgcolor=self.COLOR_LIGHT_BOX,
                        padding=8,
                        border_radius=4,
                        content=ft.Text(
                            respuesta.obtener_titulo_estado(),
                            size=20,
                            weight="bold",
                            color=color_estado,
                            text_align="center",
                        ),
                    ),
                    ft.Container(
                        bgcolor=self.COLOR_LIGHT_BOX,
                        padding=8,
                        border_radius=4,
                        content=ft.Text(
                            respuesta.obtener_mensaje(),
                            size=14,
                            color="#2c3e50",
                            text_align="center",
                        ),
                    ),
                    ft.Container(
                        bgcolor=self.COLOR_LIGHT_BOX,
                        padding=4,
                        border_radius=4,
                        content=ft.Text(
                            respuesta.obtener_timestamp(),
                            size=12,
                            color="#7f8c8d",
                        ),
                    ),
                    ft.Text(
                        f"Retornando automáticamente al estado estable en {self.TIEMPO_RETORNO_SEGUNDOS}s...",
                        size=11,
                        color=self.COLOR_TEXT_MUTED,
                        text_align="center",
                    ),
                    ft.OutlinedButton(
                        text="Volver al Estado Estable Ahora",
                        on_click=lambda _: self._evento_regresar_inicio(),
                    ),
                ],
            ),
        )

    def _construir_tarjeta_trazabilidad_wireframe(self) -> "ft.Control":
        wireframe_actual = self._controlador.obtener_wireframe_actual()
        ruta_wf = os.path.abspath(
            os.path.join(
                os.path.dirname(__file__),
                "..",
                "..",
                "assets",
                "wireframes",
                wireframe_actual,
            )
        )

        controles_wf = [
            ft.Row(
                alignment="spaceBetween",
                vertical_alignment="center",
                controls=[
                    ft.Text(
                        f"Wireframe activo: {wireframe_actual}",
                        size=11,
                        color=self.COLOR_TEXT_MUTED,
                    ),
                    ft.OutlinedButton(
                        text="Ver/Ocultar PNG Original",
                        on_click=self._alternar_preview_wireframe,
                    ),
                ],
            )
        ]

        if self._mostrar_preview_wireframe and os.path.exists(ruta_wf):
            controles_wf.append(
                ft.Image(
                    src=ruta_wf,
                    width=340,
                    fit=ft.ImageFit.CONTAIN if hasattr(ft, "ImageFit") else None,
                )
            )

        return ft.Container(
            bgcolor=self.COLOR_CARD_BG,
            border_radius=8,
            padding=10,
            content=ft.Column(
                spacing=6,
                horizontal_alignment="center",
                controls=controles_wf,
            ),
        )

    def _construir_historial_reciente(self) -> "ft.Control":
        historial = self._controlador.obtener_historial_intentos()
        if not historial:
            return ft.Container()

        items = [
            ft.Text(
                f"• [{r.obtener_timestamp()}] {r.obtener_puerta()} -> "
                f"{r.obtener_titulo_estado()} ({r.obtener_codigo_resultado()})",
                size=11,
                color=self.COLOR_TEXT_MUTED,
            )
            for r in historial[:4]
        ]

        return ft.Container(
            bgcolor=self.COLOR_CARD_BG,
            border_radius=8,
            padding=10,
            content=ft.Column(
                spacing=4,
                controls=[
                    ft.Text(
                        "BITÁCORA RECIENTE DE RESPUESTAS DE RED:",
                        size=11,
                        weight="bold",
                        color=self.COLOR_TEXT_LIGHT,
                    ),
                    *items,
                ],
            ),
        )

    # =========================================================================
    # MANEJADORES DE EVENTOS Y TEMPORIZADOR DE ESTADO ESTABLE
    # =========================================================================

    def _cancelar_timer_retorno(self) -> None:
        if self._timer_retorno is not None:
            self._timer_retorno.cancel()
            self._timer_retorno = None

    def _programar_retorno_estado_estable(self) -> None:
        self._cancelar_timer_retorno()
        self._timer_retorno = threading.Timer(
            self.TIEMPO_RETORNO_SEGUNDOS,
            self._ejecutar_retorno_automatico,
        )
        self._timer_retorno.daemon = True
        self._timer_retorno.start()

    def _ejecutar_retorno_automatico(self) -> None:
        self._valor_id_temp = ""
        self._valor_clave_temp = ""
        self._mensaje_validacion_local = ""
        self._controlador.regresar_estado_estable()
        try:
            self.actualizar_interfaz()
        except Exception:
            pass

    def _alternar_panel_simulacion(self, _e=None) -> None:
        self._mostrar_panel_simulacion = not self._mostrar_panel_simulacion
        self.actualizar_interfaz()

    def _alternar_preview_wireframe(self, _e=None) -> None:
        self._mostrar_preview_wireframe = not self._mostrar_preview_wireframe
        self.actualizar_interfaz()

    def _evento_cambiar_puerta(self, nueva_puerta: str) -> None:
        self._cancelar_timer_retorno()
        self._controlador.seleccionar_puerta(nueva_puerta)
        if not self._controlador.esta_presencia_detectada():
            self._controlador.regresar_estado_estable()
        self.actualizar_interfaz()

    def _evento_verificar_pir(self, _e=None) -> None:
        self._controlador.verificar_sensor_pir()
        self.actualizar_interfaz()

    def _evento_cambiar_modo_simulacion(self, e) -> None:
        servicio = self._controlador.obtener_servicio_red()
        servicio.establecer_modo_simulacion(bool(e.control.value))
        self._controlador.verificar_sensor_pir()
        self.actualizar_interfaz()

    def _evento_toggle_pir_simulado(self, puerta: str) -> None:
        servicio = self._controlador.obtener_servicio_red()
        estado_actual = servicio.obtener_pir_simulado(puerta)
        servicio.configurar_pir_simulado(puerta, not estado_actual)
        self._controlador.verificar_sensor_pir()
        if not self._controlador.esta_presencia_detectada():
            self._controlador.regresar_estado_estable()
        self.actualizar_interfaz()

    def _evento_cambiar_escenario_simulado(self, e) -> None:
        servicio = self._controlador.obtener_servicio_red()
        servicio.establecer_escenario_simulado(str(e.control.value))
        self._controlador.verificar_sensor_pir()
        self.actualizar_interfaz()

    def _evento_avanzar_a_roles(self, _e=None) -> None:
        self._mensaje_validacion_local = ""
        self._controlador.avanzar_a_seleccion_rol()
        self.actualizar_interfaz()

    def _evento_seleccionar_rol(self, rol: str) -> None:
        self._mensaje_validacion_local = ""
        self._valor_id_temp = ""
        self._valor_clave_temp = ""
        self._controlador.seleccionar_rol_usuario(rol)
        self.actualizar_interfaz()

    def _actualizar_id_temp(self, e) -> None:
        self._valor_id_temp = str(e.control.value or "")

    def _actualizar_clave_temp(self, e) -> None:
        self._valor_clave_temp = str(e.control.value or "")

    def _autocompletar_demo(self, identificador: str, clave: str) -> None:
        self._valor_id_temp = identificador
        self._valor_clave_temp = clave
        self._mensaje_validacion_local = ""
        self.actualizar_interfaz()

    def _evento_enviar_solicitud(self, _e=None) -> None:
        identificador = self._valor_id_temp.strip()
        clave = self._valor_clave_temp.strip()

        if not identificador or not clave:
            self._mensaje_validacion_local = "Complete el identificador y la contraseña."
            self.actualizar_interfaz()
            return

        self._mensaje_validacion_local = ""
        self._controlador.procesar_solicitud_acceso(identificador, clave)
        self.actualizar_interfaz()
        self._programar_retorno_estado_estable()

    def _evento_cancelar_login(self, _e=None) -> None:
        self._valor_id_temp = ""
        self._valor_clave_temp = ""
        self._mensaje_validacion_local = ""
        self._controlador.volver_a_seleccion_rol()
        self.actualizar_interfaz()

    def _evento_regresar_inicio(self) -> None:
        self._cancelar_timer_retorno()
        self._valor_id_temp = ""
        self._valor_clave_temp = ""
        self._mensaje_validacion_local = ""
        self._controlador.regresar_estado_estable()
        self.actualizar_interfaz()


def ServicioRedAcceso_escenarios() -> list[tuple[str, str]]:
    """Auxiliar para poblar las opciones de simulación en el Dropdown de Flet."""
    from src.services.servicio_red import ServicioRedAcceso

    return list(ServicioRedAcceso.ESCENARIOS_SIMULACION.items())
