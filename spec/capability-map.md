# Capability Map: TopRep — V1

_Status: approved (2026-12-22); module specs approved (2026-12-23) and live alongside this map at `spec/SPEC-<module-id>.md`._

TopRep V1 is one product made of several independently testable capabilities. Each module below has its own spec; the map stays the index.

| Module id | Responsibility | Depends on |
|---|---|---|
| `foundation` | Android app shell (Kotlin, Compose, Material 3, navigation), shared domain types, Supabase client configuration, Room database, offline-first sync engine, app settings (unit, default rep style) | — |
| `identity` | Google Sign-In via Supabase Auth, session lifecycle, sign-out, account deletion | `foundation` |
| `exercise-library` | Seeded built-in library + custom exercises; search/filter; exercise detail | `foundation` |
| `routines` | Create/edit/delete routines; ordered exercise slots (sets, rep range, weight increment); rep-style defaults and per-slot overrides | `exercise-library` |
| `progression-coach` | Pure double-progression engine: ladders keyed by exercise + rep range, next-target suggestions with reasons, hold/deload rules, increment rounding | `foundation` |
| `workout-logging` | Start a session from a routine, pre-filled coach targets, fast set logging, offline draft autosave, finish/save, history | `routines`, `exercise-library`, `progression-coach` |
| `progress-records` | Heaviest Weight and Best Set Volume PRs, estimated 1RM, per-exercise progression chart data, working-volume/session comparison helpers | `exercise-library`, `workout-logging` |
| `session-share` | End-of-session summary (PRs, deltas, next targets) and shareable summary image via Android share sheet | `workout-logging`, `progress-records`, `progression-coach` |

**Build order:** `foundation` → `identity`, `exercise-library` → `routines` → `progression-coach` → `workout-logging` → `progress-records` → `session-share`

## Boundary notes

- `foundation` owns persistence and sync; feature modules never talk to Supabase directly.
- `progression-coach` and `progress-records` are pure Kotlin logic: no Android imports, no I/O, deterministic, unit-tested.
- `progression-coach` ladder identity = exercise + rep range. The same exercise with the same range shares one ladder across routines; different ranges are separate ladders. When a ladder has no history, the first session is a baseline. PRs and charts stay all-time per exercise.
- `session-share` renders data already computed by logging/records/coach; it owns no training rules.

## Shared V1 constraints (inherited by every module spec)

- **Platform:** native Android only, Kotlin + Jetpack Compose, minSdk 26.
- **Stack (approved):** Kotlin + Compose/Material 3; Hilt; Room + DataStore; supabase-kt + Ktor; WorkManager; Coil 3; Vico; Credential Manager; Gradle modules `:app` + pure `:domain`; JUnit 4 + Truth + Turbine + Robolectric + Compose UI tests; Android Lint + ktlint via Spotless. Versions pinned in the version catalog at scaffold time.
- **Backend:** Supabase (Auth, Postgres with RLS, sync via supabase-kt). No custom server.
- **Distribution (approved):** zero budget — signed APK via GitHub Releases; Play Store is optional only if the $25 fee is ever paid.
- **Offline-first:** Room is the local source of truth; every write works offline and syncs later; client-generated IDs; sync details belong to the `foundation` spec.
- **PR rules:** warm-up sets excluded; Best Set Volume = weight × reps of one working set.
- **Accounts:** Google Sign-In only for v1 (no email/password).
- **Units:** kg only in v1.
- **Library media:** built-in entries include images/demos (openly licensed media only; attribution where required).
- **Spend:** zero budget — no paid services, no Play Console fee unless this constraint changes.
- **Name:** `TopRep` for now; application id `app.toprep` (provisional).
- **Supabase free tier:** accepted; projects pause after a week of inactivity — recorded as a launch risk.
- **Front-end design:** visual direction, palette, type, and tokens come from `impeccable` (Operate mode) → `DESIGN.md`; UI is Material 3 + a small in-house design-system layer, one open icon family as vector drawables, one bundled OFL font.
- **Live-app verification:** "done" for user-facing features includes evidence from the project-local `verify-toprep` skill (created with `create-verification-skill` once the first runnable slice exists, kept current with `maintain-verification-skill`).
- **Formal verification:** `create-formal-verification-skill` targets the offline sync protocol first (TLA+ model check, read via `statechart`); the progression/PR rules are the second candidate (property-based tests over pure Kotlin functions). The sync protocol is designed as a pure state machine with a thin Android/WorkManager adapter so the model stays true to the code.

## Module specs

- [SPEC-foundation.md](SPEC-foundation.md)
- [SPEC-identity.md](SPEC-identity.md)
- [SPEC-exercise-library.md](SPEC-exercise-library.md)
- [SPEC-routines.md](SPEC-routines.md)
- [SPEC-progression-coach.md](SPEC-progression-coach.md)
- [SPEC-workout-logging.md](SPEC-workout-logging.md)
- [SPEC-progress-records.md](SPEC-progress-records.md)
- [SPEC-session-share.md](SPEC-session-share.md)

## Decisions

- 2026-12-22 — Capability map approved; module boundaries, dependencies, and build order unchanged. Open questions answered: images/demos, Google-only, kg, zero budget, accept free-tier pause.
- 2026-12-22 — Stack approved with icons (one open family as vector drawables), M3 + in-house design-system layer, bundled OFL font; zero-budget distribution via GitHub Releases; `impeccable` owns `DESIGN.md`; live-app and formal verification skills adopted (sync protocol first, coach/PR invariants second).
- 2026-12-22 — Module specs written; pending human review before planning.
- 2026-12-23 — Module specs approved by Pedro; planning can start with `foundation`.

## Open items at implementation time

1. **Media source:** choose an openly licensed exercise dataset (e.g. free-exercise-db, Everkinetic) and verify license terms; record in `docs/licensing.md`; fall back to original placeholder art if none is clean.
2. **Account setup:** create Supabase project (`<ref>`, URL, anon key) and Google OAuth client IDs; deploy `delete-account` function with service-role secret.
3. **Design pass:** run `impeccable` (Operate mode) to produce `DESIGN.md` before UI tokens/components are built.
