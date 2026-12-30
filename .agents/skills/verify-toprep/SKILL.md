---
name: verify-toprep
description: Prove TopRep's user-facing behavior on a physical Android device with adb and uiautomator — install and launch the debug app, run a read-only doctor check, drive real Google sign-in through onboarding to the signed-in shell, and capture screenshots, UI dumps, logs, DataStore, and token-free session-state evidence. Use when verifying a user-facing change on device, capturing live evidence for a task or checkpoint, or checking app shell, sign-in, onboarding, session, navigation, settings, sign-out, and delete-account behavior.
---

# Verify TopRep on a physical Android device

TopRep's surface is a native Android app (Kotlin + Jetpack Compose, package `app.toprep`).
This skill drives the debuggable debug APK on a connected physical phone through
`adb` and Android's `uiautomator` UI hierarchy: no emulator, no fixed screen
coordinates, no test-only settings endpoints, and no auth bypass. The feature map
lives in [`features/README.md`](features/README.md).

## Launch

From the repo root:

```bash
.agents/skills/verify-toprep/verify.sh install   # ./gradlew :app:assembleDebug + adb install -r
.agents/skills/verify-toprep/verify.sh launch              # signed-out entry
.agents/skills/verify-toprep/verify.sh launch --restored   # restored stored session -> shell
```

`launch` is for the signed-out entry. It cold-starts `app.toprep/.MainActivity`
with `am start -S -W` and waits until the stable signed-out sign-in screen is
visible (`Continue with Google` and the purpose line `TopRep tells you what to
lift next. Continue with Google to keep your lifts and progress in sync across
devices.`), then prints
`ready: signed-out entry showing the sign-in screen`. A screenshot or UI dump
taken before that line is not a usable launch. If a stored session is active,
the app opens the shell instead and plain `launch` times out; use
`launch --restored`.

`launch --restored` cold-launches without clearing data and waits for the
signed-in shell (`Routines are coming soon` plus `Routines`, `History`,
`Exercises`, `Settings`) with the sign-in screen absent, then prints
`ready: signed-in shell restored from the stored session`. It is for verifying
session restore; an unauthenticated device keeps showing the sign-in screen and
timed out, so sign in first or run `journey sign-in`.

Neither launch form clears app data; settings and the Supabase session persist
across launches. Use `verify.sh cleanup` (or a journey's `pm clear` step) when
a fresh signed-out data dir is required. It needs one authorized device (`adb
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

## Real auth and session

The app has no auth bypass. `AuthGate` shows the splash while
`Loading`, `SignInScreen` while `SignedOut`, onboarding while
`SignedIn.isNewUser` is true, and the signed-in shell for returning signed-in
users. Real Google sign-in needs:

- local `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, and `TERMS_URL` values
  in `.env`/environment or `local.properties` (see the repo README), plus
  `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY`;
- Google Play services on the phone and a real Google account for the account
  chooser.

Sessions persist across restarts and stay signed in offline after a successful
sign-in once. The harness never prints or copies access/refresh tokens: it
inspects the SDK shared-preferences session file and writes only metadata
(`supabase session present`, user id, redacted token flags), and scans the
device logcat buffer (all processes since the last clear) for token-like data
without printing matched text.

## Drive

The harness is `.agents/skills/verify-toprep/verify.sh` (executable). All
commands take exact visible text from
`app/src/main/res/values/strings.xml` as stable handles; they never use fixed
coordinates. Run them from the repo root:

```bash
V=.agents/skills/verify-toprep/verify.sh
$V launch [--restored]
$V dump <output.xml>
$V screenshot <output.png>
$V tap-text "<exact text>"
$V tap-nav "<exact bottom-bar label>"
$V back
$V wait-text [seconds] "<text>" ["<text>" ...]
$V wait-any-text [seconds] "<text>" ["<text>" ...]
$V assert-no-text "<text>"
$V datastore <path-prefix>
$V session-state <output.txt>
$V assert-no-token-logs [output.txt]
$V journey sign-in [evidence-dir]
$V journey settings [evidence-dir]
```

`tap-nav` picks the matching label in the bottom 20% of the screen, so a
destination label that also appears as the top app bar title is unambiguous.
`wait-text` polls `uiautomator dump` until every text is visible instead of
sleeping a fixed interval; `wait-any-text` returns when any listed text is
visible. `dump` and `screenshot` save host artifacts. `datastore` copies
`files/datastore/toprep_settings.preferences_pb` through `run-as` plus a
`strings` view. `session-state` reads `shared_prefs/app.toprep_preferences.xml`
and writes only safe metadata (`supabase session present: true|false`, `user
id`, `access_token: present (redacted)`, `refresh_token: present (redacted)`,
`expires_at`), never token values. `assert-no-token-logs` scans the device
logcat buffer (all processes since the last clear) for JWT-like strings and
token key names, writes counts/categories without matched text, and exits
non-zero on a match.

**Sign in and reach the app.** Run `$V journey sign-in` (default evidence dir is
a fresh timestamped subdirectory such as
`verification/evidence/identity/sign-in-run-<UTC timestamp>/`, so tracked
historical artifacts are never overwritten). It clears app data and logcat, cold-launches
to the signed-out sign-in screen, captures it, taps `Continue with Google`,
and waits up to `VERIFY_SIGNIN_TIMEOUT` seconds (default 120) for you to
complete the Google account chooser on the phone. A first-time user sees
onboarding (it captures it and taps `Continue` with the default Hypertrophy
style); a returning user skips onboarding. The journey then captures the signed-in
shell, writes `sign-in-session-state.txt`, asserts the stored Supabase session
and access-token flag are present without printing tokens, force-stops and cold
relaunches to prove session restore, and runs `assert-no-token-logs` into
`sign-in-logcat-token-check.txt`. Screenshots and UI dumps are saved for each
key screen.

`journey settings` runs the same real sign-in flow before checking Settings
defaults, selecting Strength, reading DataStore, force-stopping, and proving
session restore plus settings persistence after relaunch. Its default evidence
dir is a fresh timestamped `verification/evidence/foundation/settings-run-<UTC
timestamp>/`.

See the feature recipes for exact per-feature commands:
[app shell](features/app-shell.md), [sign-in](features/sign-in.md),
[onboarding](features/onboarding.md), [session](features/session.md),
[navigation](features/navigation.md), [settings](features/settings.md),
[sign-out](features/sign-out.md), [delete account](features/delete-account.md).

## Evidence

Evidence goes under `verification/evidence/<module>/` and survives cleanup; the
foundation proof lives in
[`verification/evidence/foundation/`](../../../verification/evidence/foundation/README.md)
and identity proof lives in
[`verification/evidence/identity/`](../../../verification/evidence/identity/README.md).
A proof run must:

- exercise the real user path through the UI, not internal setters or test-only
  endpoints; the signed-in shell is reachable only through real Google sign-in
  or a restored stored session;
- capture the action and the resulting state — a screenshot plus the UI dump XML
  for each key screen, not only the final screen;
- verify side effects alongside what is visible: for settings, read the stored
  value back from the app's DataStore with `verify.sh datastore`; for auth and
  session, write `verify.sh session-state <file>` and run
  `verify.sh assert-no-token-logs <file>`, never printing or copying tokens;
- include the device model, Android/API level, serial, exact commands, and real
  results in the evidence directory's `README.md`; `journey sign-in` writes
  `journey-sign-in.txt` and `journey settings` writes `journey.txt`;
- report an unreachable path with the attempted command and unmet precondition;
  never report an entry point as verified through a different path.

## Cleanup

After every run, including failed iterations:

```bash
.agents/skills/verify-toprep/verify.sh cleanup
```

Cleanup force-stops `app.toprep` (never kills by process name), removes the
device-side dump file `/data/local/tmp/toprep-verify-ui.xml`, and clears
`app.toprep` data, which removes settings DataStore state and the stored
Supabase session so the next launch returns to the sign-in screen. It never
touches host evidence under `verification/evidence/`. Verify the evidence still
exists after cleanup. `journey sign-in` intentionally leaves the signed-in
session in place for follow-up signed-in recipes; run cleanup when the whole
verification run is finished.

## Helpers

The only helper is the executable [`verify.sh`](verify.sh); run
`verify.sh help` for its command list and environment variables. It is bash +
`adb` + `uiautomator` + `python3` (for XML/JSON parsing and redacted session and
log checks) + `strings`.

## Feature map

[`features/README.md`](features/README.md) is the maintained index. Each feature
file uses the same four H2 sections (`Sub-features`,
`How to get to it (user POV)`, `Driving it with verify-toprep`, `Gotchas`) and
starts with preconditions where needed.

## Known limits and gotchas

- Real Google sign-in needs local `GOOGLE_SERVER_CLIENT_ID`,
  `PRIVACY_POLICY_URL`, and `TERMS_URL` values, Play services, and a Google
  account. Without client config, `Continue with Google` shows the
  configuration error with Retry; without Play services or a Google account,
  the mapped error copy is shown. Policy links open only configured HTTPS URLs.
- Google account selection happens outside the app UI; complete it on the
  phone while `journey sign-in`/`journey settings` waits. If it is cancelled,
  the sign-in error with `Retry` appears and the journey times out; rerun after
  dismissing or retrying.
- Policy links open in a browser Custom Tab; its page text is outside the app's
  `uiautomator` hierarchy, so verify the focused `CustomTabActivity` plus a
  screenshot rather than `wait-text` on the policy copy.
- The offline banner appears only when a local pending aggregate exists and
  connectivity is lost. The foundation seed has no user write path, so the
  banner is not mapped or verified here yet.
- Plain `launch` verifies the signed-out entry only; after a successful sign-in
  or restored session use `launch --restored` (or run cleanup first to return
  to the signed-out entry).
- UI copy is English resources; selectors are exact strings. A string rename
  requires updating the feature map and journey.
- `uiautomator dump` can fail during transitions; wait commands retry, so prefer
  `wait-text`/`wait-any-text` over raw `dump` immediately after an action.
- The Settings selector opens a Compose popup window; a dump while the menu is
  open contains only the menu items, not the underlying screen.
- The session store contains live tokens on the device; never copy its raw
  shared-preferences file to host evidence or print it. Only
  `verify.sh session-state` metadata and `verify.sh assert-no-token-logs` counts
  belong in evidence.
- `pm clear` and `cleanup` erase the device's local data and stored session.
  Evidence lives on the host and is unaffected.
- Screenshots reflect the device's current theme (the recorded foundation run
  was dark mode); verification does not switch system theme.
