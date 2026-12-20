-- V77 — V1.9 (docs/modules/tresorerie.md T23–T26, D150): the « Bon pour paiement », made by HYDRA, and the payment modes
-- chosen by each company.
--   1. payment_mode_def: the modes of a company, their fields and the proof they ask;
--   2. payment_voucher_setting: the look of its bon;
--   3. payment_voucher: one number per payment request. It holds no amount: the payment stays the only one (D143);
--   4. payment_voucher_state: where the bon stands and what it still misses, always computed.
-- cash_movement.payment_mode keeps the fixed family (V26): the RIB control (V72), the visa rules and the month checks read it.

-- 1. Payment modes ------------------------------------------------------------------------------------------------------
create table if not exists payment_mode_def (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  kind        text not null check (kind in ('ESPECE', 'CHEQUE', 'VIREMENT', 'VERSEMENT', 'MANDAT', 'AUTRE')),
  label       text not null check (length(trim(label)) between 1 and 60),
  proof       text not null check (proof in ('SIGNED', 'BANK', 'DOCUMENT', 'NONE')),
  fields      jsonb not null default '[]' check (jsonb_typeof(fields) = 'array'),   -- [{key, label, type, required, options}]
  active      boolean not null default true,
  sort_order  int not null default 0,
  created_by  uuid references app_user(id),
  created_at  timestamptz not null default now()
);
create unique index if not exists uq_payment_mode_label on payment_mode_def (org_id, lower(trim(label)));

alter table payment_mode_def enable row level security;
alter table payment_mode_def force row level security;
drop policy if exists tenant_isolation on payment_mode_def;
create policy tenant_isolation on payment_mode_def for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('payment_mode_def');

-- 2. Look of the bon ------------------------------------------------------------------------------------------------------
create table if not exists payment_voucher_setting (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null unique references organization(id),
  title       text not null default 'BON POUR PAIEMENT' check (length(trim(title)) between 1 and 60),
  footer      text check (length(footer) <= 300),
  paper       text not null default 'A5' check (paper in ('A5', 'A4')),
  hidden      text[] not null default '{}' check (hidden <@ array['COMPANY', 'WORDS', 'INVOICE', 'LOT', 'RIB', 'NOTE']),
  fields      jsonb not null default '[]' check (jsonb_typeof(fields) = 'array'),   -- asked for every mode
  version     int not null default 0,
  updated_by  uuid references app_user(id),
  updated_at  timestamptz not null default now()
);

alter table payment_voucher_setting enable row level security;
alter table payment_voucher_setting force row level security;
drop policy if exists tenant_isolation on payment_voucher_setting;
create policy tenant_isolation on payment_voucher_setting for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('payment_voucher_setting');

-- 3. The bon ---------------------------------------------------------------------------------------------------------------
create table if not exists payment_voucher (
  id                 uuid primary key default gen_random_uuid(),
  org_id             uuid not null references organization(id),
  movement_id        uuid not null unique references cash_movement(id),
  number             text not null,
  -- Copied from the mode on the day of the request: a later change of the settings never rewrites an old bon.
  mode_id            uuid references payment_mode_def(id),
  mode_label         text,
  proof              text not null check (proof in ('SIGNED', 'BANK', 'DOCUMENT', 'NONE')),
  details            jsonb not null default '[]' check (jsonb_typeof(details) = 'array'),   -- [{label, value}]
  document_id        uuid references document(id),         -- the final PDF, filed once when the money is paid
  proof_document_id  uuid references document(id),         -- signed bon, bank advice…
  proof_by           uuid references app_user(id),
  proof_at           timestamptz,
  created_by         uuid references app_user(id),
  created_at         timestamptz not null default now(),
  constraint uq_payment_voucher_number unique (org_id, number),
  constraint chk_payment_voucher_proof check (num_nonnulls(proof_document_id, proof_by, proof_at) in (0, 3))
);
create index if not exists ix_payment_voucher_mode on payment_voucher (mode_id) where mode_id is not null;
create index if not exists ix_payment_voucher_document on payment_voucher (document_id) where document_id is not null;
create index if not exists ix_payment_voucher_proof on payment_voucher (proof_document_id) where proof_document_id is not null;

alter table payment_voucher enable row level security;
alter table payment_voucher force row level security;
drop policy if exists tenant_isolation on payment_voucher;
create policy tenant_isolation on payment_voucher for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('payment_voucher');

-- A number is never taken back, and the final PDF is filed once.
create or replace function hydra_payment_voucher_guard() returns trigger language plpgsql as $$
declare
  v_open text[] := array['document_id', 'proof_document_id', 'proof_by', 'proof_at'];
begin
  if tg_op = 'DELETE' then
    raise exception 'HYDRA:VOUCHER_LOCKED:Un bon pour paiement ne se supprime pas : son numéro reste dans la liste.';
  end if;
  if to_jsonb(new) - v_open is distinct from to_jsonb(old) - v_open
     or old.document_id is not null and new.document_id is distinct from old.document_id
     or old.proof_document_id is not null and new.proof_document_id is null then
    raise exception 'HYDRA:VOUCHER_LOCKED:Un bon pour paiement ne se modifie pas : refusez-le et faites-en un autre.';
  end if;
  return new;
end $$;
drop trigger if exists payment_voucher_guard on payment_voucher;
create trigger payment_voucher_guard before update or delete on payment_voucher
  for each row execute function hydra_payment_voucher_guard();

-- 4. State ------------------------------------------------------------------------------------------------------------------
-- state: PENDING (waits for its visas), PAID, REFUSED, CANCELLED (the payment was cancelled or reversed).
-- missing: what a paid bon still needs: its proof (SIGNED, BANK, DOCUMENT) and the INVOICE of a supplier.
create or replace view payment_voucher_state with (security_invoker = true) as
select v.org_id, v.id as voucher_id, v.movement_id, v.number, v.mode_label, v.proof, v.details,
       v.document_id, v.proof_document_id, v.proof_at, s.state,
       case when s.state <> 'PAID' then '{}'::text[] else array_remove(array[
         case when v.proof <> 'NONE' and v.proof_document_id is null
                   and not exists (select 1 from bank_line b where b.movement_id = m.id and b.status = 'MATCHED')
                   -- A voucher photographed on site (V1.8) is already a proof.
                   and not exists (select 1 from site_entry e join site_media p on p.entry_id = e.id where e.movement_id = m.id)
              then v.proof end,
         case when exists (select 1 from party y where y.id = m.party_id and y.type = 'SUPPLIER')
                   and m.amount > (select coalesce(sum(a.amount), 0) from payment_allocation a where a.movement_id = m.id)
              then 'INVOICE' end], null) end as missing
  from payment_voucher v
  join cash_movement m on m.id = v.movement_id
 cross join lateral (select case
         when m.status = 'VOID' or exists (select 1 from cash_movement r where r.reverses_id = m.id) then 'CANCELLED'
         when m.status = 'POSTED' then 'PAID'
         when exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING') then 'PENDING'
         else 'REFUSED' end as state) s;
grant select on payment_voucher_state to hydra_app;

-- 5. Type of document ---------------------------------------------------------------------------------------------------------
alter table document drop constraint if exists document_doc_type_check;
alter table document add constraint document_doc_type_check
  check (doc_type in ('APD', 'ETUDE', 'PLAN', 'PV_RECEPTION', 'MARCHE', 'FACTURE', 'SITUATION', 'BON_LIVRAISON',
                      'BON_PAIEMENT', 'RAPPORT', 'PHOTO', 'HSE', 'AUTRE'));
