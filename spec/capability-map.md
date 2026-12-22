# Capability Map: TopRep — V1

_Status: proposed — awaiting review. No module spec is written until this map is approved._

TopRep V1 is one product made of several independently testable capabilities. Once this map is approved, each module below gets its own spec at `spec/SPEC-<module-id>.md`.

| Module id | Responsibility | Depends on |
|---|---|---|
| `foundation` | Android app shell (Kotlin, Compose, Material 3, navigation), shared domain types, Supabase client configuration, Room database, offline-first sync engine, app settings (unit, default rep style) | — |
| `identity` | Google Sign-In via Supabase Auth, session lifecycle, sign-out, account deletion | `foundation` |
| `exercise-library` | Seeded built-in library + custom exercises; search/filter; exercise detail | `foundation` |
| `routines` | Create/edit/delete routines; ordered exercise slots (sets, rep range, weight increment); rep-style defaults and per-slot overrides | `exercise-library` |
| `progression-coach` | Pure double-progression engine: ladders keyed by exercise + rep range, next-target suggestions with reasons, hold/deload rules, increment rounding | `foundation` |
| `workout-logging` | Start a session from a routine, pre-filled coach targets, fast set logging, offline draft autosave, finish/save, history | `routines`, `exercise-library`, `progression-coach` |
| `progress-records` | Heaviest Weight and Best Set Volume PRs, estimated 1RM, per-exercise progression chart data | `exercise-library`, `workout-logging` |
| `session-share` | End-of-session summary (PRs, deltas, next targets) and shareable summary image via Android share sheet | `workout-logging`, `progress-records`, `progression-coach` |

**Build order:** `foundation` → `identity`, `exercise-library` → `routines` → `progression-coach` → `workout-logging` → `progress-records` → `session-share`

## Boundary notes

- `foundation` owns persistence and sync; feature modules never talk to Supabase directly.
- `progression-coach` and `progress-records` are pure Kotlin logic: no Android imports, no I/O, deterministic, unit-tested.
- `progression-coach` ladder identity = exercise + rep range. The same exercise with the same range shares one ladder across routines; different ranges are separate ladders. When a ladder has no history, the first session is a baseline. PRs and charts stay all-time per exercise.
- `session-share` renders data already computed by logging/records/coach; it owns no training rules.

## Shared V1 constraints (inherited by every module spec)

- **Platform:** native Android only, Kotlin + Jetpack Compose, minSdk 26.
- **Backend:** Supabase (Auth, Postgres with RLS, sync via supabase-kt). No custom server.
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

## Decisions

- 2026-12-22 — Capability map approved; module boundaries, dependencies, and build order unchanged. Open questions answered: images/demos, Google-only, kg, zero budget, accept free-tier pause.

## Remaining open questions (stack pass, before module specs)

1. **Media source:** choose an openly licensed exercise dataset (e.g. free-exercise-db, Everkinetic) and verify its license terms before bundling; fall back to original placeholder art if none is clean.
2. **Zero-budget distribution:** Play Store requires a one-time $25 developer fee. Unless that gets paid later, "live on the Play Store" in the intent becomes free distribution (e.g. GitHub Releases APK; F-Droid later).
3. **Library stack sign-off:** confirm the proposed library set (Kotlin/Compose, Hilt, Room, supabase-kt + Ktor, WorkManager sync, Coil, Vico, DataStore).
