# Propuesta de Extensión del Contrato API a Dos Puertas (Borrador para Acordar con Equipos 2 y 3)

> **Estado:** ⚠️ **BORRADOR PENDIENTE DE VALIDACIÓN CON EQUIPO 2 (Nodos Raspberry Pi) Y EQUIPO 3 (Servidor Central).**
> Ninguna ruta nueva es definitiva hasta acordarla formalmente con las triadas responsables de los nodos y el servidor.

---

## 1. Base Oficial Recuperada (`documentacion/mobile_api_contract.md`)

La aplicación móvil nativa recuperada (`app_movil/`) ya implementa el contrato HTTPS de `Gowrgie/ControlAccesoLocal` sobre `https://raspberrypi.local:8000/`:

| Operación | Endpoint actual | Notas |
| :--- | :--- | :--- |
| Inicio de sesión (ID + clave y vínculo biométrico opcional) | `POST /sessions` | El usuario **NO** envía rol; el servidor lo resuelve desde MySQL. |
| Reto biométrico (Android Keystore P-256) | `POST /sessions/biometric/challenge` | Reto de un solo uso válido 60 s. |
| Inicio de sesión biométrico | `POST /sessions/biometric` | Firma ECDSA SHA-256 validada por el servidor. |
| Cierre de sesión (retorno a estado estable) | `DELETE /sessions` | Revoca Bearer token (`204 No Content`). |
| Consulta de sensor PIR | `GET /presence` | Devuelve `{"present": true|false}`. |
| Envío de solicitud de acceso | `POST /access-requests` | Cuerpo `{"request_id": "<uuid>"}` → `202 Accepted`. |
| Consulta de resultado de solicitud | `GET /access-requests/{request_id}` | Devuelve `state` (`pending|busy|complete|expired`) y `result` (`autorizado|sin_permiso|no_reconocido|error_sistema`). |

---

## 2. Alternativas a Acordar con Equipos 2 y 3 para Soportar Dos Puertas (`exterior` e `interior`)

Para extender el contrato anterior a la maqueta de antecámara con **2 nodos Raspberry Pi** (Equipo 2) y **1 Servidor Central** (Equipo 3), proponemos acordar **una** de estas dos topologías:

### Alternativa A — La app móvil habla con el Servidor Central (un solo host) especificando la puerta
* `GET /presence?door=exterior` (o `interior`) → el servidor responde el estado del PIR reportado por el nodo correspondiente.
* `POST /access-requests` con cuerpo `{"request_id": "<uuid>", "door": "exterior" | "interior"}` → el servidor valida permisos diferenciados por puerta e interbloqueo antes de ordenar la apertura al nodo correspondiente.

### Alternativa B — La app móvil habla con el Nodo Raspberry Pi de la puerta elegida (dos hosts locales)
* El selector de puerta en `RequestScreen` elige el destino de red:
  * **Puerta Exterior:** `https://nodo-exterior.local:8000/` (o IP acordada con Equipo 2)
  * **Puerta Interior:** `https://nodo-interior.local:8000/` (o IP acordada con Equipo 2)
* Se conservan **exactamente los mismos endpoints sin cambios** (`GET /presence`, `POST /access-requests`, `GET /access-requests/{request_id}`), y cada Raspberry Pi consulta la autorización al Servidor Central (Equipo 3).

---

## 3. Puntos de Validación Pendientes con Equipos 2 y 3
- [ ] Confirmar con Equipo 2 y Equipo 3 si la app se conectará por **Alternativa A** (Servidor Central) o **Alternativa B** (cada Nodo Raspberry Pi).
- [ ] Confirmar nombres de host mDNS (`raspberrypi.local`, `nodo-exterior.local`, `nodo-interior.local`) o IPs fijas y certificados TLS en la red local de demostración.
- [ ] Confirmar que `POST /sessions` no requiere envío de rol y que la respuesta final mantiene los códigos `autorizado`, `sin_permiso`, `no_reconocido`, `error_sistema` y `expired`.
- [ ] Confirmar quién emite el certificado TLS de cada host y cómo se entrega a la app (hoy `network_security_config.xml` solo confía en el certificado de la Raspberry del proyecto anterior).
- [ ] Confirmar qué pasa con la biometría del celular: si el servidor real verificará la firma (`POST /sessions/biometric`) o si en el proyecto final solo se usa ID y clave.

> Mientras no haya respuesta por escrito de los Equipos 2 y 3, la app se prueba contra el servidor simulado de la sección 4. El acuerdo final se registra en este documento, con fecha y la confirmación de cada equipo.

---

## 4. Servidor Simulado para Pruebas Independientes (temporal)

[`mock_server/servidor_simulado.py`](../mock_server/servidor_simulado.py) implementa **las dos alternativas** para no frenar el desarrollo mientras se decide la topología:

| Alternativa | Comando |
| :--- | :--- |
| **A** — Servidor central, `?door=` / `"door"` | `python mock_server/servidor_simulado.py --modo central --puerto 8000` |
| **B** — Un nodo por puerta | `--modo nodo --puerta exterior --puerto 8001` y `--modo nodo --puerta interior --puerto 8002` |

- Respeta los códigos, la máquina de estados (`busy`, `pending`, `complete`, `expired`), el UUID idempotente (`409`) y la sesión de 10 minutos del contrato original.
- Los permisos por puerta los decide el servidor simulado, nunca la app.
- Permite forzar presencia, resultados y fallos `429`/`503` desde `/_sim/` para demostrar C3 y C5.
- Se elimina en la integración final, como pide el PDF. El procedimiento está en [`mock_server/README.md`](../mock_server/README.md#eliminación-en-la-integración-final).
