# Spec: Workout Logging — TopRep V1

_Module id: `workout-logging` · Depends on: `routines`, `exercise-library`, `progression-coach` · Status: approved (2026-12-23)_

## Objective

Let a user start a session from a routine, see pre-filled coach targets, log each set with as few taps as possible, survive crashes/offline, finish the session, and review history.

Success means: a user taps Start on a routine, sees suggested weights/reps per set, completes sets with one tap each (editing when needed), loses nothing if the app dies or the gym has no signal, finishes, and sees the session in History.

## Tech Stack

Inherited from `SPEC-foundation.md`. Module-specific: Compose/M3 logging screen, Room storage for `sessions` aggregates, pure Kotlin session rules in `:domain`, `progression-coach` engine at session creation, WorkManager sync adapter from `foundation`, Vico not needed here.

## Commands

```bash
./gradlew test
./gradlew connectedDebugAndroidTest
./gradlew lintDebug spotlessCheck
```

## Project Structure

```text
app/src/main/java/app/toprep/feature/logging/      # active session, history, detail, ViewModels
app/src/main/java/app/toprep/domain/model/Session.kt # Session, SessionExercise, SetLog, enums
domain/src/main/kotlin/app/toprep/domain/logging/   # pure prefill/validation/finish rules
app/src/main/java/app/toprep/data/sessions/         # SessionRepository (Room aggregate)
app/src/androidTest/java/app/toprep/feature/logging/
```

## Data Model

`sessions` aggregate document (`data` JSON):

```kotlin
data class Session(
    val routineId: String?,             // null if the routine was deleted later; kept for reference
    val routineName: String,            // snapshot at start
    val status: SessionStatus,          // IN_PROGRESS | COMPLETED
    val startedAt: Instant,
    val finishedAt: Instant?,
    val exercises: List<SessionExercise>,
)

data class SessionExercise(
    val id: String,                     // UUID v4
    val exerciseId: String,
    val exerciseName: String,           // snapshot so history survives custom-exercise deletion
    val tracking: TrackingType,
    val position: Int,
    val targetSets: Int,
    val repMin: Int?,                   // rep-based types
    val repMax: Int?,
    val incrementKg: Double?,           // WEIGHT_REPS
    val targetSeconds: Int?,            // DURATION
    val coachAction: CoachAction?,      // WEIGHT_REPS only
    val coachReason: CoachReason?,      // WEIGHT_REPS only
    val sets: List<SetLog>,
)

data class SetLog(
    val id: String,                     // UUID v4
    val setIndex: Int,                  // 0-based, contiguous within the exercise
    val kind: SetKind,                  // WORKING | WARMUP
    val weightKg: Double?,              // WEIGHT_REPS, BODYWEIGHT_REPS (optional added), DURATION (optional)
    val reps: Int?,                     // WEIGHT_REPS, BODYWEIGHT_REPS
    val durationSeconds: Int?,          // DURATION
    val completedAt: Instant?,          // null = not completed
)
```

- Sessions snapshot the routine's slots at start. Later routine edits/deletes never change a session.
- `setId`s are generated once (UUID v4) so local edits/sync stay stable.
- Sessions are aggregate documents synced via `foundation` (drafts included); concurrent edits on two devices resolve whole-session LWW.

## Behavior

- **Start:** from a routine detail → "Start workout". If another session is `IN_PROGRESS`, block and prompt "Resume workout" or "Discard current workout" first. Starting creates the `Session` locally as `IN_PROGRESS` with one `SessionExercise` per slot, in routine order.
- **Prefill at start:**
  - `WEIGHT_REPS`: call `ProgressionCoach.suggest(slotSpec, completedSessions)` (history excludes in-progress sessions). Pre-fill `targetSets` set rows with the suggested `weightKg` and `targetReps[i]`; for `BASELINE`, weight is blank and reps are `[lo] × S`. Store `coachAction`/`coachReason` on the session exercise for the logging screen's "why" line.
  - `BODYWEIGHT_REPS`: target reps `[lo] × S`; weight blank.
  - `DURATION`: target `targetSeconds` per set.
  - Suggested values are only starting values; every set row is editable before and after completion.
- **Logging screen:** one section per exercise (name, target, "why" line for coaches). Each set row shows weight/reps (or reps / seconds) with compact steppers/numeric input, a completed toggle, and a warm-up toggle; the row is completed with one tap/swipe using pre-filled values. "Add set" copies the previous set's values (or the last target). "Remove set" is allowed only while the set is not completed; completed sets must be un-completed first. Completing sets updates UI immediately.
- **Taps and input:** primary actions are thumb-reachable; touch targets ≥ 48dp; numeric keyboards for inputs; no destructive action within one accidental tap. Haptics on set completion.
- **Auto-save:** every mutation (edit value, complete/uncomplete, warm-up toggle, add/remove set, remove exercise) writes the whole session aggregate to Room immediately with `updated_at`/`updated_by` and `PENDING`, and enqueues the debounced sync job. There is no explicit "Save". If the process dies, the draft reloads exactly.
- **Removing an exercise:** allowed only when it has no completed sets; confirmation; positions reindexed. Adding/swapping exercises mid-session is not in v1.
- **Finish:** enabled when at least one completed `WORKING` set exists across the session (warm-ups alone are not enough). Confirmation if any target sets are uncompleted ("Finish with unfinished sets?"). Sets `status = COMPLETED`, `finishedAt = now`, saves, and navigates to the `session-share` summary. Uncompleted sets stay in the document but are ignored by coach/records/volume.
- **Discard:** for an in-progress session; confirmation. If never synced, it is removed locally; if it may exist remotely, write a tombstone. Returns to routine/home.
- **History:** list of completed sessions sorted by `(finishedAt DESC, id DESC)` with routine name, date, duration, set count, PR count (from records, computed for display or summary route). In-progress banner at top with "Resume". Session detail opens the summary view read-only (sharing allowed). No editing/deleting completed sessions in v1.
- **Validation:** weights 0–1000 kg, at most 3 decimals; reps 1–200; duration 1–3600 s; a set cannot be completed until required fields for its tracking type are valid; invalid input shows inline errors and does not save bad values. `BODYWEIGHT_REPS` weight is optional (empty = bodyweight); `WEIGHT_REPS` weight must be present and greater than 0 before completion; `DURATION` needs seconds.
- **Offline/sync:** every operation works offline. Badge/banner shows pending sync. A session synced from another device appears in history on pull.
- **Performance:** opening a session/history parses only needed session aggregates; Room writes happen off the main thread; UI never blocks on network.

## Code Style

```kotlin
sealed interface LoggingError {
    data object MissingWeight : LoggingError
    data object InvalidReps : LoggingError
    data object InvalidDuration : LoggingError
}

fun validateSetForCompletion(set: SetLog, tracking: TrackingType): List<LoggingError> = buildList {
    when (tracking) {
        TrackingType.WEIGHT_REPS -> {
            if (set.weightKg == null || set.weightKg <= 0.0) add(LoggingError.MissingWeight)
            if (set.reps == null || set.reps !in 1..200) add(LoggingError.InvalidReps)
        }
        TrackingType.BODYWEIGHT_REPS -> if (set.reps == null || set.reps !in 1..200) add(LoggingError.InvalidReps)
        TrackingType.DURATION -> if (set.durationSeconds == null || set.durationSeconds !in 1..3600) add(LoggingError.InvalidDuration)
    }
}
```

The active-session ViewModel holds one `StateFlow<Session>`; every event produces a new immutable `Session` through pure reducer functions in `domain/logging` before persisting. Composables render state and emit events only.

## Testing Strategy

- **Pure reducer tests:** start snapshot/prefill for each coach action and tracking type; complete/uncomplete; edit values; warm-up toggle; add/remove set and index reindexing; remove exercise only when no completed sets; finish gate (needs a completed working set; warm-ups alone fail); finish timestamps; discard/tombstone rule; validation per tracking type.
- **Prefill tests:** mock completed history → correct suggestion/reason stored; in-progress sessions excluded; a second routine sharing a ladder sees the first routine's finished session.
- **Repository tests (Robolectric):** draft survives repository/database recreation (process-death simulation); every mutation marks `PENDING`; finish persists `COMPLETED` + `finishedAt`; history ordering; only one in-progress allowed; discard behavior.
- **ViewModel/UI tests:** one-tap completion with prefill; editing completed sets; inline validation; finish confirmation with unfinished sets; add set; warm-up excluded visuals; resume banner; accessibility labels on toggles/buttons.
- **Live-app verification:** `verify-toprep` journey "start workout, log sets, finish, see in history" and an offline run (airplane mode, draft persisted and synced after reconnect).

## Boundaries

- **Always:** snapshot routine slots into the session at start; save every mutation locally before anything else; keep session reducers pure; derive prefill from the coach engine; store timestamps/ids per foundation conventions; keep completed sessions immutable.
- **Ask first:** adding mid-session exercise swap/add, editing/deleting completed sessions, changing set fields (RPE, drop/failure tags, rest), changing finish rules, adding rest timer or supersets.
- **Never:** block logging on network; lose a draft; compute PRs/volume in this module (use `progress-records`); show a workout started without a routine; allow two in-progress sessions; count warm-ups/incomplete sets as progress.

## Success Criteria

1. Starting a routine creates a draft with pre-filled coach targets (or baseline placeholders), stored with the suggestion reason; bodyweight/duration exercises prefill their targets.
2. Every set mutation is saved locally immediately and survives process death; offline draft syncs later.
3. Sets complete with one tap using pre-filled values; all values remain editable; warm-up/incomplete sets are clearly distinct and excluded from completion gate.
4. Only one in-progress session is possible; resume and discard work; exercises with no completed sets can be removed.
5. Finish requires a completed working set, warns about unfinished sets, marks `COMPLETED` with `finishedAt`, and navigates to the summary; history lists sessions newest-first and opens details.
6. Only valid values can be saved; invalid completion attempts show inline errors.
7. `verify-toprep` logging journey (online + offline) passes with evidence.

## Out of Scope (Deferred)

- Rest timer, supersets, drop sets, failure tags, RPE/RIR, exercise notes, plate calculator — later.
- Adding, swapping, or reordering exercises mid-session — later.
- Editing or deleting completed sessions, CSV import/export, repeating a past session — later.
- Wear OS, widgets, quick-settings tile, notification controls — later.
- Live PR banners mid-set — summary-level PRs only in v1.

## Open Questions

- None blocking.
