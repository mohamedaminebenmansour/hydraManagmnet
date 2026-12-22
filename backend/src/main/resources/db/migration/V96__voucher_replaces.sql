-- V96 — T37 A6 (docs/modules/cash/bon-remplace.md, D178): a corrected « bon pour paiement » says which one it replaces, and why.
-- A bon is never changed: the correction is a new bon with its own number, linked to the old one.

alter table payment_voucher add column if not exists replaces_id uuid references payment_voucher(id);
alter table payment_voucher add column if not exists replace_reason text check (length(trim(replace_reason)) between 1 and 500);
alter table payment_voucher drop constraint if exists chk_payment_voucher_replaces;
alter table payment_voucher add constraint chk_payment_voucher_replaces
  check (num_nonnulls(replaces_id, replace_reason) in (0, 2) and replaces_id is distinct from id);
-- One bon is replaced once: two living bons for the same debt would be paid twice.
create unique index if not exists uq_payment_voucher_replaces on payment_voucher (replaces_id) where replaces_id is not null;

-- Same guard as V77, and the link is written once.
create or replace function hydra_payment_voucher_guard() returns trigger language plpgsql as $$
declare
  v_open text[] := array['document_id', 'proof_document_id', 'proof_by', 'proof_at', 'replaces_id', 'replace_reason'];
begin
  if tg_op = 'DELETE' then
    raise exception 'HYDRA:VOUCHER_LOCKED:Un bon pour paiement ne se supprime pas : son numéro reste dans la liste.';
  end if;
  if to_jsonb(new) - v_open is distinct from to_jsonb(old) - v_open
     or old.document_id is not null and new.document_id is distinct from old.document_id
     or old.proof_document_id is not null and new.proof_document_id is null
     or old.replaces_id is not null and (new.replaces_id, new.replace_reason) is distinct from (old.replaces_id, old.replace_reason) then
    raise exception 'HYDRA:VOUCHER_LOCKED:Un bon pour paiement ne se modifie pas : refusez-le et faites-en un autre.';
  end if;
  return new;
end $$;

-- The bon reads its amount on the payment (D143). After a refusal the payment is a draft again: without this, changing the
-- draft would change what the refused bon says was asked.
create or replace function hydra_voucher_amount_guard() returns trigger language plpgsql as $$
begin
  if exists (select 1 from payment_voucher v where v.movement_id = old.id) then
    raise exception 'HYDRA:VOUCHER_AMOUNT:Le bon pour paiement porte déjà ce montant : renvoyez la demande corrigée, un nouveau bon le remplacera.';
  end if;
  return new;
end $$;
drop trigger if exists cash_movement_voucher_amount on cash_movement;
create trigger cash_movement_voucher_amount before update of amount on cash_movement
  for each row when (old.amount is distinct from new.amount) execute function hydra_voucher_amount_guard();
