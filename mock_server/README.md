# Servidor simulado (temporal) — Equipo 4

Sirve para probar la app móvil **sin los nodos Raspberry Pi ni el servidor central reales**. Implementa el contrato de [`documentacion/mobile_api_contract.md`](../documentacion/mobile_api_contract.md) extendido a dos puertas según [`documentacion/contrato_integracion_propuesto.md`](../documentacion/contrato_integracion_propuesto.md).

- Vive **fuera de `app_movil/`**. La app no tiene simulación ni lógica de permisos embebida: los permisos por puerta los decide este servidor, igual que lo hará el sistema real.
- Solo usa la biblioteca estándar de Python 3.10 o superior. No hay que instalar nada.
- **Es temporal**: se elimina al integrar con los Equipos 2 y 3. Ver [Eliminación en la integración final](#eliminación-en-la-integración-final).

## Cómo correrlo

Como todavía no está acordada la topología con los Equipos 2 y 3, el simulador soporta las dos alternativas:

```bash
# Alternativa A: un solo servidor central; la puerta viaja como ?door= / "door"
python mock_server/servidor_simulado.py --modo central --puerto 8000

# Alternativa B: un nodo por puerta, cada uno en su puerto
python mock_server/servidor_simulado.py --modo nodo --puerta exterior --puerto 8001
python mock_server/servidor_simulado.py --modo nodo --puerta interior --puerto 8002
```

Para que un celular en la misma red Wi-Fi lo alcance, agrega `--host 0.0.0.0` y usa la IP de tu computadora. Con `--cert` y `--key` sirve HTTPS en vez de HTTP.

## Usuarios de prueba

Viven solo en el servidor; la app nunca los conoce.

| ID | Clave | Puertas permitidas | Resultado esperado |
|---|---|---|---|
| `1111` | `123123` | exterior | `autorizado` en exterior, `sin_permiso` en interior |
| `1112` | `112233` | exterior e interior | `autorizado` en ambas |
| `1113` | `332211` | exterior e interior | `autorizado` en ambas |
| `1121` | `321321` | ninguna | `sin_permiso` |
| `1131` | `000000` | — (cuenta inactiva) | `401` al iniciar sesión |

## Endpoints

| Endpoint | Respuestas |
|---|---|
| `POST /sessions` | `200`, `401`, `422`, `429`, `503` |
| `DELETE /sessions` | `204`, `401` |
| `POST /sessions/biometric/challenge` | `200`, `422` |
| `POST /sessions/biometric` | `503` siempre: verificar firmas ECDSA requiere bibliotecas externas, así que la app debe ofrecer el ingreso con ID y clave |
| `GET /presence[?door=]` | `200`, `401`, `422`, `429`, `503` |
| `POST /access-requests` | `202`, `401`, `403`, `409`, `422`, `429`, `503` |
| `GET /access-requests/{request_id}` | `200`, `401`, `403`, `404`, `422`, `429`, `503` |

Reglas del contrato que respeta: sesión de 10 minutos, una operación a la vez (`busy` → `pending` → `complete`), `expired` si la solicitud espera más de 10 s en cola, `409` al repetir un UUID de la misma sesión y `403` si el UUID es de otra sesión o no hay presencia.

## Control del operador (`/_sim/`)

Para demostrar cada caso de los criterios C3 y C5 sin hardware:

```bash
# Simular que alguien se para frente al PIR de la puerta interior (o se va)
curl -X POST localhost:8000/_sim/presencia -H "Content-Type: application/json" -d '{"door": "interior", "present": false}'

# Simular el interbloqueo (Equipo 1): con la puerta exterior abierta, un usuario CON permiso
# en la interior recibe "bloqueado_interbloqueo" (sin permiso sigue recibiendo "sin_permiso")
curl -X POST localhost:8000/_sim/puerta -H "Content-Type: application/json" -d '{"door": "exterior", "open": true}'

# Forzar el resultado de la siguiente solicitud: autorizado | sin_permiso | no_reconocido | error_sistema
# o un resultado físico del nodo: bloqueado_interbloqueo | sin_presencia | falla_apertura
curl -X POST localhost:8000/_sim/resultado -H "Content-Type: application/json" -d '{"result": "no_reconocido"}'

# Forzar fallos: endpoint = sessions | presence | access-requests | access-requests/{id}; status = 429 | 503
curl -X POST localhost:8000/_sim/fallo -H "Content-Type: application/json" -d '{"endpoint": "presence", "status": 429, "veces": 2, "retry_after": 3}'

# Ver el estado actual del simulador
curl localhost:8000/_sim/estado
```

En modo nodo, `/_sim/presencia` no necesita `door`. `/_sim/puerta` acepta cualquiera de las dos puertas en ambos modos, porque el interbloqueo depende del estado de la otra.

## Pruebas

```bash
python -m unittest discover -s mock_server -v
```

Cubren la lógica con un reloj controlado (sesión vencida, cola, expiración, permisos por puerta, fallos forzados) y el flujo completo por HTTP real.

## Eliminación en la integración final

Cuando los Equipos 2 y 3 tengan sus servicios funcionando en la red de la maqueta:

1. Configurar en la app la dirección real acordada (issue #8): el servidor central (Alternativa A) o el nodo de cada puerta (Alternativa B).
2. Repetir la demostración contra los servicios reales (issue #9).
3. Borrar la carpeta `mock_server/` y su job de CI en un PR `chore(c4): retirar servidor simulado`.

El PDF del proyecto lo pide así: *"Al finalizar se eliminarán las simulaciones utilizadas durante el desarrollo"*.
