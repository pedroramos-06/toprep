# Delete account

Settings offers a `Delete account` action that opens a destructive confirmation
dialog stating the account and all workout data are permanently deleted. Cancel
leaves the session and local data untouched; confirming is required and runs
online only, so the action is disabled with clear copy while offline. On server
success the client clears local data and returns to sign-in; on failure the
account and local data remain and an error is shown.

## Sub-features

- `delete-account-entry` shows a destructive `Delete account` button in the
  signed-in Settings screen below `Sign out`; tapping it opens the confirmation
  dialog.
- `delete-account-dialog` renders the M3 dialog titled `Delete account?` with
  copy stating data is permanently deleted, a destructive `Delete account`
  confirm label, and `Cancel`; no deletion runs until confirm is tapped.
- `delete-account-cancel` closes the dialog from `Cancel`, scrim, or Back with no
  session or DataStore change.
- `delete-account-offline` disables the `Delete account` control and shows
  `Connect to the internet to delete your account.` while offline; the dialog
  confirm is also disabled if connectivity drops with the dialog open.
- `delete-account-confirm` requires an explicit confirm, calls the
  `delete-account` Edge Function with the signed-in user's JWT, and on success
  clears local data and the session and returns to sign-in.
- `delete-account-failure` leaves account data, local data, and the session
  intact on offline, unauthorized, network, or server failure and shows
  `Couldn't delete your account. Try again.` with `Retry`.
- `delete-account-reachability` is available only from signed-in Settings; no
  delete control appears on the sign-in screen.

## How to get to it (user POV)

- Sign in with Google, open the `Settings` bottom-navigation destination, and
  tap `Delete account`.
- Tap `Cancel` to keep the account, or `Delete account` in the dialog to
  permanently delete the account after the server confirms.

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on one authorized physical device with a fresh
  debuggable build installed by `$V install`.
- All checks require a real signed-in session from real Google sign-in or a
  restored session: valid local `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`,
  `TERMS_URL`, `SUPABASE_URL`, and `SUPABASE_PUBLISHABLE_KEY`, Google Play
  services, and a real Google account. There is no auth bypass.
- Confirming on a real account deletes the account permanently; use a dedicated
  Google **test** account, never a personal account. Record the gap when those
  prerequisites are unavailable.
- For pre-deletion checks (dialog, cancel, offline-disabled, failure), a real
  signed-in test account is required; the failure state can be induced by
  dropping connectivity or by driving the repository tests, but never by faking
  auth.
- Use `V=.agents/skills/verify-toprep/verify.sh` from the repo root.

- **Open Settings and dialog.** Sign in with the real Google test account (or
  `$V journey sign-in`), run `$V tap-nav "Settings"`, and
  `$V wait-text "Default rep style" "Weight unit" "Sign out" "Delete account"`.
  Capture `$V screenshot <dir>/delete-account-settings.png` and
  `$V dump <dir>/delete-account-settings.xml`. Run
  `$V tap-text "Delete account"` and
  `$V wait-text "Delete account?" "This permanently deletes your account and all your workout data. This can't be undone." "Cancel"`.
  Capture `$V screenshot <dir>/delete-account-dialog.png` and
  `$V dump <dir>/delete-account-dialog.xml`; the dialog window lists only the
  title, body copy, `Cancel`, and `Delete account`.
- **Cancel leaves data untouched.** Choose a non-default rep style, record
  `$V datastore <dir>/datastore-before-dialog` (shows `default_rep_style` and
  `STRENGTH`), open the dialog, run `$V tap-text "Cancel"`, and confirm
  `$V assert-no-text "Delete account?"`. Run `$V datastore <dir>/datastore-after-cancel`;
  `default_rep_style` is still `STRENGTH`.
- **Offline disables the control.** Enable airplane mode with
  `adb shell cmd connectivity airplane-mode enable`; USB debugging stays
  connected. Run
  `$V wait-text 20 "Connect to the internet to delete your account." "Delete account"`,
  capture `$V screenshot <dir>/delete-account-offline.png` and
  `$V dump <dir>/delete-account-offline.xml`, and verify the clickable parent
  node around `Delete account` has `enabled="false"`. Run
  `$V tap-text "Delete account"` and `$V assert-no-text "Delete account?"`; the
  disabled control opens no dialog. Disable airplane mode with
  `adb shell cmd connectivity airplane-mode disable` and force-stop/relaunch the
  app before continuing.
- **Confirm failure leaves data intact (real session, induced failure).** With a
  real signed-in test account online, drop connectivity after opening the
  dialog (the confirm disables) or use a session where the server rejects the
  call; if the server failure path is not safely inducible, record the gap and
  rely on the repository/UI tests. When driven, run `$V tap-text "Delete account"`,
  `$V wait-text "Delete account?" "Cancel"`, confirm, and
  `$V wait-text "Couldn't delete your account. Try again."`. Capture
  `$V screenshot <dir>/delete-account-failure.png` and
  `$V dump <dir>/delete-account-failure.xml`; `$V datastore <dir>/datastore-after-failure`
  still shows the chosen rep style. `Retry` reopens the confirmation dialog and
  does not delete without confirm.
- **Real success (destructive, test account only).** Capture
  `$V session-state <dir>/delete-account-session-before.txt`, open Settings, tap
  `Delete account`, confirm in the dialog, and wait for `Continue with Google`.
  Confirm `$V assert-no-text "Routines"`, `$V assert-no-text "History"`,
  `$V assert-no-text "Exercises"`, and `$V assert-no-text "Settings"`; run
  `$V datastore <dir>/datastore-after-delete` and `$V session-state
  <dir>/delete-account-session-after.txt` to observe cleared user-scoped keys and
  `supabase session present: false`; run `$V assert-no-token-logs
  <dir>/delete-account-logcat-token-check.txt`.

## Gotchas

- The `Delete account` entry and the dialog confirm share the same label; the
  confirmation dialog is a separate window, so dumping while it is open shows
  only the dialog nodes.
- Confirm is disabled in the dialog if connectivity drops while it is open; the
  offline copy may then appear both in the dialog and on the Settings screen.
- Airplane mode disables the network callback's `NET_CAPABILITY_INTERNET`; wait
  for the offline copy to appear instead of tapping immediately after toggling,
  and restore airplane mode after the run.
- There is no auth bypass; deletion and failure paths must run from a real
  signed-in test account (or be recorded as gaps when prerequisites are
  unavailable).
- The delete-account Edge Function uses `SERVICE_ROLE_KEY` only in its server
  environment; the app uses the publishable key plus the signed-in user's JWT and
  shows token-free generic errors for 401/403/network/server failures.
- Treat `Delete account` confirm as irreversible: never run the real success
  path against a personal account.
- Exact copy comes from `app/src/main/res/values/strings.xml`; update this map
  and the commands above together when delete-account strings change.
- Historical Task #47 live evidence is in
  `verification/evidence/identity/task47-*.{png,xml}` and the
  `verification/evidence/identity/README.md` Task #47 run notes; those earlier
  runs predate the real-auth harness and are not auth proof. Task #50 now
  provides real Google sign-in session evidence in
  `verification/evidence/identity/sign-in-run-20261226T144328Z/`; the device UI
  Delete account success/return-to-sign-in path has not been driven against a
  real account in the recorded evidence (destructive; use a dedicated test
  account). Task #48 records the hosted/backend deletion verification.
