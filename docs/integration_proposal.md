# Mobile App Integration Proposal (Team 4 ↔ Teams 1, 2 and 3)

> **Status:** 🟢 **Aligned across Teams 1, 2, 3, and 4** (Team 3: 2026-12-05 CSIM-19; Teams 1 & 2: 2026-12-06; lab CA & in-app IP: 2026-12-07).
> Last updated: 2026-12-07. Agreements are recorded in [section 5](#5-agreements-log) with date and team.
>
> **Teams 1, 2 and 3: your part is in [section 3](#3-what-we-need-from-each-team).**

---

## 1. Where the app stands today

The Android app (Kotlin, Jetpack Compose) already supports **two doors** (`EXTERIOR` / `INTERIOR`):

- Log in, pick a door, request access only when presence is detected, show the result and return to idle (logs out).
- Understands **both** result vocabularies: the server's decision (`authorized`, `no permission`, `not recognized`, `system error`) and the node's physical outcome (`door opened`, `interlock blocked`, `alarm active`, `no presence`, `opening failed`).
- The app **never** decides permissions and **never** controls motors (project rule).
- Until the real integration, it is tested against our [mock server](../mock_server/README.md), which also simulates the interlock. The mock is removed at final integration.

What we know of the other teams (checked 2026-12-07):

| Team | Repo | What is ready |
| :--- | :--- | :--- |
| 1 — Mock-up and interlock | [ZubScale/equipo1-Maqueta-e-interbloqueo](https://github.com/ZubScale/equipo1-Maqueta-e-interbloqueo) | Interlock, one PIR inside the airlock, interior door requires presence, alarm, sounds. Integrated inside Team 2's door node. |
| 2 — Door nodes | [GustavoNCC/Proyecto-Final-CASE](https://github.com/GustavoNCC/Proyecto-Final-CASE) | Node package and contract delivered (`Equipo2_Paquete.zip` / `CONTRATO_API.md`): one Raspberry Pi for both doors with Team 1 hardware logic integrated, calling Team 3's TLS 8443 command/ack/presence routes (tested end to end). |
| 3 — Central server | [Gowrgie/CentralServerInformationManagement](https://github.com/Gowrgie/CentralServerInformationManagement) | Node API v1 (`/api/v1/access-requests`, `/api/v1/events/sync`, node tokens, TLS 8443). Mobile routes `/auth/login`, `/auth/logout`, `GET /presence`, `POST /access/mobile`, `GET /access/mobile/{requestId}`. Node command channel and presence reporting (CSIM-19). |

---

## 2. Proposed flow: we follow Team 3's design

We adopt the flow Team 3 already designed in
[`diagrams/BPMN-Access-Request.md`](https://github.com/Gowrgie/CentralServerInformationManagement/blob/main/diagrams/BPMN-Access-Request.md):
**the app talks to the central server, and the server notifies the door node.**
**The app never connects to a door node.**
The app adapts to Team 3's routes (issue #39). We only ask for what the app needs to meet the rubric.

```
 App ──(1) POST /auth/login {identifier} ─────────────────▶ Central server (Team 3)
     ◀──────────────── sessionToken ─────────────────────────

 App ──(2) presence of the selected door ─────────────────▶ Central server ◀── node reports PIR (Team 2 / Team 1)
     ◀──────────────── present: true | false ────────────────

 App ──(3) POST /access/mobile {sessionToken, door, requestId} ─▶ Central server
                                                                   │ decides permission
                                                                   ├─(4) authorized → notifies the door node (Team 2)
                                                                   │        node checks interlock, opens or blocks (Team 1)
                                                                   │◀─(5) node reports the physical outcome
 App ──(6) GET request status by requestId ───────────────────▶ │
     ◀──────── final result: door opened / no permission / interlock blocked / no presence / ...
```

What the app changed (Team 4, issue #39):

| Recovered app | Now (Team 3's API) |
| :--- | :--- |
| `POST /sessions` (ID + password) | `POST /auth/login` (`identifier`) → `sessionToken` |
| Biometric challenge signed by the server | Fingerprint check on the phone **before** `/auth/login` (BiometricPrompt), as Team 3's guide expects ("the identifier of the user already verified on the phone"). The phone remembers the last identifier. |
| `GET /presence` on the Raspberry Pi, with Bearer token | `GET /presence?door=EXTERIOR\|INTERIOR` on the central server, no session |
| `POST /access-requests` + `GET /access-requests/{id}` | `POST /access/mobile` `{sessionToken, door, requestId}` + `GET /access/mobile/{requestId}` |
| `DELETE /sessions` | `POST /auth/logout` `{sessionToken}` |
| `state` + `result` (`pending`, `busy`, `expired`…) | Only `result`: `authorized` means "waiting for the node"; any other value is final. After 30 s without a physical result the app shows "not confirmed" and lets the user check the same `requestId` again. |
| Spanish result codes, `API_MODE` with one node per door | Contract vocabulary only; one URL (`API_URL_CENTRAL`) |

---

## 3. What we need from each team

### Team 3 — Central server

✅ **Answered 2026-12-05 (CSIM-19) and completed 2026-12-07 (#51).** 3.1–3.7 are resolved: repository TLS 8443 routes confirmed (3.7), app trusts the shared lab CA (`lab_ca.pem`), and the server IP is entered directly on the phone (3.6). See [section 5](#5-agreements-log).

| # | Request | Why |
| :---: | :--- | :--- |
| 3.1 | **Notify the door node after a grant**, as in your BPMN ("Return grant and notify the target door node"). Agree with Team 2 how (node endpoint or node polling). Note: your integration guide says the opposite ("the server sends no other instruction to the node"); which one is final? | Without it the door never opens from the app. It is already part of your BPMN. |
| 3.2 | Accept a `requestId` in `/access/mobile` and add a route to **read the request status** (e.g. `GET /access/mobile/{requestId}`) that returns the physical outcome once the node reports it. | The app must show if the door really opened or the interlock blocked it. |
| 3.3 | **Presence per door** for the app (e.g. `GET /presence?door=EXTERIOR`), from what the nodes report. | Criterion C3: the app enables the request only when presence is detected. |
| 3.4 | Invalid or expired session → **`401`**; database failure → **`503`** (as in node routes). | The app must know when to log in again. Sessions live in memory and are lost on restart. |
| 3.5 | *(Nice to have)* `POST /auth/logout` (`end_session` already exists). | Return to idle (C5) closes the session. |
| 3.6 | Share the self-signed certificate of port 8443 and the server IP for the demo. | The app only trusts certificates it ships with. |
| 3.7 | Confirm which version is current: the integration guide (`.docx`, HTTP on port 8000, `/access/node`) or the repository (TLS on 8443, `/api/v1/...` for nodes). The mobile routes are the same in both. | The app must point to the right host, port and certificate. |

### Team 2 — Door nodes

✅ **Answered 2026-12-06** (`Equipo2_Paquete.zip`, `EQUIPO4.md`; contract in `nodo-acceso/docs/CONTRATO_API.md` §4–5). 2.1–2.5 are done on the node and tested end to end with their simulated server. See [section 5](#5-agreements-log).

> **The app never connects to the node.** The node does not need a mobile API (`[api_local]`, `ServidorApiMovil`): it only talks to Team 3's server. The app gets presence and results from that server.

Team 3 already has the server side ready. Your node must call these routes (TLS 8443, node token):

- `GET /api/v1/nodes/{nodeId}/commands`: long-poll (up to ~20 s) for a pending open order.
- `POST /api/v1/nodes/{nodeId}/commands/{commandId}/ack` with `{"outcome": "door opened" | "interlock blocked" | "alarm active" | "opening failed" | "no presence"}`.
- `POST /api/v1/nodes/{nodeId}/presence` with `{"door": "EXTERIOR" | "INTERIOR", "present": true | false}`, at least every 5 s (after 5 s without a report the server answers `false`).

| # | Request | Why |
| :---: | :--- | :--- |
| 2.1 | Agree with Team 3 how the server **notifies the node** of a mobile grant (3.1). | The node is who opens the door. |
| 2.2 | Report the **physical outcome** of that request to the server right away (with its `requestId`), not only in the later sync. | The app reads it from the server (3.2). |
| 2.3 | Report the **PIR presence** of each door to the server (3.3). | Criterion C3. |
| 2.4 | Translate mock-up outcomes to the contract vocabulary (`BLOQUEADO_INTERBLOQUEO` → `interlock blocked`, etc.). | The app and the server use the contract vocabulary. |
| 2.5 | Share the contract v1 document agreed with Team 3. | Received 2026-12-06 in `nodo-acceso/docs/CONTRATO_API.md` (§4–5) inside `Equipo2_Paquete.zip`. |

### Team 1 — Mock-up and interlock

✅ **Resolved 2026-12-06** via Team 2's package (shared airlock PIR feeds `GET /presence`) and Team 3 PR #17 (`alarm active` added to contract). See [section 5](#5-agreements-log).

| # | Question | Why |
| :---: | :--- | :--- |
| 1.1 | The only PIR is inside the airlock. How is presence **in front of the exterior door** detected? | The app must enable the request only when someone is at that door (C3). |
| 1.2 | `BLOQUEADO_ALARMA` is not in contract v1. How should it be reported? | It must be added to the contract so the app can show it. |
| 1.3 | Does the mock-up run on the same Raspberry Pi as the Team 2 node, or do they talk over the network? | Defines where the outcome comes from. |

---

## 4. Result vocabulary

| Contract v1 (wire) | Produced by | Mock-up (Team 1) | App (`AccessResult`) | Shown to the user |
| :--- | :--- | :--- | :--- | :--- |
| `authorized` | server | — | *(not final: keep polling)* | Opening the door… |
| `door opened` | node | door opens | `DOOR_OPENED` | Door opened, you may enter |
| `no permission` | server | — | `NO_PERMISSION` | No permission for this door |
| `not recognized` | server | — | `NOT_RECOGNIZED` | Could not identify you |
| `system error` | server | — | `SYSTEM_ERROR` | System error, try again |
| `interlock blocked` | node | `BLOQUEADO_INTERBLOQUEO` | `INTERLOCK_BLOCKED` | The other door is open |
| `no presence` | node | `BLOQUEADO_SIN_PRESENCIA` | `NO_PRESENCE` | Nobody detected at the door |
| `opening failed` | node | — | `OPENING_FAILED` | Door could not open |
| `alarm active` | node | `BLOQUEADO_ALARMA` | `ALARM_ACTIVE` | The airlock is in alarm |

In `GET /access/mobile/{requestId}`, `authorized` is only the server's decision; the result changes to the physical outcome when the node sends its ack. The app keeps polling until then, or shows a timeout.

App names match the English glossary in [`glossary.md`](./glossary.md) (#20); wire codes do not change.

---

## 5. Agreements log

| Date | Topic | Agreement | Confirmed by |
| :--- | :--- | :--- | :--- |
| 2026-12-05 | Team 3 proposal received (`/auth/login`, `/access/mobile`) | App already accepts its vocabulary and door codes. | Team 4 |
| 2026-12-05 | Flow | Team 4 adopts Team 3's BPMN flow (app → server → node). | Team 4 |
| 2026-12-05 | Login | Login sends only `identifier`; the app verifies the user locally (biometrics) first, as Team 3's guide says. No password or PIN requested. | Team 4 |
| 2026-12-05 | Server → node notification | Long-poll command channel: `GET /api/v1/nodes/{nodeId}/commands` + `.../ack` with the physical outcome. Server side ready; Team 2 must implement the node side. | Team 3 |
| 2026-12-05 | Request status | `POST /access/mobile {sessionToken, door, requestId}` + `GET /access/mobile/{requestId}` → `{requestId, door, result}`; `authorized` first, then the physical outcome. `404` if unknown. | Team 3 |
| 2026-12-05 | Presence per door | `GET /presence?door=EXTERIOR` → `{door, present}`, fed by the node (`POST /api/v1/nodes/{nodeId}/presence`), fails closed after 5 s. | Teams 1, 2, 3 |
| 2026-12-05 | Errors and logout | `401` for missing or expired session on `/access/mobile`; `503` on database failure; `POST /auth/logout {sessionToken}`. Sessions last 8 h. | Team 3 |
| 2026-12-06 | Node side of commands, ack and presence | Node long-polls `GET /api/v1/nodes/{nodeId}/commands?wait=20`, acks the physical outcome (seen at once in `GET /access/mobile/{requestId}`) and reports presence every 2 s and on change. It checks the PIR again when the order arrives (`no presence` if nobody is there). | Team 2 |
| 2026-12-06 | One PIR for both doors | There is one PIR inside the airlock, so `EXTERIOR` and `INTERIOR` presence always have the same value. | Team 2 |
| 2026-12-06 | Alarm | Reported as `interlock blocked` for now (Team 2 proposed a separate value to Team 3). The app text for `interlock blocked` mentions the alarm. | Team 2, Team 4 |
| 2026-12-06 | Alarm as its own result | `alarm active` is a physical result (Gowrgie/CentralServerInformationManagement#17). The app shows it as `ALARM_ACTIVE`, and the `interlock blocked` text no longer mentions the alarm (#46). | Team 3, Team 4 |
| 2026-12-06 | Orders without ack | A command the node never acks expires after 30 s and becomes `opening failed` (same PR). It matches the app's 30 s wait. | Team 3 |
| 2026-12-06 | Node off or busy | The status stays `authorized` while the node handles another attempt, or forever if it is off. Team 2 suggested stopping at ~30 s; the app waits 30 s and then shows "not confirmed" with "check status". | Team 2, Team 4 |
| 2026-12-06 | Same identifiers | The node verifies identity locally and sends only the identifier, so identifiers must be the same in the Raspberry's local database and in Team 3's. | Team 2 |
| 2026-12-07 | Server IP and certificate (3.6) | App trusts the shared lab CA (`lab_ca.pem`) for any host; Team 3's demo server IP on port `8443` is entered directly on the phone (`ServerSettings`, #51). | Team 3, Team 4 |
| 2026-12-07 | Transport and port (3.7) | Confirmed repository contract: HTTPS TLS on port `8443` with Team 3's routes (`/auth/login`, `/presence`, `/access/mobile`). | Team 3, Team 4 |

Checklist:

- [x] Server notifies the node, server side (3.1)
- [x] Node implements commands, ack and presence (2.1, 2.2, 2.3)
- [x] Request status with physical outcome, server side (3.2)
- [x] Presence per door, server side (3.3)
- [x] Presence in front of the exterior door resolved via shared airlock PIR (1.1)
- [x] `401` / `503` / logout (3.4, 3.5)
- [x] Alarm result in the contract (1.2): `alarm active` (#46)
- [x] Shared lab CA certificate bundled (`lab_ca.pem`) and IP configurable on device (3.6, #51)
- [x] Contract v1 document received (`CONTRATO_API.md`, 2.5)
- [x] Repository TLS 8443 contract confirmed (3.7)

---

## Appendix A — Original contract of the recovered app

The app recovered from [Gowrgie/ControlAccesoLocal](https://github.com/Gowrgie/ControlAccesoLocal) (one Raspberry Pi, one door) uses [`mobile_api_contract.md`](./mobile_api_contract.md). **Historical:** in that project the app talked directly to the Raspberry Pi. That is **not** the flow of this project (see section 2). The app's `NodePerDoor` topology comes from that stage and will be removed when the app adapts to Team 3's routes.

| Operation | Route |
| :--- | :--- |
| Log in (ID + password, optional biometric key) | `POST /sessions` |
| Biometric challenge / login | `POST /sessions/biometric/challenge`, `POST /sessions/biometric` |
| Log out | `DELETE /sessions` |
| Presence (PIR) | `GET /presence` → `{"present": true\|false}` |
| Access request | `POST /access-requests` `{"request_id": "<uuid>"}` → `202` |
| Request status | `GET /access-requests/{request_id}` → `state` + `result` |

## Appendix B — Mock server

[`mock_server/mock_server.py`](../mock_server/mock_server.py) mimics Team 3's mobile routes (`/auth/login`, `/auth/logout`, `/presence`, `/access/mobile`, `/access/mobile/{requestId}`) so the app can be developed without the other teams:

```bash
python mock_server/mock_server.py --port 8000
```

After `authorized` it also plays the door node: it acks the physical outcome (`door opened`, `interlock blocked`, `alarm active`, `opening failed`, `no presence`). From `/_sim/` it simulates presence, the interlock, an offline node, forced results and `503` failures. Permissions are decided by the mock, never by the app. It is removed at final integration ([procedure](../mock_server/README.md#removal-at-final-integration)).
