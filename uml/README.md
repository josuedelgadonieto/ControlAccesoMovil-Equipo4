# UML Models — Team 4 (Package `04 - Mobile Application & UML`)

PlantUML sources (`.puml`) under `uml/`. The same four diagrams live in the Enterprise Architect project, package `04 - Aplicación móvil y UML`, built by script from this model: see [`ea/README.md`](./ea/README.md) (#3).

| File | Criterion | Current Status |
|---|---|---|
| `01_use_cases.puml` | C7 | English, matches the current flow (#22, #39). In EA: `C7 - Use cases` (#3) |
| `02_class_diagram.puml` | C8 | English, 1:1 with the code after `#20`, `#21` (`UiText`) and `#4` (screens wired to the ViewModel), `#39`. In EA: `C8 - Classes`, one package per Kotlin package (#3) |
| `03_sequence_diagram.puml` | C9 | English, with Team 3's flow (app → central server → door node) and physical node outcomes (#22, #39). In EA: `C9 - Sequence` (#3) |
| `04_activity_diagram.puml` | C9 | English, with Team 3's flow and physical node outcomes (#22, #39). In EA: `C9 - Activity` (#3) |

GitHub shows `.puml` files as plain text, so each one is also rendered to SVG in `svg/` and shown below. To preview a `.puml` file in VS Code: install the **PlantUML** extension (`jebbs.plantuml`) and press `Alt+D`. To render the SVG files again after changing a `.puml` file:

```sh
java -jar plantuml.jar -tsvg -o svg uml/*.puml
```

## Diagrams

### C7: Use cases

![C7 - Use case diagram of the mobile app](./svg/01_use_cases.svg)

### C8: Classes

![C8 - Class diagram, one package per Kotlin package](./svg/02_class_diagram.svg)

### C9: Sequence of a full access operation

![C9 - Sequence diagram: app, central server and door node](./svg/03_sequence_diagram.svg)

### C9: Activity of a full access operation

![C9 - Activity diagram with User, App, Server and Node lanes](./svg/04_activity_diagram.svg)

### The same diagrams in Enterprise Architect

Exported from package `04` of the EA project (the trial edition adds a watermark): [use cases](./ea/png/01_use_cases.png), [classes](./ea/png/02_class_diagram.png), [sequence](./ea/png/03_sequence_diagram.png) and [activity](./ea/png/04_activity_diagram.png). See [`ea/README.md`](./ea/README.md).

---

## Use Cases (`C7`)

Derived from [`docs/uml_use_cases.md`](../docs/uml_use_cases.md) (originally from `Gowrgie/ControlAccesoLocal`) and adapted to the two-door airlock:

| Use Case | Origin | Criterion |
|---|---|---|
| Log in with the identifier | Adapted: Team 3 only receives the identifier (`#39`) | C2 |
| **Verify identity on the phone (fingerprint or screen lock)** | **New**: replaces the password and the server-signed challenge (`#39`) | C2 |
| Link this phone | Adapted: the phone remembers the last identifier | C2 |
| Use secure connection | Adapted: HTTPS to Team 3's server | C4 |
| **Select door (exterior / interior)** | **New** | C2 |
| **Check PIR presence at the door** | Adapted: single PIR extended per door | C3 |
| Request access | Preserved | C2, C4 |
| **Follow the request** | **New**: polling of `GET /access/mobile/{requestId}` until the node reports | C4 |
| View access result | Preserved | C5 |
| View technical failure | Preserved | C5 |
| **View unconfirmed opening** | **New**: the node did not report in 30 s; the same request can be checked again | C5 |
| **View blocked door (interlock / no presence / opening failed)** | **New**: airlock interlock (Team 1), lost presence, or failed opening | C5 |
| Return to idle state | Preserved | C5 |

**Actors:**
- **Registered user** (identifies on the mobile app).
- **Access system**: central server (Team 3), which orders the door node (Teams 2 and 1). The app only talks to the server. It resolves permissions and hardware interlock; the app never decides access.
- **Android biometric service** (`BiometricPrompt`: fingerprint or screen lock).

---

## Classes (`C8`)

`02_class_diagram.puml` maps 1:1 to the real Kotlin packages under `app_movil/app/src/main/java/com/controlacceso/appmovil/` (renamed to English in `#20` following [`docs/glossary.md`](../docs/glossary.md)):

| Package | Classes / Types | Responsibility |
|---|---|---|
| `domain` | `AccessDoor`, `MobileSession`, `IdentifiedUser`, `PresenceState`, `RequestStatus`, `AccessResult`, `AccessRequest`, `OperationResult`, `AccessRepository` | Pure OOP domain model & repository contract (C6) |
| `ui` | `AccessViewModel`, `AccessUiState`, `AccessScreen`, `UiText`, `IdentificationScreen`, `RequestScreen`, `ResultScreen` | Identification → Request → Result flow (C2, C3, C5) |
| `data` | `ApiService`, `ApiClient`, `DeviceBiometrics` (+ `BiometricError`), `RemoteAccessRepository`, DTOs (`LoginRequest`, `LoginResponse`, `LogoutRequest`, `PresenceResponse`, `MobileAccessRequest`, `MobileAccessResponse`) | Team 3's API over Retrofit/TLS, identity check on the phone (C4) |
| `navigation` | `AppNavigation`, `Routes` | Screen navigation driven by `AccessViewModel` (`#4`) |

Design decisions captured in the class diagram:
- `AccessViewModel` depends strictly on the **`AccessRepository` interface**, allowing JUnit unit tests to inject a fake repository and isolating any Team 2 / Team 3 API adjustments inside `data/`.
- `AccessResult` distinguishes **server authorization decisions** (`NO_PERMISSION`, `NOT_RECOGNIZED`, `SYSTEM_ERROR`) from **door node physical outcomes** (`DOOR_OPENED`, `INTERLOCK_BLOCKED`, `ALARM_ACTIVE`, `NO_PRESENCE`, `OPENING_FAILED`). The server's `authorized` is not final: the request stays `PENDING` until the node reports. The client never decides either.

---

## Sequence & Activity (`C9`)

`03_sequence_diagram.puml` and `04_activity_diagram.puml` model a complete two-door access operation end to end:
1. User identification: identity check on the phone (fingerprint or screen lock), then `POST /auth/login` with the identifier.
2. Door selection (`EXTERIOR` or `INTERIOR`) and periodic PIR presence polling (enabling **Request access** only when presence is `Active`).
3. Idempotent request submission (`POST /access/mobile` with a UUID) and status polling of `GET /access/mobile/{requestId}` while the result is `authorized` (30 s limit, then "check status").
4. Separate rendering of granted/denied server results, **physical node outcomes** (`INTERLOCK_BLOCKED`, `ALARM_ACTIVE`, `NO_PRESENCE`, `OPENING_FAILED`), HTTP/network failures (`401`, `429`, `503`), and automatic/manual return to idle (`Log out`).
