# Spec: Routines — TopRep V1

_Module id: `routines` · Depends on: `exercise-library` · Status: approved (2026-12-23)_

## Objective

Let users build reusable workout routines: ordered exercise slots, each with a target (sets, rep range, increment). Routines are templates for sessions; editing or deleting a routine never changes past sessions.

Success means: a user creates a routine from library/custom exercises, edits targets and order, deletes it, and can start a workout from it (logging module).

## Tech Stack

Inherited from `SPEC-foundation.md`. Module-specific: Compose/M3 UI, Room aggregate storage for `routines`, pure Kotlin validation/defaults in `:domain`, sync via `foundation`.

## Commands

```bash
./gradlew test
./gradlew connectedDebugAndroidTest
./gradlew lintDebug spotlessCheck
```

## Project Structure

```text
app/src/main/java/app/toprep/feature/routines/     # list, detail, editor screens + ViewModels
app/src/main/java/app/toprep/domain/model/Routine.kt # Routine, RoutineSlot, targets
domain/src/main/kotlin/app/toprep/domain/routine/  # pure validation + defaults resolution
app/src/main/java/app/toprep/data/routines/        # RoutineRepository (Room aggregate, PENDING sync state)
app/src/androidTest/java/app/toprep/feature/routines/
```

## Data Model

`routines` aggregate document (`data` JSON):

```kotlin
data class Routine(
    val name: String,
    val slots: List<RoutineSlot>,       // ordered by position, 0..n-1
)

data class RoutineSlot(
    val id: String,                     // UUID v4
    val exerciseId: String,             // builtin:<slug> or custom UUID
    val position: Int,
    val targetSets: Int,                // 1..10
    val repMin: Int?,                   // WEIGHT_REPS, BODYWEIGHT_REPS
    val repMax: Int?,                   // WEIGHT_REPS, BODYWEIGHT_REPS, >= repMin, <= 100
    val incrementKg: Double?,           // WEIGHT_REPS only, > 0, quarter-kg grid, <= 20
    val targetSeconds: Int?,            // DURATION only: 1..3600
)
```

- Target shape follows the resolved exercise's `tracking` type: `WEIGHT_REPS` uses `repMin`/`repMax`/`incrementKg`; `BODYWEIGHT_REPS` uses `repMin`/`repMax`; `DURATION` uses `targetSeconds`.
- Ladder key (for duplicate prevention and coach matching): `(exerciseId, repMin, repMax)` for rep-based exercise types; `(exerciseId)` for `DURATION`.

## Behavior

- **List:** all non-deleted routines sorted by name (case-insensitive, tie by id), each showing name and slot count. Empty state → "Create routine". One primary action "New routine".
- **Create/edit:** name (trimmed, 1–60 chars) and ordered slots. Add exercise via a picker over the exercise library (search/filter; unavailable tombstoned custom exercises excluded). Edit a slot's target; remove slot; reorder with accessible **Move up / Move down** controls (drag reorder deferred). Duplicate exercises are allowed only when the ladder key differs.
- **Slot defaults on add:** `targetSets`, `repMin`, `repMax` come from the global default rep style in settings (`STRENGTH` 3×3–5, `HYPERTROPHY` 3×8–12, `ENDURANCE` 3×12–20); `incrementKg` comes from the exercise's `defaultIncrementKg` (fallback 2.5 kg for `WEIGHT_REPS`); `DURATION` slots start with `targetSets = style.sets` and `targetSeconds = 60`. Everything is editable per slot.
- **Save:** allowed only with a valid name and at least 1 slot; validation errors are shown inline and block saving. A routine referencing a deleted custom exercise can be displayed and edited, but cannot start a session until that slot is removed/replaced (the slot shows "Exercise unavailable").
- **Delete routine:** confirmation → tombstone; removed from the list. Existing sessions keep their own snapshot and remain in history.
- **Start workout:** CTA on routine detail delegates to `workout-logging` (disabled when the routine is invalid or empty; shows the reason). Routines never write sessions themselves.
- **Persistence/sync:** every save writes the whole routine aggregate locally as `PENDING` (Room source of truth) and syncs via `foundation`; LWW on `updated_at`/`updated_by` means concurrent edits on two devices resolve to the last save of the whole routine. Cloud/session sync never blocks the editor; offline edits save immediately.
- **Name uniqueness:** not required; names may repeat.

## Validation Rules (pure, testable)

- Name: trimmed, 1–60 characters after trimming; reject blank.
- Slots: 1–20; positions are contiguous `0..n-1` after any edit; slot id unique.
- `targetSets`: 1..10.
- Rep targets: `repMin ≥ 1`, `repMax ≥ repMin`, `repMax ≤ 100`.
- `incrementKg`: at least 0.25, multiple of 0.25, at most 20, rounded to 3 decimals.
- `targetSeconds`: 1..3600.
- Exercise must exist and be non-deleted at save time; fields not belonging to the exercise's tracking type must be null.
- No two slots share a ladder key.

## Code Style

```kotlin
sealed interface RoutineValidation {
    data object Valid : RoutineValidation
    data class Invalid(val errors: List<RoutineError>) : RoutineValidation
}

fun validateRoutine(routine: Routine, exercises: ExerciseLookup): RoutineValidation = buildList {
    if (routine.name.trim().isEmpty()) add(RoutineError.BlankName)
    if (routine.slots.isEmpty()) add(RoutineError.NoSlots)
    if (routine.slots.size > MAX_SLOTS) add(RoutineError.TooManySlots)
    // …target ranges, ladder-key duplicates, missing/tombstoned exercise…
}.let { if (it.isEmpty()) RoutineValidation.Valid else RoutineValidation.Invalid(it) }
```

Validation and default-slot creation live in `domain/routine`, independent of Compose and Room. Screens observe one immutable `RoutineEditorState`.

## Testing Strategy

- **Pure tests:** name/slot/set/rep/increment bounds; per-tracking field shape; ladder-key duplicate detection (same exercise + same range rejected; different range allowed); slot defaults for each rep style and tracking type; move up/down at boundaries; position reindexing; missing/tombstoned exercise detection.
- **Repository tests (Robolectric):** create/edit/delete routine round-trips through Room as `PENDING`; deletion tombstones; existing sessions unaffected by later routine edits (snapshot test); unavailable exercise blocks start.
- **ViewModel/UI tests:** editor add/edit/reorder/remove/save flows; inline validation errors; dirty-exit confirmation; delete confirmation; list empty state; picker search/filter; accessibility labels on move controls.
- **Live-app verification:** `verify-toprep` feature "create a routine" (add exercises, set range, reorder, save, see in list).

## Boundaries

- **Always:** store targets as a per-session snapshot source only (sessions copy them); validate before save; use pure defaults/validation functions; order slots by contiguous position; write aggregates through the foundation sync path.
- **Ask first:** adding slot fields (rest time, notes, supersets), changing bounds, changing default rep styles, changing ladder-key rules, adding routine sharing/import.
- **Never:** mutate completed sessions when a routine changes; allow saving invalid targets; include deleted exercises in the picker; add drag-and-drop without an accessible alternative; hard-delete routines.

## Success Criteria

1. Users can create, edit, reorder, and delete routines; list and empty states are polished and accessible.
2. Slot defaults follow the global rep style and exercise increment; all targets can be edited per slot within validation bounds.
3. Validation blocks blank names, empty routines, out-of-range targets, mismatched tracking fields, missing exercises, and duplicate ladder keys.
4. Deleting a routine hides it from the list and leaves past sessions intact; routines with an unavailable exercise show it and block starting.
5. Routine edits save locally offline immediately (`PENDING`) and sync via `foundation`; LWW is documented and tested.
6. `verify-toprep` routine-creation journey passes with evidence.

## Out of Scope (Deferred)

- Drag-and-drop reorder — move up/down ships first; add a reorder library later if needed.
- Scheduling/calendar, folders, tags, notes, rest times, supersets, warm-up set templates — later.
- Routine duplication, routine templates/presets, sharing/importing routines — later.
- Per-exercise default rep ranges stored on the exercise (beyond default increment) — global style + per-slot edits cover v1.
- Starting an empty/freestyle workout — v1 starts from a routine only.

## Open Questions

- None blocking.
