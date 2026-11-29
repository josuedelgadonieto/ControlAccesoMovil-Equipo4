# Contrato de Integración en Red Local — Equipo 4 (Aplicación Móvil y UML)

Este documento resume todo lo que los demás equipos del proyecto integrador necesitan saber para conectar el **Servidor Central / Raspberry Pi**, la **Base de Datos MySQL**, los **Sensores PIR de las 2 puertas** y el archivo común de **Enterprise Architect** con la Aplicación Móvil del **Equipo 4**.

---

## 1. Contrato HTTP REST con el Equipo de Servidor / Backend

La aplicación móvil (`ServicioRedAcceso` en `src/services/servicio_red.py`) nunca consulta MySQL directamente ni controla pines GPIO: se comunica por **HTTP JSON en red local (Wi-Fi)** con un *timeout* máximo de `2.0 s` (**RNF-06**).

### Endpoint A: Consulta de Presencia en Sensor PIR por Puerta (RF-08 / RNF-04)
* **Método y ruta:** `GET /api/v1/pir/{puerta}`
  * Valores enviados en `{puerta}`: `PUERTA_EXTERIOR` o `PUERTA_INTERIOR`.
* **Respuesta JSON esperada (`200 OK`):**
  ```json
  {
    "puerta": "PUERTA_EXTERIOR",
    "presencia_detectada": true,
    "timestamp": "13:30:00"
  }
  ```
  *(Compatibilidad flexible: `ServicioRedAcceso` también acepta las llaves `"pir_activo"` o `"activo"` si el servidor ya las nombró así).*

### Endpoint B: Solicitud de Validación y Apertura de Puerta (RF-01 / RF-12 / RF-13)
* **Método y ruta:** `POST /api/v1/acceso`
* **Cuerpo JSON enviado por la App Móvil (`SolicitudAcceso.serializar_json()`):**
  ```json
  {
    "id_solicitud": "a1b2c3d4",
    "identificador": "1111",
    "clave": "123123",
    "rol_seleccionado": "general",
    "puerta": "PUERTA_EXTERIOR",
    "metodo_captura": "app_movil",
    "timestamp": "2026-11-25 13:30:05"
  }
  ```
  * Valores posibles de `rol_seleccionado`: `"general"`, `"technical"`, `"admin"` (idénticos a `src/access_logic.py`).
  * Valores posibles de `puerta`: `"PUERTA_EXTERIOR"`, `"PUERTA_INTERIOR"`.

* **Respuesta JSON esperada del Servidor (`200 OK`):**
  ```json
  {
    "codigo_resultado": "autorizado",
    "autorizado": true,
    "mensaje": "Bienvenido Usuario General Prueba",
    "puerta": "PUERTA_EXTERIOR",
    "timestamp": "13:30:05"
  }
  ```
  * Valores oficiales de `codigo_resultado` (o alias `"resultado"`):
    * `"autorizado"` → Abre el servomotor de la puerta solicitada 3 s y muestra `[OK] ACCESO CONCEDIDO` (`07`).
    * `"sin_permiso"` → Muestra `[X] ACCESO DENEGADO` (`08`).
    * `"no_reconocido"` → Muestra `[X] ACCESO DENEGADO` (`09`).
    * `"error_sistema"` → Muestra `[!] ERROR DEL SISTEMA` (`10`).

> **¿Qué pasa si el Equipo de Servidor definió otras rutas?**
> En `main.py` basta agregar una línea:
> ```python
> servicio_red.configurar_rutas_api(ruta_pir="/pir/{puerta}", ruta_acceso="/validar")
> ```
> Y la IP del servidor se cambia en vivo desde el celular tocando el botón **"Config / Simular"** sin recompilar el `.apk`.

---

## 2. Coordinación con el Equipo de Base de Datos (MySQL)

En el esquema original del curso (`scripts_db/db_squema.sql`), la columna `mecanismo` de `intentos_acceso` solo tenía `ENUM('interfaz_grafica', 'botones')`. Para soportar el proyecto final completo se sugiere ejecutar:

```sql
USE control_acceso;

ALTER TABLE intentos_acceso
  MODIFY COLUMN mecanismo ENUM('interfaz_grafica', 'botones', 'facial', 'app_movil') NOT NULL,
  ADD COLUMN puerta VARCHAR(30) NOT NULL DEFAULT 'PUERTA_EXTERIOR';

ALTER TABLE roles
  ADD COLUMN permiso_puerta_exterior BOOLEAN NOT NULL DEFAULT TRUE,
  ADD COLUMN permiso_puerta_interior BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE roles SET permiso_puerta_interior = TRUE
WHERE nombre_rol IN ('Administrador', 'Servicio técnico');
```

---

## 3. Coordinación con el Equipo de Hardware (2 Puertas: PIR + Servomotores)

1. Confirmar que el estado físico de **ambos sensores PIR** (`PUERTA_EXTERIOR` y `PUERTA_INTERIOR`) esté disponible para el endpoint `GET /api/v1/pir/{puerta}`.
2. La aplicación móvil consulta el PIR automáticamente cada **1.5 segundos** mientras está en espera (`01_presence_standby.png`). En cuanto una persona se acerca al sensor PIR de la puerta elegida, la app pasa sola a `02_presence_detected.png` y desbloquea la captura.

---

## 4. Coordinación de Enterprise Architect (Todos los Equipos)

1. Abrir el archivo maestro `.qea` / `.eapx` del proyecto integrador.
2. Hacer clic derecho sobre el paquete raíz → **Publish / Import-Export → Import Package from XMI...**
3. Seleccionar `uml/05_paquete_equipo4_ea_xmi.xml` para crear automáticamente el paquete **`04 - Aplicación móvil y UML`** con las 6 clases POO exactas.
4. Completar la disposición visual de los 4 diagramas siguiendo `uml/guia_enterprise_architect.md`.
