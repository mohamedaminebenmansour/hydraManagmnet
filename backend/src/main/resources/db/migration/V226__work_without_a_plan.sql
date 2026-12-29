-- V226 — T395 (docs/modules/place/grands-ouvrages.md GO7 to GO10): a work said on site that the office has not drawn. Never a quantity: the metres stay in lin_seen and lin_measure.
create table wrk_step (
  entry_id   uuid primary key references site_entry(id),
  org_id     uuid not null references organization(id),
  project_id uuid not null references project(id),
  kind       text not null check (kind in ('PIPE', 'TANK', 'STATION', 'OTHER')),
  ouvrage_id uuid references ouvrage(id) on delete set null,
  step       text not null check (length(step) between 1 and 80),
  kept_by    uuid references app_user(id),
  kept_at    timestamptz,
  created_at timestamptz not null default now(),
  constraint ck_wrk_step_kept check ((kept_by is null) = (kept_at is null))
);
comment on table wrk_step is 'T395: the big work and the step that a site says without a plan. It has its place when lin_seen or pce_step names the same entry, or when the office says that it is good like this (kept_at).';
create index ix_wrk_step_site on wrk_step (org_id, project_id) where kept_at is null;
alter table wrk_step enable row level security;
alter table wrk_step force row level security;
create policy tenant_isolation on wrk_step for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on wrk_step to hydra_app;
select hydra_enable_history('wrk_step', 'entry_id');
