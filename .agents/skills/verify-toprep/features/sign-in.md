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
  configuration failure, or a refresh-rejected session notice; retry starts
  sign-in again.
- `sign-in-policy-links` opens the configured Privacy Policy and Terms HTTPS
  URLs in Custom Tabs.

## How to get to it (user POV)

- Launch TopRep while signed out. The auth gate that exposes this screen lands
  in #40; until then the installed app still shows the placeholder signed-out
  entry and this screen has no user entry point.
- Signing in leads to the signed-in shell once #40 wires the gate.
- Tap `Privacy Policy` or `Terms` on this screen to open the configured policy
  page in a Custom Tab.

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on one authorized device and the auth gate from #40
  is installed, so signed-out launch shows this screen instead of
  `Sign in coming soon`.
- Local config has valid `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, and
  `TERMS_URL` values; the device has Google Play services.
- Use `V=.agents/skills/verify-toprep/verify.sh` from the repo root.

- **Render.** Run `$V launch` then
  `$V wait-text "TopRep" "Sign in with Google to keep your lifts and progress in sync across devices." "Continue with Google" "Privacy Policy" "Terms"`.
  The screen shows the brand mark, purpose line, one primary button, and both
  policy links. Run `$V assert-no-text "Email"`, `$V assert-no-text "Password"`,
  and `$V assert-no-text "Guest"`; none appears.
- **Proof.** Capture `$V screenshot <dir>/sign-in-01-render.png` and
  `$V dump <dir>/sign-in-01-render.xml`.
- **Start Google sign-in.** Run `$V tap-text "Continue with Google"`. The
  Google account chooser opens (Play services required). Dismissing it shows
  `Sign-in was cancelled. Try again to continue.` with `Retry`; run
  `$V tap-text "Retry"` to start the flow again.
- **Policy links.** Run `$V tap-text "Privacy Policy"` and check that a Custom
  Tab opens the configured privacy URL; press Back and repeat with
  `$V tap-text "Terms"` for the terms URL.
- **Live gap.** Until #40 lands, the screen is unreachable from launch: record
  the attempted `$V launch` plus the placeholder text and leave device-backed
  checks unchecked. #40 owns the live sign-in screen proof.

## Gotchas

- The screen edits no text; there are no email/password/guest controls by
  design. A visible text field or guest label is a regression.
- `verify.sh launch` still waits for `Sign in coming soon` until #40 replaces
  the placeholder signed-out entry; do not report the sign-in screen as
  verified through the debug `--signed-in` shell.
- Policy links are HTTPS-only; blank or non-HTTPS configured URLs do nothing.
- Missing Play services, network failure, and token exchange rejection need
  their environment or server state; user cancel is the easily driven error
  path. All error copy and mapping are covered by unit and Compose tests.
- Exact copy comes from `app/src/main/res/values/strings.xml`; update this map
  when the sign-in strings change.
