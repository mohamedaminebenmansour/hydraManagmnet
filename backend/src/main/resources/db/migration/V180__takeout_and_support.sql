-- T201 (D311, docs/modules/platform/partir-et-support.md): the company leaves with its data, and the support looks only when the gérant opens the door.

-- PA1. Who asked for the data of the company, when, and how much left. Never changed after the end.
create table data_takeout (
  id          uuid primary key,
  org_id      uuid not null references organization (id),
  asked_by    uuid not null references app_user (id),
  asked_at    timestamptz not null default now(),
  taken_at    timestamptz,
  lists       integer check (lists >= 0),
  lines       bigint check (lines >= 0),
  files       integer check (files >= 0),
  missing     integer check (missing >= 0),
  bytes       bigint check (bytes >= 0)
);
create index ix_data_takeout_org on data_takeout (org_id, asked_at desc);
create index ix_data_takeout_by on data_takeout (asked_by);

-- PS1. One person of the support by company, never active: nobody can choose it, notify it or give it a step. It only carries the rights of the open access.
alter table app_user add column is_support boolean not null default false;
create unique index uq_app_user_support on app_user (org_id) where is_support;
alter table app_user add constraint chk_app_user_support check (not is_support or (not is_active and not is_owner));

create table support_access (
  id          uuid primary key,
  org_id      uuid not null references organization (id),
  reason      text not null check (length(btrim(reason)) between 3 and 300),
  role_id     uuid not null references role (id),
  project_id  uuid references project (id),
  code_hash   text not null,
  opened_by   uuid not null references app_user (id),
  opened_at   timestamptz not null default now(),
  ends_at     timestamptz not null,
  closed_at   timestamptz,
  closed_by   uuid references app_user (id),
  entered_at  timestamptz,
  entered_by  text check (length(entered_by) <= 80),
  constraint chk_support_access_hours check (ends_at > opened_at and ends_at <= opened_at + interval '24 hours'),
  constraint chk_support_access_closed check (closed_by is null or closed_at is not null)
);
comment on column support_access.closed_by is 'null with closed_at: the hour came, HYDRA closed it alone.';
create unique index uq_support_access_open on support_access (org_id) where closed_at is null;
create unique index uq_support_access_code on support_access (code_hash);
create index ix_support_access_org on support_access (org_id, opened_at desc);
create index ix_support_access_role on support_access (role_id);
create index ix_support_access_project on support_access (project_id) where project_id is not null;
create index ix_support_access_by on support_access (opened_by);
create index ix_support_access_closed_by on support_access (closed_by) where closed_by is not null;

-- PS5. What the support looked at.
create table support_view (
  org_id     uuid not null references organization (id),
  access_id  uuid not null references support_access (id),
  place      text not null check (length(place) <= 200),
  times      integer not null default 1,
  first_at   timestamptz not null default now(),
  last_at    timestamptz not null default now(),
  primary key (access_id, place)
);
create index ix_support_view_org on support_view (org_id);

do $$
declare t text;
begin
  foreach t in array array['data_takeout', 'support_access', 'support_view'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
grant select, insert, update on data_takeout, support_access, support_view to hydra_app;

-- The support has no company before the code: like hydra_login_lookup, this function answers for one exact code and nothing else.
create function hydra_support_lookup(p_hash text)
  returns table (id uuid, org_id uuid, email text)
  language sql stable security definer
  set search_path = public, pg_temp
as $$
  select a.id, a.org_id, u.email from support_access a join app_user u on u.org_id = a.org_id and u.is_support
   where a.code_hash = p_hash and a.closed_at is null and a.ends_at > now()
$$;
revoke all on function hydra_support_lookup(text) from public;
do $$
declare r text;
begin
  foreach r in array array['anon', 'authenticated', 'service_role'] loop
    if exists (select 1 from pg_roles where rolname = r) then execute format('revoke all on function hydra_support_lookup(text) from %I', r); end if;
  end loop;
end $$;
grant execute on function hydra_support_lookup(text) to hydra_app;

select hydra_enable_history('data_takeout');
select hydra_enable_history('support_access');
create or replace function hydra_history_excluded() returns text[]
  language sql immutable
as $$ select array[
  'change_log',                   -- the history itself
  'event_log', 'domain_event',    -- already append-only journals
  'flyway_schema_history',        -- migrations
  'spring_session', 'spring_session_attributes',   -- HTTP sessions, change on every request
  'password_token',               -- one-time secrets
  'ctl_account', 'ctl_line', 'ctl_st_account', 'ctl_st_line', 'ctl_recap',
                                  -- Contrôle Excel archive: rebuilt in bulk at each import (ctl_import records the import)
  'answer_voice', 'site_message_part',   -- sounds; hidden, put back, deleted are in the journal of the message
  'sound_heard',                  -- itself a journal
  'voice_phone',                  -- a private number: erased is erased
  'push_device',                   -- the keys of a browser: erased is erased
  'support_view'                  -- itself a journal: what the support read (T201)
] $$;
