# App shell

The app shell launches from the system splash into the signed-out entry point
with the TopRep app bar and a sign-in placeholder message, and in debug
verification runs can also render the signed-in shell with its top app bar,
content area, and four-destination bottom bar.

## Sub-features

- `shell-signed-out` launches from splash to the signed-out entry with the app
  name and sign-in message, without bottom navigation.
- `shell-signed-in` opens the signed-in shell (`Routines` placeholder, top app
  bar, four bottom-bar labels) in debug builds through the verification extra.
- `shell-chrome` keeps the app bar title aligned with the selected top-level
  destination.

## How to get to it (user POV)

- Launch TopRep normally from the launcher icon: splash leads to the signed-out
  entry point.
- After the identity module ships, signing in leads to the signed-in shell.
  Until then, debug verification opens the same shell with
  `verify.sh launch --signed-in` (debug builds only).

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on one authorized physical device with a debuggable
  `app.toprep` build matching the local debug APK.
- Commands run from the repo root with `V=.agents/skills/verify-toprep/verify.sh`.

- **Launch signed-out.** Run `$V install` once for a fresh build, then
  `$V launch`. It prints `ready: signed-out entry showing 'Sign in coming soon'`.
- **Capture signed-out proof.** Run
  `$V screenshot verification/evidence/foundation/signed-out-entry.png` and
  `$V dump verification/evidence/foundation/signed-out-entry.xml`. The artifacts
  show the `TopRep` app bar, `Sign in coming soon`, and the Google Sign-In
  message, with no `Routines`/`History`/`Exercises`/`Settings` bottom labels.
- **Open the debug signed-in shell.** Run `$V launch --signed-in`. It prints
  `ready: signed-in shell showing the Routines placeholder` after
  `Routines are coming soon` is visible.
- **Confirm shell chrome.** Run
  `$V wait-text "Routines are coming soon" "Routines" "History" "Exercises" "Settings"`.
  The Routines placeholder and all four bottom-bar labels are visible, and the
  top app bar title reads `Routines`.
- **Capture shell proof.** Run `$V screenshot verification/evidence/foundation/shell-routines.png`
  and `$V dump verification/evidence/foundation/shell-routines.xml`.

## Gotchas

- Without `--signed-in`, the debug app always shows the signed-out entry; the
  signed-in shell has no user-facing sign-in path until the identity module
  lands.
- The `app.toprep.verification.SIGNED_IN` extra is gated by `BuildConfig.DEBUG`
  and release builds ignore it. Do not cite it as auth verification, and remove
  it when real sign-in is implemented.
- `verify.sh launch` cold-launches (`am start -S`) and preserves app data. Run
  `verify.sh cleanup` first when defaults are required.
- Splash is the system `SplashScreen`; `wait-text` waits for the entry content
  instead of screenshotting early frames.
- The offline banner needs both connectivity loss and a pending local aggregate;
  the foundation seed has no write path, so it is not exercised here.
- Current evidence: `verification/evidence/foundation/signed-out-entry.{png,xml}`
  and `shell-routines.{png,xml}` from the 2026-12-24 SM-A155M (Android 16/API 36)
  run recorded in `verification/evidence/foundation/README.md`.
