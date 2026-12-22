# TopRep

**Hit the top. Add the weight.**

TopRep is a native Android gym app that logs your lifts, tells you what to lift next, tracks PRs and progression, and turns each session into a shareable summary.

**Status:** pre-implementation — V1 specs written, pending review.

## Documents

- [Confirmed intent](docs/intent/gym-app.md)
- [V1 capability map](spec/capability-map.md)
- Module specs (pending review):
  - [foundation](spec/SPEC-foundation.md)
  - [identity](spec/SPEC-identity.md)
  - [exercise-library](spec/SPEC-exercise-library.md)
  - [routines](spec/SPEC-routines.md)
  - [progression-coach](spec/SPEC-progression-coach.md)
  - [workout-logging](spec/SPEC-workout-logging.md)
  - [progress-records](spec/SPEC-progress-records.md)
  - [session-share](spec/SPEC-session-share.md)

## Planned stack

- Kotlin + Jetpack Compose (Android, minSdk 26)
- Supabase: Google Sign-In via Supabase Auth, Postgres with Row Level Security, offline-first sync
- Room as the on-device source of truth

## Development

No code yet. Build/test commands will be added by the `foundation` spec.
