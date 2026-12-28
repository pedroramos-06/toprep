---
name: verify-sync-formal
description: Rerun the TLA+ formal check of TopRep's offline sync protocol (push, pull, LWW, retries, and crash between RPC and local ack) and keep it aligned with the pure :domain/sync state machine and server sync_apply. Use before closing any change to sync versioning, merge logic, push/pull planning, the sync engine/effect applier, or sync_apply, or when a sync invariant may be broken.
---

# Verify TopRep sync formal model

`verification/SyncProtocol.tla` models the offline sync protocol for one
aggregate record and two replicas. It covers:

- local writes that stamp `updated_at`, `updated_by`, and `PENDING`; deletes are
  tombstones (`AggregateRepositoryImpl`);
- push through `sync_apply` and the server's LWW upsert, then
  `applyPushResult` on the client (`PushCall`, `PushAck`, `PushCrash`);
- pull since the per-kind watermark, `applyPullPage` / `planPullRecord`, and
  `SyncWatermarks.withAdvanced` (`PullCall`, `PullAck`, `PullCrash`);
- retries after a crash between the RPC and the local ack, including equal-version
  no-ops and watermark overlap.

## When to use

Run this check when a change touches any covered file or function below, when
the sync protocol behaviour changes, or when asked to verify sync convergence
or LWW behaviour.

Covered code (last confirmed at commit `fb633c5549c165022f80a9823aed4c273254dcaa`):

| Area | Files and functions |
|---|---|
| Version and merge | `domain/src/main/kotlin/app/toprep/domain/sync/RecordVersion.kt` (`RecordVersion.compareTo`); `MergeOutcome.kt` (`resolveMerge`); `SyncRecord.kt` (`SyncRecord.isTombstone`) |
| Pure state machine | `domain/src/main/kotlin/app/toprep/domain/sync/SyncStateMachine.kt` (`planPush`, `applyPushResult`, `applyPullPage`, `planPullRecord`); `Effects.kt` (`LocalSyncState`, `PushResult`, `SyncWatermarks.withAdvanced`) |
| Local writes | `app/src/main/java/app/toprep/data/local/AggregateRepositoryImpl.kt` (`create`, `update`, `delete`, `PENDING`, tombstone rules, monotonic timestamp guard for updates/deletes) |
| Sync adapter and crash window | `app/src/main/java/app/toprep/data/sync/SyncEngine.kt` (push/pull sequencing, RPC result application); `SyncEffectApplier.kt` (`decidePush`, `decidePullRecord`, `applyAdvanceWatermark`); `SyncLocalStore.kt` (`RoomSyncLocalStore.mutate` transaction) |
| Remote wire and pull filter | `app/src/main/java/app/toprep/data/remote/SupabaseSyncRemoteDataSource.kt` (`push`/`pull` payload and `updated_at >= watermark`) |
| Server LWW | `supabase/migrations/20261223000002_sync_apply.sql` and `supabase/migrations/20261223000004_fix_sync_apply_ambiguity.sql` (`public.sync_apply` comparator) |

Not covered: Supabase auth/RLS, aggregate-kind allow-listing, pagination, wire
serialization, WorkManager scheduling/backoff, or multiple records and kinds in
one run. See `verification/README.md` for the bounds and assumptions.

## Run the check

From the repo root, one command:

```bash
.agents/skills/verify-sync-formal/check.sh
```

It runs TLC 1.7.4 (Temurin 25, resolved through `mise`, pinned in the script) on
`verification/SyncProtocol.tla` with `verification/SyncProtocol.cfg`. Set
`TLA2TOOLS` to `tla2tools.jar` and `JAVA` to a Java 11+ binary to bypass `mise`.

The script also fails if any covered code file changed since the recorded sync
commit. When that happens, review the shown diff against the model; move
`SYNC_COMMIT` in `check.sh` forward only after you confirm the model still
describes the code, and update the commit in this file and
`verification/README.md`.

Read every result with the `statechart` skill; the plain-English view module for
this model is `verification/SyncProtocol.view.mjs`. Record the command output
and the statechart report with any protocol change.

## Expected result

All six invariants hold and no deadlock is found (9,508 distinct states at
`Times = {1, 2}`):

- `ServerAcceptedVersionNeverMovesBackwards`
- `AcceptedWritesAreDurable`
- `RetriesDoNotDuplicateState`
- `LocalReplicasConverge`
- `AcknowledgedWritesNeverMoveBackwards`
- `TombstonesNotResurrectedByOlderWrites`

If a rule breaks, read the shortest path with the `statechart` skill first. Each
model action maps to the code:

- `LocalWrite` — `AggregateRepositoryImpl` local write sets `PENDING`; update
  and delete use a timestamp strictly greater than the stored row's (monotonic
  guard); delete is a tombstone; updates on a tombstone are rejected.
- `PushCall` — `SyncEngine.executePush` calls `sync_apply`; the server applies
  the same LWW comparator.
- `PushAck` — `SyncStateMachine.applyPushResult` via `SyncEffectApplier.decidePush`
  (mark synced, overwrite from canonical, or keep local pending to retry).
- `PushCrash` — the app crashes after the server accepted but before the local
  ack transaction committed.
- `PullCall` — `SyncEngine.executePull` fetches rows with
  `updated_at >= watermark`.
- `PullAck` — `SyncStateMachine.applyPullPage` / `planPullRecord` merge and
  advance the watermark.
- `PullCrash` — the app crashes after the pull response before the merge and
  watermark committed.

Replay the counterexample against the Kotlin decision table or state-machine
test in the code's own words (for example: "device A's older record replaced
device B's acknowledged tombstone"). If the model is wrong, fix the model and
keep the invariant; do not weaken an invariant to make the check pass. If the
code is wrong, report the counterexample plainly and fix the code unless the
task says only to report it.

## Keeping the model true

- A model check that has never failed proves nothing. When changing the model or
  an invariant, run a scratch broken variant (for example, make `ApplyServer`
  accept an older version) and confirm the matching rule breaks, then drop the
  scratch variant.
- `verification/README.md` records the prior broken-variant evidence, the
  invariant sentences, the bounds, and any findings.
- New protocol behavior means matching code, model action, invariant, view, and
  README changes together. Update `SYNC_COMMIT` only after the model and code
  agree.
