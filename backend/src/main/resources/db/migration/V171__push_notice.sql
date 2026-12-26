-- V171 — T184 (docs/modules/platform/prevenu.md, D299): a notice on the device when something waits.
--   1. push_device: a browser where this person said yes. Deleted at sign-out and when the service says « gone »;
--   2. notice_setting: may it leave, and at what hours;
--   3. notice_sent: one line per thing already told, so nothing is told twice.

create table push_device (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  user_id      uuid not null references app_user(id),
  endpoint     text not null check (length(endpoint) between 20 and 2000 and endpoint like 'https://%'),
  p256dh       text not null check (length(p256dh) between 80 and 100),
  auth         text not null check (length(auth) between 20 and 30),
  name         text not null check (length(name) between 1 and 80),
  created_at   timestamptz not null default now(),
  told_at      timestamptz,
  removed_at   timestamptz,
  constraint uq_push_device_endpoint unique (endpoint)
);
comment on table push_device is 'Endpoint and keys come from the browser: with them anybody could write on this screen. Never in an answer, a log, the history or an export.';
comment on column push_device.removed_at is 'Removed from the list by another device: told nothing. The line waits for the visit of this browser, which then forgets its yes, and is deleted.';
create index ix_push_device_user on push_device (org_id, user_id);
create index ix_push_device_person on push_device (user_id);
alter table push_device enable row level security;
alter table push_device force row level security;
create policy tenant_isolation on push_device for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update, delete on push_device to hydra_app;

alter table notice_setting
  add column push_on     boolean not null default true,
  add column push_from   time not null default '07:00',
  add column push_to     time not null default '19:00',
  add column push_sunday boolean not null default false,
  add constraint ck_notice_setting_push check (push_from < push_to);

alter table notice_sent
  add column item text check (length(item) between 1 and 120),
  drop constraint notice_sent_kind_check,
  add constraint notice_sent_kind_check check (kind in ('DAILY', 'MONDAY', 'PUSH')),
  add constraint ck_notice_sent_item check ((kind = 'PUSH') = (item is not null)),
  drop constraint notice_sent_org_id_kind_day_user_id_key;
comment on column notice_sent.item is 'PUSH: the thing already told, « URGENT:<id>:<hour> ». Never a name.';
create unique index uq_notice_sent_day on notice_sent (org_id, kind, day, user_id) where item is null;
create unique index uq_notice_sent_item on notice_sent (org_id, user_id, item) where item is not null;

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
  'voice_phone',                  -- a private number: erased is erased
  'push_device'                   -- the keys of a browser: erased is erased
] $$;

-- This browser is now for p_user: the line of the person who had it goes away, also when he is of another company (no company sees the lines of another one).
-- Only who holds the address can ask it, and the address is a secret of the browser.
create function hydra_push_free(p_endpoint text, p_user uuid) returns void language sql security definer set search_path = public, pg_temp as $$
  delete from push_device where endpoint = p_endpoint and user_id <> p_user
$$;
revoke all on function hydra_push_free(text, uuid) from public;
grant execute on function hydra_push_free(text, uuid) to hydra_app;
