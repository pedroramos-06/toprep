# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Primary users are people who lift weights in a gym and log sets on their phone during a workout; they want guidance on what to lift next, not just a record of what they already lifted. The founder is the first daily user; the three-month target is ~20–50 real users logging a couple of sessions a week. (Inferred from `docs/intent/gym-app.md`; no interview round was available in this headless run.)

## Product Purpose

TopRep is a native Android gym app that logs lifts, builds routines from exercises, tracks PRs and progression, suggests next targets through a double-progression coach, and turns each session into a shareable summary card. It exists so lifters can own their logging and progression instead of settling for apps that leave "what next?" to the user. Success means retention over downloads: the founder replaces their current logging app, real users log multiple sessions weekly, and share cards go out. (Inferred from `docs/intent/gym-app.md` and `README.md`.)

## Positioning

Beyond a ledger: TopRep tells the lifter what to lift next and why (double-progression coach with visible reasons, editable targets, deload suggestion after repeated misses), while keeping every write offline-first on the phone. PRs (Heaviest Weight, Best Set Volume) and progression charts are computed from logged working sets; session summaries can be shared as an image through the Android share sheet. There is no in-app social network. (Inferred from `docs/intent/gym-app.md` and `spec/`.)

## Operating Context

Used on a phone in a gym, usually between sets, often one-handed, in bright fluorescent or dim lighting, and frequently without a reliable connection; offline logging is a first-class path. Workflows: sign in with Google, browse or pick exercises, build or follow a routine, log sets with coach targets pre-filled, finish a session to see a summary (PRs, deltas, next targets), share the summary card, and review per-exercise PRs and charts. Environment: native Android only (minSdk 26), Kotlin + Jetpack Compose + Material 3, kg only, Supabase backend with Room as the local source of truth. (Inferred from `docs/intent/gym-app.md`, `spec/capability-map.md`, and `spec/SPEC-foundation.md`.)

## Capabilities and Constraints

V1 in scope: Google Sign-In via Supabase Auth, cloud sync, offline logging; built-in exercise library plus custom exercises; routines (ordered exercises with sets, rep ranges, increments); session logging with pre-filled coach targets and fast set completion; double-progression coach with ladders keyed by exercise + rep range, visible reasons, editable/overridable targets, and deload after repeated misses; PRs (Heaviest Weight, Best Set Volume, warm-ups excluded, estimated 1RM as the chart metric); end-of-session summary with PRs, deltas, next targets, and a shareable 1080×1350 PNG through the Android share sheet.

Out of scope for v1: iOS/web, in-app social feed or crew challenges, guided programs, RPE/autoregulation, AI coaching, gym equipment profiles or plate calculator, bodyweight/duration coach logic (loggable only), rest timer, scheduling, body measurements, background realtime sync, analytics/crash-reporting SDKs, push notifications, Play Store publishing automation, golden screenshots, and baseline profiles.

Durable constraints: solo developer, part-time, zero budget — no paid services; signed APK via GitHub Releases unless the $25 Play Store fee is ever paid; no `material-icons-extended` and no third-party UI kit; one open icon family as vector drawables and one bundled OFL font; Material 3 plus a small in-house design-system layer; user-facing strings in resources; no secrets in the app. (Inferred from `docs/intent/gym-app.md`, `spec/capability-map.md`, `spec/SPEC-foundation.md`, and `spec/SPEC-session-share.md`.)

## Brand Commitments

Name: TopRep (provisional; application id `app.toprep`). Tagline: "Hit the top. Add the weight." The visual direction ("Meet attempt board"), palette, and Archivo typeface are recorded in `DESIGN.md` and approved (2026-12-23); no logo or app icon asset exists yet. (Name, id, and tagline confirmed in `README.md`, `docs/intent/gym-app.md`, and `spec/capability-map.md`; absence of logo/icon assets confirmed in the repo; visual direction approved from the impeccable direction round.)

## Evidence on Hand

Approved product intent and module specs under `docs/intent/` and `spec/`; Gradle scaffold for `:app` and `:domain`; no real users, testimonials, screenshots, logo, or media assets yet. Library media will be openly licensed or original placeholders; no fabricated user counts or media. (Repo state confirmed; the user-count numbers are launch targets, not current traction.)

## Product Principles

1. Answer "what next?" at the moment of logging — coach targets and reasons are pre-filled and visible, never buried.
2. Fast and legible in the gym — quick set completion, glanceable numbers, works offline, and survives process death.
3. Trustworthy progress — PRs, charts, and coach decisions derive from logged working sets through pure, tested rules; kg only.
4. Familiar native Android — standard Material 3 structure and interaction; the brand expresses through theming, not invented controls.
5. Share-worthy, not social — a polished summary card celebrates real work without personal identifiers or an in-app feed.
(Inferred principles derived from the confirmed scope and constraints; no interview round was available.)

## Accessibility & Inclusion

Accessibility follows `DESIGN.md`: WCAG AA contrast, 48×48dp touch targets with 8dp spacing, system font scale to 200%, explicit labels and content descriptions for TalkBack, and state/PR/verdict signals carried by text or icons rather than color or animation alone. `spec/SPEC-session-share.md` additionally requires the summary screen to be navigable with TalkBack and dynamic type, explicit button labels, and a descriptive content description for the share preview; PR celebration must not rely on color or animation alone.
