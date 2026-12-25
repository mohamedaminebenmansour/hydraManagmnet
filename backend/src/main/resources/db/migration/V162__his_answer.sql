-- T169 (docs/modules/subcontract/releve.md RL1 to RL7, D287): before he is paid, the subcontractor says yes to his account, or contests a line.

create table sub_statement_answer (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  contract_id  uuid not null references sub_contract(id) on delete cascade,
  said_on      date not null,
  works        numeric(18,3) not null,
  due          numeric(18,3) not null,
  document_id  uuid not null references document(id),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now()
);
comment on table sub_statement_answer is 'He signed his statement: the work and the amount due that were on it. When the account changes afterwards, his yes is about the old one.';
create index ix_sub_answer_contract on sub_statement_answer (org_id, contract_id, created_at desc);
create index ix_sub_answer_document on sub_statement_answer (document_id);

create table sub_dispute (
  id             uuid primary key,
  org_id         uuid not null references organization(id),
  contract_id    uuid not null references sub_contract(id) on delete cascade,
  kind           text not null check (kind in ('ATTACHMENT', 'CHARGE', 'PAYMENT', 'OTHER')),
  attachment_id  uuid references sub_attachment(id),
  charge_id      uuid references sub_charge(id),
  movement_id    uuid references cash_movement(id),
  line_text      text not null check (length(line_text) between 1 and 300),
  amount         numeric(18,3),
  reason         text not null check (length(trim(reason)) between 3 and 500),
  document_id    uuid references document(id),
  status         text not null default 'OPEN' check (status in ('OPEN', 'KEPT', 'CORRECTED')),
  answer         text check (length(answer) <= 500),
  decided_by     uuid references app_user(id),
  decided_at     timestamptz,
  created_by     uuid not null references app_user(id),
  created_at     timestamptz not null default now(),
  constraint chk_sub_dispute_line check (num_nonnulls(attachment_id, charge_id, movement_id) = case when kind = 'OTHER' then 0 else 1 end),
  constraint chk_sub_dispute_decided check ((status = 'OPEN') = (decided_at is null))
);
comment on table sub_dispute is 'One line of his account that he contests, with his reason. A contested deduction is not deducted until a person decides (AS4).';
create index ix_sub_dispute_contract on sub_dispute (org_id, contract_id, status);
create unique index uq_sub_dispute_attachment on sub_dispute (attachment_id) where status = 'OPEN' and attachment_id is not null;
create unique index uq_sub_dispute_charge on sub_dispute (charge_id) where status = 'OPEN' and charge_id is not null;
create unique index uq_sub_dispute_movement on sub_dispute (movement_id) where status = 'OPEN' and movement_id is not null;
create index ix_sub_dispute_document on sub_dispute (document_id) where document_id is not null;

alter table sub_statement_answer enable row level security;
alter table sub_statement_answer force row level security;
create policy tenant_isolation on sub_statement_answer for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
alter table sub_dispute enable row level security;
alter table sub_dispute force row level security;
create policy tenant_isolation on sub_dispute for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on sub_statement_answer to hydra_app;
grant select, insert, update on sub_dispute to hydra_app;
select hydra_enable_history('sub_statement_answer', 'contract_id');
select hydra_enable_history('sub_dispute', 'contract_id');

-- What is due before any payment: his yes is compared with it, and « left » starts from it. The same sums as V161, in two pieces.
create function hydra_sub_due(p_contract uuid) returns numeric language sql stable as $$
  select w.ttc - w.kept
         - coalesce((select sum(case x.source when 'STOCK' then round(hydra_handed_qty(sm.id) * x.unit_price, 3) when 'LENT' then round(x.quantity * x.unit_price, 3) else m.amount end)
                       from sub_charge x left join stock_move sm on sm.id = x.stock_move_id left join cash_movement m on m.id = x.movement_id
                      where x.contract_id = c.id and x.archived_at is null and x.decision = 'DEDUCT'
                        and (x.source in ('STOCK', 'LENT') or (m.status = 'POSTED' and m.reverses_id is null
                                                    and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')))), 0)
         - coalesce((select sum(a.opening_supplied + a.opening_paid_for) from sub_attachment a
                      where a.contract_id = c.id and a.opening and a.archived_at is null), 0)
    from sub_contract c cross join lateral hydra_sub_work(c.id, null) w where c.id = p_contract
$$;

create or replace function hydra_sub_left(p_contract uuid, p_except uuid) returns numeric language sql stable as $$
  select hydra_sub_due(c.id)
         - coalesce((select sum(a.opening_paid) from sub_attachment a
                      where a.contract_id = c.id and a.opening and a.archived_at is null), 0)
         - coalesce((select sum(hydra_sub_counted(m.id, m.amount)) from cash_movement m
                      where m.org_id = c.org_id and m.party_id = c.party_id and m.project_id = c.project_id and m.movement_type = 'OUT'
                        and m.id is distinct from p_except
                        and (m.status = 'POSTED' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                               and not hydra_sub_covered(c.id, m.movement_date, coalesce(m.posted_at, m.created_at))
                             or m.status = 'DRAFT' and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))), 0)
         + case when c.advance_way = 'ONCE' then 0 else coalesce((select v.open from hydra_sub_advance(c.id, p_except) v where v.number is null), 0) end
    from sub_contract c where c.id = p_contract
$$;
