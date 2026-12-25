# Identity live-app verification evidence

## Task #40 auth gate run

Captured on 2026-12-25 for Task #40 (`Wire AuthGate, splash, and session
restore into app shell`) on branch `feat/identity-auth-gate-onboarding` with
code commit `7f50e1f` and docs/evidence commit `6560417` plus the live-run
evidence commit that follows this update.

| Field | Value |
|---|---|
| Device | Samsung SM-A155M (physical phone, serial `RX8X901H63M`) |
| Android / API | Android 16 / API 36 |
| Package | `app.toprep` (debug, debuggable) |
| Version | `0.1.0` (`versionCode` 1) |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| APK SHA-256 | `62f177ba41af5c07378a889935412d9b1da56a87f72f50a1adb226baa8727224` |

The earlier run attempt on the same day was blocked by the phone's secure
keyguard; after the phone was unlocked, doctor passed and the full signed-out
launch, sign-in, gate, and debug-shell checks below ran cleanly.

## Commands and results

Run from the repo root on the connected device:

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
V=.agents/skills/verify-toprep/verify.sh
$V cleanup
$V launch
$V wait-text "TopRep" "Sign in with Google to keep your lifts and progress in sync across devices." "Continue with Google" "Privacy Policy" "Terms"
$V assert-no-text "Email"
$V assert-no-text "Password"
$V assert-no-text "Guest"
$V assert-no-text "Routines"
$V assert-no-text "History"
$V assert-no-text "Exercises"
$V assert-no-text "Settings"
$V assert-no-text "Routines are coming soon"
$V assert-no-text "Sign in coming soon"
$V screenshot verification/evidence/identity/sign-in-01-launch.png
$V dump verification/evidence/identity/sign-in-01-launch.xml
```

```text
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cleanup leaves host evidence under verification/evidence/ untouched
[verify-toprep] cold-launching app.toprep/.MainActivity (signed-in override: 0)
[verify-toprep] ready: signed-out entry showing the sign-in screen
[verify-toprep] visible: TopRep Sign in with Google to keep your lifts and progress in sync across devices. Continue with Google Privacy Policy Terms
[verify-toprep] absent as expected: Email
[verify-toprep] absent as expected: Password
[verify-toprep] absent as expected: Guest
[verify-toprep] absent as expected: Routines
[verify-toprep] absent as expected: History
[verify-toprep] absent as expected: Exercises
[verify-toprep] absent as expected: Settings
[verify-toprep] absent as expected: Routines are coming soon
[verify-toprep] absent as expected: Sign in coming soon
[verify-toprep] screenshot saved: verification/evidence/identity/sign-in-01-launch.png
[verify-toprep] UI dump saved: verification/evidence/identity/sign-in-01-launch.xml
```

```bash
$V tap-text "Continue with Google"
$V wait-text 10 "Sign-in is not configured for this build. Check the app setup." "Retry"
$V assert-no-text "Routines"
$V assert-no-text "Settings"
$V screenshot verification/evidence/identity/sign-in-02-config-error.png
$V dump verification/evidence/identity/sign-in-02-config-error.xml
$V tap-text "Retry"
$V wait-text 10 "Sign-in is not configured for this build. Check the app setup." "Retry"
```

```text
[verify-toprep] tapped 'Continue with Google' at 540,606
[verify-toprep] visible: Sign-in is not configured for this build. Check the app setup. Retry
[verify-toprep] absent as expected: Routines
[verify-toprep] absent as expected: Settings
[verify-toprep] screenshot saved: verification/evidence/identity/sign-in-02-config-error.png
[verify-toprep] UI dump saved: verification/evidence/identity/sign-in-02-config-error.xml
[verify-toprep] tapped 'Retry' at 872,785
[verify-toprep] visible: Sign-in is not configured for this build. Check the app setup. Retry
```

Back from the signed-out sign-in screen exits the app instead of reaching the
signed-in shell:

```bash
$V launch
$V wait-text "Continue with Google"
$V back
adb -s RX8X901H63M shell dumpsys activity activities | grep -E 'ResumedActivity' | head -3
```

```text
[verify-toprep] cold-launching app.toprep/.MainActivity (signed-in override: 0)
[verify-toprep] ready: signed-out entry showing the sign-in screen
[verify-toprep] visible: Continue with Google
[verify-toprep] pressed Back
    topResumedActivity=ActivityRecord{178643397 u0 com.sec.android.gallery3d/com.samsung.android.gallery.app.activity.GalleryActivity t5484}
  ResumedActivity: ActivityRecord{178643397 u0 com.sec.android.gallery3d/com.samsung.android.gallery.app.activity.GalleryActivity t5484}
```

`app.toprep/.MainActivity` was no longer resumed after Back, and no shell or
`Routines are coming soon` text appeared.

Debug-only signed-in shell sanity check (not auth proof; removed in #49):

```bash
$V launch --signed-in
$V wait-text "Routines are coming soon" "Routines" "History" "Exercises" "Settings"
$V screenshot verification/evidence/identity/shell-routines-debug.png
$V dump verification/evidence/identity/shell-routines-debug.xml
$V tap-nav "Settings"
$V wait-text "Default rep style" "Weight unit"
$V cleanup
```

```text
[verify-toprep] cold-launching app.toprep/.MainActivity (signed-in override: 1)
[verify-toprep] ready: signed-in shell showing the Routines placeholder
[verify-toprep] visible: Routines are coming soon Routines History Exercises Settings
[verify-toprep] screenshot saved: verification/evidence/identity/shell-routines-debug.png
[verify-toprep] UI dump saved: verification/evidence/identity/shell-routines-debug.xml
[verify-toprep] tapped 'Settings' at 953,2230
[verify-toprep] visible: Default rep style Weight unit
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cleanup leaves host evidence under verification/evidence/ untouched
```

## OAuth configuration gap

The local `.env` and `local.properties` files in this checkout have no
`GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, or `TERMS_URL` values. The
signed-out launch, sign-in render, configuration-error/Retry path, gate checks,
and Back behavior above were verified live. The real Google account chooser and
Custom Tabs policy-link journeys were not reachable and remain an unmet
prerequisite owned by the Task #50 live journey (local OAuth config, Play
services, and a real Google account).

## Artifact index

| Artifact | Proof |
|---|---|
| `sign-in-01-launch.png`, `.xml` | Cold signed-out launch shows `TopRep`, the sign-in purpose line, `Continue with Google`, `Privacy Policy`, and `Terms`, with no bottom navigation, data labels, old placeholder copy, or email/password/guest controls. |
| `sign-in-02-config-error.png`, `.xml` | Tapping `Continue with Google` with blank local OAuth config shows `Sign-in is not configured for this build. Check the app setup.` with `Retry`; Retry repeats the same mapped error. |
| `shell-routines-debug.png`, `.xml` | Debug-only `--signed-in` override still renders the signed-in shell with `Routines are coming soon` and all four bottom-navigation labels; Settings remains reachable. Not auth proof. |

The harness and feature map live in
[`.agents/skills/verify-toprep/`](../../../.agents/skills/verify-toprep/SKILL.md)
with the maintained index at
[`features/README.md`](../../../.agents/skills/verify-toprep/features/README.md).
