-- V113 — faults found by the real-life scenarios of 23/12/2026 (D220, D221).
--   1. A closed month closes everything before it: an older movement changed its closing balances.
--   2. A subcontractor costs the work accepted, without VAT, not the money paid to him.

-- 1. D220 -----------------------------------------------------------------------------------------------------------------
-- The same three arguments as V65, so every guard that asks (orders, money, preview) follows without being rewritten.
create or replace function hydra_month_closed(p_org uuid, p_project uuid, p_day date)
returns boolean language sql stable as $$
  select exists (
    select 1 from period_close c
     where c.org_id = p_org and c.reopened_at is null
       and c.month >= date_trunc('month', p_day)::date
       and (c.project_id is null or c.project_id = p_project));
$$;

-- 2. D221 -----------------------------------------------------------------------------------------------------------------
-- The VAT rate of a subcontract on a day (T85): the last change already in force, else the rate it was signed with.
create or replace function hydra_sub_vat(p_contract uuid, p_start numeric, p_day date) returns numeric language sql stable as $$
  select coalesce((select r.rate from tax_rate_use u join tax_rate r on r.id = u.tax_rate_id and r.cancelled_at is null and r.kind = 'VAT'
                    where u.contract_id = p_contract and u.valid_from <= p_day order by u.valid_from desc, r.created_at desc limit 1), p_start);
$$;
grant execute on function hydra_sub_vat(uuid, numeric, date) to hydra_app;

-- cost_document: the text of V75, without the papers of a subcontractor that has a contract on this chantier: his payments, and his
-- invoices without order nor delivery. His work is counted below, once.
create or replace view cost_document with (security_invoker = true) as
with invoice as (
  select f.*, round(coalesce(f.amount_ht, f.amount_ttc - f.amount_tva,
                    (select nullif(sum(l.line_ht), 0) from facture_line l where l.facture_id = f.id), f.amount_ttc, 0), 3) as ht
    from facture f where f.status = 'VALIDATED'
     and not (f.bc_id is null and f.bl_id is null and exists (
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
       coalesce(m.number, m.label), m.movement_date, m.party_id, m.amount - a.linked, m.amount - a.linked, m.amount - a.linked,
       null, null, m.nature, false
  from cash_movement m
 cross join lateral (select coalesce(sum(x.amount), 0) as linked from payment_allocation x where x.movement_id = m.id) a
  left join project s on s.org_id = m.org_id and s.kind = 'SIEGE'
 where m.status = 'POSTED' and m.movement_type = 'OUT' and m.money_kind = 'REAL' and m.reverses_id is null
   and m.amount > a.linked and coalesce(m.nature, '') not in ('ALIM_CAISSE', 'ECART_CAISSE')
   and not exists (select 1 from sub_contract c where c.org_id = m.org_id and c.party_id = m.party_id and c.project_id = m.project_id and c.archived_at is null)
   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED');

-- The work of each validated attachement by contract line, and what is taken off his account (supplies, payments made for him): that money
-- is already a cost of its own. ttc: the same amounts as the account (ST1), to know which share is paid.
create or replace view sub_cost with (security_invoker = true) as
select w.org_id, w.project_id, w.contract_id, w.party_id, w.reference || ' — attachement ' || w.number as reference, w.doc_date, w.article_id, false as taken_off,
       case when w.price_basis = 'HT' then w.amount else round(w.amount / (1 + w.vat / 100), 3) end as ht,
       case when w.price_basis = 'HT' then w.amount * (1 + w.vat / 100) else w.amount end as ttc
  from (select c.org_id, c.project_id, c.id as contract_id, c.party_id, c.reference, a.number, a.period_end as doc_date, l.article_id, c.price_basis,
               hydra_sub_vat(c.id, c.vat_rate, a.period_end) as vat,
               -- the cumul is rounded, as in the account: the parts always add up to it
               round(sum(al.quantity) over cumul * l.unit_price, 3) - round((sum(al.quantity) over cumul - al.quantity) * l.unit_price, 3) as amount
          from sub_contract c
          join sub_attachment a on a.org_id = c.org_id and a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null
          join sub_attachment_line al on al.org_id = c.org_id and al.attachment_id = a.id
          join sub_contract_line l on l.id = al.contract_line_id
         where c.archived_at is null
        window cumul as (partition by c.org_id, c.project_id, al.contract_line_id order by a.number)) w
 where w.amount <> 0
union all
select c.org_id, c.project_id, c.id, c.party_id, c.reference || case x.source when 'STOCK' then ' — fourniture déduite' else ' — paiement déduit' end,
       coalesce(sm.move_date, m.movement_date), null, true, -v.amount, -v.amount
  from sub_contract c
  join sub_charge x on x.org_id = c.org_id and x.contract_id = c.id and x.archived_at is null and x.decision = 'DEDUCT'
  left join stock_move sm on sm.id = x.stock_move_id
  left join cash_movement m on m.id = x.movement_id
 cross join lateral (select case when x.source = 'STOCK' then round(sm.qty * x.unit_price, 3) else m.amount end as amount) v
 where c.archived_at is null and v.amount <> 0
   and (x.source = 'STOCK' or (m.status = 'POSTED' and m.reverses_id is null
                               and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')))
union all
select c.org_id, c.project_id, c.id, c.party_id, c.reference || ' — déduit avant HYDRA', a.period_end, null, true,
       -(a.opening_supplied + a.opening_paid_for), -(a.opening_supplied + a.opening_paid_for)
  from sub_contract c
  join sub_attachment a on a.org_id = c.org_id and a.contract_id = c.id and a.opening and a.status = 'VALIDATED' and a.archived_at is null
 where c.archived_at is null and a.opening_supplied + a.opening_paid_for > 0;
grant select on sub_cost to hydra_app;

-- cost_part: the text of V75, and the subcontractors. The article of the contract line (T87) says the lot; without it the work is « à imputer ».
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
                            (select coalesce(sum(m.amount), 0) from cash_movement m
                              where m.org_id = x.org_id and m.party_id = x.party_id and m.project_id = x.project_id and m.status = 'POSTED'
                                and m.movement_type = 'OUT' and m.reverses_id is null
                                and not hydra_sub_covered(x.contract_id, m.movement_date, coalesce(m.posted_at, m.created_at))
                                and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')) as paid
                       from sub_cost x group by x.org_id, x.project_id, x.contract_id, x.party_id) t) y
    on y.org_id = s.org_id and y.project_id = s.project_id and y.contract_id = s.contract_id;
