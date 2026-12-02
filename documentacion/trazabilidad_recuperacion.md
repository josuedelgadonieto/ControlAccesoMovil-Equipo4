# Trazabilidad de Recuperación del Proyecto Previo (`C1`)

Este documento respalda formalmente el criterio **C1 (*"Se recuperó y adaptó la aplicación móvil desarrollada previamente"*)** citando la procedencia exacta, hashes y enlaces de los commits recuperados desde el repositorio previo del curso [`Gowrgie/ControlAccesoLocal`](https://github.com/Gowrgie/ControlAccesoLocal).

---


> **Crédito explícito de autoría:** El código base recuperado en `app_movil/` y su documentación inicial son autoría de `@Gowrgie`, `@diegoArmandoR-m` y `@Sergio-Becerril` en `Gowrgie/ControlAccesoLocal`. La contribución de la Triada Equipo 4 (`@josuedelgadonieto`, `@OMagkral-Luis` y `@ArantzaJQ`) es la adaptación a dos puertas (Puerta Exterior e Interior), la refactorización a arquitectura POO (`domain/`, `data/`, `viewmodel/`, `ui/`), las pruebas unitarias JUnit y el modelado UML final en Enterprise Architect.

## 1. Procedencia de la Base Recuperada

* **Repositorio origen:** [`https://github.com/Gowrgie/ControlAccesoLocal`](https://github.com/Gowrgie/ControlAccesoLocal) (rama `main`, estado del 18 de noviembre de 2026).
* **Commit de importación en este repositorio:** [`1bf1d52`](https://github.com/josuedelgadonieto/ControlAccesoMovil-Equipo4/commit/1bf1d52) (`chore(c1): recuperar app_movil Android nativa y wireframes desde Gowrgie/ControlAccesoLocal`).
* **Elementos recuperados íntegros como línea base:**
  * `app_movil/` — Aplicación Android nativa en Kotlin + Jetpack Compose + Retrofit + OkHttp + BiometricPrompt (`com.controlacceso.appmovil`).
  * `wireframe/app/` — Los 3 wireframes móviles oficiales (`01_identification_screens.png`, `02_PIR-enabled_request_screens.png`, `03_result_screens.png`).
  * `documentacion/android_class_design.md`, `documentacion/mobile_api_contract.md`, `documentacion/mobile_security.md`, `documentacion/uml_classes.md`, `documentacion/uml_sequence_app.md`, `documentacion/uml_use_cases.md` y `diagramas/android_proposed_class_diagram.md`.

---

## 2. Historial de Commits Originales Recuperados (`Gowrgie/ControlAccesoLocal`)

Dado que `app_movil/` se incorporó en un commit de importación limpia sin reescribir el historial de `main`, a continuación se preservan los **17 commits originales** de los autores del desarrollo previo con sus enlaces directos a GitHub:

| Fecha | Commit | Autor | Descripción original | Rutas impactadas |
| :---: | :---: | :--- | :--- | :--- |
| 2026-11-16 | [`370a2ee`](https://github.com/Gowrgie/ControlAccesoLocal/commit/370a2ee1c24e0d19ee9e06ae332639db0a41877c) | `@diegoArmandoR-m` | feat: connect mobile access flow to Raspberry Pi (LAC-102) | `app_movil` |
| 2026-11-16 | [`8642597`](https://github.com/Gowrgie/ControlAccesoLocal/commit/864259766858671c06eb9a6f25853b5e8de55042) | `@Gowrgie` | LAC-102: feat: add HTTP client | `app_movil` |
| 2026-11-16 | [`5490065`](https://github.com/Gowrgie/ControlAccesoLocal/commit/5490065d7ad0af29b0399753ca66347b0745de27) | `@diegoArmandoR-m` | feat: add Raspberry Pi mobile HTTPS service (LAC-99) | `documentacion/mobile_api_contract.md` |
| 2026-11-16 | [`398c30a`](https://github.com/Gowrgie/ControlAccesoLocal/commit/398c30a2e3d1831a6d99960c46a5a3d800c00322) | `@Gowrgie` | LAC-96: docs: address PR review feedback | `documentacion/mobile_api_contract.md` |
| 2026-11-16 | [`6ff4760`](https://github.com/Gowrgie/ControlAccesoLocal/commit/6ff4760d28eafd9ff060d699cfe70190b6519e3a) | `@Gowrgie` | LAC-96: docs: define the mobile API contract and state machine | `documentacion/mobile_api_contract.md` |
| 2026-11-17 | [`21a9603`](https://github.com/Gowrgie/ControlAccesoLocal/commit/21a9603f564a010c2fe608ced307642211951f3e) | `@diegoArmandoR-m` | Merge remote-tracking branch 'origin/main' into LAC-87-inform-the-user-when-the-operation-cannot-be-completed | `app_movil` |
| 2026-11-17 | [`9c32ac7`](https://github.com/Gowrgie/ControlAccesoLocal/commit/9c32ac7f30c0a3d23fc44e97ec6849e1e75a2966) | `@diegoArmandoR-m` | fix: preserve status lookup after polling failure (LAC-87) | `app_movil` |
| 2026-11-17 | [`3c5d074`](https://github.com/Gowrgie/ControlAccesoLocal/commit/3c5d07472ef9cc3de283f0fd4640b4544e3eac7e) | `@Gowrgie` | LAC-87: feat: distinguish system failures from denied access | `app_movil` |
| 2026-11-17 | [`7ae9208`](https://github.com/Gowrgie/ControlAccesoLocal/commit/7ae9208c2a17f141ab954b62e017da2ee88482a5) | `@Gowrgie` | LAC-86: feat: return to standby automatically after a result | `app_movil` |
| 2026-11-17 | [`381967f`](https://github.com/Gowrgie/ControlAccesoLocal/commit/381967f80c2489c9438f9796ff58d643c8fb442d) | `@Sergio-Becerril` | docs: added app's screens wireframes | `wireframe/app` |
| 2026-11-17 | [`3030c36`](https://github.com/Gowrgie/ControlAccesoLocal/commit/3030c364cea146316f354a694175d2dbede64e69) | `@diegoArmandoR-m` | docs: add Android class design and proposed UML diagram | `documentacion/android_class_design.md` |
| 2026-11-18 | [`0cf8f7e`](https://github.com/Gowrgie/ControlAccesoLocal/commit/0cf8f7e690642fba41f28f400ee687132359c084) | `@diegoArmandoR-m` | fix: remove hardcoded Raspberry Pi IP and use local hostname (LAC-123) | `app_movil` |
| 2026-11-18 | [`5bab2df`](https://github.com/Gowrgie/ControlAccesoLocal/commit/5bab2dfcd5cc14c19d8208187f5a79753af2747a) | `@diegoArmandoR-m` | fix: request local network permission on Android 17 (LAC-123) | `app_movil` |
| 2026-11-18 | [`8fdd392`](https://github.com/Gowrgie/ControlAccesoLocal/commit/8fdd3928fffdbc2054d352d05518c9a3dbf7d15d) | `@diegoArmandoR-m` | feat: use Android biometrics for mobile sign-in (LAC-123) | `app_movil`, `documentacion/android_class_design.md`, `documentacion/mobile_api_contract.md` |
| 2026-11-18 | [`a4705c5`](https://github.com/Gowrgie/ControlAccesoLocal/commit/a4705c5d6596e12bcef6599f030a5e276d9e5f2a) | `@diegoArmandoR-m` | feat: add mobile facial sign-in (LAC-123) | `app_movil`, `documentacion/mobile_api_contract.md` |
| 2026-11-18 | [`178c6e8`](https://github.com/Gowrgie/ControlAccesoLocal/commit/178c6e8098b9db6afc279495f2ce9d33f0cbc31a) | `@diegoArmandoR-m` | feat: add front camera capture preview (LAC-123) | `app_movil` |
| 2026-11-18 | [`592716e`](https://github.com/Gowrgie/ControlAccesoLocal/commit/592716ef6dd4f4b4b3e4270fc544b171aefbffd6) | `@Gowrgie` | docs: document 429 and 503 handling for mobile sign-in | `documentacion/android_class_design.md` |

---

## 3. Referencia Histórica del Prototipo Inicial (`v0-app-flet`)

Antes de sincronizar los commits del 15 al 18 de noviembre de `Gowrgie/ControlAccesoLocal`, existió un primer prototipo en Python/Flet que fue descartado al verificar la existencia de `app_movil/` nativa en Kotlin y para respetar estrictamente **C1**. Dicho punto histórico se conserva etiquetado de solo referencia en el tag:

* **Tag:** [`v0-app-flet`](https://github.com/josuedelgadonieto/ControlAccesoMovil-Equipo4/releases/tag/v0-app-flet) → commit [`0b4aadb`](https://github.com/josuedelgadonieto/ControlAccesoMovil-Equipo4/commit/0b4aadb).

---

## 4. Reglas de Gobierno de Rama (`main` protegida)

A partir del estado actual, la rama `main` cuenta con **Branch Protection** activa (incluyendo administradores):
* Todo cambio futuro debe ingresar mediante **Pull Request** desde una rama dedicada.
* Se exige al menos **1 aprobación de revisión** de otro integrante de la triada (`@josuedelgadonieto`, `@OMagkral-Luis`, `@ArantzaJQ`).
* Se exige que el check de CI **`Pruebas JUnit y Compilación Gradle APK`** termine en verde antes de hacer merge.
