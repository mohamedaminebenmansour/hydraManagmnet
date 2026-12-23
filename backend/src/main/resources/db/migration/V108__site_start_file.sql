-- V108 — T62 (docs/modules/project/dossier-de-depart.md DD3, D214): what a person said is not needed on a chantier. Everything else is read from the records.

create table if not exists project_start_skip (
  id         uuid primary key default gen_random_uuid(),
  org_id     uuid not null references organization(id),
  project_id uuid not null references project(id) on delete cascade,
  item       text not null check (item in ('IDENTITY', 'TEAM', 'VISAS', 'BORDEREAU', 'MARKET', 'OPENING_MARKET', 'OPENING_SUB', 'CASH')),
  reason     text not null check (length(trim(reason)) between 3 and 300),
  created_by uuid not null references app_user(id),
  created_at timestamptz not null default now(),
  unique (project_id, item)
);
create index if not exists ix_project_start_skip_org on project_start_skip (org_id);
alter table project_start_skip enable row level security;
alter table project_start_skip force row level security;
drop policy if exists tenant_isolation on project_start_skip;
create policy tenant_isolation on project_start_skip for all using (org_id = (select hydra_current_org()))
  with check (org_id = (select hydra_current_org()));
select hydra_enable_history('project_start_skip', 'project_id');
grant select, insert, update, delete on project_start_skip to hydra_app;
