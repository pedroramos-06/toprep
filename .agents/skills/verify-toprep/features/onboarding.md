# First-sign-in onboarding

A new signed-in user chooses one default rep style — Strength, Hypertrophy, or
Endurance — with its set/rep range and the fixed kg weight unit, then taps
`Continue` to store the choice and enter the signed-in shell. Returning signed-in
users skip onboarding, including after restart or offline launch.

## Sub-features

- `onboarding-render` shows the onboarding title, supporting copy, the three rep
  styles with ranges (`Strength` `3 × 3–5 reps`, `Hypertrophy` `3 × 8–12 reps`,
  `Endurance` `3 × 12–20 reps`), the fixed `Weight unit` `kg`, and one `Continue`
  button, with no bottom navigation and no skip control.
- `onboarding-select` selects one rep style at a time; `Hypertrophy` is selected
  when no saved style exists, and a previously saved style is preselected.
- `onboarding-continue` stores the chosen `defaultRepStyle` and onboarding-complete
  flag together in DataStore, then enters the signed-in shell.
- `onboarding-skip` sends returning signed-in users straight to the shell without
  showing onboarding, across restarts and offline launches.
- `onboarding-reset` clears the onboarding flag and rep style on sign-out, so the
  next sign-in on the same device shows onboarding again (Option A). If that local
  reset write fails, sign-out/session expiry still completes and the repository
  retries the reset on the next signed-out initialization or sign-out; until a
  retry succeeds the reset is degraded (an immediate re-sign-in may skip
  onboarding).

## How to get to it (user POV)

- Sign in with Google for the first time on this device. The auth gate replaces
  the shell with onboarding until you choose a style and tap `Continue`.
- Signing out and signing back in on the same device shows onboarding again
  because the local flag is cleared on sign-out.
- A returning signed-in user who restarts the app goes straight to the shell.

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on one authorized physical device with a debuggable
  `app.toprep` build matching the local debug APK.
- Local configuration has valid `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`,
  `TERMS_URL`, `SUPABASE_URL`, and `SUPABASE_PUBLISHABLE_KEY` values, the device
  has Google Play services, and a real Google account is available for the
  chooser; the signed-in session must be for a user whose local onboarding flag
  is not set.
- Fresh local data: run `$V cleanup` before the run, with
  `V=.agents/skills/verify-toprep/verify.sh`.
- With blank local OAuth config, onboarding is unreachable: tapping
  `Continue with Google` shows the configuration error. There is no auth bypass
  to reach onboarding; record that gap instead of claiming onboarding was
  verified.
- Complete the Google account chooser on the phone when it opens; `$V journey
  sign-in` handles the real path and captures onboarding when a new user is
  shown it.

- **Render.** Run `$V cleanup`, `$V launch`, and
  `$V tap-text "Continue with Google"`, then finish the Google account chooser.
  Run
  `$V wait-text "Choose your rep style" "TopRep suggests sets and reps for your lifts based on this. You can change it later in Settings." "Strength" "3 × 3–5 reps" "Hypertrophy" "3 × 8–12 reps" "Endurance" "3 × 12–20 reps" "Weight unit" "kg" "TopRep uses kilograms for every weight." "Continue"`.
  Run `$V assert-no-text "Routines"`, `$V assert-no-text "History"`,
  `$V assert-no-text "Exercises"`, and `$V assert-no-text "Settings"`; none of
  the shell destinations appears, and there is no `Skip` control. Capture
  `$V screenshot <dir>/onboarding-01-render.png` and
  `$V dump <dir>/onboarding-01-render.xml`.
- **Select and continue.** Run `$V tap-text "Strength"` then
  `$V tap-text "Continue"` and
  `$V wait-text "Routines are coming soon" "Routines" "History" "Exercises" "Settings"`.
  The shell appears and onboarding copy is gone. Capture
  `$V screenshot <dir>/onboarding-02-shell-after-continue.png` and
  `$V dump <dir>/onboarding-02-shell-after-continue.xml`.
- **Stored state.** Run `$V datastore <dir>/onboarding-datastore-after-continue`.
  The strings view lists `default_rep_style` followed by the chosen style name
  (`STRENGTH`) and the `onboarding_completed` key.
- **Skip for returning users.** Force-stop with
  `adb shell am force-stop app.toprep`, run `$V launch --restored`, and wait for
  the signed-in shell with `Routines are coming soon` and bottom navigation
  (`$V launch --restored` already confirms the shell and absent sign-in screen;
  plain `$V launch` only expects the signed-out entry). Run
  `$V assert-no-text "Choose your rep style"`; onboarding does not return. See
  [session](./session.md) for the session-state evidence that accompanies this
  skip. This is the skip path; it requires a real signed-in session.
- **Option A after sign-out.** In the signed-in shell open Settings, tap
  `Sign out`, and confirm the dialog (see [sign-out](./sign-out.md)); then sign in
  again with Google. Onboarding shows again because the flag and style were
  cleared while `deviceId` remained. Real sign-in is required for the full loop;
  the Option A reset is also covered by the unit/DataStore tests.

## Gotchas

- Missing `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, `TERMS_URL`,
  `SUPABASE_URL`, or `SUPABASE_PUBLISHABLE_KEY` blocks real sign-in and therefore
  blocks the live onboarding path; record the gap and leave the device-backed
  acceptance box unchecked. Task #41 hit this; Task #50 ran the real-account path
  once local OAuth and Supabase config existed.
- There is no auth bypass; the only entry to onboarding is a real first Google
  sign-in or sign-in again after Option A sign-out clears the local onboarding
  flag.
- Onboarding is local DataStore state. `cleanup` clears the flag and resets the
  style to Hypertrophy; a plain force-stop preserves them.
- Selecting a style does not persist until `Continue`; `Continue` writes the
  style and onboarding flag together. `Continue` disables the choice rows while
  saving and shows the button loading indicator until the auth gate swaps to the
  shell. An unpersisted selection is discarded after a signed-out transition
  (sign-out or session expiry) so it is not carried to the next sign-in.
- A transient DataStore write failure during sign-out leaves the onboarding reset
  degraded (`onboarding_completed` still true) until the next signed-out
  initialization or sign-out retries it successfully.
- The heading, ranges, weight-unit copy, and button label come from
  `app/src/main/res/values/strings.xml`; a copy change must update this file and
  the commands above together.
- The Task #41 live run was blocked by missing local OAuth config; see
  [`verification/evidence/identity/README.md`](../../../../verification/evidence/identity/README.md).
  Task #50's live real-account run verified first-sign-in onboarding,
  `Continue` to the shell, returning-user skip, and Option A re-onboarding after
  sign-out; evidence is in
  `verification/evidence/identity/sign-in-run-20261226T144328Z/`
  (`sign-in-02-onboarding.*`, `sign-in-03-shell.*`,
  `reauth-01-onboarding-after-signout.*`). #49 removed the test-only sign-in
  bypass.
- Impeccable Operate-mode screen pass notes and DESIGN.md token decisions for
  Task #41 are recorded in the same evidence README.
