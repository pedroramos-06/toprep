# Agent Instructions — TopRep

Read `CONSTRAINTS.md` before writing code. Do not weaken it to make a change pass.

## Project

TopRep is a native Android gym app (Kotlin + Jetpack Compose, minSdk 26) that logs lifts, suggests next targets via a double-progression coach, tracks PRs/progression, and shares session summaries. Solo developer, zero budget, Android only, kg only, V1 offline-first with Supabase sync.

**Current state:** pre-implementation — specs approved. There are no Kotlin sources, Gradle build, or `gradlew` yet. The `:domain` and `:app` modules are planned in `spec/SPEC-foundation.md`.

## Sources of truth

Read only the relevant slice for the task; do not load every spec at once.

| Need | File |
|---|---|
| Product summary (positioning, constraints, accessibility) | `PRODUCT.md` |
| Product intent, V1 scope, out-of-scope | `docs/intent/gym-app.md` |
| Module boundaries, dependencies, build order, shared stack | `spec/capability-map.md` |
| Current module requirements (pick one) | `spec/SPEC-<module-id>.md` |
| Shared stack, project structure, sync/data rules, code style | `spec/SPEC-foundation.md` |
| Enforced quality bar and check lifecycle | `CONSTRAINTS.md` |
| Visual direction/tokens (once created) | `DESIGN.md` |
| Live-app verification on a physical phone | `.agents/skills/verify-toprep/` |
| Sync protocol formal check (TLA+) | `.agents/skills/verify-sync-formal/` |

Modules and build order: `foundation` → `identity`, `exercise-library` → `routines` → `progression-coach` → `workout-logging` → `progress-records` → `session-share`.

Boundary rules from the capability map:
- `:domain` is pure Kotlin/JVM: no Android imports, no I/O; deterministic and unit-tested.
- `foundation` owns persistence and sync; feature modules never call Supabase directly.
- `progression-coach` and `progress-records` are pure logic; `session-share` owns no training rules.

## Tech stack (planned; pin at scaffold time)

- Kotlin, Jetpack Compose + Material 3, type-safe Navigation Compose, ViewModel + StateFlow, Compose Resources.
- Hilt, Gradle Kotlin DSL + version catalog (`gradle/libs.versions.toml`), KSP; modules `:app` + `:domain`.
- Room (schemas exported to `app/schemas/`), DataStore Preferences, supabase-kt + Ktor, WorkManager.
- Coil 3, Vico, Credential Manager, kotlinx.serialization, FileProvider.
- Tests: JUnit 4 + Truth, `kotlinx-coroutines-test`, Turbine, Robolectric, Compose UI tests; fakes first, MockK only if needed.
- Tooling: ktlint via Spotless, Android Lint; TLA+ and Maestro/adb are dev-only.
- No dynamic versions. No `material-icons-extended`, no third-party UI kit.

## Task tracking

- **Canonical task list:** GitHub Issues, one issue per task, with the GitHub Project board as the status view. Do **not** create `tasks/todo.md` in this repo.
- **Plans:** `docs/plans/<module-id>.md` holds architecture decisions, risks, and ordering. Its Task List section is an ordered index of issue links/IDs — not a duplicate checklist.
- **Issue format:** Description, Acceptance criteria (checkboxes), Verification, Dependencies, Files likely touched, Estimated scope (the task structure from `planning-and-task-breakdown`).
- **Organization:** one milestone per module (`foundation`, `identity`, ... in build order); labels `task` plus `module:<id>` (and `checkpoint` for checkpoint gates); dependency links via "blocked by" / task lists. Closing an issue means done — status lives on the Project board, not in markdown.
- **Agent access:** use `gh issue list/view/create/close` and `gh issue edit` (repo `pedroramos-06/toprep`). The Project board is `TopRep` (user project #2); create issues with `gh issue create --project TopRep` or add them via `gh project item-add 2 --owner pedroramos-06 --url <issue-url>`. `gh` is authenticated with the `project` scope.

## Commands

Working today (pre-scaffold):

```bash
npm run hooks:install     # once per clone: git config core.hooksPath .githooks
npm run check:fast        # floor guard, gitleaks, types, lint (runs at commit via pre-commit hook)
npm run check:task        # fast + JVM tests + changed-line/sync coverage (pre-push)
npm run check:full        # task + Android Lint + Semgrep + osv-scanner (CI)
npm run check:floor       # diff-scoped CONSTRAINTS.md floor check
npm run check:secrets     # gitleaks
```

After the Gradle scaffold (see `spec/SPEC-foundation.md`):

```bash
./gradlew assembleDebug
./gradlew installDebug
./gradlew test
./gradlew :domain:test
./gradlew connectedDebugAndroidTest
./gradlew lintDebug
./gradlew spotlessCheck
./gradlew spotlessApply
```

Supabase (backend tasks only):

```bash
supabase link --project-ref <ref>
supabase db push
supabase functions deploy delete-account
```

Until Kotlin sources exist, Gradle-backed checks report "deferred until scaffold" and exit 0.

## Code conventions

From `spec/SPEC-foundation.md`:
- 4-space indent, trailing commas, no wildcard imports, no unused code.
- Immutable `data class` / `sealed interface` models shared from `:domain`; no Android types or I/O in `:domain`.
- Package-by-feature under `app/src/main/java/app/toprep/feature/<id>/`; shared UI in `core/`.
- Public functions have explicit return types; business rules live in pure functions, not composables or ViewModels.
- Sealed UI state (`Loading` / `Empty` / `Content` / `Error`) and `Result`-style data errors.
- User-facing strings live in resources; no hard-coded UI copy; no crashes offline.
- Data/sync rules: client-generated UUID v4 IDs; weights in kg as `Double` rounded to 3 decimals; UTC ISO-8601 times (ms); local writes set `PENDING` immediately; deletes are tombstones; all sync merges go through the pure `:domain/sync` state machine with LWW `(updated_at, updated_by)`.
- Before building UI tokens/components, `DESIGN.md` must exist from an `impeccable` (Operate mode) pass.

Pattern to copy (`domain/src/main/kotlin/app/toprep/domain/sync/Version.kt` in the spec):

```kotlin
data class RecordVersion(
    val updatedAt: Instant,
    val deviceId: String,
) : Comparable<RecordVersion> {
    override fun compareTo(other: RecordVersion): Int =
        compareValuesBy(this, other, { it.updatedAt }, { it.deviceId })
}

fun resolveMerge(local: SyncRecord, remote: SyncRecord): MergeOutcome =
    when (local.version.compareTo(remote.version)) {
        1 -> MergeOutcome.KeepLocal
        -1 -> MergeOutcome.TakeRemote(remote)
        else -> MergeOutcome.NoOp
    }
```

## Boundaries

- **Always:** run the constraint checks (fast after edits, task at task end); keep `:domain` free of Android imports; route user-data writes through aggregate sync conventions; store weights in kg; follow `DESIGN.md` tokens once it exists; record verification evidence for user-facing changes.
- **Ask first:** adding or changing dependencies; DB schema, migrations, RLS, or RPC changes; changing sync conventions or `schema_version`; adding a Gradle module; changing visual direction in `DESIGN.md`; changing distribution/signing; implementing a module whose spec has not been reviewed/accepted.
- **Never:** commit secrets, keystores, service-role keys, or OAuth client secrets; put `service_role` or admin credentials in the app; log ID/session tokens; call Supabase from composables or feature UI; bypass `sync_apply` with direct table writes; hand-edit exported Room schemas; use floating dependency versions; add `material-icons-extended` or a third-party UI kit.
- **Floor (no exceptions without a tracked exception in `CONSTRAINTS.md`):** no new suppression comments (`@Suppress`, `ktlint-disable`, `@ts-ignore`, `nosemgrep`, etc.); no unimplemented stubs (`TODO()`, `NotImplementedError`, empty `catch {}`); no skipped/deleted tests or removed assertions without a reason in the commit message; no secrets in source; never weaken `CONSTRAINTS.md`.

## Quality gates

Lifecycle (details in `CONSTRAINTS.md`):
- **Every commit:** `check:fast` (floor, secrets, types, lint). The `.githooks/pre-commit` hook runs it automatically on the finished tree and blocks the commit on failure.
- **Task end:** `check:task` (adds JVM tests and coverage).
- **Review / CI:** `check:full` (adds Android Lint, Semgrep, dependency scan).
- **Numbers:** changed lines in `app/` and `domain/` ≥ 80% covered; `domain/sync` branch coverage ≥ 95%; zero high/critical dependency vulnerabilities; zero Semgrep ERROR/HIGH/CRITICAL findings. Warning windows and deferral logic live in `scripts/`.

Do not bypass hooks with `--no-verify`; CI is the backstop. If a check fails, fix the code or route a legitimate exception through `CONSTRAINTS.md` — never suppress, stub, skip, or weaken the rule.

## Workflow reminders

- Follow the spec for the module you are touching; if requirements are missing or conflict with existing code, stop and ask rather than inventing behavior.
- **Verification skills:** run `.agents/skills/verify-sync-formal/check.sh` before closing any change to sync versioning, merge logic, push/pull planning, the sync engine/effect applier, or `sync_apply`; run `.agents/skills/verify-toprep/` on a connected physical Android phone for user-facing changes and checkpoint evidence.
- Do not implement out-of-scope V1 features listed in `docs/intent/gym-app.md` or the module spec.
- Open items to resolve at implementation time are listed in `spec/capability-map.md` (media license, Supabase/OAuth setup, `DESIGN.md` pass).
- **Device-backed checks:** any task whose Verification includes `installDebug`, `connectedDebugAndroidTest`, or a manual launch needs a physical Android phone. Ask the user to connect it via USB (File transfer mode, USB debugging authorized; `adb devices` must show `device`) **before launching the task** — do not spin up an emulator or hand off to another machine unless the user asks. `adb` lives in the Android SDK `platform-tools` directory; no Android Studio is needed. Run the checks on that device, then record the device model, Android/API level, exact commands and results, and a launch screenshot for UI work on the task/checkpoint issue. Check only the gates actually verified; if no phone is connected, leave those boxes unchecked, report the gap, and let #18 (`verify-toprep`) own any live-evidence follow-up.
