# Statement of Intent — TopRep (Gym App)

_Status: confirmed (2026-12-22)_
_Source: interview-me session_

- **Outcome:** A public native Android gym app that logs weights and reps, builds routines from exercises, and goes beyond a ledger — it tells you what to lift next, shows progression and session PRs, and lets you share a session card.
- **User:** Lifters who log workouts in the gym and want guided progression — starting with the founder as the daily user.
- **Why now:** Build and own a logger rather than settle for existing apps that leave "what next?" to the user.
- **Success (3 months after launch):** Live on the Play Store, the founder has replaced their current logging app with it, ~20–50 real users logging a couple of sessions a week, and share cards going out. Retention over downloads.
- **Constraint:** Solo developer, part-time, no budget, Supabase backend, Android only.
- **Out of scope for v1:** iOS/web, in-app social feed or crew challenges, guided programs, RPE/autoregulation, AI coaching, gym equipment profiles/plate calculator, bodyweight/duration coach logic (loggable, but the coach covers weight × reps only), rest timer, scheduling, body measurements.

## V1 in scope

- **Accounts:** Google Sign-In via Supabase Auth, cloud sync, offline logging
- Built-in exercise library + custom exercises
- Routines (ordered exercises with sets, rep range, increment)
- Session logging with coach targets pre-filled, fast set completion
- Progression Coach: double progression, ladders keyed by exercise + rep range (shared across routines when the range matches), visible reason, editable/overridable, deload suggestion after repeated misses
- PRs: Heaviest Weight and Best Set Volume (single set, warm-ups excluded); estimated 1RM as the progression-chart metric; PRs/charts all-time per exercise
- End-of-session summary with PRs, deltas, and next-session targets, plus a shareable summary image via the Android share sheet
