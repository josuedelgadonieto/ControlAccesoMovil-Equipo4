# Modelos UML — Equipo 4 (paquete `04 - Aplicación móvil y UML`)

Fuentes en PlantUML (`.puml`). Se importan en el proyecto común de Enterprise Architect y las capturas exportadas van en `uml/imagenes/`.

| Archivo | Criterio | Estado |
|---|---|---|
| `01_casos_de_uso.puml` | C7 | Listo para revisión |
| `02_diagrama_clases.puml` | C8 | Borrador 1 a 1 con el código de #1 y de los resultados físicos. Se actualiza al cerrar #4 y #8 |
| `03_sequence_diagram.puml`, `04_activity_diagram.puml` | C9 | En inglés con el flujo del Equipo 3 (app → servidor central → nodo), #22 |

Para verlos en VS Code: instala la extensión **PlantUML** (jebbs.plantuml) y usa `Alt+D` sobre el archivo.

## Casos de uso (C7)

Se partió de [`documentacion/uml_use_cases.md`](../documentacion/uml_use_cases.md), el diagrama de la app en `Gowrgie/ControlAccesoLocal`, y se adaptó a la antecámara con dos puertas.

| Caso de uso | Origen | Criterio |
|---|---|---|
| Iniciar sesión (con ID y clave / con biometría) | Conservado | C2 |
| Vincular este teléfono | Conservado | C2 |
| Usar conexión local segura | Conservado | C4 |
| **Seleccionar puerta (exterior / interior)** | **Nuevo** | C2 |
| **Consultar presencia PIR de la puerta** | Adaptado: antes había un solo PIR | C3 |
| Solicitar acceso | Conservado | C2, C4 |
| **Dar seguimiento a la solicitud** | **Nuevo**: hace explícito el sondeo de `GET /access-requests/{id}` | C4 |
| Ver resultado del acceso | Conservado | C5 |
| Ver falla técnica | Conservado | C5 |
| **Ver solicitud expirada** | **Nuevo**: estado `expired` del contrato | C5 |
| **Ver puerta bloqueada** | **Nuevo**: interbloqueo de la antecámara (Equipo 1), sin presencia o falla de apertura | C5 |
| Regresar al estado de espera | Conservado | C5 |

Actores:
- **Usuario registrado.**
- **Sistema de acceso**: según la topología que se acuerde en #2, es el servidor central (Equipo 3) o el nodo de la puerta (Equipo 2). Es quien decide si autoriza; la app solo muestra el resultado.
- **Servicio biométrico de Android.**

## Clases (C8)

`02_diagrama_clases.puml` sigue los paquetes reales de `app_movil/app/src/main/java/com/controlacceso/appmovil/`:

| Paquete | Clases | Papel |
|---|---|---|
| `domain` | `PuertaAcceso`, `SesionMovil`, `UsuarioIdentificado`, `EstadoPresencia`, `EstadoSolicitud`, `ResultadoAcceso`, `SolicitudAcceso`, `ResultadoOperacion`, `RepositorioAcceso` | Modelo del problema y contrato con la red (C6) |
| `ui` | `AccesoViewModel`, `EstadoUiAcceso`, `PantallaAcceso` y las tres pantallas Compose | Flujo identificación → solicitud → resultado (C2, C3, C5) |
| `data` | `ApiService`, `ApiClient`, `DeviceBiometrics`, DTO y `RepositorioAccesoRemoto` | Comunicación con el sistema (C4) |
| `navigation` | `AppNavigation`, `Routes` | Navegación recuperada de la app original |

Decisiones que el diagrama deja a la vista:
- `AccesoViewModel` solo conoce la **interfaz** `RepositorioAcceso`. Por eso las pruebas JUnit usan un repositorio falso y el cambio de contrato con los Equipos 2 y 3 solo toca `data/`.
- `ResultadoAcceso` separa la **decisión del servidor** (autorizado, sin permiso, no reconocido, error) de los **resultados físicos del nodo** (interbloqueo, sin presencia, falla de apertura). La app nunca decide ninguno de los dos.
- Las clases con estereotipo `<<pendiente>>` aún no existen en el código. Se quitan al cerrar el issue indicado, para que el diagrama siga siendo 1 a 1 con el código.
