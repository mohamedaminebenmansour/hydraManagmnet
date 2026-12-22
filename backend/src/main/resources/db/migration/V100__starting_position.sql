-- V100 — T55 (docs/modules/subcontract/situation-de-depart.md, D190): the starting position of a subcontract or of a client market that was
-- already running before HYDRA. It is the attachement (décompte) n°k, already validated, with the money already paid or received that day.
-- No movement of money is created.

-- 1. Subcontractor. ---------------------------------------------------------------------------------------------------------
alter table sub_attachment
  add column if not exists opening          boolean not null default false,
  add column if not exists opening_paid     numeric(18,3) check (opening_paid >= 0),
  add column if not exists opening_supplied numeric(18,3) check (opening_supplied >= 0),
  add column if not exists opening_paid_for numeric(18,3) check (opening_paid_for >= 0),
  add column if not exists opening_reason   text check (length(trim(opening_reason)) between 3 and 500);
alter table sub_attachment drop constraint if exists chk_sub_attachment_opening;
alter table sub_attachment add constraint chk_sub_attachment_opening check (
      (opening and opening_paid is not null and opening_supplied is not null and opening_paid_for is not null and (status = 'VALIDATED' or archived_at is not null))
   or (not opening and opening_paid is null and opening_supplied is null and opening_paid_for is null and opening_reason is null));
create unique index if not exists uq_sub_attachment_opening on sub_attachment (org_id, contract_id) where opening and archived_at is null;

-- 2. Client market. ---------------------------------------------------------------------------------------------------------
alter table mkt_decompte
  add column if not exists opening          boolean not null default false,
  add column if not exists opening_received numeric(18,3) check (opening_received >= 0),
  add column if not exists opening_reason   text check (length(trim(opening_reason)) between 3 and 500);
alter table mkt_decompte drop constraint if exists chk_mkt_decompte_opening;
alter table mkt_decompte add constraint chk_mkt_decompte_opening check (
      (opening and opening_received is not null and (status = 'ISSUED' or archived_at is not null))
   or (not opening and opening_received is null and opening_reason is null));
create unique index if not exists uq_mkt_decompte_opening on mkt_decompte (org_id, market_id) where opening and archived_at is null;

-- 3. SD3: a document dated up to the day and already in HYDRA when the position was saved is inside it. ---------------------------
create or replace function hydra_sub_covered(p_contract uuid, p_day date, p_known timestamptz) returns boolean language sql stable as $$
  select exists (select 1 from sub_attachment a
                  where a.contract_id = p_contract and a.opening and a.archived_at is null and p_day <= a.period_end and p_known <= a.validated_at)
$$;
create or replace function hydra_mkt_covered(p_market uuid, p_day date, p_known timestamptz) returns boolean language sql stable as $$
  select exists (select 1 from mkt_decompte d
                  where d.market_id = p_market and d.opening and d.archived_at is null and p_day <= d.period_end and p_known <= d.issued_at)
$$;
grant execute on function hydra_sub_covered(uuid, date, timestamptz), hydra_mkt_covered(uuid, date, timestamptz) to hydra_app;

-- 4. SD6: a starting position is frozen like the others, except: taken back while nothing else is validated (it becomes an archived draft),
--    or its money corrected with a reason. The rest of the functions is the text of V87 and V91. --------------------------------
create or replace function hydra_sub_attachment_guard() returns trigger language plpgsql as $$
declare
  stamp text[] := array['validated_by', 'validated_at', 'version', 'updated_by', 'updated_at'];
begin
  if tg_table_name = 'sub_attachment' then
    if tg_op = 'DELETE' then
      raise exception 'HYDRA:SUB_ATTACHMENT_LOCKED:Un attachement ne se supprime pas : abandonnez le brouillon.';
    end if;
    if old.status = 'VALIDATED' then
      if old.opening and new.status = 'DRAFT' and new.archived_at is not null
         and (to_jsonb(new) - stamp - array['status', 'archived_at']) = (to_jsonb(old) - stamp - array['status', 'archived_at']) then
        if exists (select 1 from sub_attachment a where a.contract_id = old.contract_id and a.id <> old.id and a.status = 'VALIDATED') then
          raise exception 'HYDRA:SUB_OPENING_USED:Un attachement est validé après la situation de départ : elle ne se retire plus, corrigez ses montants.';
        end if;
        return new;
      end if;
      if old.opening and new.status = 'VALIDATED' and new.opening_reason is not null
         and (to_jsonb(new) - stamp - array['opening_paid', 'opening_supplied', 'opening_paid_for', 'opening_reason'])
           = (to_jsonb(old) - stamp - array['opening_paid', 'opening_supplied', 'opening_paid_for', 'opening_reason']) then
        return new;
      end if;
      raise exception 'HYDRA:SUB_ATTACHMENT_LOCKED:Un attachement validé ne se modifie pas : corrigez avec l''attachement suivant.';
    end if;
    return new;
  end if;
  if tg_table_name = 'sub_attachment_line' then
    if exists (select 1 from sub_attachment a where a.id = coalesce(new.attachment_id, old.attachment_id) and a.status = 'VALIDATED')
       or (tg_op = 'UPDATE' and exists (select 1 from sub_attachment a where a.id = old.attachment_id and a.status = 'VALIDATED')) then
      raise exception 'HYDRA:SUB_ATTACHMENT_LOCKED:Un attachement validé ne se modifie pas : corrigez avec l''attachement suivant.';
    end if;
    return coalesce(new, old);
  end if;
  -- sub_contract_line: a line used by a validated attachement keeps its price, quantity and unit.
  if exists (select 1 from sub_attachment_line l join sub_attachment a on a.id = l.attachment_id
              where l.contract_line_id = old.id and a.status = 'VALIDATED')
     and (tg_op = 'DELETE' or new.unit_price is distinct from old.unit_price or new.quantity is distinct from old.quantity
          or new.unit is distinct from old.unit or new.contract_id is distinct from old.contract_id) then
    raise exception 'HYDRA:SUB_LINE_LOCKED:Cette ligne est déjà dans un attachement validé : son prix, sa quantité et son unité ne changent plus.';
  end if;
  return coalesce(new, old);
end $$;

create or replace function hydra_mkt_guard() returns trigger language plpgsql as $$
declare
  stamp text[] := array['issued_by', 'issued_at', 'version', 'updated_by', 'updated_at'];
begin
  if tg_table_name = 'mkt_decompte' then
    if tg_op = 'DELETE' then
      raise exception 'HYDRA:MKT_DECOMPTE_LOCKED:Un décompte ne se supprime pas : abandonnez le brouillon.';
    end if;
    if old.status = 'ISSUED' then
      if old.opening and new.status = 'DRAFT' and new.archived_at is not null
         and (to_jsonb(new) - stamp - array['status', 'archived_at']) = (to_jsonb(old) - stamp - array['status', 'archived_at']) then
        if exists (select 1 from mkt_decompte d where d.market_id = old.market_id and d.id <> old.id and d.status = 'ISSUED') then
          raise exception 'HYDRA:MKT_OPENING_USED:Un décompte est émis après la situation de départ : elle ne se retire plus, corrigez le montant encaissé.';
        end if;
        return new;
      end if;
      if old.opening and new.status = 'ISSUED' and new.opening_reason is not null
         and (to_jsonb(new) - stamp - array['opening_received', 'opening_reason']) = (to_jsonb(old) - stamp - array['opening_received', 'opening_reason']) then
        return new;
      end if;
      raise exception 'HYDRA:MKT_DECOMPTE_LOCKED:Un décompte émis ne se modifie pas : corrigez avec le décompte suivant.';
    end if;
    return new;
  end if;
  if tg_table_name = 'mkt_decompte_line' then
    if exists (select 1 from mkt_decompte d where d.id in (new.decompte_id, old.decompte_id) and d.status = 'ISSUED') then
      raise exception 'HYDRA:MKT_DECOMPTE_LOCKED:Un décompte émis ne se modifie pas : corrigez avec le décompte suivant.';
    end if;
    return coalesce(new, old);
  end if;
  -- mkt_market: once a décompte is issued, the rates and the chantier stay as they were.
  if exists (select 1 from mkt_decompte d where d.market_id = old.id and d.status = 'ISSUED')
     and (tg_op = 'DELETE' or new.project_id is distinct from old.project_id or new.party_id is distinct from old.party_id
          or new.vat_rate is distinct from old.vat_rate or new.retention_rate is distinct from old.retention_rate
          or new.retention_base is distinct from old.retention_base or new.rs_rate is distinct from old.rs_rate
          or new.vat_withholding_rate is distinct from old.vat_withholding_rate or new.advance_amount is distinct from old.advance_amount
          or new.advance_recovery_rate is distinct from old.advance_recovery_rate or new.archived_at is distinct from old.archived_at) then
    raise exception 'HYDRA:MKT_MARKET_LOCKED:Un décompte est déjà émis : les taux, le client et l''avance de ce marché ne changent plus.';
  end if;
  return coalesce(new, old);
end $$;
