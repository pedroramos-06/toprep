# Review Blocking Findings

## Task #37 (fa6f517)

- **F1 [Required] [class: correctness]** `app/src/main/java/app/toprep/data/remote/auth/CredentialManagerGoogleTokenGateway.kt:31-32,84` — `getCredential` was called with the application context, so Credential Manager's Play Services UI (`HiddenActivity`) could not launch on device.
  - **Disposition:** fixed in `06848cf` — `getIdToken` now takes a per-call Activity context and forwards it to `getCredential`.
  - **Regression test:** `app/src/test/java/app/toprep/data/remote/auth/GoogleTokenGatewayTest.kt::forwardsPerCallActivityContextToCredentialManagerRequest`
  - **Decision:** Do — Add scripts/check-review-blocking.mjs requiring each resolved blocking entry to cite its fix commit and existing regression-test path, wired into check:fast/CI.

  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
## Task #38 (19c9cfd)

- **F1 [Required] [class: correctness]** `app/src/main/java/app/toprep/data/remote/auth/SupabaseAuthRepository.kt:140-146` — race could emit a spurious `AuthNotice.SessionExpired` on an explicit sign-out because the flag was consumed after publishing status.
  - **Disposition:** fixed in `6bca793` — explicit sign-out flag is claimed with `compareAndSet(true, false)` before publishing the status, with a barrier-synchronized regression test.
  - **Regression test:** `app/src/test/java/app/toprep/data/remote/auth/AuthRepositoryTest.kt::explicitSignOutSuppressesExpiredNoticeWithConcurrentCollectors`

  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
## Checkpoint 31 follow-up (7b44d17)

- **F1 [Required] [class: correctness]** `scripts/floor-guard.mjs:142-167` — the new rename carve-out was non-injective and mapped symbols loosely, so a deleted assertion could pass the floor guard.
  - **Disposition:** fixed in `bd86e77` — assertion matching consumes added lines 1:1 and declaration renames are paired via an injective old→new symbol map, with `scripts/floor-guard-fixture.mjs` coverage.
  - **Regression test:** `app/src/test/java/app/toprep/tooling/FloorGuardFixtureTest.kt::floorGuardFixtureValidatesRenamePreservationCases`
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
