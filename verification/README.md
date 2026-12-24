# Sync protocol formal verification

This directory holds a TLA+ model of TopRep's offline sync protocol and its
model-check configuration.

| File | Purpose |
|---|---|
| `SyncProtocol.tla` | TLA+ model of push, pull, LWW, retries, and crash between RPC and local ack |
| `SyncProtocol.cfg` | TLC constants and the six invariants checked in every state |
| `SyncProtocol.view.mjs` | Plain-English state/step labels for reading results with the `statechart` skill |
| `README.md` | Scope, bounds, recorded check output, findings, and upkeep record |

The project-local skill `.agents/skills/verify-sync-formal/SKILL.md` explains
when and how to rerun this check.

## Tool and why

TLA+ with TLC 1.7.4 (run on Temurin 25) is the lowest-cost tool for this
question: the sync protocol is a small concurrent state machine where bad
orderings (a stale push after a newer acknowledged write, a crash between the
RPC and the local ack, a retry) matter, and a model checker explores every
interleaving within the stated bounds. The protocol is already isolated as a
pure `:domain/sync` state machine with a thin adapter, so the model mirrors the
Kotlin decision functions instead of Supabase internals.

## What the model covers

The model has two replicas (`Clients = {1, 2}`, device ids `1 < 2`) and a
server, for one aggregate record id. Rows are keyed by id in every replica and
on the server, so duplicate rows for an id are unrepresentable.

| Model action | Mirrors |
|---|---|
| `LocalWrite` | `AggregateRepositoryImpl.create` / `update` / `delete`: stamps device and timestamp, sets `PENDING`; update/delete use a timestamp strictly greater than the stored row's `updated_at` (monotonic guard); delete is a tombstone; updates on a tombstone are rejected |
| `PushCall` | `SyncEngine.executePush` → `SupabaseSyncRemoteDataSource.push` → `sync_apply`: server applies the same `(updated_at, updated_by)` LWW upsert |
| `PushAck` | `SyncStateMachine.applyPushResult` via `SyncEffectApplier.decidePush`: equal marks synced, newer local stays pending to retry, newer canonical overwrites as synced |
| `PushCrash` | Crash after the server accepted the push but before the local ack transaction (`SyncLocalStore.mutate`) persisted |
| `PullCall` | `SyncEngine.executePull` → `SupabaseSyncRemoteDataSource.pull`: fetch rows with `updated_at >= watermark` |
| `PullAck` | `SyncStateMachine.applyPullPage` / `planPullRecord` plus `SyncWatermarks.withAdvanced` |
| `PullCrash` | Crash after the pull response but before the merge and watermark persisted |

Retries are modeled by repeating `PushCall` while a row is still `PENDING`
(including after `PushCrash`), and by repeating pulls with the same watermark.
Equal-version pushes return the canonical row and apply as a no-op.

## Invariants checked

| Invariant | Plain meaning | Harm if broken |
|---|---|---|
| `ServerAcceptedVersionNeverMovesBackwards` | The server's accepted version sequence is non-decreasing. | A stale client write could roll back another device's newer data. |
| `AcceptedWritesAreDurable` | Every accepted write stays on the server as the current row or is superseded; the current row is the last accepted write and is never dropped. | An acknowledged write disappears after a retry or crash. |
| `RetriesDoNotDuplicateState` | No version is recorded as accepted twice. | A retry after a crash duplicates state or repeats accepted writes. |
| `LocalReplicasConverge` | A replica that is synced, idle, and has seen the server's current accepted write holds the server row. | Two devices stay disagreeing even after syncing. |
| `AcknowledgedWritesNeverMoveBackwards` | A replica's local version never moves backwards. | An older write overrides an acknowledged newer write. |
| `TombstonesNotResurrectedByOlderWrites` | Once a replica has acknowledged a tombstone, only a strictly newer update can replace it; an older/equal update cannot resurrect the record. | A deleted record comes back on another device. |

A strictly newer concurrent write may replace an older write or tombstone
because the LWW comparator picks the larger `(updated_at, updated_by)`. That is
the documented concurrent LWW outcome, not a violation; only older or equal
writes are rejected.

## Bounds and assumptions

- `Clients = {1, 2}`; `Times = {1, 2}` (two UTC millisecond instants);
  `Payloads = {"Squat"}` (one payload; row equality and the `deleted` tombstone
  flag carry the LWW state). Device id tie-breaks use the numeric order
  `1 < 2`, matching lexicographic `updated_by` ordering.
- At most one RPC is in flight at a time, and local writes pause while an RPC is
  in flight. A local write to the modeled record strictly increases that
  record's timestamp: updates and deletes take the wall clock truncated to
  milliseconds, but never reuse or go below the stored row's `updated_at` (the
  next millisecond is used instead). The guard reads the persisted row, so it
  survives process restart and clock rollback. Local writes are rejected on an
  already-tombstoned local row.
- A local ack (merge/mark-synced/watermark) is atomic, matching the Room
  transaction in `SyncLocalStore.mutate`; `PushCrash`/`PullCrash` model failure
  before that ack is saved.
- The adapter's `MAX_PUSH_ATTEMPTS = 3` retry cap is not modeled; the model
  allows retries to be repeated.
- Convergence is checked as a safety property once a replica has seen the
  server's current accepted write. Liveness (that clients continue syncing)
  is not modeled.
- Out of scope: Supabase auth/RLS, aggregate-kind allow-listing, pagination,
  wire serialization, WorkManager scheduling/backoff, and concurrent in-flight
  RPCs or local edits during an in-flight RPC. The last case is covered by the
  Kotlin transaction/re-merge tests in `SyncEngineTest` / `SyncEffectApplierTest`.

## How to rerun and recorded output

Run the project-local skill's one command from the repo root:

```bash
.agents/skills/verify-sync-formal/check.sh
```

Recorded output on 2026-12-24 (TLC 1.7.4, Temurin 25, at commit
`aa1f167c557a5d2068b59d6823adc46cee0eea38` for the covered code):

```text
Model checking completed. No error has been found.
  Estimates of the probability that TLC did not check all reachable states
  because two distinct states had the same fingerprint:
  calculated (optimistic):  val = 6.9E-12
22979 states generated, 9508 distinct states found, 0 states left on queue.
The depth of the complete state graph search is 20.
The average outdegree of the complete state graph is 1 (minimum is 0, the maximum 6 and the 95th percentile is 3).
Finished in 01s at (2026-12-24 14:57:30)
verify-sync-formal: covered sync code matches aa1f167c557a5d2068b59d6823adc46cee0eea38.
```

The result was read with the `statechart` skill using
`verification/SyncProtocol.view.mjs` for plain-English labels. Its report:

```text
# SyncProtocol

TLC reached 9,508 states, more than the chart budget of 500, so the command wrote no chart.mmd.

## Rules that hold
ServerAcceptedVersionNeverMovesBackwards, AcceptedWritesAreDurable, RetriesDoNotDuplicateState, LocalReplicasConverge, AcknowledgedWritesNeverMoveBackwards, TombstonesNotResurrectedByOlderWrites, NoDeadlock
```

The model exceeds `statechart`'s 500-state drawing budget, so it produced
`report.md` and `tlc.out` but no `chart.mmd`. The report checks every rule and
records them holding; the command exits 0.

## Findings

No product-code violations were found under the bounds above: all six
invariants and `NoDeadlock` hold.

Modeling note (not a code finding): an earlier convergence condition based only
on `watermark >= server.time` was too weak, because two same-timestamp writes
from different devices have different versions at the same timestamp. The model
now tracks `seenServerWrites` (the server accepted-write count a replica has
observed) so convergence distinguishes "pulled after the latest write" from
"watermark happens to be at the same timestamp".

Checkpoint 22 follow-up N1 fixed a product-code gap behind this model's
`LocalWrite` assumption: `AggregateRepositoryImpl.update` and `delete` now get
a timestamp strictly greater than the stored row's `updated_at`, so a device
cannot write an equal `(updated_at, updated_by)` version for the same document
when two writes land in the same millisecond or the clock moves backwards.
Without that guard, `sync_apply` would reject the second write and the equal
version would merge as a no-op while the local data differed from the canonical
server row. `AggregateRepositoryTest` covers same-millisecond update/delete and
a reopen-plus-rollback restart; the guard reads the persisted row, so restart is
covered without extra state.

## Proof that the checks can fail

Scratch broken copies of the model were checked with the `statechart` skill;
none are committed. Each named invariant broke on its own path, and the
unmodified model returns to passing:

| Broken variant | Rule that broke | Shortest path in plain words |
|---|---|---|
| `ApplyServer` accepts older non-equal writes | `ServerAcceptedVersionNeverMovesBackwards` | Device B pushes `v1/B`; device A then pushes older `v1/A`; the server row moves from `v1/B` back to `v1/A`. |
| `PushCall` forgets an accepted row | `AcceptedWritesAreDurable` | A push is accepted and recorded in `serverHistory`, but the server row is no longer the accepted row. |
| `ApplyServer` accepts an equal-version retry | `RetriesDoNotDuplicateState` | A device saves `v1/A`, calls `sync_apply`, crashes before the ack, then retries; the duplicate accepted write is recorded. |
| Pull ignores a newer remote row | `LocalReplicasConverge` | B pushes `v1/B`; A pulls the newer row but stays on `v1/A` while marked synced and caught up. |
| Pull overwrites a newer local row with an older remote row | `AcknowledgedWritesNeverMoveBackwards`, `TombstonesNotResurrectedByOlderWrites` | A has newer `v2/A` (including a tombstone `v2/A`); a pull of server `v1/A` replaces it with `v1/A`, resurrecting the tombstone. |

Running the project-local skill on a scratch break of `ApplyServer` exited 12
with `Error: Invariant ServerAcceptedVersionNeverMovesBackwards is violated.`;
restoring the model returned exit 0. Running it after a scratch edit to
`domain/src/main/kotlin/app/toprep/domain/sync/RecordVersion.kt` passed TLC and
then exited 1 with the covered-code drift message; restoring the file returned
exit 0.

## Keeping the model aligned with `:domain/sync`

The model was last confirmed against the covered code at commit
`aa1f167c557a5d2068b59d6823adc46cee0eea38`:

- `domain/src/main/kotlin/app/toprep/domain/sync/RecordVersion.kt`
- `domain/src/main/kotlin/app/toprep/domain/sync/MergeOutcome.kt`
- `domain/src/main/kotlin/app/toprep/domain/sync/SyncRecord.kt`
- `domain/src/main/kotlin/app/toprep/domain/sync/SyncStateMachine.kt`
- `domain/src/main/kotlin/app/toprep/domain/sync/Effects.kt`
- `app/src/main/java/app/toprep/data/local/AggregateRepositoryImpl.kt`
- `app/src/main/java/app/toprep/data/sync/SyncEngine.kt`
- `app/src/main/java/app/toprep/data/sync/SyncEffectApplier.kt`
- `app/src/main/java/app/toprep/data/sync/SyncLocalStore.kt`
- `app/src/main/java/app/toprep/data/remote/SupabaseSyncRemoteDataSource.kt`
- `supabase/migrations/20261223000002_sync_apply.sql`
- `supabase/migrations/20261223000004_fix_sync_apply_ambiguity.sql`

`check.sh` fails when any of those files differs from that commit. When the
protocol changes intentionally, update the Kotlin code, `SyncProtocol.tla`,
`SyncProtocol.cfg`, `SyncProtocol.view.mjs`, this README, and the skill together,
rerun the check and statechart report, and move `SYNC_COMMIT` in `check.sh` (plus
the commit recorded in the skill and this README) forward only after confirming
the model still describes the code.
