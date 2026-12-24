# TopRep

**Hit the top. Add the weight.**

TopRep is a native Android gym app that logs your lifts, tells you what to lift next, tracks PRs and progression, and turns each session into a shareable summary.

**Status:** pre-implementation — V1 specs approved.

## Documents

- [Confirmed intent](docs/intent/gym-app.md)
- [V1 capability map](spec/capability-map.md)
- Module specs:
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

The Gradle multi-module scaffold is in place (`:app` + `:domain`).

Toolchain pins are recorded at scaffold time: `compileSdk` 37.1, `targetSdk` 36, `buildTools` 37.0.0, and the JDK 17 toolchain. `compileSdk` tracks the newest API supported by the pinned AGP, `targetSdk` follows current Play requirements, and JDK 17 is the AGP 9 baseline and CI runtime; bump them together with the version catalog.

Quality gates live in [CONSTRAINTS.md](CONSTRAINTS.md). After cloning, run `npm run hooks:install` to enable the git hooks; use `npm run check:fast`, `check:task`, or `check:full` manually. CI runs each gate as a parallel job (floor guard, secrets, types, format lint, tests, coverage, Android Lint, Semgrep, dependency scan) on every PR and push to `main`.
