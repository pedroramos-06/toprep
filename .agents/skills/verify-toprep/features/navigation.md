# Top-level navigation

The signed-in shell exposes four top-level destinations — Routines, History,
Exercises, and Settings — through a bottom navigation bar; the first three show
feature placeholders, Settings shows the settings screen, and system Back from
another top-level destination returns to Routines.

## Sub-features

- `nav-routines` selects Routines and shows its placeholder and app bar title.
- `nav-history` selects History and shows its placeholder and app bar title.
- `nav-exercises` selects Exercises and shows its placeholder and app bar title.
- `nav-settings` selects Settings and shows the Settings screen content.
- `nav-back-routines` returns to Routines from another top-level destination on
  system Back.

## How to get to it (user POV)

- From the signed-in shell, tap a label in the bottom navigation bar:
  `Routines`, `History`, `Exercises`, or `Settings`.
- From History, Exercises, or Settings, press the system Back gesture/button to
  return to Routines.

## Driving it with verify-toprep

Preconditions:

- `verify.sh doctor` passes on the authorized device.
- A real signed-in session is active and the signed-in shell is visible (complete
  Google sign-in manually or with `$V journey sign-in`), with
  `V=.agents/skills/verify-toprep/verify.sh`.

- **History.** Run `$V tap-nav "History"` then
  `$V wait-text "History is coming soon"`. The top app bar title reads `History`,
  the History placeholder is visible, and the Routines placeholder is gone.
- **Exercises.** Run `$V tap-nav "Exercises"` then
  `$V wait-text "The exercise library is coming soon"`. The Exercises placeholder
  is visible and the History placeholder is gone.
- **Settings.** Run `$V tap-nav "Settings"` then
  `$V wait-text "Default rep style" "Weight unit"`. The Settings content is
  visible and the Settings bottom-bar item is selected.
- **Routines.** Run `$V tap-nav "Routines"` then
  `$V wait-text "Routines are coming soon"`. The Routines placeholder returns.
- **Back to Routines.** From History (`$V tap-nav "History"` and
  `$V wait-text "History is coming soon"`), run `$V back` then
  `$V wait-text "Routines are coming soon"`. The shell returns to Routines.
- **Proof.** Capture `$V screenshot <path>.png` and `$V dump <path>.xml` on the
  destination under test; the XML contains the destination title and visible
  copy named above.

## Gotchas

- `tap-nav` restricts matching to the bottom 20% of the screen because the
  selected destination's label also appears as the top app bar title.
- Destinations are available only in the signed-in shell, reachable through
  real Google sign-in or a restored stored session. There is no auth bypass.
- Tab navigation saves and restores per-destination state; do not assume a fresh
  screen after switching back to a tab.
- Placeholder copy lives in string resources; a copy change must update these
  commands and the feature map together.
- From Settings, system Back returns to Routines rather than to the previous tab
  because the shell pops to the start destination.
