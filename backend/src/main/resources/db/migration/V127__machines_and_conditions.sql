-- V127 — T116 (docs/modules/field/feuille-du-jour.md FJ12 to FJ16, D243): what cannot be found again later, said on the day.
--   1. a machine is ours or hired, and from whom;
--   2. a line says the litres put in the machine, and whose people or machine it was when it is a subcontractor's;
--   3. the conditions of the day (ground, water, depth, access, weather), from a list the company changes.

-- 1. The machine ----------------------------------------------------------------------------------------------------------
alter table site_resource add column origin text check (origin in ('OWN', 'HIRED'));
alter table site_resource add column supplier_id uuid references party(id);
alter table site_resource add constraint chk_site_resource_origin check ((origin is null or kind = 'MACHINE') and (supplier_id is null or origin = 'HIRED'));
create index ix_site_resource_supplier on site_resource (org_id, supplier_id) where supplier_id is not null;
comment on column site_resource.origin is 'OWN: the company has it. HIRED: hired, from supplier_id when it is known. Empty = not said yet.';

-- 2. The line -------------------------------------------------------------------------------------------------------------
alter table site_day_line add column fuel_litres numeric(18,4) check (fuel_litres > 0 and fuel_litres <= 5000);
alter table site_day_line add column contract_id uuid references sub_contract(id);
create index ix_site_day_line_contract on site_day_line (org_id, contract_id) where contract_id is not null;
comment on column site_day_line.fuel_litres is 'Litres put in this machine that day. Empty = none, or nobody said.';
comment on column site_day_line.contract_id is 'The people or the machine of this subcontract. Empty = ours. Their hours are counted, never priced with our cost of an hour.';

-- 3. The conditions -------------------------------------------------------------------------------------------------------
create table site_condition (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  family      text not null check (family in ('GROUND', 'WATER', 'DEPTH', 'ACCESS', 'WEATHER')),
  label       text not null check (length(trim(label)) between 2 and 40),
  sort_order  integer not null default 0,
  archived_at timestamptz,
  created_by  uuid references app_user(id),
  created_at  timestamptz not null default now(),
  updated_by  uuid references app_user(id),
  updated_at  timestamptz
);
create unique index uq_site_condition on site_condition (org_id, family, lower(trim(label))) where archived_at is null;
comment on table site_condition is 'The words a site manager may choose for the day. WEATHER is not copied from the day before.';

create table site_day_condition (
  day_id       uuid not null references site_day(id),
  condition_id uuid not null references site_condition(id),
  org_id       uuid not null references organization(id),
  primary key (day_id, condition_id)
);
create index ix_site_day_condition on site_day_condition (org_id, condition_id);

do $$
declare t text;
begin
  foreach t in array array['site_condition', 'site_day_condition'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
grant select, insert, update on site_condition to hydra_app;
grant select, insert, delete on site_day_condition to hydra_app;
select hydra_enable_history('site_condition');
select hydra_enable_history('site_day_condition', 'day_id');
