"""Punto de entrada principal de la Aplicación Móvil de Control de Acceso (Equipo 4).

Compatible con:
- Ejecución en escritorio/móvil con Flet: `flet run main.py`
- Ejecución directa con Python:           `python main.py`
- Compilación de APK Android:             `flet build apk`
"""
from src.services.servicio_red import ServicioRedAcceso
from src.controllers.controlador_acceso import ControladorAccesoMovil
from src.views.vista_movil import VistaAplicacionMovil


def main(page) -> None:
    """Función objetivo requerida por Flet (`ft.app(target=main)`)."""
    servicio_red = ServicioRedAcceso(
        url_base="http://127.0.0.1:8000",
        timeout_segundos=2.0,
        modo_simulacion=True,
    )
    controlador = ControladorAccesoMovil(servicio_red=servicio_red)
    vista = VistaAplicacionMovil(controlador=controlador)
    vista.inicializar_componentes(page)


if __name__ == "__main__":
    try:
        import flet as ft

        ft.app(target=main, assets_dir="assets")
    except ImportError:
        print(
            "Aviso: El paquete 'flet' no está instalado en este entorno.\n"
            "Instálelo con: pip install -r requirements.txt\n"
            "Y ejecute: flet run main.py"
        )
