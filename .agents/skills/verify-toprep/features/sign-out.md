# Sign out

Settings offers a `Sign out` action that opens an M3 confirmation dialog. Cancel
leaves the session and local data untouched; confirming clears local user data,
clears the session, and returns to the sign-in screen, including while offline.

## Sub-features

- `sign-out-entry` shows `Sign out` at the bottom of the signed-in Settings
  screen; tapping it opens the M3 confirmation dialog titled `Sign out?` with
  body copy and text buttons `Cancel` and `Sign out`.
- `sign-out-cancel` closes the dialog from `Cancel`, scrim, or Back with no
  session or DataStore change.
- `sign-out-confirm` confirms through the dialog, cancels pending sync, clears
  all local user data (Room tables, watermarks, onboarding flag, rep style, and
  in-memory caches while keeping `deviceId`), clears the session, and returns to
  the sign-in screen. It works offline.
- `sign-out-reachability` is available only from signed-in Settings; the sign-in
  screen has no sign-out control.

## How to get to it (user POV)

- Sign in with Google, open the `Settings` bottom-navigation destination, and
  tap `Sign out`.
- Tap `Cancel` to keep using the app, or `Sign out` in the dialog to return to
  the Google sign-in screen.

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on one authorized physical device with a fresh
  debuggable build installed by `$V install`.
- All sign-out steps require a real signed-in session: valid local
  `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, `TERMS_URL`, `SUPABASE_URL`,
  and `SUPABASE_PUBLISHABLE_KEY`, Google Play services, and a real Google
  account. If real sign-in is unreachable, record the gap instead of using a
  bypass (there is none).
- Use `V=.agents/skills/verify-toprep/verify.sh` from the repo root.

- **Open Settings and the dialog.** Sign in with a real Google account (or
  start from a restored signed-in session), run `$V tap-nav "Settings"`, and
  `$V wait-text "Default rep style" "Weight unit" "Sign out"`. Run
  `$V tap-text "Sign out"` and
  `$V wait-text "Sign out?" "You'll return to the sign-in screen. Local data on this device will be cleared." "Cancel"`.
  Capture `$V screenshot <dir>/sign-out-dialog.png` and
  `$V dump <dir>/sign-out-dialog.xml`.
- **Cancel leaves data untouched.** Record the stored DataStore first with
  `$V datastore <dir>/datastore-before-dialog` after choosing a non-default rep
  style. Run `$V tap-text "Cancel"` and `$V assert-no-text "Sign out?"`; the
  Settings rows remain and `$V datastore <dir>/datastore-after-cancel` still
  shows the same value.
- **Confirm with a real signed-in session.** Capture session state first with
  `$V session-state <dir>/datastore-session-before-sign-out.txt` (expects
  `supabase session present: true`, tokens redacted). Open `Settings`, tap
  `Sign out`, tap `Sign out` in the dialog, and wait for `Continue with Google`.
  Confirm `Routines`, `History`, `Exercises`, and `Settings` are absent; run
  `$V datastore <dir>/datastore-after-sign-out` to observe the user-scoped
  DataStore keys are gone; run `$V session-state <dir>/datastore-session-after-sign-out.txt`
  to confirm `supabase session present: false`; run
  `$V assert-no-token-logs <dir>/sign-out-logcat-token-check.txt`.
- **Confirm offline.** Enable airplane mode on the signed-in device before
  confirming; the same dialog still returns to `Continue with Google`, clears
  the local user data, and clears the stored session. Disable airplane mode
  after the check.

## Gotchas

- Missing local OAuth config or a cancelled account chooser blocks real sign-in
  on the verification device; there is no auth bypass. Task #50's live
  real-account run verified the signed-in confirm and return-to-sign-in path
  online and offline, cancel leaving DataStore unchanged, local user keys
  clearing (while `last_signed_in_user_id` remains), and Option A re-showing
  onboarding after sign-out; evidence is in
  `verification/evidence/identity/sign-in-run-20261226T144328Z/` and the Task
  #50 section of the identity README.
- Never print or copy the raw Supabase session file; use `$V session-state` for
  redacted before/after evidence.
- The confirmation dialog is a separate window: `uiautomator dump` while it is
  open contains only the dialog title, body, `Cancel`, and `Sign out`, not the
  underlying Settings rows.
- After a successful sign-out, user-scoped settings keys (`default_rep_style`,
  `onboarding_completed`, watermarks) are cleared and the stored session is
  gone; the settings DataStore may still contain only `last_signed_in_user_id`
  (about 66 bytes), so `$V datastore` can succeed showing only that key. On a
  seed-only state the store can be 0 bytes and `$V datastore` reports
  `settings DataStore is empty`; both are cleared user-scoped states, not a
  failure to read a populated store.
- On the dialog, `Sign out` names both the confirm action and the Settings entry;
  dump-while-dialog-open avoids the ambiguity, and Cancel/Back leave state
  untouched.
- The `deviceId` is preserved only when it already exists in DataStore; live
  dialog-only checks may never create one. The unit/Robolectric offline test
  asserts `deviceId` survives clearing.
- Exact copy comes from `app/src/main/res/values/strings.xml`; update this map
  and the commands above together when sign-out strings change.
- Historical Task #45 live evidence is in
  `verification/evidence/identity/task45-*.{png,xml}` and the
  `verification/evidence/identity/README.md` Task #45 run notes (debug-bypass
  shell; not auth proof). Task #50 live real-account evidence is in
  `verification/evidence/identity/sign-in-run-20261226T144328Z/` and the Task
  #50 section of that README.
