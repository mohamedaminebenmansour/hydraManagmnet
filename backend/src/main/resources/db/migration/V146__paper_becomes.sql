-- V146 — T148 (docs/modules/field/papiers.md, D267, D268): a photographed paper becomes something.
--   1. PAPER_SEND: who may hand in a paper;
--   2. site_entry.facture_id: the invoice a paper became, or the one it was joined to; a delivery paper keeps its bl_id;
--   3. an invoice or a delivery that is cancelled gives its papers back;
--   4. who may check a paper follows what it is;
--   5. the seven links to a document that had no foreign key.

-- 1. The right ----------------------------------------------------------------------------------------------------------
insert into permission (id, description) values ('PAPER_SEND', 'Déposer un papier (facture, bon de livraison, autre papier)')
on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, 'PAPER_SEND' from role r
 where r.code in ('QA', 'HSE', 'DOC_CTRL', 'DIRECTION')
    or exists (select 1 from role_permission rp where rp.role_id = r.id and rp.permission_id = 'FIELD_CREATE')
on conflict (role_id, permission_id) do nothing;

-- 2. What the paper became ------------------------------------------------------------------------------------------------
alter table site_entry add column facture_id uuid references facture(id);
create index ix_site_entry_facture on site_entry (org_id, facture_id) where facture_id is not null;
comment on column site_entry.facture_id is 'The invoice created from this paper, or already typed and joined to it. Several papers may show one invoice.';
comment on column site_entry.paper_kind is 'What the paper is. The office may change it while the paper waits; the paper then goes to who can use it.';

alter table site_entry drop constraint chk_site_entry_decision;
alter table site_entry add constraint chk_site_entry_decision check (
     status = 'PENDING' and num_nonnulls(decided_by, decided_at, refuse_reason, bl_id, movement_id, done_quantity, facture_id) = 0
  or status = 'REFUSED' and num_nonnulls(decided_by, decided_at, refuse_reason) = 3 and num_nonnulls(bl_id, movement_id, done_quantity, facture_id) = 0
  or status = 'ACCEPTED' and num_nonnulls(decided_by, decided_at) = 2 and refuse_reason is null
     and (kind = 'CASH') = (movement_id is not null) and (kind = 'WORK') = (done_quantity is not null)
     and (kind <> 'RECEPTION' or bl_id is not null)
     and (bl_id is null or kind = 'RECEPTION' or paper_kind = 'DELIVERY')
     and (facture_id is null or paper_kind = 'INVOICE'));
-- Not checked on the papers filed before today: they became nothing, and that cannot be known again.
alter table site_entry add constraint chk_site_entry_paper_becomes check (
  status <> 'ACCEPTED' or kind <> 'PAPER' or paper_kind = 'OTHER'
  or paper_kind = 'INVOICE' and facture_id is not null or paper_kind = 'DELIVERY' and bl_id is not null) not valid;

-- The function of V142, with the invoice, the kind of a paper that waits, and the paper given back.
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
            or old.status = 'ACCEPTED' and old.kind = 'PAPER' and new.status = 'PENDING'
               and (exists (select 1 from facture f where f.id = old.facture_id and f.status::text = 'CANCELLED')
                    or exists (select 1 from bon_livraison b where b.id = old.bl_id and b.status::text = 'CANCELLED'))) then
      return new;
    end if;
  end if;
  raise exception 'SITE_ENTRY_FROZEN: une saisie de terrain ne se modifie pas, une correction est une nouvelle saisie' using errcode = 'P0001';
end $$;

-- 3. A cancelled invoice or delivery gives its papers back -----------------------------------------------------------------
create or replace function hydra_paper_back() returns trigger language plpgsql as $$
begin
  update site_entry set status = 'PENDING', decided_by = null, decided_at = null, facture_id = null, bl_id = null
   where org_id = new.org_id and kind = 'PAPER' and status = 'ACCEPTED'
     and case tg_table_name when 'facture' then facture_id = new.id else bl_id = new.id end;
  return null;
end $$;
create trigger facture_paper_back after update on facture for each row
  when (new.status::text = 'CANCELLED' and old.status::text <> 'CANCELLED') execute function hydra_paper_back();
create trigger bon_livraison_paper_back after update on bon_livraison for each row
  when (new.status::text = 'CANCELLED' and old.status::text <> 'CANCELLED') execute function hydra_paper_back();

-- 4. Who may check ------------------------------------------------------------------------------------------------------------
-- The function of V137. A paper is asked with what it is: PAPER_INVOICE needs INVOICE_WRITE, PAPER_DELIVERY needs what a receipt needs.
create or replace function hydra_can_check_entry(p_project uuid, p_kind text, p_user uuid) returns boolean
  language sql stable as $$
  select exists (select 1 from app_user u where u.id = p_user and u.is_owner)
      or (hydra_sees_project(p_project, p_user, 'FIELD_CHECK')
          and hydra_has_permission(p_user, 'FIELD_CHECK')
          and hydra_has_permission(p_user, case when p_kind in ('RECEPTION', 'PAPER_DELIVERY') then 'STOCK_MOVE'
                                                when p_kind = 'CASH' then 'CASH_SUBMIT'
                                                when p_kind = 'PAPER_INVOICE' then 'INVOICE_WRITE' else 'FIELD_CHECK' end)
          and (p_kind not in ('RECEPTION', 'PAPER_DELIVERY')
               or exists (select 1 from project_member pm where pm.project_id = p_project and pm.user_id = p_user)))
$$;

-- 5. Links to a document ------------------------------------------------------------------------------------------------------
-- From today a link points to a document that exists. An old broken link never stops this update: its table keeps the rule for new
-- rows only, and the journal of the database says which one.
do $$
declare t text;
begin
  foreach t in array array['bon_livraison', 'bordereau_version', 'cash_movement_document', 'facture', 'purchase_order', 'stock_move', 'stock_move_document'] loop
    execute format('alter table %I add constraint fk_%s_document foreign key (document_id) references document(id) not valid', t, t);
    if t not in ('cash_movement_document', 'stock_move', 'stock_move_document') then   -- these three have their index already
      execute format('create index ix_%s_document on %I (document_id) where document_id is not null', t, t);
    end if;
    begin
      execute format('alter table %I validate constraint fk_%s_document', t, t);
    exception when foreign_key_violation then
      raise warning 'V146: % has links to a document that does not exist; only new rows are checked', t;
    end;
  end loop;
end $$;

-- The rights are read at login.
delete from spring_session;
