-- V148 — the invoice of a subcontractor joins his attachement (T155, D273, docs/modules/subcontract/facture-du-sous-traitant.md).
--   The account says what is due, the invoice proves it: an invoice joined to a contract never adds a debt (FS2). What is left to pay on it is read
--   from the account, so every page that reads facture_balance (« À payer », « Tiers », the forecast, the payment form) says one debt.

-- 1. What the invoice is for ------------------------------------------------------------------------------------------------------
--    sub_contract_id: for the work of this contract. sub_other: « Autre chose » (rent of a machine, material he sold us), an ordinary invoice (FS5).
--    Both empty: nobody said it yet; HYDRA asks, and changes no old invoice by itself.
alter table facture add column if not exists sub_contract_id uuid references sub_contract(id);
alter table facture add column if not exists sub_other boolean not null default false;
alter table facture drop constraint if exists facture_sub_check;
alter table facture add constraint facture_sub_check check (sub_contract_id is null or (not sub_other and bc_id is null and bl_id is null));
create index if not exists idx_facture_sub_contract on facture (org_id, sub_contract_id) where sub_contract_id is not null;

-- The attachements it covers. None yet: the invoice came before the work was validated.
create table if not exists facture_situation (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  facture_id    uuid not null references facture(id) on delete cascade,
  attachment_id uuid not null references sub_attachment(id),
  created_by    uuid references app_user(id),
  created_at    timestamptz not null default now(),
  constraint uq_facture_situation unique (facture_id, attachment_id)
);
create index if not exists idx_facture_situation_attachment on facture_situation (org_id, attachment_id);
alter table facture_situation enable row level security;
alter table facture_situation force row level security;
drop policy if exists tenant_isolation on facture_situation;
create policy tenant_isolation on facture_situation for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update, delete on facture_situation to hydra_app;
select hydra_enable_history('facture_situation');

-- One attachement has one living invoice. The row of the attachement is locked first, so two people cannot both pass.
create or replace function hydra_facture_situation_guard() returns trigger language plpgsql as $$
declare
  v_status text; v_opening boolean; v_contract uuid; v_other text;
begin
  select a.status, a.opening, a.contract_id into v_status, v_opening, v_contract from sub_attachment a where a.id = new.attachment_id and a.archived_at is null for update;
  if v_status is distinct from 'VALIDATED' then
    raise exception 'HYDRA:SITUATION_NOT_VALIDATED:Cette situation n''est pas validée : choisissez-en une autre.';
  end if;
  if not exists (select 1 from facture f where f.id = new.facture_id and f.sub_contract_id = v_contract) then
    raise exception 'HYDRA:SITUATION_OTHER_CONTRACT:Cette situation n''est pas de ce contrat.';
  end if;
  select coalesce(f.reference, 'sans numéro') into v_other from facture_situation s join facture f on f.id = s.facture_id
   where s.attachment_id = new.attachment_id and s.facture_id <> new.facture_id and f.status <> 'CANCELLED' limit 1;
  if v_other is not null then
    raise exception 'HYDRA:SITUATION_INVOICED:Cette situation a déjà sa facture : n° %.', v_other;
  end if;
  return new;
end $$;
drop trigger if exists trg_facture_situation_guard on facture_situation;
create trigger trg_facture_situation_guard before insert or update on facture_situation for each row execute function hydra_facture_situation_guard();

-- A validated invoice may still say what it is for: that changes no figure of the paper. The rest is the text of V70.
create or replace function hydra_facture_guard() returns trigger language plpgsql as $$
declare
  v_open text[] := array['status', 'document_id', 'notes', 'created_at', 'updated_at', 'sub_contract_id', 'sub_other'];
begin
  if tg_op = 'DELETE' then
    if old.status <> 'DRAFT' then
      raise exception 'HYDRA:FACTURE_LOCKED:Une facture validée ne se supprime pas : annulez-la.';
    end if;
    return old;
  end if;
  if coalesce(current_setting('hydra.party_merge', true), '') = 'on'
     and new.supplier_party_id is distinct from old.supplier_party_id then
    return new;                                       -- F4 merge: same company, new party id only
  end if;
  if old.status <> 'DRAFT' then
    if to_jsonb(new) - v_open is distinct from to_jsonb(old) - v_open then
      raise exception 'HYDRA:FACTURE_LOCKED:Facture validée : elle ne se modifie plus. Annulez-la et saisissez-la à nouveau.';
    end if;
    if new.status is distinct from old.status and not (old.status = 'VALIDATED' and new.status = 'CANCELLED') then
      raise exception 'HYDRA:FACTURE_LOCKED:Changement d''état impossible pour cette facture.';
    end if;
  end if;
  if new.status = 'CANCELLED' and old.status <> 'CANCELLED'
     and exists (select 1 from payment_allocation_state a where a.facture_id = old.id and a.state <> 'NONE') then
    raise exception 'HYDRA:FACTURE_HAS_PAYMENT:Cette facture a un paiement validé ou en cours : contre-passez-le d''abord.';
  end if;
  return new;
end $$;

-- 2. The account, in SQL (ST1). The same figures as subcontract/Account, to the millime: SubcontractInvoiceTest compares them on every contract. -----------
-- What a payment counts for his account: with the tax withheld on it, without the part that paid an invoice of something else.
create or replace function hydra_sub_counted(p_movement uuid, p_amount numeric) returns numeric language sql stable as $$
  select p_amount + hydra_movement_withheld(p_movement)
         - coalesce((select sum(a.amount) from payment_allocation a join facture f on f.id = a.facture_id
                      where a.movement_id = p_movement and (f.sub_other or f.bc_id is not null or f.bl_id is not null)), 0)
         - coalesce((select sum(w.amount) from payment_withholding w join facture f on f.id = w.facture_id
                      where w.movement_id = p_movement and (f.sub_other or f.bc_id is not null or f.bl_id is not null)), 0)
$$;

-- The validated attachements up to a number (null: all): their amount TTC, and the retention kept on them.
create or replace function hydra_sub_work(p_contract uuid, p_upto integer, out ttc numeric, out kept numeric) language sql stable as $$
  with c as (select * from sub_contract where id = p_contract),
  line as (
    select l.id, l.unit_price, a.period_end, al.quantity from sub_attachment a
      join sub_attachment_line al on al.attachment_id = a.id join sub_contract_line l on l.id = al.contract_line_id
     where a.contract_id = p_contract and a.status = 'VALIDATED' and a.archived_at is null and (p_upto is null or a.number <= p_upto)),
  w as (select coalesce(sum(x.amount), 0) as works from (select round(sum(quantity) * unit_price, 3) as amount from line group by id, unit_price) x),
  step as (
    select u.valid_from, r.rate - lag(r.rate, 1, c.vat_rate) over (order by u.valid_from, r.created_at) as more
      from c join tax_rate_use u on u.contract_id = c.id join tax_rate r on r.id = u.tax_rate_id and r.cancelled_at is null and r.kind = 'VAT'
     where c.price_basis = 'HT'),
  later as (
    select coalesce(sum(round(coalesce((select sum(y.amount) from (select round(sum(quantity) * unit_price, 3) as amount from line
                                                                    where period_end >= s.valid_from group by id, unit_price) y), 0) * s.more / 100, 3)), 0) as vat from step s),
  t as (select w.works + case when c.price_basis = 'HT' then round(round(w.works * c.vat_rate / 100, 6), 3) + later.vat else 0 end as ttc from c, w, later)
  select t.ttc, case when c.received_on is not null then 0 else round(round(t.ttc * c.retention_rate / 100, 6), 3) end from c, t
$$;

-- What is still due to him; below zero: an advance. p_except: a payment not to count (the one being prepared).
create or replace function hydra_sub_left(p_contract uuid, p_except uuid) returns numeric language sql stable as $$
  select w.ttc - w.kept
         - coalesce((select sum(case when x.source = 'STOCK' then round(sm.qty * x.unit_price, 3) else m.amount end)
                       from sub_charge x left join stock_move sm on sm.id = x.stock_move_id left join cash_movement m on m.id = x.movement_id
                      where x.contract_id = c.id and x.archived_at is null and x.decision = 'DEDUCT'
                        and (x.source = 'STOCK' or (m.status = 'POSTED' and m.reverses_id is null
                                                    and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')))), 0)
         - coalesce((select sum(a.opening_paid + a.opening_supplied + a.opening_paid_for) from sub_attachment a
                      where a.contract_id = c.id and a.opening and a.archived_at is null), 0)
         - coalesce((select sum(hydra_sub_counted(m.id, m.amount)) from cash_movement m
                      where m.org_id = c.org_id and m.party_id = c.party_id and m.project_id = c.project_id and m.movement_type = 'OUT'
                        and m.id is distinct from p_except
                        and (m.status = 'POSTED' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                               and not hydra_sub_covered(c.id, m.movement_date, coalesce(m.posted_at, m.created_at))
                             or m.status = 'DRAFT' and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))), 0)
    from sub_contract c cross join lateral hydra_sub_work(c.id, null) w where c.id = p_contract
$$;

-- What is left to pay on an invoice joined to a contract: what the account still owes for its attachements, never more than the invoice. The newest
-- attachement is the last one paid, so a payment of the account settles the oldest invoice first (FS6). No attachement yet: nothing is due.
create or replace function hydra_sub_invoice_left(p_facture uuid, p_except uuid) returns numeric language sql stable as $$
  with f as (select id, sub_contract_id, amount_ttc - withheld_amount as net from facture where id = p_facture),
  acc as (select greatest(hydra_sub_left(f.sub_contract_id, p_except), 0) as owed, w.ttc - w.kept as total from f cross join lateral hydra_sub_work(f.sub_contract_id, null) w),
  part as (
    select greatest(n.payable - b.payable, 0) as due, acc.total - n.payable as newer, acc.owed
      from f cross join acc join facture_situation s on s.facture_id = f.id join sub_attachment a on a.id = s.attachment_id and a.archived_at is null and a.status = 'VALIDATED'
      cross join lateral (select w.ttc - w.kept as payable from hydra_sub_work(f.sub_contract_id, a.number) w) n
      cross join lateral (select w.ttc - w.kept as payable from hydra_sub_work(f.sub_contract_id, a.number - 1) w) b),
  sums as (select coalesce(sum(due), 0) as due, coalesce(sum(greatest(least(due, owed - newer), 0)), 0) as owed from part)
  select greatest(least(sums.owed, f.net - (sums.due - sums.owed)), 0) from f, sums
$$;
grant execute on function hydra_sub_counted(uuid, numeric), hydra_sub_work(uuid, integer), hydra_sub_left(uuid, uuid), hydra_sub_invoice_left(uuid, uuid) to hydra_app;

-- 3. What is left on an invoice: the text of V116, except the invoices joined to a contract. ----------------------------------------
create or replace view facture_balance with (security_invoker = true) as
select f.org_id, f.id as facture_id,
       f.amount_ttc - f.withheld_amount as net_to_pay,
       s.paid + t.paid as paid, s.in_progress + t.in_progress as in_progress,
       case when f.sub_contract_id is not null then hydra_sub_invoice_left(f.id, null)
            else f.amount_ttc - f.withheld_amount - s.paid - s.in_progress - t.paid - t.in_progress end as left_to_pay,
       t.paid + t.in_progress as tax_withheld
  from facture f
  cross join lateral (
    select coalesce(sum(a.amount) filter (where a.state = 'PAID'), 0) as paid,
           coalesce(sum(a.amount) filter (where a.state = 'IN_PROGRESS'), 0) as in_progress
      from payment_allocation_state a where a.facture_id = f.id) s
  cross join lateral (
    select coalesce(sum(w.amount) filter (where w.state = 'PAID'), 0) as paid,
           coalesce(sum(w.amount) filter (where w.state = 'IN_PROGRESS'), 0) as in_progress
      from payment_withholding_state w where w.facture_id = f.id) t;

-- 4. Cost: « Autre chose » is a cost of its own, a joined invoice is not (his work is counted once). The text of V116. ---------------
create or replace view cost_document with (security_invoker = true) as
with invoice as (
  select f.*, round(coalesce(f.amount_ht, f.amount_ttc - f.amount_tva,
                    (select nullif(sum(l.line_ht), 0) from facture_line l where l.facture_id = f.id), f.amount_ttc, 0), 3) as ht
    from facture f where f.status = 'VALIDATED'
     and not (f.bc_id is null and f.bl_id is null and not f.sub_other and exists (
           select 1 from sub_contract c where c.org_id = f.org_id and c.party_id = f.supplier_party_id and c.project_id = f.project_id and c.archived_at is null))
), orders as (
  select po.*, coalesce((select sum(l.qty_ordered * l.unit_price) from purchase_order_line l where l.purchase_order_id = po.id), 0) as ht,
         exists (select 1 from purchase_order_line l where l.purchase_order_id = po.id and l.unit_price is null) as unpriced
    from purchase_order po where po.status in ('CONFIRMED', 'CLOSED')
)
select po.org_id, po.project_id, 'BC'::text as kind, po.id, coalesce(po.number, po.reference) as reference,
       po.ordered_at as doc_date, po.supplier_party_id as party_id,
       greatest(po.ht, (select coalesce(sum(i.ht), 0) from invoice i where i.bc_id = po.id)) as committed,
       0::numeric as cost, 0::numeric as paid, po.replaces_id as from1, null::uuid as from2, null::text as nature, po.unpriced
  from orders po
union all
select f.org_id, f.project_id, 'FACTURE', f.id, f.reference, f.invoice_date, f.supplier_party_id,
       case when o.id is null then f.ht else 0 end, f.ht,
       case when b.net_to_pay > 0 then f.ht * b.paid / b.net_to_pay else 0 end,
       f.bc_id, po.replaces_id, null, false
  from invoice f
  join facture_balance b on b.facture_id = f.id
  left join purchase_order po on po.id = f.bc_id
  left join orders o on o.id = f.bc_id
union all
select m.org_id, coalesce(hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id), s.id), 'MOVEMENT', m.id,
       coalesce(m.number, m.label), m.movement_date, m.party_id, a.own, a.own, a.own,
       null, null, m.nature, false
  from cash_movement m
 cross join lateral (select hydra_movement_own_cost(m.id, m.amount) as own) a
  left join project s on s.org_id = m.org_id and s.kind = 'SIEGE'
 where m.status = 'POSTED' and m.movement_type = 'OUT' and m.money_kind = 'REAL' and m.reverses_id is null
   and a.own > 0 and coalesce(m.nature, '') not in ('ALIM_CAISSE', 'ECART_CAISSE')
   and not exists (select 1 from sub_contract c where c.org_id = m.org_id and c.party_id = m.party_id and c.project_id = m.project_id and c.archived_at is null)
   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED');

create or replace view cost_part with (security_invoker = true) as
select d.org_id, d.kind, d.id, d.reference, d.doc_date, d.party_id, d.unpriced,
       coalesce(k.project_id, d.project_id) as project_id,
       coalesce(k.place, case when d.nature is null then 'TODO'
                              when p.kind = 'SIEGE' then 'COMPANY'
                              when exists (select 1 from bordereau_version v where v.project_id = p.id and v.status = 'ACTIVE') then 'TODO'
                              else 'OUT' end) as place,
       k.lot, k.article_key, k.article_label, coalesce(k.nature, d.nature) as nature,
       coalesce(k.percent, 100) as percent, k.doc_id is not null and k.doc_id <> d.id as inherited,
       d.committed * coalesce(k.percent, 100) / 100 as committed,
       d.cost * coalesce(k.percent, 100) / 100 as cost,
       d.paid * coalesce(k.percent, 100) / 100 as paid
  from cost_document d
  join project p on p.id = d.project_id
  left join lateral (select x.doc_id from cost_key x where x.org_id = d.org_id and x.doc_id in (d.id, d.from1, d.from2)
                      order by case x.doc_id when d.id then 1 when d.from1 then 2 else 3 end limit 1) o on true
  left join cost_key k on k.org_id = d.org_id and k.doc_id = o.doc_id
union all
select s.org_id, 'SUBCONTRACT', s.contract_id, s.reference, s.doc_date, s.party_id, false, s.project_id,
       case when b.lot is not null then 'LOT' when s.taken_off then 'SITE'
            when exists (select 1 from bordereau_version v where v.project_id = s.project_id and v.status = 'ACTIVE') then 'TODO' else 'OUT' end,
       b.lot, b.article_key, b.article_label, 'SOUS_TRAITANCE', 100::numeric, false, s.ht, s.ht, s.ht * coalesce(y.share, 0)
  from sub_cost s
  left join (select distinct on (org_id, project_id, article_key) org_id, project_id, article_key, lot, article_label
               from bordereau_article where article_key is not null order by org_id, project_id, article_key, sort_order) b
    on b.org_id = s.org_id and b.project_id = s.project_id and b.article_key = s.article_id::text
  left join (select t.org_id, t.project_id, t.contract_id, case when t.due > 0 then least(1, greatest(0, t.before + t.paid) / t.due) end as share
               from (select x.org_id, x.project_id, x.contract_id, sum(x.ttc) as due,
                            (select coalesce(sum(a.opening_paid), 0) from sub_attachment a
                              where a.contract_id = x.contract_id and a.opening and a.archived_at is null) as before,
                            (select coalesce(sum(hydra_sub_counted(m.id, m.amount)), 0) from cash_movement m
                              where m.org_id = x.org_id and m.party_id = x.party_id and m.project_id = x.project_id and m.status = 'POSTED'
                                and m.movement_type = 'OUT' and m.reverses_id is null
                                and not hydra_sub_covered(x.contract_id, m.movement_date, coalesce(m.posted_at, m.created_at))
                                and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')) as paid
                       from sub_cost x group by x.org_id, x.project_id, x.contract_id, x.party_id) t) y
    on y.org_id = s.org_id and y.project_id = s.project_id and y.contract_id = s.contract_id;
