-- Task 13 LWW comparator checks.
-- Run: supabase db query --remote --yes --file docs/verification/sql/lww.sql
begin;

insert into auth.users (id, email, aud, role)
values ('00000000-0000-4000-8000-0000000000a1', 'task13-a@example.invalid', 'authenticated', 'authenticated');

select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000a1","role":"authenticated"}', true);
set local role authenticated;

do $$
declare
    v_row record;
    v_kind text;
    v_id uuid;
begin
    foreach v_kind in array array['custom_exercises', 'routines', 'sessions'] loop
        if v_kind = 'custom_exercises' then
            v_id := '00000000-0000-4000-8000-000000000001';
        elsif v_kind = 'routines' then
            v_id := '00000000-0000-4000-8000-000000000011';
        else
            v_id := '00000000-0000-4000-8000-000000000021';
        end if;

        -- T10 d1 init.
        select * into v_row
        from public.sync_apply(
            v_kind, v_id, '{"name":"A v1"}'::jsonb, 1,
            '2026-12-23T10:00:00.000Z'::timestamptz, null,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        if not found or v_row.updated_by is distinct from '00000000-0000-4000-8000-0000000000d1'::uuid then
            raise exception '% init failed: %', v_kind, row_to_json(v_row);
        end if;

        -- T12 d2 newer accepted.
        select * into v_row
        from public.sync_apply(
            v_kind, v_id, '{"name":"A v2"}'::jsonb, 1,
            '2026-12-23T12:00:00.000Z'::timestamptz, null,
            '00000000-0000-4000-8000-0000000000d2'::uuid
        );
        if not found or v_row.data is distinct from '{"name":"A v2"}'::jsonb
            or v_row.updated_by is distinct from '00000000-0000-4000-8000-0000000000d2'::uuid then
            raise exception '% L1 newer write failed: %', v_kind, row_to_json(v_row);
        end if;

        -- T10 d1 older rejected, returning canonical v2.
        select * into v_row
        from public.sync_apply(
            v_kind, v_id, '{"name":"A stale"}'::jsonb, 1,
            '2026-12-23T10:00:00.000Z'::timestamptz, null,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        if not found or v_row.data is distinct from '{"name":"A v2"}'::jsonb
            or v_row.updated_by is distinct from '00000000-0000-4000-8000-0000000000d2'::uuid then
            raise exception '% L2 older write was not rejected: %', v_kind, row_to_json(v_row);
        end if;

        -- Exact tie (T12, d2) is a no-op.
        select * into v_row
        from public.sync_apply(
            v_kind, v_id, '{"name":"A tie"}'::jsonb, 1,
            '2026-12-23T12:00:00.000Z'::timestamptz, null,
            '00000000-0000-4000-8000-0000000000d2'::uuid
        );
        if not found or v_row.data is distinct from '{"name":"A v2"}'::jsonb then
            raise exception '% L3 tie changed canonical row: %', v_kind, row_to_json(v_row);
        end if;

        -- Same timestamp, d3 > d2 wins.
        select * into v_row
        from public.sync_apply(
            v_kind, v_id, '{"name":"A d3"}'::jsonb, 1,
            '2026-12-23T12:00:00.000Z'::timestamptz, null,
            '00000000-0000-4000-8000-0000000000d3'::uuid
        );
        if not found or v_row.data is distinct from '{"name":"A d3"}'::jsonb then
            raise exception '% L4 device tie-break d3 failed: %', v_kind, row_to_json(v_row);
        end if;

        -- Same timestamp, d1 loses to d3.
        select * into v_row
        from public.sync_apply(
            v_kind, v_id, '{"name":"A d1"}'::jsonb, 1,
            '2026-12-23T12:00:00.000Z'::timestamptz, null,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        if not found or v_row.data is distinct from '{"name":"A d3"}'::jsonb then
            raise exception '% L4 device tie-break d1 failed: %', v_kind, row_to_json(v_row);
        end if;
    end loop;

    -- L5 tombstone for custom_exercises.
    select * into v_row
    from public.sync_apply(
        'custom_exercises',
        '00000000-0000-4000-8000-000000000001'::uuid,
        '{"name":"A d3"}'::jsonb,
        1,
        '2026-12-23T13:00:00.000Z'::timestamptz,
        '2026-12-23T13:00:00.000Z'::timestamptz,
        '00000000-0000-4000-8000-0000000000d3'::uuid
    );
    if not found or v_row.deleted_at is distinct from '2026-12-23T13:00:00.000Z'::timestamptz then
        raise exception 'L5 tombstone did not win: %', row_to_json(v_row);
    end if;
    select * into v_row
    from public.sync_apply(
        'custom_exercises',
        '00000000-0000-4000-8000-000000000001'::uuid,
        '{"name":"A resurrect"}'::jsonb,
        1,
        '2026-12-23T12:30:00.000Z'::timestamptz,
        null,
        '00000000-0000-4000-8000-0000000000d3'::uuid
    );
    if not found or v_row.deleted_at is distinct from '2026-12-23T13:00:00.000Z'::timestamptz
        or v_row.data is distinct from '{"name":"A d3"}'::jsonb then
        raise exception 'L5 older live update resurrected tombstone: %', row_to_json(v_row);
    end if;
    raise notice 'LWW checks: ok';
end $$;

rollback;
