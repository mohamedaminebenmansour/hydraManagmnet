-- V156 — T166 (docs/modules/subcontract/papiers-du-sous-traitant.md, D281): the guarantee of a subcontractor, and « ses ouvriers sont payés » for each situation.
-- What a person says, with its paper. HYDRA states nothing about the law, and keeps no name and no wage of his workers.

create table if not exists sub_guarantee (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  contract_id  uuid not null references sub_contract(id),
  -- GIVEN: we have it. MISSING: it is wanted and not given. NOT_NEEDED: a person said that this contract has none. No row: nobody said.
  answer       text not null check (answer in ('GIVEN', 'MISSING', 'NOT_NEEDED')),
  amount       numeric(18,3) check (amount > 0),
  until        date,
  document_id  uuid references document(id),
  version      integer not null default 1,
  said_by      uuid not null references app_user(id),
  said_at      timestamptz not null default now(),
  constraint uq_sub_guarantee unique (contract_id),
  constraint chk_sub_guarantee_given check (answer = 'GIVEN' or (amount is null and until is null))
);
create index if not exists ix_sub_guarantee_org on sub_guarantee (org_id, contract_id);

create table if not exists sub_wage_word (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  contract_id    uuid not null references sub_contract(id),
  attachment_id  uuid not null references sub_attachment(id),
  -- YES: his workers are paid for this situation. NO: they are not. No row: nobody said. On purpose there is no free text: it would fill with names.
  answer         text not null check (answer in ('YES', 'NO')),
  document_id    uuid references document(id),
  version        integer not null default 1,
  said_by        uuid not null references app_user(id),
  said_at        timestamptz not null default now(),
  constraint uq_sub_wage_word unique (attachment_id)
);
create index if not exists ix_sub_wage_word_contract on sub_wage_word (org_id, contract_id);

do $$
declare t text;
begin
  foreach t in array array['sub_guarantee', 'sub_wage_word'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('drop policy if exists tenant_isolation on %I', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update, delete on %I to hydra_app', t);
    perform hydra_enable_history(t, 'contract_id');
  end loop;
end $$;

-- The situations that are not fully paid yet, oldest first: what a payment is about (same reading as hydra_sub_invoice_left: the oldest is paid first).
create or replace function hydra_sub_open_situations(p_contract uuid, p_except uuid) returns table (attachment_id uuid, number integer) language sql stable as $$
  select a.id, a.number
    from sub_attachment a cross join lateral hydra_sub_work(p_contract, null) w cross join lateral hydra_sub_work(p_contract, a.number) n
   where a.contract_id = p_contract and a.status = 'VALIDATED' and a.archived_at is null and not a.opening
     and hydra_sub_left(p_contract, p_except) > (w.ttc - w.kept) - (n.ttc - n.kept)
   order by a.number
$$;
