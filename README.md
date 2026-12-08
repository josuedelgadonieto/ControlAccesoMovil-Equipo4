# Team 4 — Mobile Application & UML Modeling (`ControlAccesoMovil-Equipo4`)

Subsystem owned by **Triad Team 4 (Mobile application and UML modeling)** for the Final Integrator Project of the Networked Access Control System with two doors (**Exterior Door** and **Interior Door** in an airlock setup).

> **Recovery of prior work (`C1`):** This repository **does not rebuild the application from scratch**. It directly recovers the native Android mobile app (**Kotlin + Jetpack Compose + Retrofit + OkHttp + BiometricPrompt**), mobile wireframes (`wireframe/app/`), and design documentation (`docs/android_class_design.md`, `docs/mobile_api_contract.md`, and `docs/mobile_security.md`) originally created in [`Gowrgie/ControlAccesoLocal`](https://github.com/Gowrgie/ControlAccesoLocal) by `@Gowrgie`, `@diegoArmandoR-m`, and `@Sergio-Becerril`, adapting them to the two-door airlock architecture under a strict **Object-Oriented Programming (OOP)** structure. Full commit-level provenance is recorded in [`docs/recovery_traceability.md`](./docs/recovery_traceability.md).

---

## 📋 Official Evaluation Rubric — Team 4 (Final Project Guide)

### Triad Checklist (9 criteria × 5 points = 45 points)

| ID | Official Criterion | Points | Current status on `main` / Linked Issues |
| :---: | :--- | :---: | :--- |
| **C1** | Previously developed mobile application recovered and adapted | **5** | ✅ Baseline `app_movil/` and `wireframe/app/` recovered; provenance in [`docs/recovery_traceability.md`](./docs/recovery_traceability.md) (PR #12); physical APK validation pending in `#9` |
| **C2** | User can identify themselves and submit an access request from the app | **5** | 🔄 `AccessViewModel` + `AccessDoor` (`#1`, `#20`), Compose screens wired to the ViewModel (`#4`), `strings.xml` (`#21`); log in with the identifier after a fingerprint check, as Team 3 expects (`#39`); end-to-end demo in `#9` |
| **C3** | Access request is enabled according to system PIR presence detection | **5** | 🔄 PIR polling of `GET /presence?door=EXTERIOR\|INTERIOR` on Team 3's server (`#1`, `#8`, `#39`), bound to `RequestScreen` (`#4`); end-to-end demo in `#9` |
| **C4** | Application communicates properly with the system and receives grant or denial | **5** | 🔄 `RemoteAccessRepository` speaks Team 3's API (`/auth/login`, `/presence`, `/access/mobile`, `GET /access/mobile/{requestId}`, `/auth/logout`) (`#39`); mock follows the same API (`#40`); lab CA `lab_ca.pem` & in-app server IP in `#51`; end-to-end demo without `mock_server/` pending in `#9` / `#55` |
| **C5** | Application displays results and error conditions properly and returns to idle state | **5** | 🔄 `AccessResult` with server decisions and physical node outcomes (`DOOR_OPENED`, `INTERLOCK_BLOCKED`, `ALARM_ACTIVE`, `NO_PRESENCE`, `OPENING_FAILED`); `authorized` waits for the node, 30 s timeout with "check status" (`#39`, `#46`); JUnit suite (`#5`) and idle reset bound to `ResultScreen` (`#4`); final demo check in `#9` |
| **C6** | Implementation maintains an object-oriented organization | **5** | ✅ Pure `domain/` OOP layer (`#7`), `AccessViewModel` (`#1`), `RemoteAccessRepository` (`#8`, `#39`), `ServerSettings` (`#51`), and English naming refactor (`#19`, `#20`) merged |
| **C7** | UML Use Case diagram matches the final application | **5** | ✅ [`uml/01_use_cases.md`](./uml/01_use_cases.md) (`#22`, `#39`, `#48`) and Enterprise Architect package `04` (`uml/ea/`, `#3`) merged into the shared Enterprise Architect project |
| **C8** | UML Class diagram matches the actually implemented classes | **5** | ✅ [`uml/02_class_diagram.md`](./uml/02_class_diagram.md) and EA package `04` match the Kotlin classes 1:1 (`#22`, `#39`, `#3`, `#54`) merged into the shared Enterprise Architect project |
| **C9** | UML Sequence and Activity diagrams of a full access operation | **5** | ✅ [Sequence](./uml/03_sequence_diagram.md) and [activity](./uml/04_activity_diagram.md) diagrams and EA package `04` follow Team 3's routes and the node's physical outcomes (`#16`, `#29`, `#39`, `#3`, `#48`) merged into the shared Enterprise Architect project |
| | **Total Triad Team 4 Checklist** | **45** | *(+ 15% General Integration + 20% Unified 8-page report + 20% Presentation & oral defense)* |

---

## ✅ Requirements

### Functional requirements

| ID | Requirement | Where |
| :---: | :--- | :--- |
| **FR1** | The user identifies with an identifier, confirmed by the phone's biometrics (fingerprint, face or screen lock). | `IdentificationScreen`, `DeviceBiometrics` |
| **FR2** | The user chooses the door: exterior or interior. | `RequestScreen`, `AccessDoor` |
| **FR3** | The access request is enabled only while the PIR sensor of that door detects presence. | `AccessViewModel` (presence every 1 s) |
| **FR4** | The app sends the access request to Team 3's central server. | `RemoteAccessRepository` |
| **FR5** | The app waits for the result and shows it: door opened, no permission, not recognized, interlock blocked, alarm active, no presence, opening failed or system error. | `ResultScreen`, `AccessResult` |
| **FR6** | The app shows communication errors in a controlled way and lets the user check the status of the same request again. | `ResultScreen`, `OperationResult` |
| **FR7** | After each operation the app returns to a stable initial state. | `AccessViewModel.returnToIdle()` |
| **FR8** | The user can change the central server address on the phone without a new APK. | `ServerSettings` |

### Non-functional requirements

| ID | Requirement |
| :---: | :--- |
| **NFR1** | **Security:** HTTPS only (cleartext is blocked); the app trusts only the lab certificate authorities; it stores no users or passwords. |
| **NFR2** | **Single authority:** the app never decides permissions and never controls the door motors; Team 3's server decides and Team 2's node opens the door. |
| **NFR3** | **Response time:** presence is checked every 1 s, each connection times out after 5 s, and the app waits at most 30 s for a result. |
| **NFR4** | **Maintainability:** object-oriented code in three layers (`ui`, `domain`, `data`) with the MVVM pattern. |
| **NFR5** | **Quality:** JUnit tests and a CI pipeline that runs the tests and builds the APK on every pull request. |
| **NFR6** | **Platform:** native Android app written in Kotlin with Jetpack Compose. |
| **NFR7** | **Language:** user interface in English and Spanish. |

---

## 🏛️ Architecture Principles (Project Rules)

1. **No permission logic or embedded simulations inside the mobile app:** The app never decides permissions, never lets users select their own role, and never embeds user catalogs, demo credentials, `127.0.0.1` fallbacks, or simulation modes. User roles and per-door permissions are always resolved by the central server / database.
2. **External, temporary mock server only:** [`mock_server/`](./mock_server/README.md) lives strictly outside `app_movil/` to test two-door flows and physical interlock scenarios independently while Teams 1, 2, and 3 finish integration. It is removed before final integration (`#9`).
3. **Agreed network contract:** The app talks only to Team 3's central server (`app -> central server -> door node`): `POST /auth/login`, `POST /auth/logout`, `GET /presence?door=`, `POST /access/mobile` and `GET /access/mobile/{requestId}`. The agreement with Teams 1, 2 and 3 is in [`docs/integration_proposal.md`](./docs/integration_proposal.md). The original single-Raspberry contract ([`docs/mobile_api_contract.md`](./docs/mobile_api_contract.md)) is kept only as history.

---

## 📂 Repository Structure

```text
ControlAccesoMovil-Equipo4/
├── app_movil/                              # Native Android app (Kotlin + Jetpack Compose + Gradle)
│   ├── app/src/main/java/com/controlacceso/appmovil/
│   │   ├── domain/                         # Pure POO models & AccessRepository contract (#7, #20)
│   │   ├── data/                           # Retrofit ApiService, RemoteAccessRepository, DeviceBiometrics (#8, #20, #39)
│   │   ├── ui/                             # AccessViewModel & Jetpack Compose screens (#1, #4, #20)
│   │   └── navigation/                     # AppNavigation & Routes
│   └── app/src/test/...                    # JUnit unit tests (domain, ViewModel, RemoteAccessRepository)
├── wireframe/
│   └── app/                                # Original mobile wireframes (01, 02, 03)
├── docs/                                   # Architecture, traceability, contracts, and glossary
│   ├── android_class_design.md             # Recovered OOP design from ControlAccesoLocal
│   ├── mobile_api_contract.md              # Historical: original single-Raspberry contract
│   ├── mobile_security.md                  # Historical: original single-Raspberry security spec
│   ├── integration_proposal.md             # Two-door integration proposal with Teams 1, 2, and 3 (#2)
│   ├── recovery_traceability.md            # C1 commit provenance and author attribution
│   ├── glossary.md                         # ES -> EN naming glossary for Epic #25 (#19)
│   ├── uml_classes.md                      # Historical: prior class UML baseline
│   ├── uml_sequence_app.md                 # Historical: prior sequence UML baseline
│   └── uml_use_cases.md                    # Historical: prior use case UML baseline
├── uml/                                    # Current UML diagrams (#6, #22, #48)
│   ├── README.md                           # UML guide (C7, C8, C9)
│   ├── 01_use_cases.md                     # Use case diagram, Mermaid (C7)
│   ├── 02_class_diagram.md                 # Class diagram, Mermaid (C8)
│   ├── 03_sequence_diagram.md              # Sequence diagram, Mermaid (C9)
│   ├── 04_activity_diagram.md              # Activity diagram, Mermaid (C9)
│   └── ea/                                 # Enterprise Architect project, package 04 export (XMI), PNG images and build scripts (#3)
├── mock_server/                            # Temporary external Python mock server (removed in #9)
├── diagramas/
│   └── android_proposed_class_diagram.md   # Historical: proposed OOP diagram of the original app
└── .github/
    ├── workflows/build-apk.yml             # CI workflow: Gradle JUnit tests + APK build
    ├── ISSUE_TEMPLATE/
    └── PULL_REQUEST_TEMPLATE.md
```

---

## 🚀 Build and Test

### Unit tests and local `.apk` build (Android Studio / Gradle)
```bash
cd app_movil
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
The debug installer is generated at `app_movil/app/build/outputs/apk/debug/app-debug.apk` and is built automatically on every Pull Request and push to `main` via **GitHub Actions** (artifact `ControlAccesoMovil-Equipo4-APK`).

### Server address and certificate (#41)
The app only talks to Team 3's central server, over HTTPS. Its IP depends on the Wi-Fi network, so it is set on the phone, without building a new APK:
- On the identification screen, tap **Change** next to *Server* and type the server's IP (for example `192.168.1.50`; the port is `8443` unless another one is typed). The phone keeps it.
- The first value comes from `-PAPI_URL_CENTRAL=https://<server-host>:8443/` *(default `https://servidor-central.local:8443/`)*.
- The app trusts the two lab CAs for any host: `res/raw/lab_ca.pem` (Team 3's certificates) and `res/raw/node_ca.pem` (made by Team 2's `despliegue/generar_certificados.sh`, used by `despliegue/arrancar_todo.sh`). The server's certificate must be signed by one of them and list the server's IP. HTTP without TLS is not allowed.

---

## 👥 Authors & Team

* **Triad Team 4:**
  * **Josue Delgado Nieto** (`@josuedelgadonieto`)
  * **Luis** (`@OMagkral-Luis`)
  * **Arantza** (`@ArantzaJQ`)
* **Original recovered baseline authors (`Gowrgie/ControlAccesoLocal`):** `@Gowrgie`, `@diegoArmandoR-m`, and `@Sergio-Becerril`.
