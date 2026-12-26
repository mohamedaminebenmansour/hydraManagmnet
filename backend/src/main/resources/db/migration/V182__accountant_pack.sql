-- T207 (docs/modules/period/mois-du-comptable.md): each file of the month made for the accountant. The next one says what changed since the last.
create table accountant_pack (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization (id),
  month        date not null check (extract(day from month) = 1),
  made_by      uuid not null references app_user (id),
  made_at      timestamptz not null default now(),
  provisional  boolean not null,
  lines        integer not null default 0 check (lines >= 0),
  files        integer not null default 0 check (files >= 0),
  to_ask       integer not null default 0 check (to_ask >= 0)
);
create index ix_accountant_pack_month on accountant_pack (org_id, month, made_at desc);
create index ix_accountant_pack_by on accountant_pack (made_by);
alter table accountant_pack enable row level security;
alter table accountant_pack force row level security;
create policy tenant_isolation on accountant_pack for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on accountant_pack to hydra_app;
revoke update, delete on accountant_pack from hydra_app;
select hydra_enable_history('accountant_pack');
