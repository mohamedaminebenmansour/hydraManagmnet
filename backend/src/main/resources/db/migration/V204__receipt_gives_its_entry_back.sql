-- T293 (docs/modules/field/papiers.md PA10): a cancelled receipt gives its entry back, like a cancelled invoice gives back its paper (V147).
-- Before, a delivery written by the site stayed « acceptée » for ever, with no stock behind it.
-- The entry is « à vérifier » again: a person decides, the history keeps the first decision.

-- The function of V147. A receipt of the site may come back too, only when its bon is cancelled.
create or replace function hydra_site_entry_guard() returns trigger language plpgsql as $$
declare
  decision text[] := array['status', 'decided_by', 'decided_at', 'refuse_reason', 'refuse_code', 'bl_id', 'movement_id', 'facture_id', 'lot',
                           'article_key', 'article_id', 'article_label', 'done_quantity', 'done_uom', 'contract_id'];
begin
  if tg_op = 'DELETE' then
    raise exception 'SITE_ENTRY_FROZEN: une saisie de terrain ne se supprime pas' using errcode = 'P0001';
  end if;
  if tg_table_name = 'site_entry' then
    if old.status = 'PENDING' and old.kind = 'PAPER' and new.status = 'PENDING' then decision := decision || 'paper_kind'::text; end if;
    if (to_jsonb(new) - decision) = (to_jsonb(old) - decision)
       and (old.status = 'PENDING'
            or old.status = 'ACCEPTED' and old.kind in ('PAPER', 'RECEPTION') and new.status = 'PENDING'
               and (exists (select 1 from facture f where f.id = old.facture_id and f.status::text = 'CANCELLED')
                    or exists (select 1 from bon_livraison b where b.id = old.bl_id and b.status::text = 'CANCELLED'))) then
      return new;
    end if;
  end if;
  raise exception 'SITE_ENTRY_FROZEN: une saisie de terrain ne se modifie pas, une correction est une nouvelle saisie' using errcode = 'P0001';
end $$;

create or replace function hydra_paper_back() returns trigger language plpgsql as $$
begin
  update site_entry set status = 'PENDING', decided_by = null, decided_at = null, facture_id = null, bl_id = null
   where org_id = new.org_id and kind in ('PAPER', 'RECEPTION') and status = 'ACCEPTED'
     and case tg_table_name when 'facture' then facture_id = new.id else bl_id = new.id end;
  return null;
end $$;
