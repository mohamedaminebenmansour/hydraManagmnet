-- V69 — money guards before V1.3 (docs/plan-metier/47-REVUE-CODE-ARGENT-V1.md, points A and M1; D142).
-- The lock of V66 listed the frozen fields, so a field nobody listed stayed open. It now works the other way:
-- once a movement left DRAFT, everything is frozen except a short list, and only these moves are allowed:
--   DRAFT -> POSTED | IN_TRANSIT      IN_TRANSIT -> POSTED (received) | VOID (sending cancelled)      POSTED -> VOID
-- A reversed movement and a reversal cannot be voided: the correction would count twice.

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
     and not (old.status = 'DRAFT' and new.status in ('POSTED', 'IN_TRANSIT'))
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
