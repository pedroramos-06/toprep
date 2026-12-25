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
  shell, onboarding, and Settings are reachable through real Google sign-in once
  local OAuth config is present; debug verification can still open the shell
  with `verify.sh launch --signed-in` until #49 removes that bypass (it renders
  the returning-user shell, not onboarding).
- Evidence from the foundation run is in
  [`verification/evidence/foundation/`](../../../../verification/evidence/foundation/README.md);
  identity auth-gate evidence is in
  [`verification/evidence/identity/`](../../../../verification/evidence/identity/README.md).

## Driving conventions

- Start every recipe from the baseline state unless its preconditions say
  otherwise.
- Prefer stable visible text from `app/src/main/res/values/strings.xml` over
  coordinates. Use `tap-text` for content and `tap-nav` for bottom-bar labels.
- Treat every command as literal. Keep quoted names unchanged.
- Wait for UI with `wait-text` / `assert-no-text`; do not rely on fixed sleeps.
- `verify.sh launch` cold-starts the app without clearing data. `verify.sh
  cleanup` force-stops the app, clears app data, and removes the device scratch
  dump.
- Run one verification run at a time on the attached device; the harness
  deliberately refuses to pick between multiple authorized devices.

## Proof and skip reporting

- Capture the user action and the resulting state, not only the final screen.
- UI proof includes a screenshot and a UI hierarchy dump with the app identity
  visible.
- Mutation proof includes a read-only second view of the stored value — for
  settings, `verify.sh datastore <prefix>` copies the DataStore file and its
  `strings` view.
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
  sign-in, onboarding for new users, signed-in shell), the debug-only signed-in
  shell, and shell chrome.
- [Sign-in](./sign-in.md) covers the Google-only sign-in screen render, loading,
  error/retry states, policy links, and signed-out gate behavior.
- [Onboarding](./onboarding.md) covers the first-sign-in rep-style choice,
  fixed kg unit, `Continue` persistence, returning-user skip, and Option A flag
  reset on sign-out.
- [Top-level navigation](./navigation.md) covers the four bottom-bar
  destinations, their placeholders or content, and Back returning to Routines.
- [Settings](./settings.md) covers the default rep style selector, the fixed kg
  weight unit, and persistence across process death and restart.
- [Sign out](./sign-out.md) covers the Settings `Sign out` action, confirmation
  dialog, cancel/confirm behavior, local data clearing, and offline sign-out.
- [Delete account](./delete-account.md) covers the Settings `Delete account`
  action, destructive confirmation dialog, cancel, offline-disabled state,
  failure handling, and account-deletion return to sign-in.
