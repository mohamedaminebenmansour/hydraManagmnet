-- V124 — R-54-12 (docs/modules/market/argent-a-reclamer.md, D234): what the company may ask its client: advance, price update, interest for late payment, indemnity.
-- What HYDRA finds is never stored: tn.hydra.market.claim calculates it each time. Only what a person decided is written here. No table of the money module is written.

-- 1. Two more figures of the contract card. -------------------------------------------------------------------------------------------------------------------------
alter table mkt_contract_card add column offer_on date;
alter table mkt_contract_card add column advance_percent numeric(5,2) check (advance_percent > 0 and advance_percent <= 100);
comment on column mkt_contract_card.offer_on is 'The day the price was offered: the price update counts from here.';
comment on column mkt_contract_card.advance_percent is 'The advance the contract allows, in percent of the amount HT; null: the contract gives none, or nobody has read it yet.';

-- 2. The rules of the company. One row per company, made at the first change. ---------------------------------------------------------------------------------------
create table mkt_claim_setting (
  org_id       uuid primary key references organization(id),
  update_days  integer not null default 120 check (update_days between 0 and 3650),
  year_days    integer not null default 365 check (year_days in (360, 365)),
  min_amount   numeric(18,3) not null default 100 check (min_amount >= 0),
  answer_days  integer not null default 30 check (answer_days between 0 and 365),
  version      integer not null default 0,
  updated_by   uuid references app_user(id),
  updated_at   timestamptz not null default now()
);
comment on column mkt_claim_setting.update_days is 'More days than this between the offer and the order to start: the prices may be updated (décret 2014-1039, art. 36: 120).';
comment on column mkt_claim_setting.min_amount is 'Interest under this amount is shown, but not proposed.';

-- 3. The interest rate, by date: a person copies it from the central bank. A mistake is cancelled, the past keeps its rate. ----------------------------------------------
create table mkt_interest_rate (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  starts_on     date not null,
  rate          numeric(6,3) not null check (rate >= 0 and rate <= 100),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  cancelled_at  timestamptz,
  cancelled_by  uuid references app_user(id)
);
create unique index uq_mkt_interest_rate on mkt_interest_rate (org_id, starts_on) where cancelled_at is null;

-- 4. What a person decided to ask, or not to ask. -------------------------------------------------------------------------------------------------------------------
create table mkt_claim (
  id               uuid primary key,
  org_id           uuid not null references organization(id),
  market_id        uuid not null references mkt_market(id),
  kind             text not null check (kind in ('ADVANCE', 'PRICE_UPDATE', 'LATE_INTEREST', 'INDEMNITY')),
  stop_id          uuid references mkt_stop(id),
  amount           numeric(18,3) check (amount > 0),
  reason           text,
  detail           text,
  note             text check (length(note) <= 1000),
  drop_reason      text check (length(trim(drop_reason)) between 3 and 300),
  asked_on         date,
  ask_ref          text check (length(ask_ref) <= 60),
  answered_on      date,
  accepted_amount  numeric(18,3) check (accepted_amount > 0),
  answer_note      text check (length(answer_note) <= 500),
  cancelled_at     timestamptz,
  cancelled_by     uuid references app_user(id),
  cancel_reason    text check (length(trim(cancel_reason)) between 3 and 300),
  version          integer not null default 0,
  created_by       uuid not null references app_user(id),
  created_at       timestamptz not null default now(),
  updated_by       uuid references app_user(id),
  updated_at       timestamptz,
  constraint chk_mkt_claim_amount check (amount is not null or drop_reason is not null),
  constraint chk_mkt_claim_drop check (drop_reason is null or asked_on is null),
  constraint chk_mkt_claim_answer check (answered_on is null or (asked_on is not null and answered_on >= asked_on)),
  constraint chk_mkt_claim_accepted check (accepted_amount is null or answered_on is not null),
  constraint chk_mkt_claim_stop check (stop_id is null or kind = 'INDEMNITY'),
  constraint chk_mkt_claim_cancel check ((cancelled_at is null) = (cancelled_by is null) and (cancelled_at is null) = (cancel_reason is null))
);
create index ix_mkt_claim_market on mkt_claim (org_id, market_id);
create unique index uq_mkt_claim_once on mkt_claim (market_id, kind) where cancelled_at is null and kind in ('ADVANCE', 'PRICE_UPDATE');
create unique index uq_mkt_claim_stop on mkt_claim (stop_id) where cancelled_at is null and stop_id is not null;
create index ix_mkt_claim_stop on mkt_claim (org_id, stop_id) where stop_id is not null;
comment on column mkt_claim.drop_reason is 'The company chose not to ask. For interest, amount is what it gave up: later interest is proposed again.';
comment on column mkt_claim.reason is 'Why it could be asked, as HYDRA said it that day.';
comment on column mkt_claim.detail is 'How the amount was calculated the day it was decided, one line per bill. Written by HYDRA, only for interest.';
comment on column mkt_claim.accepted_amount is 'What the client accepted. Null with answered_on: refused. The money itself comes through a décompte or a receipt.';

-- 5. A letter can speak of a claim: its stamp says the claim was asked. -----------------------------------------------------------------------------------------------
alter table let_letter add column claim_id uuid references mkt_claim(id);
create index ix_let_letter_claim on let_letter (org_id, claim_id) where claim_id is not null;

-- 6. Row security and history (DB-01). ------------------------------------------------------------------------------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['mkt_claim_setting', 'mkt_interest_rate', 'mkt_claim'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update, delete on %I to hydra_app', t);
  end loop;
end $$;
select hydra_enable_history('mkt_claim_setting');
select hydra_enable_history('mkt_interest_rate');
select hydra_enable_history('mkt_claim', 'market_id');

-- 7. Finance follows the payments of the client (CB10) and may claim: it also writes the letter of its claim. ---------------------------------------------------------
insert into role_permission (role_id, permission_id)
select r.id, 'LETTER_WRITE' from role r where r.org_id is null and r.code = 'FINANCE'
on conflict (role_id, permission_id) do nothing;
