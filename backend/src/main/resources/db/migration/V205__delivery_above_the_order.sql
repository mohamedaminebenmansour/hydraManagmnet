-- T316 (docs/modules/purchase/livre-en-trop.md SU1 to SU7, D358): a delivery above the order is written the same day, and the buyer decides after.

-- The person who received said « c'est bien compté ». Without it, more than the order is refused like before: a wrong key is still stopped.
alter table bon_livraison add column above_order boolean not null default false;

create table delivery_surplus (
  line_id     uuid primary key references bon_livraison_line(id) on delete cascade,
  org_id      uuid not null references organization(id),
  quantity    numeric(18,3) not null check (quantity > 0),
  created_at  timestamptz not null default now(),
  decision    text check (decision in ('KEEP', 'RETURN')),
  reason      text check (length(btrim(reason)) between 3 and 300),
  decided_by  uuid references app_user(id),
  decided_at  timestamptz,
  gone_by     uuid references app_user(id),
  gone_at     timestamptz,
  move_id     uuid references stock_move(id),
  check (num_nonnulls(decision, decided_by, decided_at) in (0, 3)),
  check (num_nonnulls(gone_by, gone_at, move_id) in (0, 3)),
  check (gone_at is null or decision = 'RETURN')
);
create index ix_delivery_surplus_org on delivery_surplus (org_id, decision);
create index ix_delivery_surplus_move on delivery_surplus (move_id) where move_id is not null;
create index ix_delivery_surplus_decided on delivery_surplus (decided_by) where decided_by is not null;
create index ix_delivery_surplus_gone on delivery_surplus (gone_by) where gone_by is not null;
alter table delivery_surplus enable row level security;
alter table delivery_surplus force row level security;
create policy tenant_isolation on delivery_surplus using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on delivery_surplus to hydra_app;
select hydra_enable_history('delivery_surplus', 'line_id');

-- What the buyer said about one line of an order. A cancelled delivery no longer says anything.
create function hydra_line_surplus(p_line uuid, p_decision text) returns numeric language sql stable as $$
  select coalesce(sum(s.quantity), 0) from bon_livraison_line x
    join bon_livraison b on b.id = x.bon_livraison_id and b.status = 'POSTED'
    join delivery_surplus s on s.line_id = x.id and s.decision = p_decision
   where x.bc_line_id = p_line
$$;

-- What stays received on one line of an order: what goes back to the supplier no longer counts.
create function hydra_line_received(p_line uuid) returns numeric language sql stable as $$
  select coalesce((select sum(x.qty_received) from bon_livraison_line x join bon_livraison b on b.id = x.bon_livraison_id and b.status = 'POSTED'
                    where x.bc_line_id = p_line), 0) - hydra_line_surplus(p_line, 'RETURN')
$$;

-- What one delivery line asks us to pay for: the surplus counts once the buyer keeps it.
create function hydra_delivery_line_due(p_line uuid) returns numeric language sql stable as $$
  select x.qty_received - coalesce((select s.quantity from delivery_surplus s where s.line_id = x.id and s.decision is distinct from 'KEEP'), 0) from bon_livraison_line x where x.id = p_line
$$;

-- The surplus nobody decided yet. If another delivery of the order was cancelled since, it is smaller, or nothing.
create view delivery_surplus_now with (security_invoker = true) as
select s.line_id, s.org_id, x.bon_livraison_id as delivery_id, x.bc_line_id as order_line_id, l.purchase_order_id as order_id, l.qty_ordered,
       case when s.decision is not null then s.quantity
            else least(s.quantity, greatest(hydra_line_received(l.id) - l.qty_ordered - hydra_line_surplus(l.id, 'KEEP'), 0)) end as quantity,
       s.decision, s.reason, s.decided_by, s.decided_at, s.gone_by, s.gone_at
  from delivery_surplus s join bon_livraison_line x on x.id = s.line_id join bon_livraison b on b.id = x.bon_livraison_id and b.status = 'POSTED'
  join purchase_order_line l on l.id = x.bc_line_id;
grant select on delivery_surplus_now to hydra_app;

-- The view of V81: what goes back to the supplier is not received, and what waits for the buyer is not to invoice.
create or replace view purchase_line_state with (security_invoker = true) as
select l.org_id, l.id as bc_line_id, l.purchase_order_id as bc_id, l.item_id, l.uom, l.qty_ordered, l.unit_price,
       r.qty as received, s.qty as in_stock, v.qty as invoiced,
       greatest(r.qty - w.qty - v.qty, 0) as to_invoice,
       case when v.qty > r.qty then 'OVER_INVOICE' when r.qty = 0 then 'MISSING_BL' when w.qty > 0 then 'SURPLUS' when v.qty < r.qty then 'MISSING_FACTURE'
            when r.qty < l.qty_ordered then 'PARTIAL_RECEIVE' when s.qty < r.qty then 'QTY_MISMATCH' else 'MATCHED' end as state,
       w.qty as undecided
  from purchase_order_line l
  cross join lateral (select hydra_line_received(l.id) as qty) r
  cross join lateral (select coalesce(sum(m.qty), 0) as qty from stock_move m where m.bc_line_id = l.id and m.move_type = 'IN') s
  cross join lateral (select coalesce(sum(x.qty), 0) as qty from facture_line x join facture f on f.id = x.facture_id and f.status = 'VALIDATED' where x.bc_line_id = l.id) v
  cross join lateral (select coalesce(sum(n.quantity), 0) as qty from delivery_surplus_now n where n.order_line_id = l.id and n.decision is null) w;

-- The function of V201: what the buyer keeps is ordered too, so its price is approved like the rest (D354).
create or replace function hydra_order_amount(p_order uuid) returns numeric
  language sql stable as $$
  select round(greatest(
    coalesce((select sum(greatest((l.qty_ordered + hydra_line_surplus(l.id, 'KEEP')) * greatest(coalesce(l.unit_price, 0), coalesce(d.price, 0), coalesce(v.price, 0)), coalesce(v.amount, 0)))
                from purchase_order_line l
                left join lateral (select max(x.unit_price) as price from bon_livraison_line x join bon_livraison b on b.id = x.bon_livraison_id and b.status = 'POSTED'
                                    where x.bc_line_id = l.id) d on true
                left join lateral (select max(coalesce(x.unit_price, x.line_ht / nullif(x.qty, 0)))
                                            filter (where coalesce(btrim(x.uom), '') = '' or regexp_replace(translate(lower(x.uom), '²³', '23'), '[\s.]+', '', 'g')
                                                                                             = regexp_replace(translate(lower(l.uom), '²³', '23'), '[\s.]+', '', 'g')) as price,
                                          sum(coalesce(x.line_ht, x.qty * x.unit_price)) as amount
                                     from facture_line x join facture f on f.id = x.facture_id and f.status = 'VALIDATED'
                                    where x.bc_line_id = l.id or x.bc_line_id is null and x.bl_line_id in (select y.id from bon_livraison_line y where y.bc_line_id = l.id)) v on true
               where l.purchase_order_id = p_order), 0),
    coalesce((select sum(coalesce(f.amount_ht, f.amount_ttc - f.amount_tva)) from facture f where f.bc_id = p_order and f.status = 'VALIDATED'), 0)), 3)
$$;

-- The view of V203: the same quantity in the committed cost of the order.
create or replace view cost_document with (security_invoker = true) as
 WITH invoice AS (
         SELECT f.id,
            f.org_id,
            f.project_id,
            f.supplier_party_id,
            f.bc_id,
            f.bl_id,
            f.status,
            f.reference,
            f.invoice_date,
            f.due_date,
            f.amount_ht,
            f.amount_tva,
            f.amount_ttc,
            f.document_id,
            f.notes,
            f.created_by,
            f.created_at,
            f.updated_at,
            f.withheld_amount,
            f.match_reason,
            f.match_accepted_by,
            f.match_accepted_at,
            f.sub_contract_id,
            f.sub_other,
            round(COALESCE(f.amount_ht, f.amount_ttc - f.amount_tva, ( SELECT NULLIF(sum(l.line_ht), 0::numeric) AS "nullif"
                   FROM facture_line l
                  WHERE l.facture_id = f.id), f.amount_ttc, 0::numeric), 3) AS ht
           FROM facture f
          WHERE f.status = 'VALIDATED'::text AND NOT (f.bc_id IS NULL AND f.bl_id IS NULL AND NOT f.sub_other AND (EXISTS ( SELECT 1
                   FROM sub_contract c
                  WHERE c.org_id = f.org_id AND c.party_id = f.supplier_party_id AND c.project_id = f.project_id AND c.archived_at IS NULL)))
        ), orders AS (
         SELECT po.id,
            po.org_id,
            po.project_id,
            po.supplier_party_id,
            po.status,
            po.reference,
            po.ordered_at,
            po.expected_at,
            po.notes,
            po.document_id,
            po.created_by,
            po.created_at,
            po.updated_at,
            po.number,
            po.replaces_id,
            COALESCE(( SELECT sum((l.qty_ordered + hydra_line_surplus(l.id, 'KEEP')) * l.unit_price) AS sum
                   FROM purchase_order_line l
                  WHERE l.purchase_order_id = po.id), 0::numeric) AS ht,
            (EXISTS ( SELECT 1
                   FROM purchase_order_line l
                  WHERE l.purchase_order_id = po.id AND l.unit_price IS NULL)) AS unpriced
           FROM purchase_order po
          WHERE po.status = ANY (ARRAY['CONFIRMED'::text, 'CLOSED'::text])
        )
 SELECT po.org_id,
    po.project_id,
    'BC'::text AS kind,
    po.id,
    COALESCE(po.number, po.reference) AS reference,
    po.ordered_at AS doc_date,
    po.supplier_party_id AS party_id,
    GREATEST(po.ht, ( SELECT COALESCE(sum(i.ht), 0::numeric) AS "coalesce"
           FROM invoice i
          WHERE i.bc_id = po.id)) AS committed,
    0::numeric AS cost,
    0::numeric AS paid,
    po.replaces_id AS from1,
    NULL::uuid AS from2,
    NULL::text AS nature,
    po.unpriced
   FROM orders po
UNION ALL
 SELECT f.org_id,
    f.project_id,
    'FACTURE'::text AS kind,
    f.id,
    f.reference,
    f.invoice_date AS doc_date,
    f.supplier_party_id AS party_id,
        CASE
            WHEN o.id IS NULL THEN f.ht
            ELSE 0::numeric
        END AS committed,
    f.ht AS cost,
        CASE
            WHEN b.net_to_pay > 0::numeric THEN f.ht * b.paid / b.net_to_pay
            ELSE 0::numeric
        END AS paid,
    f.bc_id AS from1,
    po.replaces_id AS from2,
    NULL::text AS nature,
    false AS unpriced
   FROM invoice f
     JOIN facture_balance b ON b.facture_id = f.id
     LEFT JOIN purchase_order po ON po.id = f.bc_id
     LEFT JOIN orders o ON o.id = f.bc_id
UNION ALL
 SELECT m.org_id,
    COALESCE(hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id), s.id) AS project_id,
    'MOVEMENT'::text AS kind,
    m.id,
    COALESCE(m.number, m.label) AS reference,
    m.movement_date AS doc_date,
    m.party_id,
    a.own AS committed,
    a.own AS cost,
    a.own AS paid,
    NULL::uuid AS from1,
    NULL::uuid AS from2,
    m.nature,
    false AS unpriced
   FROM cash_movement m
     CROSS JOIN LATERAL ( SELECT hydra_movement_own_cost(m.id, m.amount) AS own) a
     LEFT JOIN project s ON s.org_id = m.org_id AND s.kind = 'SIEGE'::text
  WHERE m.status = 'POSTED'::text AND m.movement_type = 'OUT'::text AND m.money_kind = 'REAL'::text AND m.reverses_id IS NULL AND a.own > 0::numeric AND (COALESCE(m.nature, ''::text) <> ALL (ARRAY['ALIM_CAISSE'::text, 'ECART_CAISSE'::text])) AND NOT (EXISTS ( SELECT 1
           FROM sub_contract c
          WHERE c.org_id = m.org_id AND c.party_id = m.party_id AND c.project_id = m.project_id AND c.archived_at IS NULL)) AND NOT (EXISTS ( SELECT 1
           FROM cash_movement r
          WHERE r.reverses_id = m.id AND r.status = 'POSTED'::text)) AND NOT (EXISTS ( SELECT 1
           FROM money_given_back b
          WHERE b.id = m.id));

-- The view of sub_handed: an exit that gives a surplus back to the supplier is not material handed to somebody.
create or replace view sub_handed with (security_invoker = true) as
 SELECT m.org_id,
    m.project_id,
        CASE
            WHEN m.move_type = ANY (ARRAY['OUT'::text, 'DIRECT_USE'::text]) THEN m.party_id
            WHEN t.type = 'HOLDER'::text THEN t.party_id
            ELSE f.party_id
        END AS party_id,
    m.id AS move_id,
    m.item_id,
    m.move_date,
    m.created_at,
        CASE
            WHEN f.type = 'HOLDER'::text AND (m.move_type = ANY (ARRAY['OUT'::text, 'DIRECT_USE'::text])) THEN 'OWED'::text
            WHEN f.type = 'HOLDER'::text AND t.type <> 'HOLDER'::text THEN 'RETURNED'::text
            ELSE 'GIVEN'::text
        END AS kind
   FROM stock_move m
     LEFT JOIN stock_location f ON f.id = m.from_location_id
     LEFT JOIN stock_location t ON t.id = m.to_location_id
  WHERE m.reverses_id IS NULL AND NOT (EXISTS ( SELECT 1
           FROM stock_move r
          WHERE r.reverses_id = m.id)) AND ((m.move_type = ANY (ARRAY['OUT'::text, 'DIRECT_USE'::text])) AND m.party_id IS NOT NULL AND m.bl_line_id IS NULL OR (m.move_type = ANY (ARRAY['IN'::text, 'TRANSFER'::text])) AND (t.type = 'HOLDER'::text OR f.type = 'HOLDER'::text));
