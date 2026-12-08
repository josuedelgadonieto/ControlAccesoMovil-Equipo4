# Final report - Team 4: Mobile application and UML models

Team 4's section of the shared final report of the four teams (about two pages). Members: `@OMagkral-Luis`, `@josuedelgadonieto` and `@ArantzaJQ`.

## 1. Starting point

We did not build a new app. We recovered the Android app made in the previous integrative project, [`Gowrgie/ControlAccesoLocal`](https://github.com/Gowrgie/ControlAccesoLocal), by `@Gowrgie`, `@diegoArmandoR-m` and `@Sergio-Becerril`. It was written in Kotlin with Jetpack Compose, Retrofit and OkHttp, and its authors had already replaced the camera sign-in with Android biometrics on 18 November (commit `8fdd392`). It talked directly to one Raspberry Pi with one door and one PIR sensor.

The full origin, with the 17 original commits, is in [`docs/recovery_traceability.md`](./recovery_traceability.md).

## 2. How the app changed for the final system

The new architecture has two doors, two Raspberry Pi nodes and a central server. The main changes were:

| Before | Now |
| :--- | :--- |
| The app talked to one Raspberry Pi | The app only talks to Team 3's central server, which sends the order to Team 2's door node |
| One door | Two doors: exterior and interior |
| One PIR sensor | Presence is checked for the selected door, through the server |
| The app received "granted" or "denied" | The app also shows the physical result of the node: door opened, interlock blocked, alarm active, no presence or opening failed |
| Fixed Raspberry Pi address | The server's address is typed on the phone, because it depends on the Wi-Fi network |
| Spanish code and names | All code, diagrams and documents in English |

The app never decides if a user has permission and never controls the motors. It sends the request, waits for the answer and shows it. This follows the project rule that all access methods (buttons, screen, face recognition and app) use the same validation logic, in the central server.

## 3. A complete access operation

1. The user types the identifier and confirms with the phone's fingerprint, face unlock or screen lock.
2. The app logs in to the central server (`POST /auth/login`) and gets a session.
3. The user selects a door. Every second the app asks the server if the PIR sensor of that door detects someone (`GET /presence`).
4. Only when there is presence, the **Request access** button is enabled.
5. The app sends the request (`POST /access/mobile`) with a unique id, so a repeated request is not counted twice.
6. The server checks the user and the door permission. If the user has permission, it sends the order to the door node.
7. The node checks the interlock (the other door must be closed), opens or blocks the door and reports the result.
8. The app asks for the status every second, for up to 30 seconds, and shows the result.
9. After a few seconds the app logs out and returns to the start.

Communication errors are shown in a controlled way: no connection, server not available, too many attempts and expired session. After each operation the app returns to a stable state.

## 4. Main decisions

- **Android biometrics instead of our own face recognition.** Face recognition is already at the door (Team 2). The app is the alternative method, so it does not repeat it. Android's `BiometricPrompt` accepts fingerprint, face unlock or screen lock, depending on the phone. It is safer because the biometric data never leaves the phone and is protected by hardware. A face check made by us with the camera could be fooled with a photo.
- **Secure connection.** The app only uses HTTPS and only trusts the lab's certificate authority, the same one that Team 2's nodes trust. Only the certificate is in the app, never a private key.
- **Object-oriented design (MVVM).** The screens only show the state and call the `AccessViewModel`. The ViewModel only knows the `AccessRepository` interface. `RemoteAccessRepository` is the only class that knows the server's API. This made it possible to test the logic without a network and to change the server API without touching the screens.

## 5. UML models

Team 4 is responsible for the main UML models. All of them describe the app that is really implemented:

- **Use cases (C7):** 13 use cases, including the new ones for two doors, presence, request follow-up and physical results.
- **Classes (C8):** every class of the code, by package (`domain`, `ui`, `data`, `navigation`).
- **Sequence and activity (C9):** one complete access operation, from the identification to the return to the start, including the server and the door node.

The official models are in package `04 - Aplicación móvil y UML` of the shared Enterprise Architect project. The same diagrams are drawn in the repository with Mermaid, so they can be read on GitHub ([`uml/`](../uml/README.md)).

## 6. Tests

- 73 automatic unit tests of the app (domain model, ViewModel, error handling, server answers and server address).
- During development, a mock server with Team 3's API was used to test the app alone. It is removed at the end, as the project requires.
- Final integrated test with Team 3's server and Team 2's node: see issue #9.

## 7. Known limitation

Team 3's server identifies the user only by the identifier, without a password. The app reduces the risk because the phone's owner must confirm with fingerprint, face or screen lock before the identifier is sent. This weakness is documented in Team 2's API contract.
