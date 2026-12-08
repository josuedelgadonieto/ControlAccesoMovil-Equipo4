# AppMovil

Android client of the two-door airlock. The app talks only to Team 3's central
server: the user logs in with their identifier after an identity check on the
phone, picks a door, requests access when that door reports PIR presence, and
sees the result reported by the door node. The server decides permissions.

## Build and run

- Android Studio with the Android SDK used by `app/build.gradle.kts`.
- Minimum runtime SDK is Android 7.0 (API 24).
- Team 3's central server must be reachable over HTTPS on the same network.
  Its address is typed on the identification screen (**Change** next to
  *Server*); the first value is `-PAPI_URL_CENTRAL`, default
  `https://servidor-central.local:8443/`. Its certificate must be signed by
  one of the lab CAs in `app/src/main/res/raw/` (`lab_ca.pem` or `node_ca.pem`, #41). For
  local tests use [`mock_server/`](../mock_server/README.md). Routes are in
  [the integration proposal](../docs/integration_proposal.md).

To install a debug build on a connected Android device from this directory:

```bash
bash ./gradlew :app:installDebug
```

## Sign in

1. Type the identifier. After the first successful log in, the phone fills it in.
2. Tap **Verify identity and log in** and confirm with the fingerprint or the
   phone's screen lock (PIN, pattern or password). Nothing of this check leaves
   the phone; the server only receives the identifier.
3. A successful log in opens the access request screen.

The phone needs a fingerprint or a screen lock. The Moto e13 has no Class 3
biometric, so the app accepts weak biometrics and the screen lock.

## Source layout

| Package | Responsibility |
| --- | --- |
| `ui/` | Identification, access request, and result screens |
| `navigation/` | Navigation driven by `AccessViewModel` |
| `data/` | Team 3's HTTP service, transport models, and the identity check on the phone |

- [Android class design](../docs/android_class_design.md)
- [Original mobile wireframes](../wireframe/app). The identification mockups show the earlier passcode layout. The current screen asks only for the identifier and invokes the Android system prompt.
