-- V90 — T24c (docs/modules/subcontract/spec.md ST16–ST17, D166).
-- ST16 « Pour qui ? » on the money form: a payment made to someone else for a subcontractor (the loueur of his machine, his workers'
-- meals…) names that subcontractor. Stored on the payment itself, as « Remis à » is stored on the stock exit (V89): the subcontract
-- module reads it, the money module never reads a contract.
-- ST17 The retention is released at the réception définitive or against a bank guarantee: why, and the paper that proves it.

alter table cash_movement add column if not exists for_party_id uuid references party(id);
comment on column cash_movement.for_party_id is
  'ST16 « Pour qui ? »: the third party this payment was made for (a subcontractor), when it is not the one paid. Null = for us.';
alter table cash_movement drop constraint if exists chk_cash_movement_for_party;
alter table cash_movement add constraint chk_cash_movement_for_party
  check (for_party_id is null or (movement_type = 'OUT' and for_party_id is distinct from party_id));
create index if not exists idx_cash_movement_for_party on cash_movement (org_id, project_id, for_party_id) where for_party_id is not null;

alter table sub_contract add column if not exists retention_release_basis text
  check (retention_release_basis is null or retention_release_basis in ('RECEPTION_DEFINITIVE', 'CAUTION'));
alter table sub_contract add column if not exists retention_release_ref text
  check (retention_release_ref is null or length(trim(retention_release_ref)) between 1 and 80);
comment on column sub_contract.received_on is 'ST11/ST17: the day the retention was released (réception définitive or bank guarantee).';
-- Rows released before T24c were released at the reception.
update sub_contract set retention_release_basis = 'RECEPTION_DEFINITIVE' where received_on is not null and retention_release_basis is null;
alter table sub_contract drop constraint if exists chk_sub_contract_release;
alter table sub_contract add constraint chk_sub_contract_release check ((received_on is null) = (retention_release_basis is null));

-- The merge of duplicate third parties (F4) may also move « pour qui ? » on a validated payment: same company, nothing else changes.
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
     and (new.party_id is distinct from old.party_id or new.for_party_id is distinct from old.for_party_id)
     and to_jsonb(new) - array['party_id', 'for_party_id'] = to_jsonb(old) - array['party_id', 'for_party_id'] then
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
