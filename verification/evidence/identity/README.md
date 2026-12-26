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

## Task #41 onboarding run

Recorded on 2026-12-25 for Task #41 (`Add first-sign-in onboarding and
rep-style persistence`) on branch `feat/identity-auth-gate-onboarding`.

| Field | Value |
|---|---|
| Device | Samsung SM-A155M (physical phone, serial `RX8X901H63M`) |
| Android / API | Android 16 / API 36 |
| Package | `app.toprep` (debug, debuggable) |
| Version | `0.1.0` (`versionCode` 1) |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| APK SHA-256 | `c646bb341942a55cbe73128ba86919e2e337aba656f73495951dd29a97fba02a` |

### Review fix round 1

- Added `verify.sh launch --restored` for stored-session relaunch and pointed
  the session/onboarding/settings/app-shell recipes at it; plain `launch`
  remains the signed-out entry check and the docs state that distinction.
- Journey defaults now use per-run timestamped subdirectories and manual proof
  paths in the feature files avoid the tracked historical
  `sign-in-01-launch.*` artifacts.
- Extracted `sign_in_to_shell` and `force_stop_and_confirm_dead` shared helpers
  for both journeys.
- Made `assert-no-token-logs` fail closed on logcat capture failure, missing or
  empty capture, or unreadable capture file; a fake-ADB failure and empty
  capture now exit non-zero instead of reporting `token matches: 0`.

### Commands and results

```bash
.agents/skills/verify-toprep/verify.sh install
.agents/skills/verify-toprep/verify.sh doctor
```

```text
[verify-toprep] installed debug APK on RX8X901H63M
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
E=verification/evidence/identity
$V cleanup
$V launch
$V wait-text "Continue with Google" "Sign in with Google to keep your lifts and progress in sync across devices."
$V assert-no-text "Choose your rep style"
$V assert-no-text "Routines"
$V screenshot "$E/task41-signed-out-sign-in.png"
$V dump "$E/task41-signed-out-sign-in.xml"
$V tap-text "Continue with Google"
$V wait-text 10 "Sign-in is not configured for this build. Check the app setup." "Retry"
$V assert-no-text "Choose your rep style"
$V screenshot "$E/task41-config-error.png"
$V dump "$E/task41-config-error.xml"
$V launch --signed-in
$V wait-text "Routines are coming soon" "Routines" "History" "Exercises" "Settings"
$V assert-no-text "Choose your rep style"
$V screenshot "$E/task41-signed-in-shell-debug.png"
$V dump "$E/task41-signed-in-shell-debug.xml"
$V tap-nav "History"
$V wait-text "History is coming soon"
$V tap-nav "Exercises"
$V wait-text "The exercise library is coming soon"
$V tap-nav "Settings"
$V wait-text "Default rep style" "Weight unit" "kg"
$V back
$V wait-text "Routines are coming soon"
$V cleanup
```

```text
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cold-launching app.toprep/.MainActivity (signed-in override: 0)
[verify-toprep] ready: signed-out entry showing the sign-in screen
[verify-toprep] visible: Continue with Google Sign in with Google to keep your lifts and progress in sync across devices.
[verify-toprep] absent as expected: Choose your rep style
[verify-toprep] absent as expected: Routines
[verify-toprep] screenshot saved: verification/evidence/identity/task41-signed-out-sign-in.png
[verify-toprep] UI dump saved: verification/evidence/identity/task41-signed-out-sign-in.xml
[verify-toprep] tapped 'Continue with Google' at 540,606
[verify-toprep] visible: Sign-in is not configured for this build. Check the app setup. Retry
[verify-toprep] absent as expected: Choose your rep style
[verify-toprep] screenshot saved: verification/evidence/identity/task41-config-error.png
[verify-toprep] UI dump saved: verification/evidence/identity/task41-config-error.xml
[verify-toprep] cold-launching app.toprep/.MainActivity (signed-in override: 1)
[verify-toprep] ready: signed-in shell showing the Routines placeholder
[verify-toprep] visible: Routines are coming soon Routines History Exercises Settings
[verify-toprep] absent as expected: Choose your rep style
[verify-toprep] screenshot saved: verification/evidence/identity/task41-signed-in-shell-debug.png
[verify-toprep] UI dump saved: verification/evidence/identity/task41-signed-in-shell-debug.xml
[verify-toprep] tapped 'History' at 401,2230
[verify-toprep] visible: History is coming soon
[verify-toprep] tapped 'Exercises' at 677,2230
[verify-toprep] visible: The exercise library is coming soon
[verify-toprep] tapped 'Settings' at 953,2230
[verify-toprep] visible: Default rep style Weight unit kg
[verify-toprep] pressed Back
[verify-toprep] visible: Routines are coming soon
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
```

### Onboarding live-path gap

The local `.env` has `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` but no
`GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, or `TERMS_URL`. Real Google
sign-in is therefore unreachable: tapping `Continue with Google` shows
`Sign-in is not configured for this build. Check the app setup.` with `Retry`.
Without a signed-in new user state (`AuthState.SignedIn(isNewUser = true)`), the
onboarding screen cannot be reached on device. The debug-only `--signed-in`
override always injects the returning-user shell (`isNewUser = false`) and is
not onboarding or auth proof.

Consequently the live onboarding render, style selection, `Continue`, DataStore
read, and returning-user skip after a real restart are **not verified on the
device** in this run; the device-backed onboarding acceptance box stays
unchecked. The same behaviors are covered by Robolectric/Compose tests:

```bash
./gradlew test spotlessCheck
./gradlew :app:testDebugUnitTest --tests 'app.toprep.feature.auth.OnboardingViewModelTest' --tests 'app.toprep.feature.auth.OnboardingScreenTest'
```

```text
BUILD SUCCESSFUL
```

The real sign-in + onboarding journey is owned by Task #50 once local OAuth
prerequisites exist; #49 removes the debug signed-in bypass.

### Verification skill maintenance (`maintain-verification-skill`)

Outcome: **changed** (feature map updated for onboarding; live coverage
partially blocked by the OAuth prerequisite above).

- Source pass: reviewed auth gate, onboarding ViewModel/screen, settings
  repository, shell, sign-in, navigation, and settings screens against the map.
- Live pass: app-shell signed-out gate, config-error route, debug signed-in
  shell, navigation (History, Exercises, Settings, Back), and Settings content
  behaved as mapped. Onboarding was `verified-unreachable` with the missing local
  OAuth config prerequisite recorded above.
- Map changes: added `features/onboarding.md`; indexed it in
  `features/README.md`; updated `features/app-shell.md` (`shell-onboarding` +
  returning-user `shell-signed-in`) and `SKILL.md` to describe gate routing and
  the debug override's returning-user behavior.
- Harness: no `verify.sh` change needed; onboarding commands use existing
  `tap-text`, `wait-text`, `assert-no-text`, `datastore`, screenshot, and dump
  commands.

### Impeccable Operate-mode screen pass notes (Task #41)

`impeccable context --target app/src/main/java/app/toprep/feature/auth` was run
once for the session; `reference/operate.md`, `reference/onboard.md`, and
`reference/craft-floor.md` informed the pass. `DESIGN.md` palette, type, spacing,
radius, and component rules stayed authoritative; no tokens or visual direction
changed.

Decisions:

- **Screen job:** one decision before the shell (starting rep style) with a
  clear reason and changeability ("You can change it later in Settings"), then
  `Continue`. No multi-step tour, no illustration, no progress dots, and no
  skip control because SPEC-identity requires a choice before the shell; the
  default Hypertrophy selection makes `Continue` a single tap.
- **Hierarchy and flight-sheet rule:** `headlineLarge` title, `bodyLarge`
  supporting copy, one joined ruled selection group with 1dp `outline-variant`
  hairlines and `md` corners (single grouped unit, not a card grid), then the
  read-only weight-unit row, then one full-width Filled `Continue` button
  (`label-large`, 48dp, `full` radius).
- **Selection vocabulary:** three 72dp two-line rows (`titleMedium` style name +
  `bodyMedium` range) inside a `selectableGroup` with `Role.RadioButton`
  semantics. Selected rows use full `primary-container` tint, `on-primary-container`
  content, and `ic_check` (not a one-sided accent, not color alone); unselected
  rows use `surface` with `on-surface`/`on-surface-variant`. Disabled while
  saving at the DESIGN 0.38 content alpha.
- **Meet-red rule:** meet red (`primary`) appears only on the primary action
  (and focus); the selection uses tonal `primary-container`, weight unit uses the
  standard form-row surface, and the error state uses the oxblood `error-container`
  panel with a Retry action.
- **Type and scales:** every text maps to an Archivo M3 role with tabular
  numerals; sentence case; ranges stay on one line with the `×` and en dash
  (`3 × 3–5 reps`). No hand-picked sp sizes; content scrolls and wraps for 200%
  font scale.
- **Layout and insets:** 4dp spacing grid, 16dp side margins, 24dp between
  groups, edge-to-edge with `systemBarsPadding`, vertical scroll, 48dp touch
  targets. Weight unit reuses `TopRepFormRow` and the existing Shared Settings
  copy; style labels/ranges come from string resources via `RepStyleResources`.
- **States and motion:** skeleton loading, load error with Retry, content
  default/selected/saving/disabled, save error with Retry alongside `Continue`,
  and the existing button loading indicator (content description from
  `action_loading`). No new motion; press/ripple uses standard Material behavior.
- **Rejected:** segmented control (three two-line range options read better as
  ruled rows), card stack/grid, custom radio dots or iOS controls, skip, and
  decorative imagery.
- **Evidence note:** the screen was exercised by Compose UI tests (render,
  selection + Continue, persistence across DataStore restart, save/load errors,
  loading) and a source guard for string resources/design tokens; device
  screenshot could not be captured because the OAuth prerequisite is missing
  (gap above).

## Task #45 sign-out run

Recorded on 2026-12-25 for Task #45 (`Add Settings sign-out with confirmation
dialog`) on branch `feat/identity-sign-out-account-deletion`.

| Field | Value |
|---|---|
| Device | Samsung SM-A155M (physical phone, serial `RX8X901H63M`) |
| Android / API | Android 16 / API 36 |
| Package | `app.toprep` (debug, debuggable) |
| Version | `0.1.0` (`versionCode` 1) |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| APK SHA-256 | `1815d67d4113772970cd7d38573133aae31c5ebbe9db56155263717e7776964b` |

The device was dozing on the secure keyguard for the first attempt
(`launch --signed-in` timed out while the notification shade/keyguard held
focus). After waking and dismissing the keyguard, the run below completed
cleanly.

### Review fix round 1

- Added `verify.sh launch --restored` for stored-session relaunch and pointed
  the session/onboarding/settings/app-shell recipes at it; plain `launch`
  remains the signed-out entry check and the docs state that distinction.
- Journey defaults now use per-run timestamped subdirectories and manual proof
  paths in the feature files avoid the tracked historical
  `sign-in-01-launch.*` artifacts.
- Extracted `sign_in_to_shell` and `force_stop_and_confirm_dead` shared helpers
  for both journeys.
- Made `assert-no-token-logs` fail closed on logcat capture failure, missing or
  empty capture, or unreadable capture file; a fake-ADB failure and empty
  capture now exit non-zero instead of reporting `token matches: 0`.

### Commands and results

```bash
.agents/skills/verify-toprep/verify.sh install
.agents/skills/verify-toprep/verify.sh doctor
```

```text
[verify-toprep] installed debug APK on RX8X901H63M
[verify-toprep] device RX8X901H63M: SM-A155M, Android 16 (API 36)
doctor: 9 checks passed; device RX8X901H63M is ready to drive
```

Settings entry and dialog/cancel path through the debug signed-in shell (dialog
evidence only; not auth proof):

```bash
V=.agents/skills/verify-toprep/verify.sh
E=verification/evidence/identity
$V cleanup
$V launch --signed-in
$V wait-text "Routines are coming soon" "Settings"
$V tap-nav "Settings"
$V wait-text "Default rep style" "Weight unit" "Sign out"
$V screenshot "$E/task45-settings-with-sign-out.png"
$V dump "$E/task45-settings-with-sign-out.xml"
$V tap-text "Default rep style"
$V wait-text "Strength" "Endurance"
$V tap-text "Strength"
$V wait-text "Default rep style" "Strength"
$V assert-no-text "Hypertrophy"
$V datastore "$E/task45-datastore-before-dialog"
$V tap-text "Sign out"
$V wait-text "Sign out?" "You'll return to the sign-in screen. Local data on this device will be cleared." "Cancel"
$V screenshot "$E/task45-sign-out-dialog.png"
$V dump "$E/task45-sign-out-dialog.xml"
$V tap-text "Cancel"
$V wait-text "Default rep style" "Strength" "Sign out"
$V assert-no-text "Sign out?"
$V datastore "$E/task45-datastore-after-cancel"
$V screenshot "$E/task45-settings-after-cancel.png"
$V dump "$E/task45-settings-after-cancel.xml"
```

```text
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] ready: signed-in shell showing the Routines placeholder
[verify-toprep] visible: Routines are coming soon Settings
[verify-toprep] tapped 'Settings' at 953,2230
[verify-toprep] visible: Default rep style Weight unit Sign out
[verify-toprep] tapped 'Default rep style' at 211,329
[verify-toprep] visible: Strength Endurance
[verify-toprep] tapped 'Strength' at 119,603
[verify-toprep] visible: Default rep style Strength
[verify-toprep] absent as expected: Hypertrophy
[verify-toprep] settings DataStore copied: verification/evidence/identity/task45-datastore-before-dialog.preferences_pb
default_rep_style
STRENGTH
[verify-toprep] tapped 'Sign out' at 540,844
[verify-toprep] visible: Sign out? You'll return to the sign-in screen. Local data on this device will be cleared. Cancel
[verify-toprep] tapped 'Cancel' at 580,1328
[verify-toprep] visible: Default rep style Strength Sign out
[verify-toprep] absent as expected: Sign out?
[verify-toprep] settings DataStore copied: verification/evidence/identity/task45-datastore-after-cancel.preferences_pb
default_rep_style
STRENGTH
```

Confirm path through the debug signed-in shell (clears local data; the debug
override keeps the shell visible):

```bash
$V tap-text "Sign out"
$V wait-text "Sign out?" "Cancel"
$V tap-text "Sign out"
$V wait-text 10 "Default rep style" "Hypertrophy"
$V assert-no-text "Strength"
$V datastore "$E/task45-datastore-after-confirm"
adb -s RX8X901H63M shell run-as app.toprep ls -l files/datastore
$V screenshot "$E/task45-after-confirm-debug-shell.png"
$V dump "$E/task45-after-confirm-debug-shell.xml"
$V cleanup
```

```text
[verify-toprep] tapped 'Sign out' at 540,844
[verify-toprep] visible: Sign out? Cancel
[verify-toprep] tapped 'Sign out' at 812,1328
[verify-toprep] visible: Default rep style Hypertrophy
[verify-toprep] absent as expected: Strength
verify-toprep: settings DataStore is empty; open the Settings screen first
total 0
-rw------- 1 u0_a457 u0_a457 0 2026-12-25 17:45 toprep_settings.preferences_pb
[verify-toprep] screenshot saved: verification/evidence/identity/task45-after-confirm-debug-shell.png
[verify-toprep] UI dump saved: verification/evidence/identity/task45-after-confirm-debug-shell.xml
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
```

The dialog dump contains only `Sign out?`, the body copy, `Cancel`, and
`Sign out` (separate dialog window). After confirming, the Settings rep style
returned to `Hypertrophy`, `STRENGTH` disappeared, and the settings DataStore
file was present at 0 bytes (all keys cleared); `verify.sh datastore` therefore
exits with `settings DataStore is empty`, the expected cleared state.

### Live sign-out gap

Local `.env`/`local.properties` still lack `GOOGLE_SERVER_CLIENT_ID`,
`PRIVACY_POLICY_URL`, and `TERMS_URL`, so no real signed-in session is available
on the device. The debug `--signed-in` override forces the signed-in shell even
after confirm, so the real return-to-sign-in transition and real offline sign-out
confirmation were **not** verified live in this run. The live run verified the
Settings Sign out entry, M3 dialog copy/buttons, Cancel leaving DataStore
unchanged, and confirming clearing the local settings/rep style. The full flow
(including `deviceId` preservation, sync cancellation, and offline session clear
through `SupabaseAuthRepository`) is covered by Robolectric/Compose tests:

```bash
./gradlew test spotlessCheck
./gradlew :app:testDebugUnitTest --tests 'app.toprep.feature.settings.*' --tests 'app.toprep.feature.auth.SignInScreenTest' --tests 'app.toprep.MainActivityTest'
```

```text
BUILD SUCCESSFUL
```

### Verification skill maintenance (`maintain-verification-skill`)

Outcome: **changed** (feature map updated for sign-out; live coverage partially
blocked by the OAuth prerequisite above).

- Source pass: reviewed `SettingsScreen`, `SettingsViewModel`, `LocalDataCleaner`,
  `SupabaseAuthRepository`, `AuthGate`, and `SignedInShell` against the map.
- Map changes: added `features/sign-out.md`; indexed it in `features/README.md`;
  updated `features/onboarding.md` to point Option A after sign-out at the new
  dialog; updated `features/settings.md` to reference the Sign out feature.
- Harness: no `verify.sh` change needed; the dialog/cancel/confirm steps use the
  existing `tap-text`, `wait-text`, `assert-no-text`, `datastore`, screenshot, and
  dump commands.
- Live pass: Sign out entry, dialog render, and Cancel verified live; confirm
  partially verified (local clear only; real return-to-sign-in and offline
  real-session paths `verified-unreachable` due to missing OAuth config, recorded
  above and owned by Task #50's real sign-in journey).

## Task #46 delete-account Edge Function deployed verification

Recorded on 2026-12-25 (run started `2026-12-25T21:28:08Z`) for Task #46
(`Create delete-account Edge Function with JWT verification`) on branch
`feat/identity-sign-out-account-deletion`.

| Field | Value |
|---|---|
| Project | `devleqglmwmucuyoomfj` (linked `TopRep`, production) |
| Function | `delete-account`, version `1`, status `ACTIVE`, `verify_jwt = true` |
| Deployment | `supabase functions deploy delete-account --use-api --yes` (Docker absent; server-side bundling) |
| Secret | `SERVICE_ROLE_KEY` initially set to the legacy key, exposed once in local CLI tool output during discovery; rotated on 2026-12-25 (`fix(review)` iteration) to the project's new default secret key (`sb_secret_...`, value redacted); legacy `anon`/`service_role` API keys disabled and legacy HS256 JWT signing key revoked; old key now rejected with `401`; temp files removed (see Credential exposure and Key rotation completion below) |
| Migration | `20261225000001_service_role_aggregate_grants.sql`; remote migration list matches local through `20261225000001` |
| Code commits | `fbe58e0` (function), `753a6ca` (service-role grant), `1f06bdd` (initial evidence), `91e0275` (exposure correction), this rotation evidence commit |

### Deployment and migration results

The linked project and authenticated Supabase CLI were already present. The
`supabase secrets set` command below did not print the key value (the key had
been captured silently from CLI JSON into a mode-600 env file); however, the
earlier discovery command exposed the legacy key once in local tool output, as
disclosed below:

```bash
supabase secrets set --env-file /tmp/opencode/task46-verify/service.env --yes
supabase secrets list --output json
```

```text
Confirmed by --yes: Set 1 secret on project TopRep (devleqglmwmucuyoomfj) · production
{"project_ref":"devleqglmwmucuyoomfj","count":1,"message":"Finished supabase secrets set.",...}
secret names: ['SERVICE_ROLE_KEY']
SERVICE_ROLE_KEY present: True
```

Function deployment (Docker is not installed locally, so server-side bundling
was used):

```bash
supabase functions deploy delete-account --use-api --yes
supabase functions list --output json
```

```text
Uploading asset (delete-account): supabase/functions/delete-account/deno.json
Uploading asset (delete-account): supabase/functions/delete-account/index.ts
{"project_ref":"devleqglmwmucuyoomfj","functions":["delete-account"],"message":"Deployed Functions.",...}
name: delete-account, status: ACTIVE, version: 1, verify_jwt: true
```

Forward migration approved for the missing service-role table grants:

```bash
supabase db push --remote --dry-run
supabase db push --remote --yes
supabase migration list --remote
```

```text
Would push these migrations:
 • 20261225000001_service_role_aggregate_grants.sql
Applying migration 20261225000001_service_role_aggregate_grants.sql...
Finished supabase db push.
Local            | Remote           | Time (UTC)
`20261225000001` | `20261225000001` | `2026-12-25 00:00:01`
```

Remote grant check after migration (read-only `supabase db query --remote
--read-only`):

```text
table               relacl contains                 select  delete  insert  update  bypassrls
custom_exercises    service_role=rdDxtm/postgres    true    true    false   false   true
routines            service_role=rdDxtm/postgres    true    true    false   false   true
sessions            service_role=rdDxtm/postgres    true    true    false   false   true
```

Before this migration, `service_role` had `Dxtm` only and PostgREST rejected
row deletes with `403` / SQLSTATE `42501 permission denied for table
custom_exercises`; after it, the least-privilege `SELECT, DELETE` grants are in
place.

### Hosted integration run

Method: two ephemeral test users (target and control) were created through the
Auth Admin API. Their rows were seeded through the authenticated `sync_apply`
RPC using each user's own JWT (so seeding did not need extra table grants).
Storage objects were uploaded under `<userId>/` in `exercise-media`: the target
got 102 objects (101 nested under `pagination/` plus 1 root object, forcing
storage listing page advance at 100 and a second delete batch) and the control
got 1 object. The deployed function was invoked with no JWT, an invalid JWT,
and the target's valid JWT. During this hosted run, the service-role key and
user JWTs were loaded from a mode-600 temp env file/process memory and were not
printed by the verification script; the earlier one-time discovery exposure of
the service-role key is disclosed separately below.

```text
verification run started: 2026-12-25T21:28:08+00:00
project: devleqglmwmucuyoomfj (linked TopRep)
created test users: target=904835d4-80db-436c-ad02-5c08c5679aac control=ea5081ab-286f-424e-a843-beb8f502c765
password grant sign-in apikey mode: publishable
password grant sign-in apikey mode: publishable
seeded rows: target=1 per table, control=1 per table
uploaded storage objects: target=102 (101 nested + 1 root), control=1
precheck: target rows=3 storage=102 auth=200; control rows=3 storage=1 auth=200
missing JWT: status=401 body={"code":"UNAUTHORIZED_NO_AUTH_HEADER","message":"Missing authorization header"}
missing JWT zero-deletion check: target intact, control intact
invalid JWT: status=401 body={"code":"UNAUTHORIZED_INVALID_JWT_FORMAT","message":"Invalid JWT"}
invalid JWT zero-deletion check: target intact, control intact
valid target JWT: status=200 body={"status":"deleted"}
postcheck: target rows=0 storage=0 auth=404 (present before); control rows=3 storage=1 auth=200
hosted deletion verification: PASS
cleanup complete: yes
```

- Valid target JWT returned `200 {"status":"deleted"}`. Target rows were gone
  from `custom_exercises`, `routines`, and `sessions` (`0` each); all 102 target
  storage objects were gone (`0`), exercising nested-folder recursion, the
  second 100-item list page, and the second delete batch; the target auth user
  returned `404` after deletion.
- Control user data was untouched: `3` rows (`1` per table), `1` storage
  object, auth status `200`.
- Missing and invalid JWTs returned `401`; both target and control rows,
  storage, and auth users remained intact (zero deletions). With
  `verify_jwt = true`, the Supabase Edge gateway rejects these requests before
  function invocation; the function's own 401 path is covered by the Deno unit
  tests, and the successful valid-token run exercised its Supabase Auth
  `/auth/v1/user` verification.
- The hosted verification script did not print the service-role key or target
  JWT, and neither appeared in function response bodies. The separate earlier
  discovery exposure is disclosed below.

### Cleanup

The script removed storage objects, rows, and both auth users in a `finally`
block and verified each test user returned `404` with `0` rows and `0` storage
objects. A final read-only remote query confirmed:

```text
remaining_task46_users = 0
```

No real user data or pre-existing accounts were touched.

### Credential exposure disclosure and temp-file cleanup

During credential discovery for this task, `supabase projects api-keys --output
json` (without `--reveal`) printed the full legacy `service_role` API key in
local CLI/tool output once. That key was the live active legacy `service_role`
credential for the linked production project, not a non-live or unused key:

```text
legacy service_role entries: 1
type: legacy   description: Legacy service_role API key   key_length: 219
jwt role claim: service_role   jwt ref claim: devleqglmwmucuyoomfj
live REST probe status: 200
```

The same `service_role` entry from that command was captured silently into
`/tmp/opencode/task46-verify/service.env` and set as the function's
`SERVICE_ROLE_KEY` secret, so the value exposed once in local tool output is the
live production admin credential configured on the function. The value is
redacted from this evidence and was not committed to the repository.

Resolution: on 2026-12-25 the user approved rotation. The exposed legacy key
has been retired — legacy `anon`/`service_role` API keys were disabled, the
legacy HS256 JWT signing key was revoked, and `SERVICE_ROLE_KEY` was updated to
the project's existing new `default` secret key (`sb_secret_...`, value
redacted). The retired key now returns `401` on REST and Admin probes; see
[Key rotation completion](#key-rotation-completion-2026-12-25) below.

Temp-file cleanup: temporary credential/output files
`/tmp/opencode/task46-verify/service.env`, `api-keys.json`, and `api-keys.err`
(plus `secrets-set.out` and `secrets-list.json`) were deleted immediately after
use. The remaining non-secret verification script, result file, and
`__pycache__` were later deleted along with the directory. The rotation step
also used a mode-600 `/tmp/opencode/task46-rotate/service.env` (deleted
immediately after `supabase secrets set`), a `secrets-set.out`/`secrets-list`
JSON (deleted immediately), and a non-secret verification script/result under
`/tmp/opencode/task46-rotate` (removed after the run). Final checks:

```bash
if [ -e /tmp/opencode/task46-verify ]; then echo present; else echo absent; fi
if [ -e /tmp/opencode/task46-rotate ]; then echo present; else echo absent; fi
find /tmp/opencode -maxdepth 2 -iname '*task46*' -print
```

```text
absent
absent
```

`find` printed no matching paths. `npm run check:secrets` reported no leaks
after this evidence update.

### Key rotation completion (2026-12-25)

Rotation was performed with the authenticated Supabase CLI/Management API
session; the CLI personal access token and key values were read in memory and
never printed. Deployment stayed at `delete-account` version `1` (`ACTIVE`); no
redeploy was needed because the function reads `SERVICE_ROLE_KEY` at runtime.

Aggregate table migration and previous function evidence remain valid. The
legacy key exposure is now remediated:

1. **Updated the function secret** to the project's `default` new secret key
   (`sb_secret_...`; value redacted). `supabase secrets set --env-file
   /tmp/opencode/task46-rotate/service.env --yes` returned `Set 1 secret`, and
   `supabase secrets list --output json` showed `SERVICE_ROLE_KEY` present. The
   temp env file and command outputs were deleted immediately; no secret was
   printed or committed.
2. **Disabled legacy API keys** through the Management API:
   - `GET /v1/projects/devleqglmwmucuyoomfj/api-keys/legacy` → `200`, `enabled=True`
   - `PUT /v1/projects/devleqglmwmucuyoomfj/api-keys/legacy?enabled=false` → `200`, `enabled=False`
   - `GET` after → `200`, `enabled=False`
   - This deactivates both legacy `anon` and legacy `service_role` keys together
     (Supabase couples them). The project's publishable key was unchanged and
     remains active; the app already reads `SUPABASE_PUBLISHABLE_KEY` from local
     `.env`/environment and `app/build.gradle.kts`, so no repo/config update was
     required. Existing historical verification notes that mention the old anon
     key are dated historical context, not active config.
3. **Revoked the legacy HS256 JWT signing key** (so the leaked JWT is not
   accepted even when paired with a publishable `apikey`):
   - Signing keys before: HS256 status `previously_used`; ES256 status `in_use`
   - `PATCH /v1/projects/devleqglmwmucuyoomfj/config/auth/signing-keys/a841492e-2eb4-4b7c-b412-4d579cd1ff2b`
     with body `{"status":"revoked"}` → `200`; HS256 status `revoked`
   - Signing keys after: HS256 status `revoked`; ES256 status `in_use`
4. **Confirmed old key rejection** (REST/Admin probes, statuses only):
   - old legacy `service_role` key as `apikey` + `Authorization` → REST `401`, Admin `401`
   - old legacy `service_role` JWT with publishable `apikey` → REST `401`, Admin `401`
   - old legacy `anon` key → REST `401`
   - new default secret key sent on `apikey` only → REST `200`, Admin `404`
     (authenticated; probe id does not exist), Storage `200`
5. **Re-ran hosted verification with the new secret key and retired legacy
   key** (same test design, new ephemeral users):

```text
verification run started: 2026-12-25T21:49:30+00:00
project: devleqglmwmucuyoomfj (linked TopRep); service key source: new default secret key (apikey header)
created test users: target=91d1e041-b2b2-4129-ac4c-0762b435c20f control=5b35f494-6763-41b4-88f8-735a223da600
seeded rows: target=1 per table, control=1 per table
uploaded storage objects: target=102 (101 nested + 1 root), control=1
precheck: target rows=3 storage=102 auth=200; control rows=3 storage=1 auth=200
missing JWT: status=401 body={"code":"UNAUTHORIZED_NO_AUTH_HEADER","message":"Missing authorization header"}
missing JWT zero-deletion check: target intact, control intact
invalid JWT: status=401 body={"code":"UNAUTHORIZED_INVALID_JWT_FORMAT","message":"Invalid JWT"}
invalid JWT zero-deletion check: target intact, control intact
valid target JWT: status=200 body={"status":"deleted"}
postcheck: target rows=0 storage=0 auth=404 (present before); control rows=3 storage=1 auth=200
hosted deletion verification: PASS
cleanup complete: yes
```

The re-run confirmed the deployed function reads the updated secret: target
rows (`0` across all three tables), storage (`0` from `102`, including
pagination/batch split), and auth user (`404`) were deleted; control data
remained (`3` rows, `1` storage object, auth `200`); missing/invalid JWTs
returned `401` with zero deletions. Cleanup removed both test users and their
data (`remaining_task46_users = 0`).

## Task #47 account deletion client flow and Settings delete UI run

Recorded on 2026-12-25 for Task #47 (`Add account deletion client flow and
Settings delete UI`) on branch `feat/identity-sign-out-account-deletion`.

| Field | Value |
|---|---|
| Device | Samsung SM-A155M (physical phone, serial `RX8X901H63M`) |
| Android / API | Android 16 / API 36 |
| Package | `app.toprep` (debug, debuggable) |
| Version | `0.1.0` (`versionCode` 1) |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| APK SHA-256 | `75abde33903bd05271f8c3dcae3006c073df9bd295aaac5fe2fbdc67be2bac81` |

### Review fix round 1

- Added `verify.sh launch --restored` for stored-session relaunch and pointed
  the session/onboarding/settings/app-shell recipes at it; plain `launch`
  remains the signed-out entry check and the docs state that distinction.
- Journey defaults now use per-run timestamped subdirectories and manual proof
  paths in the feature files avoid the tracked historical
  `sign-in-01-launch.*` artifacts.
- Extracted `sign_in_to_shell` and `force_stop_and_confirm_dead` shared helpers
  for both journeys.
- Made `assert-no-token-logs` fail closed on logcat capture failure, missing or
  empty capture, or unreadable capture file; a fake-ADB failure and empty
  capture now exit non-zero instead of reporting `token matches: 0`.

### Commands and results

```bash
.agents/skills/verify-toprep/verify.sh install
.agents/skills/verify-toprep/verify.sh doctor
```

```text
[verify-toprep] installed debug APK on RX8X901H63M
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

Settings entry, destructive dialog, and Cancel leaving DataStore untouched
through the debug signed-in shell (dialog evidence only; not auth proof):

```bash
V=.agents/skills/verify-toprep/verify.sh
E=verification/evidence/identity
$V cleanup
$V launch --signed-in
$V tap-nav "Settings"
$V wait-text "Default rep style" "Hypertrophy" "Weight unit" "kg" "Sign out" "Delete account"
$V screenshot "$E/task47-settings-with-delete-account.png"
$V dump "$E/task47-settings-with-delete-account.xml"
$V tap-text "Default rep style"
$V wait-text "Strength" "Endurance"
$V tap-text "Strength"
$V wait-text "Default rep style" "Strength"
$V assert-no-text "Hypertrophy"
$V datastore "$E/task47-datastore-before-dialog"
$V tap-text "Delete account"
$V wait-text "Delete account?" "This permanently deletes your account and all your workout data. This can't be undone." "Cancel"
$V screenshot "$E/task47-delete-account-dialog.png"
$V dump "$E/task47-delete-account-dialog.xml"
$V tap-text "Cancel"
$V assert-no-text "Delete account?"
$V wait-text "Default rep style" "Strength" "Delete account"
$V screenshot "$E/task47-settings-after-dialog-cancel.png"
$V dump "$E/task47-settings-after-dialog-cancel.xml"
$V datastore "$E/task47-datastore-after-cancel"
```

```text
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cold-launching app.toprep/.MainActivity (signed-in override: 1)
[verify-toprep] ready: signed-in shell showing the Routines placeholder
[verify-toprep] tapped 'Settings' at 953,2230
[verify-toprep] visible: Default rep style Hypertrophy Weight unit kg Sign out Delete account
[verify-toprep] screenshot saved: verification/evidence/identity/task47-settings-with-delete-account.png
[verify-toprep] UI dump saved: verification/evidence/identity/task47-settings-with-delete-account.xml
[verify-toprep] tapped 'Default rep style' at 211,329
[verify-toprep] visible: Strength Endurance
[verify-toprep] tapped 'Strength' at 119,603
[verify-toprep] visible: Default rep style Strength
[verify-toprep] absent as expected: Hypertrophy
[verify-toprep] settings DataStore copied: verification/evidence/identity/task47-datastore-before-dialog.preferences_pb
default_rep_style
STRENGTH
[verify-toprep] tapped 'Delete account' at 540,1047
[verify-toprep] visible: Delete account? This permanently deletes your account and all your workout data. This can't be undone. Cancel
[verify-toprep] screenshot saved: verification/evidence/identity/task47-delete-account-dialog.png
[verify-toprep] UI dump saved: verification/evidence/identity/task47-delete-account-dialog.xml
[verify-toprep] tapped 'Cancel' at 456,1328
[verify-toprep] absent as expected: Delete account?
[verify-toprep] visible: Default rep style Strength Delete account
[verify-toprep] screenshot saved: verification/evidence/identity/task47-settings-after-dialog-cancel.png
[verify-toprep] UI dump saved: verification/evidence/identity/task47-settings-after-dialog-cancel.xml
[verify-toprep] settings DataStore copied: verification/evidence/identity/task47-datastore-after-cancel.preferences_pb
default_rep_style
STRENGTH
```

Offline-disabled control and clear message:

```bash
ADB=/home/pedro/Android/Sdk/platform-tools/adb
$ADB -s RX8X901H63M shell cmd connectivity airplane-mode enable
$V wait-text 20 "Connect to the internet to delete your account." "Delete account"
$V screenshot "$E/task47-delete-account-offline.png"
$V dump "$E/task47-delete-account-offline.xml"
$V tap-text "Delete account"
$V assert-no-text "Delete account?"
```

```text
[verify-toprep] visible: Connect to the internet to delete your account. Delete account
[verify-toprep] screenshot saved: verification/evidence/identity/task47-delete-account-offline.png
[verify-toprep] UI dump saved: verification/evidence/identity/task47-delete-account-offline.xml
[verify-toprep] tapped 'Delete account' at 540,1135
[verify-toprep] absent as expected: Delete account?
```

The offline dump's clickable parent node for `Delete account` is
`enabled="false"` (bounds `[45,1068][1035,1203]`), so the control is visibly
disabled and tapping it opens no dialog.

Confirm failure path (debug signed-in shell has no Supabase session, so the
repository rejects as not signed in before network; local data remains):

```bash
$ADB -s RX8X901H63M shell cmd connectivity airplane-mode disable
$ADB -s RX8X901H63M shell am force-stop app.toprep
$V launch --signed-in
$V tap-nav "Settings"
$V wait-text "Default rep style" "Strength" "Delete account"
$V tap-text "Delete account"
$V wait-text "Delete account?" "Cancel"
$V tap-text "Delete account"
$V wait-text "Couldn't delete your account. Try again." "Delete account"
$V screenshot "$E/task47-delete-account-failure.png"
$V dump "$E/task47-delete-account-failure.xml"
$V datastore "$E/task47-datastore-after-failure"
$V cleanup
```

```text
[verify-toprep] cold-launching app.toprep/.MainActivity (signed-in override: 1)
[verify-toprep] ready: signed-in shell showing the Routines placeholder
[verify-toprep] tapped 'Settings' at 953,2230
[verify-toprep] visible: Default rep style Strength Delete account
[verify-toprep] tapped 'Delete account' at 540,1047
[verify-toprep] visible: Delete account? Cancel
[verify-toprep] tapped 'Delete account' at 750,1328
[verify-toprep] visible: Couldn't delete your account. Try again. Delete account
[verify-toprep] screenshot saved: verification/evidence/identity/task47-delete-account-failure.png
[verify-toprep] UI dump saved: verification/evidence/identity/task47-delete-account-failure.xml
[verify-toprep] settings DataStore copied: verification/evidence/identity/task47-datastore-after-failure.preferences_pb
default_rep_style
STRENGTH
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
```

Cancel and failure both kept `default_rep_style = STRENGTH`; the failure state
shows the error copy and leaves the Settings rep style intact (the debug
override has no real session, so no server deletion occurred).

### Live account-deletion gap

Local `.env`/`local.properties` still lack `GOOGLE_SERVER_CLIENT_ID`,
`PRIVACY_POLICY_URL`, and `TERMS_URL`, so no real Google-signed-in session is
available on the device. The real JWT-authenticated `delete-account` call,
successful local clear, and return to the sign-in screen were **not** verified
live in this run; the debug `--signed-in` override keeps the shell visible even
after a session clear and has no Supabase session, so it cannot prove the real
success path. The hosted Edge Function deletion contract itself was verified in
Task #46. The client JWT/header, 401/403/network/500 mapping, no-token/offline
rejection, success clear/session order, and Compose/ViewModel flows are covered
by unit/Robolectric/Compose tests:

```bash
./gradlew test spotlessCheck
./gradlew :app:testDebugUnitTest --tests 'app.toprep.data.remote.auth.AccountDeletionRepositoryTest' --tests 'app.toprep.feature.settings.*'
npm run check:task
```

```text
BUILD SUCCESSFUL
check-coverage: changed lines 97.1% (304/313), domain/sync branches 97.7%, data branches 100.0%
```

### Verification skill maintenance (`maintain-verification-skill`)

Outcome: **changed** (feature map updated for delete account; live coverage
partially blocked by the OAuth prerequisite above).

- Source pass: reviewed `AccountDeletionRepository`,
  `SupabaseAccountDeletionRepository`, `AccountDeletionCoordinator`,
  `SettingsScreen`, `SettingsViewModel`, `SupabaseClientProvider`, and the
  deployed `delete-account` README contract against the map.
- Map changes: added `features/delete-account.md` with the four-section feature
  contract; indexed it in `features/README.md`; updated `features/settings.md`
  to list the destructive `Delete account` entry and cross-link the new file.
- Harness: no `verify.sh` change needed; entry, dialog, cancel, offline-disabled,
  failure, and real-success steps use the existing `tap-text`, `wait-text`,
  `assert-no-text`, `datastore`, screenshot, dump, and cleanup commands plus
  `adb shell cmd connectivity airplane-mode`.
- Live pass: entry, dialog copy, Cancel, offline disabled state/message, and
  confirm failure with intact DataStore verified live; real server deletion and
  return-to-sign-in are `verified-unreachable` due to missing OAuth config and
  owned by Task #50's live sign-in journey.

## Task #49 verification skill audit and real-auth harness update

Recorded on 2026-12-26 for Task #49 (`Update verify-toprep for real auth and
remove debug signed-in bypass`) on branch `feat/identity-verification-evidence`
(base `dd310d4`).

### Debug bypass removal

- Removed the debug intent extra `app.toprep.verification.SIGNED_IN` and the
  `SIGNED_IN` override path from `MainActivity`; the activity now renders only
  the application `authState` observed from `AuthSessionCoordinator`.
- Removed `verify.sh launch --signed-in` and all `--signed-in`/debug-extra
  references from the harness, `SKILL.md`, `features/README.md`, and every
  feature file. `verify.sh launch` waits for the stable signed-out sign-in
  screen (`Continue with Google` plus the purpose line).
- Repurposed `MainActivityTest`'s removed-bypass test as
  `signedInShowsRoutinesAndSettingsEntry`, which launches with normal
  `AuthState.SignedIn` state; the earlier debug-extra Robolectric test was
  deleted with the feature. All app tests still pass.

### `maintain-verification-skill` audit

Outcome: **changed** (skill, harness, and feature map updated for real auth,
session evidence, and removal of the debug bypass; full interactive real-account
sign-in live pass remains owned by Task #50).

- **Index hygiene:** `features/README.md` now indexes 8 feature files matching
  the directory: `app-shell`, `sign-in`, `onboarding`, `session`, `navigation`,
  `settings`, `sign-out`, `delete-account`. Every file keeps the four H2
  sections (`Sub-features`, `How to get to it (user POV)`, `Driving it with
  verify-toprep`, `Gotchas`).
- **Source pass:** reviewed `MainActivity`, `TopRepApplication`, `AuthGate`,
  `TopRepApp`, `SignInScreen`/`AuthViewModel`, `OnboardingScreen`/ViewModel,
  `SupabaseAuthRepository`, `SupabaseAuthSessionBackend`,
  `SupabaseClientProvider`, `CredentialManagerGoogleTokenGateway`,
  `AuthSessionCoordinator`, `LocalDataCleaner`, `SettingsScreen`/ViewModel,
  `SettingsRepository`, `AccountDeletionCoordinator`,
  `SupabaseAccountDeletionRepository`, and the resettable database provider
  against the map. Confirmed the auth gate branches (`Loading`/`SignedOut`/
  `SignedIn(isNewUser)`), sign-in error copy, session persistence/offline
  semantics, sign-out clearing, and delete-account offline gating match the
  feature files; no product gaps found.
- **Map changes:** added `features/session.md` for session restore, offline
  use, server-rejected refresh notice, cleared-session behavior, and token-free
  session evidence; updated `app-shell`, `sign-in`, `onboarding`, `navigation`,
  `settings`, `sign-out`, and `delete-account` for real-auth-only entry points,
  token-free session evidence, logcat token checks, and removal of stale
  debug-bypass instructions.
- **Harness changes:** added `session-state`, `assert-no-token-logs`,
  `wait-any-text`, and `journey sign-in`; `journey settings` now signs in
  through the real Google flow instead of a debug override; removed the
  `--signed-in` option and debug extra; plain `launch` waits for both stable
  signed-out sign-in texts, and `launch --restored` cold-launches a stored
  session and waits for the signed-in shell. Both journeys share the
  `sign_in_to_shell` and `force_stop_and_confirm_dead` helpers, and default to
  fresh timestamped run subdirectories (`identity/sign-in-run-<UTC>` and
  `foundation/settings-run-<UTC>`) so tracked historical artifacts are never
  overwritten. `session-state` reads the SDK shared-preferences session file
  and emits only presence, user id, redacted token flags, and expires_at;
  `assert-no-token-logs` scans logcat for JWT-like strings and token key names,
  emits only counts/categories, and fails closed when logcat capture fails,
  reads nothing, or is empty instead of reporting a false clean pass.
- **Live pass (smoke):** on the connected Samsung SM-A155M (serial
  `RX8X901H63M`, Android 16/API 36), updated debug APK installed and doctor
  passed 9/9; `launch --signed-in` is rejected with `usage: verify.sh launch`;
  cleanup + launch reached the signed-out sign-in screen with the new stable
  wait; bottom-navigation labels were absent; `session-state` reported
  `supabase session present: false`; `assert-no-token-logs` scanned the logcat
  buffer and reported 0 matches; screenshot/dump saved to host scratch; cleanup
  left host evidence untouched.
- **Harness helper checks:** a synthetic non-secret shared-preferences session
  fixture produced
  `supabase session present: true` / `user id` / `access_token: present
  (redacted)` / `refresh_token: present (redacted)` / `expires_at: present`
  with no token text in the output; injecting a non-secret token key marker
  into logcat made `assert-no-token-logs` exit non-zero with counts/categories
  only, and a clean buffer returned 0 matches. Both device scratch fixtures
  were removed by cleanup.
- **Live gap:** the full interactive `journey sign-in`/`journey settings`
  real-account flow (completing the Google account chooser, onboarding, session
  restore, and logcat check end to end) was not run in this task because it
  requires interactive Google account selection on the device; local config now
  has the OAuth keys, and Task #50 owns the final live sign-in journey evidence.
  The signed-out launch, sign-in screen render, and harness helpers above were
  verified live. Historical `shell-routines-debug`, `task41-signed-in-shell-debug`,
  and debug-shell-backed Task #45/#47 artifacts predate the bypass removal and
  are not auth proof.

### Review fix round 1

- Added `verify.sh launch --restored` for stored-session relaunch and pointed
  the session/onboarding/settings/app-shell recipes at it; plain `launch`
  remains the signed-out entry check and the docs state that distinction.
- Journey defaults now use per-run timestamped subdirectories and manual proof
  paths in the feature files avoid the tracked historical
  `sign-in-01-launch.*` artifacts.
- Extracted `sign_in_to_shell` and `force_stop_and_confirm_dead` shared helpers
  for both journeys.
- Made `assert-no-token-logs` fail closed on logcat capture failure, missing or
  empty capture, or unreadable capture file; a fake-ADB failure and empty
  capture now exit non-zero instead of reporting `token matches: 0`.

### Commands and results

```bash
./gradlew test spotlessCheck --console=plain
```

```text
BUILD SUCCESSFUL in 1m 25s
```

```bash
npm run check:task
```

```text
floor-guard: clean
check-coverage: changed lines 100.0% (1/1), domain/sync branches 97.7%
```

```bash
V=.agents/skills/verify-toprep/verify.sh
$V help
$V install
$V doctor
$V cleanup
$V launch
$V wait-text "TopRep" "Sign in with Google to keep your lifts and progress in sync across devices." "Continue with Google" "Privacy Policy" "Terms"
$V assert-no-text "Routines are coming soon"
$V assert-no-text "Settings"
$V session-state /tmp/opencode/task49-smoke/session-state.txt
$V assert-no-token-logs /tmp/opencode/task49-smoke/logcat-token-check.txt
$V screenshot /tmp/opencode/task49-smoke/launch.png
$V dump /tmp/opencode/task49-smoke/launch.xml
$V cleanup
```

```text
[verify-toprep] installed debug APK on RX8X901H63M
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
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cleanup leaves host evidence under verification/evidence/ untouched
[verify-toprep] cold-launching app.toprep/.MainActivity
[verify-toprep] ready: signed-out entry showing the sign-in screen
[verify-toprep] visible: TopRep Sign in with Google to keep your lifts and progress in sync across devices. Continue with Google Privacy Policy Terms
[verify-toprep] absent as expected: Routines are coming soon
[verify-toprep] absent as expected: Settings
[verify-toprep] session state saved: /tmp/opencode/task49-smoke/session-state.txt
supabase session present: false
[verify-toprep] logcat token check saved: /tmp/opencode/task49-smoke/logcat-token-check.txt
logcat lines scanned: 8753
token matches: 0
[verify-toprep] screenshot saved: /tmp/opencode/task49-smoke/launch.png
[verify-toprep] UI dump saved: /tmp/opencode/task49-smoke/launch.xml
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cleanup leaves host evidence under verification/evidence/ untouched
```

## Task #50 live real-Google sign-in journey run

Captured on 2026-12-26 for Task #50 (`Run verify-toprep sign-in journey with
live device evidence`) on branch `feat/identity-verification-evidence` at base
commit `533d509`, using the local `.env` OAuth/Supabase configuration and a real
Google account on the physical phone. All device-backed acceptance checks for
this task ran live; no device prerequisite was missing.

| Field | Value |
|---|---|
| Device | Samsung SM-A155M (physical phone, serial `RX8X901H63M`) |
| Android / API | Android 16 / API 36 |
| Package | `app.toprep` (debug, debuggable) |
| Version | `0.1.0` (`versionCode` 1) |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| APK SHA-256 | `f08eb45e32445b75322e6088f0da31fae44f6c8ec92463f3ae37e3ee2d4c6270` |
| Evidence directory | `verification/evidence/identity/sign-in-run-20261226T144328Z/` |

Features exercised live: `shell-signed-out`, `shell-onboarding`,
`shell-signed-in`, `sign-in-render`, `sign-in-google`,
`sign-in-policy-links`, `onboarding-render`, `onboarding-continue`,
`onboarding-skip`, `onboarding-reset`, `session-restore`, `session-offline`,
`session-cleared`, `session-evidence`, `settings-open`,
`settings-select-rep-style`, `settings-weight-unit`,
`settings-destructive-actions`, `sign-out-entry`, `sign-out-cancel`,
`sign-out-confirm`.

### Commands and results

Run from the repo root on the connected device:

```bash
.agents/skills/verify-toprep/verify.sh install
.agents/skills/verify-toprep/verify.sh doctor
```

```text
BUILD SUCCESSFUL in 3s
[verify-toprep] installed debug APK on RX8X901H63M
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

Real sign-in journey (`journey sign-in`) cleared app data and logcat, launched
the signed-out entry, tapped `Continue with Google`, opened the Credential
Manager Google account chooser, and waited for the saved Google account to be
selected on the phone. The chooser (`com.android.credentialmanager`) is outside
the app UI, so it was completed with a device tap on the first saved account
(`adb -s RX8X901H63M shell input tap 540 1687`) while the journey waited; the
account email was never copied into evidence. The full captured output is in
`sign-in-run-20261226T144328Z/journey-sign-in.txt`.

```bash
DIR=verification/evidence/identity/sign-in-run-$(date -u +%Y%m%dT%H%M%SZ)
VERIFY_SIGNIN_TIMEOUT=180 .agents/skills/verify-toprep/verify.sh journey sign-in "$DIR"
```

Resolved `DIR`: `verification/evidence/identity/sign-in-run-20261226T144328Z`.
Key output:

```text
[verify-toprep] journey: sign in and reach the app
[verify-toprep] device: SM-A155M, Android 16 (API 36), serial RX8X901H63M
[verify-toprep] app data cleared on RX8X901H63M and logcat cleared
[verify-toprep] PASS signed-out entry: sign-in screen visible with no signed-in destinations
[verify-toprep] tapped 'Continue with Google' at 540,606
[verify-toprep] first sign-in onboarding rendered
[verify-toprep] tapped 'Continue' at 540,1456
[verify-toprep] PASS onboarding complete: signed-in shell reached
[verify-toprep] PASS signed-in shell: Routines placeholder and four bottom-navigation labels visible
supabase session present: true
access_token: present (redacted)
refresh_token: present (redacted)
[verify-toprep] PASS session state: stored Supabase session present with redacted token flags
[verify-toprep] PASS session restore: cold relaunch opened the signed-in shell without the sign-in screen
logcat lines scanned: 28021
token matches: 0
[verify-toprep] PASS logcat token check: no token-like data in app logs
[verify-toprep] journey complete: evidence written to verification/evidence/identity/sign-in-run-20261226T144328Z
```

Session metadata (`sign-in-session-state.txt`) contained the stored user id,
`access_token: present (redacted)`, and `refresh_token: present (redacted)`; it
also printed `expires_at: absent` (see gaps). No token values were printed or
written to host evidence.

Offline existing-session restore (force-stop, network confirmed gone, cold
restart, same session):

```bash
V=.agents/skills/verify-toprep/verify.sh
E=verification/evidence/identity/sign-in-run-20261226T144328Z
ADB=/home/pedro/Android/Sdk/platform-tools/adb
$ADB -s RX8X901H63M shell cmd connectivity airplane-mode enable
# repeated until: Active default network: none
$ADB -s RX8X901H63M shell 'ping -c 1 -W 2 8.8.8.8'
$ADB -s RX8X901H63M shell am force-stop app.toprep
$V launch --restored
$V wait-text "Routines are coming soon" "Routines" "History" "Exercises" "Settings"
$V assert-no-text "Continue with Google"
$V assert-no-text "Choose your rep style"
$V screenshot "$E/session-offline-restored.png"
$V dump "$E/session-offline-restored.xml"
$V session-state "$E/session-offline-state.txt"
$V assert-no-token-logs "$E/session-offline-logcat-token-check.txt"
$ADB -s RX8X901H63M shell cmd connectivity airplane-mode disable
```

```text
Active default network: none
airplane_mode_on=1
connect: Network is unreachable
[verify-toprep] ready: signed-in shell restored from the stored session
[verify-toprep] visible: Routines are coming soon Routines History Exercises Settings
[verify-toprep] absent as expected: Continue with Google
[verify-toprep] absent as expected: Choose your rep style
supabase session present: true
access_token: present (redacted)
refresh_token: present (redacted)
logcat lines scanned: 67580
token matches: 0
airplane_mode_on=0
```

Online sign-out confirmation with a real signed-in session: selected
non-default `Strength`, captured the Settings screen and confirmation dialog,
cancelled once (DataStore unchanged with `default_rep_style` `STRENGTH`), then
confirmed `Sign out`.

```bash
$V session-state "$E/sign-out-session-before.txt"
$V tap-nav "Settings"
$V wait-text "Default rep style" "Weight unit" "Sign out" "Delete account"
$V screenshot "$E/sign-out-01-settings.png"
$V dump "$E/sign-out-01-settings.xml"
$V tap-text "Default rep style"
$V wait-text "Strength" "Endurance"
$V tap-text "Strength"
$V wait-text "Default rep style" "Strength"
$V assert-no-text "Hypertrophy"
$V datastore "$E/sign-out-datastore-before-dialog"
$V tap-text "Sign out"
$V wait-text "Sign out?" "You'll return to the sign-in screen. Local data on this device will be cleared." "Cancel"
$V screenshot "$E/sign-out-02-dialog.png"
$V dump "$E/sign-out-02-dialog.xml"
$V tap-text "Cancel"
$V wait-text "Default rep style" "Strength" "Sign out"
$V assert-no-text "Sign out?"
$V datastore "$E/sign-out-datastore-after-cancel"
$V tap-text "Sign out"
$V wait-text "Sign out?" "Cancel"
$V screenshot "$E/sign-out-03-dialog-confirm.png"
$V dump "$E/sign-out-03-dialog-confirm.xml"
$V tap-text "Sign out"
$V wait-text 15 "Continue with Google" "Sign in with Google to keep your lifts and progress in sync across devices."
# assert-no-text for Routines are coming soon, Routines, History, Exercises,
# Settings, and Choose your rep style
$V screenshot "$E/sign-out-04-returned-to-sign-in.png"
$V dump "$E/sign-out-04-returned-to-sign-in.xml"
$V session-state "$E/sign-out-session-after.txt"
$V assert-no-token-logs "$E/sign-out-logcat-token-check.txt"
$V datastore "$E/sign-out-datastore-after"
$ADB -s RX8X901H63M shell run-as app.toprep ls -l files/datastore
```

```text
supabase session present: true
[verify-toprep] visible: Default rep style Weight unit Sign out Delete account
default_rep_style
STRENGTH
onboarding_completed
[verify-toprep] visible: Sign out? You'll return to the sign-in screen. Local data on this device will be cleared. Cancel
[verify-toprep] visible: Default rep style Strength Sign out
[verify-toprep] absent as expected: Sign out?
[verify-toprep] visible: Continue with Google Sign in with Google to keep your lifts and progress in sync across devices.
[verify-toprep] absent as expected: Routines are coming soon
[verify-toprep] absent as expected: Routines
[verify-toprep] absent as expected: History
[verify-toprep] absent as expected: Exercises
[verify-toprep] absent as expected: Settings
[verify-toprep] absent as expected: Choose your rep style
supabase session present: false
logcat lines scanned: 102581
token matches: 0
last_signed_in_user_id
&*$833a0a12-ba82-4000-aaf3-405135153734
-rw------- 1 u0_a457 u0_a457 66 2026-12-26 11:47 toprep_settings.preferences_pb
```

Sign-out cleared `default_rep_style` (`STRENGTH`), `onboarding_completed`, all
other user-scoped keys, and the stored Supabase session (`supabase session
present: false`); only `last_signed_in_user_id` remained in the settings
DataStore, matching `SettingsRepository.clearUserScopedData`. The `Sign out`
confirmation returned to the signed-out sign-in screen with all shell
destinations absent. `sign-out-datastore-after` is not empty because of the
retained last-user id; the cleared user keys are the proof.

Option A reset after sign-out: signed in again with real Google (fresh logcat),
saw onboarding again, selected `Strength`, continued to the shell, then
confirmed sign-out while offline:

```bash
$ADB -s RX8X901H63M logcat -c
$V tap-text "Continue with Google"
# complete Credential Manager chooser on the device
$V wait-text 60 "Choose your rep style" "Strength" "Hypertrophy" "Endurance" "Continue"
$V assert-no-text "Routines are coming soon"
$V screenshot "$E/reauth-01-onboarding-after-signout.png"
$V dump "$E/reauth-01-onboarding-after-signout.xml"
$V assert-no-token-logs "$E/reauth-sign-in-logcat-token-check.txt"
$V tap-text "Strength"
$V wait-text "Choose your rep style" "Strength"
$V tap-text "Continue"
$V wait-text 20 "Routines are coming soon" "Routines" "History" "Exercises" "Settings"
$V screenshot "$E/reauth-02-shell.png"
$V dump "$E/reauth-02-shell.xml"
$V session-state "$E/reauth-session-state.txt"
$ADB -s RX8X901H63M shell cmd connectivity airplane-mode enable
# repeated until: Active default network: none; ping: Network is unreachable
$V tap-nav "Settings"
$V wait-text "Default rep style" "Strength" "Weight unit" "kg" "Sign out"
$V screenshot "$E/offline-sign-out-01-settings.png"
$V dump "$E/offline-sign-out-01-settings.xml"
$V datastore "$E/offline-sign-out-datastore-before"
$V tap-text "Sign out"
$V wait-text "Sign out?" "Cancel"
$V tap-text "Sign out"
$V wait-text 15 "Continue with Google" "Sign in with Google to keep your lifts and progress in sync across devices."
$V screenshot "$E/offline-sign-out-02-sign-in.png"
$V dump "$E/offline-sign-out-02-sign-in.xml"
$V session-state "$E/offline-sign-out-session-after.txt"
$V datastore "$E/offline-sign-out-datastore-after"
$V assert-no-token-logs "$E/offline-sign-out-logcat-token-check.txt"
$ADB -s RX8X901H63M shell cmd connectivity airplane-mode disable
```

```text
[verify-toprep] visible: Choose your rep style Strength Hypertrophy Endurance Continue
[verify-toprep] absent as expected: Routines are coming soon
logcat lines scanned: 6920
token matches: 0
[verify-toprep] visible: Routines are coming soon Routines History Exercises Settings
supabase session present: true
Active default network: none
connect: Network is unreachable
[verify-toprep] visible: Default rep style Strength Weight unit kg Sign out
[verify-toprep] visible: Continue with Google Sign in with Google to keep your lifts and progress in sync across devices.
supabase session present: false
last_signed_in_user_id
&*$833a0a12-ba82-4000-aaf3-405135153734
logcat lines scanned: 24376
token matches: 0
airplane_mode_on=0
```

Explicit logcat grep check (values never printed; counts only) on the sign-in
logcat buffers:

```bash
# capture logcat to a temp file; grep -Eic for token/secret patterns; write counts only
grep -Eic 'eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}' "$raw"
grep -Eic '\b(access_token|refresh_token|id_token|provider_token|provider_refresh_token)\b' "$raw"
grep -Eic 'service_role|service-role|SERVICE_ROLE_KEY|sb_secret_' "$raw"
grep -Eic 'ya29\.' "$raw"
```

```text
sign-in-logcat-explicit-grep-check.txt (post-journey buffer):
logcat lines scanned: 105006
jwt-like token lines: 0
token key name lines: 0
service-role key marker lines: 0
google oauth access token marker lines: 0

reauth-sign-in-logcat-explicit-grep-check.txt (fresh post-sign-out sign-in):
logcat lines scanned: 6945
jwt-like token lines: 0
token key name lines: 0
service-role key marker lines: 0
google oauth access token marker lines: 0
```

Host evidence scan for raw JWT/OAuth/secret strings (values never printed)
reported zero matches across the evidence directory. The raw session
shared-preferences file was never copied or printed.

Policy links were also checked while signed out: tapping `Privacy Policy` and
`Terms` each opened a Custom Tab (`com.brave.browser/...CustomTabActivity`)
showing the configured TopRep Privacy Policy and TopRep Terms of Service pages
in `policy-01-privacy.png` and `policy-02-terms.png`, and Back returned to the
signed-out sign-in screen. `wait-text` cannot see browser page text inside
the Custom Tab hierarchy, so the screenshots plus focused Custom Tab activity
are the proof.

Cleanup after the run:

```bash
.agents/skills/verify-toprep/verify.sh cleanup
$ADB -s RX8X901H63M shell run-as app.toprep ls files/datastore
$ADB -s RX8X901H63M shell run-as app.toprep ls shared_prefs
```

```text
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cleanup leaves host evidence under verification/evidence/ untouched
ls: files/datastore: No such file or directory
ls: shared_prefs: No such file or directory
```

Evidence files in `sign-in-run-20261226T144328Z/` remained intact after
cleanup (52 files, 2.1 MB). Device airplane mode was restored to off.

### Gaps and observations

- No device, Play services, local OAuth config, or Supabase/delete-account
  deploy prerequisite was missing in this run; the real Google sign-in and
  onboarding journey completed.
- Error-state branches not induced in this run: cancelled chooser, missing Play
  services, network failure, token-exchange rejection (`sign-in-error`), and a
  server-rejected refresh notice (`session-expired`). These remain covered by
  the repository/UI tests, and the missing-config error path was recorded in the
  Task #40 evidence above.
- `session-state` printed `expires_at: absent` for the stored Supabase session
  metadata while still reporting the session, user id, and redacted
  access/refresh flags; session restore across cold/offline relaunch was proven
  by the shell state and redacted metadata.
- Delete-account success was not driven in this task (destructive; dedicated
  test account); the hosted/backend verification remains the Task #48 record.
- Policy-link content is a browser Custom Tab: verify it by screenshot and
  focused `CustomTabActivity` rather than `wait-text` against the app hierarchy.

### Verification skill maintenance (`maintain-verification-skill`)

Outcome: **changed** (feature map evidence pointers/current-evidence notes
updated for the live real-account run; no harness or product-code changes were
needed because all acceptance paths were drivable with the existing harness and
the recorded commands).

- Updated evidence pointers/current-evidence notes in
  `features/README.md`, `features/sign-in.md`, `features/onboarding.md`,
  `features/session.md`, `features/app-shell.md`, `features/settings.md`,
  `features/sign-out.md`, and `features/delete-account.md`.
- Recorded the Custom Tab `wait-text` limitation in `features/sign-in.md` and
  `SKILL.md` for future policy-link runs.
- No product behavior defects were found during the live run.
