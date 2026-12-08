# UML - Team 4 (package `04 - Aplicación móvil y UML`)

The four diagrams of the mobile app. GitHub draws them directly (Mermaid):

| Criterion | Diagram |
| :---: | :--- |
| C7 | [Use cases](./01_use_cases.md) |
| C8 | [Classes](./02_class_diagram.md) |
| C9 | [Sequence of a full access operation](./03_sequence_diagram.md) |
| C9 | [Activity of a full access operation](./04_activity_diagram.md) |

The same diagrams are in the Enterprise Architect project, package `04`, inside the shared project of the four teams. The EA files are in [`ea/`](./ea/README.md): the project, the XMI export to import it, the images exported from EA and the scripts that build it.

## Use cases (C7)

What changed from the recovered app (`Gowrgie/ControlAccesoLocal`, see [`docs/uml_use_cases.md`](../docs/uml_use_cases.md)):

| Use case | Origin |
| :--- | :--- |
| Log in with the identifier | Adapted: Team 3's server only receives the identifier (#39) |
| Verify identity on the phone | Kept from the recovered app: fingerprint or screen lock |
| Link this phone | Adapted: the phone remembers the last identifier |
| Use secure connection | Adapted: HTTPS to Team 3's server |
| Select door | New: two doors |
| Check PIR presence at the door | Adapted: presence per door |
| Request access | Kept |
| Follow the request | New: the app checks the request until the node reports |
| View access result / technical failure | Kept |
| View unconfirmed opening | New: the node did not report in 30 s |
| View blocked door | New: interlock, alarm, no presence or opening failed |
| Return to idle state | Kept |

## Classes (C8)

Every class of `app_movil/app/src/main/java/com/controlacceso/appmovil/` is in the diagram, by package:

| Package | Classes |
| :--- | :--- |
| `domain` | `AccessDoor`, `IdentifiedUser`, `MobileSession`, `PresenceState`, `AccessRequest`, `RequestStatus`, `AccessResult`, `OperationResult`, `AccessRepository` |
| `ui` | `AccessViewModel`, `AccessUiState`, `AccessScreen`, `UiText`, `IdentificationScreen`, `RequestScreen`, `ResultScreen` |
| `data` | `RemoteAccessRepository`, `ApiService`, `ApiClient`, `DeviceBiometrics`, `BiometricError` and the request/response classes |
| `navigation` | `AppNavigation`, `Routes` |

## Sequence and activity (C9)

Both follow one access from start to end: identity check on the phone, log in, door selection, presence, request, the node's physical result and the return to the start.
