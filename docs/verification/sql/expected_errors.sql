-- Task 13 sync_apply validation and unauthenticated/anon checks.
-- Run: supabase db query --remote --yes --file docs/verification/sql/expected_errors.sql
begin;

insert into auth.users (id, email, aud, role)
values ('00000000-0000-4000-8000-0000000000a1', 'task13-a@example.invalid', 'authenticated', 'authenticated');

select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000a1","role":"authenticated"}', true);
set local role authenticated;

do $$
begin
    begin
        perform 1 from public.sync_apply(
            'users',
            '00000000-0000-4000-8000-000000000003'::uuid,
            '{}'::jsonb,
            1,
            '2026-12-23T11:00:00.000Z'::timestamptz,
            null,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        raise exception 'unsupported kind unexpectedly succeeded';
    exception when invalid_parameter_value then
        if sqlstate <> '22023' then raise exception 'unexpected sqlstate %', sqlstate; end if;
        raise notice 'unsupported kind rejected: % %', sqlstate, sqlerrm;
    end;

    begin
        perform 1 from public.sync_apply(
            'custom_exercises',
            '00000000-0000-4000-8000-000000000004'::uuid,
            '{}'::jsonb,
            0,
            '2026-12-23T11:00:00.000Z'::timestamptz,
            null,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        raise exception 'schema_version=0 unexpectedly succeeded';
    exception when invalid_parameter_value then
        if sqlstate <> '22023' then raise exception 'unexpected sqlstate %', sqlstate; end if;
        raise notice 'schema_version=0 rejected: % %', sqlstate, sqlerrm;
    end;

    begin
        perform 1 from public.sync_apply(
            'custom_exercises',
            null::uuid,
            '{}'::jsonb,
            1,
            '2026-12-23T11:00:00.000Z'::timestamptz,
            null,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        raise exception 'null id unexpectedly succeeded';
    exception when null_value_not_allowed then
        if sqlstate <> '22004' then raise exception 'unexpected sqlstate %', sqlstate; end if;
        raise notice 'null id rejected: % %', sqlstate, sqlerrm;
    end;
end $$;

-- Authenticated role with empty claims has no auth.uid().
reset role;
select set_config('request.jwt.claims', '', true);
set local role authenticated;
do $$
begin
    begin
        perform 1 from public.sync_apply(
            'custom_exercises',
            '00000000-0000-4000-8000-000000000004'::uuid,
            '{}'::jsonb,
            1,
            '2026-12-23T11:00:00.000Z'::timestamptz,
            null,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        raise exception 'unauthenticated sync_apply unexpectedly succeeded';
    exception when insufficient_privilege then
        if sqlstate <> '42501' then raise exception 'unexpected sqlstate %', sqlstate; end if;
        raise notice 'unauthenticated sync_apply rejected: % %', sqlstate, sqlerrm;
    end;
end $$;

-- Anon cannot execute sync_apply or read aggregate tables.
reset role;
set local role anon;
do $$
begin
    begin
        perform 1 from public.sync_apply(
            'custom_exercises',
            '00000000-0000-4000-8000-000000000004'::uuid,
            '{}'::jsonb,
            1,
            '2026-12-23T11:00:00.000Z'::timestamptz,
            null,
            '00000000-0000-4000-8000-0000000000d1'::uuid
        );
        raise exception 'anon sync_apply unexpectedly succeeded';
    exception when insufficient_privilege then
        raise notice 'anon sync_apply denied: % %', sqlstate, sqlerrm;
    end;

    begin
        perform 1 from public.custom_exercises;
        raise exception 'anon select unexpectedly succeeded';
    exception when insufficient_privilege then
        raise notice 'anon select denied: % %', sqlstate, sqlerrm;
    end;
end $$;

reset role;
rollback;
