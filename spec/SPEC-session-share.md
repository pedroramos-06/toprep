# Spec: Session Summary & Sharing — TopRep V1

_Module id: `session-share` · Depends on: `workout-logging`, `progress-records`, `progression-coach` · Status: approved (2026-12-23)_

## Objective

Show a clear end-of-session summary — PRs, per-exercise results, deltas vs last time, and next-session targets — and let the user share it as a polished image through the system share sheet. No in-app social layer.

Success means: after finishing a workout the user lands on a summary that celebrates PRs, explains progress, and shows what to lift next; tapping Share produces a good-looking PNG and opens the Android share sheet offline.

## Tech Stack

Inherited from `SPEC-foundation.md`. Module-specific: Compose/M3 summary UI; pure summary-model builder in `:app` calling `progress-records` and `progression-coach`; offscreen Compose rendering via `GraphicsLayer`/`Picture` → `Bitmap` → PNG; `FileProvider` + `Intent.ACTION_SEND`; no new third-party libraries. Visual direction and share-card art direction come from `DESIGN.md` (impeccable).

## Commands

```bash
./gradlew test
./gradlew connectedDebugAndroidTest
./gradlew lintDebug spotlessCheck
```

## Project Structure

```text
app/src/main/java/app/toprep/feature/share/
  summary/            # SessionSummaryScreen + SummaryViewModel
  sharecard/          # ShareCard composable, ShareCardModelBuilder, ShareCardRenderer, ShareFileProvider wrapper
  share/              # ShareIntentLauncher (system share sheet)
app/src/main/res/xml/file_paths.xml                 # FileProvider cache path for share/
app/src/androidTest/java/app/toprep/feature/share/  # rendering + UI tests
```

## Summary Screen

Route: `session/{sessionId}/summary`, opened after finishing a session and reachable read-only from History detail. Data loads from Room; everything works offline. Loading / error / not-found states are handled; if the session is still `IN_PROGRESS`, redirect to the logging screen.

Sections (top to bottom):

1. **Header:** routine name snapshot, finish date/time in local time, duration (`finishedAt − startedAt`, `h:mm`), completed working-set count, total working volume in kg (sum of working volume for `WEIGHT_REPS` exercises; hide the volume stat if there are no weight-rep sets). Bodyweight/duration exercises still count in working sets.
2. **PRs:** for each PR award from `progress-records`, a prominent badge row: exercise name, PR type ("Heaviest Weight" / "Best Set Volume"), new value (e.g. "100 kg × 5" or "Best Set Volume 600 kg"), previous best ("previous 95 kg"), and celebration treatment (animation/haptic, per `DESIGN.md`). Baselines get a quiet "First time logged — baseline set" note, not a PR badge. If no PRs were earned and there are completed exercises, show a calm empty state pointing to next-time targets.
3. **Exercises:** one card per session exercise with logged working sets (warm-ups can be hidden or collapsed), top set, working volume, and delta vs previous same-ladder session: e.g. "Volume +10% vs last time (+450 kg)" or "First time logged". Bodyweight/duration exercises show reps/seconds and set count instead of volume. Uncompleted sets are not shown as results.
4. **Next time:** for each `WEIGHT_REPS` exercise, call `ProgressionCoach.suggest(specFromSessionExercise, completedSessionsIncludingThisSession)` and show the target line with its reason, e.g. "Bench Press — next: 82.5 kg · 8/8/8 · You hit 12/12/12 at 80 kg". `HOLD_PARTIAL`, `HOLD_MISS`, `HOLD_SECOND_MISS`, `DELOAD` show their respective targets and reasons. If the session had no valid working sets for an exercise, omit its next time line. `BODYWEIGHT_REPS`/`DURATION` exercises show no coach target.
5. **Actions:** primary "Share workout" → share preview; secondary "Done" → home/routines. From History detail the same screen renders with "Share workout" and back navigation.

The summary is assembled by a pure `SessionSummaryBuilder(session, allCompletedSessions)` returning an immutable model (header stats, PRs, baselines, exercise summaries, next targets). No training rules live in the UI: PRs come from `progress-records`, comparisons from its `SessionComparison`, next targets from `progression-coach`.

## Share Card

- **Preview:** tapping "Share workout" opens a preview with the rendered card (portrait 4:5) and a "Share" button; generation happens off the UI critical path with a progress indicator. On failure: inline message + Retry.
- **Output:** PNG, exactly **1080 × 1350 px**, rendered with a fixed internal density/typography scale independent of device screen size and font scale. Rendered via an offscreen Compose path (`ShareCardRenderer.render(model): Bitmap`) so the card is not a screenshot of the live summary and does not depend on screen orientation.
- **Content (from the same summary model):**
  - Brand mark/wordmark + "TopRep" — optionally the tagline "Hit the top. Add the weight."
  - Routine name (truncated/wrapped safely for long names) and finish date.
  - PR hero: up to 2 PR lines with exercise, PR type, and value; if none, omit and lead with top lifts.
  - Top lifts: up to 4 `WEIGHT_REPS` exercises, showing exercise name + top set ("80 kg × 12"); bodyweight/duration exercises show best set ("12 reps", "60 s").
  - Total working volume (when > 0) and duration.
  - One next-target line for the first weight-reps exercise with a suggestion, e.g. "Next: 82.5 kg × 8/8/8".
  - Footer with app name; no user name, email, avatar, or other personal identifiers.
- **Robustness:** layouts handle 1–20 exercises, very long exercise/routine names, missing PRs, only bodyweight/duration exercises, and large weights without clipping. Goldens are deferred; geometry must be constrained by tests and manual review.
- **Sharing mechanics:** write the PNG to `cacheDir/share/toprep-<sessionId>-<epoch>.png`; expose it with `FileProvider` (authority `${applicationId}.fileprovider`, `cache-path name="share" path="share/"`); launch `Intent.createChooser(ACTION_SEND)` with `type = "image/png"`, `EXTRA_STREAM = uri`, `FLAG_GRANT_READ_URI_PERMISSION`, and a short `EXTRA_TEXT` fallback line (e.g. "Push Day — 2 PRs · 12,400 kg volume · 58 min"). Old files in `share/` are pruned on each share. No storage permission required.
- **Offline:** rendering and sharing require no network.
- **Accessibility:** summary screen is fully navigable with TalkBack and dynamic type; the share preview image has a descriptive content description summarizing the session; buttons have explicit labels; PR celebration does not rely on color/animation alone.

## Code Style

```kotlin
data class ShareCardModel(
    val routineName: String,
    val dateLabel: String,
    val prLines: List<String>,
    val topLifts: List<String>,
    val totalVolumeLabel: String?,
    val durationLabel: String,
    val nextTargetLine: String?,
)

interface ShareFileGateway {
    fun writePng(bytes: ByteArray, sessionId: String): Uri
    fun launchShareSheet(uri: Uri, fallbackText: String)
}
```

- `ShareCardModelBuilder.build(summary, locale)` is pure and unit-tested.
- `ShareCardRenderer` owns rendering only (model in → bitmap/PNG out); `ShareFileGateway` wraps files/Intents so UI tests use a fake.
- The share card uses its own fixed-size layout, not the summary screen composables.

## Testing Strategy

- **Summary builder tests:** totals (working sets count, volume only from weight-reps, duration), PR list mapping, baseline notes, no-PR state, per-exercise delta/first-time, next-target selection (uses history including the session just finished; partial/miss/deload lines; non-weight types omitted; exercises with no valid working sets omitted), session ordering/tie-break.
- **Share card model tests:** PR hero limit/order, top-lift limit/order, next-target line, long-name truncation inputs, bodyweight/duration-only session, no-PR session, no volume.
- **Renderer tests (instrumented/Robolectric where feasible):** bitmap dimensions are exactly 1080 × 1350; output is a non-empty PNG; no crash for long names, 1 exercise, 20 exercises, or bodyweight-only sessions; rendering is deterministic for the same model.
- **UI/ViewModel tests:** summary loading/error/in-progress redirect; PR and baseline rendering; next-time lines; Share preview opens and "Share" calls the fake gateway with an image/png URI and fallback text; share failure shows retry; Done navigation. Compose semantics tests for key labels and content descriptions.
- **FileProvider test (instrumented):** file exists under `share/`, URI is readable by a receiving app/ContentResolver, old share files pruned.
- **Live-app verification:** `verify-toprep` journey "finish workout → summary shows PRs/next targets → Share opens share sheet with a PNG" with screenshots and evidence the file resolves.

## Boundaries

- **Always:** source PRs/deltas/next targets from `progress-records` and `progression-coach`; keep the summary and share card model pure and tested; render the card through the dedicated fixed-size renderer; clean up old share files; keep presigned/granted content URIs scoped read-only; use `DESIGN.md` for visuals.
- **Ask first:** adding fields to the card, changing card dimensions/aspect ratio, adding new share destinations, changing what personal data appears on the card, adding any rendering library.
- **Never:** build an in-app feed, public links, or social graph; use screenshots of the live summary as the card; include user identifiers on the card; require network or storage permissions; put training rules in UI; log session data.

## Success Criteria

1. Finishing a session opens the summary with correct header stats, PR awards (with previous values), baseline notes, exercise results with same-ladder deltas, and next-time targets from the coach.
2. Sessions with no PRs, bodyweight/duration exercises, partial workouts, and empty histories render sensibly without crashes.
3. "Share workout" renders a 1080 × 1350 PNG through the fixed-size renderer and opens the Android share sheet with a readable `image/png` content URI and fallback text; sharing works offline; failures are recoverable; old files are pruned.
4. History detail reuses the summary read-only and supports sharing.
5. The card is legible and polished per `DESIGN.md`; long names and 1–20 exercises do not clip; no personal identifiers appear.
6. All ViewModel/build-model/renderer tests pass; accessibility checks for labels/content descriptions pass; `verify-toprep` summary/share journey passes with evidence.

## Out of Scope (Deferred)

- In-app social feed, followers, likes/comments, crew challenges, public share links — explicitly out of v1.
- Weekly/monthly recaps, streak cards, year-in-review, milestone badges beyond session PRs — later.
- Multiple card templates, aspect-ratio picker (story/square), custom colors/images, video/GIF export, saving directly to gallery — later.
- Golden/screenshot regression tests for the card — after visuals stabilize.
- QR codes or deep links on the card — later.

## Open Questions

- None blocking. Art direction for the share card (typography, color emphasis, PR treatment, branding lockup) comes from the `impeccable` pass that writes `DESIGN.md` before UI implementation.
