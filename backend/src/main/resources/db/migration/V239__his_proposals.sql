-- V239 — T384 (docs/modules/subcontract/compte-du-sous-traitant.md CS14 to CS20): a subcontractor proposes his people by trade, his machines and his problems. Nothing counts before our foreman confirms.
-- Apart from site_entry, site_day and ticket on purpose: no page, no total and no cost of the company can read a proposal by accident.
create table sub_proposal (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  contract_id  uuid not null references sub_contract(id),
  person_id    uuid not null references sub_person(id),
  kind         text not null check (kind in ('TEAM', 'PROBLEM')),
  day          date not null,
  captured_at  timestamptz not null,
  received_at  timestamptz not null default now(),
  category     text check (length(category) <= 60),
  note         text check (length(note) <= 500),
  status       text not null default 'PENDING' check (status in ('PENDING', 'ACCEPTED', 'REFUSED', 'REPLACED')),
  refuse_code  text check (refuse_code in ('COUNT', 'ABSENT', 'KNOWN')),
  answer_id    uuid,
  decided_by   uuid references app_user(id),
  decided_at   timestamptz,
  constraint ck_sub_proposal_problem check ((kind = 'PROBLEM') = (category is not null) and (kind = 'PROBLEM' or note is null)),
  constraint ck_sub_proposal_refused check ((status = 'REFUSED') = (refuse_code is not null)),
  constraint ck_sub_proposal_decided check ((status in ('ACCEPTED', 'REFUSED')) = (decided_by is not null and decided_at is not null))
);
comment on table sub_proposal is 'T384: what a subcontractor says of his day. REPLACED: he said it again before the answer. answer_id: the answer of our foreman, so that sending it twice counts once.';
create index ix_sub_proposal_waiting on sub_proposal (org_id, project_id, captured_at) where status = 'PENDING';
create index ix_sub_proposal_person on sub_proposal (person_id, captured_at);
create index ix_sub_proposal_contract on sub_proposal (contract_id, day);
create index ix_sub_proposal_decided_by on sub_proposal (decided_by) where decided_by is not null;

create table sub_proposal_line (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  proposal_id  uuid not null references sub_proposal(id),
  position     integer not null,
  kind         text not null check (kind in ('PEOPLE', 'MACHINE')),
  name         text not null check (length(name) between 1 and 80),
  quantity     numeric(10,2) not null check (quantity > 0 and quantity <= 200),
  hours        numeric(5,2) not null check (hours >= 0 and hours <= 24),
  idle_reason  text check (idle_reason in ('BREAKDOWN', 'WAITING', 'RAIN')),
  constraint ck_sub_proposal_line_idle check ((hours = 0) = (idle_reason is not null))
);
comment on table sub_proposal_line is 'A trade with a number, or a machine. Never the name of a person: the words come from a list.';
create index ix_sub_proposal_line on sub_proposal_line (proposal_id, position);

do $$
declare t text;
begin
  foreach t in array array['sub_proposal', 'sub_proposal_line'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
select hydra_enable_history('sub_proposal');
select hydra_enable_history('sub_proposal_line', 'proposal_id');
grant select, insert, update on sub_proposal to hydra_app;
grant select, insert on sub_proposal_line to hydra_app;
