-- V107 — T88 (docs/modules/market/vie-du-decompte.md, D213): the dates of a client bill, and the money a person places on another bill than the oldest.
-- States, amounts left and delays are calculated (tn.hydra.market.BillLife): only what a person says is stored.

-- 1. CB9: how long the client may take. Not a rate: it changes no figure, so it stays open after the first bill (hydra_mkt_guard does not list it). ------------
alter table mkt_market add column accept_days integer not null default 8 check (accept_days between 0 and 365);
alter table mkt_market add column pay_days    integer not null default 45 check (pay_days between 0 and 730);
comment on column mkt_market.accept_days is 'Days the client has to answer after the filing. 8: décret 2014-1039 art. 101.';
comment on column mkt_market.pay_days is 'Days the client has to pay after the acceptance. 45: art. 103, 30 for the order and 15 for the accountant.';

-- 2. The steps: one row per date, cancelled but never erased (CB2). ---------------------------------------------------------------------------------------
create table mkt_bill_step (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  decompte_id   uuid not null references mkt_decompte(id),
  kind          text not null check (kind in ('FILED', 'RETURNED', 'ACCEPTED', 'SENT')),
  on_date       date not null,
  note          text check (note is null or length(note) <= 500),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  cancelled_by  uuid references app_user(id),
  cancelled_at  timestamptz,
  constraint chk_mkt_bill_step_note check (kind <> 'RETURNED' or length(trim(coalesce(note, ''))) >= 3),
  constraint chk_mkt_bill_step_cancel check ((cancelled_at is null) = (cancelled_by is null))
);
create index ix_mkt_bill_step_decompte on mkt_bill_step (org_id, decompte_id);

-- 3. What a person said about a receipt (CB5). decompte_id null: the start advance. -----------------------------------------------------------------------------
create table mkt_receipt_place (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  market_id     uuid not null references mkt_market(id),
  movement_id   uuid not null references cash_movement(id),
  decompte_id   uuid references mkt_decompte(id),
  amount        numeric(18,3) not null check (amount > 0),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now()
);
create unique index uq_mkt_receipt_place on mkt_receipt_place (movement_id, coalesce(decompte_id, market_id));
create index ix_mkt_receipt_place_market on mkt_receipt_place (org_id, market_id);
create index ix_mkt_receipt_place_decompte on mkt_receipt_place (org_id, decompte_id);

-- 4. Row security and history (DB-01). ------------------------------------------------------------------------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['mkt_bill_step', 'mkt_receipt_place'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
select hydra_enable_history('mkt_bill_step', 'decompte_id');
select hydra_enable_history('mkt_receipt_place', 'market_id');
