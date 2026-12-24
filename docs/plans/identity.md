# Implementation Plan: Identity

Source spec: `spec/SPEC-identity.md`

Task list is tracked as GitHub Issues in `pedroramos-06/toprep` (milestone `identity`, labels `task`/`checkpoint` + `module:identity`) on Project `TopRep` (#2). Native GitHub issue relationships are used: every task/checkpoint has its `blocked by` links, issue types are set (`Task` for work/gates, `Feature` for the umbrella), and hierarchy is three levels — [#30 Identity module tracking](https://github.com/pedroramos-06/toprep/issues/30) is the parent of the five checkpoint gates, and each checkpoint is the parent of its phase tasks (#36–#38 under #31, #39–#41 under #32, #42–#44 under #33, #45–#47 under #34, #48–#50 under #35). The Task List below is the ordered index; acceptance criteria, verification steps, dependencies, and likely files live on each issue.

## Overview

Build the `identity` module on top of the completed foundation: Google-only sign-in through Credential Manager and Supabase Auth (`signInWith(Google)`), a persistent offline-capable session with an `AuthGate` (`Loading` / `SignedOut` / `SignedIn`), first-sign-in onboarding that stores the default rep style, clean sign-out/user-change that clears all user-scoped local data while keeping `deviceId`, and online-only account deletion through a server-side Edge Function with JWT verification. The module is done when a new user signs in, completes onboarding, uses the app offline after signing in once, signs out to a clean state, can delete their account, RLS isolation is verified, and the `verify-toprep` sign-in journey has live evidence.

## Architecture Decisions

- **Auth boundary stays in `:app` data layer.** A fakeable `AuthRepository` in `:app` (backed by `supabase-kt` `auth-kt`) is the only layer that touches Supabase Auth; ViewModels and composables see only sealed `AuthState` (`Loading` / `SignedOut` / `SignedIn(userId, isNewUser)`) and typed errors/notices, never raw sessions or tokens. `SignedOut` stays a data object per the spec; refresh-rejection/sign-out reasons travel as a separate one-shot user-facing notice.
- **Configuration is validated, secret-free config.** Google server client ID, Privacy Policy URL, and Terms URL come from gitignored local config/env into `BuildConfig` with typed validation; policy links open in Custom Tabs. The Supabase key is read from `SUPABASE_PUBLISHABLE_KEY` in local `.env`/environment (the current local key is a publishable key; keep build config/validation consistent with that naming). `SupabaseClientProvider` remains the single Supabase client factory; Supabase Auth is configured with `autoLoadFromStorage`, `autoSaveToStorage`, `alwaysAutoRefresh`, and SDK logging disabled (`LogLevel.NONE`).
- **Google exchange uses Credential Manager + per-attempt nonce.** `GoogleTokenGateway` lives in `:app` as a fakeable seam; the Credential Manager implementation requests a Google ID token for the configured server client ID and carries the per-attempt raw nonce needed for Supabase's Google provider exchange. Missing Play services, user cancel, and other failures map to distinct typed errors; no token or nonce is logged or persisted outside Supabase's session manager.
- **Offline session semantics follow the spec.** Session status is mapped from `auth-kt`: an existing session stays `SignedIn` across restarts and when token refresh fails due to network/transient errors; only an explicit server rejection of refresh clears the session and surfaces a notice with Retry on the sign-in screen. Auto-refresh and background sync are suspended while signed out.
- **Auth gate owns entry and side effects.** `AuthGate` renders splash while `Loading`, `SignInScreen` while `SignedOut` (data routes unreachable), onboarding when `SignedIn.isNewUser`, and the signed-in shell otherwise. An `AuthSessionCoordinator` owns side effects: enqueue foundation sync once on sign-in, cancel it on sign-out, pause app-start sync while signed out, and clear local data before delivering a different user's `SignedIn` state. The debug-only `VERIFICATION_SIGNED_IN_EXTRA` / `--signed-in` bypass is removed in #49.
- **Onboarding is local and user-scoped (decision: Option A).** `onboardingCompleted` and `defaultRepStyle` are stored in DataStore; `isNewUser = !onboardingCompleted`; returning users skip onboarding across restarts/offline while still signed in. Per spec, sign-out clears the onboarding flag, so signing out and signing back in on the same device shows onboarding again; this stays consistent with `defaultRepStyle` also being local and cleared on sign-out. Per-account server persistence is deferred.
- **Local reset is serialized and DB-safe.** A resettable `TopRepDatabase` provider closes and recreates the Room connection instead of leaving consumers on a stale closed singleton. `LocalDataCleaner` cancels the unique WorkManager sync job, clears all Room tables (including tombstones/`PENDING`), watermarks, onboarding flag, default rep style, and user-scoped preferences while preserving `deviceId`, clears in-memory caches (Coil disk cache may remain), and leaves the database reusable for the next user.
- **Account deletion is server-authorized and client-cleared only on success.** The Deno Edge Function `delete-account` verifies the caller's JWT (rejecting missing/invalid tokens before any deletion), deletes the caller's rows in `custom_exercises`, `routines`, and `sessions` plus user-scoped Storage objects under the caller's `<userId>/` prefix in known user-scoped buckets (currently `exercise-media`; future user-scoped buckets follow the same convention), then deletes the auth user through the Admin API with a server-side `SERVICE_ROLE_KEY` that never leaves the function environment. The client invokes the function through supabase-kt `functions-kt` (approved, same pinned `3.9.0` version as the other Supabase libraries), requires explicit destructive confirmation and network connectivity, clears local data/session only on 2xx, and leaves account/local data intact with an error on failure. RLS policies from foundation remain the isolation mechanism; #48 records identity-specific verification.
- **Testing follows repo conventions.** Fakes first for gateway/repository/auth backend; Robolectric for Room/DataStore/clearing and Compose UI; JUnit 4 + Truth + Turbine; Deno installed as an approved dev-only tool for Edge Function `deno check`/`deno test` (Docker is not required), plus hosted integration; live proof through `verify-toprep` on a physical Android phone with Play services (project AGENTS policy; spec wording mentions an emulator with Play services). User-facing tasks/checkpoints carry `verify-toprep` evidence requirements, and `maintain-verification-skill` updates the feature map whenever user-visible behavior/strings/entry points change; formal sync verification is conditional on touching sync protocol code (see Verification Skills below).

## Dependency Graph

```text
#23 Foundation (schema, RLS, sync, settings, app shell)
├── #36 Identity config + Supabase Auth session setup
│   └── #37 Google ID token gateway (Credential Manager)
│       └── #38 AuthRepository + Supabase session lifecycle (+ onboarding flag)
│           ├── #39 Sign-in screen + AuthViewModel
│           │   └── #40 AuthGate + splash + session restore into shell
│           │       └── #41 First-sign-in onboarding + rep-style persistence
│           └── #43 LocalDataCleaner ◄── #42 Resettable Room database provider (also #23)
│                                         └── #44 AuthSessionCoordinator (◄── #38, #40, #43)
│                                               └── #45 Settings sign-out confirmation UI (◄── #43, #44)
├── #46 delete-account Edge Function (also #23)
│   ├── #47 Account deletion client flow + Settings delete UI (◄── #38, #43, #45, #46)
│   └── #48 RLS isolation + account-deletion verification notes
├── #40, #41, #45, #47 ──► #49 verify-toprep update + remove debug signed-in bypass
└── #48, #49 ──► #50 Live-app sign-in journey evidence
```

Implementation order follows the vertical path at each phase: prove auth config/gateway/repository with fakes, then deliver the real sign-in screen through the gate and onboarding, then build safe local clearing and sign-out, then delete-account end to end, and finish with security and live evidence. Backend/Edge Function work (#46) carries an explicit "ask first" review/deploy gate per repo rules and can start in parallel after #23.

## Task List

### Phase 1: Auth core
Checkpoint parent: [#31 Checkpoint: Auth core complete](https://github.com/pedroramos-06/toprep/issues/31)
- [#36 Add identity build config and Supabase Auth session setup](https://github.com/pedroramos-06/toprep/issues/36)
- [#37 Implement Google ID token gateway with Credential Manager](https://github.com/pedroramos-06/toprep/issues/37)
- [#38 Implement AuthRepository and Supabase session lifecycle](https://github.com/pedroramos-06/toprep/issues/38)

### Phase 2: Sign-in gate and onboarding
Checkpoint parent: [#32 Checkpoint: Sign-in gate and onboarding complete](https://github.com/pedroramos-06/toprep/issues/32)
- [#39 Build sign-in screen and AuthViewModel](https://github.com/pedroramos-06/toprep/issues/39)
- [#40 Wire AuthGate, splash, and session restore into app shell](https://github.com/pedroramos-06/toprep/issues/40)
- [#41 Add first-sign-in onboarding and rep-style persistence](https://github.com/pedroramos-06/toprep/issues/41)

### Phase 3: Session cleanup and sign-out
Checkpoint parent: [#33 Checkpoint: Session cleanup and sign-out complete](https://github.com/pedroramos-06/toprep/issues/33)
- [#42 Make Room database resettable (close and reopen safely)](https://github.com/pedroramos-06/toprep/issues/42)
- [#43 Implement LocalDataCleaner for user-scoped local data](https://github.com/pedroramos-06/toprep/issues/43)
- [#44 Wire auth session coordinator for sync triggers and user changes](https://github.com/pedroramos-06/toprep/issues/44)

### Phase 4: Sign-out and account deletion
Checkpoint parent: [#34 Checkpoint: Sign-out and account deletion complete](https://github.com/pedroramos-06/toprep/issues/34)
- [#45 Add Settings sign-out with confirmation dialog](https://github.com/pedroramos-06/toprep/issues/45)
- [#46 Create delete-account Edge Function with JWT verification](https://github.com/pedroramos-06/toprep/issues/46)
- [#47 Add account deletion client flow and Settings delete UI](https://github.com/pedroramos-06/toprep/issues/47)

### Phase 5: Security and live verification
Checkpoint parent: [#35 Checkpoint: Identity complete](https://github.com/pedroramos-06/toprep/issues/35)
- [#48 Verify RLS isolation and account deletion with recorded evidence](https://github.com/pedroramos-06/toprep/issues/48)
- [#49 Update verify-toprep for real auth and remove debug signed-in bypass](https://github.com/pedroramos-06/toprep/issues/49)
- [#50 Run verify-toprep sign-in journey with live device evidence](https://github.com/pedroramos-06/toprep/issues/50)

## Parallelization Opportunities

- **Safe in parallel after foundation (#23):** auth core (#36 → #37 → #38), resettable Room provider (#42), and the delete-account Edge Function (#46) once the Edge Function contract/secret handling is approved. #42 and #46 only need foundation contracts.
- **Sequential auth/UI path:** #39 needs #38; #40 needs #38/#39; #41 needs #38/#40. UI tests use the fakeable `GoogleTokenGateway`/`AuthRepository` seams from #37/#38.
- **Sequential local-clear/sign-out path:** #43 needs #38/#42; #44 needs #38/#40/#43; #45 needs #43/#44. #47 needs #38/#43/#45/#46. #48 needs #46. #49 needs #40/#41/#45/#47 (shared final screen/string contracts). #50 is last and device-backed.
- **Shared contracts to freeze early:** config key names in #36; `GoogleTokenGateway`/`AuthRepository`/`AuthState` signatures in #37/#38; Edge Function request/response shape in #46; sign-in/onboarding/settings strings and test handles before #49.

## Design and UI Skills

- `DESIGN.md` (produced by the foundation `impeccable` Operate-mode pass) remains the visual source of truth; identity does not change palette, typography, tokens, or visual direction. Its tokens/components win over any design skill.
- All UI tasks (#39, #40, #41, #45, #47) use `frontend-ui-engineering` and `DESIGN.md` tokens/components, with user strings in resources.
- #39 (new sign-in screen) and #41 (new onboarding screen) introduce new full-screen surfaces and explicitly run an `impeccable` (Operate mode) screen pass to shape/polish layout, constrained by `DESIGN.md`; record the pass notes on the task.
- #40 reuses the existing splash/shell/sign-in components (no new visual direction; no fresh impeccable pass required). #45/#47 use the `DESIGN.md` dialog/button specs; an `impeccable` pass is only needed if they propose a visual-direction change, which requires prior approval per AGENTS.md.

## Verification Skills

- **Live-app (`verify-toprep`):** required on a connected physical Android phone for user-facing tasks #39-#41, #45, #47, #49-#50 and checkpoints #32, #34, #35; record device model, Android/API level, exact commands, results, and screenshots/UI dumps on the task/checkpoint issue. If no phone or OAuth prerequisite is available, record the gap and leave device-backed boxes unchecked per AGENTS.md; #50 owns the final real sign-in journey evidence.
- **Feature-map maintenance (`maintain-verification-skill`):** required in user-facing tasks #39-#41, #45, #47 and #49 (full skill/feature-map audit and update), plus #50 (evidence pointer/current-evidence notes), whenever user-visible behavior, strings, or entry points change. #49 owns removal of the debug `--signed-in` references and harness/feature-map overhaul.
- **Formal sync (`verify-sync-formal` / `maintain-formal-verification-skill`):** identity tasks do not change sync versioning, merge logic, push/pull planning, `SyncEngine`, effect applier, or `sync_apply`. If #42 or #44 implementation crosses into those files, run `.agents/skills/verify-sync-formal/check.sh` before closing and update the formal verification skill via `maintain-formal-verification-skill` if the model/contract changes; otherwise record not applicable.

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Google Cloud OAuth client, Supabase Google provider, policy URLs, and `SERVICE_ROLE_KEY` are not set up yet | High | Keep config validated with placeholders/fakes in tests; require human setup before live verification; never commit IDs/keys/secrets |
| Service-role key or JWT leaks through Edge Function logs/response or app config | High | Key read only inside function env; JWT verified before deletion; tests for invalid JWT/no cross-user deletion; `check:secrets`; no secrets in app; ask-first review before deploy |
| Network/transient refresh failure wrongly signs users out, or server rejection leaves a stale session | High | Isolate `auth-kt` status mapping behind fakeable backend; decision-table tests for `RefreshFailureCause.NetworkError`/`InternalServerError` vs rejected refresh; live offline check in #50 |
| Nonce/Google ID token exchange mismatch with supabase-kt 3.9.0 or Supabase provider requirements | Med | Generate per-attempt nonce and pass consistently to Credential Manager and Supabase; fake-backend tests; verify against real project early in #50 |
| Closing Room while flows/sync are active causes stale connections or user data leakage | High | `DatabaseProvider` serializes reset and re-creates DB; `LocalDataCleaner` cancels sync first; Robolectric reopen/reuse test; coordinator clears before exposing new user's `SignedIn` |
| Edge Function partial failure between row/storage deletion and Auth admin deletion cannot be one cross-service transaction | Med | Delete rows/storage before auth user; return failure before auth deletion when possible; client clears only on 2xx and keeps local data on failure; document failure semantics in verification notes |
| Deno/Docker not installed locally for Edge Function runtime tests | Med | Deno is approved as a dev-only tool to install; structure handler with injected narrow clients for `deno test`; Docker is not required; hosted integration check in #48 backs it up |
| Device/Play services/OAuth unavailable for live sign-in journey | Med | Cover logic with fakes/Robolectric; run `verify-toprep` on a connected physical phone with Google account; if unavailable, report unmet precondition and leave device-backed checks unchecked for follow-up |
| Verification skill/feature map drifts as identity screens land | Med | Per-task `verify-toprep` evidence and `maintain-verification-skill` feature-map updates on #39-#41/#45/#47/#49/#50 and checkpoints #32/#34/#35; #49 full audit; #50 live journey evidence |
| New identity screens drift from the existing visual system | Med | UI tasks use `frontend-ui-engineering` and `DESIGN.md` tokens/components; #39/#41 run `impeccable` (Operate mode) constrained by `DESIGN.md`; human visual review at checkpoint #32 |
| Onboarding repeats after sign-out/re-sign-in on the same device because the local flag is cleared | Low | Accepted per Option A decision: matches local `defaultRepStyle` clearing and spec's sign-out cleanup; per-account persistence is deferred |

## Open Questions

- None blocking. Onboarding decision resolved: Option A (local DataStore flag cleared on sign-out; onboarding shown once per signed-in local session and repeats after sign-out/re-sign-in on that device).

## Implementation Prerequisites (acknowledged)

- Google Cloud OAuth client IDs + Supabase Auth Google provider configuration, Privacy Policy/Terms URLs, `SERVICE_ROLE_KEY` function secret, and Edge Function deployment approval/ownership must be completed by the human before #46 deploy and #50 live verification. (#36, #46, #50)
- A physical Android phone with Google Play services and a real Google account must be connected for #50; if unavailable, record the unmet precondition and leave device-backed checks unchecked.
- `functions-kt` (same pinned `3.9.0`) and Deno (dev-only) are approved additions per the decisions above.
