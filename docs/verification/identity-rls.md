# Identity RLS and account deletion verification (Task #48)

Scope: identity-specific verification of the foundation RLS/isolation
contract for the three synced aggregate tables (`custom_exercises`,
`routines`, `sessions`), the `sync_apply` RPC, and the hosted
`delete-account` Edge Function, satisfying `SPEC-identity.md` success criterion
7 (no cross-user read or write path) and supporting criterion 6 (server-side
deletion and invalid-JWT rejection).

Status: **verified against the linked project `devleqglmwmucuyoomfj` (TopRep,
production) on 2026-12-26.** All remote migrations through
`20261225000001_service_role_aggregate_grants.sql` are applied
(`supabase migration list --remote` matches local). The deployed Edge Function
`delete-account` is present and `ACTIVE` with `verify_jwt = true` (exercised
as deployed; not redeployed by this task). No test users, probe rows, storage
objects, artifacts, or secrets remain.

## Local/backend surface covered

| File | Role in this verification |
|------|---------------------------|
| `supabase/migrations/20261223000001_foundation_schema.sql` | `(user_id, id)` primary keys, RLS enabled, owner-only select policies, direct table privileges revoked from `anon`/`authenticated` except `authenticated SELECT` |
| `supabase/migrations/20261223000002_sync_apply.sql` + `20261223000004_fix_sync_apply_ambiguity.sql` | Security-definer `sync_apply` derives ownership from `auth.uid()`; no user-id parameter; kind allow-list and LWW apply |
| `supabase/migrations/20261223000003_storage_bucket.sql` | Public-read `exercise-media` bucket; no client write policies |
| `supabase/migrations/20261225000001_service_role_aggregate_grants.sql` | `service_role` SELECT/DELETE grants on the three aggregate tables used by `delete-account` |
| `supabase/functions/delete-account/index.ts` | Verifies caller JWT, deletes caller rows, caller `<userId>/` storage objects, then auth user; never uses request body for ownership |
| `docs/verification/sql/identity_isolation.sql` | Committed SQL verification script for this task |

## Identity RLS isolation check

Command run from the repo root:

```bash
supabase db query --remote --yes --file docs/verification/sql/identity_isolation.sql
```

Result on 2026-12-26 (project `devleqglmwmucuyoomfj`):

```json
{
  "rows": [
    { "check_name": "A1: user A seeds via sync_apply (all three aggregate kinds)", "result": "PASS" },
    { "check_name": "A2: user A selects own rows only", "result": "PASS" },
    { "check_name": "B1: user B two-user select isolation before push", "result": "PASS" },
    { "check_name": "B2: user B direct insert/update/delete denied on all three tables", "result": "PASS" },
    { "check_name": "B3: user B sync_apply ownership/cross-user protection", "result": "PASS" },
    { "check_name": "B4: user B post-push select isolation", "result": "PASS" },
    { "check_name": "OWNER: A/B rows separate and A data unchanged", "result": "PASS" },
    { "check_name": "UNAUTH: authenticated role without claims sync_apply rejected", "result": "PASS" },
    { "check_name": "UNAUTH: authenticated role without claims sees zero rows", "result": "PASS" },
    { "check_name": "ANON: select/insert/update/delete/sync_apply denied on all tables", "result": "PASS" }
  ]
}
```

What the script verifies inside one rolled-back transaction (test auth users
`task48-a@example.invalid` and `task48-b@example.invalid`, IDs `...00a8` /
`...00b8`):

- **Two-user select isolation:** user A pushes one row per aggregate kind
  through `sync_apply` and sees exactly its own row per table. Before pushing,
  user B gets 0 rows from all three tables, including `0` rows matching A's
  `user_id`.
- **Direct write denial:** as `authenticated` user B, direct `INSERT`,
  `UPDATE` (targeting A's rows), and `DELETE` (targeting A's rows) on
  `custom_exercises`, `routines`, and `sessions` all fail with SQLSTATE `42501`
  (`permission denied`). Even if a statement affected zero rows, the script
  raises an error on unexpected success.
- **`sync_apply` ownership/cross-user rejection:** `sync_apply` has no user id
  parameter. User B pushes the same row IDs as A with a newer timestamp and A's
  device id in `p_updated_by`; the returned canonical rows are owned by B
  (`user_id = ...00b8`) with B's data, while A's rows remain owned by A and
  unchanged (owner view shows two separate rows per id).
- **Owner view separation:** after both users push, the owner view has 2 rows
  per id; A's data is unchanged and B's row is separate.
- **Unauthenticated/anon rejection:** an `authenticated` role with empty claims
  (`auth.uid() is null`) is rejected by `sync_apply` with `42501` and sees 0
  rows from all three tables. `anon` `SELECT`, `INSERT`, `UPDATE`, `DELETE` on
  all three tables and `sync_apply` all fail with `42501`.
- **Rollback/cleanup:** the script ends with `rollback;` and does not emit a
  result row for cleanup (a transaction cannot assert its own rollback); the
  post-run read-only check below is the cleanup proof:

```bash
supabase db query --remote --read-only "select (select count(*) from auth.users where email like 'task48-%@example.invalid') as task48_users, (select count(*) from public.custom_exercises where user_id in ('00000000-0000-4000-8000-0000000000a8','00000000-0000-4000-8000-0000000000b8')) as custom_rows, (select count(*) from public.routines where user_id in ('00000000-0000-4000-8000-0000000000a8','00000000-0000-4000-8000-0000000000b8')) as routine_rows, (select count(*) from public.sessions where user_id in ('00000000-0000-4000-8000-0000000000a8','00000000-0000-4000-8000-0000000000b8')) as session_rows"
```

```json
{
  "rows": [
    { "custom_rows": 0, "routine_rows": 0, "session_rows": 0, "task48_users": 0 }
  ]
}
```

## Hosted `delete-account` integration check

Method: an ephemeral mode-600 Python helper (not committed; deleted
afterwards) created two fresh test users through the Auth Admin API
(`task48-<runid>-target@example.invalid` and `task48-<runid>-control@example.invalid`),
signed each in with the publishable key password grant to obtain user JWTs,
seeded one row per aggregate table for each user through the authenticated
`sync_apply` RPC, and uploaded user-scoped storage objects under each
`<userId>/` prefix in `exercise-media` (target: 2 objects, one nested under
`verification/` plus one root; control: 1 root object). It then called the
deployed `POST /functions/v1/delete-account` function with no JWT, an invalid
JWT, and the target's valid JWT. Cleanup ran in a `finally` block.

The `service_role` key was read in memory from the authenticated Supabase CLI
(`supabase projects api-keys --reveal --output json`, filtered to the project's
default secret key) and the publishable key from gitignored `.env`; no key,
JWT, or password was printed, written to the repo, or included in commands.

Command (helper removed after the run):

```bash
umask 077; python3 /tmp/opencode/task48-verify/verify.py
```

Result on 2026-12-26 (run started `2026-12-26T14:06:03.802928+00:00`, project
`devleqglmwmucuyoomfj`):

```text
verification run started: 2026-12-26T14:06:03.802928+00:00
project: devleqglmwmucuyoomfj (linked TopRep)
created test users: target=99c77551-855c-4ece-b630-be2db55050da control=f2799a38-30d1-4524-99f1-c1916915c0ba
password grant sign-in: ok (target + control)
seeded rows: target=1 per table, control=1 per table
uploaded storage objects: target=2 (1 nested + 1 root), control=1
precheck: target rows=3 (custom_exercises=1/routines=1/sessions=1) storage=2 auth=200; control rows=3 (custom_exercises=1/routines=1/sessions=1) storage=1 auth=200
missing JWT: status=401 code=unauthorized body={"error":"unauthorized"} (function's own 401 handler; not an Edge gateway code)
missing JWT zero-deletion check: target intact, control intact
invalid JWT: status=401 code=UNAUTHORIZED_INVALID_JWT_FORMAT (Edge gateway rejection)
invalid JWT zero-deletion check: target intact, control intact
valid target JWT: status=200 body={"status":"deleted"}
postcheck: target rows=0 (custom_exercises=0/routines=0/sessions=0) storage=0 auth=404 (present before); control rows=3 (custom_exercises=1/routines=1/sessions=1) storage=1 auth=200
hosted deletion verification: PASS
cleanup complete: yes
```

- **Valid JWT deletion:** `200 {"status":"deleted"}` removed the target's rows
  from all three aggregate tables (`custom_exercises=0`, `routines=0`,
  `sessions=0`), removed both user-scoped storage objects (nested and root,
  `storage=0`), and deleted the auth user (Auth Admin API `404` after being
  `200` before).
- **Caller-only scoping:** the control user was untouched (`3` rows, `1` per
  table; `1` storage object; auth `200`).
- **Missing/invalid JWT rejection:** missing `Authorization` returned `401`
  with the function handler's own body `{"error":"unauthorized"}`
  (`supabase/functions/delete-account/index.ts`), so that header-less request
  reached the function and was rejected by its own 401 path; an invalid JWT
  returned `401` (`UNAUTHORIZED_INVALID_JWT_FORMAT`, the Edge gateway code)
  before function invocation. Both left target and control rows, storage, and
  auth users intact. The function's own 401 path (missing header, malformed
  header, invalid/expired token) and its `500 {"error":"deletion_failed"}`
  failure paths are covered by the Deno tests below. Live rejection is
  therefore load-bearing on the Edge gateway (`verify_jwt = true`) for an
  invalid JWT and on the function handler for a missing header.
- **Failure semantics:** deletion runs rows (`custom_exercises`, `routines`,
  `sessions`) then user-scoped storage then auth user, stopping at the first
  failure and returning generic `500 {"error":"deletion_failed"}` without
  leaking keys or tokens. Rows and storage are deleted before the auth user, so
  an earlier failure leaves the auth user in place; retries are safe while the
  auth user remains. Deno tests fail the run at each stage (`rows`, `storage`,
  `auth`) and assert the generic error and no credential leakage.

### Hosted cleanup verification

After the run, a read-only remote query confirmed zero remaining test users,
rows, and storage objects (including the failed first helper attempt, whose
response-shape assertion failed before seeding; its `finally` block cleaned up
both users, and the passing run above followed):

```bash
supabase db query --remote --read-only "select (select count(*) from auth.users where email like 'task48-%@example.invalid') as task48_auth_users, (select count(*) from public.custom_exercises where user_id in ('99c77551-855c-4ece-b630-be2db55050da','f2799a38-30d1-4524-99f1-c1916915c0ba','c6f6cdf3-ee91-43ff-b359-de277fd21078','31ea7555-a5a1-492f-814a-b2686ea5819a')) as custom_rows, (select count(*) from public.routines where user_id in ('99c77551-855c-4ece-b630-be2db55050da','f2799a38-30d1-4524-99f1-c1916915c0ba','c6f6cdf3-ee91-43ff-b359-de277fd21078','31ea7555-a5a1-492f-814a-b2686ea5819a')) as routine_rows, (select count(*) from public.sessions where user_id in ('99c77551-855c-4ece-b630-be2db55050da','f2799a38-30d1-4524-99f1-c1916915c0ba','c6f6cdf3-ee91-43ff-b359-de277fd21078','31ea7555-a5a1-492f-814a-b2686ea5819a')) as session_rows, (select count(*) from storage.objects where bucket_id = 'exercise-media' and (name like '99c77551-855c-4ece-b630-be2db55050da/%' or name like 'f2799a38-30d1-4524-99f1-c1916915c0ba/%' or name like 'c6f6cdf3-ee91-43ff-b359-de277fd21078/%' or name like '31ea7555-a5a1-492f-814a-b2686ea5819a/%')) as storage_objects"
```

```json
{
  "rows": [
    {
      "custom_rows": 0,
      "routine_rows": 0,
      "session_rows": 0,
      "storage_objects": 0,
      "task48_auth_users": 0
    }
  ]
}
```

Temp cleanup check:

```bash
if [ -e /tmp/opencode/task48-verify ]; then echo present; else echo absent; fi
find /tmp/opencode -maxdepth 2 -iname '*task48*' -print
```

```text
absent
```

`find` printed no matching paths.

## Edge Function unit checks

```bash
cd supabase/functions/delete-account
deno task check
deno task test
```

```text
Task check deno check index.ts index.test.ts
Task test deno test index.test.ts
running 17 tests from ./index.test.ts
...
ok | 17 passed | 0 failed (110ms)
```

## Static checks and secret hygiene

`npm run check:secrets` after this document and the SQL script were added:

```bash
npm run check:secrets
```

```text
> check:secrets
> gitleaks dir . --redact --no-banner && node scripts/check-secrets-fixture.mjs

11:07AM INF scanned ~29064891 bytes (29.06 MB) in 2.16s
11:07AM INF no leaks found
check-secrets-fixture: allowlist scoped correctly
```

No service-role key, publishable key, access token, password, or other secret
is committed or recorded in this document. Only the linked project ref, test
user UUIDs (now deleted), status codes, counts, and dates are recorded. The
gitignored `.env` and the ephemeral helper were not added to the repo.

## Gaps and limitations

- **Local Edge Runtime unavailable:** Docker is not installed locally, so
  `supabase functions serve` / a local Edge Runtime instance was not run. The
  deployed hosted function (`devleqglmwmucuyoomfj`, `ACTIVE`,
  `verify_jwt = true`) was exercised instead, and the handler plus failure
  paths are covered by the Deno unit tests with injected clients.
- **Gateway vs function rejection coverage:** the hosted invalid-JWT request
  was rejected by the Supabase Edge gateway (`verify_jwt = true`,
  `UNAUTHORIZED_INVALID_JWT_FORMAT`) before function execution, while the
  hosted missing-header request reached the function and received its own
  `401 {"error":"unauthorized"}` body (not a gateway
  `UNAUTHORIZED_NO_AUTH_HEADER` response). The function's own 401 handling
  (missing header, malformed header, invalid/expired token) was also verified
  by the Deno unit tests rather than by bypassing the hosted gateway.
- **Storage read model:** `exercise-media` is public-read by design for
  exercise media (foundation spec/verification); it has no client write
  policies, and hosted deletion verifies removal of user-scoped
  `<userId>/` objects. Cross-user isolation in this task covers the synced
  aggregate tables and `sync_apply`.
- **Single check date:** all hosted evidence was captured against the linked
  production project on 2026-12-26; no migrated schema or function code was
  changed by this task.

## Evidence links

- SQL verification script: [`docs/verification/sql/identity_isolation.sql`](sql/identity_isolation.sql)
- Foundation RLS verification (migrations, `sync_apply`, storage policies):
  [`docs/verification/foundation-rls.md`](foundation-rls.md)
- Hosted `delete-account` deployment, migration, key-rotation, and prior
  hosted run evidence:
  [`verification/evidence/identity/README.md`](../../verification/evidence/identity/README.md#task-46-delete-account-edge-function-deployed-verification)
- Function contract and failure semantics:
  [`supabase/functions/delete-account/README.md`](../../supabase/functions/delete-account/README.md)
- Deno tests: [`supabase/functions/delete-account/index.test.ts`](../../supabase/functions/delete-account/index.test.ts)
