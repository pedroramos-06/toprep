-- Grant service_role the least-privilege table access needed by the
-- delete-account Edge Function.
--
-- The foundation schema revoked table privileges from client roles, but the
-- linked project left service_role with only maintenance-level privileges
-- (relacl service_role=Dxtm/postgres), so PostgREST rejected the function's
-- row deletes with 42501 permission denied. Forward-grant SELECT and DELETE on
-- the three synced aggregate tables so the function can scope row deletion to
-- the verified caller's user_id before deleting the auth user. INSERT and
-- UPDATE remain withheld because account deletion does not need them.

grant select, delete on table public.custom_exercises to service_role;
grant select, delete on table public.routines to service_role;
grant select, delete on table public.sessions to service_role;
