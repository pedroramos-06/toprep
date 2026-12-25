# Sign-in

The sign-in screen is the signed-out entry point: it shows the TopRep brand
mark, a short purpose line, one primary "Continue with Google" button, and
Privacy Policy and Terms links that open configured URLs in Custom Tabs. No
email, password, or guest controls are offered.

## Sub-features

- `sign-in-render` shows the brand mark and name, purpose line, one primary
  `Continue with Google` button, and `Privacy Policy` and `Terms` links, with
  no email, password, guest, or text-entry controls.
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
- Local config has valid `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, and
  `TERMS_URL` values for the Google account chooser and policy links; the device
  has Google Play services. Missing config still shows the screen and maps the
  button to the configuration error.
- Use `V=.agents/skills/verify-toprep/verify.sh` from the repo root.

- **Render.** Run `$V launch` then
  `$V wait-text "TopRep" "Sign in with Google to keep your lifts and progress in sync across devices." "Continue with Google" "Privacy Policy" "Terms"`.
  The screen shows the brand mark, purpose line, one primary button, and both
  policy links. Run `$V assert-no-text "Email"`, `$V assert-no-text "Password"`,
  and `$V assert-no-text "Guest"`; none appears.
- **Proof.** Capture `$V screenshot verification/evidence/identity/sign-in-01-launch.png`
  and `$V dump verification/evidence/identity/sign-in-01-launch.xml`.
- **Start Google sign-in.** Run `$V tap-text "Continue with Google"`. With valid
  local config the Google account chooser opens (Play services required).
  Dismissing it shows `Sign-in was cancelled. Try again to continue.` with
  `Retry`; run `$V tap-text "Retry"` to start the flow again. With missing
  config the screen shows `Sign-in is not configured for this build. Check the
  app setup.` with `Retry`; record that configuration error and the unmet OAuth
  prerequisite.
- **Policy links.** Run `$V tap-text "Privacy Policy"` and check that a Custom
  Tab opens the configured privacy URL; press Back and repeat with
  `$V tap-text "Terms"` for the terms URL. With blank config the links do
  nothing; record the unmet config prerequisite.
- **Gate checks.** From the signed-out screen run
  `$V assert-no-text "Routines are coming soon"` and
  `$V assert-no-text "Routines"` (and the other bottom-bar labels); no data
  destination is visible.

## Gotchas

- The screen edits no text; there are no email/password/guest controls by
  design. A visible text field or guest label is a regression.
- Do not report the sign-in screen as verified through the debug `--signed-in`
  shell; signed-out launch now exposes it directly.
- Policy links are HTTPS-only; blank or non-HTTPS configured URLs and devices
  without a browser/Custom Tabs handler do nothing instead of crashing.
- Missing Play services, network failure, and token exchange rejection need
  their environment or server state; user cancel is the easily driven error
  path when OAuth config exists. Missing config is the error path when it does
  not. All error copy and mapping are covered by unit and Compose tests.
- Exact copy comes from `app/src/main/res/values/strings.xml`; update this map
  when the sign-in strings change.
- Current identity gate evidence:
  `verification/evidence/identity/sign-in-01-launch.{png,xml}` and
  `sign-in-02-config-error.{png,xml}` from the 2026-12-25 SM-A155M
  (Android 16/API 36) run recorded in
  `verification/evidence/identity/README.md`.
