-- T439: one press of a person makes one thing, also when the answer was lost and the same press is sent again.
-- The page gives a number to the press; it is kept in the same transaction as what is made. No information about the work is here.
create table press_key (
  id         uuid primary key default gen_random_uuid(),
  org_id     uuid not null references organization(id),
  client_key uuid not null,
  created_by uuid not null references app_user(id),
  created_at timestamptz not null default now()
);
create unique index uq_press_key on press_key (org_id, client_key);
create index ix_press_key_age on press_key (org_id, created_at);
create index ix_press_key_by on press_key (created_by);

alter table press_key enable row level security;
alter table press_key force row level security;
create policy tenant_isolation on press_key for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));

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
  'site_worker_name',               -- a name can be erased for good (PT-9): it is never copied in the history
  'press_key'                     -- the number of a press, kept 7 days: what was made has its own history (T439)
] $$;
