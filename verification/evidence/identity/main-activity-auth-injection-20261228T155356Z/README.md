# MainActivity auth-injection live verification

Captured on 2026-12-28 on branch `chore/no-comments` at commit `71e00f9`
(auth-injection code commit `fb633c5`) for the no-comments fixes to
`MainActivity` / `TopRepApplication`.

| Field | Value |
|---|---|
| Device | Samsung SM-A155M (physical phone, serial `RX8X901H63M`) |
| Android / API | Android 16 / API 36 |
| Package | `app.toprep` (debug, debuggable) |
| Version | `0.1.0` (`versionCode` 1) |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| APK SHA-256 | `dc21ed5d2abcc41504233dad226d16d5e949bce99710974a1bb605e8d2193bce` |

The debug APK was built and installed with the updated `MainActivity` injecting
`AuthSessionCoordinator`, then the signed-out entry and auth gate were verified
through the UI, including the token-free session and logcat checks.

## Commands and results

Run from the repo root:

```bash
.agents/skills/verify-toprep/verify.sh install
```

```text
BUILD SUCCESSFUL in 10s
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
.agents/skills/verify-toprep/verify.sh wait-text "Continue with Google" "Sign in with Google to keep your lifts and progress in sync across devices."
.agents/skills/verify-toprep/verify.sh assert-no-text "Routines are coming soon"
.agents/skills/verify-toprep/verify.sh assert-no-text "Routines"
.agents/skills/verify-toprep/verify.sh assert-no-text "History"
.agents/skills/verify-toprep/verify.sh assert-no-text "Exercises"
.agents/skills/verify-toprep/verify.sh assert-no-text "Settings"
.agents/skills/verify-toprep/verify.sh screenshot verification/evidence/identity/main-activity-auth-injection-20261228T155356Z/sign-in-01-launch.png
.agents/skills/verify-toprep/verify.sh dump verification/evidence/identity/main-activity-auth-injection-20261228T155356Z/sign-in-01-launch.xml
.agents/skills/verify-toprep/verify.sh session-state verification/evidence/identity/main-activity-auth-injection-20261228T155356Z/session-state.txt
.agents/skills/verify-toprep/verify.sh assert-no-token-logs verification/evidence/identity/main-activity-auth-injection-20261228T155356Z/logcat-token-check.txt
.agents/skills/verify-toprep/verify.sh cleanup
```

```text
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cleanup leaves host evidence under verification/evidence/ untouched
[verify-toprep] cold-launching app.toprep/.MainActivity
[verify-toprep] ready: signed-out entry showing the sign-in screen
[verify-toprep] visible: Continue with Google Sign in with Google to keep your lifts and progress in sync across devices.
[verify-toprep] absent as expected: Routines are coming soon
[verify-toprep] absent as expected: Routines
[verify-toprep] absent as expected: History
[verify-toprep] absent as expected: Exercises
[verify-toprep] absent as expected: Settings
[verify-toprep] screenshot saved: verification/evidence/identity/main-activity-auth-injection-20261228T155356Z/sign-in-01-launch.png
[verify-toprep] UI dump saved: verification/evidence/identity/main-activity-auth-injection-20261228T155356Z/sign-in-01-launch.xml
[verify-toprep] session state saved: verification/evidence/identity/main-activity-auth-injection-20261228T155356Z/session-state.txt
[verify-toprep] logcat token check saved: verification/evidence/identity/main-activity-auth-injection-20261228T155356Z/logcat-token-check.txt
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cleanup leaves host evidence under verification/evidence/ untouched
```

```text
supabase session present: false
logcat lines scanned: 271444
token matches: 0
```

Artifacts in this directory:

- `sign-in-01-launch.png` — signed-out sign-in screen screenshot.
- `sign-in-01-launch.xml` — UI hierarchy dump of the signed-out sign-in screen.
- `session-state.txt` — token-free session metadata (`supabase session present: false`).
- `logcat-token-check.txt` — logcat scan counts (`token matches: 0`) with no token text.
