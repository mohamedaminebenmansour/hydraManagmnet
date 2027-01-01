-- V230 — T408 (docs/modules/user/connexion-telephone.md, TP12): what a phone of the site says about itself, so that the office sees entries that do not leave.
-- Only the last state of each phone. Never a photo, a text, a position or an amount: numbers, yes or no, hours, and words of a closed list.
create table mobile_phone_state (
  phone_id      uuid primary key references mobile_phone(id),
  org_id        uuid not null references organization(id),
  received_at   timestamptz not null default now(),
  by_person     boolean not null,
  version       text check (length(version) <= 40),
  model         text check (length(model) <= 80),
  system        text check (length(system) <= 40),
  free_mb       int check (free_mb >= 0),
  camera        boolean,
  place         boolean,
  microphone    boolean,
  entries       int not null check (entries >= 0),
  files         int not null check (files >= 0),
  waiting_since timestamptz,
  stopped       int not null check (stopped >= 0),
  failures      jsonb not null default '[]' check (jsonb_typeof(failures) = 'array' and jsonb_array_length(failures) <= 5)
);
comment on column mobile_phone_state.camera is 'The right that the person gave to the app. Null: the phone does not know, or never asked.';
comment on column mobile_phone_state.entries is 'Entries still on the phone; files: photos and voices still on it; waiting_since: the oldest of them, by the clock of the server.';
comment on column mobile_phone_state.stopped is 'Entries and files that the server refused in the last 7 days: they never leave alone.';
comment on column mobile_phone_state.failures is '[{"what":"ENTRY|PHOTO|VOICE","why":"NETWORK|SERVER|REFUSED|GONE|OTHER","at":"…"}], the newest first.';
create index ix_mobile_phone_state_org on mobile_phone_state (org_id);

alter table mobile_phone_state enable row level security;
alter table mobile_phone_state force row level security;
create policy tenant_isolation on mobile_phone_state for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on mobile_phone_state to hydra_app;
select hydra_enable_history('mobile_phone_state');
