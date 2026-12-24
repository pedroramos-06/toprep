-- Task 13 direct table write revocation and grant checks.
-- Run: supabase db query --remote --yes --file docs/verification/sql/direct_writes.sql
begin;

insert into auth.users (id, email, aud, role)
values
    ('00000000-0000-4000-8000-0000000000a1', 'task13-a@example.invalid', 'authenticated', 'authenticated'),
    ('00000000-0000-4000-8000-0000000000b1', 'task13-b@example.invalid', 'authenticated', 'authenticated');

select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000a1","role":"authenticated"}', true);
set local role authenticated;
select * from public.sync_apply(
    'custom_exercises',
    '00000000-0000-4000-8000-000000000001'::uuid,
    '{"name":"A exercise"}'::jsonb,
    1,
    '2026-12-23T10:00:00.000Z'::timestamptz,
    null,
    '00000000-0000-4000-8000-0000000000d1'::uuid
);

reset role;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-0000000000b1","role":"authenticated"}', true);
set local role authenticated;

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
        raise exception 'unexpected insert success';
    exception when insufficient_privilege then
        raise notice 'direct insert denied: % %', sqlstate, sqlerrm;
    end;

    begin
        update public.custom_exercises
        set data = '{"name":"tampered"}'::jsonb
        where id = '00000000-0000-4000-8000-000000000001'::uuid;
        raise exception 'unexpected update success';
    exception when insufficient_privilege then
        raise notice 'direct update denied: % %', sqlstate, sqlerrm;
    end;

    begin
        delete from public.custom_exercises
        where id = '00000000-0000-4000-8000-000000000001'::uuid;
        raise exception 'unexpected delete success';
    exception when insufficient_privilege then
        raise notice 'direct delete denied: % %', sqlstate, sqlerrm;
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
        raise exception 'unexpected routines insert success';
    exception when insufficient_privilege then
        raise notice 'routines insert denied: % %', sqlstate, sqlerrm;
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
        raise exception 'unexpected sessions insert success';
    exception when insufficient_privilege then
        raise notice 'sessions insert denied: % %', sqlstate, sqlerrm;
    end;
end $$;

reset role;

select relname, relrowsecurity
from pg_class
where relnamespace = 'public'::regnamespace
  and relname in ('custom_exercises', 'routines', 'sessions')
order by relname;

select table_name, grantee, privilege_type
from information_schema.role_table_grants
where table_schema = 'public'
  and table_name in ('custom_exercises', 'routines', 'sessions')
  and grantee in ('anon', 'authenticated')
order by table_name, grantee, privilege_type;

rollback;
