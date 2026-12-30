# Sign-in redesign live-app evidence

Captured on 2026-12-30 on a physical Android phone for the sign-in screen
redesign (centered layout, wordmark + tagline, white Google button with G mark,
muted legal links, updated purpose and config-error copy).

| Field | Value |
|---|---|
| Device | Samsung SM-A155M (physical phone, serial `RX8X901H63M`) |
| Android / API | Android 16 / API 36 |
| Package | `app.toprep` (debug, debuggable) |
| Version | `0.1.0` (`versionCode` 1) |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| APK SHA-256 | `80d90d244a4c3c6cf35a36ee201cfb44050cc8fdfb6a6e79e98ef0e538d6c0ec` |
| Base commit | `ba2cac4` with the uncommitted sign-in redesign changes |

## Commands and results

Run from the repo root on the connected device:

```bash
.agents/skills/verify-toprep/verify.sh install
```

```text
BUILD SUCCESSFUL in 10s
[verify-toprep] installed debug APK on RX8X901H63M
```

```bash
.agents/skills/verify-toprep/verify.sh doctor
```

```text
PASS  python3 available for UI hierarchy parsing
PASS  strings available for DataStore inspection
[verify-toprep] device RX8X901H63M: SM-A155M, Android 16 (API 36)
PASS  device API 36 meets minSdk 26
PASS  debug APK built: app/build/outputs/apk/debug/app-debug.apk
PASS  app.toprep is installed
PASS  installed build is debuggable
PASS  run-as app.toprep works
PASS  installed version 0.1.0 (1) matches the built APK
PASS  launcher activity resolves to app.toprep/.MainActivity
doctor: 9 checks passed; device RX8X901H63M is ready to drive
```

Signed-out entry render, gate checks, and host artifacts:

```bash
V=.agents/skills/verify-toprep/verify.sh
E=verification/evidence/identity/sign-in-redesign-20261230T154647Z
$V cleanup
$V launch
$V wait-text "TopRep" "Hit the top. Add the weight." "TopRep tells you what to lift next. Continue with Google to keep your lifts and progress in sync across devices." "Continue with Google" "Privacy Policy" "Terms"
$V assert-no-text "Email"
$V assert-no-text "Password"
$V assert-no-text "Guest"
$V assert-no-text "Routines are coming soon"
$V assert-no-text "Routines"
$V assert-no-text "History"
$V assert-no-text "Exercises"
$V assert-no-text "Settings"
$V screenshot "$E/sign-in-01-launch.png"
$V dump "$E/sign-in-01-launch.xml"
```

```text
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cold-launching app.toprep/.MainActivity
[verify-toprep] ready: signed-out entry showing the sign-in screen
[verify-toprep] visible: TopRep Hit the top. Add the weight. TopRep tells you what to lift next. Continue with Google to keep your lifts and progress in sync across devices. Continue with Google Privacy Policy Terms
[verify-toprep] absent as expected: Email
[verify-toprep] absent as expected: Password
[verify-toprep] absent as expected: Guest
[verify-toprep] absent as expected: Routines are coming soon
[verify-toprep] absent as expected: Routines
[verify-toprep] absent as expected: History
[verify-toprep] absent as expected: Exercises
[verify-toprep] absent as expected: Settings
[verify-toprep] screenshot saved: verification/evidence/identity/sign-in-redesign-20261230T154647Z/sign-in-01-launch.png
[verify-toprep] UI dump saved: verification/evidence/identity/sign-in-redesign-20261230T154647Z/sign-in-01-launch.xml
```

The screenshot and UI dump show the centered stack: `TopRep` wordmark,
`Hit the top. Add the weight.` tagline, purpose line, white `Continue with
Google` button with the multicolor Google G mark, and muted `Privacy Policy` /
`Terms` links with 8dp spacing. No email, password, guest, or signed-in shell
controls are present.

Policy links (Custom Tabs) and Back return:

```bash
$ADB=/home/pedro/Android/Sdk/platform-tools/adb
$V tap-text "Privacy Policy"
$ADB -s RX8X901H63M shell dumpsys activity activities | grep -E 'ResumedActivity' | head -3
$V screenshot "$E/policy-01-privacy.png"
$V back
$V wait-text "TopRep" "Continue with Google"
$V tap-text "Terms"
$ADB -s RX8X901H63M shell dumpsys activity activities | grep -E 'ResumedActivity' | head -3
$V screenshot "$E/policy-02-terms.png"
$V back
$V wait-text "TopRep" "Continue with Google"
```

```text
[verify-toprep] tapped 'Privacy Policy' at 437,1566
    topResumedActivity=ActivityRecord{38699169 u0 com.brave.browser/org.chromium.chrome.browser.customtabs.CustomTabActivity t5618}
[verify-toprep] screenshot saved: verification/evidence/identity/sign-in-redesign-20261230T154647Z/policy-01-privacy.png
[verify-toprep] pressed Back
[verify-toprep] visible: TopRep Continue with Google
[verify-toprep] tapped 'Terms' at 715,1566
    topResumedActivity=ActivityRecord{200280248 u0 com.brave.browser/org.chromium.chrome.browser.customtabs.CustomTabActivity t5618}
[verify-toprep] screenshot saved: verification/evidence/identity/sign-in-redesign-20261230T154647Z/policy-02-terms.png
[verify-toprep] pressed Back
[verify-toprep] visible: TopRep Continue with Google
```

Google sign-in start, chooser cancel, error state, and Retry:

```bash
$V tap-text "Continue with Google"
$ADB -s RX8X901H63M shell dumpsys activity activities | grep -E 'ResumedActivity' | head -3
$V back
$V wait-text "Sign-in was cancelled. Try again to continue." "Retry"
$V screenshot "$E/sign-in-02-cancelled-error.png"
$V dump "$E/sign-in-02-cancelled-error.xml"
$V tap-text "Retry"
$ADB -s RX8X901H63M shell dumpsys activity activities | grep -E 'ResumedActivity' | head -3
$V back
$V wait-text "Sign-in was cancelled. Try again to continue." "Retry"
```

```text
[verify-toprep] tapped 'Continue with Google' at 586,1387
    topResumedActivity=ActivityRecord{104167181 u0 com.android.credentialmanager/.CredentialSelectorActivity t5618}
[verify-toprep] pressed Back
[verify-toprep] visible: Sign-in was cancelled. Try again to continue. Retry
[verify-toprep] screenshot saved: verification/evidence/identity/sign-in-redesign-20261230T154647Z/sign-in-02-cancelled-error.png
[verify-toprep] UI dump saved: verification/evidence/identity/sign-in-redesign-20261230T154647Z/sign-in-02-cancelled-error.xml
[verify-toprep] tapped 'Retry' at 872,1347
    topResumedActivity=ActivityRecord{249901594 u0 com.android.credentialmanager/.CredentialSelectorActivity t5618}
[verify-toprep] pressed Back
[verify-toprep] visible: Sign-in was cancelled. Try again to continue. Retry
```

The button opens the real Android Credential Manager selector (Play services
Google account chooser). Back cancels it and shows the inline oxblood error
panel with `Retry`; `Retry` opens the selector again. The error-state screenshot
and dump show the updated centered layout still fits with the error panel
visible.

Cleanup after the run:

```bash
$V cleanup
ls -la "$E"
```

```text
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cleanup leaves host evidence under verification/evidence/ untouched
```

## Artifacts

- `sign-in-01-launch.png` / `.xml` — signed-out entry: centered wordmark,
  tagline, purpose, white Google button with G mark, muted legal links.
- `policy-01-privacy.png` — Privacy Policy opened in a Custom Tab
  (`com.brave.browser/...CustomTabActivity`; browser page text is outside the
  app hierarchy).
- `policy-02-terms.png` — Terms opened in a Custom Tab.
- `sign-in-02-cancelled-error.png` / `.xml` — cancelled chooser error panel with
  `Retry` in the centered layout.

## Gaps and observations

- Real Google account authorization was intentionally not completed (the
  selector was cancelled to verify the cancel/error/Retry path); the signed-in
  shell is covered by the earlier Task #50 identity evidence.
- The configuration-error copy change is covered by unit/UI tests; it was not
  induced on device because local OAuth config is present.
- The device was in dark theme at default font scale; light theme and 200% font
  scale were not captured in this run.
- Device verification was recorded after `npm run check:task` passed
  (changed-line coverage 100%, sync branch coverage 97.7%).
