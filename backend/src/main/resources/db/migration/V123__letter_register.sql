-- V123 — T95 (docs/modules/letter/spec.md, D233): the register of letters: a number by itself, the text, and the copy stamped by the one who received it.
-- « Not proven », « no answer » and « late » are never stored: tn.hydra.letter.LetterRules says them each time.

-- 1. The rules of the company (LR9). One row per company, made at the first change. -------------------------------------------------------------------------------
create table let_setting (
  org_id        uuid primary key references organization(id),
  prefix        text not null default 'COU' check (prefix ~ '^[A-Z0-9]{1,8}$'),
  in_prefix     text not null default 'ARR' check (in_prefix ~ '^[A-Z0-9]{1,8}$'),
  number_style  text not null default 'PREFIX_YEAR' check (number_style in ('PREFIX_YEAR', 'NUMBER_YEAR')),
  stamp_days    integer not null default 3 check (stamp_days between 0 and 365),
  answer_days   integer not null default 15 check (answer_days between 0 and 365),
  signatory     text not null default 'Le Gérant' check (length(trim(signatory)) between 2 and 120),
  version       integer not null default 0,
  updated_by    uuid references app_user(id),
  updated_at    timestamptz not null default now()
);
comment on column let_setting.number_style is 'PREFIX_YEAR: COU-2026-0021. NUMBER_YEAR: 021/2026.';

-- 2. The model texts: a list of the company (LR6). code: what a screen asks for (a stop, reserves…); null for a model the company added. ---------------------------
create table let_model (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  code        text check (length(code) <= 40),
  label       text not null check (length(trim(label)) between 2 and 80),
  subject     text not null check (length(trim(subject)) between 2 and 300),
  body        text not null check (length(trim(body)) between 2 and 8000),
  answer_days integer check (answer_days between 0 and 365),
  active      boolean not null default true,
  sort_order  integer not null default 0,
  updated_by  uuid references app_user(id),
  created_at  timestamptz not null default now(),
  updated_at  timestamptz
);
create unique index uq_let_model_label on let_model (org_id, lower(trim(label)));
create unique index uq_let_model_code on let_model (org_id, code) where code is not null;

-- 3. The letters. OUT: ours; its number is given when it is issued. IN: received; it takes its arrival number at once. -------------------------------------------------
create table let_letter (
  id             uuid primary key,
  org_id         uuid not null references organization(id),
  project_id     uuid not null references project(id),
  direction      text not null check (direction in ('OUT', 'IN')),
  number         text check (length(number) <= 40),
  dated_on       date not null,
  party_id       uuid references party(id),
  party_name     text not null check (length(trim(party_name)) between 2 and 200),
  party_address  text check (length(party_address) <= 300),
  subject        text not null check (length(trim(subject)) between 2 and 300),
  body           text check (length(body) <= 8000),
  their_ref      text check (length(their_ref) <= 80),
  channel        text not null default 'HAND' check (channel in ('HAND', 'POST', 'EMAIL', 'TUNEPS')),
  received_on    date,
  answer_days    integer check (answer_days between 0 and 365),
  reply_to_id    uuid references let_letter(id),
  model_id       uuid references let_model(id),
  stop_id        uuid references mkt_stop(id),
  order_id       uuid references mkt_service_order(id),
  issued_at      timestamptz,
  issued_by      uuid references app_user(id),
  closed_on      date,
  close_note     text check (length(close_note) <= 300),
  cancelled_at   timestamptz,
  cancelled_by   uuid references app_user(id),
  cancel_reason  text check (length(trim(cancel_reason)) between 3 and 300),
  version        integer not null default 0,
  created_by     uuid not null references app_user(id),
  created_at     timestamptz not null default now(),
  updated_by     uuid references app_user(id),
  updated_at     timestamptz,
  constraint chk_let_number check ((number is null) = (issued_at is null) and (issued_at is null) = (issued_by is null)),
  constraint chk_let_in check (direction = 'OUT' or (number is not null and received_on is not null)),
  constraint chk_let_received check (received_on is null or received_on >= dated_on),
  constraint chk_let_closed check ((closed_on is null) = (close_note is null)),
  constraint chk_let_cancel check ((cancelled_at is null) = (cancelled_by is null) and (cancelled_at is null) = (cancel_reason is null)),
  constraint chk_let_reply check (reply_to_id is distinct from id)
);
create unique index uq_let_letter_number on let_letter (org_id, direction, number) where number is not null;
create index ix_let_letter_project on let_letter (org_id, project_id, dated_on);
create index ix_let_letter_party on let_letter (org_id, party_id) where party_id is not null;
create index ix_let_letter_reply on let_letter (org_id, reply_to_id) where reply_to_id is not null;
create index ix_let_letter_model on let_letter (org_id, model_id) where model_id is not null;
create index ix_let_letter_stop on let_letter (org_id, stop_id) where stop_id is not null;
create index ix_let_letter_order on let_letter (org_id, order_id) where order_id is not null;
comment on column let_letter.received_on is 'OUT: the day written on the stamp of the one who received it. IN: the day it reached us.';
comment on column let_letter.answer_days is 'Days to answer, counted from received_on. Null: no answer is awaited.';

create table let_file (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  letter_id    uuid not null references let_letter(id),
  document_id  uuid not null references document(id),
  kind         text not null check (kind in ('STAMPED', 'SCAN', 'ANNEX')),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  removed_at   timestamptz,
  removed_by   uuid references app_user(id)
);
create index ix_let_file_letter on let_file (org_id, letter_id);
create index ix_let_file_document on let_file (org_id, document_id);

-- 4. LR2: a numbered letter is a paper that left: its text, its number and its addressee do not change any more. ------------------------------------------------------
create or replace function hydra_letter_guard() returns trigger language plpgsql as $$
begin
  if tg_op = 'DELETE' then
    if old.number is not null then raise exception 'LETTER_NUMBERED: a numbered letter is cancelled, never deleted'; end if;
    return old;
  end if;
  if old.direction = 'OUT' and old.issued_at is not null
     and (new.number, new.dated_on, new.party_name, new.party_address, new.subject, new.body, new.project_id, new.direction)
         is distinct from (old.number, old.dated_on, old.party_name, old.party_address, old.subject, old.body, old.project_id, old.direction) then
    raise exception 'LETTER_NUMBERED: the text of a numbered letter does not change';
  end if;
  if old.direction = 'IN' and new.number is distinct from old.number then raise exception 'LETTER_NUMBERED: an arrival number does not change'; end if;
  return new;
end $$;
create trigger trg_let_letter_guard before update or delete on let_letter for each row execute function hydra_letter_guard();

-- 5. Row security and history (DB-01). ------------------------------------------------------------------------------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['let_setting', 'let_model', 'let_letter', 'let_file'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update, delete on %I to hydra_app', t);
  end loop;
end $$;
select hydra_enable_history('let_setting');
select hydra_enable_history('let_model');
select hydra_enable_history('let_letter', 'project_id');
select hydra_enable_history('let_file', 'letter_id');

-- 6. The rights. ---------------------------------------------------------------------------------------------------------------------------------------------------
insert into permission (id, description) values
 ('LETTER_READ', 'Voir le registre des courriers'),
 ('LETTER_WRITE', 'Écrire, numéroter et enregistrer un courrier')
on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, p.id from role r cross join (values ('LETTER_READ'), ('LETTER_WRITE')) p(id)
 where (r.org_id is null or r.code = 'OWNER')
   and (r.code in ('OWNER', 'CHEF_PROJET', 'CONDUCTEUR', 'BUREAU', 'DOC_CTRL') or (p.id = 'LETTER_READ' and r.code in ('DIRECTION', 'FINANCE', 'INGENIEUR')))
on conflict (role_id, permission_id) do nothing;
