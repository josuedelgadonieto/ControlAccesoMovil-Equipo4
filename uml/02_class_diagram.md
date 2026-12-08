# C8 - Classes

The classes of `app_movil/` (package `com.controlacceso.appmovil`), split in three views so each one fits on screen. Together they hold every class of the code.

## 1. App structure (MVVM)

```mermaid
classDiagram
    direction LR

    class MainActivity {
        <<FragmentActivity>>
    }
    class AppNavigation {
        <<Composable>>
    }
    class Routes {
        <<object>>
    }
    class IdentificationScreen {
        <<Composable>>
        serverAddress
        onChangeServer(text) Boolean
        onLogIn(identifier, verifyUser)
    }
    class RequestScreen {
        <<Composable>>
        onSelectDoor(door)
        onRequestAccess()
        onReturnToIdle()
    }
    class ResultScreen {
        <<Composable>>
        onCheckStatus()
        onReturnToIdle()
    }
    class AccessViewModel {
        +uiState: StateFlow~AccessUiState~
        +logIn(identifier, verifyUser)
        +selectDoor(door: AccessDoor)
        +requestAccess()
        +retryRequestStatus()
        +returnToIdle()
    }
    class AccessUiState {
        <<data>>
        +screen: AccessScreen
        +session: MobileSession?
        +selectedDoor: AccessDoor
        +presence: PresenceState?
        +request: AccessRequest?
        +finalResult: AccessResult?
        +message: UiText?
        +canRequestAccess: Boolean
        +canRetryStatus: Boolean
    }
    class AccessScreen {
        <<enumeration>>
        IDENTIFICATION
        REQUEST
        RESULT
    }
    class AccessRepository {
        <<interface>>
        +logIn(identifier) OperationResult~MobileSession~
        +logOut(session) OperationResult~Unit~
        +getPresence(door) OperationResult~PresenceState~
        +sendRequest(session, requestId, door) OperationResult~AccessRequest~
        +getRequestStatus(requestId, door) OperationResult~AccessRequest~
    }
    class RemoteAccessRepository {
        -service: ApiService
    }
    class ApiService {
        <<Retrofit>>
        +login(LoginRequest)
        +logout(LogoutRequest)
        +getPresence(door)
        +requestAccess(MobileAccessRequest)
        +getAccessStatus(requestId)
    }
    class ApiClient {
        <<object>>
        +normalizeUrl(url) String
        +createRepository(settings) RemoteAccessRepository
    }
    class ServerSettings {
        +address: String
        +change(text) Boolean
        +fromUserInput(text)$ String?
    }
    class DeviceBiometrics {
        +available(context) Boolean
        +linkedIdentifier() String?
        +link(identifier)
        +verifyUser(activity) Boolean
    }
    class BiometricError {
        <<Exception>>
    }

    MainActivity --> AppNavigation
    AppNavigation --> Routes
    AppNavigation --> IdentificationScreen
    AppNavigation --> RequestScreen
    AppNavigation --> ResultScreen
    AppNavigation --> AccessViewModel
    AppNavigation ..> ApiClient : createRepository()
    AppNavigation --> ServerSettings
    ApiClient ..> ServerSettings : reads the address
    IdentificationScreen ..> DeviceBiometrics
    DeviceBiometrics ..> BiometricError : throws
    AccessViewModel *-- AccessUiState
    AccessUiState --> AccessScreen
    AccessViewModel --> AccessRepository
    AccessRepository <|.. RemoteAccessRepository
    RemoteAccessRepository --> ApiService
    ApiClient ..> ApiService : creates
```

`AccessViewModel` only knows the `AccessRepository` interface, so the JUnit tests use a fake repository and the screens never touch the network.

`ServerSettings` keeps the server address typed on the phone (#41): the server's IP depends on the Wi-Fi network, and every request goes to the current address.

## 2. Domain model

```mermaid
classDiagram
    direction LR

    class AccessDoor {
        <<enumeration>>
        EXTERIOR
        INTERIOR
        +apiCode: String
        +fromCode(code)$ AccessDoor?
    }
    class IdentifiedUser {
        <<data>>
        +identifier: String
    }
    class MobileSession {
        <<data>>
        +token: String
        +user: IdentifiedUser?
    }
    class PresenceState {
        <<sealed>>
        +door: AccessDoor
        +allowsAccessRequest() Boolean
    }
    class Active["PresenceState.Active"]
    class Inactive["PresenceState.Inactive"]
    class Unknown["PresenceState.Unknown"] {
        +reason: String
    }
    class AccessRequest {
        <<data>>
        +id: UUID
        +door: AccessDoor
        +status: RequestStatus
        +result: AccessResult?
        +isFinished() Boolean
    }
    class RequestStatus {
        <<enumeration>>
        PENDING
        COMPLETED
    }
    class AccessResult {
        <<enumeration>>
        DOOR_OPENED
        NO_PERMISSION
        NOT_RECOGNIZED
        SYSTEM_ERROR
        INTERLOCK_BLOCKED
        ALARM_ACTIVE
        NO_PRESENCE
        OPENING_FAILED
        +apiCode: String
        +isPhysicalResult: Boolean
        +fromCode(code)$ AccessResult?
    }
    class OperationResult~T~ {
        <<sealed>>
    }
    class Success~T~ {
        +data: T
    }
    class InvalidSession {
        +message: String
    }
    class ControlledRejection {
        +httpCode: Int
        +message: String
    }
    class RateLimited {
        +retryAfterSeconds: Long
    }
    class TechnicalFailure {
        +message: String
        +retryable: Boolean
    }
    class UiText {
        <<sealed>>
        +resolve(context) String
    }
    class Resource["UiText.Resource"] {
        +resId: Int
    }
    class Plain["UiText.Plain"] {
        +text: String
    }

    MobileSession o-- IdentifiedUser
    PresenceState <|-- Active
    PresenceState <|-- Inactive
    PresenceState <|-- Unknown
    PresenceState --> AccessDoor
    AccessRequest --> AccessDoor
    AccessRequest --> RequestStatus
    AccessRequest --> AccessResult
    OperationResult <|-- Success
    OperationResult <|-- InvalidSession
    OperationResult <|-- ControlledRejection
    OperationResult <|-- RateLimited
    OperationResult <|-- TechnicalFailure
    UiText <|.. Resource
    UiText <|.. Plain
```

`AccessResult` keeps the server's decisions (`NO_PERMISSION`, `NOT_RECOGNIZED`, `SYSTEM_ERROR`) apart from what the door node reports (`DOOR_OPENED`, `INTERLOCK_BLOCKED`, `ALARM_ACTIVE`, `NO_PRESENCE`, `OPENING_FAILED`). The server's `authorized` is not final: the request stays `PENDING` until the node reports.

## 3. Data sent to Team 3's server

```mermaid
classDiagram
    direction LR

    class ApiService {
        <<Retrofit>>
    }
    class LoginRequest {
        +identifier: String
    }
    class LoginResponse {
        +sessionToken: String?
    }
    class LogoutRequest {
        +sessionToken: String
    }
    class PresenceResponse {
        +door: String?
        +present: Boolean
    }
    class MobileAccessRequest {
        +sessionToken: String
        +door: String
        +requestId: String
    }
    class MobileAccessResponse {
        +requestId: String?
        +door: String?
        +result: String?
    }

    ApiService ..> LoginRequest
    ApiService ..> LoginResponse
    ApiService ..> LogoutRequest
    ApiService ..> PresenceResponse
    ApiService ..> MobileAccessRequest
    ApiService ..> MobileAccessResponse
```
