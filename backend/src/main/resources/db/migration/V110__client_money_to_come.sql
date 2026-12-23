-- V110 — T65 (docs/modules/market/argent-attendu.md, D217): the dates of the client money that is still to come. Only what a person says is stored;
-- amounts left, delays and the other dates are calculated (tn.hydra.market.ExpectedMoney).

-- 1. AA8: they change no figure, so they stay open after the first bill (hydra_mkt_guard does not list them). ---------------------------------------------------
alter table mkt_market add column final_acceptance_on date;
alter table mkt_market add column retention_on date;
comment on column mkt_market.final_acceptance_on is 'Réception définitive. The retention is expected 4 months later (décret 2014-1039, art. 111).';
comment on column mkt_market.retention_on is 'The day a person expects the retention; it wins over the 4 months.';

-- 2. AA2: « Attendu le ». decompte_id null: the start advance. A new date cancels the one before; nothing is erased. ----------------------------------------------
create table mkt_expected_date (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  market_id     uuid not null references mkt_market(id),
  decompte_id   uuid references mkt_decompte(id),
  expected_on   date not null,
  note          text check (note is null or length(note) <= 300),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default clock_timestamp(),
  cancelled_by  uuid references app_user(id),
  cancelled_at  timestamptz,
  constraint chk_mkt_expected_cancel check ((cancelled_at is null) = (cancelled_by is null))
);
create unique index uq_mkt_expected_date on mkt_expected_date (market_id, coalesce(decompte_id, market_id)) where cancelled_at is null;
create index ix_mkt_expected_date_market on mkt_expected_date (org_id, market_id);
create index ix_mkt_expected_date_decompte on mkt_expected_date (org_id, decompte_id);

-- 3. AA9: the receipts that are the retention coming back. -----------------------------------------------------------------------------------------------------
create table mkt_retention_back (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  market_id     uuid not null references mkt_market(id),
  movement_id   uuid not null unique references cash_movement(id),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now()
);
create index ix_mkt_retention_back_market on mkt_retention_back (org_id, market_id);

-- 4. AA10: the cautions. blocked: our money the bank keeps until the release. ----------------------------------------------------------------------------------
create table mkt_caution (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  market_id     uuid not null references mkt_market(id),
  kind          text not null check (kind in ('BID', 'FINAL', 'ADVANCE', 'RETENTION', 'OTHER')),
  bank          text check (bank is null or length(trim(bank)) between 2 and 120),
  reference     text check (reference is null or length(reference) <= 60),
  amount        numeric(18,3) not null check (amount > 0),
  blocked       numeric(18,3) not null default 0 check (blocked >= 0),
  issued_on     date,
  expected_on   date,
  released_on   date,
  note          text check (note is null or length(note) <= 500),
  version       integer not null default 0,
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  updated_by    uuid references app_user(id),
  updated_at    timestamptz,
  archived_at   timestamptz,
  constraint chk_mkt_caution_blocked check (blocked <= amount),
  constraint chk_mkt_caution_dates check (issued_on is null or ((expected_on is null or expected_on >= issued_on) and (released_on is null or released_on >= issued_on)))
);
create index ix_mkt_caution_market on mkt_caution (org_id, market_id) where archived_at is null;

-- 5. Row security and history (DB-01). ------------------------------------------------------------------------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['mkt_expected_date', 'mkt_retention_back', 'mkt_caution'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t, 'market_id');
  end loop;
end $$;
