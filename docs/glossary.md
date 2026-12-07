# Glossary and naming conventions (ES → EN)

Single reference for the English migration (epic #25). Every rename in code (#20), UI strings (#21),
UML (#22), docs (#23) and mock server (#24) must use the names in this file. If a term is missing,
add it here first (small PR), then use it.

## 1. Naming rules

| Rule | Example |
| :--- | :--- |
| Kotlin classes, interfaces, enums: `PascalCase`, noun | `AccessDoor`, `AccessRepository` |
| Functions: `camelCase`, verb first | `requestAccess()`, `selectDoor()` |
| Booleans: `is`/`can`/`has` prefix | `isFinished()`, `canRequestAccess` |
| Enum values: `UPPER_SNAKE_CASE` | `INTERLOCK_BLOCKED` |
| Constants: `UPPER_SNAKE_CASE` | `REQUEST_TIMEOUT_MS` |
| Test names: backtick sentences in English | `` `interlock is shown as physical result, not as missing permission` `` |
| UI text never hard-coded: `strings.xml` (EN default, `values-es/` for Spanish) | see #21 |
| Commit messages and PR titles: English, Conventional Commits | `feat(c5): ...` |
| **Wire codes are not renamed here.** Values sent/received over HTTP are decided by the integration contract with Teams 2 and 3. | `"authorized"`, `"interlock blocked"` |

Use US English (`authorize`, `color`). Keep the domain vocabulary of the project statement:
*airlock* (antecámara), *interlock* (interbloqueo), *node* (nodo), *central server* (servidor central).

## 2. Packages and files

| Current | English |
| :--- | :--- |
| `domain/EstadosAcceso.kt` | `domain/AccessStates.kt` |
| `domain/PuertaAcceso.kt` | `domain/AccessDoor.kt` |
| `domain/RepositorioAcceso.kt` | `domain/AccessRepository.kt` |
| `domain/SesionMovil.kt` | `domain/MobileSession.kt` |
| `domain/SolicitudAcceso.kt` | `domain/AccessRequest.kt` |
| `domain/UsuarioIdentificado.kt` | `domain/IdentifiedUser.kt` |
| `ui/AccesoViewModel.kt` | `ui/AccessViewModel.kt` |
| `uml/01_casos_de_uso.puml` | `uml/01_use_cases.puml` |
| `uml/02_diagrama_clases.puml` | `uml/02_class_diagram.puml` |
| `uml/03_diagrama_secuencia.puml` | `uml/03_sequence_diagram.puml` |
| `uml/04_diagrama_actividad.puml` | `uml/04_activity_diagram.puml` |
| `mock_server/servidor_simulado.py` | `mock_server/mock_server.py` |
| `documentacion/` | `docs/` |
| `documentacion/trazabilidad_recuperacion.md` | `docs/recovery_traceability.md` |
| `documentacion/contrato_integracion_propuesto.md` | `docs/integration_proposal.md` |

Package `com.controlacceso.appmovil` stays (changing the applicationId breaks installs and CI artifacts).

## 3. Domain types

| Current | English | Notes |
| :--- | :--- | :--- |
| `PuertaAcceso` | `AccessDoor` | values `EXTERIOR`, `INTERIOR` unchanged |
| `PuertaAcceso.codigoApi` / `etiqueta` | `apiCode` / `label` | `label` moves to `strings.xml` |
| `EstadoPresencia` | `PresenceState` | |
| `EstadoPresencia.Activa` / `Inactiva` / `Desconocida` | `Active` / `Inactive` / `Unknown` | |
| `permiteSolicitarAcceso()` | `allowsAccessRequest()` | |
| `motivo` | `reason` | |
| `EstadoSolicitud` | `RequestStatus` | |
| `PRESENTE` / `PENDIENTE` / `OCUPADA` / `COMPLETADA` / `EXPIRADA` | `PRESENT` / `PENDING` / `BUSY` / `COMPLETED` / `EXPIRED` | |
| `ResultadoAcceso` | `AccessResult` | |
| `AUTORIZADO` | `AUTHORIZED` | |
| `SIN_PERMISO` | `NO_PERMISSION` | |
| `NO_RECONOCIDO` | `NOT_RECOGNIZED` | |
| `ERROR_SISTEMA` | `SYSTEM_ERROR` | |
| `BLOQUEADO_INTERBLOQUEO` | `INTERLOCK_BLOCKED` | |
| `BLOQUEADO_ALARMA` | `ALARM_ACTIVE` | Wire code `"alarm active"` (#46) |
| `SIN_PRESENCIA` | `NO_PRESENCE` | |
| `FALLA_APERTURA` | `OPENING_FAILED` | |
| `codigosAlternos` | `alternativeCodes` | Spanish codes (`autorizado`, ...) stay as alternatives until #24 |
| `mensaje` (on `AccessResult`) | removed → `@StringRes messageRes` | #21 |
| `esResultadoFisico` | `isPhysicalResult` | |
| `desdeCodigo()` | `fromCode()` | all enums |
| `ResultadoOperacion<T>` | `OperationResult<T>` | |
| `Exito(datos)` | `Success(data)` | |
| `SesionInvalida` | `InvalidSession` | |
| `RechazoControlado(codigoHttp, mensaje)` | `ControlledRejection(httpCode, message)` | |
| `LimiteExcedido(esperarSegundos)` | `RateLimited(retryAfterSeconds)` | |
| `FalloTecnico(mensaje, reintentable)` | `TechnicalFailure(message, retryable)` | |
| `RepositorioAcceso` | `AccessRepository` | |
| `RepositorioAccesoRemoto` (#8) | `RemoteAccessRepository` | |
| `SesionMovil` | `MobileSession` | |
| `expiraIso` / `usuario` / `credencialBiometricaId` | `expiresAtIso` / `user` / `biometricCredentialId` | |
| `encabezadoAutorizacion()` | `authorizationHeader()` | |
| `SolicitudAcceso` | `AccessRequest` | conflicts with nothing in `data/` (that one is `AccessRequestCreate`) |
| `estado` / `resultado` | `status` / `result` | |
| `estaFinalizada()` | `isFinished()` | |
| `conActualizacion(nuevoEstado, nuevoResultado)` | `withUpdate(newStatus, newResult)` | |
| `UsuarioIdentificado(identificador)` | `IdentifiedUser(identifier)` | |

## 4. Repository operations

| Current | English |
| :--- | :--- |
| `iniciarSesion(identificador, clave, clavePublicaBiometrica)` | `logIn(identifier, password, biometricPublicKey)` |
| `solicitarRetoBiometrico(credencialId)` | `requestBiometricChallenge(credentialId)` |
| `iniciarSesionBiometrica(reto, firma)` | `logInBiometrically(challenge, signature)` |
| `cerrarSesion(sesion)` | `logOut(session)` |
| `consultarPresencia(sesion, puerta)` | `getPresence(session, door)` |
| `enviarSolicitud(sesion, solicitudId, puerta)` | `sendRequest(session, requestId, door)` |
| `consultarSolicitud(sesion, solicitudId, puerta)` | `getRequestStatus(session, requestId, door)` |

## 5. ViewModel and UI state

| Current | English |
| :--- | :--- |
| `AccesoViewModel` | `AccessViewModel` |
| `EstadoUiAcceso` | `AccessUiState` |
| `PantallaAcceso` (`IDENTIFICACION`, `SOLICITUD`, `RESULTADO`) | `AccessScreen` (`IDENTIFICATION`, `REQUEST`, `RESULT`) |
| `estado` (StateFlow) | `uiState` |
| `pantalla` / `sesion` / `puertaSeleccionada` / `presencia` | `screen` / `session` / `selectedDoor` / `presence` |
| `procesando` / `solicitud` / `resultadoFinal` / `mensaje` | `isProcessing` / `request` / `finalResult` / `message` |
| `puedeReconsultar` / `puedeSolicitarAcceso` / `solicitudExpirada` | `canRetryStatus` / `canRequestAccess` / `isRequestExpired` |
| `iniciarSesion` / `iniciarSesionBiometrica` | `logIn` / `logInBiometrically` |
| `seleccionarPuerta` / `solicitarAcceso` | `selectDoor` / `requestAccess` |
| `reconsultarSolicitud` / `volverAEspera` | `retryRequestStatus` / `returnToIdle` |
| `fabrica(repositorio)` | `factory(repository)` |
| `iniciarSondeoPresencia` / `procesarInicioSesion` | `startPresencePolling` / `handleLogInResult` |
| `finalizar` / `fallaTecnica` / `sesionVencida` / `detenerTrabajos` | `finish` / `technicalFailure` / `sessionExpired` / `stopJobs` |
| `intervaloPresenciaMs` / `intervaloConsultaMs` / `tiempoMaximoSolicitudMs` | `presencePollIntervalMs` / `statusPollIntervalMs` / `requestTimeoutMs` |
| `generarIdSolicitud` / `esperaMs` / `terminado` | `generateRequestId` / `waitMs` / `done` |
| `TIMEOUT_SOLICITUD_MS` | `REQUEST_TIMEOUT_MS` |
| `PERMISO_RED_LOCAL` / `AccesoARedLocal` | `LOCAL_NETWORK_PERMISSION` / `LocalNetworkAccess` |
| `ErrorBiometrico` | `BiometricError` |
| `trabajoPresencia` / `trabajoSolicitud` | `presenceJob` / `requestJob` |

Files in `data/`, `navigation/` and the Compose screens are already in English; only their Spanish
locals/comments change.

## 6. Use cases (C7) and diagram terms

| Current | English |
| :--- | :--- |
| Usuario | User |
| Servidor central | Central server |
| Nodo de puerta | Door node |
| Sensor de presencia (PIR) | Presence sensor (PIR) |
| Iniciar sesión | Log in |
| Iniciar sesión con biometría | Log in with biometrics |
| Seleccionar puerta | Select door |
| Ver presencia | View presence |
| Solicitar acceso | Request access |
| Ver resultado | View result |
| Ver puerta bloqueada (interbloqueo / sin presencia) | View blocked door (interlock / no presence) |
| Volver a estado estable / espera | Return to idle state |
| Cerrar sesión | Log out |
| Antecámara | Airlock |
| Interbloqueo | Interlock |
| Simulación / servidor simulado | Simulation / mock server |

## 7. Rubric criteria labels

Keep the `C1`–`C9` codes as-is in issues, commits and diagrams; they are the professor's labels.

## 8. Added during the code rename (#20)

Types added by #28 after this glossary was written, and a few names adjusted while renaming.

| Current | English | Notes |
| :--- | :--- | :--- |
| `data/ConfiguracionRed.kt` | `data/NetworkTopology.kt` | |
| `TopologiaRed` | `NetworkTopology` | |
| `TopologiaRed.ServidorCentral` / `NodosPorPuerta` | `CentralServer` / `NodePerDoor` | |
| `normalizarUrl` / `desdeConfiguracion` / `urlPara` | `normalizeUrl` / `fromConfig` / `urlFor` | |
| `RepositorioAccesoRemoto.desdeTopologia` | `RemoteAccessRepository.fromTopology` | |
| `ApiClient.crearServicio` / `crearRepositorio` / `topologiaPorDefecto` | `createService` / `createRepository` / `defaultTopology` | |
| Build property `API_MODO` | `API_MODE` | value `nodes` (old `nodos` still accepted) or `central` |
| `DeviceBiometrics.disponible` / `vinculada` / `crearClave` / `guardar` / `descartar` / `firmar` | `available` / `linkedCredential` / `createKey` / `save` / `discard` / `signWithBiometrics` | `firmar` is not `sign` to avoid confusion with `Signature.sign()` |
| `ClaveBiometricaNueva` / `CredencialBiometrica` / `ErrorBiometrico` | `NewBiometricKey` / `BiometricCredential` / `BiometricError` | |
| `firmarReto` (ViewModel parameter) | `signChallenge` | |
| `estado` (fields and locals other than the ViewModel flow) | `status` | the ViewModel flow is `uiState` |
| `LoginRequest.identificador` / `clave`, `SessionResponse.expira` | `identifier` / `password`, `expiresAt` | JSON names kept with `@SerializedName` until #8 adopts Team 3's API |

## 9. Changed by Team 3's API (#39)

The app now follows Team 3's mobile routes (CSIM-19). These names were removed or replaced; sections 3–8 keep the history of the rename.

| Before | Now | Notes |
| :--- | :--- | :--- |
| `AccessResult.AUTHORIZED` | `AccessResult.DOOR_OPENED` | Team 3's `authorized` is not final; the node reports `door opened` |
| `RequestStatus` `PRESENT` / `BUSY` / `EXPIRED`, `apiCode`, `fromCode` | only `PENDING` / `COMPLETED` | Team 3 returns only `result` |
| `AccessResult.alternativeCodes` | removed | only the contract vocabulary |
| `MobileSession.expiresAtIso` / `biometricCredentialId` / `authorizationHeader()` | removed | the token travels in the body, not in a Bearer header |
| `AccessUiState.isRequestExpired` | removed | a node that never reports ends in "not confirmed" with retry |
| `logIn(identifier, password, biometricPublicKey)` / `requestBiometricChallenge` / `logInBiometrically` | `logIn(identifier)`; in the ViewModel `logIn(identifier, verifyUser)` | identity checked on the phone first |
| `getPresence(session, door)` / `getRequestStatus(session, requestId, door)` | `getPresence(door)` / `getRequestStatus(requestId, door)` | Team 3's routes take no session |
| `NetworkTopology` (`CentralServer` / `NodePerDoor`), `API_MODE`, `API_URL_EXTERIOR` / `INTERIOR` | removed; `ApiClient.normalizeUrl`, `API_URL_CENTRAL` | the app only talks to the central server |
| `DeviceBiometrics.linkedCredential` / `createKey` / `save` / `discard` / `signWithBiometrics`, `NewBiometricKey`, `BiometricCredential` | `linkedIdentifier` / `link` / `verifyUser` | no Keystore key |
| `SessionResponse`, `AccessRequestCreate`, `AccessRequestStatus`, biometric DTOs | `LoginResponse`, `LogoutRequest`, `MobileAccessRequest`, `MobileAccessResponse` | |
| `AccessDoor.apiCode` `exterior` / `interior` | `EXTERIOR` / `INTERIOR` | Team 3's door codes |
