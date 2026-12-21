-- V87 — T24 (docs/modules/subcontract/spec.md, D163): the account of a subcontractor, short version.
-- Only what a person types is stored: the contract, its lines, the attachements and the links « pour qui ? ».
-- The account itself (works, deductions, paid, left to pay) is calculated each time (ST1, DB-06): no balance here.

-- 1. The contract: one active contract per subcontractor and chantier (ST3). ------------------------------------------------
create table if not exists sub_contract (
  id                uuid primary key default gen_random_uuid(),
  org_id            uuid not null references organization(id),
  reference         text not null check (length(trim(reference)) between 1 and 40),
  title             text not null check (length(trim(title)) between 2 and 160),
  project_id        uuid not null references project(id),
  party_id          uuid not null references party(id),
  signed_on         date,
  price_basis       text not null default 'TTC' check (price_basis in ('HT', 'TTC')),
  vat_rate          numeric(5,2) not null default 19 check (vat_rate between 0 and 30),
  retention_rate    numeric(5,2) not null default 5 check (retention_rate between 0 and 20),
  advance_cap_rate  numeric(5,2) not null default 10 check (advance_cap_rate between 0 and 50),
  supply_rule       text not null default 'ASK' check (supply_rule in ('DEDUCT', 'OFFERED', 'ASK')),
  received_on       date,
  note              text check (note is null or length(note) <= 1000),
  version           integer not null default 0,
  archived_at       timestamptz,
  created_by        uuid not null references app_user(id),
  created_at        timestamptz not null default now(),
  updated_by        uuid references app_user(id),
  updated_at        timestamptz
);
create unique index if not exists uq_sub_contract_reference on sub_contract (org_id, lower(reference)) where archived_at is null;
create unique index if not exists uq_sub_contract_pair on sub_contract (org_id, party_id, project_id) where archived_at is null;
create index if not exists idx_sub_contract_project on sub_contract (org_id, project_id) where archived_at is null;
create index if not exists idx_sub_contract_party on sub_contract (org_id, party_id);

-- 2. Its lines (price per line, `49` §7: one model only). ---------------------------------------------------------------
create table if not exists sub_contract_line (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  contract_id  uuid not null references sub_contract(id),
  position     smallint not null check (position between 1 and 500),
  code         text check (code is null or length(code) <= 20),
  designation  text not null check (length(trim(designation)) between 2 and 300),
  unit         text not null check (length(trim(unit)) between 1 and 12),
  quantity     numeric(18,4) not null check (quantity > 0),
  unit_price   numeric(18,3) not null check (unit_price >= 0),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now()
);
create index if not exists idx_sub_contract_line_contract on sub_contract_line (org_id, contract_id, position);

-- 3. Attachements: the quantity of the period is typed, the cumul is calculated (ST4). ---------------------------------------
create table if not exists sub_attachment (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  contract_id   uuid not null references sub_contract(id),
  number        integer not null check (number > 0),
  period_end    date not null,
  status        text not null default 'DRAFT' check (status in ('DRAFT', 'VALIDATED')),
  note          text check (note is null or length(note) <= 1000),
  validated_by  uuid references app_user(id),
  validated_at  timestamptz,
  version       integer not null default 0,
  archived_at   timestamptz,
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  updated_by    uuid references app_user(id),
  updated_at    timestamptz,
  constraint chk_sub_attachment_validated check ((status = 'VALIDATED') = (validated_at is not null and validated_by is not null))
);
create unique index if not exists uq_sub_attachment_number on sub_attachment (org_id, contract_id, number) where archived_at is null;
create unique index if not exists uq_sub_attachment_draft on sub_attachment (org_id, contract_id) where status = 'DRAFT' and archived_at is null;

create table if not exists sub_attachment_line (
  id                uuid primary key default gen_random_uuid(),
  org_id            uuid not null references organization(id),
  attachment_id     uuid not null references sub_attachment(id),
  contract_line_id  uuid not null references sub_contract_line(id),
  quantity          numeric(18,4) not null,
  constraint uq_sub_attachment_line unique (attachment_id, contract_line_id)
);
create index if not exists idx_sub_attachment_line_att on sub_attachment_line (org_id, attachment_id);
create index if not exists idx_sub_attachment_line_cl on sub_attachment_line (org_id, contract_line_id);

-- 4. « Pour qui ? » (ST6, ST7): a stock exit or a payment to someone else, given to one subcontractor. -----------------------
create table if not exists sub_charge (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  contract_id    uuid not null references sub_contract(id),
  source         text not null check (source in ('STOCK', 'PAYMENT')),
  stock_move_id  uuid references stock_move(id),
  movement_id    uuid references cash_movement(id),
  unit_price     numeric(18,3) check (unit_price is null or unit_price >= 0),
  decision       text not null default 'ASK' check (decision in ('DEDUCT', 'OFFERED', 'ASK')),
  note           text check (note is null or length(note) <= 500),
  decided_by     uuid references app_user(id),
  decided_at     timestamptz,
  version        integer not null default 0,
  archived_at    timestamptz,
  created_by     uuid not null references app_user(id),
  created_at     timestamptz not null default now(),
  constraint chk_sub_charge_source check (
       (source = 'STOCK'   and stock_move_id is not null and movement_id is null and unit_price is not null)
    or (source = 'PAYMENT' and movement_id is not null and stock_move_id is null and unit_price is null))
);
create unique index if not exists uq_sub_charge_stock on sub_charge (org_id, stock_move_id) where stock_move_id is not null and archived_at is null;
create unique index if not exists uq_sub_charge_movement on sub_charge (org_id, movement_id) where movement_id is not null and archived_at is null;
create index if not exists idx_sub_charge_contract on sub_charge (org_id, contract_id) where archived_at is null;

-- 5. A validated attachement is frozen, with its lines and the contract lines it uses (ST5). --------------------------------
create or replace function hydra_sub_attachment_guard() returns trigger language plpgsql as $$
begin
  if tg_table_name = 'sub_attachment' then
    if tg_op = 'DELETE' then
      raise exception 'HYDRA:SUB_ATTACHMENT_LOCKED:Un attachement ne se supprime pas : abandonnez le brouillon.';
    end if;
    if old.status = 'VALIDATED' then
      raise exception 'HYDRA:SUB_ATTACHMENT_LOCKED:Un attachement validé ne se modifie pas : corrigez avec l''attachement suivant.';
    end if;
    return new;
  end if;
  if tg_table_name = 'sub_attachment_line' then
    if exists (select 1 from sub_attachment a where a.id = coalesce(new.attachment_id, old.attachment_id) and a.status = 'VALIDATED')
       or (tg_op = 'UPDATE' and exists (select 1 from sub_attachment a where a.id = old.attachment_id and a.status = 'VALIDATED')) then
      raise exception 'HYDRA:SUB_ATTACHMENT_LOCKED:Un attachement validé ne se modifie pas : corrigez avec l''attachement suivant.';
    end if;
    return coalesce(new, old);
  end if;
  -- sub_contract_line: a line used by a validated attachement keeps its price, quantity and unit.
  if exists (select 1 from sub_attachment_line l join sub_attachment a on a.id = l.attachment_id
              where l.contract_line_id = old.id and a.status = 'VALIDATED')
     and (tg_op = 'DELETE' or new.unit_price is distinct from old.unit_price or new.quantity is distinct from old.quantity
          or new.unit is distinct from old.unit or new.contract_id is distinct from old.contract_id) then
    raise exception 'HYDRA:SUB_LINE_LOCKED:Cette ligne est déjà dans un attachement validé : son prix, sa quantité et son unité ne changent plus.';
  end if;
  return coalesce(new, old);
end $$;

drop trigger if exists trg_sub_attachment_guard on sub_attachment;
create trigger trg_sub_attachment_guard before update or delete on sub_attachment
  for each row execute function hydra_sub_attachment_guard();
drop trigger if exists trg_sub_attachment_line_guard on sub_attachment_line;
create trigger trg_sub_attachment_line_guard before insert or update or delete on sub_attachment_line
  for each row execute function hydra_sub_attachment_guard();
drop trigger if exists trg_sub_contract_line_guard on sub_contract_line;
create trigger trg_sub_contract_line_guard before update or delete on sub_contract_line
  for each row execute function hydra_sub_attachment_guard();

-- 6. Row security and history, like every business table (DB-01). ----------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['sub_contract', 'sub_contract_line', 'sub_attachment', 'sub_attachment_line', 'sub_charge'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('drop policy if exists tenant_isolation on %I', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;

-- 7. Permissions (spec §4). -------------------------------------------------------------------------------------------------
insert into permission (id, description) values
 ('SUBCONTRACT_READ',     'Voir les contrats de sous-traitance et le compte de chaque sous-traitant'),
 ('SUBCONTRACT_WRITE',    'Créer un contrat de sous-traitance, saisir un attachement, relier une déduction'),
 ('SUBCONTRACT_VALIDATE', 'Valider un attachement, décider d''une déduction, libérer la retenue de garantie')
on conflict (id) do nothing;

insert into role_permission (role_id, permission_id)
select r.id, g.perm
  from (values
    ('OWNER','SUBCONTRACT_READ'), ('OWNER','SUBCONTRACT_WRITE'), ('OWNER','SUBCONTRACT_VALIDATE'),
    ('DIRECTION','SUBCONTRACT_READ'), ('FINANCE','SUBCONTRACT_READ'), ('COMPTABLE_EXT','SUBCONTRACT_READ'),
    ('ACHAT','SUBCONTRACT_READ'), ('ACHAT','SUBCONTRACT_WRITE'),
    ('CHEF_PROJET','SUBCONTRACT_READ'), ('CHEF_PROJET','SUBCONTRACT_WRITE'), ('CHEF_PROJET','SUBCONTRACT_VALIDATE'),
    ('CONDUCTEUR','SUBCONTRACT_READ'), ('CONDUCTEUR','SUBCONTRACT_WRITE')) as g(code, perm)
  join role r on r.code = g.code and (r.org_id is null or r.code = 'OWNER')
on conflict (role_id, permission_id) do nothing;
