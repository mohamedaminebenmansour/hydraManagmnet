-- V231 — T377 (docs/modules/field/rapport-du-mois.md RM16): the columns of « Travaux faits » in the order of the company, with its own words, so that its file and the one of HYDRA are laid side by side.
-- No line: the columns of HYDRA, for everybody.
create table site_report_setting (
  org_id     uuid primary key references organization(id),
  columns    jsonb not null check (jsonb_typeof(columns) = 'array' and jsonb_array_length(columns) between 2 and 9),
  updated_by uuid not null references app_user(id),
  updated_at timestamptz not null default now()
);
comment on table site_report_setting is 'T377: the columns of the reports of a company. Only words and an order: no number is kept here.';
comment on column site_report_setting.columns is '[{"key":"DONE","label":"Quantité du mois"}], in order. label null: the word of HYDRA. The keys are those of ReportColumn.';
create index ix_site_report_setting_updated_by on site_report_setting (updated_by);
alter table site_report_setting enable row level security;
alter table site_report_setting force row level security;
create policy tenant_isolation on site_report_setting for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on site_report_setting to hydra_app;
select hydra_enable_history('site_report_setting');
