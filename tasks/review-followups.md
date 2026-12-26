# Review Follow-ups (Non-blocking)

## Task 3 (4949aa8)

- **N1 [Optional]** `app/build.gradle.kts:122-133` — `classDirectories` hardcodes AGP internal path `intermediates/classes/debug/transformDebugClassesWithAsm` and excludes miss generated Hilt component classes (`TopRepApplication_HiltComponents*`, `DaggerTopRepApplication*`), which pollute the report and its totals (observed in `app/build/reports/jacoco/test/jacocoTestReport.xml`). Suggested fix: use the variant/`artifacts` API or broaden excludes; the hardcoded AGP internal path will break on an AGP internal layout change.
  - **Decision:** Do — Fragile hardcoded AGP path already distorts coverage; fix via variant/artifacts API.
  - **Applied:** 4ffddcf
- **N2 [Nit]** `app/build.gradle.kts:123-126` and `:147-150` — two separate `tasks.withType<Test>().configureEach { ... }` blocks; merge into one.
  - **Decision:** Do — Small merge of duplicate test config blocks.
  - **Applied:** 4ffddcf
- **N3 [Nit]** `build.gradle.kts:1-6` — `buildscript` classpath pins `kotlin-gradle-plugin` and `ksp-gradle-plugin` while the same plugins are also declared in `plugins { alias(...) apply false }`; redundant and risks classpath/plugin version drift. Suggested fix: drop the `buildscript` block.
  - **Decision:** Do — Removes redundant pins and version-drift risk.
  - **Applied:** 4ffddcf
- **N4 [Optional]** `gradle/libs.versions.toml` — `androidx.hilt:hilt-work` is added but `androidx.hilt:hilt-compiler` is absent (needed for `@HiltWorker` in #16); `googleid` from SPEC-foundation's Credential Manager stack is also not in the catalog. Suggested fix: follow-up for #16 / identity work.
  - **Decision:** Skip — hilt-compiler was added in #16; googleid belongs to the identity module.
- **N5 [Nit]** `app/src/test/java/app/toprep/MainActivityTest.kt:20` — hard-codes `"TopRep"` instead of reading `R.string.app_name`; a string resource rename will break this test for no behavioral reason. Suggested fix: read `R.string.app_name`.
  - **Decision:** Do — Tiny test cleanup to use the string resource.
  - **Applied:** 4ffddcf
- **N6 [Optional]** `docs/plans/foundation.md:102` — plan asks to document the pinned compile/target SDK and JDK 17 choice at scaffold time; no doc note is included in this change. Suggested fix: record the pinned compile/target SDK and JDK 17 rationale in docs.
  - **Decision:** Skip — Rationale is already recorded in README.md:33.
- **N7 [Optional]** `build.gradle.kts:33-41` — the root `jacocoTestReport` relies on the same hardcoded AGP internal path (`app/build/intermediates/classes/debug/transformDebugClassesWithAsm`) already flagged in N1, so an AGP layout change now breaks both reports. Suggested fix: one shared helper/constant or the variant artifacts API. (recurring — candidate for lint/check/test)
  - **Decision:** Do — Same root cause as N1; fix both with one shared helper.
  - **Applied:** 4ffddcf
- **N8 [Optional]** `build.gradle.kts:19` — root applies `jacoco` without `jacoco { toolVersion = libs.versions.jacoco.get() }`; the merge task uses Gradle's bundled JaCoCo version while `:app`/`:domain` write exec data with 0.8.16. Suggested fix: set the same tool version at root for consistency.
  - **Decision:** Do — Small consistency fix for JaCoCo tool version.
  - **Applied:** 4ffddcf

## Task 4 (457d442)

- **N1 [Optional]** `domain/src/test/kotlin/app/toprep/domain/sync/MergeTest.kt:34` — `recordVersionCompareToNormalizesLargeTimestampDifferences` uses `plusSeconds(86_400 * 10)`, but `Instant.compareTo` compares seconds via `Long.compare`, which already returns ±1 for any seconds difference. So this test passes with or without `.coerceIn(-1, 1)` at `RecordVersion.kt:10`. Mutation check: remove `.coerceIn(-1, 1)` → suite stays green, yet two records in the same second differing by milliseconds (e.g. `baseTime.plusMillis(100)` vs `baseTime.plusMillis(500)`) would return the raw nanosecond delta (e.g. `400_000_000`) from `compareTo`, and `resolveMerge`'s `when` (`1`/`-1`/`else`, `MergeOutcome.kt:16-20`) would misclassify them as `NoOp` — exactly the non-normalized case the coerce prevents, and timestamp comparison is at ms precision per spec. Suggested fix: rename/clarify the test and add a same-second sub-second test asserting `compareTo` returns 1/-1 and `resolveMerge` picks the newer record.
  - **Decision:** Do — Test does not cover the coerceIn behavior it claims; add same-second sub-ms case.
  - **Applied:** 4ffddcf

## Task 5 (53b2313)

- **N1 [Optional]** `domain/src/test/kotlin/app/toprep/domain/sync/SyncStateMachineTest.kt:133` and `:334` — `applyPushResultRepeatedFromSameInputIsIdempotent` / `pullRepeatedFromSameInputIsIdempotent` call the same pure function twice with the same input, which can only prove determinism; it would stay green even if retries did not converge. The real convergence check lives in `crashBetweenRpcAndAckRetriesToSameSyncedDecision` (`:144`), which feeds the post-transition state back. Suggested fix: extend these tests to feed the transition's resulting `LocalRecord`/watermark back into a second transition (asserting the second pass emits no duplicate effects), or rename them to "deterministic".
  - **Decision:** Do — Strengthen idempotency tests to feed resulting state back into the transition.
  - **Applied:** 4ffddcf
- **N2 [Optional]** `domain/src/main/kotlin/app/toprep/domain/sync/SyncStateMachine.kt:80-86` — `applyPullPage` duplicates the monotonic-watermark condition already encoded in `SyncWatermarks.withAdvanced` (`Effects.kt:20-30`), and `withAdvanced` is otherwise unused by the state machine. Suggested fix: a shared helper (or have `applyPullPage` accept/return `SyncWatermarks`) to remove two places that must agree on the watermark rule.
  - **Decision:** Do — Small dedup of the watermark rule in pure code.
  - **Applied:** 4ffddcf
- **N3 [Nit]** `domain/src/main/kotlin/app/toprep/domain/sync/SyncStateMachine.kt:64-66` — `MergeOutcome.KeepLocal -> { Unit }` can be `MergeOutcome.KeepLocal -> Unit`.
  - **Decision:** Do — Tiny simplification.
  - **Applied:** 48dd37e
- **N4 [Nit]** `domain/src/test/kotlin/app/toprep/domain/sync/SyncStateMachineTest.kt:62` — `planPushResultForEmptyChecklist` is misnamed: it tests `planPush(emptyList())`, not a `PushResult` or "checklist". Suggested fix: rename to match what it tests.
  - **Decision:** Do — Tiny test rename to match behavior.
  - **Applied:** 4ffddcf

## Task 6 (1cd4140)

- **N1 [Optional]** `DESIGN.md:230` vs `DESIGN.md:434` — Frontmatter `button-outlined` sets `backgroundColor: "{colors.surface}"`, but the Buttons prose says "Outlined: 1dp `outline`, `primary` label, transparent fill." On a card (`surface-container-low`) or elevated surface these differ visibly, and the frontmatter is the token source for #7. Suggested fix: align both on one fill (transparent, or surface) before token generation.
  - **Decision:** Do — Doc/token drift affects downstream UI implementation.
  - **Applied:** 9730953
- **N2 [Optional]** `DESIGN.md:259` / `DESIGN.md:265` vs `DESIGN.md:446` — Frontmatter `record-plate-next` / `record-plate-earned` give a single `padding: "8dp"`, while the Record Plate anatomy specifies "8dp vertical / 12dp horizontal padding". Suggested fix: express both values in the token (e.g. `"8dp 12dp"`) or match the prose to the token so #7/#8 do not diverge.
  - **Decision:** Do — Doc/token padding mismatch; align before further UI work.
  - **Applied:** 9730953
- **N3 [Optional]** `PRODUCT.md:35` — `PRODUCT.md` is unrequested extra scope (likely an impeccable input artifact). If kept, it duplicates spec sources not listed in `AGENTS.md`'s sources-of-truth table, and line 35 ("No logo, app icon, palette, or typeface is committed yet") now sits beside a `DESIGN.md` that proposes palette and typeface pending approval. Suggested fix: clarify "no approved palette/typeface yet" and register the file's role in `AGENTS.md`.
  - **Decision:** Do — Clarifies unrequested PRODUCT.md role and stale palette wording.
  - **Applied:** 9730953
- **N4 [Optional]** `DESIGN.md:467` — SPEC-foundation (`spec/SPEC-foundation.md:15`) specifies the icon family "imported as vector drawables"; DESIGN names Phosphor and bans `material-icons-extended`/UI kits but does not state the vector-drawable/no-icon-library delivery. Suggested fix: add one line to keep #7 aligned with the spec.
  - **Decision:** Do — One-line alignment with the spec vector-drawable requirement.
  - **Applied:** 9730953

## Task 6 (02fa229)

- **N1 [Optional]** `DESIGN.md:446` vs `DESIGN.md:135` and `DESIGN.md:386` — Attempt Strip anatomy says the `NEXT` column weight uses `title-large` `(700)`, but `title-large` is defined in frontmatter as `fontWeight: 600` and the Hierarchy entry repeats "title-large (20sp/26, 600): … NEXT attempt weight." Suggested fix: drop `(700)` or introduce a distinct 700-weight token/rule if the louder NEXT weight is intended so #7/#8 do not have to guess.
  - **Decision:** Do — Doc/token weight mismatch; align to avoid UI guesswork.
  - **Applied:** 9730953
- **N2 [Optional]** `DESIGN.md:393` / `DESIGN.md:396` vs `DESIGN.md:452` — Hierarchy assigns uppercase verdict labels to `label-medium` (line 396 says verdict labels are uppercase), while the Three-Light Verdict anatomy specifies the label in `body-medium` or `title-small` with sentence-case examples ("Set 1 logged", "Good lift", "Missed"). Suggested fix: pick one role and casing for the signature verdict label so the token mapping is unambiguous.
  - **Decision:** Do — Doc/token verdict label mismatch; pick one role/casing.
  - **Applied:** 9730953
- **N3 [Optional]** `PRODUCT.md:1-52` and `AGENTS.md` sources table — `PRODUCT.md` remains an unrequested extra file not listed in `AGENTS.md`'s sources-of-truth table; also `PRODUCT.md:52` still says "No formal accessibility standard is recorded yet," while `DESIGN.md` now records concrete accessibility requirements (WCAG AA contrast, 48dp targets, 200% font scale, TalkBack labels). Suggested fix: if `PRODUCT.md` is kept, register its role in `AGENTS.md` and align line 52.
  - **Decision:** Do — Same PRODUCT.md cleanup and stale accessibility line.
  - **Applied:** 9730953

## Task 7 (dc5888e)

- **N1 [Optional]** `app/src/main/java/app/toprep/core/design/Theme.kt:17` and `:54` — `lightColorScheme()`/`darkColorScheme()` only pass the roles listed in `DESIGN.md` frontmatter; other Material 3 roles (`surfaceTint`, `surfaceBright`, `surfaceDim`, `*Fixed*`) keep library defaults. In Material 3 `surfaceTint` defaults to `primary`, i.e. meet red `#C8102E`, so any `Surface(tonalElevation > 0)` or component still using surface tint would wash red over content, against the Meet-Red Rule (`DESIGN.md:366`) and Flat Sheet Rule (`DESIGN.md:416`). Suggested fix: explicitly set `surfaceTint = surface` (or `surfaceContainer`) in both schemes and decide/record values for `surfaceBright`/`surfaceDim` so baseline purple-family defaults cannot leak in later.
  - **Decision:** Do — Hidden visual bug: default surfaceTint leaks meet red; set explicitly.
  - **Applied:** 9730953
- **N2 [Optional]** `app/src/main/java/app/toprep/core/design/Theme.kt:106` — no `@Preview` composables for light/dark, so the verification step "manual preview check of light and dark theme" has nothing to preview in Android Studio. Suggested fix: add two small previews using `TopRepTheme(darkTheme = false/true)`; `ui-tooling-preview` is already a dependency (`app/build.gradle.kts:88`).
  - **Decision:** Do — Small theme preview addition for manual verification.
  - **Applied:** 9730953
- **N3 [Optional]** `app/src/test/java/app/toprep/core/design/DesignAssetsTest.kt:41-78` — test named `phosphorIconsAreBundledAs24dpVectorDrawables` never asserts the 24dp size (only `> 0`) and never validates path geometry, so F1 passed unnoticed. Suggested fix: assert the 24dp intrinsic size and render each drawable so icon corruption is caught.
  - **Decision:** Do — Test does not assert its claimed 24dp vector size/rendering.
  - **Applied:** 9730953
- **N4 [Nit]** `app/src/test/java/app/toprep/core/design/DesignTokensTest.kt:252` — resolves `../DESIGN.md` from the test working directory and fails if a runner changes `workingDir` or checks out the module alone. Suggested fix: pass the repo root via a Gradle system property or document the assumption.
  - **Decision:** Do — Small test robustness fix for repo-root resolution.
  - **Applied:** 9730953
- **N5 [Nit]** `app/src/main/res/drawable/ic_arrow_left.xml`, `ic_caret_right.xml`, `ic_undo.xml` — directional icons lack `android:autoMirrored="true"`; harmless while layouts are LTR-only, but cheap to add for future RTL safety.
  - **Decision:** Do — Cheap RTL safety fix.
  - **Applied:** 9730953

## Task 7 (ea4a826)

- **N6 [Optional]** `app/src/test/java/app/toprep/core/design/DesignAssetsTest.kt:82-84` — the new render check is a solid improvement, but `intrinsicWidth/Height > 0` still doesn't assert the 24dp size promised by the test name, and `> 16` out of 9216 pixels would pass a glyph that renders only a sliver. Suggested fix: assert `intrinsicWidth/Height == 24.dp` (from resources) and a small coverage floor (e.g. >1–2% of bitmap pixels for filled icons).
  - **Decision:** Do — Same icon-size/coverage test improvement as Task 7 N3.
  - **Applied:** (commits 9730953, af442db)

## Task 8 (08c6817)

- **N1 [Optional]** `app/src/test/java/app/toprep/core/ui/ComponentTokenUsageTest.kt:10-12` — the guard can silently pass vacuously: if neither `File("src/main/java/app/toprep")` nor `File("app/src/main/java/app/toprep")` resolves from the test working directory, `walkTopDown()` yields no `.kt` files and `assertThat(violations).isEmpty()` succeeds having scanned nothing. Suggested fix: assert both directories exist and at least one file was scanned; optionally also flag `.sp` literals and named `Color.*` constants.
  - **Decision:** Do — Guard can pass vacuously; assert scanned files exist.
  - **Applied:** (commits 9730953, af442db, 481531d)
- **N2 [Optional]** `app/src/test/java/app/toprep/core/design/components/ButtonsTest.kt:95-105` — the five style tests only assert label text and click; swapping a branch's composable or colors (e.g., rendering a `Button(primary)` for `Tonal`, changing container color, or removing the 2dp focus ring) keeps the suite green. Suggested fix: a style-to-token assertion (screenshot/`captureToImage` or a token-mapping test per `TopRepButtonStyle`) so style branches are not interchangeable.
  - **Decision:** Do — Style tests currently cannot distinguish style branches; add token assertions.
  - **Applied:** (commits 9730953, af442db, 481531d)
- **N3 [Optional]** `app/src/main/java/app/toprep/core/design/components/Buttons.kt:85` vs `DESIGN.md:363` — DESIGN says loading shows "inline `primary` progress for actions", but the indicator uses the button content color (`onPrimary` on Filled, `primary` on Outlined/Text). Implementation is defensible; suggested fix: clarify `DESIGN.md:363` the way Task 6 did for other doc ambiguities.
  - **Decision:** Do — Small DESIGN wording alignment with implementation.
  - **Applied:** (commits 9730953, af442db, 481531d)
- **N4 [Optional]** `app/src/main/java/app/toprep/core/ui/StateViews.kt:167` / `app/src/main/res/values/strings.xml` — `ErrorState` requires a caller-supplied `retryLabel` but no `action_retry` resource exists, so each future screen will invent its own retry copy. Suggested fix: add an `action_retry` string resource (default or documented convention).
  - **Decision:** Do — Tiny shared retry string resource convention.
  - **Applied:** (commits 9730953, af442db, 481531d)
- **N5 [Optional]** `app/src/main/java/app/toprep/core/design/Tokens.kt:63-66` / `DesignTokensTest.kt:94-106` — the new `TopRepStroke` tokens (`hairline = 1.dp`, `emphasis = 2.dp` per `DESIGN.md:414`) are not asserted by the token-vs-DESIGN test that guards radius/spacing, so they can drift silently.
  - **Decision:** Do — Add stroke tokens to token-vs-DESIGN guard.
  - **Applied:** (commits 9730953, af442db, 481531d)
- **N6 [Nit]** `app/src/test/java/app/toprep/core/design/components/FormControlsTest.kt:67,90` — `selectedLabel = "Selected option"` is never rendered by any component; `assertDoesNotExist()` on `"Selected option"` tests a string that cannot exist. Suggested fix: drop it or assert the menu-closed state/value row instead.
  - **Decision:** Do — Remove/replace assertion on string that can never render.
  - **Applied:** (commits 9730953, af442db, 481531d)
- **N7 [Nit]** `app/src/test/java/app/toprep/core/ui/StateViewsTest.kt:107-108` — `isSameInstanceAs` on `data object` singletons verifies a Kotlin language guarantee, not behavior. Suggested fix: drop the singleton checks or replace with a variant-distinctness assertion.
  - **Decision:** Do — Replace language-guarantee assertion with behavior check.
  - **Applied:** (commits 9730953, af442db, 481531d)
- **N8 [Nit]** `app/src/main/java/app/toprep/core/ui/StateViews.kt:47-59` — `pulse` is read in `LoadingState`'s body, so the composable and three skeleton rows recompose on every animation frame. Suggested fix: pass the `State<Float>`/lambda and read it in the draw phase (`graphicsLayer { alpha }`) to avoid per-frame recomposition.
  - **Decision:** Do — Small recomposition-per-frame performance fix.
  - **Applied:** (commits 9730953, af442db, 481531d)
- **N9 [Optional]** `app/src/main/java/app/toprep/core/ui/UiState.kt:3-15` — extra scope not in issue #8's likely-files list and unused by production code yet (only by `StateViewsTest`). It matches the AGENTS.md convention (`Loading / Empty / Content / Error`), so acceptable; if strict scope is preferred it could move to task #9.
  - **Decision:** Skip — Accepted convention; moving the file now is churn.

## Task 9 (e0180d3)

- **N1 [Optional]** `app/src/main/res/values-night/colors.xml:4`, `app/src/main/res/drawable/ic_routines_filled.xml:8`, `app/src/main/res/values/themes.xml:7` — the splash icon is a hardcoded black vector (`#FF000000`) on a dark splash background (`#0E1011` in night mode), making it effectively invisible in dark mode. Compose tints icons, but the platform splash does not. Suggested fix: a light/adaptive splash icon, a `drawable-night` variant, or a tint-appropriate splash resource.
  - **Decision:** Do — Visible dark-mode splash bug; small resource fix.
  - **Applied:** 9730953
- **N2 [Optional]** `app/src/main/java/app/toprep/core/navigation/TopLevelDestination.kt:8` — `val route: Any` erases compile-time route typing. Suggested fix: a shared sealed route interface implemented by the four `@Serializable` routes (or a typed route property) so `navigate(destination.route)` and `hasRoute(destination.route::class)` retain type-safety and mapping cannot drift silently.
  - **Decision:** Do — Small type-safety improvement for navigation routes.
  - **Applied:** 9730953
- **N3 [Optional]** `app/src/test/java/app/toprep/core/navigation/ShellNavigationTest.kt:60-93` — tests verify visible placeholders but never assert tab selection semantics (`assertIsSelected`/`assertIsNotSelected` on the `NavigationBarItem`). Suggested fix: assert selection after each tab click.
  - **Decision:** Do — Test gap for tab selection semantics.
  - **Applied:** 9730953
- **N4 [Optional]** `app/src/test/java/app/toprep/core/navigation/ShellNavigationTest.kt:167-175` — the offline banner placement assertion compares `bannerBounds.top` against the top app bar *title text* bottom rather than the app bar container bottom, so it would not catch the banner overlapping the app bar's lower padding. Suggested fix: measure the app bar bounds (e.g., test tag on the container) or assert against the known 64dp bar bounds.
  - **Decision:** Do — Test compares wrong bounds; measure app bar container.
  - **Applied:** 9730953
- **N5 [Optional]** `app/src/androidTest/` (absent) — `connectedDebugAndroidTest` from the issue's verification list runs no tests because all Compose UI tests are Robolectric tests under `src/test`. Suggested fix: add an instrumented smoke test or record the emulator absence and live evidence plan (deferred to #18).
  - **Decision:** Skip — Deferred to #18 live-app verification; out of scope here.

## Task 10 (7591fe7)

- **N1 [Optional]** `app/src/test/java/app/toprep/feature/settings/SettingsScreenTest.kt:96-98` — `restartedRepository = SettingsRepository(dataStore)` reuses the same `DataStore` instance, so it is not a restart and adds little beyond the assertion on line 96; the real restart coverage lives in `SettingsRepositoryTest`. Either remove the misleading assertion or reopen a DataStore for the same file (as `SettingsRepositoryTest` does).
  - **Decision:** Do — Misleading fake restart test; remove or reopen DataStore properly.
  - **Applied:** 60a4932
- **N2 [Optional]** `app/src/main/java/app/toprep/feature/settings/SettingsViewModel.kt:50-60` — the ViewModel's `.catch`/retry error path is not tested; `SettingsScreenTest.showsErrorStateAndRetries` only passes a synthetic `SettingsUiState.Error` and never exercises `observeSettings`. A fake/throwing DataStore test would cover Error state, retry recovery, and the F1 fix.
  - **Decision:** Do — Cover ViewModel catch/retry error path.
  - **Applied:** 60a4932
- **N3 [Optional]** `app/src/main/java/app/toprep/feature/settings/SettingsScreen.kt:93-97` — selection maps localized display labels back to `RepStyle` via `firstOrNull { optionLabel == label }`. This works today but couples behavior to label uniqueness and silently drops selection if labels ever collide or change. Prefer passing typed options/indices to the selector or resolving by `RepStyle.entries` index.
  - **Decision:** Do — Typed selection avoids coupling to localized labels.
  - **Applied:** 60a4932
- **N4 [Optional]** `app/src/main/java/app/toprep/di/SettingsModule.kt:25-27` — add a `ReplaceFileCorruptionHandler { emptyPreferences() }` (or equivalent recovery) so a corrupted settings file does not make the Settings screen permanently enter Error on every retry. Also consider passing an explicit `scope` for testability/lifecycle consistency.
  - **Decision:** Do — Add corruption handler and explicit scope for robustness.
  - **Applied:** 60a4932
- **N5 [Optional]** `app/src/main/java/app/toprep/feature/settings/SettingsScreen.kt:51-59` — `ErrorState` receives `modifier.fillMaxSize().padding(...)`; since `ErrorState` applies the modifier to its `Surface`, the error card stretches over the whole viewport. Consider a top-aligned/wrap-height container so `ErrorState` retains its card shape.
  - **Decision:** Do — Small UI fix so error card does not stretch full viewport.
  - **Applied:** 60a4932
- **N6 [Optional]** `app/src/test/java/app/toprep/core/navigation/ShellNavigationTest.kt:174-187` — the new default-content test covers Routines/History/Exercises but skips Settings, so the wiring `TopLevelDestination.Settings -> SettingsScreenRoute` (`TopRepNavHost.kt:34`) is not tested through the shell. A regression back to a placeholder would pass all shell tests; consider a test seam or Hilt-enabled shell test covering the Settings tab.
  - **Decision:** Do — Add shell test coverage for Settings wiring.
  - **Applied:** 60a4932
- **N7 [Optional]** `scripts/check-coverage.mjs:139,151` — unrelated tooling fix bundled into the feature commit; commit message explains it, but confirm the new behavior is intended: a self-closing `<sourcefile name="..."/>` now yields an empty line map, so changed lines in such a file contribute 0 to `totalLines` instead of being counted uncovered. Consider isolating this in its own commit with a test/fixture.
  - **Decision:** Skip — No JS test harness; history split is churn and behavior is verified by real coverage output.

## Task 11 (d8d11df)

- **N1 [Optional]** `app/src/main/java/app/toprep/data/local/Entities.kt:8` — `SyncState` duplicates `app.toprep.domain.sync.LocalSyncState` (`PENDING`/`SYNCED`), the enum the sync state machine already uses (`domain/.../sync/Effects.kt:5`). Two enums with the same values mean Task 12/15's repository/adapter must convert between them and they can drift. Consider reusing `LocalSyncState` directly in the entities (the `:app` module already depends on `:domain`); decoupling the persistence layer is also defensible, so this is optional.
  - **Decision:** Do — Eliminate duplicate sync-state enum drift risk.
  - **Applied:** 976c054
- **N2 [Optional]** `app/src/test/java/app/toprep/data/local/TopRepDatabaseTest.kt:169` — the session tombstone test only asserts `deleted_at` and that active reads exclude the row, unlike the custom/routine tests which also assert `updated_at`, `updated_by`, and `sync_state = PENDING`. Mutation check: removing `sync_state = 'PENDING'` or `updated_at = :deletedAt` from `SessionDao.markTombstone` (`AggregateDao.kt:75-81`) would leave the suite green because `syncStateQueriesAreScopedPerKindAndIncludeTombstones` seeds tombstoned rows directly rather than via `markTombstone`. Add the same three assertions as the custom-exercise test.
  - **Decision:** Do — Add missing session tombstone assertions.
  - **Applied:** 976c054
- **N3 [Nit]** `app/src/test/java/app/toprep/data/local/TopRepDatabaseTest.kt:63` — `assertThat(original.syncState).isEqualTo(SyncState.PENDING)` asserts the Kotlin default property value rather than anything persisted; the following `activeById` equality already exercises the stored value, so this line adds noise.
  - **Class:** vacuous-test — Tests assert tautologies or restated inputs instead of observable behavior, so regressions stay green.
  - **Decision:** Do — Remove noise assertion.
  - **Applied:** 976c054

  - **Structural:** scripts/check-test-quality.mjs — 68ca15e
## Task 12 (c81cb2d)

- **N1 [Optional]** `app/src/test/java/app/toprep/data/local/AggregateRepositoryTest.kt:237,283` — the names promise "WithoutWriting"/"WithoutPersisting", but neither test asserts the DB stayed clean for the operation in question. In `missingDocumentsReturnNotFoundWithoutWriting` only `getActive` (which hides tombstones) is checked; in `blankDeviceIdFailsWritesWithoutPersisting` the blank `create` result is checked but the table is never inspected for an inserted row. Suggested fix: assert `syncStateDao().customExercisesInState(SyncState.PENDING)` (or `byIdIncludingDeleted(missingId) == null`) is empty in both places. Evidence/mutation: in `AggregateRepositoryImpl.kt:88-101`, moving the `deviceId.isBlank()` check after `upsert(document)` would leave `blankDeviceIdFailsWritesWithoutPersisting` green.
  - **Decision:** Do — Tests do not assert the no-write behavior in their names.
  - **Applied:** 976c054
- **N2 [Optional]** `app/src/main/java/app/toprep/data/local/AggregateRepositoryImpl.kt:173,244` — the three `when (kind)` dispatchers (`activeDocument`, `documentIncludingDeleted`, `upsert`, `markTombstone`) and the six entity↔document mappers are verbatim copies differing only in type names. Not a correctness risk today because exhaustive `when` forces updates when a kind is added, but Task 15 will need the same conversions; consider a small per-kind adapter (or an `AggregateEntity` interface) to keep conversion/dispatch in one place.
  - **Class:** duplicated-logic — Verbatim helpers/mappers and per-kind dispatch copied across files instead of shared extraction.
  - **Decision:** Do — Recurring with Task 15 N3: extract shared per-kind mapper/adapter.
  - **Applied:** 976c054
  - **Structural:** scripts/check-duplication.mjs — 243fbbd
- **N3 [Nit]** `app/src/main/java/app/toprep/data/local/AggregateRepository.kt:53-56` — the KDoc says "Every write stamps `updated_at`, `updated_by`, and `sync_state = PENDING`", while repeated `delete` on an existing tombstone intentionally returns the stored tombstone untouched (`AggregateRepositoryImpl.kt:143-145`; asserted by `deleteIsIdempotentAndKeepsTheOriginalTombstoneVersion`). Documenting that idempotent-delete rule on `delete` would make the contract explicit for feature modules.
  - **Decision:** Do — Document idempotent delete contract.
  - **Applied:** 976c054
- **N4 [Nit]** `app/src/test/java/app/toprep/data/local/AggregateRepositoryTest.kt:94` — `created.updatedAt.toEpochMilli()` equals `expectedTimestamp.toEpochMilli()` is tautological after the preceding `isEqualTo(expectedTimestamp)`; the Instant equality already proves millisecond truncation.
  - **Class:** vacuous-test — Tests assert tautologies or restated inputs instead of observable behavior, so regressions stay green.
  - **Decision:** Do — Remove tautological assertion.
  - **Applied:** 976c054

  - **Structural:** scripts/check-test-quality.mjs — 68ca15e
## Task 13 (4d97bee)

- **N1 [Optional]** `docs/verification/foundation-rls.md:35` — the sentence says "No service-role key, JWT secret, project ref, or other secret is committed", but the same file commits the project ref `devleqglmwmucuyoomfj` at lines 7, 41 and 355. The ref is intentionally recorded per the setup prerequisite, so reword the sentence (drop "project ref") to keep the verification claim accurate.
  - **Decision:** Do — Correct verification note wording.
  - **Applied:** 6751b58
- **N2 [Optional]** `docs/verification/foundation-rls.md:54-66,119-140` — the committed isolation script uses `USER_A`/`USER_B` placeholders and bare failing statements inside savepoints, while the evidence says the actual run used PL/pgSQL exception blocks. Committing the exact executed scripts (or a runnable SQL file) would make the recorded evidence reproducible as written.
  - **Decision:** Do — Commit exact runnable isolation SQL for reproducibility.
  - **Applied:** 6751b58

## Task 14 (87f84f6)

- **N1 [Optional]** `app/src/main/java/app/toprep/data/remote/SupabaseSyncRemoteDataSource.kt:35-44,76-85` — the `Ready`/`NotConfigured` client-resolution `when` is duplicated verbatim in `push` and `pull`. Extract a small private helper (e.g. returning `RemoteResult<SupabaseClient>` or nullable + early failure) so the two paths cannot diverge.
  - **Decision:** Do — Extract shared client-resolution helper.
  - **Applied:** bcf442c
- **N2 [Optional]** `app/src/main/java/app/toprep/data/remote/SupabaseSyncRemoteDataSource.kt:59,140-143` — `push` sends `record.version.updatedAt.toString()` untruncated, while `parseInstant` truncates remote timestamps to milliseconds. For a non-ms input (e.g. nanoseconds), the server's rounded microsecond value decodes back to a smaller ms value, so `applyPushResult` (`SyncStateMachine.kt:26-46`) can classify the canonical row as `KeepLocal` and re-push indefinitely. The local repository stamps ms (`AggregateRepositoryImpl.kt:171`), so the normal path is safe; truncate to ms on push (or validate) to make the boundary self-contained.
  - **Decision:** Do — Truncate/validate timestamp at push boundary.
  - **Applied:** bcf442c
- **N3 [Optional]** `app/src/main/java/app/toprep/data/remote/SyncRemoteDataSource.kt:22-28` / `SupabaseSyncRemoteDataSource.kt:27-28,114-119` — the KDoc promises failures "without exposing response bodies or tokens", but `NetworkFailure(cause)` and `MalformedResponse(cause)` are data classes whose `toString()` includes the raw exception message; kotlinx.serialization's `SerializationException` message can include a snippet of the response JSON input. The redaction test (`SupabaseSyncRemoteDataSourceTest.kt:263-279`) only covers the `RestException` path where the message is discarded. Consider overriding `toString()` to redact the cause or dropping the cause from the error type (and/or softening the KDoc).
  - **Decision:** Do — Prevent error toString from exposing cause/response snippets.
  - **Applied:** bcf442c
- **N4 [Optional]** `app/src/test/java/app/toprep/data/remote/SupabaseSyncRemoteDataSourceTest.kt` — three untested branches: (a) 403 → `Unauthorized` — mutating `||` to `&&` at `SupabaseSyncRemoteDataSource.kt:106` leaves the suite green; (b) `toSyncRecord` malformed-row throw at `SupabaseSyncRemoteDataSource.kt:123-125` (blank `id`/`user_id`/`updated_by`) is never executed; (c) `push` validation of blank `deviceId` and `schemaVersion <= 0` (`:45`) is only exercised via blank `id`. Add one test per branch.
  - **Decision:** Do — Add tests for 403, malformed row, and payload validation branches.
  - **Applied:** (commits bcf442c, 4375b3a)
- **N5 [Optional]** `app/src/main/AndroidManifest.xml:1-21` — no `android.permission.INTERNET` is declared by the app. Today it is granted transitively by OkHttp's AAR manifest (`~/.gradle/caches/.../transformed/okhttp/AndroidManifest.xml:8`, pulled in via `ktor-client-okhttp`/`coil-network-okhttp`), so networking works, but swapping engines would silently break every Supabase call. Declare the permission explicitly in the app manifest.
  - **Decision:** Skip — INTERNET permission is already declared in the #16 manifest changes.
- **N6 [Nit]** `app/src/test/java/app/toprep/testing/AndroidStartup.kt:16-23` and `SupabaseSyncRemoteDataSourceTest.kt:450-459` — both reach into library internals by reflection (`Class.forName("...SupabaseInitializer")`, `KtorCallContextElement.getCallContext`). Works with the pinned versions but is brittle across supabase-kt/Ktor upgrades; a comment naming the pinned versions or a direct import where public would help.
  - **Decision:** Do — Add pinned-version comment or public import for reflection use.
  - **Applied:** bcf442c
- **N7 [Optional]** `app/src/main/java/app/toprep/data/remote/SyncRemoteDataSource.kt:8-10` — `RemoteError.NotConfigured` carries `List<SupabaseConfigError>`, coupling the provider-neutral remote contract to a Supabase-specific type. Consider a neutral config-error type (or keeping `SupabaseConfigError` referenced only from the Supabase implementation) so a fake data source in #15 doesn't depend on Supabase naming.
  - **Decision:** Do — Decouple remote contract from Supabase config type.
  - **Applied:** bcf442c
- **N8 [Nit]** `.gitleaks.toml:12` — the allowlist `(^|.*/)build/.*` exempts any `build/` directory at any depth. Low risk since `.gitignore` covers `build/`, but narrowing it to generated outputs (e.g. `app/build/generated/.*`) would keep the scanner surface tighter.
  - **Decision:** Do — Narrow build allowlist together with N10.
  - **Applied:** 3e219d7

## Task 14 (6449144)

- **N9 [Optional]** `app/src/main/java/app/toprep/data/remote/SupabaseSyncRemoteDataSource.kt:114-117` — the paging loop stops on `page.size < pageSize`. That is correct only when the server's row cap is at least `pageSize`; if the hosted project's PostgREST `max-rows` is configured below `pageSize` (or `pageSize` is overridden larger), every page comes back short and the loop breaks after page 1, reintroducing the skip F1 fixed. Looping until `page.isEmpty()` (still advancing `offset += page.size`) is independent of the server cap. Also `init { require(pageSize > 0) }` (`:38-40`) has no test; a one-line test would cover it.
  - **Decision:** Do — Hidden paging correctness bug; loop until empty and test validation.
  - **Applied:** (commits 9c8fa95, 4375b3a)
- **N10 [Optional]** `package.json:7` / `.gitleaks.toml` — `gitleaks dir .` walks the filesystem and does not honor `.gitignore`, so the gitignored local `.env` containing the public publishable key (`sb_publishable_...`) trips `generic-api-key` on every `check:fast`/commit/push; commits and pushes have worked around it by temporarily moving `.env` aside. Suggested fix (agreed with user): add a scoped ignore/allowlist so the gitignored local `.env` (and/or publishable-key pattern) does not trip the secret scan while tracked files remain scanned; add a check/fixture proving a leaked secret in a tracked file is still caught.
  - **Decision:** Do — User-approved scoped ignore for gitignored .env publishable key plus fixture.
  - **Applied:** 3e219d7

## Task 15 (fcd6a06)

- **N1 [Optional]** `app/src/main/java/app/toprep/data/sync/SyncEngine.kt:199-201` — pull performs one `localStore.localRecord(kind, id)` query per remote row (N+1). `SupabaseSyncRemoteDataSource` pages up to 1000 rows per kind, so a pull can issue 1000+ individual SELECTs. Add a batched `localRecords(kind: AggregateKind)` (or `localRecords(kind, ids)`) to `SyncLocalStore` and query once per kind.
  - **Decision:** Do — Batch local lookup to avoid N+1 queries.
  - **Applied:** 177ac7a
- **N2 [Optional]** `app/src/main/java/app/toprep/data/sync/SyncLocalStore.kt:44-53` — `allLocalRecords()` executes six queries (three tables × two states) and then re-sorts with the same key `planPush` already sorts by (`SyncStateMachine.kt:8`). Consider one query per kind (or a dedicated pending query) and dropping the duplicate sort.
  - **Decision:** Do — Reduce query count and duplicate sorting with N1.
  - **Applied:** 177ac7a
- **N3 [Optional]** `app/src/main/java/app/toprep/data/sync/SyncLocalStore.kt:108-187` — the six per-kind mappers duplicate the entity↔model mappings in `AggregateRepositoryImpl.kt:244-311` (Task 12 N2 already anticipated this: "Task 15 will need the same conversions; consider a small per-kind adapter"). Extracting a shared per-kind mapper would keep the conversion in one place.
  - **Class:** duplicated-logic — Verbatim helpers/mappers and per-kind dispatch copied across files instead of shared extraction.
  - **Decision:** Do — Recurring with Task 12 N2: share per-kind mapper.
  - **Applied:** 976c054
  - **Structural:** scripts/check-duplication.mjs — 243fbbd
- **N4 [Optional]** `app/src/test/java/app/toprep/data/sync/SyncEngineTest.kt` — branch gaps: `executePush`'s canonical `kind` mismatch (`SyncEngine.kt:163`) is not tested (only id mismatch), and failures of `AdvanceWatermark` / `OverwriteLocal` effects are not tested (only `MarkSynced`, `InsertLocal`, and `allLocalRecords`/`localRecord`/watermark-read failures). One test per branch would close them.
  - **Decision:** Do — Add missing branch tests.
  - **Applied:** (commits 177ac7a, c300251)
- **N5 [Nit]** `app/src/main/java/app/toprep/data/sync/SyncEngine.kt:168-173` — the adapter infers `PushResult.Accepted`/`Rejected` from `canonical.version == record.version`, but `applyPushResult` (`SyncStateMachine.kt:19-48`) ignores the subtype and compares versions itself, so this is a decision made outside `:domain/sync` that currently has no effect. Either let the pure state machine consume the response/canonical directly or drop the dead split.
  - **Decision:** Do — Remove dead decision split outside pure module.
  - **Applied:** 177ac7a

## Task 15 (3e07352)

- **N6 [Optional]** `app/src/main/java/app/toprep/data/sync/SyncEffectApplier.kt:66-71,84-88` (invoked from `SyncEngine.kt:169-171,261-263` inside `RoomSyncLocalStore.mutate`, `SyncLocalStore.kt:91-107`) — `userIdProvider()` now suspends *inside* the Room transaction when a `Save` decision is taken; previously it ran before the write. If the provider performs a session/network refresh or touches a lock also needed by a local write, it holds Room's serialized transaction executor and can late-block or deadlock concurrent `AggregateRepositoryImpl` transactions. Suggested fix: resolve the user id before entering `mutate` and pass it into `decidePush`/`decidePullRecord` (or resolve it at the start of each sync operation).
  - **Decision:** Do — Recurring with Task 16 N4: resolve userId before entering Room transaction.
  - **Applied:** 177ac7a
- **N7 [Nit]** `app/src/main/java/app/toprep/data/sync/SyncEffectApplier.kt:45-52` — `decidePullRecord` reuses `applyPullPage` with a fabricated `currentWatermark = null` and then filters out `AdvanceWatermark`, computing a throwaway watermark per row and relying on effect ordering. A small per-record domain helper (or having `applyPullPage` expose the record effect) would express the single-row merge directly.
  - **Decision:** Do — Small per-record helper to remove throwaway watermark computation.
  - **Applied:** 177ac7a

## Task 16 (8e183d9)

- **N1 [Optional]** `app/src/main/java/app/toprep/data/sync/SyncStatusMonitor.kt:18-20` — `ConnectivityMonitor` is declared and implemented by `AndroidConnectivityMonitor` but never consumed as a type; `SyncStatusMonitor` takes raw `Flow<Boolean>` and `SyncModule` constructs `AndroidConnectivityMonitor` directly. Either make `SyncStatusMonitor` accept `ConnectivityMonitor.isOnline()` or delete the interface to avoid an unused abstraction.
  - **Decision:** Do — Wire or remove unused ConnectivityMonitor abstraction.
  - **Applied:** 177ac7a
- **N2 [Optional]** `app/src/test/java/app/toprep/data/sync/SyncWorkerTest.kt:341-416` — the `observeHasPending` tests cover `routines` and `sessions` but never seed a `custom_exercises` row (nor assert it alone flips the flag). Mutation check: deleting the `custom_exercises` clause at `SyncStateDao.kt:23` leaves the suite green. Also `pendingQueryIncludesPendingTombstonesAcrossEveryAggregateKind` only seeds a session. Add a pending/tombstone row per kind (or a parameterized test).
  - **Decision:** Do — Add pending/tombstone coverage for all aggregate kinds.
  - **Applied:** 177ac7a
- **N3 [Optional]** `app/src/main/java/app/toprep/data/sync/SyncStatusMonitor.kt:26-66` — `AndroidConnectivityMonitor` has no test: callback registration/unregistration, initial emission, `onAvailable`/`onLost`/`onCapabilitiesChanged`, and the null-ConnectivityManager branch are unexecuted, leaving roughly 25 changed executable lines uncovered against the ≥80% changed-line gate (`CONSTRAINTS.md:26`). A Robolectric test with shadow connectivity (or an injected fake `ConnectivityManager`) would cover it.
  - **Decision:** Do — Add tests for AndroidConnectivityMonitor branches/coverage.
  - **Applied:** 177ac7a
- **N4 [Optional]** `app/src/main/java/app/toprep/data/sync/SyncWorker.kt:65-73` + `app/src/main/java/app/toprep/di/SyncModule.kt:71-73` — user id is resolved twice: once in the worker, then again inside `SyncEngine`'s `userIdProvider` for pull `Save` decisions, which runs inside `RoomSyncLocalStore.mutate`'s transaction. With `SupabaseSyncUserProvider.currentUserId()` suspending on `auth.awaitInitialization()`, this continues Task 15 N6's concern of suspending auth work inside Room's serialized transaction. Passing the worker's resolved id through would remove the duplicate lookup and the transaction risk.
  - **Decision:** Do — Recurring with Task 15 N6: pass resolved userId through.
  - **Applied:** 177ac7a
- **N5 [Optional]** `app/src/main/java/app/toprep/data/sync/SyncTriggers.kt:10-17` — there is no trigger for local writes, so a write made while online-after-a-completed-sync (offline → write → online) will not schedule a new job and stays `PENDING` until the next app start or sign-in trigger. This matches the task's stated trigger list (app start/sign-in), so not blocking; feature modules that write aggregates will need to call the scheduler/trigger hook (or the banner's "back online drains queue" only holds while an app-start job is still queued).
  - **Decision:** Skip — Outside #16 trigger list; write-time scheduling belongs to first feature-module write path.
- **N6 [Nit]** `app/src/main/java/app/toprep/data/local/SyncStateDao.kt:23-25` — `observeHasPending` hardcodes `'PENDING'` while sibling queries bind the `SyncState` enum parameter; binding `:state` would keep the query aligned with the enum type.
  - **Decision:** Do — Bind enum parameter instead of hardcoded PENDING.
  - **Applied:** 976c054
- **N7 [Nit]** `app/src/test/java/app/toprep/data/sync/SyncWorkerTest.kt:49` — fully qualified `androidx.work.testing.TestDriver` instead of an import; minor consistency with the rest of the file.
  - **Decision:** Do — Standardize TestDriver import.
  - **Applied:** 177ac7a

## Checkpoint 21 follow-up (9c8fa95)

- **N1 [Optional]** `.gitleaks.toml:16-18` — the `.env` allowlist regex `(^|/)\.env$` matches a `.env` file at any depth (including a tracked `subdir/.env` or force-added root `.env`), while the comment says "only that root local env file". Narrow to `^\.env$` and add a fixture such as `nested/.env` (leaked) to keep the scope enforced; consider allowlisting the publishable-key pattern instead of the whole path if tracked `.env` leaks should also be caught.
  - **Decision:** Do — Narrow .env allowlist to root local file and prove nested/tracked .env still caught.
  - **Applied:** 1cde741
- **N2 [Optional]** `docs/verification/foundation-rls.md:55-59,116-117` — the diff leaves a duplicate `## Two-user isolation and sync protocol checks` heading with a dangling empty `### Setup`, and the evidence rows still say `.env` was "moved aside during scan and restored", contradicting the new allowlist wording at `:31-34`. Clean up the heading and update/mark the historical evidence rows.
  - **Decision:** Do — Remove duplicate heading and stale moved-aside wording.
  - **Applied:** f9b9f5d
- **N3 [Optional]** `app/src/main/java/app/toprep/data/local/AggregateEntityMapper.kt:119-138` — `localRecords` now loads every row of the kind (`allCustomExercises()`/`allRoutines()`/`allSessions()`) and filters in memory on each pull page. Chunk ids into `IN` queries (e.g. batches of 500) to avoid SQLite's 999-variable limit without a full-table scan per pull; also add a `RoomSyncLocalStore`/mapper test for `localRecords` (empty set, tombstones, each kind), and assert the unused `FakeSyncLocalStore.localRecordsCalls`/`localRecordsKinds` counters to prove the N+1 removal.
  - **Decision:** Do — Chunk localRecords queries and add coverage/counter assertions.
  - **Applied:** 4212e25
- **N4 [Optional]** `app/src/test/java/app/toprep/data/remote/SupabaseSyncRemoteDataSourceTest.kt` — the N2 timestamp truncation and N3 `toString` redaction fixes have no direct tests: add a sub-millisecond `Instant` push asserting `p_updated_at` truncates to ms, and `toString()` assertions for `NetworkFailure`/`MalformedResponse` containing a token. Also rename `pullPagesThroughOrderedResultsUntilShortPage` (`:203`) since the loop now runs until empty.
  - **Decision:** Do — Add truncation/redaction tests and rename test to match behavior.
  - **Applied:** 0553d3e
- **N5 [Nit]** `app/src/main/java/app/toprep/data/sync/SyncStateMachine.kt:85-87` — `planPullRecord` reintroduces a block body for a single expression (`MergeOutcome.KeepLocal -> { null }` instead of `-> null`), undoing the Task 5 N3 simplification style; its KDoc (`:75-78`) also says `null` means "already in sync", though it is also returned when the local row is newer and pending. `AggregateDbAssertions.kt:32` `assertStoredIds` is unused dead code.
  - **Decision:** Do — Tiny style/KDoc cleanup and remove unused helper.
  - **Applied:** 297ba2e

## Checkpoint 21 follow-up 2 (e3ef15c)

- **N1 [Optional]** `app/src/main/java/app/toprep/data/local/AggregateEntityMapper.kt:127-148` — the `when (kind)` dispatch is re-evaluated for every batch inside `ids.chunked(...).forEach`. Dispatching once to a `suspend (List<String>) -> List<LocalRecord>` (or per-kind query lambda) before `buildMap` would make the batching loop read as a single generic query-and-merge instead of repeating the three kind arms. Not required; the current code is correct.
  - **Decision:** Do — Dispatch per-kind query once before the batch loop; small readability fix with no behavior change.
  - **Applied:** d7d2f0d

## Task #17 (a055530)

- **N1 [Optional]** `verification/SyncProtocol.tla:122` / `verification/README.md:69` — `LocalWrite` assumes a device's local timestamps strictly increase (`local[c].time < t`), but `AggregateRepositoryImpl.now()` (`app/src/main/java/app/toprep/data/local/AggregateRepositoryImpl.kt:153`) returns the wall clock truncated to milliseconds with no monotonic guard; two writes in the same millisecond produce an equal `(updated_at, updated_by)` version. In that case `sync_apply`'s strict `>` comparator rejects the write and `resolveMerge`'s equal-version `NoOp` marks the local row synced while its data can differ from the canonical server row—exactly what `LocalReplicasConverge` would flag if the model allowed equal/older local timestamps. Since the assumption is explicitly documented, this is not blocking for the protocol model; consider either modeling an equal-timestamp local write as a scratch finding or recording monotonic timestamps as a product assumption/limitation to uphold.
  - **Decision:** Do — Hidden convergence/correctness risk the convergence invariant depends on; add a monotonic local timestamp guard (or model the equal-timestamp case and fix it) and keep the model/README aligned.
  - **Applied:** aa1f167 (model alignment 5d5d3a2)

## Task #18 (6202b7a)

- **N1 [Optional]** `app/src/main/java/app/toprep/MainActivity.kt:22` — the verification-only intent extra lives in the main source set; consider moving the debug hook to a debug-only source set/BuildConfig hook when sign-in work lands. Current `BuildConfig.DEBUG` guard, comment, Robolectric test, and SKILL/feature-map removal notes make it acceptable as-is.
  - **Decision:** Skip — Already `BuildConfig.DEBUG`-guarded, tested, and documented for removal when identity lands; moving it to a debug source set now adds source-set plumbing without runtime benefit — defer to the identity module.
- **N2 [Optional]** `.agents/skills/verify-toprep/verify.sh:481` — `exec > >(tee "$evidence_dir/journey.txt") 2>&1` depends on the process-substitution `tee` flushing before shell exit; slow hosts could truncate the last lines. Consider a form that waits for `tee` or an explicit flush check. Committed `journey.txt` is complete.
  - **Decision:** Do — Small harness fix; evidence integrity depends on the full journey log.
  - **Applied:** 8f3093d
- **N3 [Optional]** `.agents/skills/verify-toprep/verify.sh:533` — fixed `sleep 1` after `am force-stop` could race on slow devices; poll `pidof` with a short deadline instead (consistent with the feature map's "do not rely on fixed sleeps" guidance).
  - **Decision:** Do — Small fix aligned with the feature map's no-fixed-sleeps rule; avoids flaky evidence runs.
  - **Applied:** 3ac8368

## Checkpoint 22 follow-up (3ac8368)

- **N1 [Optional]** `.agents/skills/verify-toprep/verify.sh:209` — `pid="$(adbs shell pidof "$PACKAGE" 2>/dev/null | tr -d '\r' || true)"` treats any adb transport/command failure (not just "no process") as empty output and therefore as process death. This matches the previous line's behavior, so it is not a regression, and step 7 would usually fail if adb were broken; consider distinguishing an adb invocation failure from `pidof` finding nothing (e.g. check adb state or require the shell invocation to succeed) if this helper is reused.
  - **Decision:** Do — Small local robustness fix; `wait_process_gone` should fail on an adb transport/command error instead of treating it as proven process death, so the journey cannot silently pass a broken check.
  - **Applied:** ca4d6c4

## Task #36 (d160b1b)

- **N1 [Nit] [class: naming-style]** `app/src/test/java/app/toprep/data/remote/SupabaseClientProviderTest.kt:171` (also `app/src/test/java/app/toprep/data/remote/SupabaseSyncRemoteDataSourceTest.kt:640`, literal at `SupabaseClientProviderTest.kt:56`) — after the anon-key → publishable-key rename, the test name `configToStringRedactsAnonKey` and `TEST_ANON_KEY` constant still use the old term. Suggested fix: rename for consistency (the commit message records why the constant was kept to avoid the diff-scoped floor guard false positive, which is acceptable).
  - **Decision:** Do — Tiny consistency rename of the stale anon-key test name after the publishable-key rename.
  - **Applied:** 7a9e7fd
- **N2 [Nit] [class: doc-drift]** `docs/verification/foundation-rls.md:32` (also `:110`) — the dated foundation verification notes still say local `.env` holds `SUPABASE_URL`/`SUPABASE_ANON_KEY`, but this change makes `SUPABASE_PUBLISHABLE_KEY` the key the build reads; a reader recreating `.env` from this record would get `MissingPublishableKey`. Suggested fix: annotate the historical evidence rather than rewriting it.
  - **Decision:** Do — Annotate historical verification notes; enforce active-doc key consistency with scripts/check-doc-keys.mjs.

  - **Applied:** 3748589
  - **Structural:** scripts/check-doc-keys.mjs — aa8f361
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51
## Task #37 (fa6f517)

- **N1 [Optional] [class: doc-drift]** `spec/SPEC-identity.md:62-64` — the Code Style snippet still declares `suspend fun getIdToken(serverClientId: String): Result<String>`, which cannot carry the per-attempt nonce and contradicts the frozen `GoogleTokenResult`/`GoogleIdToken` contract and `docs/plans/identity.md:15,82`. Suggested fix: update the spec snippet/note so #38/#39 do not implement against the stale signature.
  - **Decision:** Do — Fix stale SPEC-identity snippet; enforced by scripts/check-doc-keys.mjs doc/source contract check.
  - **Applied:** 5e4b466
  - **Structural:** scripts/check-doc-keys.mjs — aa8f361
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51
- **N2 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/data/remote/auth/GoogleTokenGatewayTest.kt:231-238` — `authModuleProvidesCredentialManagerBackedGateway` only asserts `isInstanceOf(CredentialManagerGoogleTokenGateway::class.java)`; the real `credentialManagerRequester` (`CredentialManager.create`, `getCredential`, and the context passed to them) is never executed, so a context or wiring regression stays green. Suggested fix: inject a credential-manager/requester factory seam and assert the context passed to `getCredential`, or cover the real requester in an instrumented/live test.
  - **Decision:** Do — Exercise the requester seam and promote data branch coverage to a blocking ≥80% gate.
  - **Applied:** cc9835e
  - **Structural:** node scripts/check-coverage.mjs (blocking data-branch ≥80% gate) — 7b44d17
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N3 [Nit] [class: duplicated-logic]** `app/src/test/java/app/toprep/data/remote/auth/GoogleTokenGatewayTest.kt:263-268` — `sha256Hex` is a verbatim copy of the production helper at `CredentialManagerGoogleTokenGateway.kt:110-115`; the fixed `TEST_RAW_NONCE_SHA256` vector already pins the digest, so the helper copy in the per-attempt test adds duplicate logic to maintain. Suggested fix: reuse a fixed nonce/digest fixture or compute expected values from a shared test helper.
  - **Class:** duplicated-logic — Verbatim helpers/mappers and per-kind dispatch copied across files instead of shared extraction.
  - **Decision:** Do — Reuse fixed digest fixture; add scripts/check-duplication.mjs for duplicate Kotlin helpers.

  - **Applied:** 600f585
  - **Structural:** scripts/check-duplication.mjs — 243fbbd
## Task #38 (19c9cfd)

- **N1 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/data/remote/auth/SupabaseAuthSessionBackendTest.kt:32-83` — the real-backend tests only cover initial status with/without a stored session; the notice path depends entirely on auth-kt emitting `NotAuthenticated(isSignOut = true)` after a server-rejected refresh, and nothing exercises `clearSession()` / `signOut()` or a rejected refresh through `SupabaseAuthSessionBackend`. Suggested fix: add a test on a ready client with a saved session that calls `client.auth.clearSession()` (and/or a fake `HttpClientEngine` returning 400 on `/token?grant_type=refresh_token`) and asserts `AuthBackendStatus.NotAuthenticated(isSignOut = true)`.
  - **Decision:** Do — Add real-backend sign-out/rejected-refresh test; enforced by blocking data branch coverage gate.
  - **Applied:** 5b4b1b0
  - **Structural:** node scripts/check-coverage.mjs (blocking data-branch ≥80% gate) — 7b44d17
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N2 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/data/remote/auth/AuthRepositoryTest.kt` — several error/fallback branches added by this task are untested, consistent with the builder's reported 75.7% data branch coverage: gateway throwing an exception (`SupabaseAuthRepository.kt:87-89`), `GoogleTokenError.InvalidServerClientId` and `Unexpected` (`SupabaseAuthRepository.kt:195-200`), `AuthBackendSignInResult.NotConfigured` (`SupabaseAuthRepository.kt:107`), and `RefreshFailed(userId = null)` falling back to `lastKnownUserId` (`SupabaseAuthRepository.kt:154-156`, `182`). Suggested fix: add one test per branch.
  - **Decision:** Do — Add tests for untested branches; same blocking data branch coverage gate.
  - **Applied:** e68d42f
  - **Structural:** node scripts/check-coverage.mjs (blocking data-branch ≥80% gate) — 7b44d17
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N3 [Nit] [class: vacuous-test]** `app/src/test/java/app/toprep/data/remote/auth/AuthRepositoryTest.kt:377,385-386` — `val notice = AuthNotice.SessionExpired` and asserting its `toString()` is tautological (a data object cannot hold tokens). Suggested fix: collect the actual notice from `repository.notices` after the rejection emission (as in `noticesFlowYieldsBufferedRejectionNoticeToLaterSubscriber`) and assert its `toString()` there instead.
  - **Class:** vacuous-test — Tests assert tautologies or restated inputs instead of observable behavior, so regressions stay green.
  - **Decision:** Do — Assert the real collected notice; add scripts/check-test-quality.mjs tautological-assertion check.
  - **Applied:** 7677c47
  - **Structural:** scripts/check-test-quality.mjs — 68ca15e
  - **Structural:** scripts/check-test-quality.mjs — 14501bd
- **N4 [Nit] [class: other: test-cleanup]** `app/src/test/java/app/toprep/data/remote/auth/AuthRepositoryTest.kt:397-411` — `releaseStop.complete(Unit)` runs only on the happy path; if `withTimeout(5_000) { signOutJob.join() }` (line 408) or `stopEntered.await()` times out, the repository collector thread remains blocked in `runBlocking { releaseStop.await() }` inside `FakeAuthSessionBackend.stopAutoRefresh`, and `scope.cancel()` in `finally` cannot unblock it. Suggested fix: complete `releaseStop` in a `finally` (or before rethrowing) so a regression in this test fails cleanly instead of leaking a blocked thread.
  - **Decision:** Do — Complete releaseStop in finally so timeout failures do not leak blocked threads.

  - **Applied:** af25bbf
## Checkpoint 31 follow-up (7b44d17)

- **N1 [Optional] [class: other: floor-guard-coverage]** `app/src/test/java/app/toprep/data/remote/auth/GoogleTokenGatewayTest.kt:110-111` — replacing `assertThat(...).isEqualTo(sha256Hex(...))` with fixed-constant assertions changes the lines structurally, so the rename-only floor-guard carve-out would flag them as `assertion-removed` when diffed from cf2d883. Suggested fix: keep assertion lines unchanged via a shared test helper or record the refactor case explicitly.
  - **Decision:** Do — Restore original assertion expressions via a shared production helper so the diff from cf2d883 stays floor-guard clean without reintroducing duplicated logic.
  - **Applied:** 9d5e9e5
- **N2 [Optional] [class: other: checker-gap]** `scripts/check-review-blocking.mjs:63-68` — resolved entries are only validated when `**Disposition:**` contains literal words `fixed`/`resolved`; entries saying "addressed"/"done" or missing Disposition are silently skipped. Suggested fix: treat any `- **F<n>` without explicit rejection disposition as resolved, or accept addressed|done|fixed|resolved.
  - **Decision:** Do — Treat non-rejected F entries as resolved and accept addressed/done/fixed/resolved, with fixture coverage.
  - **Applied:** 435f40d
- **N3 [Optional] [class: other: checker-gap]** `scripts/check-coverage.mjs:229-240` — a changed data file absent from the coverage report gets `lookupBranches(f) == null` and its branches are skipped rather than treated as missed. Suggested fix: treat missing branch data for changed data files as missed/fail closed.
  - **Decision:** Do — Fail closed when a changed data file has no branch data in the report; extend the coverage fixture.
  - **Applied:** c1b5cc8
- **N4 [Optional] [class: doc-drift]** `CONSTRAINTS.md:56` — Lifecycle placement row still says `changed-line/sync coverage`; update to mention the new data-branch gate enforced by `check:coverage`.
  - **Structural:** scripts/check-doc-keys.mjs — aa8f361
  - **Decision:** Do — Update the lifecycle row to include the enforced data-branch coverage gate.
  - **Applied:** 64b961d
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51
- **N5 [Optional] [class: doc-drift]** `docs/verification/foundation-rls.md:46-49` — completed human-prerequisite still says "anon key" with no historical-key note. Suggested fix: annotate like the other two notes.
  - **Structural:** scripts/check-doc-keys.mjs — aa8f361
  - **Decision:** Do — Annotate the historical anon-key note consistently with the other two notes.
  - **Applied:** 6ac2daf
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51
- **N6 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/data/remote/auth/GoogleTokenGatewayTest.kt:282-315` — requester seam test invokes requester once, so `createCalls == 1` doesn't distinguish lazy caching from re-creating per call. Suggested fix: invoke twice and assert `createCalls` stays 1.
  - **Structural:** node scripts/check-coverage.mjs (blocking data-branch ≥80% gate) — 7b44d17
  - **Decision:** Do — Invoke the requester twice and assert createCalls stays 1 so the test proves lazy caching.
  - **Applied:** 24a3143
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N7 [Optional] [class: doc-drift]** `spec/SPEC-identity.md:74-82` — snippet references `GoogleTokenError` without defining it despite frozen contract having the sealed interface. Suggested fix: add variants or link them.
  - **Structural:** scripts/check-doc-keys.mjs — aa8f361
  - **Decision:** Do — Document the GoogleTokenError variants in the spec snippet/link so implementers do not invent error cases.
  - **Applied:** 800198f
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51
- **N8 [Optional] [class: other: diagnostics]** `app/src/test/java/app/toprep/tooling/FloorGuardFixtureTest.kt:20-26` — when the fixture exits non-zero, assertions report only the exit code; attach the captured merged output (e.g. `assertWithMessage(output)`) so a failing fixture prints which case failed. On timeout `destroyForcibly()` is followed by reading the stream without reaping the process; calling `waitFor()` after `destroyForcibly()` would avoid a lingering process if the kill is delayed. Suggested fix: include output in failure message and reap the process after forced destroy.
  - **Decision:** Do — Include captured fixture output in failure messages and reap the process after forced destroy.
  - **Applied:** bee414b

## Checkpoint 31 follow-up 2 (bee414b)

- **N1 [Optional] [class: correctness]** `scripts/check-review-blocking.mjs:67` — the rejection regex matches broad tokens such as `invalid` anywhere in the Disposition text, so a resolved entry worded like "Disposition: fixed in `abc1234` — invalid input now rejected" would be treated as a rejection and skip fix-commit/regression-test validation. Suggested fix: require rejection wording near the start of the disposition (or narrow to explicit rejection forms like "rejected", "declined", "not a finding") and add a fixture case with a resolved disposition containing the word "invalid".
  - **Decision:** Do — Narrow rejection matching to explicit disposition forms and add a regression fixture so resolved entries containing words like "invalid" are still validated.
  - **Applied:** 9c6bf7f
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Task 39 (137ee67)

- **N1 [Optional] [class: duplicated-logic]** `app/src/test/java/app/toprep/feature/auth/AuthViewModelTest.kt:166` and `app/src/test/java/app/toprep/feature/auth/SignInScreenTest.kt:262` — the two `FakeAuthRepository` classes are near-verbatim duplicates (same `authState`, `notices`, `signInContexts`, `onSignIn`, `signInWithGoogle`, `signOut`). Suggested fix: extract one fake under `app/src/test/java/app/toprep/testing/` (parameterizing the notice buffer size) so #40/#41 tests reuse it too.
  - **Decision:** Do — Extract one shared FakeAuthRepository under testing/ so #40/#41 tests reuse it; class enforced by scripts/check-duplication.mjs.
  - **Applied:** 69bb3c3
  - **Structural:** scripts/check-duplication.mjs — 243fbbd
- **N2 [Optional] [class: correctness]** `app/src/main/java/app/toprep/feature/auth/PolicyLinkOpener.kt:27` — `CustomTabsIntent.launchUrl(context, uri)` can throw `ActivityNotFoundException` on a device with no browser/Custom Tabs handler, crashing the screen on a Privacy Policy/Terms tap; only blank/non-HTTPS is guarded. Suggested fix: wrap the launch in `runCatching` (or check resolvability) and surface/handle failure gracefully.
  - **Decision:** Do — Guard CustomTabs launch failures with runCatching plus a unit test so Privacy/Terms taps cannot crash; correctness class enforced by scripts/check-review-blocking.mjs requiring regression tests.
  - **Applied:** 69b9ca1
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **N3 [Optional] [class: correctness]** `app/src/main/java/app/toprep/feature/auth/SignInScreen.kt:55` — `context.findActivity() ?: context` silently falls back to a non-Activity `Context`, although `AuthRepository.signInWithGoogle` documents that `activityContext` must be Activity-backed (`AuthRepository.kt:27`). Suggested fix: treat a missing Activity as a prevented/unavailable sign-in or an explicit error.
  - **Decision:** Do — Surface an explicit unavailable-sign-in error when no Activity context exists; small local fix covered by the same correctness regression-test enforcement.
  - **Applied:** 4c7ed0b
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **N4 [Nit] [class: test-gap]** `app/src/test/java/app/toprep/feature/auth/SignInScreenTest.kt:296` — the hard-coded-copy guard only matches named `text = "..."`/`message = "..."` arguments and only scans `SignInScreen.kt`; a positional `Text("...")` or a hard-coded string in another new composable would slip through. Suggested fix: broaden the pattern (e.g. any `"..."` literal in non-import code) or lean on a lint rule.
  - **Decision:** Do — Broaden or replace the copy guard before #41/#49 add composables; test-gap class enforced by scripts/check-test-quality.mjs and check-coverage.mjs.
  - **Applied:** 60dc3aa
  - **Structural:** node scripts/check-coverage.mjs (blocking data-branch ≥80% gate) + scripts/check-test-quality.mjs — 7b44d17, 68ca15e
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b

## Task 40 (7f50e1f)

- **N1 [Optional] [class: other: api-contract]** `app/src/main/java/app/toprep/core/navigation/AuthGate.kt:32-37` — the `modifier` parameter only reaches the default `splashContent` and `signedOutContent`; a caller supplying custom `signedInContent` has `modifier` silently ignored for the signed-in branch (which is why `TopRepApp.kt:23-27` must re-pass the same modifier into `SignedInShell`). Suggested fix: either drop `modifier` from `AuthGate` (content lambdas own their modifiers) or wrap the selected branch in a shared `Box(modifier)` and remove the modifier forwarding from the default lambdas.
  - **Decision:** Do — Clean up AuthGate modifier ownership so custom signedInContent cannot silently ignore it before #41/#44 wiring.
  - **Applied:** 549a857

## Task 41 (9c350c4)

- **N1 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/feature/auth/OnboardingScreenTest.kt:197-210` — `onboardingScreenSourceUsesStringResourcesAndDesignTokens` scraps the source text with regexes; it guards the "no hard-coded copy / tokens" rule but can false-negative on literals assembled via variables/interpolation or copy added in `RepStyleResources.kt`/other onboarding files, and tests implementation text rather than behavior. Suggested fix: keep it as a tripwire but also assert the displayed texts come from resources via Compose semantics, and broaden or drop the regex so legitimate refactors don't break it.
  - **Decision:** Do — Pair semantic resource assertions with the guard and harden the regex together with Task 39 N4; test-gap class enforced by scripts/check-test-quality.mjs/check-coverage.mjs.
  - **Applied:** be2e0dd
  - **Structural:** node scripts/check-coverage.mjs (blocking data-branch ≥80% gate) + scripts/check-test-quality.mjs — 7b44d17, 68ca15e
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N2 [Optional] [class: correctness]** `app/src/main/java/app/toprep/data/remote/auth/SupabaseAuthRepository.kt:169-176` — `resetUserSettingsSafely` swallows `IOException`, which is the right trade-off over crashing, but the failure is then forgotten: `ONBOARDING_COMPLETED` stays `true` on disk, so a single transient write failure makes the next sign-in skip onboarding (Option A not honoured until the next successful sign-out), and `AuthRepositoryTest.explicitSignOutCompletesWhenSettingsResetFails` (`:487-502`) now pins `isNewUser = false` for that path. Suggested fix: best-effort retry of the reset on a later signed-out initialization/next sign-out once writes succeed, or document the degraded state in the feature map (`features/onboarding.md` `onboarding-reset`).
  - **Decision:** Do — Record the degraded reset state in the onboarding feature map and add a best-effort retry when a signed-out init/next sign-out succeeds; covered by correctness regression-test enforcement.
  - **Applied:** c4c9958
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **N3 [Optional] [class: correctness]** `app/src/main/java/app/toprep/feature/auth/OnboardingViewModel.kt:49-61` — `onRouteEntered` reloads only when `Content.isCompleted`, so an uncompleted selection survives a session expiry mid-onboarding (`SignedOut` → sign-in again in the same Activity, possibly as a different user): the retained ViewModel shows the previous session's unpersisted style preselected while DataStore holds the reset default (`HYPERTROPHY`). Suggested fix: also reload when the route is re-entered after a `SignedOut` transition or key the ViewModel per signed-in user/session.
  - **Decision:** Do — Reload or re-key onboarding state after a SignedOut transition so a previous session's unpersisted style is not carried to another user; covered by correctness regression-test enforcement.
  - **Applied:** f6a1b45
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Checkpoint 32 follow-up (f6a1b45)

- **N1 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/feature/auth/SignInScreenTest.kt:133-143` — `everyFailureStatusRendersItsMessageWithRetryAction` enumerates failure strings but omits the newly added `R.string.sign_in_error_unavailable`, so the "every failure status" list is no longer exhaustive. Suggested fix: add it to `messages` (the dedicated route test already renders it, so this is completeness only).
  - **Decision:** Do — Add sign_in_error_unavailable to the failure-message enumeration; test-gap class enforced by scripts/check-test-quality.mjs and check-coverage.mjs.
  - **Structural:** node scripts/check-coverage.mjs (blocking data-branch ≥80% gate) + scripts/check-test-quality.mjs — 7b44d17, 68ca15e
  - **Applied:** 4326be2
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N2 [Optional] [class: other: guard-robustness]** `app/src/test/java/app/toprep/testing/AuthUiSourceGuard.kt:13,29` — comments are stripped with `//[^\n]*` before string-literal matching, so a hard-coded copy literal containing `//` (e.g. a URL or `"a // b"`) loses its closing quote; if that dangling quote is the last quote in the combined sanitized source, `HARD_CODED_TEXT_LITERAL` finds no pair and the guard passes. Suggested fix: strip comments with a string-aware scan (or run the literal regex before comment stripping).
  - **Decision:** Do — Make comment stripping string-aware (or match literals before comment stripping) so a `//` inside a literal cannot hide copy; small test-guard fix with a regression test.
  - **Applied:** 4ef3deb
- **N3 [Optional] [class: correctness]** `app/src/main/java/app/toprep/data/remote/auth/SupabaseAuthRepository.kt:155-157` — the unconditional reset on every `NotAuthenticated(isSignOut = false)` also runs on every signed-out cold start, including when `SupabaseAuthSessionBackend.kt:106-109` maps `Initializing` + a transiently failing `storedUserId()` read to `NotAuthenticated(false)` (or unconfigured client, `:36-37`), which would wipe `onboardingCompleted`, rep style and sync watermarks of a stored-session user. Suggested fix: gate the retry on a persisted pending-reset marker from a failed explicit reset so the retry covers only the degraded state.
  - **Decision:** Do — Gate the degraded-state reset retry so a transient storedUserId read failure or unconfigured cold start cannot wipe a stored-session user's onboarding/settings/watermarks; correctness class enforced by scripts/check-review-blocking.mjs requiring regression tests.
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Applied:** dd21209
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **N4 [Optional] [class: duplicated-logic]** `app/src/test/java/app/toprep/feature/auth/SignInScreenTest.kt:192-202` and `OnboardingScreenTest.kt:306-316` — both test functions now run the identical `AuthUiSourceGuard.sanitizedAuthUiSource()` token/copy assertions twice. Suggested fix: extract one shared assertion helper (e.g. `AuthUiSourceGuard.assertNoHardCodedCopyOrTokens()`) so the shared guard remains single-sourced.
  - **Decision:** Do — Extract one shared AuthUiSourceGuard assertion helper used by both auth/onboarding tests; duplicated-logic class enforced by scripts/check-duplication.mjs.
  - **Structural:** scripts/check-duplication.mjs — 243fbbd
  - **Applied:** 027be6d

## Checkpoint 32 follow-up 2 (dd21209)

- **N1 [Optional] [class: correctness]** `app/src/main/java/app/toprep/data/remote/auth/SupabaseAuthRepository.kt:173-177` — `retryPendingUserSettingsReset()` calls `settingsRepository.userSettingsResetPending()` without the `IOException` guard its sibling `clearPendingUserSettingsResetSafely()` uses (`:199-209`). An `IOException` from `dataStore.data` here would escape `handleBackendStatus()` and cancel the `authSessionBackend.status` collector launched in `init` (`:61-65`) inside `CoroutineScope(SupervisorJob() + Dispatchers.Default)` with no exception handler (`AuthModule.kt:48-53`). Suggested fix: wrap the read in `try/catch IOException` (treat as "no retry this round") to match the sibling, and add a fixture whose `data` flow throws `IOException`.
  - **Decision:** Do — Guard the pending-reset marker read with IOException handling and add a throwing-data fixture so the status collector cannot be cancelled; correctness class enforced by scripts/check-review-blocking.mjs requiring regression tests.
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Applied:** 35ec436
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Task 42 (a163b3f)

- **N1 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/data/local/TopRepDatabaseProviderTest.kt:113-166` — the reset/reopen integration test uses an in-memory Room builder, where a new instance is automatically empty and does not exercise the production `Room.databaseBuilder(context, ..., "toprep.db")` file-backed reopen path. Suggested fix: add a file-backed reset/reopen test (populate, reset, verify reopened instance works) or cover the protected path in the Task #43 `LocalDataCleaner` test.
  - **Decision:** Skip — Superseded by Task #43's file-backed Robolectric test (`LocalDataCleanerTest.kt:91`, production `databaseBuilder(..., "toprep.db")`) proving reset/reopen/reuse; provider in-memory tests cover close/reopen/failure/race semantics. test-gap structural enforcement remains `check-coverage.mjs` + `check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b

## Task 43 (b42f88b)

- **N1 [Optional] [class: correctness]** `app/src/main/java/app/toprep/data/local/LocalDataCleaner.kt:48` — `syncTriggers.onSignedOut()` → `SyncScheduler.cancelPendingSync()` discards the `Operation` returned by `WorkManager.cancelUniqueWork`, and cancellation is asynchronous; the KDoc claims "no worker writes into Room while it is being cleared", which is not guaranteed for an already-running `SyncWorker`. Suggested fix: await the cancel `Operation` before clearing or soften the KDoc to "cancellation is requested first"; a stricter epoch/user guard on sync writes belongs with #44.
  - **Decision:** Skip — Superseded by Task #44 fix `29d5752` (awaitable `cancelPendingSyncAndAwait`, `LocalDataCleaner.clear()` awaits cancellation, KDoc updated, regression tests added); correctness structural enforcement remains `scripts/check-review-blocking.mjs`.
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Task 44 (2068e71)

- **N1 [Optional] [class: correctness]** `app/src/main/java/app/toprep/core/auth/AuthSessionCoordinator.kt:41-45` — `handleAuthState` runs in a `SupervisorJob` scope with no `CoroutineExceptionHandler`; if `localDataCleaner.clear()` throws, the collect job terminates and the exception reaches the uncaught handler (crash) or the gate stays at `Loading` forever. Suggested fix: catch clear failures and decide a safe retriable state (stay `Loading`/`SignedOut`, surface an error) rather than letting the collector die.
  - **Decision:** Do — Catch clear/restore failures in the coordinator so the collector survives and the gate reaches a safe retriable state; add a regression test. correctness class enforced by scripts/check-review-blocking.mjs.
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Applied:** aad05cd
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **N2 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/core/auth/AuthSessionCoordinatorTest.kt:126-145,171` — `sameUserRestartKeepsLocalData` builds a fresh coordinator with no previous user so it cannot distinguish same-user restore from different-user cold start, and there is no cold-start different-user test; `differentUserAfterSignOutClearsLocalDataBeforeDeliveringSignedIn:171` asserts only `isNotInstanceOf(SignedIn)`. Suggested fix: assert `AuthState.Loading` while the cleaner is gated and add a cold-start different-user test (ties to F1).
  - **Decision:** Do — Tighten the gated assertion to `AuthState.Loading` while the cleaner blocks; cold-start different-user and same-user restart coverage already landed in `29d5752`. test-gap class enforced by `check-coverage.mjs` + `check-test-quality.mjs`.
  - **Structural:** node scripts/check-coverage.mjs + scripts/check-test-quality.mjs — 7b44d17, 68ca15e
  - **Applied:** eb1624a
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N3 [Optional] [class: other: hook-semantics]** `app/src/main/java/app/toprep/core/auth/AuthSessionCoordinator.kt:50-53,78-85` — which hook handles a restored session is timing-dependent (first emission `Loading` → `onSignedIn()`; first emission `SignedIn` → `onAppStart(true)`); behavior is identical today but `onAppStart(true)` is racy. Suggested fix: use one deterministic restored-session path or document this.
  - **Decision:** Do — Make the restored-session hook path deterministic (single `onSignedIn` path) and update tests, removing the timing-dependent `onAppStart(true)`/`onSignedIn()` branch.
  - **Applied:** 880fb2f

## Checkpoint 33 follow-up (880fb2f)

- **N1 [Optional] [class: correctness]** `app/src/main/java/app/toprep/core/auth/AuthSessionCoordinator.kt:45-61,98-100` — the catch wraps the entire `handleAuthState`, but only clear/store failures are retriable by design. `enqueuedUserId = state.userId` is assigned before `syncTriggers.onSignedIn()`; if that hook throws, the catch leaves the gate at `Loading` while the user is already marked enqueued, so the next `SignedIn` emission will not retry the enqueue. Suggested fix: narrow the try/catch to the clear/restore steps or assign `enqueuedUserId` after the hook returns, and exercise the `safeStateAfterFailure` `Loading`/`SignedOut` branch with a test.
  - **Decision:** Do — Narrow failure handling so only clear/restore failures retry and mark `enqueuedUserId` only after `onSignedIn()` succeeds; add tests for the failure branches. correctness class enforced by scripts/check-review-blocking.mjs.
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Applied:** 37b91f4
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **N2 [Optional] [class: doc-drift]** `app/src/main/java/app/toprep/data/sync/SyncTriggers.kt:10-14,24-26` — after N3 the coordinator only calls `onAppStart(isSignedIn = false)`; the interface KDoc still describes the app-start hook as enqueueing when a restored session exists, and the `isSignedIn == true` branch is now unreachable from production (only a direct `SyncWorkerTest` call reaches it). Suggested fix: update the contract/simplify the hook, or document that `onSignedIn()` owns all signed-in enqueue paths.
  - **Decision:** Do — Align the `SyncTriggers` contract/KDoc so `onSignedIn()` owns all signed-in enqueue paths (and simplify or document the unreachable `onAppStart(true)` branch); small doc/contract fix. doc-drift class enforced by scripts/check-doc-keys.mjs.
  - **Structural:** scripts/check-doc-keys.mjs — aa8f361
  - **Applied:** b6fff5e
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51

## Checkpoint 33 follow-up 2 (37b91f4)

- **N1 [Optional] [class: correctness]** `app/src/main/java/app/toprep/core/auth/AuthSessionCoordinator.kt:106-119` — a one-off `onSignedIn()` failure is retried only on the next distinct `SignedIn` emission; the parent `AuthRepository.authState` is a `StateFlow` fed by `distinctUntilChanged()`, so an identical `SignedIn` is conflated and an unchanged returning-user session can stay without sync until sign-out/restart. The new test forces a distinct emission by flipping `isNewUser`. Suggested fix: log/surface the failure or retry the enqueue independently of a new auth emission.
  - **Decision:** Do — Retry/handle a failed signed-in sync enqueue independently of a new distinct auth emission (invalidated on sign-out), with a regression test; correctness class enforced by scripts/check-review-blocking.mjs.
  - **Structural:** scripts/check-review-blocking.mjs — 19eb5f9
  - **Applied:** a1fc6be
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Checkpoint 33 follow-up 3 (a1fc6be)

- **N1 [Nit] [class: doc-drift]** `app/src/main/java/app/toprep/core/auth/AuthSessionCoordinator.kt:23` — the KDoc says "a failed enqueue retries with bounded backoff", but the implementation uses a constant delay (`ENQUEUE_RETRY_DELAY_MILLIS = 1_000L`), not an increasing backoff. Suggested fix: word it "with bounded retries" or implement actual backoff; no behavior change needed.
  - **Decision:** Skip — Cosmetic KDoc wording only (implementation uses bounded 3-attempt retry with a constant 1s delay; no behavior or correctness impact); not worth another follow-up pass.
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51

## Task #45 (6186dd9)

- **N1 [Optional] [class: other: design-spec]** `app/src/main/java/app/toprep/feature/settings/SettingsScreen.kt:185-193` — The dialog's confirm `TextButton` uses the default primary label color, while sign-out irreversibly clears local (including unsynced) data and DESIGN.md says "destructive confirmation uses `error` label" (and reserves `error` for destructive actions). Suggested fix: if sign-out is classified destructive, tint the confirm label with `colors.error` and extend the source-guard test; otherwise document explicitly that sign-out is treated as non-destructive (unlike delete routine/account).
  - **Decision:** Do — Align confirm-button styling/classification with DESIGN.md so destructive vs non-destructive intent is explicit and source-guarded.
  - **Applied:** c02cc14
- **N2 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/feature/settings/SettingsScreenTest.kt:336-347` — The source-guard test checks strings and design tokens but not that the confirmation uses an `AlertDialog` with `TextButton`s (C1/C6 "M3 confirmation dialog with text buttons"), and no test exercises scrim/Back dismissal (`onDismissRequest`) even though `features/sign-out.md` documents it as leaving state untouched. Suggested fix: add `AlertDialog(` / `TextButton(` assertions and a back-press dismissal test.
  - **Decision:** Do — Recurring test-gap (scan); add AlertDialog/TextButton source assertions and back/scrim dismissal test; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Applied:** c37480f
  - **Structural:** node scripts/check-coverage.mjs + scripts/check-test-quality.mjs — 7b44d17, 68ca15e
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b

## Task #46 (fbe58e0)

- **N1 [Optional] [class: test-gap]** `supabase/functions/delete-account/index.test.ts:41-43` — every expectation iterates the exported `USER_DATA_TABLES` / `USER_SCOPED_BUCKETS` constants imported from the implementation, so a mutation removing `routines` from `USER_DATA_TABLES` or `exercise-media` from `USER_SCOPED_BUCKETS` would keep the suite green while violating SPEC-identity. Suggested fix: add an assertion pinning the literal lists (`["custom_exercises","routines","sessions"]`, `["exercise-media"]`) once.
  - **Decision:** Do — Recurring test-gap (scan); pin literal `USER_DATA_TABLES` and `USER_SCOPED_BUCKETS` lists so removing a required table/bucket fails tests; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Applied:** b2d6063
  - **Structural:** node scripts/check-coverage.mjs + scripts/check-test-quality.mjs — 7b44d17, 68ca15e
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N2 [Optional] [class: test-gap]** `supabase/functions/delete-account/index.ts:121-122,136-192,272-286` — storage pagination and batch-split paths are not exercised (fixtures contain at most 2 objects per bucket), so dropping the page loop, failing to advance `offset`, or processing only the first delete batch would stay green. Suggested fix: add a test with >100 objects in one user prefix (or parameterize page/batch size) to cover page advance and multiple DELETE batches.
  - **Decision:** Do — Recurring test-gap (scan); add a >100-object/parameterized test covering page advance and second DELETE batch; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Applied:** bfc2d48
  - **Structural:** node scripts/check-coverage.mjs + scripts/check-test-quality.mjs — 7b44d17, 68ca15e
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N3 [Optional] [class: doc-drift]** `supabase/functions/delete-account/README.md:41-46` — The deployment procedure lists only `supabase secrets set` and `supabase functions deploy`; after the new `20261225000001_service_role_aggregate_grants.sql` migration, a fresh deploy without pushed migrations would hit PostgREST 403/42501 on row deletion. Suggested fix: add `supabase db push` (or note migrations through `20261225000001` must be applied for the `service_role` SELECT/DELETE grants) to the deployment procedure.
  - **Decision:** Do — Recurring doc-drift (scan); document `supabase db push`/migration prerequisite so fresh deployments don't hit 403; enforcement `scripts/check-doc-keys.mjs`.
  - **Applied:** e3c5051
  - **Structural:** scripts/check-doc-keys.mjs — aa8f361
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51

## Task #47 (a0d1d7d)

- **N1 [Optional] [class: duplicated-logic]** `app/src/main/java/app/toprep/core/auth/AccountDeletionCoordinator.kt:22-63` — repeats the same Idle/InProgress/Failed sealed state, `synchronized(lock)` single-flight guard, app-scope launch, and cancellation/exception -> Failed skeleton as `AuthSignOutCoordinator.kt:20-52`; only the success branch differs. Suggested fix: extract a small single-flight operation helper or have the deletion coordinator delegate the clear/session step to `AuthSignOutCoordinator`.
  - **Decision:** Do — Recurring duplicated-logic (scan); extract a single-flight helper or delegate clear/session to avoid mirrored coordination code; enforcement `scripts/check-duplication.mjs`.
  - **Applied:** 57f3d90
  - **Structural:** scripts/check-duplication.mjs — 243fbbd
- **N2 [Nit] [class: other: api-order]** `app/src/main/java/app/toprep/feature/settings/SettingsScreen.kt:66-72` — `onConfirmDeleteAccount: () -> Unit = {}` is added after `modifier` with a default, contrary to Compose convention (modifier first optional, last non-default slot before it) and silently disables deletion if a caller forgets it. Suggested fix: make it required and place it before `modifier` (update test call sites to pass `{}`).
  - **Decision:** Do — Small local API cleanup; make the callback required and place it before `modifier`.
  - **Applied:** e816fdd
- **N3 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/feature/settings/SettingsViewModelTest.kt:313-343` — "success -> SignedOut after clear" is proven only with `FakeAuthRepository.onSignOut`; the sign-out suite has a real `SupabaseAuthRepository` + `LocalDataCleaner` test (lines 242-311). Suggested fix: add analogous deletion-success test proving DataStore/Room clearing and `AuthState.SignedOut` through production collaborators.
  - **Decision:** Do — Recurring test-gap (scan); add a real `LocalDataCleaner` + `SupabaseAuthRepository` deletion-success test; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Applied:** d211ad5
  - **Structural:** node scripts/check-coverage.mjs + scripts/check-test-quality.mjs — 7b44d17, 68ca15e
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b

## Task #48 (f4086bc)

- **N1 [Optional] [class: vacuous-test]** `docs/verification/sql/identity_isolation.sql:380-395` — the 11th result row (`TRANSACTION: all probe rows/users rolled back`) is a hardcoded `'PASS'` emitted before `rollback;`; it cannot fail even if the script were changed to commit or if probe rows persisted. The actual cleanup proof is the separate post-run read-only query in `identity-rls.md:171-187`. Suggested fix: remove this static row or relabel it as script completion (e.g., `ROLLBACK: transaction closing; verify cleanup with post-run query`) so no green row is emitted for something the script does not assert.
  - **Decision:** Do — Recurring vacuous-test (scan); remove or relabel the hardcoded PASS row so no green row is emitted for an unasserted property; enforcement `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs — 14501bd
  - **Applied:** fd5ad0e
- **N2 [Optional] [class: vacuous-test]** `docs/verification/sql/identity_isolation.sql:30-33` (same pattern at `45-48`, `60-63`, `193-197`, `262-264`) — the `IF v_row.user_id <> … OR v_row.data <> …` checks silently pass when `SELECT INTO v_row` returns zero rows, because PL/pgSQL treats `NULL` in `IF` as false (`NULL <> x` is `NULL`). A mutation removing `return next` from `sync_apply` would leave A1/B3 green (the count checks still pass because the insert occurred). Suggested fix: guard with `if not found or …` or use `is distinct from` for the compared fields.
  - **Decision:** Do — Recurring vacuous-test (scan); guard with `if not found or …`/`is distinct from` so empty `SELECT INTO` cannot pass silently; enforcement `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs — 14501bd
  - **Applied:** baa5b14
- **N3 [Optional] [class: doc-drift]** `docs/verification/identity-rls.md:131,148-155` — the recorded missing-JWT response `code=unauthorized` is the function's own 401 body (`supabase/functions/delete-account/index.ts:71`), not the Edge gateway code `UNAUTHORIZED_NO_AUTH_HEADER` recorded for the same endpoint in Task #46 (`verification/evidence/identity/README.md:645`). The narrative says the gateway rejects both missing and invalid JWTs before invocation, which is inconsistent with that output for the missing-header case. Suggested fix: record the exact response body and correct the gateway-vs-function explanation so future readers know which layer is load-bearing.
  - **Decision:** Do — Recurring doc-drift (scan); record exact missing-JWT response body and correct the gateway-vs-function explanation; enforcement `scripts/check-doc-keys.mjs`.
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51
  - **Applied:** 14468d9

## Task #49 (4a4552a)

- **N1 [Optional] [class: correctness]** `.agents/skills/verify-toprep/verify.sh:430` — the token check scans the entire device logcat buffer (`logcat -d`) rather than the app's logs, while help text (`verify.sh:39`) and `SKILL.md:78` describe "app logcat". Log lines from other processes mentioning `access_token` or a JWT-like string will fail the journey spuriously. Suggested fix: filter to the `app.toprep` pid/uid or document the full-buffer scan.
  - **Decision:** Do — Recurring correctness (scan); filter logcat to `app.toprep` pid/uid or document the full-buffer scan so help text matches behavior; enforcement `scripts/check-review-blocking.mjs`.
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Applied:** d431651
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
- **N2 [Optional] [class: security]** `.agents/skills/verify-toprep/verify.sh:371-374,419` — `capture_session_state` writes the raw token-bearing prefs XML to a host temp file before parsing; `rm -f "$raw"` only runs on the success path, so an interruption or Python failure leaves live tokens in `/tmp`. Suggested fix: pipe `adbs exec-out ... cat` directly into Python, or add a `trap` cleanup.
  - **Decision:** Do — Recurring security (scan); pipe session prefs directly into Python or add trap cleanup so raw tokens cannot linger in `/tmp`; enforcement `scripts/check-review-blocking.mjs`.
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Applied:** ad3ec60
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
- **N3 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/MainActivityTest.kt:134-142` — `signedInShowsRoutinesAndSettingsEntry` duplicates `signedInShowsFourDestinationShell` (`MainActivityTest.kt:76-88`) and does not guard the removed bypass. Suggested fix: replace it with a regression test that launches `MainActivity` with `Intent().putExtra("app.toprep.verification.SIGNED_IN", true)` while `FakeAuthState` is `SignedOut` and asserts the sign-in screen with no shell.
  - **Decision:** Do — Recurring test-gap (scan); replace duplicate test with regression guarding removed `SIGNED_IN` extra; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Applied:** 2e3f544, d86081d
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N4 [Optional] [class: doc-drift]** `.agents/skills/verify-toprep/features/onboarding.md:41-42,89` — onboarding preconditions still list only `GOOGLE_SERVER_CLIENT_ID`, `PRIVACY_POLICY_URL`, and `TERMS_URL`, omitting `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` that the other identity feature files now require for a real session. Suggested fix: add them for consistency.
  - **Decision:** Do — Recurring doc-drift (scan); add `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` to onboarding preconditions; enforcement `scripts/check-doc-keys.mjs`.
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51
  - **Applied:** 811cf65
- **N5 [Optional] [class: doc-drift]** `verification/evidence/foundation/README.md:21,90,120` — this historical record still presents `$V launch --signed-in` as a runnable command and `shell-routines.png` as shell proof without noting the bypass removal. Suggested fix: add a one-line "predates Task #49 bypass removal, not auth proof" note (like the identity/app-shell docs).
  - **Decision:** Do — Recurring doc-drift (scan); add one-line historical bypass-removal note to foundation README; enforcement `scripts/check-doc-keys.mjs`.
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51
  - **Applied:** 403bfc6

## Task #49 (1942d30)

- **N1 [Optional] [class: doc-drift]** `verification/evidence/identity/README.md:196-208,411-423,842-854` — the same "Review fix round 1" block is duplicated under the historical Task #41, Task #45, and Task #47 run sections (in addition to the appropriate Task #49 audit section at `1135-1147`), misattributing Task #49 harness changes to those earlier dated runs and duplicating the text four times. Suggested fix: keep one entry under the Task #49 audit section and drop the historical-section copies.
  - **Decision:** Do — Recurring doc-drift (scan); keep the fix-round block only under the Task #49 audit section; enforcement `scripts/check-doc-keys.mjs`.
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51
  - **Applied:** 33482c2

## Task #49 (33259ae)

- **N1 [Optional] [class: vacuous-test]** `app/src/test/java/app/toprep/tooling/VerifyToprepHarnessTest.kt:39,62` — `assertThat(result.output).contains("Routines are coming soon")` / `contains("Continue with Google")` are always satisfied by verify.sh's own timeout message (`timed out after Ns waiting for text: <arg>`), regardless of what the fake UI displayed; tests remain meaningful via non-zero exit and absence of ready line. Suggested fix: assert on `waiting for text:`/specific missing-text behavior or a dump-derived signal instead.
  - **Decision:** Do — Recurring vacuous-test (scan); assert on missing-text/ready-line signal rather than timeout-message substring; enforcement `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs — 14501bd
  - **Applied:** cc8b9b4
- **N2 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/tooling/VerifyToprepHarnessTest.kt:97-98` — the journey sign-in test checks `sign-in-session-state.txt` contains `supabase session present: true` but never asserts `access_token: present (redacted)` or that fixture token values (`fake-access-value`, `fake-refresh-value`) are absent; a regression printing tokens would pass. Suggested fix: add `doesNotContain` assertions for the fixture token values.
  - **Decision:** Do — Recurring test-gap (scan); add assertion for redacted session-state flags and absence of fixture token values; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Applied:** 9c62dcf
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N3 [Optional] [class: test-gap]** `app/src/test/java/app/toprep/tooling/VerifyToprepHarnessTest.kt:162-197` — F4 tests cover capture failure, empty capture, clean buffer, and key-name match, but not the exit-2 read/write-failure branch added at `verify.sh:491-493` or the JWT-like regex branch. Suggested fix: add fixture coverage for those paths if cheap.
  - **Decision:** Do — Recurring test-gap (scan); add fixture coverage for exit-2 branch and JWT regex branch; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Applied:** cf7c4f4
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b

## Task #50 (fc52cfa)

- **N1 [Nit] [class: doc-drift]** `verification/evidence/identity/README.md:1417` — the run notes say sign-out matches `SettingsRepository.clearUserScopedData`, but no such method exists; the repository method is `resetUserSettings()` (`app/src/main/java/app/toprep/data/settings/SettingsRepository.kt:102`), and session storage is cleared separately. Suggested fix: name `SettingsRepository.resetUserSettings()` and note session clearing is handled by the auth store.
  - **Decision:** Do — Recurring doc-drift (scan); name `SettingsRepository.resetUserSettings()` and auth-store session clearing; enforcement `scripts/check-doc-keys.mjs`.
  - **Structural:** scripts/check-doc-keys.mjs — 6eb8c51
  - **Applied:** 2b1262d
- **N2 [Optional] [class: test-gap]** `verification/evidence/identity/README.md:1480-1520` — two listed live checks are not reproducible from the recorded exact commands: the explicit logcat grep block leaves the logcat capture as a comment with an undefined `$raw` (`README.md:1484`), and the policy-link check is prose only (`README.md:1511`) with no captured command/output. Suggested fix: add the exact `adb logcat -d` capture line and the policy-link command sequence/outputs.
  - **Decision:** Do — Recurring test-gap (scan); record exact `adb logcat -d` capture line and policy-link command sequence/outputs; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Applied:** cc33599
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b

## Checkpoint 35 follow-up (2b9512f)

- **N1 [Optional] [class: test-gap]** `scripts/check-test-quality.mjs:369-381` — the logcat branch guard only checks that the literals `jwt-like token` and `could not read captured logcat for token check` appear anywhere in test source, so a test name/comment could satisfy it without a `@Test` that drives the `jwt` mode or the directory-output branch. Suggested fix: scope the literal check to `@Test` blocks and add a fixture where the literal appears only in a comment.
  - **Decision:** Do — Recurring test-gap (scan); scope literal check to `@Test` blocks with a comment-only negative fixture; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Applied:** 27c1279
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N2 [Optional] [class: test-gap]** `scripts/check-test-quality.mjs:357-359` — the session-evidence guard requires only `access_token: present (redacted)` plus fixture-token absence; deleting the `refresh_token: present (redacted)` assertion from both journey tests would stay green despite the finding asking for redacted flags (plural). Suggested fix: derive required fields from both fixture token keys.
  - **Decision:** Do — Recurring test-gap (scan); derive required redacted fields from both fixture token keys; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Applied:** 176213c
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N3 [Optional] [class: test-gap]** `scripts/check-test-quality.mjs:332-343` — the bypass-regression guard checks the `SIGNED_IN` string and `AuthState.SignedOut` anywhere in any test file, not in the same `@Test` block or alongside `putExtra`/`ActivityScenario.launch`. Suggested fix: require both in one `@Test` block so a comment or unrelated `SignedOut` test cannot satisfy it.
  - **Decision:** Do — Recurring test-gap (scan); require `SIGNED_IN` and `SignedOut` in one `@Test` block with `putExtra`/scenario launch; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 2b9512f
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Applied:** 09f1f1e
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
- **N4 [Optional] [class: security]** `scripts/check-review-blocking.mjs:156-166` — the raw-prefs temp-file invariant matches only `temp_file` or `> "$raw"`; a regression using a different variable name (e.g. `tmp`/`prefs`) with `mktemp` and no trap would pass. Suggested fix: flag any `mktemp`/`temp_file` or redirected capture inside `capture_session_state` unless a `trap` or stdin pipe is present.
  - **Decision:** Do — Recurring security (scan); flag any `mktemp`/redirected capture inside `capture_session_state` without trap or stdin pipe; enforcement `scripts/check-review-blocking.mjs`.
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Applied:** 189d770
- **N5 [Optional] [class: correctness]** `scripts/check-review-blocking.mjs:126-155` — the logcat scope check is skipped entirely if `capture_logcat_token_check` starts using `--pid`/`pidof`, so the docs saying "all processes" could drift in the reverse direction unnoticed. Suggested fix: assert the filtered case requires app-scoped docs.
  - **Decision:** Do — Recurring correctness (scan); assert filtered logcat scope requires app-scoped docs; enforcement `scripts/check-review-blocking.mjs`.
  - **Structural:** scripts/check-review-blocking.mjs — 039cacc
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Applied:** 35f91c5
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113

## Checkpoint 35 follow-up 2 (3b3714b)

- **N1 [Optional] [class: test-gap]** `scripts/check-review-blocking-fixture.mjs:246-258` — no fixture pins the required `/dev/null` exemption (e.g. a passing `capture_session_state` body containing `shared_prefs ... >/dev/null 2>&1` with no trap/pipe); a regression in `/dev/null` normalization would be masked by `pipesPrefsToStdin`. Suggested fix: add a passing fixture with only `>/dev/null 2>&1` and a failing fixture with a real redirect plus `2>&1`.
  - **Decision:** Do — Recurring test-gap (scan); pin `/dev/null` exemption with passing/failing fixtures; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
  - **Applied:** 14db785
- **N2 [Optional] [class: test-gap]** `scripts/check-test-quality.mjs:501-502` — `fixtureFields` is derived only from keys present in the fixture; if the fixture JSON drops `refresh_token`, refresh redaction is no longer required even though production prints both fields. Suggested fix: always seed the required set with both `access_token` and `refresh_token` (or flag a fixture that omits either), keeping key-derived tokens for `doesNotContain`.
  - **Decision:** Do — Recurring test-gap (scan); always require both `access_token` and `refresh_token` redaction fields regardless of fixture keys; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-coverage.mjs — 27c1279, 176213c, 09f1f1e, f9d2c97
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
  - **Applied:** eb97921
- **N3 [Nit] [class: other: regex-breadth]** `scripts/check-review-blocking.mjs:158` — `documentsAppScope` accepts only `app`/`app.toprep` immediately before `log*`, so accurate wording like "application logcat" or "TopRep logs" would be reported as missing app scope in the filtered branch. Suggested fix: narrow/expand accepted app-scoped wording; optional.
  - **Decision:** Do — Small local check robustness; accept common app-scoped wording (`application logcat`, `TopRep logs`) in filtered branch.
  - **Applied:** 70488d2

## Checkpoint 35 follow-up 2 (437a180)

- **N1 [Optional] [class: correctness]** `scripts/check-review-blocking.mjs:183` — the harmless-redirect normalizer strips `>/dev/null`, `>>/dev/null`, `N>/dev/null`, and `N>&M`, but not bash `&>/dev/null`, so `shared_prefs ... &>/dev/null` would be treated as a prefs redirect. Suggested fix: add `&>/dev/null` to the harmless-redirect regex.
  - **Decision:** Do — Recurring correctness (scan); include `&>/dev/null` in harmless-redirect normalizer and add fixture; enforcement `scripts/check-review-blocking.mjs`.
  - **Structural:** scripts/check-review-blocking.mjs — 189d770, 35f91c5, 3b3714b, 437a180
  - **Structural:** scripts/check-review-blocking.mjs + scripts/check-review-blocking-fixture.mjs — 9e86113
  - **Applied:** c538bcd

## Checkpoint 35 follow-up 3 (9e86113)

- **N1 [Optional] [class: test-gap]** `scripts/check-test-quality.mjs:546-567` — `checkerFixtureExpectations` guards three of the new `/dev/null` fixtures but omits `harness raw session prefs bash &>>/dev/null redirect passes` (added in 9e86113) and the three logcat-wording fixtures from 70488d2 (`application logcat` / `TopRep logs` / all-processes fail); deleting those fixtures would leave the structural guard green. Suggested fix: add the `&>>/dev/null` fixture and logcat-wording fixture names to the expectations list.
  - **Decision:** Do — Recurring test-gap (scan); add `&>>/dev/null` and logcat-wording fixture names to `checkerFixtureExpectations`; enforcement `node scripts/check-coverage.mjs` + `scripts/check-test-quality.mjs`.
  - **Structural:** scripts/check-test-quality.mjs + scripts/check-test-quality-fixture.mjs — 0b3cc4b
