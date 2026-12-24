# Foundation RLS and sync verification (Task #13)

Scope: Supabase migrations in `supabase/migrations/` for the three synced
aggregate tables, owner-only RLS, the `sync_apply` RPC, and the
`exercise-media` storage bucket.

Status: project linked (`devleqglmwmucuyoomfj`) and migrations
`20261223000001`–`20261223000003` are recorded as applied remotely
(`supabase migration list --remote`). The first live call exposed a runtime
ambiguity in `sync_apply` (SQLSTATE 42702); forward migration
`20261223000004_fix_sync_apply_ambiguity.sql` is authored and **pending
`supabase db push --remote`**. The two-user isolation and LWW checks below
have still **not** been executed successfully; run them after applying 0004
and record the command output and results in the evidence table.

## Migration files

| File | Contents |
|------|----------|
| `supabase/migrations/20261223000001_foundation_schema.sql` | `custom_exercises`, `routines`, `sessions` tables; `(user_id, id)` primary keys; `(user_id, updated_at)` pull indexes; RLS enabled; owner-only select policies; all table privileges revoked from `public`/`anon`/`authenticated` then `select` granted to `authenticated` |
| `supabase/migrations/20261223000002_sync_apply.sql` | `public.sync_apply(p_kind, p_id, p_data, p_schema_version, p_updated_at, p_deleted_at, p_updated_by)` security-definer RPC: requires `auth.uid()`, allow-lists the three aggregate kinds, derives ownership from `auth.uid()`, applies the `(updated_at, updated_by)` LWW comparator, and returns the canonical row. Applied remotely, but fails at runtime with 42702 because `RETURNS TABLE` output variables collide with table columns |
| `supabase/migrations/20261223000003_storage_bucket.sql` | `exercise-media` public bucket and public-read `storage.objects` select policy; no write policies, so only `service_role`/dashboard can write |
| `supabase/migrations/20261223000004_fix_sync_apply_ambiguity.sql` | Forward `create or replace function public.sync_apply(...)` adding `#variable_conflict use_column` so `INSERT ... ON CONFLICT` / `RETURNING` column references resolve to table columns while `INTO` targets assign output variables; same signature, ownership, allow-list, and LWW comparator |

## Static checks

- `npm run check:secrets` — see evidence table.
- No service-role key, JWT secret, project ref, or other secret is committed;
  `local.properties`, `.env*`, and `supabase/.temp/` stay gitignored.

## Human prerequisites (blocked until done)

1. ~~Create the free Supabase project and record the project ref.~~ Done:
   `devleqglmwmucuyoomfj`.
2. ~~Put the Supabase URL and anon key in gitignored local config
   (`local.properties`/env) — never in tracked files; keep access tokens and
   any service-role key in env/secrets only.~~ Done locally (`.env` is
   gitignored and untracked).
3. ~~Link the CLI: `supabase link --project-ref <ref>`.~~ Done.
4. Review the new forward migration (`20261223000004`) and apply it:
   `supabase db push --remote`. (`0001`–`0003` are already applied.)
5. Run the isolation checks below against the linked project and record
   evidence.

## Two-user isolation and sync protocol checks

### Setup

Create two test auth users (for example in the Supabase Dashboard or via the
Admin API) and optionally one service-role upload to the `exercise-media`
bucket. Substitute their UUIDs for `USER_A` and `USER_B` below and run the
snippets in a SQL session as the database owner (psql / SQL Editor). Each
transaction sets `request.jwt.claims` and switches to the `authenticated` role
so `auth.uid()` resolves to the simulated user, then rolls back. Use psql with
`ON_ERROR_STOP` off (its default), or run each expected-error statement on its
own, so the deliberate errors below are observed without aborting the rest.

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

| Check | Command / SQL | Result | Date |
|-------|---------------|--------|------|
| Static secret scan | `npm run check:secrets` | pass — `gitleaks dir . --redact --no-banner`: `no leaks found` | 2026-12-23 |
| Task checks | `npm run check:task` | pass — floor clean, secrets clean, types/lint/tests build successful, changed-line coverage 97.1%, sync branches 97.6% | 2026-12-23 |
| Link project | `supabase migration list --remote` | pass — linked `devleqglmwmucuyoomfj` (TopRep); `20261223000001`–`20261223000003` recorded as applied remotely | 2026-12-23 |
| Remote function lint (before fix) | `supabase db lint --remote --schema public --level error` | fail as expected — `public.sync_apply`: `column reference "user_id" is ambiguous` (SQLSTATE 42702) | 2026-12-23 |
| Apply fix migration | `supabase db push --remote` | **pending — run after commit; stops before push if DB password prompt appears** | — |
| A/B table isolation (select/insert/update/delete) | isolation script above | **not run — no local/hosted Supabase available** | — |
| A/B `sync_apply` ownership + kind allow-list | isolation script above | **not run — no local/hosted Supabase available** | — |
| LWW accept/reject/tie/tombstone checks | L1–L5 above | **not run — no local/hosted Supabase available** | — |
| Storage bucket public-read + write restriction | S1–S3 above | **not run — no local/hosted Supabase available** | — |
| No service-role key or secret committed | `npm run check:secrets` | pass — `no leaks found` | 2026-12-23 |
