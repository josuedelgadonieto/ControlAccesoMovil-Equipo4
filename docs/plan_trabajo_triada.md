# Plan de Trabajo, Issues y Pull Requests — Triada Equipo 4

**Integrantes de la Triada (Equipo 4):**
1. **Josue** (`@josuedelgadonieto`)
2. **Luis** (`@OMagkral-Luis`)
3. **Arantza** (`@ArantzaJQ`)

Para que el tablero de **GitHub Projects**, el historial de **Commits**, los **Pull Requests** y la gráfica de contribuciones reflejen el trabajo equitativo de los 3 integrantes sobre la arquitectura base, se divide el proyecto en **9 Issues reales (3 por integrante)**.

---

## 📋 Regla de Flujo en Git (Para los 3 integrantes)

1. Tomar su Issue asignado en **GitHub Projects** y pasarlo a **`In progress`**.
2. Crear su rama desde `main`:
   ```bash
   git checkout main
   git pull origin main
   git checkout -b feat/issue-X-descripcion
   ```
3. Hacer sus cambios, correr `python -m unittest discover -s tests -v` y subir commits con mensajes claros.
4. Abrir **Pull Request (PR)** hacia `main` escribiendo `Closes #X` en la descripción para que **GitHub Projects** mueva la tarjeta automáticamente y otro compañero de la triada lo apruebe (*Review*).

---

## 👨‍💻 Asignación Equitativa de Issues (3 por persona)

### Bloque 1 — LUIS (Modelos POO, Pruebas de Borde y UML Estructural)

* **Issue #1: `[MODELOS] Validaciones adicionales de dominio y representación en capa Models`**
  * **Rama:** `feat/issue-1-validaciones-modelos`
  * **Qué hacer:** En `src/models/usuario_sesion.py`, `solicitud_acceso.py` y `respuesta_sistema.py`, agregar representación legible `__repr__`, validación de caracteres alfanuméricos sin espacios internos en identificador/PIN y método `es_error_comunicacion()` en `RespuestaSistema` (actualizando `02_diagrama_clases.puml`).
* **Issue #2: `[UML] Modelado en Enterprise Architect: Casos de Uso y Diagrama de Clases`**
  * **Rama:** `docs/issue-2-uml-estructural-ea`
  * **Qué hacer:** Importar `uml/05_paquete_equipo4_ea_xmi.xml` en el archivo `.qea` de **Enterprise Architect** dentro del paquete `04 - Aplicación móvil y UML`, maquetar `01_CasosDeUso_AppMovil` y `02_DiagramaClases_AppMovil`, y guardar las imágenes PNG exportadas en `uml/imagenes/`.
* **Issue #3: `[TESTS] Pruebas unitarias de respuestas HTTP malformadas y bordes de credenciales`**
  * **Rama:** `test/issue-3-pruebas-bordes-red`
  * **Qué hacer:** Agregar en `tests/` casos de prueba para claves menores a 4 o mayores a 6 dígitos, cambio de rol inválido, respuesta HTTP `500` del servidor y pérdida súbita de presencia PIR antes de validar.

---

### Bloque 2 — ARANTZA (Experiencia Móvil Flet, Evidencias Wireframes y UML de Comportamiento)

* **Issue #4: `[VISTA] Modal informativo del Equipo 4 e indicador visual de conexión en Flet`**
  * **Rama:** `feat/issue-4-mejoras-vista-flet`
  * **Qué hacer:** En `src/views/vista_movil.py`, agregar un botón/sección desplegable *"Acerca del Equipo 4"* mostrando los integrantes de la triada, la puerta seleccionada con distintivo visual claro y el detalle de estado de red hacia el nodo central.
* **Issue #5: `[UML] Modelado en Enterprise Architect: Diagramas de Secuencia y Actividad`**
  * **Rama:** `docs/issue-5-uml-comportamiento-ea`
  * **Qué hacer:** Construir dentro del paquete `04 - Aplicación móvil y UML` en **Enterprise Architect (`.qea`)** los diagramas `03_DiagramaSecuencia_OperacionAcceso` y `04_DiagramaActividad_FlujoAcceso` siguiendo `uml/guia_enterprise_architect.md`, y exportar los PNG finales a `uml/imagenes/`.
* **Issue #6: `[DOCS] Catálogo comparativo Wireframes Originales vs Pantallas Móviles Flet`**
  * **Rama:** `docs/issue-6-evidencias-wireframes`
  * **Qué hacer:** Ejecutar `flet run main.py`, tomar capturas de los estados principales (Espera PIR `01`, Presencia `02`, Selección de Rol `03`, Login `04`–`06` y Resultados `07`–`10`) y documentar la comparativa en `docs/evidencias_ui.md` para el reporte/presentación.

---

### Bloque 3 — JOSUE (Servicio de Red LAN, Botón de Diagnóstico y Release APK Android)

* **Issue #7: `[RED] Diagnóstico rápido de conexión (Healthcheck/Ping) en ServicioRedAcceso`**
  * **Rama:** `feat/issue-7-healthcheck-servidor`
  * **Qué hacer:** Agregar método `verificar_estado_servidor() -> tuple[bool, str]` en `src/services/servicio_red.py` (y endpoint `GET /api/v1/health` en `servidor_simulado.py`) junto con un botón *"Probar Conexión"* en el panel de configuración de Flet para verificar el Wi-Fi antes de presentar.
* **Issue #8: `[INTEGRACION] Empate de endpoints e IP real con el Equipo de Servidor y BD`**
  * **Rama:** `feat/issue-8-integracion-nodo-central`
  * **Qué hacer:** Acordar con el Equipo de Servidor/BD los endpoints de `docs/contrato_integracion_equipos.md`, ajustar la URL/rutas por defecto si hubo cambios y validar una petición real en la misma red local.
* **Issue #9: `[APK] Generación, instalación en Android y pruebas físicas finales`**
  * **Rama:** `release/issue-9-entrega-apk-final`
  * **Qué hacer:** Descargar e instalar el `.apk` compilado desde GitHub Actions en celular Android, verificar apertura de `PUERTA_EXTERIOR` y `PUERTA_INTERIOR`, y documentar la versión final `v1.0.0` en `README.md`.
