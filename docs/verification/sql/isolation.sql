-- Task 13 two-user isolation and sync_apply ownership verification.
-- Run: supabase db query --remote --yes --file docs/verification/sql/isolation.sql
-- Everything runs in one transaction and is rolled back.
begin;

insert into auth.users (id, email, aud, role)
values
    ('00000000-0000-4000-8000-0000000000a1', 'task13-a@example.invalid', 'authenticated', 'authenticated'),
    ('00000000-0000-4000-8000-0000000000b1', 'task13-b@example.invalid', 'authenticated', 'authenticated');

-- ===== User A =====
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000a1","role":"authenticated"}', true);
set local role authenticated;

do $$
declare
    v_row record;
begin
    select * into v_row
    from public.sync_apply(
        'custom_exercises',
        '00000000-0000-4000-8000-000000000001'::uuid,
        '{"name":"A exercise"}'::jsonb,
        1,
        '2026-12-23T10:00:00.000Z'::timestamptz,
        null,
        '00000000-0000-4000-8000-0000000000d1'::uuid
    );
    if not found or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000a1'::uuid
        or v_row.data is distinct from '{"name":"A exercise"}'::jsonb
        or v_row.schema_version is distinct from 1
        or v_row.updated_at is distinct from '2026-12-23T10:00:00.000Z'::timestamptz
        or v_row.deleted_at is not null then
        raise exception 'A1 custom_exercises push returned unexpected row: %', row_to_json(v_row);
    end if;
    raise notice 'A1 custom_exercises push: ok';

    select * into v_row
    from public.sync_apply(
        'routines',
        '00000000-0000-4000-8000-000000000011'::uuid,
        '{"name":"A routine"}'::jsonb,
        1,
        '2026-12-23T10:00:00.000Z'::timestamptz,
        null,
        '00000000-0000-4000-8000-0000000000d1'::uuid
    );
    if not found or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000a1'::uuid then
        raise exception 'A1 routines push returned unexpected user_id: %', v_row.user_id;
    end if;

    select * into v_row
    from public.sync_apply(
        'sessions',
        '00000000-0000-4000-8000-000000000021'::uuid,
        '{"name":"A session"}'::jsonb,
        1,
        '2026-12-23T10:00:00.000Z'::timestamptz,
        null,
        '00000000-0000-4000-8000-0000000000d1'::uuid
    );
    if not found or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000a1'::uuid then
        raise exception 'A1 sessions push returned unexpected user_id: %', v_row.user_id;
    end if;
    raise notice 'A1 routines/sessions push: ok';
end $$;

-- A2. User A selects own rows.
select count(*) as a_custom_exercises from public.custom_exercises;
select count(*) as a_routines from public.routines;
select count(*) as a_sessions from public.sessions;

-- ===== User B =====
reset role;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000b1","role":"authenticated"}', true);
set local role authenticated;

-- B1. Before B pushes, B cannot see any of A's rows.
do $$
declare
    v_custom integer;
    v_routines integer;
    v_sessions integer;
    v_for_a integer;
begin
    select count(*) into v_custom from public.custom_exercises;
    select count(*) into v_routines from public.routines;
    select count(*) into v_sessions from public.sessions;
    select count(*) into v_for_a from public.custom_exercises where user_id = '00000000-0000-4000-8000-0000000000a1'::uuid;
    if v_custom <> 0 or v_routines <> 0 or v_sessions <> 0 or v_for_a <> 0 then
        raise exception 'B1 isolation failed: %/%/%/%', v_custom, v_routines, v_sessions, v_for_a;
    end if;
    raise notice 'B1 pre-push isolation: ok';
end $$;

-- B2. User B cannot write tables directly (privileges revoked).
do $$
begin
    begin
        insert into public.custom_exercises (id, user_id, data, schema_version, updated_at, updated_by)
        values (
            '00000000-0000-4000-8000-000000000002'::uuid,
            '00000000-0000-4000-8000-0000000000b1'::uuid,
            '{"name":"B direct"}'::jsonb,
            1,
            '2026-12-23T10:00:00.000Z'::timestamptz,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        raise exception 'B2 direct insert unexpectedly succeeded';
    exception when insufficient_privilege then
        raise notice 'B2 insert denied: % %', sqlstate, sqlerrm;
    end;

    begin
        update public.custom_exercises
        set data = '{"name":"tampered"}'::jsonb
        where id = '00000000-0000-4000-8000-000000000001'::uuid;
        raise exception 'B2 direct update unexpectedly succeeded';
    exception when insufficient_privilege then
        raise notice 'B2 update denied: % %', sqlstate, sqlerrm;
    end;

    begin
        delete from public.custom_exercises
        where id = '00000000-0000-4000-8000-000000000001'::uuid;
        raise exception 'B2 direct delete unexpectedly succeeded';
    exception when insufficient_privilege then
        raise notice 'B2 delete denied: % %', sqlstate, sqlerrm;
    end;

    begin
        insert into public.routines (id, user_id, data, schema_version, updated_at, updated_by)
        values (
            '00000000-0000-4000-8000-000000000012'::uuid,
            '00000000-0000-4000-8000-0000000000b1'::uuid,
            '{"name":"B direct routine"}'::jsonb,
            1,
            '2026-12-23T10:00:00.000Z'::timestamptz,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        raise exception 'B2 direct routines insert unexpectedly succeeded';
    exception when insufficient_privilege then
        raise notice 'B2 routines insert denied: % %', sqlstate, sqlerrm;
    end;

    begin
        insert into public.sessions (id, user_id, data, schema_version, updated_at, updated_by)
        values (
            '00000000-0000-4000-8000-000000000022'::uuid,
            '00000000-0000-4000-8000-0000000000b1'::uuid,
            '{"name":"B direct session"}'::jsonb,
            1,
            '2026-12-23T10:00:00.000Z'::timestamptz,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        raise exception 'B2 direct sessions insert unexpectedly succeeded';
    exception when insufficient_privilege then
        raise notice 'B2 sessions insert denied: % %', sqlstate, sqlerrm;
    end;
end $$;

-- B3. User B cannot act as user A through sync_apply: same ids and A's device id
-- still create B's own rows.
do $$
declare
    v_row record;
begin
    select * into v_row
    from public.sync_apply(
        'custom_exercises',
        '00000000-0000-4000-8000-000000000001'::uuid,
        '{"name":"B exercise"}'::jsonb,
        1,
        '2026-12-23T11:00:00.000Z'::timestamptz,
        null,
        '00000000-0000-4000-8000-0000000000d1'::uuid
    );
    if not found or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000b1'::uuid
        or v_row.data is distinct from '{"name":"B exercise"}'::jsonb then
        raise exception 'B3 custom_exercises ownership failed: %', row_to_json(v_row);
    end if;

    select * into v_row
    from public.sync_apply(
        'routines',
        '00000000-0000-4000-8000-000000000011'::uuid,
        '{"name":"B routine"}'::jsonb,
        1,
        '2026-12-23T11:00:00.000Z'::timestamptz,
        null,
        '00000000-0000-4000-8000-0000000000d1'::uuid
    );
    if not found or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000b1'::uuid then
        raise exception 'B3 routines ownership failed: %', row_to_json(v_row);
    end if;

    select * into v_row
    from public.sync_apply(
        'sessions',
        '00000000-0000-4000-8000-000000000021'::uuid,
        '{"name":"B session"}'::jsonb,
        1,
        '2026-12-23T11:00:00.000Z'::timestamptz,
        null,
        '00000000-0000-4000-8000-0000000000d1'::uuid
    );
    if not found or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000b1'::uuid then
        raise exception 'B3 sessions ownership failed: %', row_to_json(v_row);
    end if;
    raise notice 'B3 ownership separation: ok';
end $$;

-- B sees only its own 1 row per table.
do $$
declare
    v_custom integer;
    v_routines integer;
    v_sessions integer;
begin
    select count(*) into v_custom from public.custom_exercises;
    select count(*) into v_routines from public.routines;
    select count(*) into v_sessions from public.sessions;
    if v_custom <> 1 or v_routines <> 1 or v_sessions <> 1 then
        raise exception 'B post-push isolation failed: %/%/%', v_custom, v_routines, v_sessions;
    end if;
    raise notice 'B1/B3 post-push isolation: ok';
end $$;

-- Owner view: A and B rows are separate rows with the same ids.
reset role;
do $$
declare
    v_custom integer;
    v_routines integer;
    v_sessions integer;
begin
    select count(*) into v_custom from public.custom_exercises where id = '00000000-0000-4000-8000-000000000001'::uuid;
    select count(*) into v_routines from public.routines where id = '00000000-0000-4000-8000-000000000011'::uuid;
    select count(*) into v_sessions from public.sessions where id = '00000000-0000-4000-8000-000000000021'::uuid;
    if v_custom <> 2 or v_routines <> 2 or v_sessions <> 2 then
        raise exception 'owner view row count failed: %/%/%', v_custom, v_routines, v_sessions;
    end if;
    raise notice 'owner view separation: ok';
end $$;

select user_id, data, updated_at
from public.custom_exercises
where id = '00000000-0000-4000-8000-000000000001'::uuid
order by user_id;

rollback;
