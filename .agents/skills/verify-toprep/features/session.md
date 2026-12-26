# Session restore and offline use

After a successful real Google sign-in, the Supabase session persists on the
device and is restored across cold restarts, including while the device is
offline. A returning signed-in user goes straight to the signed-in shell;
only a server-rejected refresh clears the session and returns to sign-in with a
session-expired notice.

## Sub-features

- `session-restore` cold-launches a returning signed-in user through the splash
  into the signed-in shell without the sign-in screen or onboarding.
- `session-offline` keeps the stored session signed in across restart when
  token refresh cannot reach the network; the app opens the shell offline after
  one successful sign-in.
- `session-expired` clears the session only when the server rejects a refresh,
  returns to the sign-in screen, and shows `Your session expired. Sign in again
  to continue.` with `Retry`.
- `session-cleared` removes the stored session on sign-out, account deletion,
  and cleanup so the next launch shows the signed-out sign-in screen.
- `session-evidence` records token-free session metadata and scans the device
  logcat buffer (all processes since the last clear) for token-like data
  without ever copying or printing tokens.

## How to get to it (user POV)

- Sign in with Google once; restart the app (force-stop and reopen) and it
  opens the signed-in shell directly.
- Turn on airplane mode after signing in, then reopen the app; the existing
  session still opens the signed-in shell.
- If the server rejects the session refresh, the app returns to sign-in with
  the session-expired notice and Retry.
- Sign out or delete the account to clear the stored session and return to the
  sign-in screen.

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on one authorized physical device with a debuggable
  `app.toprep` build matching the local debug APK.
- Local config has valid `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`,
  `TERMS_URL`, `SUPABASE_URL`, and `SUPABASE_PUBLISHABLE_KEY`; the phone has
  Google Play services and a real Google account for the chooser.
- Start from `$V cleanup` so no stale session or local data exists, with
  `V=.agents/skills/verify-toprep/verify.sh`.

- **Establish a real session.** Run `$V journey sign-in <dir>` and complete the
  Google account chooser on the phone while it waits. It signs in (through
  onboarding if shown), captures the shell, writes
  `<dir>/sign-in-session-state.txt` with `supabase session present: true` and
  `access_token: present (redacted)`, and runs the logcat token check. Or sign
  in manually from the signed-out `$V launch` screen and capture the same
  artifacts with `$V session-state <dir>/session-state.txt` and `$V
  assert-no-token-logs <dir>/logcat-token-check.txt`.
- **Restore across restart.** Run
  `adb shell am force-stop app.toprep`, then `$V launch --restored`. Confirm
  `$V wait-text "Routines are coming soon" "Routines" "History" "Exercises"
  "Settings"` and `$V assert-no-text "Continue with Google"`; capture
  `$V screenshot <dir>/session-restored.png` and
  `$V dump <dir>/session-restored.xml`. Run `$V session-state
  <dir>/session-state-after-restart.txt`; it still reports `supabase session
  present: true`.
- **Restore offline.** Enable airplane mode with
  `adb shell cmd connectivity airplane-mode enable` (USB debugging stays
  connected). Force-stop with `adb shell am force-stop app.toprep` and run
  `$V launch --restored`. Confirm `$V wait-text "Routines are coming soon" "Routines"
  "History" "Exercises" "Settings"` and `$V assert-no-text "Continue with
  Google"`; capture `$V screenshot <dir>/session-offline-restored.png` and
  `$V dump <dir>/session-offline-restored.xml`. Run `$V session-state
  <dir>/session-state-offline.txt` (still `supabase session present: true`) and
  `$V assert-no-token-logs <dir>/session-offline-logcat-token-check.txt`. Turn
  airplane mode off with `adb shell cmd connectivity airplane-mode disable`.
- **Expired session notice.** A server-rejected refresh is not safely inducible
  on device; when it occurs, the sign-in screen shows `Your session expired.
  Sign in again to continue.` with `Retry`. Record the gap and cover it with the
  repository/UI tests if it cannot be driven live.
- **Cleared session.** Follow [sign-out](./sign-out.md) or
  [delete-account](./delete-account.md); run `$V session-state
  <dir>/session-state-after-clear.txt` and expect `supabase session present:
  false`, with the sign-in screen and no bottom-navigation labels visible.

## Gotchas

- The stored Supabase session contains live tokens in the app's shared
  preferences; never copy or print the raw file. Use `$V session-state` (only
  metadata such as presence, user id, and redacted token flags) and
  `$V assert-no-token-logs` (counts/categories only) for evidence.
- `verify.sh cleanup` and `pm clear` clear app data, including the stored
  session and settings; `$V launch` and `$V launch --restored` preserve them.
  Plain `$V launch` waits for the signed-out entry and times out with an active
  session; use `$V launch --restored` for stored sessions. Run cleanup after
  the whole verification run, not between signed-in steps.
- An offline token refresh failure keeps the user signed in; only a server
  rejection of refresh clears the session. This is covered by repository and
  ViewModel tests; the offline live path proves the stored session stays usable.
- Session restore while offline works only after at least one successful
  online sign-in; a fresh install with no session remains on the sign-in screen
  offline.
- Airplane mode disables `NET_CAPABILITY_INTERNET`; wait for UI with
  `wait-text` instead of sleeping, and restore airplane mode after the run.
- `journey sign-in` leaves the session in place for follow-up signed-in
  recipes; complete the Google account chooser on the phone while it waits.
- Exact copy and screen handles come from
  `app/src/main/res/values/strings.xml`; update this map and the commands above
  together when sign-in or session strings change.
- Task #50 live real-account evidence for session restore across force-stop,
  offline restore (`Active default network: none`), redacted `session-state`,
  logcat token check, and cleared session after sign-out is in
  `verification/evidence/identity/sign-in-run-20261226T144328Z/` and the Task
  #50 section of the identity README.
