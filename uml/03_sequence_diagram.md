# C9 - Sequence of a full access operation

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    box Mobile app (Kotlin)
        participant UI as Screens (Compose)
        participant VM as AccessViewModel
        participant R as RemoteAccessRepository
    end
    box Team 3
        participant S as Central server
    end
    box Teams 2 and 1
        participant N as Door node
    end

    U->>UI: Type the identifier, tap Log in
    UI->>U: BiometricPrompt
    U-->>UI: Fingerprint or screen lock
    UI->>VM: logIn(identifier)
    VM->>R: logIn(identifier)
    R->>S: POST /auth/login {identifier}
    S-->>R: 200 {sessionToken} or 401
    R-->>VM: Success(MobileSession) or InvalidSession
    VM-->>UI: Request screen

    U->>UI: Select door
    loop Every 1 s while the request screen is open
        VM->>R: getPresence(door)
        R->>S: GET /presence?door=EXTERIOR
        S-->>R: {present: true / false}
        R-->>VM: Active / Inactive / Unknown
    end
    Note over UI,VM: "Request access" is enabled only while presence is Active

    U->>UI: Tap "Request access"
    UI->>VM: requestAccess()
    VM->>R: sendRequest(session, requestId, door)
    R->>S: POST /access/mobile {sessionToken, door, requestId}
    S->>S: Check user and door permission

    alt authorized
        S-->>R: {result: "authorized"}
        R-->>VM: PENDING
        S->>N: Open order (command long-poll)
        N->>N: Check interlock and presence, open or block
        N->>S: Ack: door opened / interlock blocked / alarm active / no presence / opening failed
        loop Every 1 s, up to 30 s
            VM->>R: getRequestStatus(requestId)
            R->>S: GET /access/mobile/{requestId}
            S-->>R: {result}
        end
        R-->>VM: COMPLETED with the physical result
    else no permission / not recognized
        S-->>R: {result: "no permission"}
        R-->>VM: COMPLETED
    else Server down or no connection
        R-->>VM: TechnicalFailure
    end

    VM-->>UI: Result screen
    UI-->>U: Door opened / denied / door stayed closed / failure
    Note over UI,VM: After a few seconds: logOut(), back to identification
```

- If the node does not answer in 30 s, the app offers "Check status" with the same `requestId`, so the door never opens twice.
- The app talks only to the central server, never to the door node.
