-- V80 — T21, one form for all money (docs/core/FRONT-COMPONENTS.md §3, D156).
--   1. A request that was refused, or a draft nobody needs, can be given up: DRAFT -> VOID (before: it stayed for ever).
--   2. cash_operation_key: one key per sending, so a double click or a lost answer never writes the money twice.

-- 1. Same guard as V69, with DRAFT -> VOID ----------------------------------------------------------------------------
create or replace function hydra_cash_guard() returns trigger language plpgsql as $$
declare
  v_project uuid;
  -- What may still change after validation: proof file, visa link, void request and void itself, and the status
  -- (checked below). The receipt fields are added only while the money arrives.
  v_open text[] := array['status', 'document_id', 'process_instance_id', 'void_requested_at', 'void_request_reason',
                         'voided_by', 'voided_at', 'void_reason'];
begin
  if tg_op = 'DELETE' then
    if old.status <> 'DRAFT' then
      raise exception 'HYDRA:CASH_LOCKED:Un mouvement validé ne se supprime pas : utilisez « Contre-passer ».';
    end if;
    return old;
  end if;

  -- F4 merge of duplicate third parties: the party id and nothing else.
  if tg_op = 'UPDATE' and coalesce(current_setting('hydra.party_merge', true), '') = 'on'
     and new.party_id is distinct from old.party_id
     and to_jsonb(new) - 'party_id' = to_jsonb(old) - 'party_id' then
    return new;
  end if;

  if tg_op = 'UPDATE' and new.status is distinct from old.status
     and not (old.status = 'DRAFT' and new.status in ('POSTED', 'IN_TRANSIT', 'VOID'))
     and not (old.status = 'IN_TRANSIT' and new.status in ('POSTED', 'VOID'))
     and not (old.status = 'POSTED' and new.status = 'VOID') then
    raise exception 'HYDRA:CASH_LOCKED:Changement d''état impossible pour ce mouvement (% vers %).', old.status, new.status;
  end if;

  if tg_op = 'UPDATE' and old.status <> 'DRAFT' then
    if old.status = 'IN_TRANSIT' and new.status = 'POSTED' then
      v_open := v_open || array['received_amount', 'received_at', 'received_by'];
    end if;
    if to_jsonb(new) - v_open is distinct from to_jsonb(old) - v_open then
      raise exception 'HYDRA:CASH_LOCKED:Mouvement validé : il ne se modifie plus. Utilisez « Contre-passer ».';
    end if;
    if old.status = 'POSTED' and new.status = 'VOID'
       and (old.reverses_id is not null or exists (select 1 from cash_movement r where r.reverses_id = old.id)) then
      raise exception 'HYDRA:CASH_LOCKED:Ce mouvement est lié à une contre-passation : il ne s''annule plus.';
    end if;
  end if;

  -- A request that is given up moved no money: its month does not matter, and nothing else may change with it.
  if tg_op = 'UPDATE' and old.status = 'DRAFT' and new.status = 'VOID' then
    if to_jsonb(new) - v_open is distinct from to_jsonb(old) - v_open then
      raise exception 'HYDRA:CASH_LOCKED:On annule une demande sans la modifier.';
    end if;
    return new;
  end if;

  v_project := hydra_cash_project(new.project_id, new.from_pot_id, new.to_pot_id);
  -- New movement, or a draft changed / posted: checked on its date.
  if tg_op = 'INSERT' or old.status = 'DRAFT' then
    if hydra_month_closed(new.org_id, v_project, new.movement_date) then
      raise exception 'HYDRA:PERIOD_CLOSED:Le mois du % est clôturé : choisissez une date dans un mois ouvert.',
        to_char(new.movement_date, 'DD/MM/YYYY');
    end if;
  -- Already validated: its status is frozen in a closed month, except the receipt of money in transit.
  elsif new.status is distinct from old.status
        and not (old.status = 'IN_TRANSIT' and new.status = 'POSTED')
        and hydra_month_closed(new.org_id, v_project, new.movement_date) then
    raise exception 'HYDRA:PERIOD_CLOSED:Le mois du % est clôturé : l''annulation n''est plus possible, utilisez « Contre-passer ».',
      to_char(new.movement_date, 'DD/MM/YYYY');
  end if;
  return new;
end $$;

-- 2. One sending, one operation ---------------------------------------------------------------------------------------
create table if not exists cash_operation_key (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  client_key   uuid not null,                              -- made by the screen when the form opens
  movement_id  uuid references cash_movement(id),          -- filled in the same transaction
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now()
);
create unique index if not exists uq_cash_operation_key on cash_operation_key (org_id, client_key);
create index if not exists ix_cash_operation_key_movement on cash_operation_key (movement_id);

alter table cash_operation_key enable row level security;
alter table cash_operation_key force row level security;
drop policy if exists tenant_isolation on cash_operation_key;
create policy tenant_isolation on cash_operation_key for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('cash_operation_key');

-- 3. « Votre dernier compte », recent payees, suggestions of wording ---------------------------------------------------
create index if not exists ix_cash_movement_author on cash_movement (org_id, created_by, created_at desc);
create index if not exists ix_cash_movement_org_party on cash_movement (org_id, party_id, movement_date desc) where party_id is not null;
