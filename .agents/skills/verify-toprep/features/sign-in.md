# Sign-in

The sign-in screen is the signed-out entry point: it shows the TopRep wordmark
and tagline, a short purpose line, one white "Continue with Google" button with
the Google G mark, and quiet Privacy Policy and Terms links that open configured
URLs in Custom Tabs. No email, password, or guest controls are offered.

## Sub-features

- `sign-in-render` shows the wordmark, tagline, purpose line, one white
  `Continue with Google` button with the Google G mark, and `Privacy Policy`
  and `Terms` links, with no email, password, guest, or text-entry controls.
- `sign-in-google` starts Google sign-in from the primary button; while the
  request is in flight the button shows a loading indicator and ignores repeat
  taps.
- `sign-in-error` shows a clear message and `Retry` after user cancel, missing
  Play services, no Google account, network failure, token exchange rejection,
  configuration failure, an unavailable sign-in context, or a refresh-rejected
  session notice; retry starts sign-in again.
- `sign-in-policy-links` opens the configured Privacy Policy and Terms HTTPS
  URLs in Custom Tabs.

## How to get to it (user POV)

- Launch TopRep while signed out. The auth gate renders this screen directly.
- Signing in successfully leads to the signed-in shell.
- Tap `Privacy Policy` or `Terms` on this screen to open the configured policy
  page in a Custom Tab.

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on one authorized device, so signed-out launch shows
  this screen.
- Local config has valid `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`,
  `TERMS_URL`, `SUPABASE_URL`, and `SUPABASE_PUBLISHABLE_KEY` values, the device
  has Google Play services, and a real Google account is available for the
  chooser. Missing client config still shows the screen and maps the button to
  the configuration error.
- Use `V=.agents/skills/verify-toprep/verify.sh` from the repo root. Start from
  `$V cleanup` for a fresh signed-out state; plain `$V launch` verifies the
  signed-out entry, while a restored session needs `$V launch --restored`.

- **Render.** Run `$V launch` then
  `$V wait-text "TopRep" "TopRep tells you what to lift next. Continue with Google to keep your lifts and progress in sync across devices." "Continue with Google" "Privacy Policy" "Terms"`.
  The screen shows the wordmark, tagline, purpose line, one white button, and
  both policy links. Run `$V assert-no-text "Email"`, `$V assert-no-text "Password"`,
  and `$V assert-no-text "Guest"`; none appears.
- **Proof.** Capture into a fresh per-run directory, for example
  `$V screenshot verification/evidence/identity/manual-run/sign-in-01-launch.png`
  and `$V dump verification/evidence/identity/manual-run/sign-in-01-launch.xml`.
  Never overwrite the tracked historical
  `verification/evidence/identity/sign-in-01-launch.*` artifacts.
- **Start Google sign-in.** Run `$V tap-text "Continue with Google"`. With valid
  local config the Google account chooser opens (Play services required).
  Dismissing it shows `Sign-in was cancelled. Try again to continue.` with
  `Retry`; run `$V tap-text "Retry"` to start the flow again. Complete the
  chooser with a real Google account to reach onboarding or the signed-in shell
  (see [onboarding](./onboarding.md) and [session](./session.md); `$V journey
  sign-in` drives this path and saves screenshots, UI dumps, session state, and
  the logcat token check). With missing config the screen shows `Sign-in isn't
  available right now. Try again later or update TopRep.` with `Retry`; record
  that configuration error and the unmet OAuth prerequisite.
- **Policy links.** Run `$V tap-text "Privacy Policy"` and check that a Custom
  Tab opens the configured privacy URL (focused `CustomTabActivity` plus a
  screenshot; browser page text is not in the app's `uiautomator` hierarchy);
  press Back and repeat with `$V tap-text "Terms"` for the terms URL. With
  blank config the links do nothing; record the unmet config prerequisite.
- **Gate checks.** From the signed-out screen run
  `$V assert-no-text "Routines are coming soon"` and
  `$V assert-no-text "Routines"` (and the other bottom-bar labels); no data
  destination is visible.
- **Sign in and reach the app.** Run `$V journey sign-in [evidence-dir]` and
  complete the Google account chooser on the phone while it waits. With no
  argument it writes to a fresh timestamped
  `verification/evidence/identity/sign-in-run-<UTC timestamp>/` directory so
  historical artifacts stay untouched. It captures `sign-in-01-launch`,
  onboarding and shell screens (when shown), writes redacted session metadata
  with `$V session-state`, verifies the session survives a cold relaunch using
  `$V launch --restored`, and runs `$V assert-no-token-logs`.

## Gotchas

- The screen edits no text; there are no email/password/guest controls by
  design. A visible text field or guest label is a regression.
- There is no auth bypass; do not report the sign-in screen or shell as
  verified through a test-only launch extra. Signed-out launch exposes the real screen
  directly, and the shell requires real Google sign-in or a restored session.
- Policy links are HTTPS-only; blank or non-HTTPS configured URLs and devices
  without a browser/Custom Tabs handler do nothing instead of crashing.
- Missing Play services, network failure, and token exchange rejection need
  their environment or server state; user cancel is the easily driven error
  path when OAuth config exists. Missing config is the error path when it does
  not. All error copy and mapping are covered by unit and Compose tests.
- Exact copy comes from `app/src/main/res/values/strings.xml`; update this map
  when the sign-in strings change.
- Policy links open in a browser Custom Tab
  (`com.*browser/...CustomTabActivity`), whose page text is outside the app's
  `uiautomator` hierarchy; verify with a screenshot and focused activity
  instead of `wait-text`.
- Historical identity gate evidence:
  `verification/evidence/identity/sign-in-01-launch.{png,xml}` and
  `sign-in-02-config-error.{png,xml}` from the 2026-12-25 SM-A155M
  (Android 16/API 36) run recorded in
  `verification/evidence/identity/README.md`; #49 removed the test-only bypass
  and updated this map. Task #50 live real-account evidence (journey sign-in,
  onboarding, shell, policy links, offline restore, sign-out, and explicit
  logcat token/service-role grep with zero matches) is in
  `verification/evidence/identity/sign-in-run-20261226T144328Z/` and the Task
  #50 section of that README.
- Never copy or print the raw Supabase session file; use `$V session-state` and
  `$V assert-no-token-logs` for token-free evidence.
