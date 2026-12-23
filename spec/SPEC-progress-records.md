# Spec: Progress & Records — TopRep V1

_Module id: `progress-records` · Depends on: `exercise-library`, `workout-logging` · Status: approved (2026-12-23)_

## Objective

Compute personal records, estimated 1RM, progression chart data, and session comparison metrics from completed sessions. Everything here is pure calculation over session history — no stored aggregates, no Android imports, no mutation of sessions.

Success means: for a completed session the app correctly awards Heaviest Weight and Best Set Volume PRs (or reports a baseline), shows per-exercise progression trends over time, and provides accurate session volume/delta numbers to the summary.

## Tech Stack

Inherited from `SPEC-foundation.md`. Module-specific: pure Kotlin/JVM in `:domain` (`app.toprep.domain.records`); Vico `compose-m3` only in the UI layer for the exercise chart; no other new dependencies.

## Commands

```bash
./gradlew :domain:test
./gradlew test
./gradlew connectedDebugAndroidTest
./gradlew lintDebug spotlessCheck
```

## Project Structure

```text
domain/src/main/kotlin/app/toprep/domain/records/
  EligibleSets.kt        # completed working sets, weight-reps filter
  PersonalRecords.kt     # session PR awards, baselines, all-time records
  EstimatedOneRepMax.kt  # Epley e1RM + chart series
  SessionComparison.kt   # working volume + previous-session deltas
domain/src/test/kotlin/app/toprep/domain/records/
app/src/main/java/app/toprep/feature/progress/   # exercise progress screen + Vico chart + ViewModel
```

## Calculation Rules

All functions read **completed** sessions only (`status == COMPLETED`, `finishedAt != null`). Sessions are ordered by `(finishedAt ASC, id ASC)` for history and `(finishedAt DESC, id DESC)` where newest-first is needed.

**Eligible set:** a `SetLog` with `kind == WORKING`, `completedAt != null`, inside a session exercise with `tracking == WEIGHT_REPS`, with `weightKg != null && weightKg > 0`, `reps != null && reps >= 1`. Warm-up sets, incomplete sets, `BODYWEIGHT_REPS`, and `DURATION` sets never create weight-based PRs or e1RM values.

### Personal Records (per exercise, per session)

- **Heaviest Weight** for a session + exercise = max `weightKg` across all eligible sets for that exercise in the session (all session exercises with the same `exerciseId` combined — rules apply per exercise, not per rep-range ladder).
- **Best Set Volume** for a session + exercise = max `weightKg × reps` across those eligible sets.
- **Prior bests** = the maximum values across eligible sets for that exercise in all completed sessions **strictly earlier** in the `(finishedAt ASC, id ASC)` order. The first session containing the exercise has no prior best → **baseline**: report `isBaseline = true`, award **no PR badge**.
- A PR is awarded only when the session's value is **strictly greater** than the prior best. Ties are not PRs.
- At most one Heaviest Weight PR and one Best Set Volume PR per exercise per session; each carries the new value, previous value, and the winning `setId`.
- Adding a later session, or recomputing after any session is removed, always yields the records implied by the remaining history (pure recomputation, no stored PR table).

### Estimated 1RM (Epley)

- Per eligible set: `e1RM = weightKg × (1 + reps / 30)`. For `reps == 1`, `e1RM = weightKg`.
- Eligible reps for e1RM: **1–12 inclusive**. Sets with reps > 12 are excluded from e1RM (estimates become unreliable).
- All-time best e1RM for an exercise = max per-set e1RM across all completed sessions.
- **Chart series:** one point per completed session that has at least one eligible e1RM set for the exercise: `(x = finishedAt, y = max e1RM in that session)`, ordered ascending. Sessions with no eligible set produce no point. Display rounding is a UI concern; stored values keep 3-decimal precision.

### Session Comparison (for the session summary)

- **Working volume** of a session exercise = `Σ(weightKg × reps)` over its completed `WORKING` sets, for `WEIGHT_REPS` only.
- **Previous same-ladder session** for a session exercise = the most recent completed session earlier in `(finishedAt ASC, id ASC)` order containing a session exercise with the same `(exerciseId, repMin, repMax)` (the coach ladder key) that has at least one eligible set.
- Comparison returns: `currentVolumeKg`, `previousVolumeKg?`, `deltaKg?`, `deltaPercent?` (null when no previous session or previous volume is 0), and `isFirstTime` (true when no previous same-ladder session).
- For `BODYWEIGHT_REPS`/`DURATION`, volume/delta are not defined (return only set/rep/second totals).

## Code Style

```kotlin
data class PrAward(
    val type: PrType,               // HEAVIEST_WEIGHT | BEST_SET_VOLUME
    val exerciseId: String,
    val value: Double,
    val previousValue: Double,
    val setId: String,
)

sealed interface ExerciseSessionRecord {
    data class Baseline(val exerciseId: String) : ExerciseSessionRecord
    data class Awards(val exerciseId: String, val prs: List<PrAward>) : ExerciseSessionRecord
}

fun sessionRecords(session: Session, allSessions: List<Session>): List<ExerciseSessionRecord> = …
```

Pure functions, immutable inputs, no sorting side effects; deterministic tie-breaks documented above. Use `Double` totals rounded to 3 decimals at output boundaries.

## Testing Strategy

- **Pure unit tests (JUnit 4 + Truth):** eligible-set filtering (warm-up, incomplete, bodyweight, duration, zero/negative weight); first-session baseline → no PRs; strict-greater PR logic; ties are not PRs; multiple sets and multiple exercises in a session; one PR per type per exercise; two PR types in one session; PR values/previous values/winning set ids; independent per-exercise histories; session order tie-break by id; recomputation with sessions inserted before/after gives correct records.
- **e1RM tests:** Epley values (`100×5 → 116.667`, `100×1 → 100`, `60×12 → 84`), reps 13 excluded, series ordering, one point per session using the session max, all-time best, empty series, display-precision independence.
- **Comparison tests:** working volume sums only working weight-rep sets; previous same-ladder session selection across routines; different rep range is not compared; first time; previous volume zero; deltas and percent; bodyweight/duration return no volume.
- **Integration/UI tests:** exercise progress screen stats + chart with fake repository; empty state with no points; one-point state; chart renders with ≥ 2 points (Vico); summary-related helpers exercised through ViewModel tests.
- **Performance check:** a unit test over a generated history of 1,000 sessions with ~30 sets completes well under a second on JVM.
- **Live-app verification:** `verify-toprep` journey "finish a session and see PR baseline/PR on the exercise progress screen".

## Boundaries

- **Always:** compute PRs/e1RM/chart/comparison from pure functions in `:domain/records`; exclude warm-ups, incomplete sets, and non-weight-reps exercises from weight-based records; recompute from history instead of storing derived PR rows; keep tie-breaks deterministic.
- **Ask first:** adding PR types, changing e1RM formula/rep limit, changing the ladder-prior definition for comparisons, persisting any derived record state, adding bodyweight/duration records.
- **Never:** count warm-up/incomplete sets as PRs or volume; mutate sessions; show stored/fake PRs that disagree with recomputation; use formulas different from this spec in UI code.

## Success Criteria

1. `sessionRecords` returns baselines for first sessions and strict PR awards with previous values otherwise; the two PR types are independent; at most one of each per exercise per session.
2. Warm-up, incomplete, bodyweight, duration, and zero-weight sets never affect PRs/e1RM/volume.
3. Exercise stats expose all-time Heaviest Weight, Best Set Volume, best e1RM, and an ascending chart series of per-session max e1RM with correct point selection.
4. Session comparison returns working volume and delta vs the previous same-ladder session (or first-time).
5. Pure tests cover every rule and edge case; the 1,000-session performance check passes; `:domain` has no Android imports.
6. Exercise progress screen shows stats/chart with loading, empty, one-point, and populated states; accessible labels exist for chart values.
7. `verify-toprep` records journey passes with evidence.

## Out of Scope (Deferred)

- Rep-count "set records" table (best weight per rep count), session-volume PRs, lifetime PR history/timeline — later.
- Live PR detection mid-session — PRs appear in the end-of-session summary.
- Bodyweight/duration PRs, estimated 1RM for reps > 12, strength scores/rankings, projections — later.
- Caching derived records in the database, exporting stats/CSV — later.
- Comparing across different rep ranges or routines beyond the same-ladder delta — later.

## Open Questions

- None blocking.
