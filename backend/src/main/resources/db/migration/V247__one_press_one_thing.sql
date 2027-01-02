-- T439: one press of a person makes one thing, also when the answer was lost and the same press is sent again.
-- The page gives a number to the press; it is kept in the same transaction as what is made. No information about the work is here.
create table press_key (
  id         uuid primary key default gen_random_uuid(),
  org_id     uuid not null references organization(id),
  client_key uuid not null,
  created_by uuid not null references app_user(id),
  created_at timestamptz not null default now()
);
create unique index uq_press_key on press_key (org_id, client_key);
create index ix_press_key_age on press_key (org_id, created_at);
create index ix_press_key_by on press_key (created_by);

alter table press_key enable row level security;
alter table press_key force row level security;
create policy tenant_isolation on press_key for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
