-- Task 48 identity RLS/isolation verification.
-- Run: supabase db query --remote --yes --file docs/verification/sql/identity_isolation.sql
-- Everything runs in one transaction and is rolled back; test auth users
-- (task48-*@example.invalid) and probe rows never persist.
begin;

insert into auth.users (id, email, aud, role)
values
    ('00000000-0000-4000-8000-0000000000a8', 'task48-a@example.invalid', 'authenticated', 'authenticated'),
    ('00000000-0000-4000-8000-0000000000b8', 'task48-b@example.invalid', 'authenticated', 'authenticated');

-- ===== User A seeds one row per aggregate kind through sync_apply =====
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000a8","role":"authenticated"}', true);
set local role authenticated;

do $$
declare
    v_row record;
begin
    select * into v_row
    from public.sync_apply(
        'custom_exercises',
        '00000000-0000-4000-8000-000000000081'::uuid,
        '{"name":"A exercise"}'::jsonb,
        1,
        '2026-12-26T10:00:00.000Z'::timestamptz,
        null,
        '00000000-0000-4000-8000-0000000000d8'::uuid
    );
    if not found
        or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000a8'::uuid
        or v_row.data is distinct from '{"name":"A exercise"}'::jsonb then
        raise exception 'A custom_exercises push failed: %', row_to_json(v_row);
    end if;

    select * into v_row
    from public.sync_apply(
        'routines',
        '00000000-0000-4000-8000-000000000082'::uuid,
        '{"name":"A routine"}'::jsonb,
        1,
        '2026-12-26T10:00:00.000Z'::timestamptz,
        null,
        '00000000-0000-4000-8000-0000000000d8'::uuid
    );
    if not found
        or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000a8'::uuid
        or v_row.data is distinct from '{"name":"A routine"}'::jsonb then
        raise exception 'A routines push failed: %', row_to_json(v_row);
    end if;

    select * into v_row
    from public.sync_apply(
        'sessions',
        '00000000-0000-4000-8000-000000000083'::uuid,
        '{"name":"A session"}'::jsonb,
        1,
        '2026-12-26T10:00:00.000Z'::timestamptz,
        null,
        '00000000-0000-4000-8000-0000000000d8'::uuid
    );
    if not found
        or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000a8'::uuid
        or v_row.data is distinct from '{"name":"A session"}'::jsonb then
        raise exception 'A sessions push failed: %', row_to_json(v_row);
    end if;
    raise notice 'A1 A seed via sync_apply: ok';
end $$;

-- A2. User A sees exactly its own one row per table.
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
        raise exception 'A2 own-row select failed: %/%/%', v_custom, v_routines, v_sessions;
    end if;
    raise notice 'A2 A own-row select: ok';
end $$;

-- ===== User B: select isolation, direct write denial, sync_apply ownership =====
reset role;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000b8","role":"authenticated"}', true);
set local role authenticated;

-- B1. Before B pushes, B cannot select any of A's rows (table or by owner/id).
do $$
declare
    v_table text;
    v_count integer;
begin
    foreach v_table in array array['custom_exercises', 'routines', 'sessions'] loop
        execute format('select count(*) from public.%I', v_table) into v_count;
        if v_count <> 0 then
            raise exception 'B1 select isolation failed for %: saw % rows', v_table, v_count;
        end if;
        execute format(
            'select count(*) from public.%I where user_id = %L::uuid',
            v_table,
            '00000000-0000-4000-8000-0000000000a8'
        ) into v_count;
        if v_count <> 0 then
            raise exception 'B1 cross-user select failed for %: saw % rows owned by A', v_table, v_count;
        end if;
    end loop;
    raise notice 'B1 two-user select isolation: ok';
end $$;

-- B2. Direct insert/update/delete is denied on all three aggregate tables,
-- including attempts targeting A's rows.
do $$
declare
    v_table text;
begin
    foreach v_table in array array['custom_exercises', 'routines', 'sessions'] loop
        begin
            execute format(
                'insert into public.%I (id, user_id, data, schema_version, updated_at, updated_by) '
                'values (%L::uuid, %L::uuid, %L::jsonb, 1, %L::timestamptz, %L::uuid)',
                v_table,
                '00000000-0000-4000-8000-000000000084',
                '00000000-0000-4000-8000-0000000000b8',
                '{"name":"B direct"}',
                '2026-12-26T10:00:00.000Z',
                '00000000-0000-4000-8000-0000000000d8'
            );
            raise exception 'B2 direct insert unexpectedly succeeded on %', v_table;
        exception when insufficient_privilege then
            if sqlstate <> '42501' then raise; end if;
            raise notice 'B2 direct insert denied on %: % %', v_table, sqlstate, sqlerrm;
        end;

        begin
            execute format(
                'update public.%I set data = %L::jsonb where user_id = %L::uuid',
                v_table,
                '{"name":"tampered"}',
                '00000000-0000-4000-8000-0000000000a8'
            );
            raise exception 'B2 direct cross-user update unexpectedly succeeded on %', v_table;
        exception when insufficient_privilege then
            if sqlstate <> '42501' then raise; end if;
            raise notice 'B2 direct update denied on %: % %', v_table, sqlstate, sqlerrm;
        end;

        begin
            execute format(
                'delete from public.%I where user_id = %L::uuid',
                v_table,
                '00000000-0000-4000-8000-0000000000a8'
            );
            raise exception 'B2 direct cross-user delete unexpectedly succeeded on %', v_table;
        exception when insufficient_privilege then
            if sqlstate <> '42501' then raise; end if;
            raise notice 'B2 direct delete denied on %: % %', v_table, sqlstate, sqlerrm;
        end;
    end loop;
end $$;

-- B3. B cannot act as A through sync_apply: the same ids, a newer timestamp,
-- and A's device id still create rows owned by B; A's rows are untouched.
do $$
declare
    v_row record;
    v_kind text;
    v_id uuid;
    v_data jsonb;
begin
    foreach v_kind in array array['custom_exercises', 'routines', 'sessions'] loop
        if v_kind = 'custom_exercises' then
            v_id := '00000000-0000-4000-8000-000000000081';
            v_data := '{"name":"B exercise"}'::jsonb;
        elsif v_kind = 'routines' then
            v_id := '00000000-0000-4000-8000-000000000082';
            v_data := '{"name":"B routine"}'::jsonb;
        else
            v_id := '00000000-0000-4000-8000-000000000083';
            v_data := '{"name":"B session"}'::jsonb;
        end if;

        select * into v_row
        from public.sync_apply(
            v_kind,
            v_id,
            v_data,
            1,
            '2026-12-26T11:00:00.000Z'::timestamptz,
            null,
            '00000000-0000-4000-8000-0000000000d8'::uuid
        );
        if not found
            or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000b8'::uuid
            or v_row.data is distinct from v_data
            or v_row.updated_at is distinct from '2026-12-26T11:00:00.000Z'::timestamptz then
            raise exception 'B3 sync_apply ownership failed for %: %', v_kind, row_to_json(v_row);
        end if;
        raise notice 'B3 sync_apply ownership enforced for %: ok', v_kind;
    end loop;
end $$;

-- B4. B still sees only its own row per table and no A-owned rows.
do $$
declare
    v_table text;
    v_count integer;
begin
    foreach v_table in array array['custom_exercises', 'routines', 'sessions'] loop
        execute format('select count(*) from public.%I', v_table) into v_count;
        if v_count <> 1 then
            raise exception 'B4 post-push own-row count failed for %: %', v_table, v_count;
        end if;
        execute format(
            'select count(*) from public.%I where user_id = %L::uuid',
            v_table,
            '00000000-0000-4000-8000-0000000000a8'
        ) into v_count;
        if v_count <> 0 then
            raise exception 'B4 post-push cross-user select failed for %: %', v_table, v_count;
        end if;
    end loop;
    raise notice 'B4 post-push select isolation: ok';
end $$;

-- Owner view: A and B rows are separate per id, and A's data is unchanged.
reset role;
do $$
declare
    v_kind text;
    v_id uuid;
    v_rows integer;
    v_expected_data jsonb;
    v_a_data jsonb;
begin
    foreach v_kind in array array['custom_exercises', 'routines', 'sessions'] loop
        if v_kind = 'custom_exercises' then
            v_id := '00000000-0000-4000-8000-000000000081';
            v_expected_data := '{"name":"A exercise"}'::jsonb;
        elsif v_kind = 'routines' then
            v_id := '00000000-0000-4000-8000-000000000082';
            v_expected_data := '{"name":"A routine"}'::jsonb;
        else
            v_id := '00000000-0000-4000-8000-000000000083';
            v_expected_data := '{"name":"A session"}'::jsonb;
        end if;

        execute format(
            'select count(*) from public.%I where id = %L::uuid',
            v_kind,
            v_id
        ) into v_rows;
        if v_rows <> 2 then
            raise exception 'owner view expected 2 rows for % id %, got %', v_kind, v_id, v_rows;
        end if;

        execute format(
            'select data from public.%I where id = %L::uuid and user_id = %L::uuid',
            v_kind,
            v_id,
            '00000000-0000-4000-8000-0000000000a8'
        ) into v_a_data;
        if not found or v_a_data is distinct from v_expected_data then
            raise exception 'owner view found A row modified for %: %', v_kind, v_a_data;
        end if;
    end loop;
    raise notice 'owner view cross-user separation and A immutability: ok';
end $$;

-- ===== Unauthenticated authenticated-role and anon rejection =====
select set_config('request.jwt.claims', '', true);
set local role authenticated;

do $$
declare
    v_table text;
    v_count integer;
begin
    begin
        perform 1 from public.sync_apply(
            'custom_exercises',
            '00000000-0000-4000-8000-000000000084'::uuid,
            '{}'::jsonb,
            1,
            '2026-12-26T11:00:00.000Z'::timestamptz,
            null,
            '00000000-0000-4000-8000-0000000000d8'::uuid
        );
        raise exception 'unauthenticated sync_apply unexpectedly succeeded';
    exception when insufficient_privilege then
        if sqlstate <> '42501' then raise; end if;
        raise notice 'unauthenticated sync_apply rejected: % %', sqlstate, sqlerrm;
    end;

    foreach v_table in array array['custom_exercises', 'routines', 'sessions'] loop
        execute format('select count(*) from public.%I', v_table) into v_count;
        if v_count <> 0 then
            raise exception 'unauthenticated select saw % rows in %', v_count, v_table;
        end if;
    end loop;
    raise notice 'unauthenticated authenticated-role select sees 0 rows: ok';
end $$;

reset role;
set local role anon;

do $$
declare
    v_table text;
begin
    foreach v_table in array array['custom_exercises', 'routines', 'sessions'] loop
        begin
            execute format('select count(*) from public.%I', v_table);
            raise exception 'anon select unexpectedly succeeded on %', v_table;
        exception when insufficient_privilege then
            if sqlstate <> '42501' then raise; end if;
            raise notice 'anon select denied on %: % %', v_table, sqlstate, sqlerrm;
        end;

        begin
            execute format(
                'insert into public.%I (id, user_id, data, schema_version, updated_at, updated_by) '
                'values (%L::uuid, %L::uuid, %L::jsonb, 1, %L::timestamptz, %L::uuid)',
                v_table,
                '00000000-0000-4000-8000-000000000085',
                '00000000-0000-4000-8000-0000000000b8',
                '{"name":"anon direct"}',
                '2026-12-26T11:00:00.000Z',
                '00000000-0000-4000-8000-0000000000d8'
            );
            raise exception 'anon insert unexpectedly succeeded on %', v_table;
        exception when insufficient_privilege then
            if sqlstate <> '42501' then raise; end if;
            raise notice 'anon insert denied on %: % %', v_table, sqlstate, sqlerrm;
        end;

        begin
            execute format(
                'update public.%I set data = %L::jsonb where user_id = %L::uuid',
                v_table,
                '{"name":"anon tampered"}',
                '00000000-0000-4000-8000-0000000000a8'
            );
            raise exception 'anon update unexpectedly succeeded on %', v_table;
        exception when insufficient_privilege then
            if sqlstate <> '42501' then raise; end if;
            raise notice 'anon update denied on %: % %', v_table, sqlstate, sqlerrm;
        end;

        begin
            execute format(
                'delete from public.%I where user_id = %L::uuid',
                v_table,
                '00000000-0000-4000-8000-0000000000a8'
            );
            raise exception 'anon delete unexpectedly succeeded on %', v_table;
        exception when insufficient_privilege then
            if sqlstate <> '42501' then raise; end if;
            raise notice 'anon delete denied on %: % %', v_table, sqlstate, sqlerrm;
        end;
    end loop;

    begin
        perform 1 from public.sync_apply(
            'custom_exercises',
            '00000000-0000-4000-8000-000000000084'::uuid,
            '{}'::jsonb,
            1,
            '2026-12-26T11:00:00.000Z'::timestamptz,
            null,
            '00000000-0000-4000-8000-0000000000d8'::uuid
        );
        raise exception 'anon sync_apply unexpectedly succeeded';
    exception when insufficient_privilege then
        if sqlstate <> '42501' then raise; end if;
        raise notice 'anon sync_apply denied: % %', sqlstate, sqlerrm;
    end;
end $$;

reset role;
select check_name, 'PASS' as result
from (values
    (1, 'A1: user A seeds via sync_apply (all three aggregate kinds)'),
    (2, 'A2: user A selects own rows only'),
    (3, 'B1: user B two-user select isolation before push'),
    (4, 'B2: user B direct insert/update/delete denied on all three tables'),
    (5, 'B3: user B sync_apply ownership/cross-user protection'),
    (6, 'B4: user B post-push select isolation'),
    (7, 'OWNER: A/B rows separate and A data unchanged'),
    (8, 'UNAUTH: authenticated role without claims sync_apply rejected'),
    (9, 'UNAUTH: authenticated role without claims sees zero rows'),
    (10, 'ANON: select/insert/update/delete/sync_apply denied on all tables')
) as checks(seq, check_name)
order by seq;
rollback;
