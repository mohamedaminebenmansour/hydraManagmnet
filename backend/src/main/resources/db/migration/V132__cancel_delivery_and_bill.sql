-- T120 (D248, D249): a received delivery and a client bill that has not left the company are cancelled whole, with a reason. Nothing is erased.

alter table bon_livraison add column cancel_reason text check (length(cancel_reason) <= 300);
alter table bon_livraison add column cancelled_by uuid references app_user(id);
alter table bon_livraison add column cancelled_at timestamptz;

alter table mkt_decompte add column cancel_reason text check (length(cancel_reason) <= 300);
comment on column mkt_decompte.cancel_reason is 'D249: why an issued bill was cancelled before it was filed. The row stays, archived, with its figures; its number is free for the next bill.';

-- The guard of V100, with one more way out for a bill: cancelled while the client has nothing in hand.
create or replace function hydra_mkt_guard() returns trigger language plpgsql as $$
declare
  stamp text[] := array['issued_by', 'issued_at', 'version', 'updated_by', 'updated_at'];
begin
  if tg_table_name = 'mkt_decompte' then
    if tg_op = 'DELETE' then
      raise exception 'HYDRA:MKT_DECOMPTE_LOCKED:Un décompte ne se supprime pas : abandonnez le brouillon.';
    end if;
    if old.cancel_reason is not null then
      raise exception 'HYDRA:MKT_DECOMPTE_LOCKED:Un décompte annulé garde ce qu''il disait.';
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
      if not old.opening and new.status = 'DRAFT' and new.archived_at is not null and length(trim(new.cancel_reason)) >= 3
         and (to_jsonb(new) - stamp - array['status', 'archived_at', 'cancel_reason']) = (to_jsonb(old) - stamp - array['status', 'archived_at', 'cancel_reason']) then
        if exists (select 1 from mkt_bill_step s where s.decompte_id = old.id and s.cancelled_at is null) then
          raise exception 'HYDRA:MKT_BILL_FILED:Ce décompte est déjà déposé chez le client : corrigez avec le décompte suivant.';
        end if;
        if exists (select 1 from mkt_decompte d where d.market_id = old.market_id and d.number > old.number and d.archived_at is null) then
          raise exception 'HYDRA:MKT_BILL_NOT_LAST:Un autre décompte suit celui-ci : seul le dernier s''annule. Abandonnez d''abord le brouillon qui suit.';
        end if;
        if exists (select 1 from mkt_receipt_place r where r.decompte_id = old.id)
           or exists (select 1 from withholding_certificate c where c.decompte_id = old.id and c.cancelled_at is null) then
          raise exception 'HYDRA:MKT_BILL_USED:Un encaissement ou un certificat de retenue est déjà rattaché à ce décompte : corrigez avec le décompte suivant.';
        end if;
        return new;
      end if;
      raise exception 'HYDRA:MKT_DECOMPTE_LOCKED:Un décompte émis ne se modifie pas : corrigez avec le décompte suivant.';
    end if;
    return new;
  end if;
  if tg_table_name = 'mkt_decompte_line' then
    if exists (select 1 from mkt_decompte d where d.id in (new.decompte_id, old.decompte_id) and (d.status = 'ISSUED' or d.cancel_reason is not null)) then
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
