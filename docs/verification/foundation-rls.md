# Foundation RLS and sync verification (Task #13)

Scope: Supabase migrations in `supabase/migrations/` for the three synced
aggregate tables, owner-only RLS, the `sync_apply` RPC, and the
`exercise-media` storage bucket.

Status: **verified against the linked project `devleqglmwmucuyoomfj` (TopRep)
on 2026-12-23.** Migrations `20261223000001`–`20261223000004` are recorded as
applied remotely (`supabase migration list --remote`), and
`supabase db lint --remote --schema public --level error` reports
`No schema errors found` after the `20261223000004` ambiguity fix. The two-user
isolation, allowance-list, unauthenticated/anon, LWW, and storage checks below
were executed through `supabase db query --remote --yes --file <script>` in
rolled-back transactions; results are recorded in the evidence table. Test
users and probe rows were created only inside those transactions and verified
absent afterwards. Remaining gap: an actual Storage API upload and public URL
fetch were not exercised because no service-role key is available locally;
storage policy behavior was verified at the SQL level instead.

## Migration files

| File | Contents |
|------|----------|
| `supabase/migrations/20261223000001_foundation_schema.sql` | `custom_exercises`, `routines`, `sessions` tables; `(user_id, id)` primary keys; `(user_id, updated_at)` pull indexes; RLS enabled; owner-only select policies; all table privileges revoked from `public`/`anon`/`authenticated` then `select` granted to `authenticated` |
| `supabase/migrations/20261223000002_sync_apply.sql` | `public.sync_apply(p_kind, p_id, p_data, p_schema_version, p_updated_at, p_deleted_at, p_updated_by)` security-definer RPC: requires `auth.uid()`, allow-lists the three aggregate kinds, derives ownership from `auth.uid()`, applies the `(updated_at, updated_by)` LWW comparator, and returns the canonical row. Applied remotely, but fails at runtime with 42702 because `RETURNS TABLE` output variables collide with table columns |
| `supabase/migrations/20261223000003_storage_bucket.sql` | `exercise-media` public bucket and public-read `storage.objects` select policy; no write policies, so only `service_role`/dashboard can write |
| `supabase/migrations/20261223000004_fix_sync_apply_ambiguity.sql` | Forward `create or replace function public.sync_apply(...)` adding `#variable_conflict use_column` so `INSERT ... ON CONFLICT` / `RETURNING` column references resolve to table columns while `INTO` targets assign output variables; same signature, ownership, allow-list, and LWW comparator. Applied remotely; remote lint is clean and `sync_apply` calls succeed |

## Static checks

- `npm run check:secrets` / `npm run check:task` — see evidence table. Note
  (historical, 2026-12-23): at verification time the local gitignored `.env`
  held `SUPABASE_URL`/`SUPABASE_ANON_KEY`; the build now reads
  `SUPABASE_PUBLISHABLE_KEY` (see `README.md` "Local configuration"). The
  `.env` file is never committed, and `.gitleaks.toml` allowlists only that
  local `.env` path while tracked files remain scanned (proven by
  `scripts/check-secrets-fixture.mjs`).
- No service-role key, JWT secret, or other secret is committed; the project
  ref is recorded in this document per the setup prerequisite. `local.properties`,
  `.env*`, and `supabase/.temp/` stay gitignored.

## Human prerequisites (completed)

1. ~~Create the free Supabase project and record the project ref.~~ Done:
   `devleqglmwmucuyoomfj`.
2. ~~Put the Supabase URL and anon key in gitignored local config
   (`local.properties`/env) — never in tracked files; keep access tokens and
   any service-role key in env/secrets only.~~ Done locally (`.env` is
   gitignored and untracked; note (historical, 2026-12-23): the key called the
   anon key is the publishable key the build now reads as
   `SUPABASE_PUBLISHABLE_KEY` — see `README.md` "Local configuration"; anon key
   redacted in reports).
3. ~~Link the CLI: `supabase link --project-ref <ref>`.~~ Done.
4. ~~Review the forward migration (`20261223000004`) and apply it.~~ Human
   approved and applied all four migrations (`supabase migration list --remote`
   confirms `0001`–`0004` on the remote project).
5. ~~Run the isolation checks below against the linked project and record
   evidence.~~ Done via `supabase db query --remote --yes --file` (see
   Evidence).

## Two-user isolation and sync protocol checks

The checks below are committed as runnable SQL scripts under
`docs/verification/sql/`. They were executed with:

```bash
supabase db query --remote --yes --file docs/verification/sql/<script>.sql
```

Each script starts with `begin;` and ends with `rollback;`, so test auth users
(`...00a1`, `...00b1`, emails `task13-*@example.invalid`) and probe rows are
created only inside the transaction and leave no persistent data. Each sets
`request.jwt.claims` and switches to the `authenticated` role so `auth.uid()`
resolves to the simulated user, and wraps every expected error in a PL/pgSQL
exception block that captures `sqlstate` and `sqlerrm` so checks run
independently and the script fails if an expected error is not raised.

- `docs/verification/sql/isolation.sql` — user A pushes and reads all three
  aggregate kinds; user B sees zero rows before pushing, cannot write tables
  directly, and can push the same ids only into its own `user_id` rows; owner
  view shows separate A and B rows.
- `docs/verification/sql/direct_writes.sql` — direct insert/update/delete on
  `custom_exercises` and insert on `routines`/`sessions` fail with `42501`, RLS
  is enabled on all three tables, and only `authenticated` has `SELECT`.
- `docs/verification/sql/expected_errors.sql` — kind allow-list, positive
  `schema_version`, required inputs, unauthenticated `auth.uid()`, and anon
  `sync_apply`/select rejections.
- `docs/verification/sql/lww.sql` — LWW newer/older/tie/device-id tie-break and
  tombstone checks across all three aggregate kinds.
- `docs/verification/sql/storage.sql` — public `exercise-media` bucket, anon and
  authenticated insert denial, service-role insert, and public read.

## Evidence

All remote checks were run on 2026-12-23 against linked project
`devleqglmwmucuyoomfj` (TopRep) with `supabase db query --remote --yes --file
<script>`, each script wrapped in `begin; ... rollback;`. Test users were
inserted inside the transaction only (emails `task13-*@example.invalid`) and
verified absent afterwards.

| Check | Command / SQL | Result | Date |
|-------|---------------|--------|------|
| Migration state | `supabase migration list --remote` | pass — `20261223000001`–`20261223000004` all recorded on remote | 2026-12-23 |
| Remote lint after 0004 | `supabase db lint --remote --schema public --level error` | pass — `No schema errors found` (`{"results":[]}`) | 2026-12-23 |
| Pre-fix lint (repro) | `supabase db lint --remote --schema public --level error` (before 0004) | failed with `column reference "user_id" is ambiguous` (SQLSTATE 42702) on `public.sync_apply`; fixed by 0004 | 2026-12-23 |
| A/B `sync_apply` pushes (all three kinds) | `isolation.sql` | pass — A's canonical rows for `custom_exercises`, `routines`, `sessions` have `user_id = ...a1`, `schema_version = 1`, `updated_at = 2026-12-23T10:00:00Z`, `updated_by = ...d1`; A sees 1 row per table | 2026-12-23 |
| A/B table select isolation | `isolation.sql` | pass — B before push sees 0 rows in all three tables and 0 rows for `user_id = A` / A's ids; A's owner view shows A rows unchanged | 2026-12-23 |
| A/B `sync_apply` ownership | `isolation.sql` | pass — B pushes same ids at `11:00:00Z` passing A's device id `...d1`; returned canonical rows have `user_id = ...b1`; owner view has 2 rows per id (A unchanged at `10:00:00Z`, B at `11:00:00Z`); B still sees only its own 1 row per table and 0 rows for `user_id = A` | 2026-12-23 |
| Direct table writes revoked | `direct_writes.sql` | pass — B `INSERT`/`UPDATE`/`DELETE` on `custom_exercises` and `INSERT` on `routines`/`sessions` all fail `42501 permission denied for table <name>`; `rls_enabled` is `true` on all three tables; `role_table_grants` shows only `authenticated SELECT` (anon none) | 2026-12-23 |
| Kind allow-list + input validation | `expected_errors.sql` | pass — `users` kind → `22023 unsupported aggregate kind: users`; `schema_version = 0` → `22023 schema_version must be positive`; `p_id = null` → `22004 sync_apply requires ...`; all rejected | 2026-12-23 |
| Unauthenticated / anon | `expected_errors.sql` | pass — authenticated role with empty claims (`auth.uid() is null`) → `42501 sync_apply requires an authenticated user`; anon `sync_apply` → `42501 permission denied for function sync_apply`; anon select → `42501 permission denied for table custom_exercises`; anon has no table privileges and authenticated only `SELECT` | 2026-12-23 |
| LWW accept/reject | `lww.sql` | pass — T10 d1 init; newer T12 d2 accepted (`A v2`, `updated_by ...d2`); older T10 d1 rejected returning canonical `A v2`; routines/sessions newer accepted and older rejected likewise | 2026-12-23 |
| LWW exact tie + device-id tie | `lww.sql` | pass — exact `(T12, d2)` tie returns canonical `A v2` unchanged; same timestamp `d3 > d2` accepted (`A d3`, `updated_by ...d3`), then `d1` rejected leaving `A d3` | 2026-12-23 |
| LWW tombstone | `lww.sql` | pass — newer tombstone `(T13, d3)` stores `deleted_at = 2026-12-23T13:00:00Z`; older live update `(T12:30, d3)` cannot resurrect; returned canonical row keeps `deleted_at = T13` and `data = A d3` | 2026-12-23 |
| Storage bucket public-read + write restriction (SQL) | `storage.sql` | pass at DB layer — bucket `exercise-media` exists with `public = true`; only policy is `exercise_media_public_read` (`SELECT` for anon/authenticated, `bucket_id = 'exercise-media'`); `service_role` insert succeeded; anon select saw the probe row through the policy; anon and authenticated `INSERT` both fail `42501 new row violates row-level security policy for table "objects"` | 2026-12-23 |
| Storage API upload + public HTTP URL | n/a (requires service-role key) | **skipped** — local `.env` at the time had only `SUPABASE_URL` and `SUPABASE_ANON_KEY` (historical; the build now reads `SUPABASE_PUBLISHABLE_KEY`); no service-role key/credentials available, so no real file upload or `/storage/v1/object/public/exercise-media/...` fetch was executed | 2026-12-23 |
| Post-run cleanup | read-only `supabase db query --remote` | pass — `test_users = 0`, `custom_rows = 0`, `routine_rows = 0`, `session_rows = 0`, `storage_probe_rows = 0` (all transactions rolled back) | 2026-12-23 |
| Task checks | `npm run check:task` | pass — floor clean, secrets clean (historical run before the path-scoped `.env` allowlist; untracked `.env` was moved aside for that scan), types/lint/tests build successful, changed-line coverage 97.1%, sync branches 97.6% | 2026-12-23 |
| No service-role key or secret committed | `npm run check:secrets` | pass — `no leaks found` (historical run with local `.env` moved aside before the path-scoped allowlist; current config allowlists only the root local `.env`, so it scans without moving the file); `.env` untracked and gitignored (not committed) | 2026-12-23 |
