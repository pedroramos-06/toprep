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

## Local configuration

Build-time configuration lives in a gitignored `.env` file at the repo root (or environment variables; `local.properties` is also read). Never commit these values. Add keys in `KEY=value` form:

- `SUPABASE_URL` — Supabase project URL
- `SUPABASE_PUBLISHABLE_KEY` — Supabase publishable key; service-role/secret keys are rejected
- `GOOGLE_SERVER_CLIENT_ID` — Google OAuth server client ID used for sign-in
- `PRIVACY_POLICY_URL` — HTTPS link to the privacy policy
- `TERMS_URL` — HTTPS link to the terms of service

Identity values are validated at runtime with typed config errors when missing or malformed; the build still succeeds with empty values so local builds work without real credentials.

## Development

The Gradle multi-module scaffold is in place (`:app` + `:domain`).

Toolchain pins are recorded at scaffold time: `compileSdk` 37.1, `targetSdk` 36, `buildTools` 37.0.0, and the JDK 17 toolchain. `compileSdk` tracks the newest API supported by the pinned AGP, `targetSdk` follows current Play requirements, and JDK 17 is the AGP 9 baseline and CI runtime; bump them together with the version catalog.

Quality gates live in [CONSTRAINTS.md](CONSTRAINTS.md). After cloning, run `npm run hooks:install` to enable the git hooks; use `npm run check:fast`, `check:task`, or `check:full` manually. CI runs each gate as a parallel job (floor guard, secrets, types, format lint, tests, coverage, Android Lint, Semgrep, dependency scan) on every PR and push to `main`.
