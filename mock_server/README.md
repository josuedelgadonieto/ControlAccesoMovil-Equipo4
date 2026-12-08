# Mock server (temporary) — Team 4

A stand-in for **Team 3's central server** ([Gowrgie/CentralServerInformationManagement](https://github.com/Gowrgie/CentralServerInformationManagement), CSIM-19), so the mobile app can be tested without their MySQL database or the Raspberry Pi nodes. It follows the routes and answers agreed in [`docs/integration_proposal.md`](../docs/integration_proposal.md).

- It lives **outside `app_movil/`**. The app has no embedded simulation or permission logic: door permissions are decided by this server, as Team 3's server will do.
- After an `authorized` decision, the mock also plays **the door node (Team 2)**: it "acks" the physical outcome after a short delay, as the real node does through Team 3's command channel.
- It only uses the Python 3.10+ standard library. Nothing to install.
- **It is temporary**: it is removed at final integration. See [Removal at final integration](#removal-at-final-integration).

## How to run it

```bash
python mock_server/mock_server.py --port 8000
```

To reach it from a phone on the same Wi-Fi network, add `--host 0.0.0.0` and use your computer's IP. With `--cert` and `--key` it serves HTTPS instead of HTTP (Team 3 uses HTTPS on 8443). `--duration` sets how many seconds the simulated node takes to ack (default 1.5).

The app only accepts HTTPS with a certificate signed by the lab CA (#41), so for a phone use `--cert` and `--key` with a certificate made like Team 3's (signed by the lab CA, with your computer's IP), then type that IP in the app.

## Test users

They live only on the server; the app never knows them. Login sends only the identifier: the app checks the user's fingerprint on the phone first.

| ID | Allowed doors | Expected result |
|---|---|---|
| `1111` | EXTERIOR | `door opened` on EXTERIOR, `no permission` on INTERIOR |
| `1112` | EXTERIOR and INTERIOR | `door opened` on both |
| `1113` | EXTERIOR and INTERIOR | `door opened` on both |
| `1121` | none | `no permission` |
| `1131` | — (inactive account) | `401` on login |

## Routes (same as Team 3)

| Route | Answer | Errors |
|---|---|---|
| `POST /auth/login` `{identifier}` | `{sessionToken}` (8 h session) | `401` unknown or inactive user, `422`, `503` |
| `POST /auth/logout` `{sessionToken}` | `{status: "ok"}` | `422` |
| `GET /presence?door=EXTERIOR\|INTERIOR` | `{door, present}` | `422`, `503` |
| `POST /access/mobile` `{sessionToken, door, requestId}` | `{requestId, door, result}` with the **decision** | `400` invalid door/requestId or reused requestId, `401` session, `422`, `503` |
| `GET /access/mobile/{requestId}` | `{requestId, door, result}` | `404` unknown requestId, `503` |

Errors have FastAPI's shape: `{"detail": "..."}`.

**Results:** the server decides `authorized`, `no permission`, `not recognized` or `system error`. `authorized` is **not final**: once the node acks, the status route returns the physical outcome, `door opened`, `interlock blocked`, `opening failed` or `no presence`. Sending the same `requestId` again returns the same decision without a second open order.

## Operator control (`/_sim/`)

To demo every C3 and C5 case without hardware:

```bash
# Someone stands in front of the INTERIOR door PIR (or leaves)
curl -X POST localhost:8000/_sim/presence -H "Content-Type: application/json" -d '{"door": "INTERIOR", "present": false}'

# Interlock (Team 1): with the EXTERIOR door open, a user WITH permission on INTERIOR
# gets "interlock blocked" after the ack (without permission still gets "no permission")
curl -X POST localhost:8000/_sim/door -H "Content-Type: application/json" -d '{"door": "EXTERIOR", "open": true}'

# The node goes offline: presence becomes false and "authorized" never changes (the app times out)
curl -X POST localhost:8000/_sim/node -H "Content-Type: application/json" -d '{"online": false}'

# Force the next result: no permission | not recognized | system error
# or a physical outcome: door opened | interlock blocked | alarm active | opening failed | no presence
curl -X POST localhost:8000/_sim/result -H "Content-Type: application/json" -d '{"result": "opening failed"}'

# Force 503 errors: endpoint = login | presence | access | status
curl -X POST localhost:8000/_sim/failure -H "Content-Type: application/json" -d '{"endpoint": "access", "times": 2}'

# See the current state of the mock
curl localhost:8000/_sim/state
```

## Tests

```bash
python -m unittest discover -s mock_server -v
```

They cover the logic with a controlled clock (8 h session, decision then ack, interlock, offline node, forced results, idempotent `requestId`, `503`) and the full flow over real HTTP.

## Removal at final integration

When Team 3's server and Team 2's nodes run on the model's network:

1. Type Team 3's server IP in the app (**Change** next to *Server*). The app already trusts the lab CA (#41).
2. Repeat the demo against the real services (#9).
3. Delete the `mock_server/` folder in a PR `chore(c4): remove mock server`.

The project PDF requires it: *"Al finalizar se eliminarán las simulaciones utilizadas durante el desarrollo"* (simulations used during development are removed at the end).
