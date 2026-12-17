-- F2: what hydra_app needs to run the app (see docs/core/DB-ROLES.md).
-- 1. Login-session tables owned by the migration, not created by the app at startup
--    (hydra_app may not create tables). Same definition as spring-session-jdbc's schema-postgresql.sql.
-- 2. SECURITY DEFINER functions for the few actions that run before any company is known.
--    Each returns or writes only what the action needs.

-- 1. Spring Session tables ----------------------------------------------------------------------
create table if not exists spring_session (
    primary_id            char(36) not null,
    session_id            char(36) not null,
    creation_time         bigint   not null,
    last_access_time      bigint   not null,
    max_inactive_interval int      not null,
    expiry_time           bigint   not null,
    principal_name        varchar(100),
    constraint spring_session_pk primary key (primary_id)
);
create unique index if not exists spring_session_ix1 on spring_session (session_id);
create index if not exists spring_session_ix2 on spring_session (expiry_time);
create index if not exists spring_session_ix3 on spring_session (principal_name);

create table if not exists spring_session_attributes (
    session_primary_id char(36)     not null,
    attribute_name     varchar(200) not null,
    attribute_bytes    bytea        not null,
    constraint spring_session_attributes_pk primary key (session_primary_id, attribute_name),
    constraint spring_session_attributes_fk foreign key (session_primary_id)
        references spring_session (primary_id) on delete cascade
);

grant select, insert, update, delete on spring_session, spring_session_attributes to hydra_app;

-- 2. Password-reset link: which company and user a token belongs to (any state; the caller
--    then works inside that company, where the policies apply).
create or replace function hydra_token_owner(p_token_hash text)
  returns table (org_id uuid, user_id uuid)
  language sql stable security definer
  set search_path = public, pg_temp
as $$
  select t.org_id, t.user_id from password_token t where t.token_hash = p_token_hash
$$;

-- 3. Events with no company (failed login, forgot-password request): only rows without org
--    can be written this way, so no company's journal can be forged.
create or replace function hydra_log_event_without_org(
    p_user_id uuid, p_action text, p_entity_type text, p_entity_id uuid, p_details jsonb)
  returns void
  language sql volatile security definer
  set search_path = public, pg_temp
as $$
  insert into event_log (org_id, user_id, action, entity_type, entity_id, details)
  values (null, p_user_id, p_action, p_entity_type, p_entity_id, p_details)
$$;

revoke all on function hydra_token_owner(text) from public;
revoke all on function hydra_log_event_without_org(uuid, text, text, uuid, jsonb) from public;
grant execute on function hydra_token_owner(text) to hydra_app;
grant execute on function hydra_log_event_without_org(uuid, text, text, uuid, jsonb) to hydra_app;

do $$
declare r text;
begin
  foreach r in array array['anon', 'authenticated', 'service_role'] loop
    if exists (select 1 from pg_roles where rolname = r) then
      execute format('revoke all on function hydra_token_owner(text) from %I', r);
      execute format('revoke all on function hydra_log_event_without_org(uuid, text, text, uuid, jsonb) from %I', r);
    end if;
  end loop;
end $$;
