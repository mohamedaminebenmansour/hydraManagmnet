-- V89 — T24b (docs/modules/subcontract/spec.md ST13, D165): the avenant of a subcontract.
-- Once an attachement is validated, the lines of a contract change only by an avenant: it adds lines or moves the quantity of a line.
-- The line itself is never rewritten (V87 trigger): the quantity of the contract = the line + the sum of its avenants.
-- An avenant is final once saved (signed paper): a mistake is corrected by the next avenant.

create table if not exists sub_amendment (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  contract_id  uuid not null references sub_contract(id),
  number       integer not null check (number > 0),
  signed_on    date not null,
  object       text not null check (length(trim(object)) between 2 and 300),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  constraint uq_sub_amendment_number unique (org_id, contract_id, number)
);
create index if not exists idx_sub_amendment_contract on sub_amendment (org_id, contract_id);

-- A quantity moved on an existing line (positive or negative, never 0).
create table if not exists sub_amendment_line (
  id                uuid primary key default gen_random_uuid(),
  org_id            uuid not null references organization(id),
  amendment_id      uuid not null references sub_amendment(id),
  contract_line_id  uuid not null references sub_contract_line(id),
  quantity_delta    numeric(18,4) not null check (quantity_delta <> 0),
  constraint uq_sub_amendment_line unique (amendment_id, contract_line_id)
);
create index if not exists idx_sub_amendment_line_am on sub_amendment_line (org_id, amendment_id);
create index if not exists idx_sub_amendment_line_cl on sub_amendment_line (org_id, contract_line_id);

-- A line added by an avenant says which one.
alter table sub_contract_line add column if not exists amendment_id uuid references sub_amendment(id);
create index if not exists idx_sub_contract_line_amendment on sub_contract_line (org_id, amendment_id) where amendment_id is not null;

-- Final once saved.
create or replace function hydra_sub_amendment_guard() returns trigger language plpgsql as $$
begin
  raise exception 'HYDRA:SUB_AMENDMENT_LOCKED:Un avenant enregistré ne se modifie pas : corrigez par un nouvel avenant.';
end $$;

drop trigger if exists trg_sub_amendment_guard on sub_amendment;
create trigger trg_sub_amendment_guard before update or delete on sub_amendment
  for each row execute function hydra_sub_amendment_guard();
drop trigger if exists trg_sub_amendment_line_guard on sub_amendment_line;
create trigger trg_sub_amendment_line_guard before update or delete on sub_amendment_line
  for each row execute function hydra_sub_amendment_guard();

do $$
declare t text;
begin
  foreach t in array array['sub_amendment', 'sub_amendment_line'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('drop policy if exists tenant_isolation on %I', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;

-- ST14: the stock exits given to a subcontractor on a chantier are read on each account and on the list (index only, no change to stock).
create index if not exists idx_stock_move_given on stock_move (org_id, project_id, party_id)
  where party_id is not null and move_type in ('OUT', 'DIRECT_USE');
