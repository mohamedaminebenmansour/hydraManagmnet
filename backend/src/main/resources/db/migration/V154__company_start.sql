-- V154 — T157 (docs/modules/platform/mise-en-route.md ME-3, D279): what a person said about a line of « Mise en route ». Everything else is read from the records.

create table if not exists company_start_mark (
  id         uuid primary key default gen_random_uuid(),
  org_id     uuid not null references organization(id),
  -- RATES: the rates were read again with the accountant. PAGE: no longer on the home page. The others: « Rien à reprendre », with a reason.
  item       text not null check (item in ('RATES', 'MONEY', 'SITE', 'CONTRACTS', 'SUPPLIERS', 'PAGE')),
  reason     text not null check (length(trim(reason)) between 3 and 300),
  created_by uuid not null references app_user(id),
  created_at timestamptz not null default now(),
  unique (org_id, item)
);
alter table company_start_mark enable row level security;
alter table company_start_mark force row level security;
drop policy if exists tenant_isolation on company_start_mark;
create policy tenant_isolation on company_start_mark for all using (org_id = (select hydra_current_org()))
  with check (org_id = (select hydra_current_org()));
select hydra_enable_history('company_start_mark');
grant select, insert, update, delete on company_start_mark to hydra_app;
