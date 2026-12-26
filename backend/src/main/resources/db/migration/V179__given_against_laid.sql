-- T41 (docs/modules/stock/donne-et-pose.md GL1 to GL9, D309): what was given against what was laid, and the fuel against the hours. Nothing calculated is stored.

-- 1. How much may be missing without a question, by family. Null = the limit of the company (control SUB_MATERIAL_LEFT).
alter table item_family
  add column tolerance_pct numeric(5,2) check (tolerance_pct between 0 and 100),
  add column fuel boolean not null default false;
comment on column item_family.tolerance_pct is 'Offcuts and losses accepted, in % of what was given. Null: the limit of the company.';
comment on column item_family.fuel is 'Fuel for the machines: what leaves a store in litres is compared with the litres of the sheets.';

-- 2. What a machine burns in one hour, said by a person. Null = its other months are used.
alter table site_resource add column litres_per_hour numeric(8,2) check (litres_per_hour > 0);

-- 3. A person answers for a gap of fuel. It covers the litres it names: when the gap grows, the question comes back. A correction is a new line.
create table fuel_word (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  resource_id  uuid references site_resource(id),
  month        date not null check (month = date_trunc('month', month)::date),
  litres       numeric(18,3) not null check (litres > 0),
  reason       text not null check (length(trim(reason)) between 3 and 300),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now()
);
comment on table fuel_word is 'resource_id null: the litres that left the store and are on no sheet.';
create index ix_fuel_word_month on fuel_word (org_id, project_id, month, created_at desc);
create index ix_fuel_word_resource on fuel_word (resource_id) where resource_id is not null;
alter table fuel_word enable row level security;
alter table fuel_word force row level security;
create policy tenant_isolation on fuel_word for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on fuel_word to hydra_app;
select hydra_enable_history('fuel_word', 'project_id');
