-- V120 — T97 (docs/modules/subcontract/contrat-signe.md, D230): the signed contract locks its prices; approval of the buyer, clauses, who is paid.

create table sub_contract_check (
  contract_id           uuid primary key references sub_contract(id),
  org_id                uuid not null references organization(id),
  signed_at             timestamptz,
  signed_by             uuid references app_user(id),
  contract_document_id  uuid references document(id),
  approval              text check (approval in ('NEEDED', 'NOT_NEEDED')),
  approved_on           date,
  approval_ref          text check (length(approval_ref) <= 80),
  approval_document_id  uuid references document(id),
  payee_user_id         uuid references app_user(id),
  below_client_pct      numeric(5,2) check (below_client_pct >= 0 and below_client_pct < 100),
  unsign_reason         text check (length(unsign_reason) <= 300),
  version               integer not null default 0,
  updated_by            uuid references app_user(id),
  updated_at            timestamptz not null default now(),
  constraint chk_sub_contract_check_signed check ((signed_at is null) = (signed_by is null))
);
comment on table sub_contract_check is 'SG1 to SG5: the papers and conditions of a subcontract, checked when an attachement is validated.';
comment on column sub_contract_check.approval is 'SG2: empty = nobody said yet if the public buyer must accept this subcontractor (décret 2014-1039, art. 88-89).';
comment on column sub_contract_check.payee_user_id is 'SG4: the user of HYDRA who is this subcontractor, or is paid by him.';
create index ix_sub_contract_check_org on sub_contract_check (org_id, contract_id);

create table sub_contract_clause (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  contract_id  uuid not null references sub_contract(id),
  clause_id    uuid not null references company_list_item(id),
  created_by   uuid references app_user(id),
  created_at   timestamptz not null default now(),
  constraint uq_sub_contract_clause unique (contract_id, clause_id)
);
create index ix_sub_contract_clause_org on sub_contract_clause (org_id, contract_id);
create index ix_sub_contract_clause_item on sub_contract_clause (clause_id);

-- SG1: once signed, the prices, quantities and lines change only by an avenant, and the terms stay.
create or replace function hydra_sub_signed_guard() returns trigger language plpgsql as $$
declare v_contract uuid;
begin
  if tg_table_name = 'sub_contract' then
    if (new.project_id, new.party_id, new.price_basis, new.retention_rate, new.signed_on) is distinct from (old.project_id, old.party_id, old.price_basis, old.retention_rate, old.signed_on)
       and exists (select 1 from sub_contract_check k where k.contract_id = old.id and k.signed_at is not null) then
      raise exception 'HYDRA:SUBCONTRACT_SIGNED:Ce contrat est signé : ses conditions ne changent plus.';
    end if;
    return new;
  end if;
  v_contract := case when tg_op = 'INSERT' then new.contract_id else old.contract_id end;
  if exists (select 1 from sub_contract_check k where k.contract_id = v_contract and k.signed_at is not null) then
    if (tg_op = 'INSERT' and new.amendment_id is null) or tg_op = 'DELETE'
       or (tg_op = 'UPDATE' and (new.contract_id, new.unit_price, new.quantity, new.unit, new.designation) is distinct from (old.contract_id, old.unit_price, old.quantity, old.unit, old.designation)) then
      raise exception 'HYDRA:SUBCONTRACT_SIGNED:Ce contrat est signé : ses lignes et ses prix changent par un avenant.';
    end if;
  end if;
  return case when tg_op = 'DELETE' then old else new end;
end $$;
create trigger trg_sub_contract_signed before update on sub_contract for each row execute function hydra_sub_signed_guard();
create trigger trg_sub_contract_line_signed before insert or update or delete on sub_contract_line for each row execute function hydra_sub_signed_guard();

do $$
declare t text;
begin
  foreach t in array array['sub_contract_check', 'sub_contract_clause'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
select hydra_enable_history('sub_contract_check', 'contract_id');
select hydra_enable_history('sub_contract_clause', 'contract_id');
