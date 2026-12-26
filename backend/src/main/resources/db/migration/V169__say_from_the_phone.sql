-- V169 — T183 (docs/modules/field/dire-telephone.md, D298): « Dire » in the phone app.
--   1. site_message_phone: one sending of the phone, a message or the answer to a question. The files follow one by one;
--   2. site_message_part.phone_entry_id: with which sending this file came.

create table site_message_phone (
  id                uuid primary key,                      -- made by the phone: sending ten times = one
  org_id            uuid not null references organization(id),
  message_id        uuid not null references site_message(id),
  kind              text not null check (kind in ('MESSAGE', 'AGAIN', 'REPLY')),
  phone_id          uuid not null references mobile_phone(id),
  author_id         uuid not null references app_user(id),
  captured_at       timestamptz not null,
  received_at       timestamptz not null default now(),
  clock_gap_seconds integer,
  lat               numeric(9,6) check (lat between -90 and 90),
  lng               numeric(9,6) check (lng between -180 and 180),
  accuracy_m        numeric(8,1) check (accuracy_m >= 0),
  position_at       timestamptz,
  position_mocked   boolean not null default false,
  files_expected    int not null default 0 check (files_expected between 0 and 10),
  prints            text[] not null default '{}',
  constraint chk_site_message_phone_position check (num_nonnulls(lat, lng) in (0, 2))
);
comment on column site_message_phone.kind is 'AGAIN: its sounds are those of a message that is already here. REPLY: the answer to a question of the office.';
comment on column site_message_phone.prints is 'SHA-256 of its sounds, known before they arrive.';
create index ix_site_message_phone_message on site_message_phone (org_id, message_id);
create index ix_site_message_phone_author on site_message_phone (org_id, author_id, received_at desc);
create index ix_site_message_phone_phone on site_message_phone (phone_id);
alter table site_message_phone enable row level security;
alter table site_message_phone force row level security;
create policy tenant_isolation on site_message_phone for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on site_message_phone to hydra_app;
select hydra_enable_history('site_message_phone', 'message_id');

alter table site_message_part add column phone_entry_id uuid references site_message_phone(id);
create index ix_site_message_part_phone on site_message_part (phone_entry_id) where phone_entry_id is not null;
