# Spec: Progression Coach — TopRep V1

_Module id: `progression-coach` · Depends on: `foundation` (domain model) · Status: approved (2026-12-23)_

## Objective

Turn logged history into a clear next-session target using double progression, with a visible reason. The engine is the product's differentiator and is completely pure and deterministic: no stored ladder state, no I/O, no user-facing strings.

Success means: for any weight-and-reps slot, `suggest(...)` returns a baseline, add-reps, add-weight, hold, or deload suggestion derived only from the slot's scheme and completed session history; the same exercise + rep range shares one ladder across routines.

## Tech Stack

Inherited from `SPEC-foundation.md`. Module-specific: pure Kotlin/JVM in `:domain` (`app.toprep.domain.coach`); no Android imports, no dependencies beyond the Kotlin stdlib + domain models. Consumed by `workout-logging` and `session-share`.

## Commands

```bash
./gradlew :domain:test        # engine tests are JVM-only and fast
./gradlew test
./gradlew lintDebug spotlessCheck
```

## Project Structure

```text
domain/src/main/kotlin/app/toprep/domain/coach/
  CoachModels.kt        # CoachSlotSpec, CoachSuggestion, CoachAction, CoachReason
  LadderSelector.kt     # select sessions for a ladder, choose latest, evaluate working sets
  ProgressionCoach.kt   # suggest(spec, completedSessions, tracking)
domain/src/test/kotlin/app/toprep/domain/coach/
  ProgressionCoachTest.kt
  LadderSelectorTest.kt
```

## Inputs

```kotlin
data class CoachSlotSpec(
    val exerciseId: String,
    val targetSets: Int,        // S, 1..10
    val repMin: Int,            // lo
    val repMax: Int,            // hi
    val incrementKg: Double,    // Δ > 0, quarter-kg grid
)

enum class CoachAction { BASELINE, ADD_REPS, ADD_WEIGHT, HOLD_PARTIAL, HOLD_MISS, HOLD_SECOND_MISS, DELOAD }

sealed interface CoachReason {
    data object FirstSession : CoachReason
    data class OnlyNSetsLogged(val done: Int, val required: Int) : CoachReason
    data class AllSetsHitTop(val weightKg: Double, val topReps: Int) : CoachReason
    data class AddReps(val topReps: Int) : CoachReason
    data class MissedBottom(val weightKg: Double, val bottomReps: Int, val missStreak: Int) : CoachReason
    data class DeloadAfterMisses(val weightKg: Double, val misses: Int) : CoachReason
}

data class CoachSuggestion(
    val action: CoachAction,
    val weightKg: Double?,       // null only for BASELINE
    val targetReps: List<Int>,   // always length S, each in [lo, hi]
    val reason: CoachReason,
)
```

- **Ladder identity:** `(exerciseId, repMin, repMax)`. `targetSets` is **not** part of the key; it is taken from the current `CoachSlotSpec`. Different rep ranges are independent ladders.
- **Eligibility:** only `WEIGHT_REPS` exercises. For `BODYWEIGHT_REPS` / `DURATION`, callers do not call the engine (no suggestion).
- **Ladder history:** completed sessions only (`status == COMPLETED`, `finishedAt != null`); in-progress drafts are ignored. A ladder session is any session containing a `SessionExercise` snapshot with the same `exerciseId`, `tracking == WEIGHT_REPS`, and the same `(repMin, repMax)` where the routine/session's target at that time matches. Sessions are ordered newest-first by `(finishedAt DESC, id DESC)` for determinism. A ladder session with no completed working sets is skipped.
- **Working sets:** only sets with `kind == WORKING` and `completedAt != null` count. Warm-up and incomplete sets are ignored everywhere in the engine.
- **Session weight `W`:** the modal weight among the latest ladder session's completed working sets; ties go to the heaviest weight. Only sets at weight `W` are evaluated for progression (other-weight sets still exist for PRs/volume).
- **Evaluated sets:** the first `S` completed working sets at weight `W` in set order. Extra sets are ignored for progression.

## Rules

Given the latest ladder session with session weight `W`, evaluated reps `r_1..r_k` (k ≤ S):

1. **No ladder history → `BASELINE`:** `weightKg = null`, `targetReps = [lo] × S`, reason `FirstSession`. The lifter picks their starting weight.
2. **`k < S` → `HOLD_PARTIAL`:** `weightKg = W`; targets are `[min(hi, max(lo, r_i)) for i < k]` followed by `lo` for missing sets; reason `OnlyNSetsLogged(k, S)`. Not counted in the miss streak.
3. **All `S` sets have `r_i ≥ hi` → `ADD_WEIGHT`:** `weightKg = round3(W + Δ)`, `targetReps = [lo] × S`, reason `AllSetsHitTop(W, hi)`.
4. **Else if all `S` sets have `r_i ≥ lo` → `ADD_REPS`:** `weightKg = W`; per set `target_i = if (r_i ≥ hi) hi else r_i + 1`; reason `AddReps(hi)`. At least one set is below `hi`, so at least one target increases.
5. **Else (some `r_i < lo`) → miss.** Compute `missStreak` = 1 + the number of consecutive previous ladder **attempts** that were misses. An attempt is a ladder session whose session weight is `W` and whose evaluated count is `k ≥ S`; partial sessions do not add to or reset the streak; a non-miss attempt at `W` resets it; a different weight starts a fresh count.
   - `missStreak == 1` → `HOLD_MISS`: `weightKg = W`, `targetReps = [lo] × S`, reason `MissedBottom(W, lo, 1)`.
   - `missStreak == 2` → `HOLD_SECOND_MISS`: same target, reason `MissedBottom(W, lo, 2)` (UI flags that a third miss will suggest a deload).
   - `missStreak ≥ 3` → `DELOAD`: `weightKg = roundDownToHalfKg(W × 0.9)`, `targetReps = [lo] × S`, reason `DeloadAfterMisses(W, missStreak)`. If rounding ever produced a weight ≥ W, subtract `Δ` and clamp at 0. After logging the deload weight, the next suggestion starts from the new weight (streak resets naturally).

Rounding: weights are kg with 3-decimal precision (`round3`); deload weights use `roundDownToHalfKg`. Weights never increase outside rule 3, and never decrease outside rule 5's `DELOAD`.

The engine **recommends only**. Logging pre-fills the suggestion; the user may change any number; the next suggestion is computed from what was actually logged. There is no "accept" state and no override flag.

## Worked Examples (bench, 3 × 8–12, Δ = 2.5 kg)

| Last session | Result |
|---|---|
| (no history) | `BASELINE` · weight — · 8/8/8 |
| 80 kg: 12, 11, 10 | `ADD_REPS` · 80 kg · 12/12/11 |
| 80 kg: 12, 12, 12 | `ADD_WEIGHT` · 82.5 kg · 8/8/8 |
| 80 kg: 7, 7, 6 | `HOLD_MISS` · 80 kg · 8/8/8 |
| second consecutive miss at 80 kg | `HOLD_SECOND_MISS` · 80 kg · 8/8/8 |
| third consecutive miss at 80 kg | `DELOAD` · 72 kg · 8/8/8 |
| 80 kg: 12, 12 (third set not logged) | `HOLD_PARTIAL` · 80 kg · 12/12/8 |
| 80 kg: 12, 12, 13 | `ADD_WEIGHT` · 82.5 kg · 8/8/8 (reps ≥ hi count as top) |
| 80 kg × 2 sets, 82.5 kg × 1 set (all ≥ hi) | session weight 80 kg; only the two 80 kg sets evaluated → `HOLD_PARTIAL` |

## Code Style

```kotlin
fun suggest(
    spec: CoachSlotSpec,
    completedSessions: List<Session>,
): CoachSuggestion {
    val attempts = LadderSelector.attemptsFor(spec, completedSessions)
    val latest = attempts.firstOrNull() ?: return baseline(spec)
    return when (val outcome = LadderSelector.evaluate(spec, latest)) {
        is Outcome.Partial -> holdPartial(spec, outcome)
        is Outcome.Miss -> miss(spec, attempts)
        is Outcome.InRange -> addRepsOrWeight(spec, outcome)
    }
}
```

`LadderSelector` is pure; `ProgressionCoach` is a pure function of `(spec, completedSessions)`. No side effects, no global state, no UI text.

## Testing Strategy

- **Table-driven unit tests** cover every branch and each worked example above, including: `lo`/`hi` boundaries; reps above `hi`; multiple sets; extra sets ignored; fewer sets (partial) and its target list; warm-up and incomplete sets ignored; varied weights with modal/tie selection; partial sessions not affecting miss streak; miss streak reset by a non-miss attempt or a different weight; third-miss deload math and rounding; deload streak reset; baseline; no eligible working sets.
- **Ladder tests:** same exercise + same range shares history across different routines; different range isolated; `targetSets` difference still shares the ladder; deterministic ordering on equal `finishedAt` (id tie-break); `BODYWEIGHT_REPS`/`DURATION` return no suggestion; exercises with the same name but different ids are separate ladders.
- **Invariants (always asserted):** `targetReps.size == S`; every target in `[lo, hi]`; `BUMP` only when all S evaluated sets ≥ `hi`; weight decreases only for `DELOAD`; identical inputs → identical output.
- **Coverage:** 100% branch coverage of `domain/coach`. Formal/property-based verification for coach invariants is the second candidate target for `create-formal-verification-skill` after the sync protocol.
- **Command:** `./gradlew :domain:test`.

## Boundaries

- **Always:** keep the engine pure and deterministic; derive suggestions from actual completed working sets; return structured actions/reasons (UI owns copy); preserve ladder identity `(exerciseId, repMin, repMax)`; document rule changes with updated worked examples and tests.
- **Ask first:** changing the ladder key, deload threshold/math, rep-range semantics, adding new actions/reasons, adding RPE or percentage-based progression.
- **Never:** store ladder state or an "accepted suggestion" flag; auto-change routines; treat warm-up/incomplete sets as progress; decrease weight except via `DELOAD`; add user-facing strings or Android imports to `:domain`.

## Success Criteria

1. `suggest` implements rules 1–5 exactly; every worked example and branch has a passing test.
2. Ladders are keyed by exercise + rep range and shared across routines; independent ladders never leak into each other.
3. Warm-ups, incomplete sets, drafts, and non-weight-reps exercises never affect suggestions; bodyweight/duration callers receive no suggestion.
4. Suggestion reasons are structured and sufficient for the UI to render the "why" line; no strings in the engine.
5. `domain/coach` achieves 100% branch coverage; `./gradlew :domain:test` is green; no Android imports.
6. Logging and summary use the engine as their only source of suggested weights/targets; actual logged values always drive the next suggestion.

## Out of Scope (Deferred)

- RPE/RIR-based autoregulation, rate of perceived exertion, AMRAP flags, failure set handling — deterministic double progression only.
- Percentage-based programs, periodization, mesocycles, 1RM targets, auto-regulated deloads beyond the 3-miss rule.
- Plate/gym-aware rounding, equipment profiles, dumbbell-size rounding — suggestions use the slot increment; rounding to actual plates/dumbbells later.
- Bodyweight/duration coach logic — logged only in v1.
- Machine-learning or AI coaching — rule engine only, explainable by design.
- Persisted ladder/state tables — always derived from session history.

## Open Questions

- None blocking.
