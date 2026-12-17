-- V66: money V1.1 — ledger core (docs/modules/tresorerie.md, 39 §9.3, D137–D139).
-- Extends the V20 cash ledger (expand, no rewrite):
--   1. bank accounts as pockets (type BANK, bank name, RIB) and a holder per pocket;
--   2. the type of money of each movement (R2), apart from the existing expense category `nature`;
--   3. transit (R3): status IN_TRANSIT until the holder of the receiving box confirms;
--   4. a number OP-2026-0001 given at posting, and reversal links (« Contre-passer »);
--   5. view cash_pot_leg: one row per leg; every balance reads it;
--   6. lock of posted movements and closed months (R5, A3), same messages as F8;
--   7. the self-post limit per company (BR-X-07) and permission CASH_POT_MANAGE.
-- Also: a party merge (F4) may change the party / supplier of locked rows (flag hydra.party_merge).

-- 1. Pockets ------------------------------------------------------------------------------------------------------
alter table cash_pot drop constraint if exists cash_pot_type_check;
alter table cash_pot add constraint cash_pot_type_check check (type in ('COMPANY', 'PROJECT', 'BANK'));
alter table cash_pot
  add column if not exists bank_name text,
  add column if not exists rib       text,
  add column if not exists holder_id uuid references app_user(id);
alter table cash_pot drop constraint if exists chk_cash_pot_rib;
alter table cash_pot add constraint chk_cash_pot_rib check (rib is null or rib ~ '^[0-9]{20}$');
alter table cash_pot drop constraint if exists chk_cash_pot_bank;
alter table cash_pot add constraint chk_cash_pot_bank check (type <> 'BANK' or bank_name is not null);
create unique index if not exists uq_cash_pot_rib on cash_pot (org_id, rib) where rib is not null and active;
create index if not exists idx_cash_pot_holder on cash_pot (org_id, holder_id) where holder_id is not null;

-- 2–4. Movements ---------------------------------------------------------------------------------------------------
alter table cash_movement
  add column if not exists money_kind      text,
  add column if not exists received_amount numeric(18,3),
  add column if not exists received_at     timestamptz,
  add column if not exists received_by     uuid references app_user(id),
  add column if not exists reverses_id     uuid references cash_movement(id),
  add column if not exists number          text;

-- Backfill of the type of money for existing movements (recorded in the history as a migration change).
update cash_movement set money_kind = case
         when movement_type = 'TRANSFER' then 'INTERNAL'
         when movement_type = 'IN' and nature = 'ALIM_CAISSE' then 'INTERNAL'
         else 'REAL' end
 where money_kind is null;

alter table cash_movement alter column money_kind set default 'REAL';
alter table cash_movement alter column money_kind set not null;
alter table cash_movement drop constraint if exists chk_cm_money_kind;
alter table cash_movement add constraint chk_cm_money_kind check (money_kind in
  ('REAL', 'INTERNAL', 'LOAN', 'CAUTION', 'ADVANCE', 'RETENTION', 'PARTNER', 'ASSOCIATE'));
alter table cash_movement drop constraint if exists chk_cm_transfer_internal;
alter table cash_movement add constraint chk_cm_transfer_internal
  check (movement_type <> 'TRANSFER' or money_kind = 'INTERNAL');

alter table cash_movement drop constraint if exists cash_movement_status_check;
alter table cash_movement add constraint cash_movement_status_check
  check (status in ('DRAFT', 'IN_TRANSIT', 'POSTED', 'VOID'));
alter table cash_movement drop constraint if exists chk_cm_transit_transfer;
alter table cash_movement add constraint chk_cm_transit_transfer
  check (status <> 'IN_TRANSIT' or movement_type = 'TRANSFER');
alter table cash_movement drop constraint if exists chk_cm_received;
alter table cash_movement add constraint chk_cm_received
  check (received_amount is null or (received_amount >= 0 and received_amount <= amount));

create unique index if not exists uq_cm_reverses on cash_movement (reverses_id) where reverses_id is not null;
create unique index if not exists uq_cm_number on cash_movement (org_id, number) where number is not null;
create index if not exists idx_cm_org_transit on cash_movement (org_id, to_pot_id) where status = 'IN_TRANSIT';

-- 5. Legs: what each movement does to each pocket. Invoker rights, so RLS applies.
--  * the sending pocket loses the amount as soon as the movement is in transit or posted;
--  * the receiving pocket gains only when posted, the received amount (a partial receipt leaves a gap).
create or replace view cash_pot_leg with (security_invoker = true) as
select m.org_id, m.id as movement_id, m.from_pot_id as pot_id, 'FROM'::text as side,
       -m.amount as signed_amount, m.money_kind, m.status, m.movement_date
  from cash_movement m
 where m.from_pot_id is not null and m.status in ('POSTED', 'IN_TRANSIT')
union all
select m.org_id, m.id, m.to_pot_id, 'TO',
       coalesce(m.received_amount, m.amount), m.money_kind, m.status, m.movement_date
  from cash_movement m
 where m.to_pot_id is not null and m.status = 'POSTED';

grant select on cash_pot_leg to hydra_app;

-- 6. Lock and closed months -------------------------------------------------------------------------------------
create or replace function hydra_cash_project(p_movement_project uuid, p_from uuid, p_to uuid) returns uuid
language sql stable as $$
  select coalesce(p_movement_project,
                  (select project_id from cash_pot where id = p_from),
                  (select project_id from cash_pot where id = p_to))
$$;

create or replace function hydra_cash_guard() returns trigger language plpgsql as $$
declare
  v_project uuid;
begin
  if tg_op = 'DELETE' then
    if old.status <> 'DRAFT' then
      raise exception 'HYDRA:CASH_LOCKED:Un mouvement validé ne se supprime pas : utilisez « Contre-passer ».';
    end if;
    return old;
  end if;

  if tg_op = 'UPDATE' and coalesce(current_setting('hydra.party_merge', true), '') = 'on'
     and new.party_id is distinct from old.party_id then
    return new;                                       -- F4 merge: same company, new party id only
  end if;

  if tg_op = 'UPDATE' and old.status <> 'DRAFT' then
    if new.amount is distinct from old.amount
       or new.movement_type is distinct from old.movement_type
       or new.from_pot_id is distinct from old.from_pot_id
       or new.to_pot_id is distinct from old.to_pot_id
       or new.movement_date is distinct from old.movement_date
       or new.project_id is distinct from old.project_id
       or new.party_id is distinct from old.party_id
       or new.money_kind is distinct from old.money_kind
       or new.reverses_id is distinct from old.reverses_id
       or (old.number is not null and new.number is distinct from old.number)
       or new.org_id is distinct from old.org_id then
      raise exception 'HYDRA:CASH_LOCKED:Mouvement validé : il ne se modifie plus. Utilisez « Contre-passer ».';
    end if;
  end if;

  v_project := hydra_cash_project(new.project_id, new.from_pot_id, new.to_pot_id);
  -- New movement, or a draft changed / posted: checked on its date.
  if tg_op = 'INSERT' or old.status = 'DRAFT' then
    if hydra_month_closed(new.org_id, v_project, new.movement_date) then
      raise exception 'HYDRA:PERIOD_CLOSED:Le mois du % est clôturé : choisissez une date dans un mois ouvert.',
        to_char(new.movement_date, 'DD/MM/YYYY');
    end if;
  -- Already validated: its status is frozen in a closed month, except the receipt of money in transit.
  elsif new.status is distinct from old.status
        and not (old.status = 'IN_TRANSIT' and new.status = 'POSTED')
        and hydra_month_closed(new.org_id, v_project, new.movement_date) then
    raise exception 'HYDRA:PERIOD_CLOSED:Le mois du % est clôturé : l''annulation n''est plus possible, utilisez « Contre-passer ».',
      to_char(new.movement_date, 'DD/MM/YYYY');
  end if;
  return new;
end $$;

drop trigger if exists trg_cash_guard on cash_movement;
create trigger trg_cash_guard before insert or update or delete on cash_movement
  for each row execute function hydra_cash_guard();

-- The BC guard of F8 also lets a party merge through (supplier id only).
create or replace function hydra_po_guard() returns trigger language plpgsql as $$
begin
  if tg_op = 'DELETE' then
    if old.status <> 'DRAFT' then
      raise exception 'HYDRA:BC_LOCKED:Un bon de commande validé ne peut pas être supprimé ; annulez-le.';
    end if;
    return old;
  end if;

  if tg_op = 'UPDATE' and coalesce(current_setting('hydra.party_merge', true), '') = 'on'
     and new.supplier_party_id is distinct from old.supplier_party_id then
    return new;                                       -- F4 merge: same company, new party id only
  end if;

  if tg_op = 'UPDATE' and old.status <> 'DRAFT' then
    if (old.number is not null and new.number is distinct from old.number)
       or new.project_id is distinct from old.project_id
       or new.supplier_party_id is distinct from old.supplier_party_id
       or new.ordered_at is distinct from old.ordered_at
       or new.reference is distinct from old.reference
       or new.replaces_id is distinct from old.replaces_id
       or new.org_id is distinct from old.org_id then
      raise exception 'HYDRA:BC_LOCKED:Ce bon de commande n''est plus en brouillon : il ne peut plus être modifié. Utilisez « Corriger ».';
    end if;
  end if;

  if tg_op = 'INSERT'
     or (old.status = 'DRAFT' and (new.status <> 'DRAFT' or new.ordered_at is distinct from old.ordered_at)) then
    if hydra_month_closed(new.org_id, new.project_id, new.ordered_at) then
      raise exception 'HYDRA:PERIOD_CLOSED:Le mois du % est clôturé : choisissez une date dans un mois ouvert.',
        to_char(new.ordered_at, 'DD/MM/YYYY');
    end if;
  elsif old.status <> 'DRAFT'
        and not (old.status = 'CONFIRMED' and new.status = 'CLOSED')
        and not (old.status = 'PENDING_APPROVAL' and new.status = 'DRAFT')
        and hydra_month_closed(new.org_id, new.project_id, new.ordered_at) then
    raise exception 'HYDRA:PERIOD_CLOSED:Le mois du % est clôturé : ce bon de commande est figé.',
      to_char(new.ordered_at, 'DD/MM/YYYY');
  end if;
  return new;
end $$;

-- 7. Settings and permission --------------------------------------------------------------------------------------
alter table company_profile
  add column if not exists cash_self_post_limit numeric(18,3) not null default 1000
    check (cash_self_post_limit >= 0);

insert into permission (id, description) values
 ('CASH_POT_MANAGE', 'Gérer les comptes bancaires et les porteurs de caisse')
on conflict (id) do nothing;

insert into role_permission (role_id, permission_id)
select r.id, 'CASH_POT_MANAGE' from role r where r.code in ('OWNER', 'DIRECTION')
on conflict (role_id, permission_id) do nothing;
