# Mobile App Integration Proposal (Team 4 ↔ Teams 1, 2 and 3)

> **Status:** 🟡 **Proposal, pending agreement.** Nothing here is final until each team confirms it.
> Last updated: 2026-12-05. Agreements are recorded in [section 5](#5-agreements-log) with date and team.
>
> **Teams 1, 2 and 3: your part is in [section 3](#3-what-we-need-from-each-team).**

---

## 1. Where the app stands today

The Android app (Kotlin, Jetpack Compose) already supports **two doors** (`EXTERIOR` / `INTERIOR`):

- Log in, pick a door, request access only when presence is detected, show the result and return to idle (logs out).
- Understands **both** result vocabularies: the server's decision (`authorized`, `no permission`, `not recognized`, `system error`) and the node's physical outcome (`door opened`, `interlock blocked`, `no presence`, `opening failed`).
- The app **never** decides permissions and **never** controls motors (project rule).
- Until the real integration, it is tested against our [mock server](../mock_server/README.md), which also simulates the interlock. The mock is removed at final integration.

What we know of the other teams (checked 2026-12-05):

| Team | Repo | What is ready |
| :--- | :--- | :--- |
| 1 — Mock-up and interlock | [ZubScale/equipo1-Maqueta-e-interbloqueo](https://github.com/ZubScale/equipo1-Maqueta-e-interbloqueo) | Interlock, one PIR inside the airlock, interior door requires presence, alarm, sounds. No network API (not needed if it runs inside the node). |
| 2 — Door nodes | [GustavoNCC/Proyecto-Final-CASE](https://github.com/GustavoNCC/Proyecto-Final-CASE) | Repo still empty. Agreed "API contract v1" with Team 3 (we have not seen the document). |
| 3 — Central server | [Gowrgie/CentralServerInformationManagement](https://github.com/Gowrgie/CentralServerInformationManagement) | Node API v1 (`/api/v1/access-requests`, `/api/v1/events/sync`, node tokens, TLS 8443) and mobile routes `/auth/login`, `/access/mobile`. |

---

## 2. Proposed flow

The project statement says the node must receive the app's request **"as another access method"** and drive the motor, LEDs and buzzer. Today `/access/mobile` returns the decision only to the app, so **no node ever opens the door**. We propose:

```
 App ──(1) POST /auth/login ───────────────────────────────▶ Central server (Team 3)
     ◀──────────────── sessionToken ──────────────────────────

 App ──(2) GET /presence ─────────────▶ Door node (Team 2) ── reads PIR ──▶ Mock-up (Team 1)

 App ──(3) POST access request ───────▶ Door node (Team 2)
           {requestId, door, sessionToken}     │
                                               ├─(4) POST /api/v1/access-requests ─▶ Central server
                                               │     {requestId, nodeId, door,          decides:
                                               │      accessMethod: "mobile",           authorized /
                                               │      sessionToken}                     no permission / ...
                                               │
                                               ├─(5) if authorized → solicitar_apertura() ─▶ Mock-up
                                               │     door opened / interlock blocked / no presence / ...
                                               │
     ◀──────────(6) final result ──────────────┘
                                                (7) node reports the event later via /api/v1/events/sync
```

Why this option:

- Team 3 **does not need a new route**: `accessMethod: "mobile"` already exists in contract v1.
- The app receives the **real outcome** (did the door open?), not only the permission decision.
- The same path as the other access methods (buttons, GUI, facial), as the statement asks.

Alternative (if Teams 2 and 3 prefer it): the app keeps calling `/access/mobile` on the server, and the **server notifies the node** to open, then returns the physical outcome to the app. This needs a server → node channel that does not exist today.

---

## 3. What we need from each team

### Team 3 — Central server

| # | Request | Why |
| :---: | :--- | :--- |
| 3.1 | In `/api/v1/access-requests`, accept an optional `sessionToken` when `accessMethod` is `"mobile"`, and resolve the user from the session (`resolve_session`). | The node cannot capture the identity of a phone user; the session proves it. |
| 3.2 | Invalid or expired session → **`401`**, not `200` with `"not recognized"`. | The app must know it has to log in again. Sessions are kept in memory, so they are lost when the server restarts. |
| 3.3 | Database failure in mobile routes → **`503`**, as in the node routes. | Same handling for every client. |
| 3.4 | `POST /auth/logout` (`end_session` already exists). | The app logs out when it returns to idle (criterion C5). |
| 3.5 | Login asks only for `identifier`. Add a password or PIN? | Anyone who knows an identifier could log in as that user. |
| 3.6 | *(Only if the alternative flow is chosen)* `requestId` in `/access/mobile` and a way to notify the node. | Idempotent retries; the door must open. |
| 3.7 | *(Optional)* Version the routes (`/api/v1/auth/...`) and send the token in `Authorization: Bearer`. | Consistency with contract v1. |
| 3.8 | Share the self-signed certificate of port 8443 and the server IP for the demo. | The app only trusts certificates it ships with. |

### Team 2 — Door nodes

| # | Request | Why |
| :---: | :--- | :--- |
| 2.1 | Agree on the flow of [section 2](#2-proposed-flow) (or the alternative). | Decides how the app connects. |
| 2.2 | Expose on each node: `GET /presence` and `POST` access request (`requestId`, `door`, `sessionToken`) returning the **final** result. Route names can be yours; we adapt. | Criteria C3 (presence) and C4 (request to the system). |
| 2.3 | Translate the mock-up outcomes to the contract vocabulary (`BLOQUEADO_INTERBLOQUEO` → `interlock blocked`, etc.). | The app and the server use the contract vocabulary. |
| 2.4 | Share the contract v1 document agreed with Team 3. | Your repo is empty; we want to stay consistent with it. |
| 2.5 | IP/port of each node (one per door or one for both?), and TLS certificate if you use it. | Configuration of the app (issue #8). |

### Team 1 — Mock-up and interlock

| # | Question | Why |
| :---: | :--- | :--- |
| 1.1 | The only PIR is inside the airlock. How is presence **in front of the exterior door** detected? | The app must enable the request only when someone is at that door (C3). |
| 1.2 | `BLOQUEADO_ALARMA` is not in contract v1. How should it be reported? | It must be added to the contract so the app can show it. |
| 1.3 | Does the mock-up run on the same Raspberry Pi as the Team 2 node, or do they talk over the network? | Defines where the outcome comes from. |

---

## 4. Result vocabulary

| Contract v1 (wire) | Produced by | Mock-up (Team 1) | App (`ResultadoAcceso`) | Shown to the user |
| :--- | :--- | :--- | :--- | :--- |
| `authorized` / `door opened` | server / node | door opens | `AUTORIZADO` | Access granted |
| `no permission` | server | — | `SIN_PERMISO` | No permission for this door |
| `not recognized` | server | — | `NO_RECONOCIDO` | Could not identify you |
| `system error` | server | — | `ERROR_SISTEMA` | System error, try again |
| `interlock blocked` | node | `BLOQUEADO_INTERBLOQUEO` | `BLOQUEADO_INTERBLOQUEO` | The other door is open |
| `no presence` | node | `BLOQUEADO_SIN_PRESENCIA` | `SIN_PRESENCIA` | Nobody detected at the door |
| `opening failed` | node | — | `FALLA_APERTURA` | Door could not open |
| *(missing)* | node | `BLOQUEADO_ALARMA` | *(pending, see 1.2)* | — |

App names will change to English in issue #20 (glossary in [`glossary.md`](./glossary.md)); wire codes do not change.

---

## 5. Agreements log

| Date | Topic | Agreement | Confirmed by |
| :--- | :--- | :--- | :--- |
| 2026-12-05 | Team 3 proposal received (`/auth/login`, `/access/mobile`) | App already accepts its vocabulary and door codes. | Team 4 |
| — | Flow (section 2 or alternative) | *pending* | Teams 2, 3 |
| — | Presence source per door | *pending* | Teams 1, 2 |
| — | Hosts, ports and certificates | *pending* | Teams 2, 3 |

Pending:

- [ ] Flow agreed (2.1)
- [ ] Presence per door (1.1, 2.2)
- [ ] Session validation through the node (3.1)
- [ ] `401` / `503` / logout (3.2 – 3.4)
- [ ] Alarm result in the contract (1.2)
- [ ] Hosts, ports and certificates (2.5, 3.8)
- [ ] Contract v1 document received (2.4)

---

## Appendix A — Original contract of the recovered app

The app recovered from [Gowrgie/ControlAccesoLocal](https://github.com/Gowrgie/ControlAccesoLocal) (one Raspberry Pi, one door) uses [`mobile_api_contract.md`](./mobile_api_contract.md). It is the API the current `ApiService.kt` still calls; issue #8 replaces it with the agreed one.

| Operation | Route |
| :--- | :--- |
| Log in (ID + password, optional biometric key) | `POST /sessions` |
| Biometric challenge / login | `POST /sessions/biometric/challenge`, `POST /sessions/biometric` |
| Log out | `DELETE /sessions` |
| Presence (PIR) | `GET /presence` → `{"present": true\|false}` |
| Access request | `POST /access-requests` `{"request_id": "<uuid>"}` → `202` |
| Request status | `GET /access-requests/{request_id}` → `state` + `result` |

## Appendix B — Mock server

[`mock_server/servidor_simulado.py`](../mock_server/servidor_simulado.py) implements both topologies so the app can be developed without the other teams:

| Mode | Command |
| :--- | :--- |
| Central server (`door` in the request) | `python mock_server/servidor_simulado.py --modo central --puerto 8000` |
| One node per door | `--modo nodo --puerta exterior --puerto 8001` and `--modo nodo --puerta interior --puerto 8002` |

It simulates presence, the interlock (`/_sim/puerta`), physical outcomes and `429`/`503` failures from `/_sim/`. Permissions are decided by the mock, never by the app. It is removed at final integration ([procedure](../mock_server/README.md#eliminación-en-la-integración-final)).
