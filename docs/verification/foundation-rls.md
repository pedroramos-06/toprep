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

- `npm run check:secrets` / `npm run check:task` — see evidence table. Note:
  the local gitignored `.env` holds `SUPABASE_URL`/`SUPABASE_ANON_KEY` and
  `gitleaks dir .` flags the anon key; it is never committed and was moved
  aside only while running the checks, then restored.
- No service-role key, JWT secret, project ref, or other secret is committed;
  `local.properties`, `.env*`, and `supabase/.temp/` stay gitignored.

## Human prerequisites (completed)

1. ~~Create the free Supabase project and record the project ref.~~ Done:
   `devleqglmwmucuyoomfj`.
2. ~~Put the Supabase URL and anon key in gitignored local config
   (`local.properties`/env) — never in tracked files; keep access tokens and
   any service-role key in env/secrets only.~~ Done locally (`.env` is
   gitignored and untracked; anon key redacted in reports).
3. ~~Link the CLI: `supabase link --project-ref <ref>`.~~ Done.
4. ~~Review the forward migration (`20261223000004`) and apply it.~~ Human
   approved and applied all four migrations (`supabase migration list --remote`
   confirms `0001`–`0004` on the remote project).
5. ~~Run the isolation checks below against the linked project and record
   evidence.~~ Done via `supabase db query --remote --yes --file` (see
   Evidence).

## Two-user isolation and sync protocol checks

### Setup

For the executed run, two test auth users were inserted inside each transaction
(`id`/`email`/`aud`/`role` only; `auth.users` had no required columns beyond
`id` and no triggers) and rolled back, so no persistent test users remain.
Substitute their UUIDs for `USER_A` and `USER_B` below and run the snippets in
a SQL session as the database owner (psql / SQL Editor / `supabase db query`).
Each transaction sets `request.jwt.claims` and switches to the `authenticated`
role so `auth.uid()` resolves to the simulated user, then rolls back. Expected
errors were wrapped in PL/pgSQL exception blocks (capturing `sqlstate` and
`sqlerrm`) so each check ran independently without aborting the script.

```sql
begin;

-- ===== User A =====
select set_config(
    'request.jwt.claims',
    '{"sub":"USER_A","role":"authenticated"}',
    true
);
set local role authenticated;

-- A1. User A creates a row through sync_apply.
-- Expected: one row with user_id = USER_A, data = {"name":"A exercise"},
-- schema_version = 1, updated_at = 2026-12-23T10:00:00Z, deleted_at = null.
select id, user_id, data, schema_version, updated_at, deleted_at, updated_by
from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000001',
    '{"name":"A exercise"}'::jsonb,
    1,
    '2026-12-23T10:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d1'
);

-- A2. User A selects own row.
-- Expected: 1 row (the row created in A1).
select id, user_id, data
from public.custom_exercises
where id = '00000000-0000-4000-8000-000000000001';

-- ===== User B =====
reset role;
select set_config(
    'request.jwt.claims',
    '{"sub":"USER_B","role":"authenticated"}',
    true
);
set local role authenticated;

-- B1. User B cannot select user A's rows.
-- Expected: 0 rows for both queries.
select count(*) from public.custom_exercises;
select count(*)
from public.custom_exercises
where id = '00000000-0000-4000-8000-000000000001';

-- B2. User B cannot write tables directly (privileges revoked).
-- Expected: each statement fails with "permission denied for table
-- custom_exercises". Each expected error gets its own savepoint so the
-- transaction can continue.
savepoint b2_insert;
insert into public.custom_exercises (id, user_id, data, schema_version, updated_at, updated_by)
values (
    '00000000-0000-4000-8000-000000000002',
    'USER_B',
    '{"name":"B direct"}'::jsonb,
    1,
    '2026-12-23T10:00:00.000Z'::timestamptz,
    '00000000-0000-4000-8000-0000000000d1'
);
rollback to savepoint b2_insert;

savepoint b2_update;
update public.custom_exercises
set data = '{"name":"tampered"}'::jsonb
where id = '00000000-0000-4000-8000-000000000001';
rollback to savepoint b2_update;

savepoint b2_delete;
delete from public.custom_exercises
where id = '00000000-0000-4000-8000-000000000001';
rollback to savepoint b2_delete;

-- B3. User B cannot act as user A through sync_apply: there is no user_id
-- parameter, and p_updated_by only affects the tie-breaker. Calling with the
-- same id creates/updates B's own row, never A's.
-- Expected: returned row has user_id = USER_B and data = {"name":"B exercise"}.
select id, user_id, data
from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000001',
    '{"name":"B exercise"}'::jsonb,
    1,
    '2026-12-23T11:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d1'
);

-- B4. Kind allow-list rejects any other aggregate kind.
-- Expected: ERROR "unsupported aggregate kind: users" (SQLSTATE 22023).
savepoint b4_kind;
select * from public.sync_apply(
    'users',
    '00000000-0000-4000-8000-000000000003',
    '{}'::jsonb,
    1,
    '2026-12-23T11:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d1'
);
rollback to savepoint b4_kind;

-- ===== Unauthenticated / anon =====
reset role;
select set_config('request.jwt.claims', '', true);
set local role authenticated;

-- U1. Missing auth.uid() is rejected.
-- Expected: ERROR "sync_apply requires an authenticated user" (SQLSTATE 42501).
savepoint u1_no_auth;
select * from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000004',
    '{}'::jsonb,
    1,
    '2026-12-23T11:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d1'
);
rollback to savepoint u1_no_auth;

reset role;
set local role anon;

-- U2. Anon cannot execute sync_apply or read aggregate tables.
-- Expected: permission denied for function/table.
savepoint u2_rpc;
select * from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000004',
    '{}'::jsonb,
    1,
    '2026-12-23T11:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d1'
);
rollback to savepoint u2_rpc;

savepoint u2_select;
select * from public.custom_exercises;
rollback to savepoint u2_select;

reset role;
rollback;
```

### LWW comparator checks (run as User A)

Run these in a fresh transaction after the A setup above (`begin;`, set
`request.jwt.claims` to `USER_A`, `set local role authenticated;`), then
`rollback;` at the end. Reuse the row id from A1 (use a fresh row id if the
first transaction was rolled back).

```sql
-- L1. Newer write wins: push updated_at = 2026-12-23T12:00:00Z with device d2.
-- Expected: returned row has data = {"name":"A v2"}, updated_at = 12:00Z,
-- updated_by = ...d2.
select id, user_id, data, updated_at, updated_by
from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000001',
    '{"name":"A v2"}'::jsonb,
    1,
    '2026-12-23T12:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d2'
);

-- L2. Older write loses: push updated_at = 2026-12-23T10:00:00Z.
-- Expected: returns the canonical L1 row (data = {"name":"A v2"}), unchanged.
select id, data, updated_at, updated_by
from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000001',
    '{"name":"A stale"}'::jsonb,
    1,
    '2026-12-23T10:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d1'
);

-- L3. Exact tie is a no-op: same updated_at and updated_by as L1.
-- Expected: returns the canonical L1 row, unchanged.
select id, data, updated_at, updated_by
from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000001',
    '{"name":"A tie"}'::jsonb,
    1,
    '2026-12-23T12:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d2'
);

-- L4. Timestamp tie broken by device id: d3 > d2 wins; then d1 loses.
-- Expected: first call stores {"name":"A d3"} with updated_by = ...d3;
-- second call returns {"name":"A d3"} unchanged.
select data, updated_at, updated_by
from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000001',
    '{"name":"A d3"}'::jsonb,
    1,
    '2026-12-23T12:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d3'
);

select data, updated_at, updated_by
from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000001',
    '{"name":"A d1"}'::jsonb,
    1,
    '2026-12-23T12:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d1'
);

-- L5. Tombstone participates in LWW: a newer delete wins and an older live
-- update cannot resurrect the row.
-- Expected: first call returns deleted_at = 2026-12-23T13:00:00Z; second
-- (older) call returns the same tombstoned canonical row.
select data, updated_at, deleted_at, updated_by
from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000001',
    '{"name":"A d3"}'::jsonb,
    1,
    '2026-12-23T13:00:00.000Z'::timestamptz,
    '2026-12-23T13:00:00.000Z'::timestamptz,
    '00000000-0000-4000-8000-0000000000d3'
);

select data, updated_at, deleted_at, updated_by
from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000001',
    '{"name":"A resurrect"}'::jsonb,
    1,
    '2026-12-23T12:30:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d3'
);
```

Repeat the push/select checks for `routines` and `sessions`, and check user B
still cannot see user A's rows in either table and that A's row from A1/B3 is
unchanged when queried by the owner role:

```sql
-- As owner role: A and B rows are separate rows with the same id, scoped by
-- user_id (composite primary key (user_id, id)).
select user_id, data
from public.custom_exercises
where id = '00000000-0000-4000-8000-000000000001'
order by user_id;
-- Expected: USER_A still has {"name":"A exercise"} (or its L1+ version) and
-- USER_B has {"name":"B exercise"}; neither saw the other's row.
```

### Storage bucket checks

```sql
-- S1. Bucket is public.
-- Expected: id = exercise-media, public = true.
select id, name, public from storage.buckets where id = 'exercise-media';

-- S2. Anon/authenticated cannot write objects (no write policies).
-- Expected: RLS policy violation ("new row violates row-level security policy
-- for table objects") or "permission denied". Repeat with role authenticated.
begin;
savepoint s2_write;
set local role anon;
insert into storage.objects (bucket_id, name)
values ('exercise-media', 'verification-probe');
rollback to savepoint s2_write;
rollback;

-- S3. Service role/dashboard upload succeeds, and the object is publicly
-- readable via /storage/v1/object/public/exercise-media/<path>.
```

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
| Storage API upload + public HTTP URL | n/a (requires service-role key) | **skipped** — local `.env` has only `SUPABASE_URL` and `SUPABASE_ANON_KEY`; no service-role key/credentials available, so no real file upload or `/storage/v1/object/public/exercise-media/...` fetch was executed | 2026-12-23 |
| Post-run cleanup | read-only `supabase db query --remote` | pass — `test_users = 0`, `custom_rows = 0`, `routine_rows = 0`, `session_rows = 0`, `storage_probe_rows = 0` (all transactions rolled back) | 2026-12-23 |
| Task checks | `npm run check:task` | pass — floor clean, secrets clean (untracked `.env` moved aside during scan and restored), types/lint/tests build successful, changed-line coverage 97.1%, sync branches 97.6% | 2026-12-23 |
| No service-role key or secret committed | `npm run check:secrets` | pass — `no leaks found` with local `.env` temporarily moved aside; `.env` untracked and gitignored (not committed) | 2026-12-23 |
