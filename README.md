# Control de Acceso Móvil y Modelado UML — Equipo 4

Subsistema correspondiente al **Equipo 4 (Aplicación móvil y modelado UML)** del Proyecto Final Integrador. Recupera y adapta el diseño de interfaz, roles, códigos de estado y wireframes desarrollados durante el curso en `ControlAccesoLocal` para operar como una **aplicación móvil en red local para dos puertas (`PUERTA_EXTERIOR` y `PUERTA_INTERIOR`)**, bajo una arquitectura estrictamente **Orientada a Objetos (POO)**.

---

## 📋 Cumplimiento de la Rúbrica de Evaluación (Equipo 4)

### 1. Aplicación Móvil (25 puntos)
| Criterio | Puntos | Implementación en el repositorio |
| :--- | :---: | :--- |
| **Adaptación del diseño previo** | **5 pts** | `VistaAplicacionMovil` (`src/views/vista_movil.py`) conserva la paleta oficial (`#1a5490`, `#27ae60`, `#e74c3c`, `#f39c12`), tipografía y estados de los wireframes `01_presence_standby.png` al `10_system_error_result.png` alojados en `assets/wireframes/`. |
| **Identificación y Selección de Puerta** | **5 pts** | `UsuarioSesion` captura Identificador, Contraseña (4 a 6 dígitos) y Rol (`general`, `technical`, `admin`), mientras `SolicitudAcceso` vincula explícitamente la petición a `PUERTA_EXTERIOR` o `PUERTA_INTERIOR`. |
| **Habilitación por Sensor PIR** | **5 pts** | `ControladorAccesoMovil.verificar_sensor_pir()` consulta mediante `ServicioRedAcceso.consultar_presencia_pir(puerta)` si el sensor PIR detecta presencia. Sin presencia activa, la app permanece en `01_presence_standby.png` y bloquea el envío. |
| **Comunicación en Red Local** | **5 pts** | La aplicación móvil **nunca decide permisos localmente ni acciona motores**. Empaqueta `SolicitudAcceso.serializar_json()`, lo envía por HTTP REST (`POST /api/v1/acceso`) y recibe `RespuestaSistema`. |
| **Manejo de Errores y Estado Estable** | **5 pts** | Si el servidor no responde o vence el timeout (`2.0s`), `ServicioRedAcceso` captura la excepción sin colapsar, muestra `10_system_error_result.png` (`[!] ERROR DEL SISTEMA`) y tras **3.5 segundos** ejecuta `regresar_estado_estable()`. |

### 2. Modelado UML (`04 - Aplicación móvil y UML`) (25 puntos)
En la carpeta [`uml/`](./uml/) se incluyen los 4 modelos en PlantUML (`.puml`), el archivo XMI 2.1 importable directamente en Enterprise Architect y la guía paso a paso ([`uml/guia_enterprise_architect.md`](./uml/guia_enterprise_architect.md)):
1. **Diagrama UML de Casos de Uso (`5 pts`):** [`uml/01_casos_de_uso.puml`](./uml/01_casos_de_uso.puml)
2. **Diagrama UML de Clases (`10 pts`):** [`uml/02_diagrama_clases.puml`](./uml/02_diagrama_clases.puml) — coincide 1 a 1 con las 6 clases POO implementadas en `src/`.
3. **Diagrama UML de Secuencia (`5 pts`):** [`uml/03_diagrama_secuencia.puml`](./uml/03_diagrama_secuencia.puml)
4. **Diagrama UML de Actividad (`5 pts`):** [`uml/04_diagrama_actividad.puml`](./uml/04_diagrama_actividad.puml)
5. **Paquete XMI 2.1 para Enterprise Architect:** [`uml/05_paquete_equipo4_ea_xmi.xml`](./uml/05_paquete_equipo4_ea_xmi.xml) (`Import Package from XMI...`).

> 📄 **Documentación clave para el equipo y otros subsistemas:**
> - **Guía de Trazabilidad y Defensa Oral:** [`docs/trazabilidad_y_defensa.md`](./docs/trazabilidad_y_defensa.md) *(qué archivos de `ControlAccesoLocal` se reutilizaron y cómo defender cada clase POO)*.
> - **Plan de Issues y PRs de la Triada (Josue, Luis y Arantza):** [`docs/plan_trabajo_triada.md`](./docs/plan_trabajo_triada.md).
> - **Contrato de Integración con Servidor/BD/Hardware:** [`docs/contrato_integracion_equipos.md`](./docs/contrato_integracion_equipos.md).

---

## 🏛️ Estructura Orientada a Objetos del Proyecto

```text
ControlAccesoMovil-Equipo4/
├── assets/
│   └── wireframes/                # Pantallas 01 a 10 + index.json recuperadas del curso
├── src/
│   ├── models/
│   │   ├── usuario_sesion.py      # Clase UsuarioSesion
│   │   ├── solicitud_acceso.py    # Clase SolicitudAcceso
│   │   └── respuesta_sistema.py   # Clase RespuestaSistema
│   ├── services/
│   │   └── servicio_red.py        # Clase ServicioRedAcceso (Cliente HTTP REST)
│   ├── controllers/
│   │   └── controlador_acceso.py  # Clase ControladorAccesoMovil
│   └── views/
│       └── vista_movil.py         # Clase VistaAplicacionMovil (UI en Flet)
├── mock_server/
│   └── servidor_simulado.py       # Servidor HTTP local para demostración independiente
├── tests/
│   └── test_poo_flujo.py          # Pruebas unitarias y de integración JSON/Red
├── uml/                           # Diagramas UML (Paquete 04 - Aplicación móvil y UML)
│   ├── 01_casos_de_uso.puml
│   ├── 02_diagrama_clases.puml
│   ├── 03_diagrama_secuencia.puml
│   ├── 04_diagrama_actividad.puml
│   └── guia_enterprise_architect.md
├── main.py                        # Punto de entrada Flet (Desktop / Web / Android APK)
├── pyproject.toml                 # Configuración oficial para `flet build apk`
└── requirements.txt
```

---

## 🚀 Ejecución Rápida y Demostración

### 1. Instalar dependencias
```bash
pip install -r requirements.txt
```

### 2. Ejecutar la aplicación móvil en escritorio / simulador
```bash
flet run main.py
```
> La aplicación cuenta con un botón **"Config / Simular"** en la esquina superior derecha que permite:
> - Conmutar entre **Modo Simulación Integrado** y **Modo Red LAN Real (HTTP REST)**.
> - Activar o desactivar la presencia del **Sensor PIR** para `Puerta Exterior` y `Puerta Interior`.
> - Forzar escenarios de respuesta (`Autorizado [07]`, `Sin Permiso [08]`, `No Reconocido [09]`, `Error de Red / Timeout [10]`).

### 3. Ejecutar el Servidor Simulado de Red Local (Opcional)
Para probar peticiones HTTP reales en `http://127.0.0.1:8000`:
```bash
python mock_server/servidor_simulado.py
```

### 4. Ejecutar las pruebas automatizadas POO
```bash
python tests/test_poo_flujo.py -v
```

### 5. Compilar o descargar el instalador Android (`.apk`)
* **En la nube (sin instalar Android Studio ni Flutter):** Cada `git push` a `main` ejecuta el flujo [`.github/workflows/build-apk.yml`](./.github/workflows/build-apk.yml) en **GitHub Actions** y genera el artefacto descargable `ControlAccesoMovil-Equipo4-APK` con permiso `usesCleartextTraffic` habilitado para red local Wi-Fi.
* **De forma local (con Flutter 3.27.4+ y Android SDK):**
```bash
flet build apk
```

---

## 👥 Integrantes — Equipo 4 (Aplicación Móvil y Modelado UML)

* **Josue Delgado Nieto** (`@josuedelgadonieto`)
* **Luis** (`@OMagkral-Luis`)
* **Arantza** (`@ArantzaJQ`)

