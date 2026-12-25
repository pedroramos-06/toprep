# delete-account Edge Function

Deno Edge Function that deletes the authenticated caller's TopRep data and Supabase Auth user. It implements the account-deletion contract in `spec/SPEC-identity.md`.

## Contract

Request:

- `POST /functions/v1/delete-account`
- `Authorization: Bearer <user access token>`
- No request body is required and any body is ignored; the user id is derived only from the verified JWT.

Responses:

| Status | Body | Meaning |
| --- | --- | --- |
| 200 | `{"status":"deleted"}` | Caller rows, caller storage objects, and the auth user were deleted. |
| 401 | `{"error":"unauthorized"}` | Missing, malformed, invalid, or expired JWT; nothing was deleted. |
| 405 | `{"error":"method_not_allowed"}` | Method other than `POST`; nothing was deleted. |
| 500 | `{"error":"deletion_failed"}` | Auth verification was unavailable or a deletion step failed. Internal errors, the service-role key, and the JWT are never returned or logged. |
| 500 | `{"error":"server_misconfigured"}` | `SUPABASE_URL` or `SERVICE_ROLE_KEY` is missing; nothing was deleted. |

The function authenticates the bearer token with Supabase Auth (`GET /auth/v1/user`) before any deletion. Only the verified user's id is used to scope all deletes; request bodies cannot target another user.

## Deletion behavior

Deletion runs in this order and stops at the first failure:

1. Delete the caller's rows (`user_id = <verified user id>`) from `custom_exercises`, `routines`, and `sessions`.
2. Delete storage objects under the caller's `<userId>/` prefix in every known user-scoped bucket (`USER_SCOPED_BUCKETS` in `index.ts`; currently `exercise-media`). Listing is recursive and paginated, deletion is batched, and buckets/folders with no objects are tolerated.
3. Delete the auth user through the Admin API (`DELETE /auth/v1/admin/users/<userId>`).

Storage convention: user-scoped objects always live under `<userId>/...`. To add a future user-scoped bucket, store objects under the same prefix and add the bucket id to `USER_SCOPED_BUCKETS`; cleanup then applies automatically.

Failure semantics: rows and storage are deleted before the auth user, so an earlier failure leaves the auth user in place. A later failure can leave rows or storage partially deleted; retries are safe while the auth user remains because every delete tolerates already-missing rows and objects. Clients must clear local data and end the session only on a 2xx response and show an error otherwise.

## Secrets and deployment

Deployment and secret changes require human approval under the repo's "Ask first" rule (`AGENTS.md`, `spec/SPEC-identity.md`). Do not deploy or set secrets without that approval.

Approved deployment procedure:

```bash
supabase db push                            # apply migrations through 20261225000001_service_role_aggregate_grants.sql
supabase secrets set SERVICE_ROLE_KEY=...   # server-side secret; never commit it
supabase functions deploy delete-account
```

- Pushing migrations through `20261225000001_service_role_aggregate_grants.sql` is required before the function can delete rows: that migration grants `service_role` SELECT/DELETE on `custom_exercises`, `routines`, and `sessions`. A fresh deploy without it fails row deletion with PostgREST 403/42501.
- `SUPABASE_URL` is provided by the Supabase Edge Runtime environment.
- `SERVICE_ROLE_KEY` is read only from the function environment/secrets. It is never committed, returned, or logged, and never appears in request URLs or bodies. The Android app keeps using the publishable key only.
- Hosted integration with a test user is approval-gated and recorded in the identity verification notes (#48).

## Local checks

Deno is an approved dev-only tool; Docker is not required. From this directory:

```bash
deno task check   # deno check
deno task test    # deno test
```

The tests use injected clients and fake HTTP transports, so they need no Supabase project, secrets, or network access.
