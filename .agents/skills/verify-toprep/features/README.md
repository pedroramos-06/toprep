# TopRep verification map

This directory is the maintained source for verifying TopRep's user-facing
behavior on a physical Android device. Read this index before driving the app,
then use the matching feature file as the recipe. The harness is
`.agents/skills/verify-toprep/verify.sh`; run commands from the repo root.

## Baseline preconditions

- One authorized physical Android phone is connected (`adb devices` shows
  `device`); set `ANDROID_SERIAL` if more than one is attached.
- Build and install this checkout's debug app with
  `.agents/skills/verify-toprep/verify.sh install` (`./gradlew :app:assembleDebug`
  then `adb install -r`). Never drive a package built from another checkout.
- `.agents/skills/verify-toprep/verify.sh doctor` passes all checks.
- Use `.agents/skills/verify-toprep/verify.sh cleanup` before a run that needs
  default settings (`pm clear` resets DataStore and Room).
- Signed-out launch shows the real sign-in screen (auth gate). New users see
  onboarding before the shell; returning signed-in users skip it. The signed-in
  shell, onboarding, session restore, and Settings are reachable only through
  real Google sign-in or a restored stored session: local config needs valid
  `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, `TERMS_URL`,
  `SUPABASE_URL`, and `SUPABASE_PUBLISHABLE_KEY`, the phone needs Google Play
  services, and a real Google account is required for the chooser. Complete the
  account chooser on the device when `journey sign-in` waits for it.
- There is no auth bypass or launch extra. Never report the signed-in shell as
  auth proof unless it follows real Google sign-in or a restored session.
- Evidence from the foundation run is in
  [`verification/evidence/foundation/`](../../../../verification/evidence/foundation/README.md);
  identity evidence and the maintained verification audit are in
  [`verification/evidence/identity/`](../../../../verification/evidence/identity/README.md).
  The latest live real-account run (Task #50: Google sign-in, onboarding,
  session restore/offline, sign-out, logcat token check) is recorded under
  `verification/evidence/identity/sign-in-run-20261226T144328Z/` and in the
  Task #50 section of that README.

## Driving conventions

- Start every recipe from the baseline state unless its preconditions say
  otherwise.
- Prefer stable visible text from `app/src/main/res/values/strings.xml` over
  coordinates. Use `tap-text` for content and `tap-nav` for bottom-bar labels.
- Treat every command as literal. Keep quoted names unchanged.
- Wait for UI with `wait-text` / `assert-no-text`; do not rely on fixed sleeps.
- `verify.sh launch` cold-starts the signed-out entry without clearing data and
  waits for the sign-in screen; `verify.sh launch --restored` cold-launches a
  stored signed-in session without clearing data and waits for the shell.
  `verify.sh cleanup` force-stops the app, clears app data and the stored
  session, and removes the device scratch dump.
- Run one verification run at a time on the attached device; the harness
  deliberately refuses to pick between multiple authorized devices.
- Drive real sign-in with `verify.sh journey sign-in` or manually from the
  signed-out sign-in screen (`tap-text "Continue with Google"` and complete the
  Google account chooser on the phone). `verify.sh journey sign-in` captures
  the sign-in screen, onboarding (when shown), the signed-in shell, session
  state, session restore across relaunch, and a logcat token check into a fresh
  timestamped run directory (`identity/sign-in-run-<UTC timestamp>/` by
  default), leaving tracked historical artifacts untouched.
- Sample auth and session side effects without exposing secrets:
  `verify.sh session-state <file>` writes token-free metadata (session present,
  user id, redacted access/refresh flags, expires_at); `verify.sh
  assert-no-token-logs [file]` scans the device logcat buffer (all processes
  since the last clear) and fails on JWT-like strings or token key names,
  printing only counts/categories.
- `verify.sh cleanup` clears app data including the stored Supabase session;
  run it after the whole verification run, not between signed-in recipe steps.

## Proof and skip reporting

- Capture the user action and the resulting state, not only the final screen.
- UI proof includes a screenshot and a UI hierarchy dump with the app identity
  visible.
- Mutation proof includes a read-only second view of the stored value — for
  settings, `verify.sh datastore <prefix>` copies the DataStore file and its
  `strings` view; for auth/session, `verify.sh session-state <file>` records
  only redacted metadata (never token values), and `verify.sh
  assert-no-token-logs <file>` records the logcat token check.
- Record the feature ID, device model, Android/API level, serial, exact
  commands, results, and artifact paths in the evidence directory's `README.md`.
- Report an unreachable path with the attempted command and the unmet
  precondition. Do not report a skipped entry point as verified through a
  different path.

## Feature entry contract

Each feature file starts with an H1 title and one paragraph describing the
user-visible behavior. It then uses exactly four H2 sections in this order:

1. `Sub-features` lists short IDs with one line for each behavior.
2. `How to get to it (user POV)` lists every user entry point.
3. `Driving it with verify-toprep` starts with `Preconditions:` and uses labeled
   bullets that pair each user action with an exact command and observable
   result.
4. `Gotchas` lists traps that can waste or invalidate a verification run.

Keep implementation details out of the map. Name only user paths, stable
handles, required state, commands, and observable proof.

## Features

- [App shell](./app-shell.md) covers the auth gate (loading splash, signed-out
  sign-in, onboarding for new users, signed-in shell) and shell chrome.
- [Sign-in](./sign-in.md) covers the Google-only sign-in screen render, button
  loading, error/retry states, policy links, signed-out gate behavior, and the
  real "sign in and reach the app" journey.
- [Onboarding](./onboarding.md) covers the first-sign-in rep-style choice,
  fixed kg unit, `Continue` persistence, returning-user skip, and Option A flag
  reset on sign-out.
- [Session](./session.md) covers stored-session restore across restart, offline
  use with an existing session, and server-rejected refresh returning to
  sign-in with a notice.
- [Top-level navigation](./navigation.md) covers the four bottom-bar
  destinations, their placeholders or content, and Back returning to Routines.
- [Settings](./settings.md) covers the default rep style selector, the fixed kg
  weight unit, and persistence across process death and restart.
- [Sign out](./sign-out.md) covers the Settings `Sign out` action, confirmation
  dialog, cancel/confirm behavior, local data clearing, and offline sign-out.
- [Delete account](./delete-account.md) covers the Settings `Delete account`
  action, destructive confirmation dialog, cancel, offline-disabled state,
  failure handling, and account-deletion return to sign-in.
