-- V202 — T349, D355 (docs/modules/market/fin-de-chantier.md, delai-et-arrets.md, essais-chantier.md): one date of acceptance, reserves asked in time, the age of a test.

-- 1. The « réception provisoire » was written in two places: the contract card (the clock and the penalty) and the end of the chantier. Now the market alone holds it.
update mkt_market m set provisional_acceptance_on = c.finished_on, updated_at = now()
  from mkt_contract_card c where c.market_id = m.id and m.provisional_acceptance_on is null and c.finished_on is not null;
-- Two different dates: the one said at the end of the chantier stays. The card takes it first, so that its history keeps the other one.
update mkt_contract_card c set finished_on = m.provisional_acceptance_on, updated_at = now()
  from mkt_market m where m.id = c.market_id and c.finished_on <> m.provisional_acceptance_on;
alter table mkt_contract_card drop column finished_on;
comment on column mkt_market.provisional_acceptance_on is 'Réception provisoire, as written on its report. The only place: it also stops the clock of the contract and its penalty.';

-- 2. A service order is read once: reserves are written, or somebody says that there are none. Without an answer the home page reminds until the last day.
alter table mkt_service_order add column no_reserve_at timestamptz;
alter table mkt_service_order add column no_reserve_by uuid references app_user(id);
alter table mkt_service_order add constraint chk_mkt_service_order_reserve check (no_reserve_at is null or reserved_on is null);
comment on column mkt_service_order.no_reserve_at is 'Somebody read the order and said: no reserves. Null: nobody has said it.';

-- 3. The day the laboratory tested the sample. Its age = this day − the day of the sample: calculated, never typed.
alter table site_test add column lab_on date;
alter table site_test add constraint chk_site_test_lab check (lab_on is null or (lab_on >= day and conform is not null));
comment on column site_test.lab_on is 'The day the laboratory tested the sample, as written on its report. Null: nobody has said it.';
