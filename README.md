# Equipo 4 — Aplicación Móvil y Modelado UML (`ControlAccesoMovil-Equipo4`)

Subsistema correspondiente a la **Triada 4 (Aplicación móvil y modelado UML)** del Proyecto Final Integrador de Control de Acceso en Red con dos puertas (**Puerta Exterior** y **Puerta Interior**).

> **Recuperación del trabajo previo (`C1`):** Este repositorio **no reconstruye la aplicación desde cero**. Recupera directamente la aplicación móvil nativa en **Android (Kotlin + Jetpack Compose + Retrofit + OkHttp + BiometricPrompt)**, los wireframes móviles (`wireframe/app/`) y la documentación de diseño (`documentacion/android_class_design.md` y `documentacion/mobile_api_contract.md`) desarrollados previamente en [`Gowrgie/ControlAccesoLocal`](https://github.com/Gowrgie/ControlAccesoLocal), para adaptarlos a la arquitectura final de dos puertas bajo una organización estrictamente **Orientada a Objetos (POO)**.

---

## 📋 Rúbrica Oficial de Evaluación — Equipo 4 (PDF del Proyecto Final)

### Checklist de la Triada (9 criterios × 5 puntos = 45 puntos)

| ID | Criterio Oficial | Valor | Estado real en `main` / Issues asociados |
| :---: | :--- | :---: | :--- |
| **C1** | Se recuperó y adaptó la aplicación móvil desarrollada previamente | **5** | ✅ Base `app_movil/` y `wireframe/app/` recuperada en `main`; trazabilidad en PR #12 |
| **C2** | El usuario puede identificarse y realizar una solicitud de acceso desde la aplicación | **5** | 🔄 Identificación base en `main` (1 puerta); adaptación a 2 puertas pendiente en `#1` y `#4` |
| **C3** | La solicitud puede habilitarse de acuerdo con la detección de presencia realizada por el sistema | **5** | 🔄 `GET /presence` base en `main`; consulta PIR por puerta pendiente en `#1` y `#8` |
| **C4** | La aplicación se comunica correctamente con el sistema y recibe autorización o rechazo | **5** | 🔄 Retrofit base en `main` (host/cert anterior); adaptación a nodos reales de Equipos 2 y 3 pendiente en `#2`, `#8` y `#9` |
| **C5** | La aplicación muestra correctamente resultados y condiciones de error y regresa a un estado estable | **5** | 🔄 `ResultScreen` base en `main`; desacople al ViewModel y pruebas JUnit pendientes en `#4` y `#5` |
| **C6** | La implementación mantiene una organización orientada a objetos | **5** | 🔄 Capa `domain/` en revisión (PR #11 / `#7`); `RepositorioAccesoRemoto` (`#8`) y `AccesoViewModel` (`#1`) pendientes |
| **C7** | Diagrama UML de casos de uso correspondiente con la aplicación final | **5** | ⏳ Pendiente en Enterprise Architect (`#3`, Paquete `04 - Aplicación móvil y UML`) |
| **C8** | Diagrama UML de clases correspondiente con las clases realmente implementadas | **5** | ⏳ Pendiente en Enterprise Architect (`#3`, se verificará 1 a 1 al integrar `#1`, `#7` y `#8`) |
| **C9** | Diagramas UML de secuencia y actividad de una operación completa de acceso | **5** | ⏳ Pendiente en Enterprise Architect (`#6`, Paquete `04 - Aplicación móvil y UML`) |
| | **Total Checklist Triada 4** | **45** | *(+ 15% Integración general + 20% Reporte único + 20% Presentación y defensa)* |

---

## 🏛️ Principios de Arquitectura (Reglas del Proyecto Final)

1. **Sin lógica de permisos ni simulaciones dentro de la app móvil:** La aplicación nunca decide permisos, nunca permite al usuario elegir su propio rol y nunca contiene catálogos de usuarios ni modos de simulación embebidos. El servidor/BD resuelve el rol y los permisos de puerta del usuario autenticado.
2. **Servidor simulado externo y temporal:** Cualquier simulación utilizada para demostrar la app de forma independiente vive **fuera de `app_movil/`** y se elimina al pasar a la integración final con los Equipos 2 y 3.
3. **Contrato de red acordado:** Se parte del contrato real [`documentacion/mobile_api_contract.md`](./documentacion/mobile_api_contract.md) (`POST /sessions`, `DELETE /sessions`, `POST /sessions/biometric/challenge`, `POST /sessions/biometric`, `GET /presence`, `POST /access-requests`, `GET /access-requests/{request_id}`). La extensión a dos puertas en [`documentacion/contrato_integracion_propuesto.md`](./documentacion/contrato_integracion_propuesto.md) es un borrador sujeto a acuerdo con los **Equipos 2 y 3**.

---

## 📂 Estructura del Repositorio

```text
ControlAccesoMovil-Equipo4/
├── app_movil/                         # Aplicación Android nativa recuperada (Kotlin + Jetpack Compose + Gradle)
├── wireframe/
│   └── app/                           # Wireframes originales de la app móvil (01, 02, 03)
├── documentacion/
│   ├── android_class_design.md        # Diseño POO recuperado del proyecto previo
│   ├── mobile_api_contract.md         # Contrato OpenAPI HTTPS original de la Raspberry Pi
│   ├── mobile_security.md             # Especificación TLS, sesiones Bearer y biometría Keystore
│   ├── contrato_integracion_propuesto.md # Propuesta de extensión a 2 puertas para acordar con Equipos 2 y 3
│   ├── uml_classes.md                 # Base UML de clases previa
│   ├── uml_sequence_app.md            # Base UML de secuencia previa
│   └── uml_use_cases.md               # Base UML de casos de uso previa
├── diagramas/
│   └── android_proposed_class_diagram.md # Diagrama POO objetivo (AccesoViewModel + RepositorioAcceso)
└── .github/
    ├── workflows/build-apk.yml        # Compilación CI nativa con Gradle y pruebas JUnit
    ├── ISSUE_TEMPLATE/
    └── PULL_REQUEST_TEMPLATE.md
```

---

## 🚀 Compilación y Pruebas

### Pruebas unitarias y compilación local del `.apk` (Android Studio / Gradle)
```bash
cd app_movil
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
El instalador generado queda en `app_movil/app/build/outputs/apk/debug/app-debug.apk` y también se compila automáticamente en cada Pull Request y push a `main` mediante **GitHub Actions** (artefacto `ControlAccesoMovil-Equipo4-APK`).

---

## 👥 Integrantes — Triada Equipo 4

* **Josue Delgado Nieto** (`@josuedelgadonieto`)
* **Luis** (`@OMagkral-Luis`)
* **Arantza** (`@ArantzaJQ`)
