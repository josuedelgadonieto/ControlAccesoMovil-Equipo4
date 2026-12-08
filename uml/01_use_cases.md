# C7 - Use cases

```mermaid
flowchart LR
    U(("User"))
    BIO(("Android<br/>biometrics"))
    SYS(("Access system<br/>server + door node"))

    subgraph APP["Mobile access app"]
        UC1(["UC1 Log in with the identifier"])
        UC2(["UC2 Verify identity on the phone<br/>fingerprint or screen lock"])
        UC3(["UC3 Link this phone"])
        UC4(["UC4 Select door<br/>exterior / interior"])
        UC5(["UC5 Check PIR presence at the door"])
        UC6(["UC6 Request access"])
        UC7(["UC7 Follow the request"])
        UC8(["UC8 Use secure connection"])
        UC9(["UC9 View access result"])
        UC10(["UC10 View technical failure"])
        UC11(["UC11 View unconfirmed opening"])
        UC12(["UC12 View blocked door<br/>interlock / alarm / no presence / opening failed"])
        UC13(["UC13 Return to idle state"])
    end

    U --- UC1
    U --- UC4
    U --- UC6
    U --- UC9

    UC1 -.->|«include»| UC2
    UC3 -.->|«extend»| UC1
    UC1 -.->|«include»| UC8
    UC6 -.->|«include»| UC4
    UC6 -.->|«include»| UC5
    UC6 -.->|«include»| UC7
    UC6 -.->|«include»| UC8
    UC7 -.->|«include»| UC9
    UC10 -.->|«extend»<br/>no connection / 503| UC9
    UC11 -.->|«extend»<br/>node silent for 30 s| UC9
    UC12 -.->|«extend»<br/>door did not open| UC9
    UC9 -.->|«include»| UC13

    UC2 --- BIO
    UC1 --- SYS
    UC5 --- SYS
    UC6 --- SYS
    UC7 --- SYS
```

- The app never decides permissions or moves a door. Team 3's server decides; the door node (Teams 2 and 1) opens it and reports what happened.
- "Request access" stays disabled while the PIR of the selected door detects nobody.
