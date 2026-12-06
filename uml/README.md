# UML Models — Team 4 (Package `04 - Mobile Application & UML`)

PlantUML sources (`.puml`) under `uml/`. They are imported into the shared Enterprise Architect project (`Package 04`), and exported snapshots belong in `uml/imagenes/`.

| File | Criterion | Current Status |
|---|---|---|
| `01_use_cases.puml` | C7 | English, matches the current flow (#22). EA Package `04` sync in `#3` |
| `02_class_diagram.puml` | C8 | English, 1:1 with the code after `#20`, `#21` (`UiText`) and `#4` (screens wired to the ViewModel). EA sync in `#3` |
| `03_sequence_diagram.puml` | C9 | English, with Team 3's flow (app → central server → door node) and physical node outcomes (#22) |
| `04_activity_diagram.puml` | C9 | English, with Team 3's flow and physical node outcomes (#22) |

To preview them in VS Code: install the **PlantUML** extension (`jebbs.plantuml`) and press `Alt+D` on any `.puml` file.

---

## Use Cases (`C7`)

Derived from [`docs/uml_use_cases.md`](../docs/uml_use_cases.md) (originally from `Gowrgie/ControlAccesoLocal`) and adapted to the two-door airlock:

| Use Case | Origin | Criterion |
|---|---|---|
| Log in (with ID & password / with biometrics) | Preserved | C2 |
| Link this phone | Preserved | C2 |
| Use secure local connection | Preserved | C4 |
| **Select door (exterior / interior)** | **New** | C2 |
| **Check PIR presence at the door** | Adapted: single PIR extended per door | C3 |
| Request access | Preserved | C2, C4 |
| **Follow the request** | **New**: explicit polling of `GET /access-requests/{id}` | C4 |
| View access result | Preserved | C5 |
| View technical failure | Preserved | C5 |
| **View expired request** | **New**: `EXPIRED` contract state | C5 |
| **View blocked door (interlock / no presence)** | **New**: airlock interlock (Team 1), lost presence, or failed opening | C5 |
| Return to idle state | Preserved | C5 |

**Actors:**
- **Registered user** (identifies on the mobile app).
- **Access system**: central server (Team 3) and/or door node (Team 2), depending on the topology (`NetworkTopology`). It resolves permissions and hardware interlock; the app never decides access.
- **Android biometric service** (`BiometricPrompt` + Android Keystore).

---

## Classes (`C8`)

`02_class_diagram.puml` maps 1:1 to the real Kotlin packages under `app_movil/app/src/main/java/com/controlacceso/appmovil/` (renamed to English in `#20` following [`docs/glossary.md`](../docs/glossary.md)):

| Package | Classes / Types | Responsibility |
|---|---|---|
| `domain` | `AccessDoor`, `MobileSession`, `IdentifiedUser`, `PresenceState`, `RequestStatus`, `AccessResult`, `AccessRequest`, `OperationResult`, `AccessRepository` | Pure OOP domain model & repository contract (C6) |
| `ui` | `AccessViewModel`, `AccessUiState`, `AccessScreen`, `UiText`, `IdentificationScreen`, `RequestScreen`, `ResultScreen` | Identification → Request → Result flow (C2, C3, C5) |
| `data` | `ApiService`, `ApiClient`, `DeviceBiometrics` (+ `NewBiometricKey`, `BiometricCredential`, `BiometricError`), `NetworkTopology`, `RemoteAccessRepository`, DTOs (`AccessRequestModels`, `SessionModels`) | Network topologies (`CentralServer` / `NodePerDoor`), Retrofit/TLS, Keystore biometrics (C4) |
| `navigation` | `AppNavigation`, `Routes` | Screen navigation driven by `AccessViewModel` (`#4`) |

Design decisions captured in the class diagram:
- `AccessViewModel` depends strictly on the **`AccessRepository` interface**, allowing JUnit unit tests to inject a fake repository and isolating any Team 2 / Team 3 API adjustments inside `data/`.
- `AccessResult` distinguishes **server authorization decisions** (`AUTHORIZED`, `NO_PERMISSION`, `NOT_RECOGNIZED`, `SYSTEM_ERROR`) from **door node physical outcomes** (`INTERLOCK_BLOCKED`, `NO_PRESENCE`, `OPENING_FAILED`). The client never decides either.

---

## Sequence & Activity (`C9`)

`03_sequence_diagram.puml` and `04_activity_diagram.puml` model a complete two-door access operation end to end:
1. User identification (ID + password, optional device linking, or Android biometrics).
2. Door selection (`EXTERIOR` or `INTERIOR`) and periodic PIR presence polling (enabling **Request access** only when presence is `Active`).
3. Idempotent request submission (UUID) and status polling (`PENDING` / `BUSY` → `COMPLETED` or `EXPIRED`).
4. Separate rendering of granted/denied server results, **physical node outcomes** (`INTERLOCK_BLOCKED`, `NO_PRESENCE`, `OPENING_FAILED`), HTTP/network failures (`401`, `429`, `503`), and automatic/manual return to idle (`Log out`).
