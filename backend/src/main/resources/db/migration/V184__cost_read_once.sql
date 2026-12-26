-- T211 (docs/modules/platform/vitesse.md, VI-9): the costs of a company with years of work. The same columns, the same lines and the same amounts as V148.
-- Two things were read again for each line: all the invoices for each order, and what a payment paid elsewhere (hydra_movement_own_cost, which stays for one payment alone).
-- They are now read once, for all. With 9,000 invoices and 900 orders: 1.4 second before, 0.35 after.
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
), invoiced as (
  select bc_id, sum(ht) as ht from invoice where bc_id is not null group by bc_id
)
select po.org_id, po.project_id, 'BC'::text as kind, po.id, coalesce(po.number, po.reference) as reference,
       po.ordered_at as doc_date, po.supplier_party_id as party_id,
       greatest(po.ht, coalesce(i.ht, 0)) as committed,
       0::numeric as cost, 0::numeric as paid, po.replaces_id as from1, null::uuid as from2, null::text as nature, po.unpriced
  from orders po left join invoiced i on i.bc_id = po.id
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
-- own: the text of hydra_movement_own_cost; the chantier: the text of hydra_cash_project.
select m.org_id, coalesce(m.project_id, a.project_id, b.project_id, s.id), 'MOVEMENT', m.id,
       coalesce(m.number, m.label), m.movement_date, m.party_id, o.own, o.own, o.own,
       null, null, m.nature, false
  from cash_movement m
  left join payment_withholding w on w.movement_id = m.id and w.facture_id is null
  left join (select movement_id, sum(amount) as amount from payment_allocation group by movement_id) x on x.movement_id = m.id
  left join (select movement_id, sum(amount) as amount from withholding_settlement where cancelled_at is null group by movement_id) t on t.movement_id = m.id
 cross join lateral (select m.amount + coalesce(w.amount, 0) - coalesce(x.amount, 0) - coalesce(t.amount, 0) as own) o
  left join cash_pot a on a.id = m.from_pot_id
  left join cash_pot b on b.id = m.to_pot_id
  left join project s on s.org_id = m.org_id and s.kind = 'SIEGE'
 where m.status = 'POSTED' and m.movement_type = 'OUT' and m.money_kind = 'REAL' and m.reverses_id is null
   and o.own > 0 and coalesce(m.nature, '') not in ('ALIM_CAISSE', 'ECART_CAISSE')
   and not exists (select 1 from sub_contract c where c.org_id = m.org_id and c.party_id = m.party_id and c.project_id = m.project_id and c.archived_at is null)
   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED');
