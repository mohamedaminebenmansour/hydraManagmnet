-- V122 — T94 (docs/modules/market/delai-et-arrets.md, D232): the contract card, the service orders that move the delay, the stops and their proof.
-- The end of the contract, the days left and the penalty are never stored: tn.hydra.market.delay.DelayClock calculates them each time.

-- 1. The rules of the company: a person changes them, never the code (DA10). One row per company, made at the first change. -------------------------------------
create table mkt_delay_setting (
  org_id         uuid primary key references organization(id),
  request_days   integer not null default 15 check (request_days between 0 and 365),
  answer_days    integer not null default 10 check (answer_days between 0 and 365),
  reserve_days   integer not null default 15 check (reserve_days between 0 and 365),
  warn_days      integer not null default 30 check (warn_days between 0 and 365),
  urgent_days    integer not null default 15 check (urgent_days between 0 and 365),
  proof_mode     text not null default 'WARN' check (proof_mode in ('WARN', 'BLOCK')),
  penalty_rate   numeric(7,3) not null default 1 check (penalty_rate between 0 and 100),
  penalty_cap    numeric(5,2) not null default 5 check (penalty_cap between 0 and 100),
  start_rule     text not null default 'DAY_AFTER' check (start_rule in ('SAME_DAY', 'DAY_AFTER')),
  version        integer not null default 0,
  updated_by     uuid references app_user(id),
  updated_at     timestamptz not null default now(),
  constraint chk_mkt_delay_setting_alert check (urgent_days <= warn_days)
);
comment on column mkt_delay_setting.penalty_rate is 'Per thousand of the amount, each day late.';

-- 2. The causes of a stop: a list of the company. claimable: the client can be asked for more days. ---------------------------------------------------------------
create table mkt_stop_cause (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  label       text not null check (length(trim(label)) between 2 and 80),
  claimable   boolean not null default true,
  weather     boolean not null default false,
  by_client   boolean not null default false,
  sort_order  integer not null default 0,
  active      boolean not null default true,
  created_by  uuid references app_user(id),
  created_at  timestamptz not null default now(),
  updated_by  uuid references app_user(id),
  updated_at  timestamptz
);
create unique index uq_mkt_stop_cause on mkt_stop_cause (org_id, lower(trim(label)));
comment on column mkt_stop_cause.weather is 'The proof needs figures: rain or wind.';
comment on column mkt_stop_cause.by_client is 'The client is the cause: an indemnity can also be asked (décret 2014-1039, art. 86).';

-- 3. The contract card, filled once from the CCAP. ------------------------------------------------------------------------------------------------------------------
create table mkt_contract_card (
  id                uuid primary key default gen_random_uuid(),
  org_id            uuid not null references organization(id),
  market_id         uuid not null unique references mkt_market(id),
  delay_value       integer check (delay_value between 1 and 5000),
  delay_unit        text not null default 'DAY' check (delay_unit in ('DAY', 'MONTH')),
  start_rule        text not null check (start_rule in ('SAME_DAY', 'DAY_AFTER')),
  penalty_rate      numeric(7,3) not null check (penalty_rate between 0 and 100),
  penalty_cap       numeric(5,2) not null check (penalty_cap between 0 and 100),
  penalty_amount    numeric(18,3) check (penalty_amount > 0),
  request_days      integer not null check (request_days between 0 and 365),
  answer_days       integer not null check (answer_days between 0 and 365),
  reserve_days      integer not null check (reserve_days between 0 and 365),
  rain_mm           numeric(6,1) check (rain_mm > 0),
  wind_kmh          numeric(6,1) check (wind_kmh > 0),
  journal_required  boolean not null default false,
  sub_approval      boolean not null default true,
  guarantee_percent numeric(5,2) check (guarantee_percent between 0 and 100),
  guarantee_days    integer check (guarantee_days between 0 and 365),
  notified_on       date,
  finished_on       date,
  bill_papers       text check (length(bill_papers) <= 1000),
  note              text check (length(note) <= 1000),
  version           integer not null default 0,
  created_by        uuid not null references app_user(id),
  created_at        timestamptz not null default now(),
  updated_by        uuid references app_user(id),
  updated_at        timestamptz
);
create index ix_mkt_contract_card_org on mkt_contract_card (org_id, market_id);
comment on column mkt_contract_card.sub_approval is 'The buyer must approve each subcontractor in writing (décret 2014-1039, art. 88). Read by the subcontract module.';
comment on column mkt_contract_card.penalty_amount is 'The amount the penalty is counted on; null: the market HT of the active bordereau.';
comment on column mkt_contract_card.finished_on is 'Réception provisoire: the clock and the penalty stop.';

-- 4. Stops: said on site, asked to the client, answered. They change the end of the contract only through a service order (DA3). -------------------------------------
create table mkt_stop (
  id             uuid primary key,
  org_id         uuid not null references organization(id),
  project_id     uuid not null references project(id),
  cause_id       uuid not null references mkt_stop_cause(id),
  started_on     date not null,
  ended_on       date,
  place          text check (length(place) <= 200),
  note           text check (length(note) <= 1000),
  rain_mm        numeric(6,1) check (rain_mm >= 0),
  wind_kmh       numeric(6,1) check (wind_kmh >= 0),
  requested_on   date,
  request_ref    text check (length(request_ref) <= 60),
  refused_on     date,
  refuse_note    text check (length(refuse_note) <= 500),
  cancelled_at   timestamptz,
  cancelled_by   uuid references app_user(id),
  cancel_reason  text check (length(trim(cancel_reason)) between 3 and 300),
  version        integer not null default 0,
  created_by     uuid not null references app_user(id),
  created_at     timestamptz not null default now(),
  updated_by     uuid references app_user(id),
  updated_at     timestamptz,
  constraint chk_mkt_stop_end check (ended_on is null or ended_on >= started_on),
  constraint chk_mkt_stop_asked check (requested_on is null or requested_on >= started_on),
  constraint chk_mkt_stop_refused check (refused_on is null or (requested_on is not null and refused_on >= requested_on)),
  constraint chk_mkt_stop_cancel check ((cancelled_at is null) = (cancelled_by is null) and (cancelled_at is null) = (cancel_reason is null))
);
create index ix_mkt_stop_project on mkt_stop (org_id, project_id, started_on);
create index ix_mkt_stop_cause_used on mkt_stop (org_id, cause_id);
comment on column mkt_stop.ended_on is 'The last day without work. Null: the site is still stopped.';

create table mkt_stop_file (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  stop_id      uuid not null references mkt_stop(id),
  document_id  uuid not null references document(id),
  kind         text not null check (kind in ('PROOF', 'REQUEST', 'ANSWER')),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  removed_at   timestamptz,
  removed_by   uuid references app_user(id)
);
create index ix_mkt_stop_file_stop on mkt_stop_file (org_id, stop_id);
create index ix_mkt_stop_file_document on mkt_stop_file (org_id, document_id);

-- 5. Service orders and avenants of delay: the only thing that moves the clock. Never edited: cancelled with a reason, then written again. ----------------------------
create table mkt_service_order (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  market_id      uuid not null references mkt_market(id),
  kind           text not null check (kind in ('START', 'STOP', 'RESTART', 'EXTENSION', 'OTHER')),
  paper          text not null default 'OS' check (paper in ('OS', 'AVENANT')),
  number         text check (length(number) <= 60),
  dated_on       date not null,
  received_on    date not null,
  effective_on   date not null,
  days           integer check (days between 1 and 5000),
  stop_id        uuid references mkt_stop(id),
  subject        text check (length(subject) <= 300),
  document_id    uuid references document(id),
  reserved_on    date,
  cancelled_at   timestamptz,
  cancelled_by   uuid references app_user(id),
  cancel_reason  text check (length(trim(cancel_reason)) between 3 and 300),
  created_by     uuid not null references app_user(id),
  created_at     timestamptz not null default clock_timestamp(),
  updated_by     uuid references app_user(id),
  updated_at     timestamptz,
  constraint chk_mkt_order_days check ((kind = 'EXTENSION') = (days is not null)),
  constraint chk_mkt_order_received check (received_on >= dated_on),
  constraint chk_mkt_order_cancel check ((cancelled_at is null) = (cancelled_by is null) and (cancelled_at is null) = (cancel_reason is null))
);
create index ix_mkt_service_order_market on mkt_service_order (org_id, market_id, effective_on);
create index ix_mkt_service_order_stop on mkt_service_order (org_id, stop_id) where stop_id is not null;
create index ix_mkt_service_order_document on mkt_service_order (org_id, document_id) where document_id is not null;
create unique index uq_mkt_service_order_start on mkt_service_order (market_id) where kind = 'START' and cancelled_at is null;

-- 6. Row security and history (DB-01). ------------------------------------------------------------------------------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['mkt_delay_setting', 'mkt_stop_cause', 'mkt_contract_card', 'mkt_stop', 'mkt_stop_file', 'mkt_service_order'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update, delete on %I to hydra_app', t);
  end loop;
end $$;
select hydra_enable_history('mkt_delay_setting');
select hydra_enable_history('mkt_stop_cause');
select hydra_enable_history('mkt_contract_card', 'market_id');
select hydra_enable_history('mkt_stop', 'project_id');
select hydra_enable_history('mkt_stop_file', 'stop_id');
select hydra_enable_history('mkt_service_order', 'market_id');

-- 7. The right of the site: say that the work stopped, and join the proof. It shows no amount. ------------------------------------------------------------------------
insert into permission (id, description) values
 ('STOP_DECLARE', 'Déclarer un arrêt de chantier et joindre ses preuves')
on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, 'STOP_DECLARE' from role r
 where r.code in ('OWNER', 'CHEF_PROJET', 'CONDUCTEUR', 'CHEF_CHANTIER', 'INGENIEUR') and (r.org_id is null or r.code = 'OWNER')
on conflict (role_id, permission_id) do nothing;
