# Implementation Plan: Foundation

Source spec: `spec/SPEC-foundation.md`

Task list is tracked as GitHub Issues in `pedroramos-06/toprep` (milestone `foundation`, labels `task`/`checkpoint` + `module:foundation`) on Project `TopRep` (#2). Native GitHub issue relationships are used: every task/checkpoint has its `blocked by` links, issue types are set (`Task` for work/gates, `Feature` for the umbrella), and hierarchy is three levels — [#23 Foundation module tracking](https://github.com/pedroramos-06/toprep/issues/23) is the parent of the four checkpoint gates, and each checkpoint is the parent of its phase tasks (#3-#5 under #19, #6-#9 under #20, #10-#16 under #21, #17-#18 under #22). The Task List below is the ordered index; acceptance criteria, verification steps, dependencies, and likely files live on each issue.

## Overview

Build the shared base for TopRep V1: a runnable Android app shell and design-system foundation, pure sync primitives/state machine in `:domain`, Room + DataStore persistence, Supabase schema/RLS/RPC and client, a WorkManager sync runner, and the formal/live-app verification hooks. The module is done when a debug build installs, signed-out entry and signed-in shell placeholders render, settings and offline writes survive restarts, sync is idempotent through the pure state machine, and both verification skills exist with evidence.

## Dependency Graph

```text
#3 Scaffold (Gradle, :app + :domain, catalog, checks)
 ├── #4 Pure RecordVersion + LWW merge
 │    └── #5 Pure sync state machine
 │         ├── #15 Sync engine adapter ←── #12 Local aggregate repo ←── #10 Settings DataStore
 │         │        │                       ▲                ▲           ▲
 │         │        │                       │                │           │
 │         │        └── #14 Supabase client ←── #13 Migrations/RLS/sync_apply
 │         │                     │                            │
 │         │                     └──────────────┬─────────────┘
 │         │                                    └── #16 WorkManager worker/scheduler
 │         └── #17 TLA+ formal verification
 ├── #6 DESIGN.md (impeccable, human review)
 │    └── #7 Tokens/theme/font/icons
 │         └── #8 Shared components
 │              └── #9 App shell + navigation
 │                   └── #10 Settings DataStore + Settings screen
 │                        └── #18 verify-toprep skill + evidence
 ├── #11 Room mirrors + sync_state + schema
 │    └── #12 Local aggregate repository
 └── #13 Supabase migrations/RLS/sync_apply
      └── #14 Supabase client + remote data source
```

Ordering follows the vertical path at each phase: scaffold and prove pure sync first, then produce the design pass and a launchable shell, then connect one persistence/sync slice end to end (settings -> Room write path -> remote contract -> sync engine -> WorkManager), and finish with verification hooks. Backend migration (#13) carries an explicit "ask first" gate per repo rules.

## Architecture Decisions

- `:domain` stays pure Kotlin/JVM: sync primitives, LWW comparator, and state machine have no Android imports or I/O; clock/device id are injected.
- The sync state machine decides effects; the `:app` adapter executes and persists them. This keeps the TLA+ target aligned with production code.
- Aggregate documents (`custom_exercises`, `routines`, `sessions`) mirror remote tables in Room with `sync_state`; every local write sets `updated_at`, `updated_by`, and `PENDING` immediately; deletes are tombstones.
- Supabase writes go only through `sync_apply`; RLS restricts selects to the owner and table writes are revoked from client roles. No secrets or service-role key in the app.
- `DESIGN.md` from the `impeccable` Operate pass is a blocking predecessor for UI tokens/components, with human review of the visual direction.
- Version catalog pins all dependency versions; no dynamic versions, `material-icons-extended`, or third-party component kit.
- WorkManager uses a unique debounced job with a network constraint, triggered on app start and via sign-in hooks; the UI never blocks on sync.
- Supabase CLI + SQL migrations committed in `supabase/migrations/` are the source of truth; project setup/linking is a prerequisite inside #13.
- Constraints checks activate with Gradle (`check:fast` -> types/lint, `check:task` -> tests+coverage, `check:full` adds Android Lint/Semgrep/deps).

## Task List

### Phase 1: Scaffold and pure sync core
Checkpoint parent: [#19 Checkpoint: Scaffold and pure sync core](https://github.com/pedroramos-06/toprep/issues/19)
- [#3 Scaffold Gradle multi-module Android project and quality gates](https://github.com/pedroramos-06/toprep/issues/3)
- [#4 Implement pure sync versioning and LWW merge in :domain](https://github.com/pedroramos-06/toprep/issues/4)
- [#5 Implement pure sync state machine in :domain/sync](https://github.com/pedroramos-06/toprep/issues/5)

### Phase 2: Design and app shell
Checkpoint parent: [#20 Checkpoint: Design and app shell](https://github.com/pedroramos-06/toprep/issues/20)
- [#6 Produce DESIGN.md with impeccable (Operate mode)](https://github.com/pedroramos-06/toprep/issues/6)
- [#7 Implement design tokens, light/dark theme, bundled font, and vector icons](https://github.com/pedroramos-06/toprep/issues/7)
- [#8 Implement shared design-system components with UI tests](https://github.com/pedroramos-06/toprep/issues/8)
- [#9 Build app shell, splash, navigation, and signed-out/signed-in placeholders](https://github.com/pedroramos-06/toprep/issues/9)

### Phase 3: Data, sync, and settings
Checkpoint parent: [#21 Checkpoint: Data, sync, and settings complete](https://github.com/pedroramos-06/toprep/issues/21)
- [#10 Persist app settings in DataStore and wire Settings screen](https://github.com/pedroramos-06/toprep/issues/10)
- [#11 Add Room aggregate mirrors, sync_state, DAOs, and exported schema](https://github.com/pedroramos-06/toprep/issues/11)
- [#12 Add local aggregate repository with pending writes and tombstones](https://github.com/pedroramos-06/toprep/issues/12)
- [#13 Create Supabase migrations, RLS, sync_apply RPC, and storage bucket](https://github.com/pedroramos-06/toprep/issues/13)
- [#14 Add Supabase client and sync remote data source](https://github.com/pedroramos-06/toprep/issues/14)
- [#15 Build sync engine adapter around the pure state machine](https://github.com/pedroramos-06/toprep/issues/15)
- [#16 Add WorkManager sync worker, scheduler, triggers, and retry policy](https://github.com/pedroramos-06/toprep/issues/16)

### Phase 4: Verification hooks
Checkpoint parent: [#22 Checkpoint: Foundation complete](https://github.com/pedroramos-06/toprep/issues/22)
- [#17 Create TLA+ sync formal-verification harness and skill](https://github.com/pedroramos-06/toprep/issues/17)
- [#18 Create verify-toprep live-app verification skill and first evidence](https://github.com/pedroramos-06/toprep/issues/18)

## Parallelization Opportunities

- Safe in parallel after #3: pure sync work (#4 -> #5), design pass (#6 -> #7 -> #8 -> #9), and backend migrations (#13) once approved.
- Safe in parallel after #10/#11: #12 local repository and #14 remote client (shared contract is the spec's sync RPC/aggregate shape).
- Sequential: #15 needs #5/#12/#14; #16 needs #15; #18 needs #9/#10; #17 needs #5.

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Supabase project/ref, Google OAuth client IDs, and actual URL/anon key are not set up yet | High | Use local build config placeholders and fakes/mock HTTP for tests; keep secrets out of git; defer real deployment until credentials exist |
| DB schema/RLS/RPC changes need human approval | High | #13 stops for review before `supabase db push`; document isolation verification before closing |
| Sync state machine diverges from formal model or adapter hides logic | High | Keep all decisions in `:domain/sync`, adapter only executes effects; #17 models the same transitions; ≥95% branch coverage gate |
| Design pass may alter UI direction late | Med | #6/#7 gate UI work; human reviews `DESIGN.md` before tokens/components |
| Coverage/lint warning windows hide failures | Med | Run `check:task`/`check:full` and enforce thresholds from first commit; no suppressions/stubs/skipped tests |
| Emulator/Play services unavailable for UI/live verification | Med | Use Robolectric/Compose tests for CI-able parts; record live evidence on an emulator when available |
| SDK/JDK versions may shift with Play requirements | Low | Pin compile/target SDK and JDK 17 at scaffold time in catalog/build files and document the choice |

## Open Questions

- Supabase project `<ref>`, URL, and anon key must be created before #13/#14 can run against the hosted project; #13 includes the CLI link/setup prerequisite.
- Resolved at scaffold time (#3): `compileSdk` 37.1, `targetSdk` 36, `buildTools` 37.0.0, and JDK 17 toolchain; rationale is recorded in [README](../../README.md).
- Font and icon licenses chosen in #6 must be recorded in `docs/licensing.md`.
- Human approval of `DESIGN.md` (#6) and of Supabase migrations (#13) before dependent work proceeds.
