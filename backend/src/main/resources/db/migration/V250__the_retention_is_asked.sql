-- V250 — T443 (docs/modules/subcontract/retenue-rendue.md RR1 to RR7): the retention of a subcontractor is given back against a paper. One person asks, the gérant confirms.
-- sub_contract.received_on is written only at the yes: every calculation reads it there, so nothing is owed while the question waits.

alter table sub_contract add column retention_back_days int check (retention_back_days between 0 and 3650);
comment on column sub_contract.retention_back_days is 'T443: the contract says to give the retention back this number of days after the réception. Null: the contract says nothing.';

create table sub_retention_ask (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  contract_id   uuid not null references sub_contract(id) on delete cascade,
  status        text not null default 'OPEN' check (status in ('OPEN', 'GIVEN', 'REFUSED', 'WITHDRAWN', 'TAKEN_BACK')),
  basis         text not null check (basis in ('RECEPTION_DEFINITIVE', 'CAUTION')),
  paper_day     date not null,
  reference     text check (length(reference) between 1 and 80),
  document_id   uuid references document(id),
  amount        numeric(18,3) not null,
  done_percent  numeric(7,1) not null,
  reason        text check (length(reason) between 3 and 500),
  asked_by      uuid not null references app_user(id),
  asked_at      timestamptz not null default now(),
  answer        text check (length(answer) between 3 and 300),
  decided_by    uuid references app_user(id),
  decided_at    timestamptz,
  constraint ck_sub_retention_ask_decided check ((status = 'OPEN') = (decided_at is null) and (decided_at is null) = (decided_by is null))
);
comment on table sub_retention_ask is 'T443: who asked to give the retention back, with which paper, the amount and the part of the contract done that day, and who said yes or no.';
create unique index uq_sub_retention_ask_open on sub_retention_ask (contract_id) where status = 'OPEN';
create index ix_sub_retention_ask_contract on sub_retention_ask (org_id, contract_id);
create index ix_sub_retention_ask_document on sub_retention_ask (document_id);
create index ix_sub_retention_ask_asked_by on sub_retention_ask (asked_by);
create index ix_sub_retention_ask_decided_by on sub_retention_ask (decided_by);
alter table sub_retention_ask enable row level security;
alter table sub_retention_ask force row level security;
create policy tenant_isolation on sub_retention_ask for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on sub_retention_ask to hydra_app;
select hydra_enable_history('sub_retention_ask', 'contract_id');
insert into module_part (module, kind, code) values ('SUBCONTRACT', 'ACTION', 'SUB_RETENTION');
