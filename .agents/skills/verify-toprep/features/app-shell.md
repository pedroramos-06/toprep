# App shell

The app shell gate shows the splash while auth state is loading, the sign-in
screen while signed out (with no bottom navigation or data destinations
reachable), onboarding for a signed-in new user, and the signed-in shell with
its top app bar, content area, and four-destination bottom bar for a returning
signed-in user. There is no auth bypass; the shell is reached through
real Google sign-in or a restored stored session.

## Sub-features

- `shell-splash` shows the splash while auth state is `Loading`; neither sign-in
  nor the shell appears.
- `shell-signed-out` shows the sign-in screen (wordmark, tagline, purpose line,
  white `Continue with Google` button with the Google G mark, policy links) with
  no bottom navigation or data destinations.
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
- Signing in with Google leads to onboarding for a new user or the signed-in
  shell for a returning user once the auth session is active (see
  [sign-in](./sign-in.md) and [onboarding](./onboarding.md)).
- A returning signed-in user relaunching the app restores the stored session and
  opens the shell directly (see [session](./session.md)).

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on one authorized physical device with a debuggable
  `app.toprep` build matching the local debug APK.
- Commands run from the repo root with `V=.agents/skills/verify-toprep/verify.sh`.

- **Launch signed-out.** Run `$V cleanup` if a session may exist, `$V install`
  once for a fresh build, then `$V launch`. It prints
  `ready: signed-out entry showing the sign-in screen`.
- **Capture signed-out proof.** Capture into a fresh per-run directory, for
  example `$V screenshot verification/evidence/identity/manual-run/sign-in-01-launch.png`
  and `$V dump verification/evidence/identity/manual-run/sign-in-01-launch.xml`.
  The artifacts show `TopRep`, the sign-in purpose line,
  `Continue with Google`, `Privacy Policy`, and `Terms`, with no
  `Routines`/`History`/`Exercises`/`Settings` bottom labels. Never overwrite
  the tracked historical `verification/evidence/identity/sign-in-01-launch.*`
  files.
- **Confirm signed-out gate blocks data destinations.** Run
  `$V wait-text "Continue with Google" "TopRep tells you what to lift next. Continue with Google to keep your lifts and progress in sync across devices."`,
  then `$V assert-no-text "Routines are coming soon"` and
  `$V assert-no-text "Routines"` (or each bottom-bar label). None is visible
  while signed out.
- **Reach the signed-in shell through real auth.** Complete real Google sign-in
  from the sign-in screen (or run `$V journey sign-in`, which drives sign-in,
  onboarding when shown, and captures the shell). With a returning stored
  session, `$V launch --restored` opens the shell directly and waits for it;
  otherwise complete the Google account chooser and onboarding if shown.
- **Confirm shell chrome.** Run
  `$V wait-text "Routines are coming soon" "Routines" "History" "Exercises" "Settings"`.
  The Routines placeholder and all four bottom-bar labels are visible, and the
  top app bar title reads `Routines`.
- **Capture shell proof.** Run `$V screenshot <dir>/shell-routines.png`
  and `$V dump <dir>/shell-routines.xml`.

## Gotchas

- The signed-out sign-in screen stays visible until real Google sign-in
  succeeds; real sign-in needs local OAuth config, Play services, and a Google
  account, and the shell cannot be opened by any launch extra.
- `verify.sh launch` cold-launches (`am start -S`) and preserves app data,
  including the stored session, but waits for the signed-out sign-in screen; use
  `verify.sh launch --restored` to wait for the signed-in shell from a stored
  session. Run `verify.sh cleanup` first when signed-out defaults are required;
  cleanup also clears the session.
- Splash is the system `SplashScreen` plus the gate's Compose splash while auth
  state is `Loading`; `wait-text` waits for the entry content instead of
  screenshotting early frames.
- The offline banner needs both connectivity loss and a pending local aggregate;
  the foundation seed has no write path, so it is not exercised here.
- Historical identity gate evidence:
  `verification/evidence/identity/sign-in-01-launch.{png,xml}` and
  `sign-in-02-config-error.{png,xml}` from the 2026-12-25 SM-A155M
  (Android 16/API 36) run recorded in
  `verification/evidence/identity/README.md`. Earlier shell artifacts predate
  the real-auth harness and are not auth proof. Task #50 live real-account
  evidence (signed-out sign-in, onboarding, signed-in shell, restored/offline
  session) is in `verification/evidence/identity/sign-in-run-20261226T144328Z/`
  and the Task #50 section of that README.
