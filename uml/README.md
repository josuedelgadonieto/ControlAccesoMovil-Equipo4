# UML Models — Team 4 (Package `04 - Mobile Application & UML`)

PlantUML sources (`.puml`) under `uml/`. They are imported into the shared Enterprise Architect project (`Package 04`), and exported snapshots belong in `uml/imagenes/`.

| File | Criterion | Current Status |
|---|---|---|
| `01_casos_de_uso.puml` | C7 | Merged in `main` (PR #14); English `.puml` translation tracked in `#22` and EA Package `04` sync in `#3` |
| `02_diagrama_clases.puml` | C8 | Updated in `#8` (PR #28); post-`#20` English class names & final `#4` screen sync tracked in `#22` and `#3` |
| `03_diagrama_secuencia.puml` | C9 | Merged in `main` with two doors & physical node outcomes (PR #16, PR #29); English `.puml` translation in `#22` |
| `04_diagrama_actividad.puml` | C9 | Merged in `main` with two doors & physical node outcomes (PR #16, PR #29); English `.puml` translation in `#22` |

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
| **View presence (PIR per door)** | Adapted: single PIR extended per door | C3 |
| Request access | Preserved | C2, C4 |
| **Track access request status** | **New**: explicit polling of `GET /access-requests/{id}` | C4 |
| View result | Preserved | C5 |
| View technical failure | Preserved | C5 |
| **View expired request** | **New**: `EXPIRED` contract state | C5 |
| **View blocked door (interlock / no presence / opening failed)** | **New**: airlock interlock (Team 1), lost presence, or failed opening | C5 |
| Return to idle state | Preserved | C5 |
| Log out | Preserved | C5 |

**Actors:**
- **User** (registered user identifying on the mobile app).
- **Access system**: central server (Team 3) and/or door node (Team 2), depending on the topology (`NetworkTopology`). It resolves permissions and hardware interlock; the app never decides access.
- **Android biometric service** (`BiometricPrompt` + Android Keystore).

---

## Classes (`C8`)

`02_diagrama_clases.puml` maps 1:1 to the real Kotlin packages under `app_movil/app/src/main/java/com/controlacceso/appmovil/` (renamed to English in `#20` following [`docs/glossary.md`](../docs/glossary.md)):

| Package | Classes / Types | Responsibility |
|---|---|---|
| `domain` | `AccessDoor`, `MobileSession`, `IdentifiedUser`, `PresenceState`, `RequestStatus`, `AccessResult`, `AccessRequest`, `OperationResult`, `AccessRepository` | Pure OOP domain model & repository contract (C6) |
| `ui` | `AccessViewModel`, `AccessUiState`, `AccessScreen`, `IdentificationScreen`, `RequestScreen`, `ResultScreen` | Identification → Request → Result flow (C2, C3, C5) |
| `data` | `ApiService`, `ApiClient`, `DeviceBiometrics`, `NetworkTopology`, `RemoteAccessRepository`, DTOs (`AccessRequestModels`, `SessionModels`) | Network topologies (`CentralServer` / `NodePerDoor`), Retrofit/TLS, Keystore biometrics (C4) |
| `navigation` | `AppNavigation`, `Routes` | Screen navigation graph (being wired to `AccessViewModel` in `#4`) |

Design decisions captured in the class diagram:
- `AccessViewModel` depends strictly on the **`AccessRepository` interface**, allowing JUnit unit tests to inject a fake repository and isolating any Team 2 / Team 3 API adjustments inside `data/`.
- `AccessResult` distinguishes **server authorization decisions** (`AUTHORIZED`, `NO_PERMISSION`, `NOT_RECOGNIZED`, `SYSTEM_ERROR`) from **door node physical outcomes** (`INTERLOCK_BLOCKED`, `NO_PRESENCE`, `OPENING_FAILED`). The client never decides either.

---

## Sequence & Activity (`C9`)

`03_diagrama_secuencia.puml` and `04_diagrama_actividad.puml` model a complete two-door access operation end to end:
1. User identification (ID + password, optional device linking, or Android biometrics).
2. Door selection (`EXTERIOR` or `INTERIOR`) and periodic PIR presence polling (enabling **Request access** only when presence is `Active`).
3. Idempotent request submission (UUID) and status polling (`PENDING` / `BUSY` → `COMPLETED` or `EXPIRED`).
4. Separate rendering of granted/denied server results, **physical node outcomes** (`INTERLOCK_BLOCKED`, `NO_PRESENCE`, `OPENING_FAILED`), HTTP/network failures (`401`, `429`, `503`), and automatic/manual return to idle (`Log out`).
