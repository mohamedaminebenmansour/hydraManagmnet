-- T160 (docs/modules/period/vrai-mois.md VM1 to VM5, D288): the first real months are kept twice, in HYDRA and in the Excel of the office. Each difference gets a name.
create table month_compare (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  month         date not null check (extract(day from month) = 1),
  kind          text not null check (kind in ('POT_IN', 'POT_OUT', 'POT_END', 'SITE_OUT')),
  pot_id        uuid references cash_pot(id),
  project_id    uuid references project(id),
  excel_amount  numeric(18,3) not null,
  hydra_amount  numeric(18,3) not null,
  cause         text check (length(trim(cause)) between 3 and 120),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  updated_by    uuid references app_user(id),
  updated_at    timestamptz,
  constraint chk_month_compare_ref check ((kind = 'SITE_OUT') = (project_id is not null) and (kind = 'SITE_OUT') = (pot_id is null))
);
comment on table month_compare is 'A total typed from the Excel of the office. The figure of HYDRA is calculated at each reading; hydra_amount is only what it said when the cause was written.';
create unique index uq_month_compare on month_compare (org_id, month, kind, coalesce(pot_id, project_id));
create index ix_month_compare_pot on month_compare (pot_id) where pot_id is not null;
create index ix_month_compare_project on month_compare (project_id) where project_id is not null;

alter table month_compare enable row level security;
alter table month_compare force row level security;
create policy tenant_isolation on month_compare for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update, delete on month_compare to hydra_app;
select hydra_enable_history('month_compare', null);
