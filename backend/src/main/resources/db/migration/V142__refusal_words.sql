-- V142 — T141 (docs/modules/field/refus.md, D263): a refusal that a person who does not read understands.
--   1. refuse_code: the reason of the list (answer/RefuseReason), said by the phone in its own language; refuse_reason keeps the French text;
--   2. answer_voice: what the office said with its voice, one per refusal.
alter table site_entry add column refuse_code text;
alter table site_entry add constraint chk_site_entry_refuse_code check (refuse_code is null or refuse_reason is not null);
-- The function of V126 with the new column of the decision.
create or replace function hydra_site_entry_guard() returns trigger language plpgsql as $$
declare
  decision text[] := array['status', 'decided_by', 'decided_at', 'refuse_reason', 'refuse_code', 'bl_id', 'movement_id', 'lot',
                           'article_key', 'article_id', 'article_label', 'done_quantity', 'done_uom', 'contract_id'];
begin
  if tg_op = 'DELETE' then
    raise exception 'SITE_ENTRY_FROZEN: une saisie de terrain ne se supprime pas' using errcode = 'P0001';
  end if;
  if tg_table_name = 'site_media' or old.status <> 'PENDING' or (to_jsonb(new) - decision) <> (to_jsonb(old) - decision) then
    raise exception 'SITE_ENTRY_FROZEN: une saisie de terrain ne se modifie pas, une correction est une nouvelle saisie'
      using errcode = 'P0001';
  end if;
  return new;
end $$;

alter table money_request add column refuse_code text;
alter table money_request add constraint chk_money_request_refuse_code check (refuse_code is null or refuse_reason is not null);

create table answer_voice (
  id           uuid primary key,                           -- the entry or the request of money that is refused
  org_id       uuid not null references organization(id),
  content_type text not null check (content_type in ('audio/mp4', 'audio/webm', 'audio/ogg')),
  content      bytea not null check (octet_length(content) between 1 and 2097152),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now()
);
create index ix_answer_voice_org on answer_voice (org_id);
alter table answer_voice enable row level security;
alter table answer_voice force row level security;
create policy tenant_isolation on answer_voice for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on answer_voice to hydra_app;
comment on table answer_voice is 'In the database, not in the files: a few per week, under 500 KB, and the refusal and its voice are kept together or not at all.';

-- No history on answer_voice: written once, never changed (no right to update or delete), and the refusal itself has its history.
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
  'answer_voice'                  -- a sound, written once
] $$;
