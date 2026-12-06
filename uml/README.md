# UML models — Team 4 (package `04 - Mobile app and UML`)

PlantUML sources (`.puml`). They are imported into the shared Enterprise Architect project, and exported images go in `uml/imagenes/`.

| File | Criterion | Status |
|---|---|---|
| `01_use_cases.puml` | C7 | Ready for review (English) |
| `02_class_diagram.puml` | C8 | 1 to 1 with the code after the English rename (#20). Updated again when #4 and #8 change the code |
| `03_diagrama_secuencia.puml`, `04_diagrama_actividad.puml` | C9 | Pending English translation in #22 (Team 4, C9 owner) |

To preview them in VS Code, install the **PlantUML** extension (jebbs.plantuml) and press `Alt+D` on the file.

Names follow [`documentacion/glossary.md`](../documentacion/glossary.md).

## Use cases (C7)

Based on [`documentacion/uml_use_cases.md`](../documentacion/uml_use_cases.md), the use case diagram of the app in `Gowrgie/ControlAccesoLocal`, adapted to the airlock with two doors.

| Use case | Origin | Criterion |
|---|---|---|
| Log in (with ID and password / with biometrics) | Kept | C2 |
| Link this phone | Kept | C2 |
| Use secure local connection | Kept | C4 |
| **Select door (exterior / interior)** | **New** | C2 |
| **Check PIR presence at the door** | Adapted: before there was a single PIR | C3 |
| Request access | Kept | C2, C4 |
| **Follow the request** | **New**: makes the status polling explicit | C4 |
| View access result | Kept | C5 |
| View technical failure | Kept | C5 |
| **View expired request** | **New**: `expired` status of the contract | C5 |
| **View blocked door** | **New**: airlock interlock (Team 1), no presence or opening failed | C5 |
| Return to idle state | Kept | C5 |

Actors:
- **Registered user.**
- **Access system**: the central server (Team 3), which decides, and the door node (Team 2), which opens the door. The app only shows the result.
- **Android biometric service.**

## Classes (C8)

`02_class_diagram.puml` follows the real packages of `app_movil/app/src/main/java/com/controlacceso/appmovil/`:

| Package | Classes | Role |
|---|---|---|
| `domain` | `AccessDoor`, `MobileSession`, `IdentifiedUser`, `PresenceState`, `RequestStatus`, `AccessResult`, `AccessRequest`, `OperationResult`, `AccessRepository` | Problem model and contract with the network (C6) |
| `ui` | `AccessViewModel`, `AccessUiState`, `AccessScreen` and the three Compose screens | Identification → request → result flow (C2, C3, C5) |
| `data` | `ApiService`, `ApiClient`, `NetworkTopology`, `RemoteAccessRepository`, `DeviceBiometrics` and DTOs | Communication with the system (C4) |
| `navigation` | `AppNavigation`, `Routes` | Navigation recovered from the original app |

Design decisions the diagram shows:
- `AccessViewModel` only knows the **interface** `AccessRepository`. That is why the JUnit tests use a fake repository, and a contract change with Teams 2 and 3 only touches `data/`.
- `AccessResult` separates the **server decision** (authorized, no permission, not recognized, system error) from the **node physical results** (interlock blocked, no presence, opening failed). The app decides neither.
