# Guía de Trazabilidad y Defensa ante el Profesor — Equipo 4

Este documento responde con precisión milimétrica la pregunta clave de evaluación:
> ***"¿Qué archivos exactos del repositorio original (`ControlAccesoLocal`) reutilizaron, cuáles descartaron y por qué, y cómo adaptaron el código procedural/Tkinter a una arquitectura POO en red local?"***

Todos los integrantes de la triada (**Josue, Luis y Arantza**) deben conocer esta tabla para defender cualquier parte del proyecto.

---

## 1. Matriz Exacta: Archivo Viejo (`ControlAccesoLocal`) ➡️ Archivo Nuevo (`ControlAccesoMovil-Equipo4`)

| Archivo original en `ControlAccesoLocal` | Qué se extrajo exactamente | Archivo nuevo POO en `ControlAccesoMovil-Equipo4` | Cómo se adaptó para el Proyecto Final |
| :--- | :--- | :--- | :--- |
| **`wireframe/01_presence_standby.png` al `10_system_error_result.png` + `wireframe/index.json`** | Los **10 wireframes del flujo de acceso y resultados**. *(Se descartaron del `11` al `23` porque corresponden al menú local de enrolamiento y cámara facial de la Raspberry Pi, que no son responsabilidad de la app móvil).* | `assets/wireframes/` y `src/views/vista_movil.py` (`VistaAplicacionMovil`) | Se recrearon las mismas 10 pantallas en formato vertical móvil con **Flet**, incluyendo una tarjeta de trazabilidad en vivo para previsualizar el PNG original de cada estado. |
| **`src/gui.py`** *(líneas 59–65, 86–170, 200–372, 658–748)* | Paleta hexadecimal oficial (`#1a5490` primario, `#27ae60` éxito, `#e74c3c` peligro, `#f39c12` advertencia, `#ecf0f1` cajas), textos de estado, símbolos `[OK]`, `[X]`, `[!]` y ciclo `mostrar_standby` → `mostrar_seleccion_rol` → `mostrar_login` → `mostrar_resultado`. | `src/views/vista_movil.py` (`VistaAplicacionMovil`) y `src/models/respuesta_sistema.py` (`RespuestaSistema`) | En lugar de `Tkinter` acoplado a pines GPIO (`ControlHardware`), `VistaAplicacionMovil` solo renderiza controles Flet y delega toda acción a `ControladorAccesoMovil`. |
| **`src/access_logic.py`** *(líneas 4–15, 93–130)* | Los **3 roles oficiales** (`"general"`, `"technical"`, `"admin"`) y el vocabulario exacto de **4 códigos de resultado** (`"autorizado"`, `"sin_permiso"`, `"no_reconocido"`, `"error_sistema"`). | `src/models/usuario_sesion.py` (`UsuarioSesion`) y `src/models/respuesta_sistema.py` (`RespuestaSistema`) | **Cambio arquitectónico clave de la rúbrica:** antes `access_logic.py` consultaba MySQL localmente. Ahora la app móvil **NO decide permisos localmente**; empaqueta `SolicitudAcceso` y recibe `RespuestaSistema` por HTTP JSON desde el servidor central. |
| **`src/access_flow.py`** *(líneas 31–54, 110–126, 199–220)* | Regla de bloqueo por sensor PIR (`pir_activo`), exclusión de operaciones simultáneas (`_captura_metodo` / `_en_resultado`), descarte por inactividad y retorno limpio a espera (`reiniciar_estado_espera`). | `src/controllers/controlador_acceso.py` (`ControladorAccesoMovil`) | Se encapsuló en métodos POO: `verificar_sensor_pir()`, `seleccionar_puerta()` (agregando soporte para `PUERTA_EXTERIOR` y `PUERTA_INTERIOR`), `procesar_solicitud_acceso()` con candado `_operacion_en_curso` y `regresar_estado_estable()` tras `3.5 s`. |
| **`src/scripts_db/db_squema.sql`** y **`db_conexion.py`** *(líneas 9–10, 38–50)* | `TIEMPO_MAXIMO_CONEXION = 2` segundos y los 4 usuarios de prueba iniciales (`1111/123123`, `1112/112233`, `1113/332211`, `1121/321321`). | `src/services/servicio_red.py` (`ServicioRedAcceso`) y `mock_server/servidor_simulado.py` | El timeout de `2.0 s` se trasladó al cliente HTTP REST (`timeout_segundos=2.0`). Si el servidor tarda más o está apagado, captura la excepción sin colapsar y devuelve `RespuestaSistema.crear_error_red()` (`10_system_error_result.png`). |
| **`Requirements.md`** y **`documentacion/states.md`** | Reglas RF-02 (clave de 4 a 6 dígitos), RF-04/RF-18 (retorno a estado estable y limpieza de buffer), RF-05 (timeout de inactividad), RF-08 (PIR habilita pero no abre por sí solo), RNF-04 (PIR ≤ 1–1.5 s), RNF-06 (timeout 2 s) y RNF-10 (una operación a la vez). | Todo `src/` y los 4 diagramas en `uml/` | Cada requerimiento tiene su método exacto en las 6 clases POO y está modelado en los diagramas de Casos de Uso, Clases, Secuencia y Actividad. |

---

## 2. Resumen Rápido de las 6 Clases POO (Qué hace cada una)

1. **`UsuarioSesion` (`src/models/usuario_sesion.py`):** Guarda en memoria `_identificador`, `_clave` y `_rol`, valida formato básico (ID no vacío y clave de 4 a 6 caracteres, **RF-02**) y borra las credenciales con `limpiar_credenciales()` al terminar cada intento (**RF-04**).
2. **`SolicitudAcceso` (`src/models/solicitud_acceso.py`):** Une al `UsuarioSesion` con la puerta elegida (`PUERTA_EXTERIOR` o `PUERTA_INTERIOR`), genera un folio corto y un `timestamp`, y convierte todo a diccionario JSON mediante `serializar_json()`.
3. **`RespuestaSistema` (`src/models/respuesta_sistema.py`):** Representa el veredicto que regresa el servidor central (`autorizado`, `sin_permiso`, `no_reconocido`, `error_sistema`) y sabe a qué wireframe (`07` a `10`), símbolo (`[OK]`, `[X]`, `[!]`) y título corresponde.
4. **`ServicioRedAcceso` (`src/services/servicio_red.py`):** Único punto de salida a la red local Wi-Fi. Hace `GET /api/v1/pir/{puerta}` para preguntar si hay presencia en el PIR y `POST /api/v1/acceso` para enviar la solicitud. Si falla el Wi-Fi o el servidor está caído, atrapa el error y construye un `ERROR_SISTEMA` controlado.
5. **`ControladorAccesoMovil` (`src/controllers/controlador_acceso.py`):** Cerebro coordinador (patrón MVC). Si `verificar_sensor_pir()` da `False`, deja la vista bloqueada en `STANDBY_PIR` (`01`). Si da `True`, permite avanzar a roles (`03`), login (`04`–`06`), enviar solicitud y volver al inicio con `regresar_estado_estable()`.
6. **`VistaAplicacionMovil` (`src/views/vista_movil.py`):** Interfaz gráfica en Flet. Dibuja la pantalla según el estado del controlador, sondea el PIR cada `1.5 s` en espera y dispara el temporizador de `3.5 s` para regresar automáticamente al estado estable tras mostrar cualquier resultado.

---

## 3. Preguntas Típicas del Profesor y Cómo Responderlas

* **P1: *"¿Dónde valida su aplicación móvil si el Usuario General tiene permiso para abrir la Puerta Interior?"***
  * **Respuesta:** *"En ningún lado dentro de la app móvil. Por diseño y por rúbrica, la app móvil jamás toma decisiones de permisos ni toca la base de datos. Solo serializa el objeto `SolicitudAcceso` con la puerta seleccionada y lo manda por HTTP REST mediante `ServicioRedAcceso` al servidor central; el servidor consulta MySQL y nos devuelve el dictamen en un `RespuestaSistema`."*
* **P2: *"¿Qué pasa si desconecto la Raspberry Pi o apago el servidor a mitad de una solicitud?"***
  * **Respuesta:** *"No se cierra ni truena la aplicación. `ServicioRedAcceso` tiene un `timeout` de 2 segundos (RNF-06) dentro de un bloque `try/except`; al detectar fallo de conexión construye `RespuestaSistema.crear_error_red()`, muestra el wireframe `10_system_error_result.png` (`[!] ERROR DEL SISTEMA`) durante 3.5 segundos y luego ejecuta `regresar_estado_estable()` limpiando los campos."*
* **P3: *"¿Por qué en el Diagrama de Clases pusieron Composición con `UsuarioSesion` pero Asociación con `ServicioRedAcceso`?"***
  * **Respuesta:** *"Porque `ControladorAccesoMovil` instancia internamente su propio `UsuarioSesion()` en su `__init__` (si muere el controlador, muere esa sesión: **Composición** `*--`), mientras que `ServicioRedAcceso` se crea afuera en `main.py` y se inyecta por parámetro al constructor del controlador (**Asociación / Inyección de dependencias** `-->`)."*
* **P4: *"¿Cómo impiden que alguien abra una puerta desde lejos con el celular si no está parado frente a ella?"***
  * **Respuesta:** *"Mediante `consultar_presencia_pir(puerta)`. Tanto al elegir la puerta en la pantalla de espera como justo antes de enviar las credenciales en `procesar_solicitud_acceso()`, la app verifica con el servidor que el sensor PIR físico de esa puerta específica tenga presencia activa; si no hay nadie frente al sensor, permanece bloqueada en `01_presence_standby`."*
