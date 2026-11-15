"""Pruebas automatizadas de la arquitectura POO y del flujo de acceso móvil (Equipo 4).

Verifica los 5 criterios técnicos de la aplicación móvil:
1. Adaptación de wireframes originales (01 a 10).
2. Identificación de usuario (ID, Clave, Rol) y selección de puerta (Exterior / Interior).
3. Habilitación condicionada a detección de presencia en sensor PIR.
4. Comunicación en red HTTP JSON real y simulada sin lógica de permisos local.
5. Manejo controlado de errores de red y retorno automático al estado estable.
"""
from http.server import HTTPServer
import os
import sys
import threading
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from src.models.usuario_sesion import UsuarioSesion
from src.models.solicitud_acceso import SolicitudAcceso
from src.models.respuesta_sistema import RespuestaSistema
from src.services.servicio_red import ServicioRedAcceso
from src.controllers.controlador_acceso import ControladorAccesoMovil
from src.views.vista_movil import VistaAplicacionMovil
from mock_server.servidor_simulado import ManejadorHTTP, NODO_SIMULADO


class PruebasSubsistemaMovilEquipo4(unittest.TestCase):

    def test_01_bloqueo_sin_presencia_pir(self) -> None:
        """Mientras no haya presencia PIR, la app permanece en 01_presence_standby y bloquea el avance."""
        servicio = ServicioRedAcceso(modo_simulacion=True)
        servicio.configurar_pir_simulado(SolicitudAcceso.PUERTA_EXTERIOR, False)
        controlador = ControladorAccesoMovil(servicio)

        self.assertFalse(controlador.esta_presencia_detectada())
        self.assertEqual(controlador.obtener_wireframe_actual(), "01_presence_standby.png")
        self.assertFalse(controlador.avanzar_a_seleccion_rol())
        self.assertEqual(
            controlador.obtener_estado_vista(),
            ControladorAccesoMovil.ESTADO_STANDBY_PIR,
        )

    def test_02_habilitacion_con_presencia_y_seleccion_puerta(self) -> None:
        """Con presencia PIR activa (02_presence_detected), habilita selección de rol y login por puerta."""
        servicio = ServicioRedAcceso(modo_simulacion=True)
        servicio.configurar_pir_simulado(SolicitudAcceso.PUERTA_INTERIOR, True)
        controlador = ControladorAccesoMovil(servicio)

        self.assertTrue(controlador.seleccionar_puerta(SolicitudAcceso.PUERTA_INTERIOR))
        self.assertTrue(controlador.esta_presencia_detectada())
        self.assertEqual(controlador.obtener_wireframe_actual(), "02_presence_detected.png")

        self.assertTrue(controlador.avanzar_a_seleccion_rol())
        self.assertEqual(controlador.obtener_wireframe_actual(), "03_role_selection.png")

        self.assertTrue(controlador.seleccionar_rol_usuario("technical"))
        self.assertEqual(
            controlador.obtener_wireframe_actual(),
            "05_technical_service_login.png",
        )

    def test_03_comunicacion_json_con_servidor_simulado(self) -> None:
        """Verifica la serialización JSON de SolicitudAcceso, evaluación en NodoCentralSimulado y retorno a estado estable."""
        NODO_SIMULADO.configurar_pir("PUERTA_EXTERIOR", True)
        NODO_SIMULADO.configurar_pir("PUERTA_INTERIOR", True)

        servicio = ServicioRedAcceso(
            url_base="http://127.0.0.1:8000",
            timeout_segundos=2.0,
            modo_simulacion=True,
        )
        controlador = ControladorAccesoMovil(servicio)

        # Caso A: Usuario General (1001) solicita Puerta Exterior -> Autorizado (07)
        controlador.seleccionar_puerta(SolicitudAcceso.PUERTA_EXTERIOR)
        controlador.avanzar_a_seleccion_rol()
        controlador.seleccionar_rol_usuario("general")
        resp_ok = controlador.procesar_solicitud_acceso("1001", "1234")
        self.assertTrue(resp_ok.fue_autorizado())
        self.assertEqual(
            controlador.obtener_wireframe_actual(),
            "07_access_granted_result.png",
        )

        # Verificación directa contra el motor JSON del servidor mock (mock_server/servidor_simulado.py)
        solicitud_json = SolicitudAcceso(
            usuario=controlador.obtener_sesion_actual(),
            puerta_destino=SolicitudAcceso.PUERTA_EXTERIOR,
        ).serializar_json()
        dictamen_servidor = RespuestaSistema.desde_json(
            NODO_SIMULADO.evaluar_solicitud(solicitud_json)
        )
        self.assertTrue(dictamen_servidor.fue_autorizado())

        # Retorno a estado estable limpia credenciales
        controlador.regresar_estado_estable()
        self.assertEqual(
            controlador.obtener_sesion_actual().obtener_identificador(), ""
        )
        self.assertEqual(
            controlador.obtener_wireframe_actual(), "02_presence_detected.png"
        )

        # Caso B: Usuario General (1001) solicita Puerta Interior -> Sin permiso (08)
        controlador.seleccionar_puerta(SolicitudAcceso.PUERTA_INTERIOR)
        controlador.avanzar_a_seleccion_rol()
        controlador.seleccionar_rol_usuario("general")
        resp_denegado = controlador.procesar_solicitud_acceso("1001", "1234")
        self.assertFalse(resp_denegado.fue_autorizado())
        self.assertEqual(
            resp_denegado.obtener_codigo_resultado(),
            RespuestaSistema.SIN_PERMISO,
        )
        self.assertEqual(
            controlador.obtener_wireframe_actual(),
            "08_no_permission_result.png",
        )

    def test_04_manejo_controlado_error_red(self) -> None:
        """Si el servidor no responde, captura el error y muestra 10_system_error_result.png sin colapsar."""
        servicio = ServicioRedAcceso(
            url_base="http://127.0.0.1:59999",
            timeout_segundos=0.5,
            modo_simulacion=False,
        )
        # Simulamos que había presencia previa y el nodo cae al enviar la solicitud
        solicitud = SolicitudAcceso(
            usuario=UsuarioSesion("1001", "1234", "general"),
            puerta_destino=SolicitudAcceso.PUERTA_EXTERIOR,
        )
        respuesta = servicio.enviar_solicitud_acceso(solicitud)
        self.assertFalse(respuesta.fue_autorizado())
        self.assertEqual(
            respuesta.obtener_codigo_resultado(),
            RespuestaSistema.ERROR_SISTEMA,
        )
        self.assertEqual(
            respuesta.obtener_wireframe_asociado(),
            "10_system_error_result.png",
        )

    def test_05_integracion_vista_controlador_poo(self) -> None:
        """Verifica que VistaAplicacionMovil coordine eventos con ControladorAccesoMovil y retorne al estado estable."""
        servicio = ServicioRedAcceso(modo_simulacion=True)
        controlador = ControladorAccesoMovil(servicio)
        vista = VistaAplicacionMovil(controlador=controlador)

        self.assertIs(vista.obtener_controlador(), controlador)

        # Seleccionar Puerta Interior, avanzar a roles, elegir admin y enviar solicitud
        vista._evento_cambiar_puerta(SolicitudAcceso.PUERTA_INTERIOR)
        self.assertEqual(
            controlador.obtener_puerta_seleccionada(),
            SolicitudAcceso.PUERTA_INTERIOR,
        )

        vista._evento_avanzar_a_roles()
        self.assertEqual(
            controlador.obtener_estado_vista(),
            ControladorAccesoMovil.ESTADO_SELECCION_ROL,
        )

        vista._evento_seleccionar_rol("admin")
        self.assertEqual(
            controlador.obtener_wireframe_actual(),
            "06_admin_login.png",
        )

        vista._autocompletar_demo("9001", "0000")
        vista._evento_enviar_solicitud()
        self.assertEqual(
            controlador.obtener_wireframe_actual(),
            "07_access_granted_result.png",
        )

        # Regresar manualmente al estado estable y cancelar el temporizador en curso
        vista._evento_regresar_inicio()
        self.assertEqual(
            controlador.obtener_sesion_actual().obtener_identificador(),
            "",
        )
        self.assertEqual(
            controlador.obtener_wireframe_actual(),
            "02_presence_detected.png",
        )


if __name__ == "__main__":
    unittest.main()
