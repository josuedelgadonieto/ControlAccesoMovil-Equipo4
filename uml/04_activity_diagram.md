# C9 - Activity of a full access operation

```mermaid
flowchart TD
    A([Identification screen]) --> B[Type the identifier]
    B --> C[Confirm with fingerprint or screen lock]
    C --> D{Identity verified?}
    D -- No / cancelled --> A
    D -- Yes --> E[POST /auth/login]
    E --> F{Server answer}
    F -- 401 unknown or inactive --> A
    F -- No connection / 503 --> A
    F -- 200 session --> G[Select door: exterior or interior]

    G --> H[GET /presence every 1 s]
    H --> I{Someone at the door?}
    I -- No --> H
    I -- Yes --> J[Enable Request access]
    J --> K[POST /access/mobile with a new requestId]

    K --> L{Server decision}
    L -- no permission / not recognized --> R2[Show the server's decision]
    L -- 503 / no connection --> R5[Technical failure: retry with the same requestId]
    L -- 401 --> X([Session expired: back to identification])
    L -- authorized --> M[[Server sends the open order to the door node]]

    M --> N[[Node checks interlock and presence, then opens or blocks the door]]
    N --> O[GET /access/mobile/requestId every 1 s]
    O --> P{Physical result before 30 s?}
    P -- door opened --> R1[Door opened]
    P -- interlock blocked / alarm active / no presence / opening failed --> R3[Door stayed closed, with the reason]
    P -- No result in 30 s --> R4[Door not confirmed: Check status]
    R4 -. same requestId .-> O

    R1 & R2 & R3 & R4 & R5 --> Q[Wait a few seconds or tap Back to start]
    Q --> S[POST /auth/logout and clear the state]
    S --> A

    classDef ok fill:#E4F3DE,stroke:#548235,color:#375623;
    classDef bad fill:#FBE2E1,stroke:#C0504D,color:#7A2E2C;
    classDef sys fill:#DDEBF7,stroke:#1F4E79,color:#1F3864;
    class R1 ok;
    class R2,R3,R4,R5,X bad;
    class M,N sys;
```

- Blue steps happen outside the app: Team 3's server and the door node (Teams 2 and 1).
- Checking the same `requestId` again never opens the door twice.
