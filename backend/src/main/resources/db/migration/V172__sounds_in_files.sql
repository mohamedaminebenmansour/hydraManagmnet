-- V172 — T186 (docs/modules/field/sons-gardes.md, D300): the sounds live in the file storage; « Message privé »; how long.
--   1. site_message_part: where the file is, hidden, erased, and « playable », the one word the other pages ask;
--   2. a trigger: the fingerprint never changes, a copy leaves the database only for a file, a deleted sound never comes back;
--   3. sound_heard: who heard it, once a day;
--   4. voice_setting: after how many months, empty = never.

alter table site_message_part
  add column storage_key  text check (length(storage_key) between 10 and 300),
  add column size_bytes   integer check (size_bytes between 1 and 2097152),
  add column hidden_at    timestamptz,
  add column hidden_by    uuid references app_user(id),
  add column hidden_why   text check (length(trim(hidden_why)) between 3 and 300),
  add column erased_at    timestamptz,
  add column erased_by    uuid references app_user(id),
  add column playable     boolean not null generated always as (sha256 is not null and hidden_at is null and erased_at is null) stored,
  drop constraint ck_site_message_part_one,
  drop constraint ck_site_message_part_sound,
  add constraint ck_site_message_part_one check (num_nonnulls(words, sha256, document_id) = 1),
  add constraint ck_site_message_part_sound check ((sha256 is null) = (content_type is null) and (sha256 is not null or num_nonnulls(content, storage_key, size_bytes, hidden_at, erased_at) = 0)),
  add constraint ck_site_message_part_place check (sha256 is null or erased_at is not null and content is null or erased_at is null and num_nonnulls(content, storage_key) = 1),
  add constraint ck_site_message_part_hidden check (num_nonnulls(hidden_at, hidden_by, hidden_why) in (0, 3)),
  add constraint ck_site_message_part_erased check (erased_at is not null or erased_by is null);
update site_message_part set size_bytes = octet_length(content) where content is not null;
comment on column site_message_part.storage_key is 'The file of the sound. After a deletion it stays until the file is really gone, then it is empty.';
comment on column site_message_part.erased_by is 'Empty with erased_at: deleted by the delay of the company.';
comment on table site_message_part is 'The original sound is the proof (VOX-01): its fingerprint never changes. HYDRA never listens to it (D160). It moves from the database to a file (T186), is hidden, or deleted by the gérant.';
create index ix_site_message_part_move on site_message_part (org_id) where content is not null;
create index ix_site_message_part_gone on site_message_part (org_id) where erased_at is not null and storage_key is not null;
create index ix_site_message_part_hidden_by on site_message_part (hidden_by) where hidden_by is not null;
create index ix_site_message_part_erased_by on site_message_part (erased_by) where erased_by is not null;
grant update (content, storage_key, size_bytes, hidden_at, hidden_by, hidden_why, erased_at, erased_by) on site_message_part to hydra_app;

create function hydra_sound_guard() returns trigger language plpgsql as $$
begin
  if old.sha256 is distinct from new.sha256 or old.content_type is distinct from new.content_type or old.words is distinct from new.words or old.document_id is distinct from new.document_id
     or old.message_id <> new.message_id or old.way <> new.way then raise exception 'HYDRA:SOUND_FIXED:Un message du chantier ne change pas.'; end if;
  if old.erased_at is not null and (new.erased_at is distinct from old.erased_at or new.content is not null or new.storage_key is not null and new.storage_key is distinct from old.storage_key) then
    raise exception 'HYDRA:SOUND_ERASED:Un son supprimé ne revient pas.';
  end if;
  if new.erased_at is null and (old.storage_key is not null and new.storage_key is distinct from old.storage_key or new.content is not null and new.content is distinct from old.content) then
    raise exception 'HYDRA:SOUND_FIXED:Le fichier d''un son ne change pas.';
  end if;
  return new;
end $$;
create trigger sound_guard before update on site_message_part for each row execute function hydra_sound_guard();

create table sound_heard (
  org_id      uuid not null references organization(id),
  message_id  uuid not null references site_message(id),
  user_id     uuid not null references app_user(id),
  day         date not null,
  first_at    timestamptz not null default now(),
  primary key (message_id, user_id, day)
);
comment on table sound_heard is 'Who heard a sound of a message, once a day (SK4). Read by the gérant only.';
create index ix_sound_heard_org on sound_heard (org_id);
create index ix_sound_heard_user on sound_heard (user_id);
alter table sound_heard enable row level security;
alter table sound_heard force row level security;
create policy tenant_isolation on sound_heard for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on sound_heard to hydra_app;

alter table voice_setting
  add column erase_months integer check (erase_months between 1 and 120),
  add column erase_from   date,
  add constraint ck_voice_setting_erase check ((erase_months is null) = (erase_from is null) and (erase_months is null or project_id is null));
comment on column voice_setting.erase_months is 'Empty = never (SK2). erase_from: the first day of the deletion, seven days after the choice.';

grant delete on answer_voice to hydra_app;   -- the same delay (SK2); nothing else deletes one

-- The sounds that the delay may delete today: finished long enough, and nothing about them is still discussed (SK3).
create function hydra_old_sounds(p_org uuid, p_months integer) returns table (part_id uuid, message_id uuid) language sql stable as $$
  select c.id, m.id from site_message m join site_message_part c on c.message_id = m.id and c.sha256 is not null and c.erased_at is null
   where m.org_id = p_org and m.ended_at < now() - make_interval(months => p_months)
     and not exists (select 1 from site_message_link l join site_request_now r on r.id = l.target_id where l.message_id = m.id and l.kind = 'NEED' and r.state in ('DECIDE', 'SERVE'))
     and not exists (select 1 from site_message_link l join ticket t on t.id = l.target_id where l.message_id = m.id and l.kind = 'PROBLEM' and t.status not in ('CLOSED', 'CANCELLED'))
     and not exists (select 1 from sub_dispute d join sub_contract s on s.id = d.contract_id where d.org_id = m.org_id and d.status = 'OPEN' and s.project_id = m.project_id and s.party_id = m.party_id)
$$;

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
  'push_device'                   -- the keys of a browser: erased is erased
] $$;
