-- V81 — T23, supplier invoice against delivery and order (docs/plan-metier/49 §3, 44 §5.3, D157).
--   1. purchase_line_state: ordered, received, invoiced of each order line. One definition for every screen and check.
--   2. The rule a company chooses when an invoice does not agree, and its two price limits.
--   3. Who accepted a gap, and why.

-- 1. One line of an order ---------------------------------------------------------------------------------------------
-- received: posted deliveries. invoiced: validated invoices. OVER_INVOICE comes first: it is the only one that costs money.
create or replace view purchase_line_state with (security_invoker = true) as
select l.org_id, l.id as bc_line_id, l.purchase_order_id as bc_id, l.item_id, l.uom, l.qty_ordered, l.unit_price,
       r.qty as received, s.qty as in_stock, v.qty as invoiced, greatest(r.qty - v.qty, 0) as to_invoice,
       case when v.qty > r.qty then 'OVER_INVOICE'
            when r.qty = 0 then 'MISSING_BL'
            when v.qty < r.qty then 'MISSING_FACTURE'
            when r.qty < l.qty_ordered then 'PARTIAL_RECEIVE'
            when s.qty < r.qty then 'QTY_MISMATCH'
            else 'MATCHED' end as state
  from purchase_order_line l
 cross join lateral (select coalesce(sum(x.qty_received), 0) as qty from bon_livraison_line x
                       join bon_livraison b on b.id = x.bon_livraison_id and b.status = 'POSTED' where x.bc_line_id = l.id) r
 cross join lateral (select coalesce(sum(m.qty), 0) as qty from stock_move m where m.bc_line_id = l.id and m.move_type = 'IN') s
 cross join lateral (select coalesce(sum(x.qty), 0) as qty from facture_line x
                       join facture f on f.id = x.facture_id and f.status = 'VALIDATED' where x.bc_line_id = l.id) v;
grant select on purchase_line_state to hydra_app;

-- 2. The rule of the company ------------------------------------------------------------------------------------------
-- WARN: shown only. REASON: validated with a written reason. BLOCK: only who sets the rules of the company may accept.
-- A price may exceed the order by the percentage AND the amount per line: a percentage alone lets big gaps through.
alter table company_profile
  add column if not exists invoice_match_mode     text not null default 'REASON' check (invoice_match_mode in ('WARN', 'REASON', 'BLOCK')),
  add column if not exists invoice_price_pct      numeric(5,2)  not null default 1  check (invoice_price_pct between 0 and 100),
  add column if not exists invoice_price_max      numeric(18,3) not null default 50 check (invoice_price_max >= 0);

-- 3. A gap that was accepted ------------------------------------------------------------------------------------------
alter table facture
  add column if not exists match_reason      text,
  add column if not exists match_accepted_by uuid references app_user(id),
  add column if not exists match_accepted_at timestamptz;
comment on column facture.match_reason is 'Why this invoice was validated although it does not agree with the delivery or the order (T23).';
