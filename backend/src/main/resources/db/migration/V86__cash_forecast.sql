-- V86 — T31 (docs/modules/cash/prevision-13-semaines.md, D162): the 13-week forecast.
-- The forecast itself is calculated (tn.hydra.cash.forecast) from the invoices, the payments and the accounts: only what a person types is stored here (PV10).

-- 1. A line typed by a person: client money expected, salaries, a loan… monthly when repeat_until is set (PV3, PV6).
create table if not exists cash_forecast_item (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  direction     text not null check (direction in ('IN', 'OUT')),
  label         text not null check (length(trim(label)) between 2 and 120),
  amount        numeric(18,3) not null check (amount > 0),
  due_date      date not null,
  repeat_until  date check (repeat_until is null or repeat_until >= due_date),
  project_id    uuid references project(id),
  note          text check (note is null or length(note) <= 500),
  version       integer not null default 0,
  archived_at   timestamptz,
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  updated_by    uuid references app_user(id),
  updated_at    timestamptz
);
create index if not exists idx_cash_forecast_item_org on cash_forecast_item (org_id, due_date) where archived_at is null;

-- 2. The tax calendar of the company (PV5). No row = the defaults of tn.hydra.cash.forecast.TaxCalendar.
--    months: 1 to 12; day: 1 to 31, a day after the end of a month is its last day. amount null = « montant à saisir ».
create table if not exists tax_calendar_item (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  label       text not null check (length(trim(label)) between 2 and 80),
  months      smallint[] not null check (cardinality(months) between 1 and 12 and months <@ array[1,2,3,4,5,6,7,8,9,10,11,12]::smallint[]),
  day         smallint not null check (day between 1 and 31),
  amount      numeric(18,3) check (amount is null or amount >= 0),
  active      boolean not null default true,
  position    smallint not null default 0,
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now()
);
create unique index if not exists uq_tax_calendar_item on tax_calendar_item (org_id, lower(label));

do $$
declare t text;
begin
  foreach t in array array['cash_forecast_item', 'tax_calendar_item'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('drop policy if exists tenant_isolation on %I', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;

-- 3. Two more money alerts (PV8 doc 50 A1 on the forecast, PV9 doc 50 A13), calculated like the others.
alter table money_alert_setting drop constraint if exists money_alert_setting_code_check;
alter table money_alert_setting add constraint money_alert_setting_code_check
  check (code in ('GAP', 'NEGATIVE', 'LOW', 'FORECAST_LOW', 'STATEMENT', 'UNSEEN', 'NOT_COUNTED', 'NO_PAPER', 'ADVANCE', 'SITE_CASH', 'TAX_DUE', 'CASH_LIMIT'));
