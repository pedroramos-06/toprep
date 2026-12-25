# Identity live-app verification evidence

## Task #40 auth gate run — blocked by secure device keyguard

Attempted on 2026-12-25 for Task #40 (`Wire AuthGate, splash, and session
restore into app shell`) on branch `feat/identity-auth-gate-onboarding` with
code commit `7f50e1f`.

| Field | Value |
|---|---|
| Device | Samsung SM-A155M (physical phone, serial `RX8X901H63M`) |
| Android / API | Android 16 / API 36 |
| Package | `app.toprep` (debug, debuggable) |
| Version | `0.1.0` (`versionCode` 1) |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| APK SHA-256 | `62f177ba41af5c07378a889935412d9b1da56a87f72f50a1adb226baa8727224` |

### Commands and results

```bash
.agents/skills/verify-toprep/verify.sh install
```

```text
BUILD SUCCESSFUL in 7s
[verify-toprep] installed debug APK on RX8X901H63M
```

```bash
.agents/skills/verify-toprep/verify.sh doctor
```

```text
PASS  python3 available for UI hierarchy parsing
PASS  strings available for DataStore inspection
[verify-toprep] device RX8X901H63M: SM-A155M, Android 16 (API 36)
PASS  device API 36 meets minSdk 26
PASS  debug APK built: app/build/outputs/apk/debug/app-debug.apk
PASS  app.toprep is installed
PASS  installed build is debuggable
PASS  run-as app.toprep works
PASS  installed version 0.1.0 (1) matches the built APK
PASS  launcher activity resolves to app.toprep/.MainActivity
doctor: 9 checks passed; device RX8X901H63M is ready to drive
```

```bash
.agents/skills/verify-toprep/verify.sh cleanup
.agents/skills/verify-toprep/verify.sh launch
```

`cleanup` succeeded and cleared app data, but `launch` timed out after 20s:

```text
[verify-toprep] cold-launching app.toprep/.MainActivity (signed-in override: 0)
verify-toprep: timed out after 20s waiting for text: Continue with Google
```

The app activity was resumed behind the device's secure keyguard. Device state
proved the blocker:

- `adb shell dumpsys power` reported `mWakefulness=Awake`,
  `interactiveState=INTERACTIVE_STATE_AWAKE` after waking the screen.
- `adb shell dumpsys window policy` reported keyguard `showing=true`,
  `secure=true`.
- A UI dump contained only `com.android.systemui` with content description
  `Dispositivo bloqueado` and visible text `Chamada de emergência` and
  `Use a impressão digital ou desenhe o padrão` (fingerprint or pattern
  required).

The sign-in screen, gate checks, screenshots, and UI dumps could not be
captured while the phone is locked. Unlock the phone (or remove the lock for
the verification run) and repeat the `app-shell` and `sign-in` recipes; the
device-backed acceptance boxes for Task #40 stay unchecked until then.

### OAuth configuration gap

The local `.env` and `local.properties` files in this checkout have no
`GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, or `TERMS_URL` values. Even
after the phone is unlocked, the signed-out launch, sign-in render, and gate
checks can run, but tapping `Continue with Google` will show the configuration
error with Retry and policy links will not open. Real Google account chooser,
cancel/retry, and Custom Tabs policy-link proof remain blocked on OAuth config
and Play services (owned by the Task #50 live journey prerequisite).
