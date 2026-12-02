# Modelos UML — Equipo 4 (paquete `04 - Aplicación móvil y UML`)

Fuentes en PlantUML (`.puml`). Se importan en el proyecto común de Enterprise Architect y las capturas exportadas van en `uml/imagenes/`.

| Archivo | Criterio | Estado |
|---|---|---|
| `01_casos_de_uso.puml` | C7 | Listo para revisión |
| `02_diagrama_clases.puml` | C8 | Pendiente: se genera al final, contra el código Kotlin ya integrado, para que coincida 1 a 1 |
| Secuencia y actividad | C9 | Issue #6 |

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
| Regresar al estado de espera | Conservado | C5 |

Actores:
- **Usuario registrado.**
- **Sistema de acceso**: según la topología que se acuerde en #2, es el servidor central (Equipo 3) o el nodo de la puerta (Equipo 2). Es quien decide si autoriza; la app solo muestra el resultado.
- **Servicio biométrico de Android.**
