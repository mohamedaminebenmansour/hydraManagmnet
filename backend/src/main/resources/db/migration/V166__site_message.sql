-- V166 — T176 (docs/modules/field/a-ecouter.md, D293): « À écouter ». The site keeps talking, HYDRA collects, one person listens.
--   1. site_message: a voice, a message of WhatsApp or a call. Alone it changes nothing (VM-1);
--   2. site_message_part: its sounds, words and photos, and the exchange that follows. Only added;
--   3. site_message_link: what it became;
--   4. voice_setting: who listens, and after how long it is late;
--   5. who hears it, and whose turn it is.

create table voice_setting (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  project_id    uuid references project(id),
  listener_id   uuid references app_user(id),
  urgent_hours  integer not null default 4 check (urgent_hours between 1 and 240),
  usual_hours   integer not null default 24 check (usual_hours between 1 and 240),
  constraint uq_voice_setting unique nulls not distinct (org_id, project_id)
);
comment on table voice_setting is 'One line for the company (project_id empty: listener and hours), one per chantier that has its own listener (its hours are not read).';
create index ix_voice_setting_project on voice_setting (project_id) where project_id is not null;

create table site_message (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  source       text not null check (source in ('SAID', 'WHATSAPP', 'CALL')),
  sender_id    uuid references app_user(id),
  party_id     uuid references party(id),
  sender_name  text check (length(trim(sender_name)) between 2 and 120),
  kind         text check (kind in ('MATERIAL', 'MACHINE', 'PEOPLE', 'PROBLEM', 'DANGER')),
  urgent       boolean not null default false,
  said_at      timestamptz not null,
  said_how     text not null check (said_how in ('PHONE', 'FILE', 'PERSON')),
  added_by     uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  status       text not null default 'OPEN' check (status in ('OPEN', 'ASKED', 'DONE', 'ANSWERED', 'CLOSED')),
  waits_since  timestamptz not null default now(),
  held_by      uuid references app_user(id),
  held_at      timestamptz,
  heard_by     uuid references app_user(id),
  heard_at     timestamptz,
  ended_by     uuid references app_user(id),
  ended_at     timestamptz,
  end_reason   text check (length(end_reason) <= 500),
  constraint ck_site_message_sender check (num_nonnulls(sender_id, party_id, sender_name) = 1),
  constraint ck_site_message_ended check ((status in ('DONE', 'ANSWERED', 'CLOSED')) = (ended_at is not null)),
  constraint ck_site_message_closed check (status <> 'CLOSED' or length(trim(end_reason)) > 0)
);
comment on column site_message.said_how is 'Where the hour comes from: the clock of the phone that recorded it, the name of the file, or a person who typed it.';
comment on column site_message.waits_since is 'Since when somebody must act: received, then asked, then answered by the sender.';
create index ix_site_message_site on site_message (org_id, project_id, created_at desc);
create index ix_site_message_waits on site_message (org_id, status) where status in ('OPEN', 'ASKED');
create index ix_site_message_sender on site_message (org_id, sender_id) where sender_id is not null;
create index ix_site_message_party on site_message (org_id, party_id) where party_id is not null;
create index ix_site_message_added on site_message (org_id, added_by);

create table site_message_part (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  message_id    uuid not null references site_message(id),
  position      integer not null,
  way           text not null check (way in ('IN', 'ASK', 'ANSWER')),
  words         text check (length(words) between 1 and 2000),
  content_type  text check (content_type in ('audio/mp4', 'audio/webm', 'audio/ogg')),
  content       bytea check (octet_length(content) between 1 and 2097152),
  sha256        text,
  document_id   uuid references document(id),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  constraint ck_site_message_part_one check (num_nonnulls(words, content, document_id) = 1),
  constraint ck_site_message_part_sound check (num_nonnulls(content, content_type, sha256) in (0, 3)),
  constraint uq_site_message_part unique (message_id, position)
);
create index ix_site_message_part_sound on site_message_part (org_id, sha256) where sha256 is not null;
create index ix_site_message_part_document on site_message_part (document_id) where document_id is not null;
comment on table site_message_part is 'The original sound is the proof (VOX-01): written once, no right to update or delete. HYDRA never listens to it (D160).';

create table site_message_link (
  message_id  uuid not null references site_message(id),
  target_id   uuid not null,
  org_id      uuid not null references organization(id),
  kind        text not null check (kind in ('NEED', 'PROBLEM')),
  known       boolean not null default false,
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now(),
  primary key (message_id, target_id)
);
comment on column site_message_link.known is 'True: it existed before, the message was joined to it. False: made from the message.';
create index ix_site_message_link_target on site_message_link (org_id, target_id);

do $$
declare t text;
begin
  foreach t in array array['voice_setting', 'site_message', 'site_message_part', 'site_message_link'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
grant select, insert, update on voice_setting to hydra_app;
grant select, insert, update on site_message to hydra_app;
grant select, insert on site_message_part to hydra_app;
grant select, insert on site_message_link to hydra_app;

-- No history on the parts: written once, and the message itself has its history.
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
  'answer_voice', 'site_message_part'   -- sounds, written once
] $$;
select hydra_enable_history('voice_setting');
select hydra_enable_history('site_message');
select hydra_enable_history('site_message_link', 'message_id');

-- Where it is. Late: nobody finished it in the time the company chose; a question without an answer: one day.
create view site_message_now with (security_invoker = true) as
select m.*,
       case m.status when 'OPEN' then m.waits_since < now() - make_interval(hours => case when m.urgent then coalesce(s.urgent_hours, 4) else coalesce(s.usual_hours, 24) end)
                     when 'ASKED' then m.waits_since < now() - interval '1 day' else false end as late
  from site_message m left join voice_setting s on s.org_id = m.org_id and s.project_id is null;
grant select on site_message_now to hydra_app;

-- The right -------------------------------------------------------------------------------------------------------------------
insert into permission (id, description) values ('VOICE_LISTEN', 'Écouter les messages du chantier et en faire des demandes ou des problèmes') on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select distinct role_id, 'VOICE_LISTEN' from role_permission where permission_id = 'FIELD_CHECK'
on conflict (role_id, permission_id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, 'VOICE_LISTEN' from role r where r.org_id is null and r.code in ('OWNER', 'BUREAU', 'ACHAT', 'MAGASIN', 'CHEF_CHANTIER')
on conflict (role_id, permission_id) do nothing;

-- Who may work on the messages of a chantier.
create function hydra_listens(p_project uuid, p_user uuid) returns boolean language sql stable as $$
  select exists (select 1 from app_user u where u.id = p_user and u.is_owner)
      or hydra_has_permission(p_user, 'VOICE_LISTEN') and hydra_sees_project(p_project, p_user, 'VOICE_LISTEN')
$$;

-- Whose turn it is: who holds it, else the listener of the chantier, else the one of the company, else everybody who may; when nobody may, the gérant.
-- A person who is away or gone, or who lost the right, is passed over.
create function hydra_message_turn(p_project uuid, p_held uuid, p_user uuid) returns boolean language sql stable as $$
  with able as (
    select u.id, case when u.id = p_held then 0
                      when u.id = (select s.listener_id from voice_setting s where s.org_id = p.org_id and s.project_id = p.id) then 1
                      when u.id = (select s.listener_id from voice_setting s where s.org_id = p.org_id and s.project_id is null) then 2
                      else 3 end as rank, u.is_owner
      from project p join app_user u on u.org_id = p.org_id and u.is_active and (u.absent_until is null or u.absent_until < current_date)
     where p.id = p_project and hydra_listens(p.id, u.id)),
  first as (select min(rank) as rank from able where rank < 3 or not is_owner)
  select case when (select rank from first) is null then exists (select 1 from app_user u where u.id = p_user and u.is_owner)
              else exists (select 1 from able a where a.id = p_user and a.rank = (select rank from first) and (a.rank < 3 or not a.is_owner)) end
$$;

-- Who hears it: who said it, who added it, who listens on this chantier, and who decides or serves a request made from it. Nobody else (VM-10).
create function hydra_sees_message(p_message uuid, p_user uuid) returns boolean language sql stable as $$
  select exists (select 1 from site_message m join app_user u on u.id = p_user and u.org_id = m.org_id
                  where m.id = p_message and (m.sender_id = u.id or m.added_by = u.id or hydra_listens(m.project_id, u.id)
                        or exists (select 1 from site_message_link l where l.message_id = m.id and l.kind = 'NEED' and hydra_sees_request(l.target_id, u.id))))
$$;

-- The rights are read at login.
delete from spring_session;
