-- T431 (docs/product/FINANCE-FAULTS.md FF6, FF15): he contests a line from his own phone, and a bon keeps how its amount was found.

-- 1. Who said no: a person of the office for him, or himself. One of the two, never both.
alter table sub_dispute alter column created_by drop not null;
alter table sub_dispute add column said_by uuid references sub_person(id);
alter table sub_dispute add constraint chk_sub_dispute_who check (num_nonnulls(created_by, said_by) = 1);
create index ix_sub_dispute_said_by on sub_dispute (said_by) where said_by is not null;
comment on column sub_dispute.said_by is 'He said it himself, from his phone. Null: a person of the office typed what he said.';

-- 2. The lines of his account on the day of the request. His account moves afterwards: the paper must still say what was known when he was paid.
alter table payment_voucher add column reckoning jsonb;
comment on column payment_voucher.reckoning is 'T431: [{"code","amount","sign"}], his account just before this payment. Null: not a payment of a subcontract.';

-- 3. A check of the subcontractors says nothing in a company that does not use them (MO5).
insert into module_part (module, kind, code) values ('SUBCONTRACT', 'CONTROL', 'SUB_RETENTION_FREE'), ('SUBCONTRACT', 'CONTROL', 'PAY_OVER_DUE');

-- 4. The sum is written once, with the request, and never changed: the guard of V96 with one column more.
create or replace function hydra_payment_voucher_guard() returns trigger language plpgsql as $$
declare
  v_open text[] := array['document_id', 'proof_document_id', 'proof_by', 'proof_at', 'replaces_id', 'replace_reason', 'reckoning'];
begin
  if tg_op = 'DELETE' then
    raise exception 'HYDRA:VOUCHER_LOCKED:Un bon pour paiement ne se supprime pas : son numéro reste dans la liste.';
  end if;
  if to_jsonb(new) - v_open is distinct from to_jsonb(old) - v_open
     or old.document_id is not null and new.document_id is distinct from old.document_id
     or old.proof_document_id is not null and new.proof_document_id is null
     or old.reckoning is not null and new.reckoning is distinct from old.reckoning
     or old.replaces_id is not null and (new.replaces_id, new.replace_reason) is distinct from (old.replaces_id, old.replace_reason) then
    raise exception 'HYDRA:VOUCHER_LOCKED:Un bon pour paiement ne se modifie pas : refusez-le et faites-en un autre.';
  end if;
  return new;
end $$;
