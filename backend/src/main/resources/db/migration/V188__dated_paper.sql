-- V188 — T238 (docs/modules/letter/papiers.md, D318): « Papiers à renouveler ». A paper that ends on a day: insurance, certificate, visit of a machine, permit.
-- The cautions of a market and the guarantees of a subcontractor keep their own tables: the page reads them there, never copied here.
create table dated_paper (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  project_id   uuid references project(id),                              -- null: a paper of the whole company
  kind         text not null check (kind in ('INSURANCE', 'TAX', 'SOCIAL', 'APPROVAL', 'MACHINE', 'PERMIT', 'OTHER')),
  who          text not null check (length(trim(who)) between 2 and 120), -- our company, a subcontractor, a machine
  reference    text check (length(trim(reference)) between 1 and 60),
  ends_on      date not null,
  remind_days  smallint not null default 30 check (remind_days between 1 and 180),
  note         text check (length(note) <= 300),
  version      integer not null default 0,
  closed_at    timestamptz,                                              -- not followed any more; kept
  created_by   uuid not null references app_user(id),
  updated_by   uuid references app_user(id),
  created_at   timestamptz not null default now(),
  updated_at   timestamptz
);
comment on table dated_paper is 'A paper that ends on a day. Renewed = its new day is written, and the history keeps the old one.';
create index ix_dated_paper_end on dated_paper (org_id, ends_on) where closed_at is null;
create index ix_dated_paper_project on dated_paper (project_id) where project_id is not null;

alter table dated_paper enable row level security;
alter table dated_paper force row level security;
create policy tenant_isolation on dated_paper for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on dated_paper to hydra_app;
select hydra_enable_history('dated_paper');
