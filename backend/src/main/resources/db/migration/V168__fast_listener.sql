-- V168 — T185 (docs/modules/field/ecouter-vite.md, D297): ten voices in ten minutes.
--   1. « Confier à… »: who gave the message to whom, when, with a word;
--   2. a person of a subcontractor has a name of his own: « Le chef (ST-A) »;
--   3. voice_phone: the number of a person who writes on WhatsApp. Optional, read only by who listens, never in the history nor in an export;
--   4. voice_setting.again_days: how far « Peut-être déjà demandé » looks back.

alter table site_message
  add column given_by   uuid references app_user(id),
  add column given_at   timestamptz,
  add column given_word text check (length(given_word) between 1 and 300),
  add constraint ck_site_message_given check ((given_by is null) = (given_at is null) and (given_by is not null or given_word is null)),
  drop constraint ck_site_message_sender,
  add constraint ck_site_message_sender check (num_nonnulls(sender_id, party_id, sender_name) = 1 or sender_id is null and party_id is not null and sender_name is not null);
comment on column site_message.given_by is '« Confier à… »: who gave it to held_by. Empty when held_by took it alone.';

-- « Le chef (ST-A) », or the only name there is.
create function hydra_speaker(p_user text, p_party text, p_name text) returns text language sql immutable as $$
  select coalesce(p_user, case when p_party is not null and p_name is not null then p_name || ' (' || p_party || ')' else coalesce(p_party, p_name) end)
$$;

alter table voice_setting add column again_days integer not null default 7 check (again_days between 1 and 60);

create table voice_phone (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  user_id     uuid references app_user(id),
  party_id    uuid references party(id),
  name        text,
  phone       text not null check (phone ~ '^[0-9]{8,15}$'),
  written_by  uuid not null references app_user(id),
  written_at  timestamptz not null default now(),
  constraint uq_voice_phone unique nulls not distinct (org_id, user_id, party_id, name)
);
comment on table voice_phone is 'The same person as sender_id, party_id and sender_name (small letters) of site_message. Read only by who listens to a message of this person.';
create index ix_voice_phone_user on voice_phone (user_id) where user_id is not null;
create index ix_voice_phone_party on voice_phone (party_id) where party_id is not null;
alter table voice_phone enable row level security;
alter table voice_phone force row level security;
create policy tenant_isolation on voice_phone for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update, delete on voice_phone to hydra_app;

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
  'answer_voice', 'site_message_part',   -- sounds, written once
  'voice_phone'                   -- a private number: erased is erased
] $$;

-- The same view as V166, with the new columns.
drop view site_message_now;
create view site_message_now with (security_invoker = true) as
select m.*,
       case m.status when 'OPEN' then m.waits_since < now() - make_interval(hours => case when m.urgent then coalesce(s.urgent_hours, 4) else coalesce(s.usual_hours, 24) end)
                     when 'ASKED' then m.waits_since < now() - interval '1 day' else false end as late
  from site_message m left join voice_setting s on s.org_id = m.org_id and s.project_id is null;
grant select on site_message_now to hydra_app;
