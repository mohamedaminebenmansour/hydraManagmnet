-- V177 — T191 (docs/modules/letter/relancer.md, D307): « Relancer ». A reminder is a letter that says what it is about, in French or Arabic, and the day a person says it was sent.
-- « Late » and « remind again » are never stored: tn.hydra.letter.RemindFacts reads them each time.

alter table let_setting
  add column remind_days integer not null default 7 check (remind_days between 1 and 90),
  add column silent_days integer not null default 7 check (silent_days between 1 and 90),
  add column remind_lang text not null default 'FR' check (remind_lang in ('FR', 'AR'));
comment on column let_setting.remind_days is 'Days after a reminder was sent before the next one is proposed (RL8).';
comment on column let_setting.silent_days is 'Days without any work seen before HYDRA proposes to write to a subcontractor who had started (RL4).';

alter table let_model
  add column subject_ar text check (length(trim(subject_ar)) between 2 and 300),
  add column body_ar text check (length(trim(body_ar)) between 2 and 8000);

alter table let_letter
  add column about_kind text check (about_kind in ('CLIENT_BILL', 'SUPPLIER_ORDER', 'SUB_CONTRACT')),
  add column about_id uuid,
  add column lang text not null default 'FR' check (lang in ('FR', 'AR')),
  add column sent_on date,
  add column sent_by uuid references app_user(id),
  add constraint chk_let_about check ((about_kind is null) = (about_id is null) and (about_kind is null or direction = 'OUT')),
  add constraint chk_let_sent check ((sent_on is null) = (sent_by is null) and (sent_on is null or (issued_at is not null and sent_on >= dated_on)));
create index ix_let_letter_about on let_letter (org_id, about_kind, about_id) where about_id is not null;
create index ix_let_letter_sent_by on let_letter (sent_by) where sent_by is not null;
comment on column let_letter.sent_on is 'Said by a person (RL3): HYDRA sends nothing.';

alter table let_letter drop constraint let_letter_channel_check;
alter table let_letter add constraint let_letter_channel_check check (channel in ('HAND', 'POST', 'EMAIL', 'TUNEPS', 'WHATSAPP'));
alter table let_file drop constraint let_file_kind_check;
alter table let_file add constraint let_file_kind_check check (kind in ('STAMPED', 'SCAN', 'ANNEX', 'SENT'));

-- LR2: the language and the thing it is about are frozen with the text.
create or replace function hydra_letter_guard() returns trigger language plpgsql as $$
begin
  if tg_op = 'DELETE' then
    if old.number is not null then raise exception 'LETTER_NUMBERED: a numbered letter is cancelled, never deleted'; end if;
    return old;
  end if;
  if old.direction = 'OUT' and old.issued_at is not null
     and (new.number, new.dated_on, new.party_name, new.party_address, new.subject, new.body, new.project_id, new.direction, new.lang, new.about_kind, new.about_id)
         is distinct from (old.number, old.dated_on, old.party_name, old.party_address, old.subject, old.body, old.project_id, old.direction, old.lang, old.about_kind, old.about_id) then
    raise exception 'LETTER_NUMBERED: the text of a numbered letter does not change';
  end if;
  if old.direction = 'IN' and new.number is distinct from old.number then raise exception 'LETTER_NUMBERED: an arrival number does not change'; end if;
  return new;
end $$;
