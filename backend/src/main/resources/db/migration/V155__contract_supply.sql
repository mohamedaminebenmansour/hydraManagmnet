-- V155 — T165 (docs/modules/subcontract/qui-apporte-quoi.md, D280): who brings what, and at which price. One table for the company, a chantier or a contract; the nearest one that
-- has rows is the one that counts. Frozen when the contract is signed.

create table if not exists sub_supply_term (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  -- Both null: the company.
  project_id  uuid references project(id),
  contract_id uuid references sub_contract(id),
  kind        text not null check (kind in ('MATERIAL', 'MACHINE', 'DRIVER', 'FUEL', 'LODGING', 'OTHER')),
  -- One article of the stock said apart from the others.
  item_id     uuid references stock_item(id),
  -- HE: he brings it. FREE: given, never deducted. DEDUCT: given and deducted. ASK: not said, a person decides each time.
  who         text not null check (who in ('HE', 'FREE', 'DEDUCT', 'ASK')),
  price       numeric(18,3) check (price > 0),
  unit        text check (length(trim(unit)) between 1 and 12),
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now(),
  updated_by  uuid references app_user(id),
  updated_at  timestamptz,
  constraint chk_supply_level check (project_id is null or contract_id is null),
  constraint chk_supply_item check (item_id is null or kind = 'MATERIAL'),
  constraint chk_supply_price check (price is null or (who = 'DEDUCT' and unit is not null))
);
create unique index if not exists uq_supply_term on sub_supply_term (org_id, coalesce(contract_id, project_id, org_id), kind, coalesce(item_id, org_id));
create index if not exists ix_supply_contract on sub_supply_term (contract_id) where contract_id is not null;
create index if not exists ix_supply_project on sub_supply_term (project_id) where project_id is not null;
create index if not exists ix_supply_item on sub_supply_term (item_id) where item_id is not null;
alter table sub_supply_term enable row level security;
alter table sub_supply_term force row level security;
drop policy if exists tenant_isolation on sub_supply_term;
create policy tenant_isolation on sub_supply_term for all using (org_id = (select hydra_current_org()))
  with check (org_id = (select hydra_current_org()));
select hydra_enable_history('sub_supply_term', 'contract_id');
grant select, insert, update, delete on sub_supply_term to hydra_app;

-- Set at the signature, or when the table of a contract already signed is copied from the paper. From then on nothing of it moves.
alter table sub_contract_check add column if not exists supply_frozen_at timestamptz;

create or replace function hydra_supply_frozen_guard() returns trigger language plpgsql as $$
declare v_contract uuid := case when tg_op = 'INSERT' then new.contract_id else old.contract_id end;
begin
  if v_contract is not null and exists (select 1 from sub_contract_check k where k.contract_id = v_contract and k.supply_frozen_at is not null) then
    raise exception 'HYDRA:SUBCONTRACT_SUPPLY_FROZEN:Ce contrat est signé : qui apporte quoi ne change plus.';
  end if;
  return case when tg_op = 'DELETE' then old else new end;
end $$;
drop trigger if exists trg_supply_frozen on sub_supply_term;
create trigger trg_supply_frozen before insert or update or delete on sub_supply_term for each row execute function hydra_supply_frozen_guard();
