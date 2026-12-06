# Mock server (temporary) — Team 4

Used to test the mobile app **without the real Raspberry Pi nodes or central server**. It implements the contract in [`docs/mobile_api_contract.md`](../docs/mobile_api_contract.md), extended to two doors as described in [`docs/integration_proposal.md`](../docs/integration_proposal.md).

- It lives **outside `app_movil/`**. The app has no embedded simulation or permission logic: door permissions are decided by this server, as the real system will do.
- It only uses the Python 3.10+ standard library. Nothing to install.
- **It is temporary**: it is removed when integrating with Teams 2 and 3. See [Removal at final integration](#removal-at-final-integration).
- Wire values stay as in the original contract: JSON fields `identificador`, `clave`, `expira` and result codes such as `autorizado`. The integration agreement with Team 3 (#2) decides them.

## How to run it

The mock supports both topologies:

```bash
# Alternative A: a single central server; the door travels as ?door= / "door"
python mock_server/mock_server.py --mode central --port 8000

# Alternative B: one node per door, each on its own port
python mock_server/mock_server.py --mode node --door exterior --port 8001
python mock_server/mock_server.py --mode node --door interior --port 8002
```

To reach it from a phone on the same Wi-Fi network, add `--host 0.0.0.0` and use your computer's IP. With `--cert` and `--key` it serves HTTPS instead of HTTP.

## Test users

They live only on the server; the app never knows them.

| ID | Password | Allowed doors | Expected result |
|---|---|---|---|
| `1111` | `123123` | exterior | `autorizado` on exterior, `sin_permiso` on interior |
| `1112` | `112233` | exterior and interior | `autorizado` on both |
| `1113` | `332211` | exterior and interior | `autorizado` on both |
| `1121` | `321321` | none | `sin_permiso` |
| `1131` | `000000` | — (inactive account) | `401` on login |

## Endpoints

| Endpoint | Responses |
|---|---|
| `POST /sessions` | `200`, `401`, `422`, `429`, `503` |
| `DELETE /sessions` | `204`, `401` |
| `POST /sessions/biometric/challenge` | `200`, `422` |
| `POST /sessions/biometric` | Always `503`: verifying ECDSA signatures needs external libraries, so the app must offer login with ID and password |
| `GET /presence[?door=]` | `200`, `401`, `422`, `429`, `503` |
| `POST /access-requests` | `202`, `401`, `403`, `409`, `422`, `429`, `503` |
| `GET /access-requests/{request_id}` | `200`, `401`, `403`, `404`, `422`, `429`, `503` |

Contract rules it follows: 10-minute session, one operation at a time (`busy` → `pending` → `complete`), `expired` if the request waits more than 10 s in the queue, `409` when the same session repeats a UUID, and `403` if the UUID belongs to another session or there is no presence.

## Operator control (`/_sim/`)

To demo every C3 and C5 case without hardware:

```bash
# Simulate someone standing in front of the interior door PIR (or leaving)
curl -X POST localhost:8000/_sim/presence -H "Content-Type: application/json" -d '{"door": "interior", "present": false}'

# Simulate the interlock (Team 1): with the exterior door open, a user WITH permission
# on the interior door gets "bloqueado_interbloqueo" (without permission still gets "sin_permiso")
curl -X POST localhost:8000/_sim/door -H "Content-Type: application/json" -d '{"door": "exterior", "open": true}'

# Force the result of the next request: autorizado | sin_permiso | no_reconocido | error_sistema
# or a physical node outcome: bloqueado_interbloqueo | sin_presencia | falla_apertura
curl -X POST localhost:8000/_sim/result -H "Content-Type: application/json" -d '{"result": "no_reconocido"}'

# Force failures: endpoint = sessions | presence | access-requests | access-requests/{id}; status = 429 | 503
curl -X POST localhost:8000/_sim/failure -H "Content-Type: application/json" -d '{"endpoint": "presence", "status": 429, "times": 2, "retry_after": 3}'

# See the current state of the mock
curl localhost:8000/_sim/state
```

In node mode, `/_sim/presence` does not need `door`. `/_sim/door` accepts either door in both modes, because the interlock depends on the state of the other one.

## Tests

```bash
python -m unittest discover -s mock_server -v
```

They cover the logic with a controlled clock (expired session, queue, expiration, per-door permissions, forced failures) and the full flow over real HTTP.

## Removal at final integration

When Teams 2 and 3 have their services running on the model's network:

1. Point the app to the agreed real address (issue #2): the central server (Alternative A) or each door's node (Alternative B).
2. Repeat the demo against the real services (issue #9).
3. Delete the `mock_server/` folder in a PR `chore(c4): remove mock server`.

The project PDF requires it: *"Al finalizar se eliminarán las simulaciones utilizadas durante el desarrollo"* (simulations used during development are removed at the end).
