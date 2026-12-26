# Review Blocking Findings

## Task #37 (fa6f517)

- **F1 [Required] [class: correctness]** `app/src/main/java/app/toprep/data/remote/auth/CredentialManagerGoogleTokenGateway.kt:31-32,84` — `getCredential` was called with the application context, so Credential Manager's Play Services UI (`HiddenActivity`) could not launch on device.
  - **Disposition:** fixed in `06848cf` — `getIdToken` now takes a per-call Activity context and forwards it to `getCredential`.
  - **Regression test:** `app/src/test/java/app/toprep/data/remote/auth/GoogleTokenGatewayTest.kt::forwardsPerCallActivityContextToCredentialManagerRequest`
  - **Decision:** Do — Add scripts/check-review-blocking.mjs requiring each resolved blocking entry to cite its fix commit and existing regression-test path, wired into check:fast/CI.

  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
## Task #38 (19c9cfd)

- **F1 [Required] [class: correctness]** `app/src/main/java/app/toprep/data/remote/auth/SupabaseAuthRepository.kt:140-146` — race could emit a spurious `AuthNotice.SessionExpired` on an explicit sign-out because the flag was consumed after publishing status.
  - **Disposition:** fixed in `6bca793` — explicit sign-out flag is claimed with `compareAndSet(true, false)` before publishing the status, with a barrier-synchronized regression test.
  - **Regression test:** `app/src/test/java/app/toprep/data/remote/auth/AuthRepositoryTest.kt::explicitSignOutSuppressesExpiredNoticeWithConcurrentCollectors`

  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
## Checkpoint 31 follow-up (7b44d17)

- **F1 [Required] [class: correctness]** `scripts/floor-guard.mjs:142-167` — the new rename carve-out was non-injective and mapped symbols loosely, so a deleted assertion could pass the floor guard.
  - **Disposition:** fixed in `bd86e77` — assertion matching consumes added lines 1:1 and declaration renames are paired via an injective old→new symbol map, with `scripts/floor-guard-fixture.mjs` coverage.
  - **Regression test:** `app/src/test/java/app/toprep/tooling/FloorGuardFixtureTest.kt::floorGuardFixtureValidatesRenamePreservationCases`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Task 41 (9c350c4)

- **F1 [Required] [class: correctness]** `app/src/main/java/app/toprep/data/remote/auth/SupabaseAuthRepository.kt:148-150` — sign-out reset of user settings ran before publishing status and was unguarded, allowing transient `SignedIn(isNewUser = true)` and an unhandled `IOException` to kill the status collector or escape `signOut()`.
  - **Disposition:** fixed in `09c2170` — publish `NotAuthenticated`/stop refresh/notice first, then reset user settings inside `resetUserSettingsSafely()` catching `IOException` in both `handleBackendStatus` and `signOut()`, with Turbine ordering and failing-write regression tests.
  - **Regression test:** `app/src/test/java/app/toprep/data/remote/auth/AuthRepositoryTest.kt::serverRejectedRefreshDoesNotEmitTransientNewUserSignedInState`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **F2 [Required] [class: correctness]** `app/src/main/java/app/toprep/feature/auth/OnboardingScreen.kt:68-70` — route recreation re-fired unconditional `load()` on a retained ViewModel, losing in-progress selection on configuration changes while the first entry double-loaded.
  - **Disposition:** fixed in `09c2170` — `onRouteEntered()` skips the first entry (init owns the single load) and reloads only on `LoadError`, stale `Loading`, or `Content(isCompleted = true)`, preserving active selections across recreation and refreshing after sign-out → re-sign-in.
  - **Regression test:** `app/src/test/java/app/toprep/feature/auth/OnboardingScreenTest.kt::recreatingRouteWithSameViewModelRetainsInProgressSelection`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Task 40 (7f50e1f)

- **F1 [Required] [class: correctness]** `app/src/main/java/app/toprep/MainActivity.kt:40` — Android Lint Error `StateFlowValueCalledInComposition`: `authStateFlow.value` was read inside `setContent {}` to pass `initialValue`, failing the checkpoint's required `lintDebug` gate.
  - **Disposition:** fixed in `a6f87a0` — use the `StateFlow` lifecycle-aware `collectAsStateWithLifecycle()` overload so the current value is supplied inside the library with no composition-time `.value` read and no suppression.
  - **Regression test:** `app/src/test/java/app/toprep/MainActivityTest.kt::authStateChangesDriveGateTransitions`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Task 42 (a163b3f)

- **F1 [Required] [class: correctness]** `app/src/main/java/app/toprep/data/local/AggregateEntityMapper.kt:25-46` — `observeActive` resolved the database once and kept emitting from the closed/stale instance after `reset()`.
  - **Disposition:** fixed in `8e46e3c` — `TopRepDatabaseProvider.observeDatabase` uses a generation `flatMapLatest` switch and `AggregateRepositoryImpl.observeActive` collects through it.
  - **Regression test:** `app/src/test/java/app/toprep/data/local/TopRepDatabaseProviderTest.kt::observeActiveFlowSwitchesToFreshDatabaseAfterReset`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **F2 [Required] [class: correctness]** `app/src/main/java/app/toprep/data/local/AggregateRepositoryImpl.kt:87-111,123-147` — transactions re-resolved the provider between DAO calls, allowing reset to split a read/write across the old and fresh databases.
  - **Disposition:** fixed in `8e46e3c` — `TopRepDatabaseProvider.withDatabase` holds the reset mutex for the whole unit of work, mapper methods take the resolved database, and repository/store pass one instance through each transaction.
  - **Regression test:** `app/src/test/java/app/toprep/data/local/TopRepDatabaseProviderTest.kt::resetDuringMutateDoesNotWriteIntoFreshDatabase`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Task 44 (2068e71)

- **F1 [Critical] [class: security]** `app/src/main/java/app/toprep/core/auth/AuthSessionCoordinator.kt:33,55-60,69-75` — in-memory-only last signed-in user allowed a cold-start different user to see previous user's Room data.
  - **Disposition:** fixed in `29d5752` — persisted device-scoped `last_signed_in_user_id` via `LastSignedInUserStore`/`SettingsRepository`, compared on restored/fresh `SignedIn`, clearing before delivering a different user and preserving same-user restarts.
  - **Regression test:** `app/src/test/java/app/toprep/core/auth/AuthSessionCoordinatorTest.kt::coldStartRestoredDifferentUserClearsPersistedPreviousUserDataBeforeSignedIn`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
- **F2 [Required] [class: security]** `app/src/main/java/app/toprep/data/local/LocalDataCleaner.kt:43-56` / `app/src/main/java/app/toprep/data/sync/SyncTriggers.kt:30` — async `cancelUniqueWork` was discarded, allowing an in-flight `SyncWorker` to write after the database reset.
  - **Disposition:** fixed in `29d5752` — `SyncScheduler.cancelPendingSyncAndAwait()` awaits the cancel `Operation`, `SyncTrigger.onSignedOut()` returns an awaitable `SyncCancellation`, and cleaner/coordinator await cancellation before clearing or delivering signed-out state.
  - **Regression test:** `app/src/test/java/app/toprep/data/local/LocalDataCleanerTest.kt::clearAwaitsSyncCancellationBeforeClearingLocalData`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180

## Task #45 (6186dd9)

- **F1 [Required] [class: correctness]** `app/src/main/java/app/toprep/feature/settings/SettingsViewModel.kt:62-76` — The sign-out orchestration ran in the Settings screen's `viewModelScope`, so leaving Settings while sign-out was in flight cancelled it mid-way and could lose user data while leaving the session signed in.
  - **Disposition:** fixed in `86077b18153941616cec53339ea1e8970826c300` — application-scoped `AuthSignOutCoordinator` owns the flow; regression test clears `ViewModelStore` during suspended `clear()` and asserts clear + session clear complete.
  - **Regression test:** `app/src/test/java/app/toprep/feature/settings/SettingsViewModelTest.kt::leavingSettingsDuringSignOutStillCompletesLocalClearAndSessionClear`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Task #46 (fbe58e0)

- **F1 [Required] [class: security]** `verification/evidence/identity/README.md:551,561,628-629,666-676,684-708` — Evidence inaccurately claimed the service-role key was never printed/logged and held only in memory, while the live production legacy `service_role` key had been exposed once in local CLI output and remained active as the function's `SERVICE_ROLE_KEY`; temp env-file cleanup was also unrecorded.
  - **Disposition:** fixed in `411e17a9da322b9bf665cb7f0435119c6cac4b3a` — evidence corrected and temp files removed in `91e0275`, then exposed legacy `service_role`/`anon` keys disabled and HS256 signing key revoked (old key returns 401), `SERVICE_ROLE_KEY` rotated to the new secret key, hosted integration re-verified PASS with cleanup, all recorded redacted in evidence.
  - **Regression test:** `app/src/test/java/app/toprep/data/remote/SupabaseClientProviderTest.kt::serviceRolePrefixKeyIsRejected`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180

## Task #47 (a0d1d7d)

- **F1 [Required] [class: dead-code]** `app/src/test/java/app/toprep/data/remote/SupabaseSyncRemoteDataSourceTest.kt:17-49` — extracting `FakeHttpEngine` left 18 unused imports in the test file, violating "no unused code" and ktlint's no-unused-imports rule.
  - **Disposition:** fixed in `47065a60b63087f924f98bb2c5c65316cac45f50` — removed the 18 unused import lines, kept the four used imports; `./gradlew test spotlessCheck` and `npm run check:task` pass.
  - **Regression test:** `app/src/test/java/app/toprep/data/remote/SupabaseSyncRemoteDataSourceTest.kt::pushCallsSyncApplyWithExactParametersAndDecodesCanonicalRow`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9

## Task #49 (4a4552a)

- **F1 [Required] [class: correctness]** `.agents/skills/verify-toprep/verify.sh:585-592` — `cmd_launch` always requires `Continue with Google` + purpose line, but the updated feature map instructs `$V launch` for restored signed-in sessions; with a stored session `launch` timed out and died before downstream asserts.
  - **Disposition:** fixed in `1942d305f7712d85e840d7bf2a9b580e5138452c` — added `launch --restored` waiting for the signed-in shell, updated SKILL and all feature recipes; plain `launch` remains signed-out entry.
  - **Regression test:** `app/src/test/java/app/toprep/tooling/VerifyToprepHarnessTest.kt::launchRestoredWaitsForSignedInShell`
  - **Structural:** node scripts/check-review-blocking.mjs
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **F2 [Required] [class: correctness]** `.agents/skills/verify-toprep/verify.sh:690-693,731-732` — `journey sign-in` default wrote `sign-in-01-launch.png/.xml` over tracked historical evidence, and manual capture docs pointed at historical paths.
  - **Disposition:** fixed in `1942d305f7712d85e840d7bf2a9b580e5138452c` — journeys now default to fresh UTC-timestamped per-run directories; manual proof paths moved to `manual-run/`; historical artifacts untouched.
  - **Regression test:** `app/src/test/java/app/toprep/tooling/VerifyToprepHarnessTest.kt::journeySignInDefaultsToFreshRunDirectoryWithoutOverwritingHistoricalArtifacts`
  - **Structural:** node scripts/check-review-blocking.mjs
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **F3 [Required] [class: duplicated-logic]** `.agents/skills/verify-toprep/verify.sh:736-752` — sign-in step and force-stop/process-gone block were duplicated between `run_sign_in_journey` and `run_settings_journey`.
  - **Disposition:** fixed in `1942d305f7712d85e840d7bf2a9b580e5138452c` — extracted shared `sign_in_to_shell` and `force_stop_and_confirm_dead` helpers used by both journeys.
  - **Regression test:** `app/src/test/java/app/toprep/tooling/VerifyToprepHarnessTest.kt::sharedJourneyHelpersAreDefinedOnceAndUsedByBothJourneys`
  - **Structural:** node scripts/check-review-blocking.mjs
- **F4 [Required] [class: security]** `.agents/skills/verify-toprep/verify.sh:430` — logcat capture failure was swallowed into an empty file and treated as zero matches, so the token-leak check could pass without scanning logs.
  - **Disposition:** fixed in `1942d305f7712d85e840d7bf2a9b580e5138452c` — `capture_logcat_token_check` fails closed on capture failure, empty capture, and read/write errors (exit 2), propagating match status.
  - **Regression test:** `app/src/test/java/app/toprep/tooling/VerifyToprepHarnessTest.kt::assertNoTokenLogsFailsClosedOnLogcatCaptureFailure`
  - **Structural:** node scripts/check-review-blocking.mjs
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180

## Checkpoint 35 follow-up 2 (3b3714b)

- **F1 [Required] [class: security]** `scripts/check-review-blocking.mjs:185-188` — the session-prefs guard could be bypassed by `||` matching the stdin-pipe regex and by a line-continued redirect evading single-line redirect detection, accepting raw-token temp-file writes.
  - **Disposition:** fixed in `437a180cd97ab5f314675542a02c202a0bd2b8dd` — normalizes line continuations before redirect detection, matches only a single pipe (`(?<!\|)\|(?!\|)`), and treats prefs as stdin-piped only when no redirect capture exists; negative fixtures added for both bypasses.
  - **Regression test:** `app/src/test/java/app/toprep/tooling/CheckReviewBlockingFixtureTest.kt::checkReviewBlockingFixtureValidatesHarnessInvariants`
  - **Structural:** node scripts/check-review-blocking.mjs — 437a180
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
