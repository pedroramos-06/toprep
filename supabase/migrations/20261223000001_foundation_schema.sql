-- TopRep foundation schema: synced aggregate tables.
--
-- Each row mirrors a client aggregate document (spec/SPEC-foundation.md):
--   id             client-generated UUID v4
--   user_id        owning auth.users row (derived from auth.uid() in sync_apply)
--   data           aggregate payload JSON
--   schema_version positive payload version
--   updated_at     UTC timestamp (millisecond precision from clients)
--   deleted_at     tombstone timestamp; null for live rows
--   updated_by     device id (client-generated UUID)
--
-- Access model: RLS is enabled on every table; authenticated users may select
-- only their own rows, and direct table writes are revoked from client roles.
-- All writes go through public.sync_apply() (see the sync_apply migration).

create table if not exists public.custom_exercises (
    id uuid not null,
    user_id uuid not null references auth.users (id) on delete cascade,
    data jsonb not null,
    schema_version integer not null check (schema_version > 0),
    updated_at timestamptz not null,
    deleted_at timestamptz null,
    updated_by uuid not null,
    primary key (user_id, id)
);

create table if not exists public.routines (
    id uuid not null,
    user_id uuid not null references auth.users (id) on delete cascade,
    data jsonb not null,
    schema_version integer not null check (schema_version > 0),
    updated_at timestamptz not null,
    deleted_at timestamptz null,
    updated_by uuid not null,
    primary key (user_id, id)
);

create table if not exists public.sessions (
    id uuid not null,
    user_id uuid not null references auth.users (id) on delete cascade,
    data jsonb not null,
    schema_version integer not null check (schema_version > 0),
    updated_at timestamptz not null,
    deleted_at timestamptz null,
    updated_by uuid not null,
    primary key (user_id, id)
);

-- Pulls filter by owner and updated_at watermark.
create index if not exists custom_exercises_user_updated_at_idx
    on public.custom_exercises (user_id, updated_at);

create index if not exists routines_user_updated_at_idx
    on public.routines (user_id, updated_at);

create index if not exists sessions_user_updated_at_idx
    on public.sessions (user_id, updated_at);

alter table public.custom_exercises enable row level security;
alter table public.routines enable row level security;
alter table public.sessions enable row level security;

-- Client roles get read-only access to their own rows; writes are revoked so
-- only public.sync_apply() (security definer) and service_role can mutate rows.
revoke all on table public.custom_exercises from public, anon, authenticated;
revoke all on table public.routines from public, anon, authenticated;
revoke all on table public.sessions from public, anon, authenticated;

grant select on table public.custom_exercises to authenticated;
grant select on table public.routines to authenticated;
grant select on table public.sessions to authenticated;

create policy custom_exercises_select_own
    on public.custom_exercises
    for select
    to authenticated
    using ((select auth.uid()) = user_id);

create policy routines_select_own
    on public.routines
    for select
    to authenticated
    using ((select auth.uid()) = user_id);

create policy sessions_select_own
    on public.sessions
    for select
    to authenticated
    using ((select auth.uid()) = user_id);
