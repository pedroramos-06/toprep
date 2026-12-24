---- MODULE SyncProtocol ----
(*
  Formal model of TopRep's offline sync protocol for one aggregate record.

  Aligned with:
    - domain/src/main/kotlin/app/toprep/domain/sync/RecordVersion.kt (LWW ordering)
    - domain/src/main/kotlin/app/toprep/domain/sync/MergeOutcome.kt (resolveMerge)
    - domain/src/main/kotlin/app/toprep/domain/sync/SyncStateMachine.kt
      (planPush, applyPushResult, applyPullPage, planPullRecord)
    - domain/src/main/kotlin/app/toprep/domain/sync/Effects.kt
      (LocalSyncState, SyncWatermarks, PushResult)
    - app/src/main/java/app/toprep/data/local/AggregateRepositoryImpl.kt
      (local writes set PENDING; deletes are tombstones)
    - app/src/main/java/app/toprep/data/sync/SyncEngine.kt
      (push/pull adapter and the RPC-to-local-ack crash window)
    - app/src/main/java/app/toprep/data/sync/SyncEffectApplier.kt
      (decidePush, decidePullRecord, applyAdvanceWatermark)
    - supabase/migrations/20261223000002_sync_apply.sql and
      20261223000004_fix_sync_apply_ambiguity.sql (server-side LWW upsert)

  Scope and bounds:
    - one aggregate kind and one record id (the row is keyed by id everywhere,
      so duplicate rows per id are unrepresentable);
    - two replicas (Clients = {1, 2}; 1 sorts before 2 like device ids) and the
      server;
    - timestamps come from Times, payloads from Payloads, and deleted is the
      tombstone flag;
    - at most one RPC is in flight at a time, and local writes pause while an
      RPC is in flight;
    - local writes to the modeled record strictly increase that record's
      timestamp (AggregateRepositoryImpl.update/delete use a timestamp strictly
      greater than the stored row's updated_at) and are rejected on an
      already-tombstoned local row, matching AggregateRepositoryImpl.
*)
EXTENDS Naturals, Sequences

CONSTANTS Clients, Times, Payloads

NoRecord == [time |-> 0, device |-> 0, data |-> "none", deleted |-> FALSE]

MakeRecord(t, d, p, del) ==
    [time |-> t, device |-> d, data |-> p, deleted |-> del]

Version(r) == <<r.time, r.device>>

NO_VERSION == <<0, 0>>

(* resolveMerge comparator: (updated_at, updated_by) lexicographic, larger wins. *)
NewerVersion(a, b) ==
    (a[1] > b[1]) \/ (a[1] = b[1] /\ a[2] > b[2])

Newer(a, b) ==
    NewerVersion(Version(a), Version(b))

MaxVersion(a, b) ==
    IF NewerVersion(b, a) THEN b ELSE a

MaxTombstoneVersion(current, record) ==
    IF record = NoRecord THEN current
    ELSE IF ~record.deleted THEN current
    ELSE MaxVersion(current, Version(record))

(* sync_apply: insert when absent; otherwise accept only a strictly newer version. *)
ApplyServer(current, incoming) ==
    IF current = NoRecord
    THEN [record |-> incoming, accepted |-> TRUE]
    ELSE IF Newer(incoming, current)
        THEN [record |-> incoming, accepted |-> TRUE]
        ELSE [record |-> current, accepted |-> FALSE]

(* applyPushResult: keep newer local pending for retry; take newer canonical; equal marks synced. *)
PushAckLocal(current, state, canonical) ==
    IF state = "SYNCED"
    THEN [record |-> current, state |-> "SYNCED"]
    ELSE IF Newer(current, canonical)
        THEN [record |-> current, state |-> "PENDING"]
        ELSE IF Newer(canonical, current)
            THEN [record |-> canonical, state |-> "SYNCED"]
            ELSE [record |-> current, state |-> "SYNCED"]

(* planPullRecord/applyPullPage: insert unknown, keep newer local, take newer remote, equal marks pending synced. *)
PullMerge(current, state, remote) ==
    IF remote = NoRecord
    THEN [record |-> current, state |-> state]
    ELSE IF current = NoRecord
        THEN [record |-> remote, state |-> "SYNCED"]
        ELSE IF Newer(current, remote)
            THEN [record |-> current, state |-> state]
            ELSE IF Newer(remote, current)
                THEN [record |-> remote, state |-> "SYNCED"]
                ELSE [record |-> current, state |-> IF state = "PENDING" THEN "SYNCED" ELSE state]

VARIABLES
    serverRecord,
    serverHistory,
    local,
    syncState,
    watermarks,
    rpcKind,
    rpcOwner,
    everMaxVersion,
    everTombstoneVersion,
    seenServerWrites

Init ==
    /\ serverRecord = NoRecord
    /\ serverHistory = <<>>
    /\ local = [c \in Clients |-> NoRecord]
    /\ syncState = [c \in Clients |-> "SYNCED"]
    /\ watermarks = [c \in Clients |-> 0]
    /\ rpcKind = "NONE"
    /\ rpcOwner = 0
    /\ everMaxVersion = [c \in Clients |-> NO_VERSION]
    /\ everTombstoneVersion = [c \in Clients |-> NO_VERSION]
    /\ seenServerWrites = [c \in Clients |-> 0]

Idle == rpcKind = "NONE" /\ rpcOwner = 0

(* AggregateRepositoryImpl create/update/delete: stamps device + time and PENDING; delete is a
   tombstone; update/delete use a timestamp strictly greater than the stored row's (monotonic guard). *)
LocalWrite(c, t, p, del) ==
    /\ Idle
    /\ (local[c] = NoRecord => del = FALSE)
    /\ (local[c] /= NoRecord => ~local[c].deleted /\ local[c].time < t)
    /\ LET next == MakeRecord(t, c, p, del)
       IN /\ local' = [local EXCEPT ![c] = next]
          /\ syncState' = [syncState EXCEPT ![c] = "PENDING"]
          /\ everMaxVersion' = [everMaxVersion EXCEPT ![c] = MaxVersion(everMaxVersion[c], Version(next))]
          /\ everTombstoneVersion' = [everTombstoneVersion EXCEPT ![c] = MaxTombstoneVersion(everTombstoneVersion[c], next)]
          /\ UNCHANGED <<rpcKind, rpcOwner, watermarks, serverRecord, serverHistory, seenServerWrites>>

(* SyncEngine.executePush calls sync_apply; the response is not saved locally yet. *)
PushCall(c) ==
    /\ Idle
    /\ syncState[c] = "PENDING"
    /\ local[c] /= NoRecord
    /\ LET applied == ApplyServer(serverRecord, local[c])
       IN /\ serverRecord' = applied.record
          /\ serverHistory' = IF applied.accepted
                              THEN Append(serverHistory, local[c])
                              ELSE serverHistory
          /\ rpcKind' = "PUSH"
          /\ rpcOwner' = c
          /\ UNCHANGED <<local, syncState, watermarks, everMaxVersion, everTombstoneVersion, seenServerWrites>>

(* SyncEffectApplier.decidePush persists applyPushResult against the current local row. *)
PushAck(c) ==
    /\ rpcKind = "PUSH" /\ rpcOwner = c
    /\ LET outcome == PushAckLocal(local[c], syncState[c], serverRecord)
       IN /\ local' = [local EXCEPT ![c] = outcome.record]
          /\ syncState' = [syncState EXCEPT ![c] = outcome.state]
          /\ everMaxVersion' = [everMaxVersion EXCEPT ![c] = MaxVersion(everMaxVersion[c], Version(outcome.record))]
          /\ everTombstoneVersion' = [everTombstoneVersion EXCEPT ![c] = MaxTombstoneVersion(everTombstoneVersion[c], outcome.record)]
          /\ seenServerWrites' = [seenServerWrites EXCEPT ![c] = Len(serverHistory)]
          /\ rpcKind' = "NONE"
          /\ rpcOwner' = 0
          /\ UNCHANGED <<watermarks, serverRecord, serverHistory>>

(* Crash between the server accepting a push and the local ack transaction committing. *)
PushCrash(c) ==
    /\ rpcKind = "PUSH" /\ rpcOwner = c
    /\ rpcKind' = "NONE"
    /\ rpcOwner' = 0
    /\ UNCHANGED <<local, syncState, watermarks, everMaxVersion, everTombstoneVersion, serverRecord, serverHistory, seenServerWrites>>

(* SyncEngine.executePull asks for rows with updated_at >= the stored watermark. *)
PullCall(c) ==
    /\ Idle
    /\ rpcKind' = "PULL"
    /\ rpcOwner' = c
    /\ UNCHANGED <<local, syncState, watermarks, everMaxVersion, everTombstoneVersion, serverRecord, serverHistory, seenServerWrites>>

(* applyPullPage/planPullRecord merge plus SyncWatermarks.withAdvanced. *)
PullAck(c) ==
    /\ rpcKind = "PULL" /\ rpcOwner = c
    /\ LET remote == IF serverRecord /= NoRecord /\ serverRecord.time >= watermarks[c]
                     THEN serverRecord
                     ELSE NoRecord
           outcome == PullMerge(local[c], syncState[c], remote)
           nextWatermark == IF remote = NoRecord
                            THEN watermarks[c]
                            ELSE IF remote.time > watermarks[c]
                                 THEN remote.time
                                 ELSE watermarks[c]
       IN /\ local' = [local EXCEPT ![c] = outcome.record]
          /\ syncState' = [syncState EXCEPT ![c] = outcome.state]
          /\ watermarks' = [watermarks EXCEPT ![c] = nextWatermark]
          /\ everMaxVersion' = [everMaxVersion EXCEPT ![c] = MaxVersion(everMaxVersion[c], Version(outcome.record))]
          /\ everTombstoneVersion' = [everTombstoneVersion EXCEPT ![c] = MaxTombstoneVersion(everTombstoneVersion[c], outcome.record)]
          /\ seenServerWrites' = [seenServerWrites EXCEPT ![c] = Len(serverHistory)]
          /\ rpcKind' = "NONE"
          /\ rpcOwner' = 0
          /\ UNCHANGED <<serverRecord, serverHistory>>

(* Crash between the pull response and persisting the merge/watermark. *)
PullCrash(c) ==
    /\ rpcKind = "PULL" /\ rpcOwner = c
    /\ rpcKind' = "NONE"
    /\ rpcOwner' = 0
    /\ UNCHANGED <<local, syncState, watermarks, everMaxVersion, everTombstoneVersion, serverRecord, serverHistory, seenServerWrites>>

Next ==
    \/ \E c \in Clients, t \in Times, p \in Payloads, del \in BOOLEAN :
         LocalWrite(c, t, p, del)
    \/ \E c \in Clients : PushCall(c)
    \/ \E c \in Clients : PushAck(c)
    \/ \E c \in Clients : PushCrash(c)
    \/ \E c \in Clients : PullCall(c)
    \/ \E c \in Clients : PullAck(c)
    \/ \E c \in Clients : PullCrash(c)

(* Server accepted versions are non-decreasing: a newer version is never replaced by an older one. *)
ServerAcceptedVersionNeverMovesBackwards ==
    \A i, j \in 1..Len(serverHistory) :
        i < j => ~Newer(serverHistory[i], serverHistory[j])

(* Every accepted write stays on the server: the current row is the last accepted write and is never dropped. *)
AcceptedWritesAreDurable ==
    /\ (serverRecord = NoRecord => Len(serverHistory) = 0)
    /\ (serverRecord /= NoRecord =>
            Len(serverHistory) > 0 /\ serverRecord = serverHistory[Len(serverHistory)])

(* Retrying a push never records a duplicate accepted version. *)
RetriesDoNotDuplicateState ==
    \A i, j \in 1..Len(serverHistory) :
        i < j => Version(serverHistory[i]) /= Version(serverHistory[j])

(* Safety form of convergence: a synced replica that has seen the server's current accepted write holds the server row. *)
LocalReplicasConverge ==
    \A c \in Clients :
        (rpcKind = "NONE" /\ syncState[c] = "SYNCED"
         /\ seenServerWrites[c] = Len(serverHistory))
        => local[c] = serverRecord

(* A local replica's record version never moves backwards; an older write cannot replace it. *)
AcknowledgedWritesNeverMoveBackwards ==
    \A c \in Clients :
        \/ (local[c] = NoRecord /\ everMaxVersion[c] = NO_VERSION)
        \/ (local[c] /= NoRecord /\ Version(local[c]) = everMaxVersion[c])

(* An older update cannot replace an acknowledged tombstone; only a strictly newer update may. *)
TombstonesNotResurrectedByOlderWrites ==
    \A c \in Clients :
        (everTombstoneVersion[c] /= NO_VERSION /\ local[c] /= NoRecord)
        => (local[c].deleted \/ NewerVersion(Version(local[c]), everTombstoneVersion[c]))

====
