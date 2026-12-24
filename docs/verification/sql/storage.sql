-- Task 13 exercise-media storage bucket DB-level checks.
-- Run: supabase db query --remote --yes --file docs/verification/sql/storage.sql
begin;

do $$
begin
    if not exists (
        select 1 from storage.buckets where id = 'exercise-media' and public = true
    ) then
        raise exception 'exercise-media public bucket missing';
    end if;
    raise notice 'S1 public bucket: ok';
end $$;

-- No write policy for anon/authenticated; direct inserts must fail RLS.
select set_config('request.jwt.claims', '', true);
set local role anon;
do $$
begin
    begin
        insert into storage.objects (bucket_id, name)
        values ('exercise-media', 'verification-probe-anon');
        raise exception 'anon storage insert unexpectedly succeeded';
    exception when insufficient_privilege then
        raise notice 'S2 anon insert denied: % %', sqlstate, sqlerrm;
    end;
end $$;

reset role;
set local role authenticated;
do $$
begin
    begin
        insert into storage.objects (bucket_id, name)
        values ('exercise-media', 'verification-probe-auth');
        raise exception 'authenticated storage insert unexpectedly succeeded';
    exception when insufficient_privilege then
        raise notice 'S2 authenticated insert denied: % %', sqlstate, sqlerrm;
    end;
end $$;

-- service_role can insert, and anon can read through the public-read policy.
reset role;
set local role service_role;
insert into storage.objects (bucket_id, name)
values ('exercise-media', 'verification-probe-service');

reset role;
set local role anon;
do $$
begin
    if not exists (
        select 1 from storage.objects
        where bucket_id = 'exercise-media' and name = 'verification-probe-service'
    ) then
        raise exception 'anon could not read public storage probe row';
    end if;
    raise notice 'S3 public read of service-role probe: ok';
end $$;

reset role;
rollback;
