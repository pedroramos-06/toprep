# Settings

Settings lets a user choose the default rep style (Strength, Hypertrophy, or
Endurance), shows the fixed kg weight unit as read-only, persists the chosen
default rep style across process death and cold restart, and hosts the `Sign out`
and `Delete account` actions covered in [sign-out](./sign-out.md) and
[delete-account](./delete-account.md).

## Sub-features

- `settings-open` reaches the Settings screen from the bottom navigation bar
  and shows the current default rep style, weight unit, and app bar title.
- `settings-default-rep-style` starts at Hypertrophy on fresh app data and opens
  the selector with Strength, Hypertrophy, and Endurance.
- `settings-select-rep-style` writes the chosen style to DataStore and updates
  the visible value.
- `settings-weight-unit` shows Weight unit as `kg` with no click action.
- `settings-persistence` restores the chosen style after force-stop and cold
  relaunch, with the stored DataStore value still holding it.
- `settings-destructive-actions` shows `Sign out` and destructive
  `Delete account` actions at the bottom of the signed-in Settings screen; their
  dialogs are covered in [sign-out](./sign-out.md) and
  [delete-account](./delete-account.md).

## How to get to it (user POV)

- Open the signed-in shell and tap `Settings` in the bottom navigation bar.
- Tap the `Default rep style` row to open the selector, then tap an option.
- Force-stop and reopen TopRep, return to Settings, and read the restored value.

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on one authorized physical device.
- Fresh data starts with Hypertrophy: run `$V cleanup` before the run (the
  journey also clears data in its first step), with
  `V=.agents/skills/verify-toprep/verify.sh`.
- Complete real Google sign-in from the signed-out sign-in screen (or run
  `$V journey settings`, which drives sign-in, onboarding when shown, and the
  persistence steps below) to reach the signed-in shell. Run `$V cleanup` first
  for fresh data; the session must then be established by real sign-in.

- **Open Settings.** Run `$V tap-nav "Settings"` then
  `$V wait-text "Default rep style" "Hypertrophy" "Weight unit" "kg" "Sign out" "Delete account"`.
  The Settings screen shows Default rep style = `Hypertrophy`, Weight unit =
  `kg`, and the destructive-action entries.
- **Capture defaults.** Run `$V screenshot <dir>/settings-01-default-hypertrophy.png`
  and `$V dump <dir>/settings-01-default-hypertrophy.xml`.
- **Select Strength.** Run `$V tap-text "Default rep style"` then
  `$V wait-text "Strength" "Endurance"`. The selector popup shows all three
  styles. Then run `$V tap-text "Strength"`,
  `$V wait-text "Default rep style" "Strength"`, and
  `$V assert-no-text "Hypertrophy"`. The row now shows `Strength`.
- **Inspect stored value.** Run `$V datastore <dir>/settings-datastore-after-select`.
  It copies `toprep_settings.preferences_pb` and prints the strings view:
  `default_rep_style` followed by `STRENGTH`.
- **Capture selection.** Run `$V screenshot <dir>/settings-02-selected-strength.png`
  and `$V dump <dir>/settings-02-selected-strength.xml`.
- **Restart.** Run `adb shell am force-stop app.toprep`, then
  `$V launch --restored`, `$V tap-nav "Settings"`,
  `$V wait-text "Default rep style" "Strength"`, and
  `$V assert-no-text "Hypertrophy"`. The stored session restores the signed-in
  shell and the row still shows `Strength` after the cold relaunch; optionally
  verify the session with `$V session-state <dir>/settings-session-state.txt`.
- **Confirm stored value survived.** Run `$V datastore <dir>/settings-datastore-after-restart`;
  the strings view still contains `STRENGTH`.
- **Full journey.** Run `$V journey settings` (optionally with an evidence
  directory) to execute all steps above through real Google sign-in and write
  screenshots, XML dumps, DataStore copies, session state, and `journey.txt`
  into a fresh timestamped
  `verification/evidence/foundation/settings-run-<UTC timestamp>/` directory by
  default, leaving historical evidence untouched. Complete the Google account
  chooser on the phone when it opens.

## Gotchas

- Settings is reachable in the signed-in shell after real Google sign-in or a
  restored stored session; there is no auth bypass.
- The selector opens as a Compose popup window. While it is open, a UI dump
  contains only the menu items (`Strength`, `Hypertrophy`, `Endurance`), so wait
  for `Default rep style` again after choosing an option.
- Default rep style is `Hypertrophy` on fresh data. `verify.sh cleanup` clears
  DataStore; `verify.sh launch` and `verify.sh launch --restored` alone preserve
  it.
- Weight unit is fixed to `kg` and has no click action; there is no unit picker
  in V1.
- Settings loading is asynchronous; wait for the rows with `wait-text` rather
  than dumping once at launch.
- DataStore is protobuf; inspect it with `verify.sh datastore` (`strings` view)
  rather than reading the binary by eye.
- Historical foundation evidence: `verification/evidence/foundation/settings-*`
  from the 2026-12-24 SM-A155M (Android 16/API 36) run recorded in
  `verification/evidence/foundation/README.md` predates real-auth-only entry and
  is not auth proof. Task #50's live real-account run verified Settings open,
  Strength selection, DataStore `STRENGTH`, weight unit `kg`, and sign-out
  clearing in `verification/evidence/identity/sign-in-run-20261226T144328Z/`
  and the Task #50 section of the identity README.
