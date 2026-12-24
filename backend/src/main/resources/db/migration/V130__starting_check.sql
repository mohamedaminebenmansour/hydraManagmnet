-- V130 — T118 (docs/modules/platform/soldes-de-depart.md, D246): a balance copied from the past is « non vérifié » until a person compared it with a paper.
--   No row = not verified. The row names the version that was read: a corrected balance has a new version, so its mark comes back by itself.
create table starting_check (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  kind        text not null check (kind in ('SUB', 'MARKET', 'BOX', 'BANK')),
  ref_id      uuid not null,
  ref_version integer not null,
  amount      numeric(18,3) not null,
  proof       text not null check (length(trim(proof)) between 3 and 300),
  checked_by  uuid not null references app_user(id),
  checked_at  timestamptz not null default now(),
  undone_by   uuid references app_user(id),
  undone_at   timestamptz,
  undo_reason text check (length(trim(undo_reason)) between 3 and 300),
  constraint chk_starting_check_undone check ((undone_at is null) = (undone_by is null) and (undone_at is null) = (undo_reason is null))
);
create unique index uq_starting_check on starting_check (org_id, kind, ref_id, ref_version) where undone_at is null;
create index ix_starting_check_by on starting_check (checked_by);
create index ix_starting_check_undone_by on starting_check (undone_by) where undone_by is not null;
comment on column starting_check.ref_id is 'SUB: sub_attachment. MARKET: mkt_decompte. BOX: cash_gap decided OPENING. BANK: the first bank_statement of the account.';
comment on column starting_check.amount is 'The amount the person read that day.';

alter table starting_check enable row level security;
alter table starting_check force row level security;
create policy tenant_isolation on starting_check for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on starting_check to hydra_app;
revoke update, delete on starting_check from hydra_app;
grant update (undone_by, undone_at, undo_reason) on starting_check to hydra_app;
select hydra_enable_history('starting_check');
