# Team 4 presentation - slide content

Content for Team 4's slides (mobile app and UML). Each slide has the text to show and what to say. The sentences are short on purpose, so they are easy to say. Diagrams and images are in the repository; the path is next to each one.

Suggested time: 8 to 10 minutes, then the live demo and questions.

---

## Slide 1 - Title

**Show:**
- Access Control System for a Lab
- Team 4: Mobile application and UML models
- Team members

**Say:** "We are Team 4. Our part is the mobile application and the main UML models of the system."

---

## Slide 2 - Our part in the system

**Show:** a simple chain: **Mobile app → Central server (Team 3) → Door node (Team 2) → Doors and interlock (Team 1)**

**Say:** "The app is one of the access methods, like the buttons and face recognition. The app only talks to the central server. The server decides, and the door node opens the door. The app never decides access and never controls the motors."

---

## Slide 3 - Where we started

**Show:**
- Recovered app: `Gowrgie/ControlAccesoLocal` (previous integrative project)
- Android, Kotlin, Jetpack Compose
- It talked to one Raspberry Pi, with one door

**Say:** "We did not start from zero. We recovered the app from the previous project and adapted it to the new system with two doors and a central server."

---

## Slide 4 - What we changed

**Show:**
- One Raspberry Pi → central server
- One door → exterior and interior doors
- Granted or denied → also the physical result of the door
- Fixed address → server address typed on the phone
- Everything in English

**Say:** "These are the main changes. Now the app works with two doors, it shows what really happened at the door, and the server address can be changed on the phone."

---

## Slide 5 - How it works (demo flow)

**Show:** the three app screens (`wireframe/app/` or screenshots): **Identification → Request → Result**

**Say:**
1. "The user types the identifier and confirms with the fingerprint or the screen lock."
2. "The user selects a door. The button is enabled only when the PIR sensor detects someone."
3. "The app sends the request and shows the result: door opened, no permission, interlock blocked, or an error."
4. "Then it returns to the start."

---

## Slide 6 - Why fingerprint and not the camera

**Show:**
- Face recognition is at the door (Team 2)
- The app is the **alternative** method
- Android biometrics: fingerprint, face unlock or screen lock
- Biometric data never leaves the phone

**Say:** "Face recognition is done at the door. The app is the alternative method, so it does not repeat it. We use Android biometrics. It is more secure because the biometric data never leaves the phone."

---

## Slide 7 - Object-oriented design

**Show:** the class diagram, view 1 (`uml/02_class_diagram.md`)
- Screens → `AccessViewModel` → `AccessRepository` (interface) → `RemoteAccessRepository` → server

**Say:** "We use the MVVM pattern. The screens only show the state. The ViewModel has the logic. It only knows an interface, so we can test it without a network. Only one class knows the server."

---

## Slide 8 - UML: use cases (C7)

**Show:** `uml/01_use_cases.md`

**Say:** "This is the use case diagram. It has thirteen use cases. The new ones are for the two doors, the presence check, following the request and the physical results."

---

## Slide 9 - UML: classes (C8)

**Show:** `uml/02_class_diagram.md` (view 2, domain model)

**Say:** "The class diagram has every class of the code. Here is the domain model: the door, the session, the presence state, the request and its result."

---

## Slide 10 - UML: sequence and activity (C9)

**Show:** `uml/03_sequence_diagram.md` and `uml/04_activity_diagram.md`

**Say:** "These diagrams show one complete access. The app logs in, checks presence, sends the request, the server checks the permission, and the node opens the door and reports the result."

---

## Slide 11 - Enterprise Architect

**Show:** a screenshot of the shared EA project, package `04 - Aplicación móvil y UML`

**Say:** "The official models are in the shared Enterprise Architect project, in package zero four. On GitHub we drew the same diagrams with Mermaid, so they are easy to read."

---

## Slide 12 - Tests and results

**Show:**
- 73 automatic tests
- Mock server during development (removed at the end)
- Integrated test with the real server and node: screenshots (#9)

**Say:** "We have seventy-three automatic tests. During development we used a mock server. At the end we tested with the real server and the real door node."

---

## Slide 13 - Rubric

**Show:** the table of C1 to C9 with a check mark and where each one is.

| Criterion | Where |
| :--- | :--- |
| C1 App recovered and adapted | `docs/recovery_traceability.md` |
| C2 Identification and request | Identification and Request screens |
| C3 Request enabled by presence | Request screen, `GET /presence` |
| C4 Communication with the system | `RemoteAccessRepository`, HTTPS |
| C5 Results, errors and stable state | Result screen |
| C6 Object-oriented design | `domain`, `ui`, `data` packages |
| C7 Use cases | `uml/01_use_cases.md` |
| C8 Classes | `uml/02_class_diagram.md` |
| C9 Sequence and activity | `uml/03` and `uml/04` |

**Say:** "This is how we meet each criterion."

---

## Slide 14 - Demo and questions

**Show:** "Live demo" and "Questions?"

**Say:** "Now we will show the app working with the system. Thank you. Any questions?"

---

## Possible questions

| Question | Short answer |
| :--- | :--- |
| Why does the app not use the camera? | Face recognition is at the door. The app is the alternative method and uses Android biometrics, which is more secure. |
| Can the app open the door by itself? | No. The app only sends the request. The server decides and the node opens the door. |
| What if there is no connection? | The app shows a controlled error message and returns to a stable state. |
| What if someone uses another user's identifier? | The phone's owner must confirm with fingerprint or screen lock first. The server only receives the identifier; this limitation is documented. |
| How do you know the diagrams match the code? | Every class in the diagram exists in the code, with the same name. We updated them every time the code changed. |
