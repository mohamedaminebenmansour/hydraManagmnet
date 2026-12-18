-- V71 — Money V1.4 (docs/modules/tresorerie.md T15–T18, 39 R12 / §9.1-6, 15 §6, 31 ESP, D144): the cash box.
--   1. cash_pot: fixed float and how often the box is counted (both optional: empty = no reminder);
--   2. cash_count: the count report « PV », blind, numbered, signed by the holder; never edited or deleted;
--   3. cash_gap: money missing or in excess (count, or transfer received in part) until the gérant decides;
--   4. nature ECART_CAISSE, tolerance per company, permission CASH_GAP_DECIDE.

-- 1. Box --------------------------------------------------------------------------------------------------------------
alter table cash_pot
  add column if not exists float_amount     numeric(18,3),
  add column if not exists count_every_days int,
  add column if not exists count_since      timestamptz;     -- when the frequency was set: no reminder for the past
alter table cash_pot drop constraint if exists chk_cash_pot_float;
alter table cash_pot add constraint chk_cash_pot_float check (float_amount is null or float_amount > 0);
alter table cash_pot drop constraint if exists chk_cash_pot_count;
alter table cash_pot add constraint chk_cash_pot_count
  check (count_every_days is null or (count_every_days between 1 and 92 and count_since is not null));

alter table company_profile
  add column if not exists cash_gap_tolerance numeric(18,3) not null default 1 check (cash_gap_tolerance >= 0);

-- 2. Count ------------------------------------------------------------------------------------------------------------
create table if not exists cash_count (
  id                 uuid primary key default gen_random_uuid(),
  org_id             uuid not null references organization(id),
  pot_id             uuid not null references cash_pot(id),
  number             text,
  kind               text not null check (kind in ('REGULAR', 'SURPRISE')),
  status             text not null check (status in ('REQUESTED', 'COUNTED', 'CANCELLED')),
  requested_by       uuid references app_user(id),
  requested_at       timestamptz,
  request_note       text,
  assigned_to        uuid references app_user(id),
  holder_id          uuid references app_user(id),           -- the holder when it was counted
  counted_by         uuid references app_user(id),
  counted_at         timestamptz,
  denominations      jsonb,                                  -- {"20": 3, "0.5": 4}
  counted_amount     numeric(18,3) check (counted_amount >= 0),
  expected_amount    numeric(18,3),
  gap_amount         numeric(18,3) generated always as (counted_amount - expected_amount) stored,
  last_number        text,                                   -- last operation of the box at that moment
  note               text,
  signed_at          timestamptz,                            -- by holder_id, when someone else counted
  sign_agreed        boolean,
  sign_note          text,
  handover_to        uuid references app_user(id),           -- new holder
  handover_signed_at timestamptz,
  created_at         timestamptz not null default now(),
  check (status <> 'COUNTED' or (number is not null and counted_by is not null and counted_at is not null
                                 and counted_amount is not null and expected_amount is not null)),
  check (status <> 'REQUESTED' or (requested_by is not null and assigned_to is not null))
);
create unique index if not exists uq_cash_count_number on cash_count (org_id, number) where number is not null;
create index if not exists idx_cash_count_pot on cash_count (pot_id, counted_at desc) where status = 'COUNTED';
create index if not exists idx_cash_count_org on cash_count (org_id, counted_at desc);

alter table cash_count enable row level security;
alter table cash_count force row level security;
drop policy if exists tenant_isolation on cash_count;
create policy tenant_isolation on cash_count for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('cash_count');

-- A count is a proof: once counted only a signature is added, once. Counted wrong = count again.
create or replace function hydra_count_guard() returns trigger language plpgsql as $$
declare
  v_open text[] := array['gap_amount'];                     -- generated: not computed yet in a before trigger
begin
  if tg_op = 'DELETE' or old.status = 'CANCELLED' then
    raise exception 'HYDRA:COUNT_LOCKED:Un comptage ne se modifie pas et ne se supprime pas : comptez à nouveau.';
  end if;
  if old.status = 'COUNTED' then
    if old.signed_at is null then v_open := v_open || array['signed_at', 'sign_agreed', 'sign_note']; end if;
    if old.handover_to is null then v_open := v_open || array['handover_to']; end if;
    if old.handover_signed_at is null then v_open := v_open || array['handover_signed_at']; end if;
    if to_jsonb(new) - v_open is distinct from to_jsonb(old) - v_open then
      raise exception 'HYDRA:COUNT_LOCKED:Un comptage ne se modifie pas et ne se supprime pas : comptez à nouveau.';
    end if;
  end if;
  return new;
end $$;
drop trigger if exists trg_count_guard on cash_count;
create trigger trg_count_guard before update or delete on cash_count
  for each row execute function hydra_count_guard();

-- 3. Gap --------------------------------------------------------------------------------------------------------------
create table if not exists cash_gap (
  id                  uuid primary key default gen_random_uuid(),
  org_id              uuid not null references organization(id),
  pot_id              uuid not null references cash_pot(id),  -- counted box, or the box that received
  source              text not null check (source in ('COUNT', 'TRANSIT')),
  count_id            uuid references cash_count(id),
  movement_id         uuid references cash_movement(id),      -- the transfer received in part
  holder_id           uuid references app_user(id),
  amount              numeric(18,3) not null check (amount <> 0),  -- negative = missing
  status              text not null default 'OPEN' check (status in ('OPEN', 'DECIDED', 'REPLACED')),
  explanation         text,
  explained_by        uuid references app_user(id),
  explained_at        timestamptz,
  decision            text check (decision in ('COMPANY', 'HOLDER', 'EXPLAINED', 'OPENING', 'RECEIVED', 'RETURNED')),
  decision_note       text,
  charged_to          uuid references app_user(id),
  automatic           boolean not null default false,         -- under the tolerance the gérant has set
  decided_by          uuid references app_user(id),
  decided_at          timestamptz,
  arrival_movement_id uuid references cash_movement(id),      -- brings a transit gap into a pocket
  adjust_movement_id  uuid references cash_movement(id),      -- takes it out: cost, or owed by the person
  created_at          timestamptz not null default now(),
  check ((source = 'COUNT') = (count_id is not null)),
  check ((source = 'TRANSIT') = (movement_id is not null)),
  check ((status = 'DECIDED') = (decision is not null)),
  check (decision is distinct from 'HOLDER' or (charged_to is not null and amount < 0))
);
create unique index if not exists uq_cash_gap_count on cash_gap (count_id) where count_id is not null;
create unique index if not exists uq_cash_gap_movement on cash_gap (movement_id) where movement_id is not null;
create index if not exists idx_cash_gap_org on cash_gap (org_id, status, created_at desc);
create index if not exists idx_cash_gap_pot on cash_gap (pot_id);

-- Transfers already received in part wait for a decision too (before row-level security is switched on).
insert into cash_gap (org_id, pot_id, source, movement_id, holder_id, amount, created_at)
select m.org_id, m.to_pot_id, 'TRANSIT', m.id, p.holder_id, m.received_amount - m.amount, coalesce(m.received_at, now())
  from cash_movement m join cash_pot p on p.id = m.to_pot_id
 where m.status = 'POSTED' and m.received_amount < m.amount
on conflict do nothing;

alter table cash_gap enable row level security;
alter table cash_gap force row level security;
drop policy if exists tenant_isolation on cash_gap;
create policy tenant_isolation on cash_gap for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('cash_gap');

create or replace function hydra_gap_guard() returns trigger language plpgsql as $$
begin
  if tg_op = 'DELETE' or old.status <> 'OPEN' then
    raise exception 'HYDRA:GAP_LOCKED:Cet écart est déjà décidé : il ne change plus.';
  end if;
  if new.amount <> old.amount or new.pot_id <> old.pot_id or new.org_id <> old.org_id
     or new.count_id is distinct from old.count_id or new.movement_id is distinct from old.movement_id
     or new.holder_id is distinct from old.holder_id then
    raise exception 'HYDRA:GAP_LOCKED:Le montant et la caisse d''un écart ne changent pas.';
  end if;
  return new;
end $$;
drop trigger if exists trg_gap_guard on cash_gap;
create trigger trg_gap_guard before update or delete on cash_gap
  for each row execute function hydra_gap_guard();

-- A transfer whose gap was decided cannot be cancelled whole: the gap would count twice. Still open: it goes with it.
create or replace function hydra_gap_on_void() returns trigger language plpgsql as $$
begin
  if exists (select 1 from cash_gap where movement_id = new.id and status = 'DECIDED') then
    raise exception 'HYDRA:CASH_LOCKED:L''écart de ce transfert est déjà décidé : utilisez « Contre-passer ».';
  end if;
  update cash_gap set status = 'REPLACED' where movement_id = new.id and status = 'OPEN';
  return null;
end $$;
drop trigger if exists trg_gap_on_void on cash_movement;
create trigger trg_gap_on_void after update on cash_movement
  for each row when (old.status = 'POSTED' and new.status = 'VOID') execute function hydra_gap_on_void();

-- 4. Nature and permission --------------------------------------------------------------------------------------------
alter table cash_movement drop constraint if exists chk_cm_nature;
alter table cash_movement add constraint chk_cm_nature check (
  nature is null or nature in ('ALIM_CAISSE', 'SOUS_TRAITANCE', 'MATERIEL', 'TRANSPORT', 'MAIN_OEUVRE', 'LOCATION',
                               'LABO', 'CARBURANT', 'DIVERS', 'ECART_CAISSE'));

insert into permission (id, description) values
 ('CASH_GAP_DECIDE', 'Décider des écarts de caisse (coût, à la charge du porteur…)')
on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, 'CASH_GAP_DECIDE' from role r where r.code = 'OWNER'
on conflict (role_id, permission_id) do nothing;
