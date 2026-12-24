-- TopRep storage: public-read `exercise-media` bucket.
--
-- Built-in exercise media is served to signed-out and signed-in users. The
-- bucket is public and only a select policy is created; storage.objects has
-- RLS enabled by Supabase, and with no insert/update/delete policies writes
-- are restricted to service_role/dashboard (service role bypasses RLS).

insert into storage.buckets (id, name, public)
values ('exercise-media', 'exercise-media', true)
on conflict (id) do update
set
    name = excluded.name,
    public = excluded.public;

drop policy if exists exercise_media_public_read on storage.objects;

create policy exercise_media_public_read
    on storage.objects
    for select
    to anon, authenticated
    using (bucket_id = 'exercise-media');
