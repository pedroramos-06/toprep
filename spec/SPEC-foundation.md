# Spec: Foundation — TopRep V1

_Module id: `foundation` · Depends on: — · Status: approved (2026-12-23)_

## Objective

Build the shared base every other module stands on: a runnable Android app shell, the design-system foundation, dependency injection, local persistence with an offline-first sync engine, Supabase wiring, settings, and the verification/design hooks.

Success means a debug build installs on an emulator, the signed-out entry point appears, an offline write survives process death and syncs later through a pure sync state machine, settings persist, and the sync protocol has a formal-verification harness.

## Tech Stack (shared by every module)

- **Gradle modules:** `:app` (Android app, package `app.toprep`) and `:domain` (pure Kotlin/JVM, no Android imports).
- **Language/UI:** Kotlin, Jetpack Compose + Material 3, type-safe Navigation Compose, ViewModel + StateFlow, Compose Resources.
- **Design:** `DESIGN.md` at repo root, produced with `impeccable` (Operate mode) **before** theme tokens or shared components are implemented. Material 3 tokens + a small in-house design-system layer. One open icon family (Lucide or Phosphor) imported as vector drawables; one bundled OFL font. No third-party component kit, no `material-icons-extended`.
- **DI/build:** Gradle Kotlin DSL + version catalog (`gradle/libs.versions.toml`), KSP, Hilt + `hilt-navigation-compose` + `hilt-work`.
- **Front-end libraries:** Compose BOM, `material3`, `navigation-compose`, `activity-compose`, `lifecycle-runtime-compose`, `lifecycle-viewmodel-compose`, `core-ktx`, `core-splashscreen`, `browser` (Custom Tabs), Coil 3 (`coil-compose`, `coil-network-okhttp`, `coil-gif`), Vico (`compose-m3`), FileProvider.
- **Local/backend:** Room (+ KSP, schemas exported to `app/schemas/`), DataStore Preferences, `supabase-kt` (`auth-kt`, `postgrest-kt`, `storage-kt`), Ktor (OkHttp engine), kotlinx.serialization, Android Credential Manager + `googleid`, WorkManager.
- **Testing:** JUnit 4 + Truth, `kotlinx-coroutines-test`, Turbine, Robolectric, Compose UI test (`ui-test-junit4`, `ui-test-manifest`), fakes; MockK only if needed.
- **Tooling:** ktlint via Spotless, Android Lint; TLA+ toolchain and a Maestro-or-adb harness are dev-only.
- **Versions:** pinned in the version catalog at scaffold time from current stable releases; no dynamic versions. Min SDK 26; compile/target SDK and JDK (17 toolchain) pinned at scaffold time.
- **Backend:** Supabase free tier — Auth (Google only), Postgres with RLS, Storage bucket `exercise-media` (public read), one Edge Function `delete-account`.
- **Distribution:** zero budget — signed APK via GitHub Releases (Play Store optional only if the $25 fee is ever paid).
- **Scope:** Android only, kg only, no paid services.

## Commands

```bash
./gradlew assembleDebug                 # build debug APK
./gradlew installDebug                  # install on running emulator/device
./gradlew test                          # all JVM unit tests (:app + :domain)
./gradlew :domain:test                  # fast pure-domain tests
./gradlew connectedDebugAndroidTest     # Compose UI / instrumented tests (emulator required)
./gradlew lintDebug                     # Android Lint
./gradlew spotlessCheck                 # ktlint check
./gradlew spotlessApply                 # auto-format
supabase link --project-ref <ref>       # link hosted project
supabase db push                        # apply migrations in supabase/migrations
supabase functions deploy delete-account
supabase start                          # optional local stack (Docker)
```

## Project Structure

```text
app/
  src/main/java/app/toprep/
    TopRepApplication.kt, MainActivity.kt
    core/design/        # Theme, tokens, typography, icons, shared components
    core/navigation/    # NavHost, type-safe routes, signed-in shell
    core/ui/            # Shared UI helpers, formatters, offline banner
    data/local/         # Room database, aggregate entities, DAOs
    data/remote/        # Supabase client + data sources
    data/sync/          # WorkManager worker + adapter around pure sync machine
    data/settings/      # DataStore: default rep style, device id, sync watermarks
    di/                 # Hilt modules
    feature/<id>/       # auth, library, routines, logging, progress, share
  src/test/java/app/toprep/         # unit tests + Robolectric
  src/androidTest/java/app/toprep/  # Compose UI tests
  schemas/              # Room schema JSON exports
  src/main/assets/library/          # Bundled built-in exercise seed (owned by exercise-library)
domain/
  src/main/kotlin/app/toprep/domain/
    model/              # Exercise, Routine, RoutineSlot, Session, SessionExercise, SetLog, enums
    coach/              # progression-coach engine
    records/            # progress-records calculators + session comparison helpers
    sync/               # pure sync merge/state machine
  src/test/kotlin/app/toprep/domain/
supabase/
  migrations/           # tables, RLS, sync_apply(), storage bucket
  functions/delete-account/index.ts
spec/                   # capability map + module specs
docs/                   # intent, licensing.md
DESIGN.md               # visual source of truth (impeccable output)
verification/           # TLA+ sync model (formal-verification skill)
.agents/skills/verify-toprep/   # live-app verification skill (after first runnable slice)
```

## Data, Sync, and Settings Conventions

- **Aggregate documents.** Synced user data lives in three remote tables: `custom_exercises`, `routines`, `sessions`. Each row: `id uuid` (client-generated UUID v4), `user_id uuid`, `data jsonb`, `schema_version int`, `updated_at timestamptz`, `deleted_at timestamptz null`, `updated_by uuid` (device id).
- **Local Room mirrors** each remote table plus `sync_state` (`PENDING` / `SYNCED`). UI reads only Room. Every local write updates `data`, `updated_at` (UTC, ms precision), `updated_by`, and sets `PENDING` immediately. Deletes are tombstones (`deleted_at`), never hard deletes; UI filters tombstones.
- **Last-write-wins:** compare `(updated_at, updated_by)` lexicographically; larger wins; equal is a no-op. Deletes participate as tombstones. Clock and device id are injected so tests control them.
- **Sync run** (WorkManager unique job with network constraint, debounced; also triggered on sign-in and app start):
  1. **Push:** for each `PENDING` local row, call RPC `sync_apply(p_kind, p_id, p_data, p_schema_version, p_updated_at, p_deleted_at, p_updated_by)`. The RPC checks `auth.uid()`, applies the same LWW comparator server-side, stores the winner, and returns the canonical row. Client marks `SYNCED` if accepted, or overwrites local with the canonical row if the server wins.
  2. **Pull:** per kind, fetch rows with `updated_at >= watermark`; merge with local via the same LWW comparator; advance watermark to max remote `updated_at`. Re-pulling an overlapping timestamp is safe (idempotent).
  3. The **pure state machine** in `:domain/sync` decides merges, applied outcomes, and watermarks; the `:app` adapter only executes effects and persists. This machine is the formal-verification target.
- **RLS:** enabled on every table. Users may `select` only their own rows; table writes are revoked from client roles — writes go only through `sync_apply`, which enforces ownership and an allow-list of aggregate kinds. Storage bucket `exercise-media` is public-read, write-restricted to service role/dashboard.
- **IDs & numbers:** IDs are client UUID v4 strings. Weights are kilograms as `Double` rounded to 3 decimals; display trims trailing zeros. Times are ISO-8601 UTC instants (ms).
- **Settings (DataStore):** `deviceId` (install-scoped UUID), `defaultRepStyle` (`STRENGTH` = 3×3–5, `HYPERTROPHY` = 3×8–12, `ENDURANCE` = 3×12–20; default `HYPERTROPHY` until onboarding), per-kind sync watermarks. Unit is always kg in v1.
- **App shell:** edge-to-edge `MainActivity`, splash screen; signed-out → auth gate; signed-in shell with four top-level destinations: **Routines**, **History**, **Exercises**, **Settings**. Feature modules own their route contents. Offline banner when a sync is pending and network is unavailable.
- **Error/state handling:** sealed UI state (`Loading` / `Empty` / `Content` / `Error`) and `Result`-style data errors; user strings in resources; no crashes offline.
- **Verification/design hooks:** `verify-toprep` skill is created with `create-verification-skill` once the first runnable slice exists; `DESIGN.md` is generated before UI token work. Neither blocks scaffolding.

## Code Style

```kotlin
// domain/src/main/kotlin/app/toprep/domain/sync/Version.kt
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

- 4-space indent, trailing commas, no wildcard imports, no unused code.
- Immutable `data class`/`sealed interface` models shared from `:domain`; no Android types or I/O in `:domain`.
- Feature code is package-by-feature; shared UI belongs in `core/`.
- Public functions have explicit return types; business rules live in pure functions, not composables or ViewModels.
- User-facing strings live in resources; no hard-coded UI copy.

## Testing Strategy

- **Unit tests:** JUnit 4 + Truth in `:domain` (fast, no Android) and `:app`; Turbine for ViewModels/Flows.
- **Sync state machine:** decision-table tests for every branch — newer/older/equal versions, timestamp ties broken by device id, pending local vs newer remote, tombstone vs update, push accepted/rejected, retry idempotency, watermark overlap. Target ≥ 95% branch coverage of `domain/sync`.
- **Persistence:** Robolectric tests for Room round-trips and pending-state transitions; schema JSON is committed and migration tests are required for any later schema bump.
- **UI:** Compose UI tests for shell navigation and shared components once `DESIGN.md` lands; no pixel assertions in v1.
- **Formal verification:** TLA+ model of the sync protocol (push, pull, LWW, retry, crash between RPC and local ack) under `verification/`, generated and proven with `create-formal-verification-skill`; invariants: the server's accepted version for a record never moves backwards, every accepted write is durable, replicas converge, retries do not duplicate state, and an older-version write never overrides an acknowledged newer write or tombstone (concurrent newer-version LWW outcomes are documented, not treated as bugs). Results are read with the `statechart` skill. Scope is the protocol model, not Supabase internals.
- **Live-app verification:** `verify-toprep` (`create-verification-skill`) launches the debug app on an emulator, captures screenshots/logs/DB rows, and seeds the feature map; run launch + doctor + one mapped journey as proof.
- **Quality gates:** `./gradlew test lintDebug spotlessCheck` passes before every commit.

## Boundaries

- **Always:** run tests/lint/spotless before commits; keep `:domain` free of Android imports; enable RLS on every user table; route user-data writes through the aggregate sync conventions (id, updated_at, updated_by, tombstone, PENDING); store weights in kg; follow `DESIGN.md` tokens; record verification evidence for user-facing changes.
- **Ask first:** adding or changing dependencies; DB schema, migrations, RLS, RPC changes; changing sync conventions or `schema_version`; adding a Gradle module; changing visual direction in `DESIGN.md`; changing distribution/signing.
- **Never:** commit secrets, keystores, service-role keys, or OAuth client secrets; put a service-role key, `service_role`, or admin credentials in the app; log ID tokens or session tokens; call Supabase from composables or feature UI; bypass `sync_apply` with direct table writes; hand-edit exported Room schemas; use floating dependency versions; add `material-icons-extended` or a third-party UI kit.

## Success Criteria

1. Clean checkout builds a debug APK; `./gradlew test lintDebug spotlessCheck` passes.
2. App launches from splash to the signed-out entry point; signed-in shell exposes four top-level destinations with feature placeholders.
3. `DESIGN.md` exists (impeccable pass) before theme tokens/shared components are built; light/dark themes and the shared component set work; one bundled font and vector icons are wired; no third-party component kit.
4. Settings persist `defaultRepStyle` and `deviceId` across restarts; weights display as kg.
5. An offline write survives process death; pushing and pulling is idempotent; LWW/tie/tombstone/retry rules have tests covering every branch; the WorkManager runner retries and never blocks the UI.
6. Two authenticated users cannot read or write each other's rows, including via `sync_apply` (verified and documented).
7. The TLA+ sync verification skill exists and passes (or its findings are reported in plain words) before the module is considered done.
8. `verify-toprep` exists, has an initial feature map, and launch + doctor + one journey were exercised with evidence.
9. Version catalog pins all versions; no secrets are present in the repo; `.gitignore` covers keystores, `local.properties`, and `.env`.

## Out of Scope (Deferred)

- iOS/web clients, tablet/adaptive layouts, Wear OS, widgets — phone-first native Android only.
- Email/password auth, anonymous/guest mode, account switching — identity module handles Google sign-in only.
- Background realtime sync / Supabase Realtime, server-side logic beyond `sync_apply` and `delete-account` — offline-first with batch sync is enough for v1.
- Analytics, crash reporting SDKs, push notifications — zero budget and privacy; debug logs only.
- Stock media/AI subscriptions, custom illustrations — openly licensed media or placeholders only.
- Play Store publishing automation, CI/CD pipeline — release signing via GitHub Releases is manual for v1.
- Image/UI golden-screenshot tests, baseline profiles, macrobenchmark — after v1.

## Open Questions

- None blocking. At scaffold time: pin compile/target SDK + JDK against current Play requirements; create the Supabase project (`<ref>`, URL, anon key) and Google OAuth client IDs; choose the media dataset and record its license in `docs/licensing.md`; generate `DESIGN.md` with impeccable before UI tokens.
