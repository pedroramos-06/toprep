# TopRep

**Hit the top. Add the weight.**

TopRep is a native Android gym app that logs your lifts, tells you what to lift next, tracks PRs and progression, and turns each session into a shareable summary.

**Status:** pre-implementation — intent confirmed, specs in progress.

## Documents

- [Confirmed intent](docs/intent/gym-app.md)
- [V1 capability map](spec/capability-map.md) — pending review
- Module specs (`spec/SPEC-<module-id>.md`) — written after the capability map is approved

## Planned stack

- Kotlin + Jetpack Compose (Android, minSdk 26)
- Supabase: Google Sign-In via Supabase Auth, Postgres with Row Level Security, offline-first sync
- Room as the on-device source of truth

## Development

No code yet. Build/test commands will be added by the `foundation` spec.
