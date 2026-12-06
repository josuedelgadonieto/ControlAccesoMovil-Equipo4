# Team 4 — Mobile Application & UML Modeling (`ControlAccesoMovil-Equipo4`)

Subsystem owned by **Triad Team 4 (Mobile application and UML modeling)** for the Final Integrator Project of the Networked Access Control System with two doors (**Exterior Door** and **Interior Door** in an airlock setup).

> **Recovery of prior work (`C1`):** This repository **does not rebuild the application from scratch**. It directly recovers the native Android mobile app (**Kotlin + Jetpack Compose + Retrofit + OkHttp + BiometricPrompt**), mobile wireframes (`wireframe/app/`), and design documentation (`docs/android_class_design.md`, `docs/mobile_api_contract.md`, and `docs/mobile_security.md`) originally created in [`Gowrgie/ControlAccesoLocal`](https://github.com/Gowrgie/ControlAccesoLocal) by `@Gowrgie`, `@diegoArmandoR-m`, and `@Sergio-Becerril`, adapting them to the two-door airlock architecture under a strict **Object-Oriented Programming (OOP)** structure. Full commit-level provenance is recorded in [`docs/recovery_traceability.md`](./docs/recovery_traceability.md).

---

## 📋 Official Evaluation Rubric — Team 4 (Final Project Guide)

### Triad Checklist (9 criteria × 5 points = 45 points)

| ID | Official Criterion | Points | Current status on `main` / Linked Issues |
| :---: | :--- | :---: | :--- |
| **C1** | Previously developed mobile application recovered and adapted | **5** | ✅ Baseline `app_movil/` and `wireframe/app/` recovered; provenance in [`docs/recovery_traceability.md`](./docs/recovery_traceability.md) (PR #12); physical APK validation pending in `#9` |
| **C2** | User can identify themselves and submit an access request from the app | **5** | 🔄 `AccessViewModel` + `AccessDoor` (`EXTERIOR` / `INTERIOR`) in `main` (`#1`, `#20`); Compose screens & `strings.xml` wiring pending in `#4` and `#21` |
| **C3** | Access request is enabled according to system PIR presence detection | **5** | 🔄 `AccessViewModel` PIR polling and `RemoteAccessRepository.getPresence()` in `main` (`#1`, `#8`); UI binding pending in `#4` |
| **C4** | Application communicates properly with the system and receives grant or denial | **5** | 🔄 `RemoteAccessRepository` and `NetworkTopology` (`CentralServer` / `NodePerDoor`) merged (`#8`); Team 3/2 API agreement & TLS cert in `#2`; end-to-end demo without `mock_server/` in `#9` |
| **C5** | Application displays results and error conditions properly and returns to idle state | **5** | 🔄 `AccessResult` (including physical node outcomes `INTERLOCK_BLOCKED`, `NO_PRESENCE`, `OPENING_FAILED`), JUnit suite (`#5`), and idle reset logic in `main`; UI binding pending in `#4` |
| **C6** | Implementation maintains an object-oriented organization | **5** | ✅ Pure `domain/` OOP layer (`#7`), `AccessViewModel` (`#1`), `RemoteAccessRepository` & `NetworkTopology` (`#8`), and English naming refactor (`#19`, `#20`) merged |
| **C7** | UML Use Case diagram matches the final application | **5** | 🔄 PlantUML base (`uml/01_casos_de_uso.puml`) in `main` (PR #14); English translation in `#22` and final Enterprise Architect Package `04` sync in `#3` |
| **C8** | UML Class diagram matches the actually implemented classes | **5** | 🔄 PlantUML base (`uml/02_diagrama_clases.puml`) updated for `#8`; post-`#20` English translation in `#22` and final 1:1 EA Package `04` sync in `#3` |
| **C9** | UML Sequence and Activity diagrams of a full access operation | **5** | 🔄 Sequence & activity PlantUML (`uml/03_diagrama_secuencia.puml`, `uml/04_diagrama_actividad.puml`) merged with physical node outcomes (PR #16, PR #29); English translation in `#22` and EA Package `04` sync in `#3` |
| | **Total Triad Team 4 Checklist** | **45** | *(+ 15% General Integration + 20% Unified 8-page report + 20% Presentation & oral defense)* |

---

## 🏛️ Architecture Principles (Project Rules)

1. **No permission logic or embedded simulations inside the mobile app:** The app never decides permissions, never lets users select their own role, and never embeds user catalogs, demo credentials, `127.0.0.1` fallbacks, or simulation modes. User roles and per-door permissions are always resolved by the central server / database.
2. **External, temporary mock server only:** [`mock_server/`](./mock_server/README.md) lives strictly outside `app_movil/` to test two-door flows and physical interlock scenarios independently while Teams 1, 2, and 3 finish integration. It is removed before final integration (`#9`).
3. **Agreed network contract:** Starts from [`docs/mobile_api_contract.md`](./docs/mobile_api_contract.md) (`POST /sessions`, `DELETE /sessions`, `POST /sessions/biometric/challenge`, `POST /sessions/biometric`, `GET /presence`, `POST /access-requests`, `GET /access-requests/{request_id}`). The two-door integration proposal aligning with Team 3's BPMN flow (`app -> central server -> door node`) is tracked in [`docs/integration_proposal.md`](./docs/integration_proposal.md).

---

## 📂 Repository Structure

```text
ControlAccesoMovil-Equipo4/
├── app_movil/                              # Native Android app (Kotlin + Jetpack Compose + Gradle)
│   ├── app/src/main/java/com/controlacceso/appmovil/
│   │   ├── domain/                         # Pure POO models & AccessRepository contract (#7, #20)
│   │   ├── data/                           # Retrofit ApiService, NetworkTopology, RemoteAccessRepository (#8, #20)
│   │   ├── ui/                             # AccessViewModel & Jetpack Compose screens (#1, #4, #20)
│   │   └── navigation/                     # AppNavigation & Routes
│   └── app/src/test/...                    # JUnit unit tests (domain, ViewModel, RemoteAccessRepository)
├── wireframe/
│   └── app/                                # Original mobile wireframes (01, 02, 03)
├── docs/                                   # Architecture, traceability, contracts, and glossary
│   ├── android_class_design.md             # Recovered OOP design from ControlAccesoLocal
│   ├── mobile_api_contract.md              # Original Raspberry Pi OpenAPI HTTPS contract
│   ├── mobile_security.md                  # TLS, Bearer sessions, and Android Keystore biometrics spec
│   ├── integration_proposal.md             # Two-door integration proposal with Teams 1, 2, and 3 (#2)
│   ├── recovery_traceability.md            # C1 commit provenance and author attribution
│   ├── glossary.md                         # ES -> EN naming glossary for Epic #25 (#19)
│   ├── uml_classes.md                      # Prior class UML baseline
│   ├── uml_sequence_app.md                 # Prior sequence UML baseline
│   └── uml_use_cases.md                    # Prior use case UML baseline
├── uml/                                    # PlantUML sources & guide for EA Package 04 (#3, #6, #22)
│   ├── README.md                           # UML guide (C7, C8, C9)
│   ├── 01_casos_de_uso.puml                # Two-door use case diagram (C7)
│   ├── 02_diagrama_clases.puml             # 1:1 class diagram (C8)
│   ├── 03_diagrama_secuencia.puml          # Sequence diagram with physical outcomes (C9)
│   └── 04_diagrama_actividad.puml          # Activity diagram with physical outcomes (C9)
├── mock_server/                            # Temporary external Python mock server (removed in #9)
├── diagramas/
│   └── android_proposed_class_diagram.md   # Reference target OOP diagram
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

### Configurable Network Hosts (no hardcoded `127.0.0.1`)
`app_movil/app/build.gradle.kts` exposes Gradle properties to switch between **Central Server** (`central`, default) and **Node Per Door** (`nodes`):
- `-PAPI_MODE=central` with `-PAPI_URL_CENTRAL=https://<server-host>:8443/` *(default `https://raspberrypi.local:8000/`)*
- `-PAPI_MODE=nodes` with `-PAPI_URL_EXTERIOR=...` and `-PAPI_URL_INTERIOR=...` *(defaults `https://nodo-exterior.local:8000/` and `https://nodo-interior.local:8000/`)*

---

## 👥 Authors & Team

* **Triad Team 4:**
  * **Josue Delgado Nieto** (`@josuedelgadonieto`)
  * **Luis** (`@OMagkral-Luis`)
  * **Arantza** (`@ArantzaJQ`)
* **Original recovered baseline authors (`Gowrgie/ControlAccesoLocal`):** `@Gowrgie`, `@diegoArmandoR-m`, and `@Sergio-Becerril`.
