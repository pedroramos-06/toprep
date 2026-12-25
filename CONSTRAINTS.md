# Constraints

Last reviewed: 2026-12-23 by @pedro

TopRep is pre-implementation (specs only). Checks that need Kotlin code are wired and fail closed when sources appear without a Gradle wrapper; while there are no Kotlin/Java sources they report "deferred until scaffold" and exit 0.

## Floor (always enforced, no setup required)

- No new suppression comments: `@file:Suppress`, `@Suppress`, `//noinspection`, `// ktlint-disable`, `@ts-ignore`, `eslint-disable`, `# noqa`, `# type: ignore`, `istanbul ignore`, `nosemgrep`, `gitleaks:allow`, `Stryker disable`
- No unimplemented stubs: `TODO()`, `NotImplementedError`, `throw new Error("Not implemented")`, empty `catch {}`
- No skipped or deleted tests without a reason in the commit message: `@Ignore`, `.skip`, deleted test files, removed assertions
- No secrets in source
- This file does not get weakened to make a change pass

Checked by: `npm run check:floor` (`node scripts/floor-guard.mjs`, diff-scoped against `origin/main`, else `main`/`master`; override with `--base <ref>`). Runs on every commit via the pre-commit hook, and in CI. Why: an agent that hits a red check takes the cheapest road to green; blocking these five moves catches it without stalling on the whole repo.

## Enforced with numbers

| Dimension | Rule | Why this number | Checked by | Runs at |
|-----------|------|-----------------|-----------|---------|
| Secrets | Zero secrets in source; matches are redacted | SPEC-foundation "Never" list bans keystores, service-role keys, and OAuth secrets; any hit is a leak | `npm run check:secrets` (`gitleaks dir . --redact --no-banner`) | every commit (pre-commit), CI |
| Security: code | Zero Semgrep ERROR/HIGH/CRITICAL findings; scanner errors fail | High and above are actionable; lower findings are mostly noise at this stage | `npm run check:security` (`semgrep scan --config p/default --strict --json . > semgrep-results.json && node scripts/quality-gate.mjs semgrep semgrep-results.json`) | review, CI |
| Security: dependencies | Zero CVSS ≥ 7.0 (high/critical) vulnerabilities | Below high is mostly noise; OSV is an external database, not our own tests | `npm run check:deps` (`osv-scanner scan source -r . --allow-no-lockfiles --format json` + `scripts/check-deps.mjs`) | review, CI |
| Types | Zero Kotlin compile errors | The compiler is ground truth; type errors block every downstream signal | `npm run check:types` (`./gradlew :domain:compileKotlin :app:compileDebugKotlin`; deferred until Kotlin sources exist) | every commit after scaffold (pre-commit), CI |
| Lint | Zero ktlint errors via Spotless | Shared style keeps agent diffs reviewable; auto-fix exists | `npm run check:lint` (`./gradlew spotlessCheck`; deferred until Kotlin sources exist) | every commit after scaffold (pre-commit), CI |
| Coverage: changed lines | ≥ 80% of changed executable lines in `app/` and `domain/` covered | High enough to force a test, low enough to allow config and plumbing lines | `npm run check:coverage` (JaCoCo XML/lcov ∩ git diff; deferred until Kotlin sources exist) | task end, CI |
| Coverage: sync branch | ≥ 95% branch coverage in `domain/sync` | SPEC-foundation target: the sync protocol is the formal-verification target with decision-table tests; a missed branch is a convergence bug | `npm run check:coverage` (same report) | task end, CI |
| Coverage: data branch | ≥ 80% of changed-line branches in `app/.../data/{local,remote,sync}` covered | Data/session branches carry auth and sync failure modes; uncovered branches hide untested error paths | `npm run check:coverage` (same report) | task end, CI |

Enforcement posture: floor, secrets, and security block immediately. Changed-line branch coverage in `data/{local,remote,sync}` blocks immediately; other coverage warns until 2027-01-06 and for 14 days after the first Kotlin source commit (whichever is later), then blocks; types and lint warn for their first 14 days after the first Kotlin source commit, then block. The warning windows are encoded in `scripts/check-coverage.mjs` and `scripts/check-android.mjs`.

Dropped for now: Performance (Lighthouse) and Accessibility (axe-core) — both need a running URL and TopRep has no runnable app yet; revisit at the first runnable slice. Architecture boundaries were not selected; the spec rule that `:domain` has no Android imports stays a spec boundary until promoted.

## Measured, not yet enforced

| Metric | Today | Direction |
|--------|-------|-----------|
| Project coverage | no Kotlin sources or tests yet (not measurable) | must not fall once scaffolded; first measured value becomes the ratchet floor |
| Dependency manifests | 0 (no Gradle build or version catalog yet) | must not introduce a high/critical vulnerability |
| Android Lint (`lintDebug`) | no Gradle build yet (not measurable) | zero errors once scaffold exists |
| Sync branch coverage | no `:domain` module yet (not measurable) | ≥ 95% once `domain/sync` exists (enforced row above) |

## Exceptions

| ID | Rule | Path | Reason | Owner | Expires |
|----|------|------|--------|-------|---------|
| — | no active exceptions | — | — | — | — |

Exceptions need an owner and an expiry date within 90 days. The floor guard flags any new `W`/`E` row in this table so it gets discussed in review, not slipped in.

## Lifecycle placement

| Phase | Command | What runs | Budget |
|-------|---------|-----------|--------|
| BUILD | `npm run check:fast` | floor guard (diff-scoped), gitleaks, types, lint | under 5s |
| VERIFY | `npm run check:task` | fast + JVM unit tests + changed-line/sync coverage + blocking data-branch coverage (`check:coverage`) | under 90s |
| REVIEW / CI | `npm run check:full` | task + Android Lint + Semgrep + osv-scanner | minutes |

## Wiring

- Agent post-edit hook: removed in the OpenCode V2 harness — blocking checks run on the finished tree at commit time via `.githooks/pre-commit`; agents may also run the commands manually while working.
- Git hooks: `.githooks/pre-commit` runs `check:fast`; `.githooks/pre-push` runs `check:task`. Run `npm run hooks:install` once per clone (`git config core.hooksPath .githooks`).
- CI: `.github/workflows/constraints.yml` runs each gate as a separate parallel job (floor guard, secrets, types, format lint, tests, coverage, Android Lint, Semgrep, dependency scan) on every pull request and push to `main`, calling the individual check scripts rather than the local composite commands (tools pinned to the versions tested locally).
- Hooks are bypassable with `--no-verify`; CI is the backstop.
