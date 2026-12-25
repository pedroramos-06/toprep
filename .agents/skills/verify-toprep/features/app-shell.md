# App shell

The app shell gate shows the splash while auth state is loading, the sign-in
screen while signed out (with no bottom navigation or data destinations
reachable), and the signed-in shell with its top app bar, content area, and
four-destination bottom bar while signed in. Debug builds can open the shell
directly with the verification extra for live shell checks.

## Sub-features

- `shell-splash` shows the splash while auth state is `Loading`; neither sign-in
  nor the shell appears.
- `shell-signed-out` shows the sign-in screen (brand mark, purpose line,
  `Continue with Google`, policy links) with no bottom navigation or data
  destinations.
- `shell-onboarding` shows onboarding before the shell for signed-in new users
  (`isNewUser = true`); see [onboarding](./onboarding.md).
- `shell-signed-in` shows the signed-in shell (`Routines` placeholder, top app
  bar, four bottom-bar labels) for returning signed-in users.
- `shell-chrome` keeps the app bar title aligned with the selected top-level
  destination.

## How to get to it (user POV)

- Launch TopRep normally from the launcher icon: the system splash leads to the
  auth gate, which shows the splash while loading and the sign-in screen when
  signed out.
- Signing in with Google leads to the signed-in shell once the auth session is
  active; until real credentials are configured, debug verification opens the
  same shell with `verify.sh launch --signed-in` (debug builds only).

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on one authorized physical device with a debuggable
  `app.toprep` build matching the local debug APK.
- Commands run from the repo root with `V=.agents/skills/verify-toprep/verify.sh`.

- **Launch signed-out.** Run `$V install` once for a fresh build, then
  `$V launch`. It prints `ready: signed-out entry showing the sign-in screen`.
- **Capture signed-out proof.** Run
  `$V screenshot verification/evidence/identity/sign-in-01-launch.png` and
  `$V dump verification/evidence/identity/sign-in-01-launch.xml`. The artifacts
  show `TopRep`, the sign-in purpose line, `Continue with Google`, `Privacy
  Policy`, and `Terms`, with no `Routines`/`History`/`Exercises`/`Settings`
  bottom labels.
- **Confirm signed-out gate blocks data destinations.** Run
  `$V wait-text "Continue with Google" "Sign in with Google to keep your lifts and progress in sync across devices."`,
  then `$V assert-no-text "Routines are coming soon"` and
  `$V assert-no-text "Routines"` (or each bottom-bar label). None is visible
  while signed out.
- **Open the debug signed-in shell.** Run `$V launch --signed-in`. It prints
  `ready: signed-in shell showing the Routines placeholder` after
  `Routines are coming soon` is visible.
- **Confirm shell chrome.** Run
  `$V wait-text "Routines are coming soon" "Routines" "History" "Exercises" "Settings"`.
  The Routines placeholder and all four bottom-bar labels are visible, and the
  top app bar title reads `Routines`.
- **Capture shell proof.** Run `$V screenshot <dir>/shell-routines.png`
  and `$V dump <dir>/shell-routines.xml`.

## Gotchas

- Without `--signed-in`, the debug app shows the sign-in screen until a real
  Google sign-in succeeds; real sign-in needs local OAuth config and Play
  services.
- The `app.toprep.verification.SIGNED_IN` extra is gated by `BuildConfig.DEBUG`
  and release builds ignore it. Do not cite it as auth verification, and remove
  it when #49 retires the bypass.
- `verify.sh launch` cold-launches (`am start -S`) and preserves app data. Run
  `verify.sh cleanup` first when defaults are required.
- Splash is the system `SplashScreen` plus the gate's Compose splash while auth
  state is `Loading`; `wait-text` waits for the entry content instead of
  screenshotting early frames.
- The offline banner needs both connectivity loss and a pending local aggregate;
  the foundation seed has no write path, so it is not exercised here.
- Current identity gate evidence:
  `verification/evidence/identity/sign-in-01-launch.{png,xml}` from the
  2026-12-25 SM-A155M (Android 16/API 36) run recorded in
  `verification/evidence/identity/README.md`, together with the
  `sign-in-02-config-error.{png,xml}` and `shell-routines-debug.{png,xml}`
  artifacts.
