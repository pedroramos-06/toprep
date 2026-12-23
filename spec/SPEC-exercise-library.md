# Spec: Exercise Library — TopRep V1

_Module id: `exercise-library` · Depends on: `foundation` · Status: approved (2026-12-23)_

## Objective

Give users a built-in library of exercises with images/demos and the ability to create, edit, and delete their own custom exercises. This is the source of exercises for routines and sessions.

Success means: a user can search/filter built-ins, see an exercise's demo and details offline if cached, create a custom exercise, and use either kind in a routine.

## Tech Stack

Inherited from `SPEC-foundation.md`. Module-specific: bundled JSON asset + kotlinx.serialization for the built-in seed; Coil 3 (`coil-compose`, `coil-network-okhttp`, `coil-gif`) for remote images/GIFs/WebP with memory+disk caching; Supabase Storage public bucket `exercise-media` for built-in media; custom exercises sync as aggregate documents via `foundation`.

## Commands

```bash
./gradlew test                              # unit tests, including seed validation
./gradlew connectedDebugAndroidTest         # UI tests
./gradlew lintDebug spotlessCheck
supabase db push                            # bucket/policies from migrations
# Media upload is a documented manual/scripted step for the seed dataset (see docs/licensing.md)
```

## Project Structure

```text
app/src/main/assets/library/exercises.json      # built-in seed: version, attribution, exercises[]
app/src/main/java/app/toprep/feature/library/   # browse, search, detail, create/edit custom
app/src/main/java/app/toprep/domain/model/Exercise.kt   # Exercise, TrackingType, MuscleGroup, Equipment
app/src/main/java/app/toprep/data/library/      # AssetLibrarySource, CustomExerciseRepository
docs/licensing.md                               # dataset, media URLs, license texts, attribution
supabase/migrations/                            # exercise-media bucket + read policy
```

## Data Model

```kotlin
data class Exercise(
    val id: String,                       // builtin:<slug> (immutable) or custom UUID
    val source: ExerciseSource,           // BUILTIN | CUSTOM
    val name: String,
    val primaryMuscleGroup: MuscleGroup,
    val secondaryMuscleGroups: List<MuscleGroup>,
    val equipment: Equipment,
    val tracking: TrackingType,           // WEIGHT_REPS | BODYWEIGHT_REPS | DURATION
    val defaultIncrementKg: Double?,      // WEIGHT_REPS only
    val instructions: List<String>,
    val imageUrl: String?,
    val demoUrl: String?,                 // looping GIF/WebP
    val attribution: Attribution?,        // text + license URL if required
)

enum class MuscleGroup { CHEST, BACK, SHOULDERS, BICEPS, TRICEPS, QUADS, HAMSTRINGS, GLUTES, CALVES, CORE, FOREARMS, FULL_BODY }
enum class Equipment { BARBELL, DUMBBELL, MACHINE, CABLE, BODYWEIGHT, KETTLEBELL, BANDS, OTHER }
enum class TrackingType { WEIGHT_REPS, BODYWEIGHT_REPS, DURATION }
```

- `TrackingType` semantics: `WEIGHT_REPS` = load kg × reps (full coach/PR/e1RM support); `BODYWEIGHT_REPS` = reps with optional added weight; `DURATION` = seconds (optionally weighted). Bodyweight/duration exercises are loggable and usable in routines, but have no coach ladder or weight-based PRs in v1 (see `progression-coach` and `progress-records`).
- **Built-ins** are read-only, loaded from the bundled asset into memory; never stored in Room or synced. IDs are `builtin:<kebab-slug>` and immutable once shipped. Built-ins ship increment, instructions, muscle groups, equipment, tracking type, image/demo URLs.
- **Custom exercises** are created by the user and stored locally as aggregate rows in `custom_exercises` (`data` JSON holds name, muscle groups, equipment, tracking, defaultIncrementKg, notes). They sync via `foundation` with LWW and tombstones.

## Behavior

- **Browse/search:** one list combining built-ins and the user's non-deleted custom exercises, sorted by name (case-insensitive, tie by id). Search matches name substring (case-insensitive). Filters: muscle group, equipment, source (All/Built-in/Custom); filters and query combine with AND. Empty state explains how to clear filters; no matches shows a clear message.
- **List item:** thumbnail (Coil; placeholder when unavailable/offline), name, primary muscle group, equipment, "Custom" badge when applicable.
- **Detail:** name, muscles, equipment, tracking type, looping demo or image (Coil; cached; placeholder if offline and uncached), instructions, default increment, attribution when present, and — for users with history — a link into the progress view for that exercise. Custom exercises expose Edit and Delete.
- **Create custom exercise:** required name (trimmed, 1–60 chars, unique case-insensitive among the user's non-deleted custom exercises), primary muscle group, equipment, tracking type (default `WEIGHT_REPS`), and for `WEIGHT_REPS` a default weight increment (default 2.5 kg, editable, quarter-kg grid 0.25–20); optional secondary muscles, instructions, notes. Rep ranges are not stored on the exercise — routines use the global rep style. Tracking type is locked after creation. Custom exercises have no image/demo in v1.
- **Edit custom:** name, muscles, equipment, increment, instructions/notes. Name uniqueness re-validated excluding itself.
- **Delete custom:** confirmation → tombstone. It disappears from pickers/search but its name still resolves for existing sessions and progress history. Routines containing it show that slot as unavailable and block starting a session until the slot is removed or replaced. Built-ins cannot be edited or deleted.
- **Media:** built-in media lives in Supabase Storage bucket `exercise-media` (public read); URLs are in the seed asset. Coil caches on disk after first load, so previously viewed media works offline. Missing media never blocks logging.
- **Licensing:** seed exercise data and media must come only from sources whose licenses allow redistribution and derivative formats (e.g. CC BY-SA 4.0, CC0, MIT). Record chosen dataset, source URLs, license texts, and required attribution in `docs/licensing.md`; expose required credits on a "Exercise media & data credits" screen linked from the library and Settings. Do not ship media whose license is unverified; fall back to original placeholder art.

## Code Style

```kotlin
data class ExerciseFilter(
    val query: String = "",
    val muscleGroup: MuscleGroup? = null,
    val equipment: Equipment? = null,
    val source: ExerciseSource? = null,
)

fun List<Exercise>.applyFilter(filter: ExerciseFilter): List<Exercise> =
    asSequence()
        .filter { it.matchesSource(filter.source) }
        .filter { it.matchesQuery(filter.query) }
        .sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
        .toList()
```

Search/filter/validation are pure functions over lists so they are unit-tested without Android. Repository keeps built-ins and custom exercises as one stream; UI never merges them itself.

## Testing Strategy

- **Seed validation (unit):** JSON parses; IDs unique and match `builtin:<slug>`; required fields present; enum values valid; every exercise has image/demo URL or an explicit attribution/placeholder note; all seed URLs are listed in `docs/licensing.md`; seed version present.
- **Pure logic tests:** search matching, filter combinations, sorting, custom name validation, duplicate-ladder/exercise-name edge cases.
- **Repository tests (Robolectric):** create/edit/delete custom exercise persists to Room as PENDING; tombstone resolves for history lookup; custom exercises survive restart; built-ins are never written to Room; same-name custom edit keeps its id.
- **UI tests:** browse list with fake data; search/filter/empty state; create form validation; edit; delete confirmation; detail shows demo placeholder offline; credits screen reachable.
- **Live-app verification:** `verify-toprep` feature "browse library and create a custom exercise" with screenshots; a cached exercise opens offline.
- **Efficiency check:** browsing the bundled library does not parse media; Coil handles image loading; filter runs in memory.

## Boundaries

- **Always:** validate the seed in tests; keep built-in IDs immutable; record licenses before adding media; keep all exercise references by `id`; route custom-exercise writes through the sync aggregate with tombstones.
- **Ask first:** changing the seed source/license, adding tracked fields to exercises, changing `TrackingType` semantics, uploading media to Storage, changing name-uniqueness/deletion rules.
- **Never:** ship unlicensed media; edit or delete built-ins; store built-ins in the database or sync them; make custom exercise tracking type mutable after creation; hard-delete custom exercises; put images in git if the license/asset size is unsuitable (record URLs in `docs/licensing.md` instead).

## Success Criteria

1. Built-in seed loads offline and passes seed-validation tests; every entry has name, primary muscle, equipment, tracking type, and (if shipped) licensed media with attribution.
2. Browse/search/filter works with combined filters and a clear empty state.
3. Exercise detail displays media/demo when online or cached, with placeholder offline; instructions/muscles/equipment are readable.
4. Custom exercises can be created, edited, listed, used in routines/logging, and soft-deleted with the documented history/unavailable-slot behavior; validation rejects empty/duplicate names.
5. Custom exercises sync via `foundation`; offline creation appears immediately and survives restart.
6. Credits screen lists dataset/license/attribution; `docs/licensing.md` is complete for shipped media.
7. `verify-toprep` library journey passes with evidence.

## Out of Scope (Deferred)

- User-uploaded images/videos for custom exercises — Coil-seeded library media only.
- Exercise substitutions/alternatives, favorites, recently used, custom categories, fuzzy search — later.
- Default scheme per exercise beyond default increment (rep ranges come from the global style in v1) — later.
- Offline download/prefetch of all media, video demos — looping GIF/WebP cached on view; video is too heavy for v1.
- User-contributed library entries/moderation, localization — not for v1.

## Open Questions

- None blocking. Before shipping media: select the dataset (candidates: free-exercise-db, Everkinetic/Workout Guide with CC BY-SA attribution), verify license terms, create Storage bucket objects, and write `docs/licensing.md`. If no dataset is clean enough, ship original placeholder art.
