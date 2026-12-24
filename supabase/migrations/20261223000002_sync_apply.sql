-- TopRep sync_apply RPC: the only write path for synced aggregate tables.
--
-- Clients push pending rows by calling:
--   sync_apply(p_kind, p_id, p_data, p_schema_version, p_updated_at,
--              p_deleted_at, p_updated_by)
-- Ownership is derived from auth.uid(); there is no user id parameter, so a
-- caller cannot target another user's rows. The server applies the same
-- last-write-wins comparator as :domain/sync: compare (updated_at, updated_by)
-- lexicographically, larger wins, equal is a no-op. The function always returns
-- the canonical stored row so the caller can mark an accepted push SYNCED or
-- overwrite local state with the server winner.

create or replace function public.sync_apply(
    p_kind text,
    p_id uuid,
    p_data jsonb,
    p_schema_version integer,
    p_updated_at timestamptz,
    p_deleted_at timestamptz,
    p_updated_by uuid
)
returns table (
    id uuid,
    user_id uuid,
    data jsonb,
    schema_version integer,
    updated_at timestamptz,
    deleted_at timestamptz,
    updated_by uuid
)
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid := auth.uid();
begin
    if v_user_id is null then
        raise exception 'sync_apply requires an authenticated user'
            using errcode = '42501';
    end if;

    if p_kind is null or p_kind not in ('custom_exercises', 'routines', 'sessions') then
        raise exception 'unsupported aggregate kind: %', p_kind
            using errcode = '22023';
    end if;

    if p_id is null
        or p_data is null
        or p_schema_version is null
        or p_updated_at is null
        or p_updated_by is null
    then
        raise exception 'sync_apply requires id, data, schema_version, updated_at, and updated_by'
            using errcode = '22004';
    end if;

    if p_schema_version <= 0 then
        raise exception 'schema_version must be positive'
            using errcode = '22023';
    end if;

    if p_kind = 'custom_exercises' then
        insert into public.custom_exercises as t (
            id, user_id, data, schema_version, updated_at, deleted_at, updated_by
        )
        values (
            p_id, v_user_id, p_data, p_schema_version, p_updated_at, p_deleted_at, p_updated_by
        )
        on conflict (user_id, id) do update
        set
            data = excluded.data,
            schema_version = excluded.schema_version,
            updated_at = excluded.updated_at,
            deleted_at = excluded.deleted_at,
            updated_by = excluded.updated_by
        where (excluded.updated_at, excluded.updated_by)
            > (t.updated_at, t.updated_by)
        returning t.id, t.user_id, t.data, t.schema_version, t.updated_at, t.deleted_at, t.updated_by
        into id, user_id, data, schema_version, updated_at, deleted_at, updated_by;

        if not found then
            select t.id, t.user_id, t.data, t.schema_version, t.updated_at, t.deleted_at, t.updated_by
            into id, user_id, data, schema_version, updated_at, deleted_at, updated_by
            from public.custom_exercises t
            where t.user_id = v_user_id and t.id = p_id;
        end if;
    elsif p_kind = 'routines' then
        insert into public.routines as t (
            id, user_id, data, schema_version, updated_at, deleted_at, updated_by
        )
        values (
            p_id, v_user_id, p_data, p_schema_version, p_updated_at, p_deleted_at, p_updated_by
        )
        on conflict (user_id, id) do update
        set
            data = excluded.data,
            schema_version = excluded.schema_version,
            updated_at = excluded.updated_at,
            deleted_at = excluded.deleted_at,
            updated_by = excluded.updated_by
        where (excluded.updated_at, excluded.updated_by)
            > (t.updated_at, t.updated_by)
        returning t.id, t.user_id, t.data, t.schema_version, t.updated_at, t.deleted_at, t.updated_by
        into id, user_id, data, schema_version, updated_at, deleted_at, updated_by;

        if not found then
            select t.id, t.user_id, t.data, t.schema_version, t.updated_at, t.deleted_at, t.updated_by
            into id, user_id, data, schema_version, updated_at, deleted_at, updated_by
            from public.routines t
            where t.user_id = v_user_id and t.id = p_id;
        end if;
    else
        insert into public.sessions as t (
            id, user_id, data, schema_version, updated_at, deleted_at, updated_by
        )
        values (
            p_id, v_user_id, p_data, p_schema_version, p_updated_at, p_deleted_at, p_updated_by
        )
        on conflict (user_id, id) do update
        set
            data = excluded.data,
            schema_version = excluded.schema_version,
            updated_at = excluded.updated_at,
            deleted_at = excluded.deleted_at,
            updated_by = excluded.updated_by
        where (excluded.updated_at, excluded.updated_by)
            > (t.updated_at, t.updated_by)
        returning t.id, t.user_id, t.data, t.schema_version, t.updated_at, t.deleted_at, t.updated_by
        into id, user_id, data, schema_version, updated_at, deleted_at, updated_by;

        if not found then
            select t.id, t.user_id, t.data, t.schema_version, t.updated_at, t.deleted_at, t.updated_by
            into id, user_id, data, schema_version, updated_at, deleted_at, updated_by
            from public.sessions t
            where t.user_id = v_user_id and t.id = p_id;
        end if;
    end if;

    if not found then
        raise exception 'sync_apply could not resolve canonical row'
            using errcode = 'P0001';
    end if;

    return next;
end;
$$;

revoke all on function public.sync_apply(
    text, uuid, jsonb, integer, timestamptz, timestamptz, uuid
) from public, anon;

grant execute on function public.sync_apply(
    text, uuid, jsonb, integer, timestamptz, timestamptz, uuid
) to authenticated;
