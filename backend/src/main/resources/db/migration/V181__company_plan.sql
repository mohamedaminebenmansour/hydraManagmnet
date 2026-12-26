-- T205 (docs/modules/platform/entreprises-clientes.md, AB1 to AB9): how long a company writes in HYDRA. After its end it reads everything and takes everything; nothing is ever deleted by a date.
-- No line = no end: every company of before this step.
create table company_plan (
  org_id      uuid primary key references organization (id),
  kind        text not null check (kind in ('TRIAL', 'ACTIVE', 'STOPPED')),
  ends_on     date,
  warn_days   integer not null default 14 check (warn_days between 0 and 90),
  grace_days  integer not null default 7 check (grace_days between 0 and 90),
  changed_at  timestamptz not null default now(),
  constraint chk_company_plan_end check (kind <> 'TRIAL' or ends_on is not null)
);
comment on column company_plan.ends_on is 'The last day, included. Null: no end.';
alter table company_plan enable row level security;
alter table company_plan force row level security;
-- The company reads its line and cannot change it: only the command of the server does, with the owner connection.
create policy tenant_read on company_plan for select using (org_id = (select hydra_current_org()));
grant select on company_plan to hydra_app;
revoke insert, update, delete on company_plan from hydra_app;
select hydra_enable_history('company_plan');

-- One place says when a company stops writing: the door of the addresses, the clocks and the screens ask it.
create function hydra_plan_state(p company_plan) returns text language sql stable as $$
  select case when p.kind = 'STOPPED' or p.ends_on + p.grace_days < current_date then 'READ_ONLY'
              when p.ends_on < current_date then 'GRACE'
              when p.ends_on - p.warn_days <= current_date then 'ENDING'
              else 'OPEN' end
$$;
create function hydra_company_writes(p_org uuid) returns boolean language sql stable as $$
  select not exists (select 1 from company_plan p where p.org_id = p_org and hydra_plan_state(p) = 'READ_ONLY')
$$;
grant execute on function hydra_plan_state(company_plan), hydra_company_writes(uuid) to hydra_app;
