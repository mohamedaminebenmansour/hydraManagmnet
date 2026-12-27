-- V183 — T218 (docs/modules/field/pointage.md PT-16, D313): « Semaine vérifiée ». One line per chantier and week, from Monday.
-- What was changed after it is read from the sheets themselves; checking again moves the time.
create table crew_week_check (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  project_id  uuid not null references project(id),
  week        date not null check (extract(isodow from week) = 1),
  checked_by  uuid not null references app_user(id),
  checked_at  timestamptz not null default now(),
  constraint uq_crew_week_check unique (org_id, project_id, week)
);
comment on table crew_week_check is 'Somebody read the sheets of this week and agrees. It closes nothing: a sheet changed after it is said on the page.';
create index ix_crew_week_check_project on crew_week_check (project_id);
alter table crew_week_check enable row level security;
alter table crew_week_check force row level security;
create policy tenant_isolation on crew_week_check for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on crew_week_check to hydra_app;
select hydra_enable_history('crew_week_check', 'project_id');
