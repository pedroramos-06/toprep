---
name: verify-toprep
description: Prove TopRep's user-facing behavior on a physical Android device with adb and uiautomator — install and launch the debug app, run a read-only doctor check, drive mapped UI journeys, and capture screenshots, UI dumps, logs, and DataStore evidence. Use when verifying a user-facing change on device, capturing live evidence for a task or checkpoint, or checking app shell, navigation, and settings behavior.
---

# Verify TopRep on a physical Android device

TopRep's surface is a native Android app (Kotlin + Jetpack Compose, package `app.toprep`).
This skill drives the debuggable debug APK on a connected physical phone through
`adb` and Android's `uiautomator` UI hierarchy: no emulator, no fixed screen
coordinates, and no test-only settings endpoints. The feature map lives in
[`features/README.md`](features/README.md).

## Launch

From the repo root:

```bash
.agents/skills/verify-toprep/verify.sh install   # ./gradlew :app:assembleDebug + adb install -r
.agents/skills/verify-toprep/verify.sh launch
```

`launch` cold-starts `app.toprep/.MainActivity` with `am start -S -W` and waits
until the signed-out sign-in screen is visible (`Continue with Google`), then
prints `ready: signed-out entry showing the sign-in screen`. A screenshot or UI
dump taken before that line is not a usable launch.

`verify.sh launch` does not clear app data; settings and the Supabase session
persist across launches. Use `verify.sh cleanup` (or the journey's `pm clear`
step) when a fresh data dir is required. It needs one authorized device (`adb
devices` shows `device`); when more than one is attached, set
`ANDROID_SERIAL=<serial>`. `ADB` overrides the adb binary; otherwise the script
uses `adb` on `PATH`, `ANDROID_HOME` / `ANDROID_SDK_ROOT`, or `sdk.dir` in
`local.properties`.

Teardown is `verify.sh cleanup` (see Cleanup).

## Doctor

Run this first whenever anything looks off. It is read-only and changes no app
state:

```bash
.agents/skills/verify-toprep/verify.sh doctor
```

It checks:

- `python3` and `strings` are available for hierarchy parsing and DataStore
  inspection;
- exactly one authorized device is online and its API level meets `minSdk 26`;
- `app/build/outputs/apk/debug/app-debug.apk` exists;
- `app.toprep` is installed, debuggable, matches the APK's `versionName` and
  `versionCode`, and `run-as app.toprep` works;
- the launcher activity resolves to `app.toprep/.MainActivity`.

It exits non-zero when any check fails and prints `PASS`/`FAIL` per check, the
device model/Android/API level, and the serial.

## Drive

The harness is `.agents/skills/verify-toprep/verify.sh` (executable). All
commands take exact visible text from `app/src/main/res/values/strings.xml` as
stable handles; they never use fixed coordinates. Run them from the repo root:

```bash
V=.agents/skills/verify-toprep/verify.sh
$V launch [--signed-in]
$V dump <output.xml>
$V screenshot <output.png>
$V tap-text "<exact text>"
$V tap-nav "<exact bottom-bar label>"
$V back
$V wait-text [seconds] "<text>" ["<text>" ...]
$V assert-no-text "<text>"
$V datastore <path-prefix>
$V journey settings [evidence-dir]
```

`tap-nav` picks the matching label in the bottom 20% of the screen, so a
destination label that also appears as the top app bar title is unambiguous.
`wait-text` polls `uiautomator dump` until every text is visible instead of
sleeping a fixed interval. `dump` and `screenshot` save host artifacts and
`datastore` copies `files/datastore/toprep_settings.preferences_pb` through
`run-as` plus a `strings` view.

**Debug signed-in shell.** The real auth gate shows splash while `Loading`,
`SignInScreen` while `SignedOut`, onboarding while `SignedIn.isNewUser` is true,
and the signed-in shell for returning signed-in users. The debug app still
accepts the debug-only boolean intent extra
`app.toprep.verification.SIGNED_IN` (gated by `BuildConfig.DEBUG`; release
ignores it) to render the shell without a Google account. `verify.sh launch
--signed-in` passes it, and the real Hilt graph, Compose UI, and DataStore still
run — only the app-level auth state is overridden to `SignedIn`. This is not an
auth path; #49 removes the extra and this flag. See the feature recipes for
exact commands: [app shell](features/app-shell.md),
[onboarding](features/onboarding.md),
[navigation](features/navigation.md), [settings](features/settings.md).

## Evidence

Evidence goes under `verification/evidence/<module>/` and survives cleanup; the
current foundation proof lives in
[`verification/evidence/foundation/`](../../../verification/evidence/foundation/README.md)
and identity gate proof lives in
[`verification/evidence/identity/`](../../../verification/evidence/identity/README.md).
A proof run must:

- exercise the real user path through the UI, not internal setters or test-only
  endpoints (the debug shell flag only selects the existing shell);
- capture the action and the resulting state — a screenshot plus the UI dump XML
  for each key screen, not only the final screen;
- verify side effects alongside what is visible: for settings, read the stored
  value back from the app's DataStore with `verify.sh datastore`;
- include the device model, Android/API level, serial, exact commands, and real
  results in the evidence directory's `README.md`; `journey settings` also writes
  its own `journey.txt`;
- report an unreachable path with the attempted command and unmet precondition;
  never report an entry point as verified through a different path.

## Cleanup

After every run, including failed iterations:

```bash
.agents/skills/verify-toprep/verify.sh cleanup
```

Cleanup force-stops `app.toprep` (never kills by process name), removes the
device-side dump file `/data/local/tmp/toprep-verify-ui.xml`, and clears
`app.toprep` data so settings return to defaults. It never touches host
evidence under `verification/evidence/`. Verify the evidence still exists after
cleanup.

## Helpers

The only helper is the executable [`verify.sh`](verify.sh); run
`verify.sh help` for its command list and environment variables. It is bash +
`adb` + `uiautomator` + `python3` (for XML regex parsing) + `strings`.

## Feature map

[`features/README.md`](features/README.md) is the maintained index. Each feature
file uses the same four H2 sections (`Sub-features`,
`How to get to it (user POV)`, `Driving it with verify-toprep`, `Gotchas`) and
starts with preconditions where needed.

## Known limits and gotchas

- Real Google sign-in, policy link Custom Tabs, and signed-in state through the
  real auth path need local `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, and
  `TERMS_URL` values plus Play services and a Google account. Without them,
  signed-out launch still shows the sign-in screen and tapping `Continue with
  Google` shows the configuration error with Retry.
- The signed-in shell and Settings are reachable through real sign-in once
  Google sign-in succeeds; until then debug verification can open the shell with
  `--signed-in` (removed in #49).
- The offline banner appears only when a local pending aggregate exists and
  connectivity is lost. The foundation seed has no user write path, so the
  banner is not mapped or verified here yet.
- UI copy is English resources; selectors are exact strings. A string rename
  requires updating the feature map and journey.
- `uiautomator dump` can fail during transitions; wait commands retry, so prefer
  `wait-text` over raw `dump` immediately after an action.
- The Settings selector opens a Compose popup window; a dump while the menu is
  open contains only the menu items, not the underlying screen.
- `pm clear` and `cleanup` erase the device's local data. Evidence lives on the
  host and is unaffected.
- Screenshots reflect the device's current theme (the recorded foundation run
  was dark mode); verification does not switch system theme.
