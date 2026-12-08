# Enterprise Architect — package `04 - Aplicación móvil y UML` (#3)

The course asks for **one** Enterprise Architect project for the whole final project, with one package per team:

```
Proyecto Final CASE - Control de acceso
├── 01 - Maqueta e interbloqueo        (Team 1)
├── 02 - Nodos y medios de acceso      (Team 2)
├── 03 - Servidor y datos              (Team 3)
├── 04 - Aplicación móvil y UML        (Team 4, this folder)
│   ├── C7 - Use cases
│   ├── C8 - Classes  (domain, ui, data, navigation: one package per Kotlin package)
│   ├── C9 - Sequence
│   └── C9 - Activity
└── 05 - Integración general
```

Package names follow the course document, so they stay in Spanish; everything inside package `04` is in English.

| File | What it is |
| :--- | :--- |
| `ProyectoFinalCASE.qea` | EA project with the five packages; only `04` has content. It can be the shared project if no other team has one. |
| `04_mobile_app_and_uml.xml` | Package `04` exported as XMI (EA format, diagrams included), to import into the shared project. |
| `png/` | The four diagrams exported from EA. The trial edition adds an "Unregistered Trial Version" watermark. |
| `scripts/` | PowerShell scripts that build package `04` through EA's automation interface. |

The diagrams have the same content as the Mermaid diagrams in [`../`](../README.md). The lifelines of the sequence diagram are instances of the classes in `C8 - Classes`, and its user is the actor of `C7 - Use cases`, so EA keeps them linked.

## Import package 04 into the shared project

1. Open the shared `.qea` in Enterprise Architect.
2. In the Browser, select the root node (or an empty package `04`).
3. **Publish → Import → Import Package from XML** (Ctrl+Alt+I), choose `04_mobile_app_and_uml.xml`, keep "Import Diagrams" on and import.
4. If the shared project already had an empty package `04`, delete it after importing.

## Rebuild after a code change

The rubric asks for diagrams that match the implemented app, so rebuild when the code changes:

1. Update the model in `scripts/build_0*.ps1` (and the Mermaid diagrams in `uml/`).
2. Close Enterprise Architect and run:

   ```powershell
   powershell -ExecutionPolicy Bypass -File uml\ea\scripts\build_all.ps1
   ```

3. It rebuilds package `04` inside `ProyectoFinalCASE.qea`, marks the return messages (Python 3, SQLite), and exports `png/` and the XMI again. The other packages are not touched.

Notes:

- EA lays out sequence messages by order with a fixed pitch, so `build_03_sequence.ps1` sizes the `alt` / `loop` / `opt` fragments from that pitch.
- The EA trial lasts 30 days from the first launch. The `.qea` and the XMI keep working with any later EA install.
