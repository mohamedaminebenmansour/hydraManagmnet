-- V182 — T215 and T216 (docs/modules/field/pointage.md PT-5 to PT-12, D313): the names of our own employees on the sheet of the day.
--   1. crew_setting: off until the gérant switches it on (OM1);
--   2. site_worker: a person of ours, with a trade; the name stands alone in site_worker_name, so that it can be erased for good;
--   3. site_day_worker: present, half a day or absent, on one sheet;
--   4. site_day_line.named: the lines made by the names. Nobody types both.

create table crew_setting (
  org_id      uuid primary key references organization(id),
  names       boolean not null default false,
  changed_by  uuid not null references app_user(id),
  changed_at  timestamptz not null default now()
);
comment on table crew_setting is 'No line = off. Switched on by the gérant, who says that the people were told and the declaration of personal data made (OM1).';

create table site_worker (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  resource_id  uuid not null references site_resource(id),
  archived_at  timestamptz,
  erased_at    timestamptz,
  version      integer not null default 0,
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  updated_by   uuid references app_user(id),
  updated_at   timestamptz,
  constraint chk_site_worker_erased check (erased_at is null or archived_at is not null)
);
comment on table site_worker is 'One of our own employees: a trade, and a name kept apart. Never a person of a subcontractor, never an identity number, a phone, a photo, a position or a wage (D313).';
create index ix_site_worker_org on site_worker (org_id) where archived_at is null;
create index ix_site_worker_resource on site_worker (resource_id);

create table site_worker_name (
  worker_id  uuid primary key references site_worker(id),
  org_id     uuid not null references organization(id),
  name       text not null check (length(trim(name)) between 2 and 60)
);
comment on table site_worker_name is 'Deleted when the name is erased. Not in the history on purpose.';
create unique index uq_site_worker_name on site_worker_name (org_id, lower(name));

create table site_day_worker (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  day_id       uuid not null references site_day(id),
  worker_id    uuid not null references site_worker(id),
  resource_id  uuid not null references site_resource(id),
  mark         text not null check (mark in ('PRESENT', 'HALF', 'ABSENT')),
  hours        numeric(18,4) not null check (hours >= 0 and hours <= 24),
  article_id   uuid references project_article(id),
  constraint chk_site_day_worker_hours check ((mark = 'ABSENT') = (hours = 0)),
  constraint uq_site_day_worker unique (day_id, worker_id)
);
create index ix_site_day_worker_worker on site_day_worker (org_id, worker_id);
create index ix_site_day_worker_resource on site_day_worker (resource_id);
create index ix_site_day_worker_article on site_day_worker (article_id) where article_id is not null;

alter table site_day_line add column named boolean not null default false;
comment on column site_day_line.named is 'Made by the names of site_day_worker, never typed.';

do $$
declare t text;
begin
  foreach t in array array['crew_setting', 'site_worker', 'site_worker_name', 'site_day_worker'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
grant select, insert, update on crew_setting, site_worker to hydra_app;
grant select, insert, update, delete on site_worker_name to hydra_app;
grant select, insert, delete on site_day_worker to hydra_app;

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
  'support_view',                 -- itself a journal: what the support read (T201)
  'site_worker_name'               -- a name can be erased for good (PT-9): it is never copied in the history
] $$;

select hydra_enable_history('crew_setting');
select hydra_enable_history('site_worker');
select hydra_enable_history('site_day_worker', 'day_id');
