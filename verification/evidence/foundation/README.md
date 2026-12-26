# Foundation live-app verification evidence

Captured on 2026-12-24 for Task #18 (`verify-toprep` skill and first
foundation evidence), on branch `feat/verification-hooks` at base
`6997a9137c088677a92b20ad62c06538173e2fc1` with the task changes applied.

## Device and build

| Field | Value |
|---|---|
| Device | Samsung SM-A155M (physical phone, serial `RX8X901H63M`) |
| Android / API | Android 16 / API 36 |
| Package | `app.toprep` (debug, debuggable) |
| Version | `0.1.0` (`versionCode` 1) |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| APK SHA-256 | `ee2f5a980fa3d8aaec4d64d670f4b7a9871d5fffb8353aa394722c0a8c9534fc` |

The physical phone is used per the repository device-backed verification rule.
The signed-in shell and Settings screen are not user-reachable until the
identity module ships sign-in, so this debug build accepts the debug-only
boolean intent extra `app.toprep.verification.SIGNED_IN`, gated by
`BuildConfig.DEBUG`. The run drives the real Hilt graph, Compose UI, and
DataStore through that shell; release builds ignore the extra.

**Historical note:** this record predates the Task #49 bypass removal.
`$V launch --signed-in`, the `app.toprep.verification.SIGNED_IN` extra, and
`shell-routines.png`/`shell-routines.xml` are historical debug-shell artifacts,
not auth proof.

## Commands and results

Run from the repo root on the connected device:

```bash
.agents/skills/verify-toprep/verify.sh install
```

```text
> Task :app:assembleDebug UP-TO-DATE
BUILD SUCCESSFUL in 1s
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

```bash
.agents/skills/verify-toprep/verify.sh launch
```

```text
[verify-toprep] cold-launching app.toprep/.MainActivity (signed-in override: 0)
[verify-toprep] ready: signed-out entry showing 'Sign in coming soon'
```

```bash
.agents/skills/verify-toprep/verify.sh journey settings
```

Exit code 0; full output is recorded in [`journey.txt`](./journey.txt). Key
lines:

```text
[verify-toprep] PASS signed-out entry: message visible and no signed-in placeholder
[verify-toprep] PASS signed-in shell: Routines placeholder and four bottom-navigation labels visible
[verify-toprep] PASS settings defaults: Default rep style=Hypertrophy and fixed Weight unit=kg
[verify-toprep] PASS selection: UI shows Strength and DataStore stores STRENGTH
[verify-toprep] PASS process death: pidof app.toprep returned nothing
[verify-toprep] PASS persistence: cold relaunch restored Default rep style=Strength
[verify-toprep] datastore after select sha256:  9322a12eab16d8d57111177cb24e824d8ae0cf0e8d9231b1c6cfaf20da99678a
[verify-toprep] datastore after restart sha256: 9322a12eab16d8d57111177cb24e824d8ae0cf0e8d9231b1c6cfaf20da99678a
[verify-toprep] journey complete: evidence written to verification/evidence/foundation
```

Navigation recipe check (historical; predates the Task #49 bypass removal, so
`$V launch --signed-in` no longer exists and was not auth proof; not
screenshot-captured separately, the journey's screenshots and dumps cover the
signed-in shell and Settings):

```bash
V=.agents/skills/verify-toprep/verify.sh
$V launch --signed-in
$V tap-nav "History" && $V wait-text "History is coming soon"
$V tap-nav "Exercises" && $V wait-text "The exercise library is coming soon"
$V tap-nav "Settings" && $V wait-text "Default rep style" "Weight unit"
$V tap-nav "Routines" && $V wait-text "Routines are coming soon"
$V tap-nav "History" && $V wait-text "History is coming soon"
$V back && $V wait-text "Routines are coming soon"
```

Every command exited 0; the selected destination placeholder or Settings
content was visible at each step and Back returned to Routines.

```bash
.agents/skills/verify-toprep/verify.sh cleanup
```

```text
[verify-toprep] cleanup: force-stopped app.toprep and cleared its data on RX8X901H63M
[verify-toprep] cleanup leaves host evidence under verification/evidence/ untouched
```

After cleanup every generated screenshot, UI dump, DataStore copy, and the
journey output in this directory were still present; app data on the device was
cleared (`run-as app.toprep ls files/datastore` reported no such directory).

## Artifact index

| Artifact | Proof |
|---|---|
| `signed-out-entry.png`, `signed-out-entry.xml` | Cold launch without the debug extra shows the TopRep app bar, `Sign in coming soon`, and the Google Sign-In message, with no bottom navigation. |
| `shell-routines.png`, `shell-routines.xml` | Debug `--signed-in` launch shows the signed-in shell, Routines placeholder, and `Routines`/`History`/`Exercises`/`Settings` bottom-bar labels. Predates Task #49 bypass removal; not auth proof. |
| `settings-01-default-hypertrophy.png`, `.xml` | Settings reached from the bottom bar shows `Default rep style` = `Hypertrophy` on fresh data and read-only `Weight unit` = `kg`. |
| `settings-02-selected-strength.png`, `.xml` | After selecting `Strength` in the selector, the Settings row shows `Strength` and `Hypertrophy` is no longer visible. |
| `settings-datastore-after-select.preferences_pb`, `.strings.txt` | Stored DataStore value read through `run-as` contains `default_rep_style` and `STRENGTH`. |
| `settings-03-after-restart-strength.png`, `.xml` | After `am force-stop` and cold relaunch, Settings still shows `Default rep style` = `Strength`, with `Hypertrophy` absent. |
| `settings-datastore-after-restart.preferences_pb`, `.strings.txt` | Stored DataStore value still contains `default_rep_style` and `STRENGTH` after restart; byte-identical to the after-select copy (same SHA-256). |
| `journey.txt` | Full command output of the settings journey run, including doctor checks and device identity. |

The skill and feature map are in
[`.agents/skills/verify-toprep/`](../../../.agents/skills/verify-toprep/SKILL.md)
with the maintained feature index at
[`features/README.md`](../../../.agents/skills/verify-toprep/features/README.md).
