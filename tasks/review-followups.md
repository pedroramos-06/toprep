# Review Follow-ups (Non-blocking)

## Task 3 (4949aa8)

- **N1 [Optional]** `app/build.gradle.kts:122-133` — `classDirectories` hardcodes AGP internal path `intermediates/classes/debug/transformDebugClassesWithAsm` and excludes miss generated Hilt component classes (`TopRepApplication_HiltComponents*`, `DaggerTopRepApplication*`), which pollute the report and its totals (observed in `app/build/reports/jacoco/test/jacocoTestReport.xml`). Suggested fix: use the variant/`artifacts` API or broaden excludes; the hardcoded AGP internal path will break on an AGP internal layout change.
- **N2 [Nit]** `app/build.gradle.kts:123-126` and `:147-150` — two separate `tasks.withType<Test>().configureEach { ... }` blocks; merge into one.
- **N3 [Nit]** `build.gradle.kts:1-6` — `buildscript` classpath pins `kotlin-gradle-plugin` and `ksp-gradle-plugin` while the same plugins are also declared in `plugins { alias(...) apply false }`; redundant and risks classpath/plugin version drift. Suggested fix: drop the `buildscript` block.
- **N4 [Optional]** `gradle/libs.versions.toml` — `androidx.hilt:hilt-work` is added but `androidx.hilt:hilt-compiler` is absent (needed for `@HiltWorker` in #16); `googleid` from SPEC-foundation's Credential Manager stack is also not in the catalog. Suggested fix: follow-up for #16 / identity work.
- **N5 [Nit]** `app/src/test/java/app/toprep/MainActivityTest.kt:20` — hard-codes `"TopRep"` instead of reading `R.string.app_name`; a string resource rename will break this test for no behavioral reason. Suggested fix: read `R.string.app_name`.
- **N6 [Optional]** `docs/plans/foundation.md:102` — plan asks to document the pinned compile/target SDK and JDK 17 choice at scaffold time; no doc note is included in this change. Suggested fix: record the pinned compile/target SDK and JDK 17 rationale in docs.
