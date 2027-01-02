-- T457 (ROAD-16): the cost of a paper needs what was paid on it, never what is left. facture_balance also asks the rest of every subcontract: minutes with a bad plan in a
-- large company (found by SpeedTest on GitHub). Same numbers: net_to_pay and paid are the same columns in both views.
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
            f.credit_of,
            round(COALESCE(f.amount_ht, (f.amount_ttc - f.amount_tva), ( SELECT NULLIF(sum(l.line_ht), (0)::numeric) AS "nullif"
                   FROM facture_line l
                  WHERE (l.facture_id = f.id)), f.amount_ttc, (0)::numeric), 3) AS ht
           FROM facture f
          WHERE ((f.status = 'VALIDATED'::text) AND (NOT ((f.bc_id IS NULL) AND (f.bl_id IS NULL) AND (NOT f.sub_other) AND (EXISTS ( SELECT 1
                   FROM sub_contract c
                  WHERE ((c.org_id = f.org_id) AND (c.party_id = f.supplier_party_id) AND (c.project_id = f.project_id) AND (c.archived_at IS NULL)))))))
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
            COALESCE(( SELECT sum(((l.qty_ordered + hydra_line_surplus(l.id, 'KEEP'::text)) * l.unit_price)) AS sum
                   FROM purchase_order_line l
                  WHERE (l.purchase_order_id = po.id)), (0)::numeric) AS ht,
            (EXISTS ( SELECT 1
                   FROM purchase_order_line l
                  WHERE ((l.purchase_order_id = po.id) AND (l.unit_price IS NULL)))) AS unpriced
           FROM purchase_order po
          WHERE (po.status = ANY (ARRAY['CONFIRMED'::text, 'CLOSED'::text]))
        )
 SELECT po.org_id,
    po.project_id,
    'BC'::text AS kind,
    po.id,
    COALESCE(po.number, po.reference) AS reference,
    po.ordered_at AS doc_date,
    po.supplier_party_id AS party_id,
    GREATEST(po.ht, ( SELECT COALESCE(sum(i.ht), (0)::numeric) AS "coalesce"
           FROM invoice i
          WHERE (i.bc_id = po.id))) AS committed,
    (0)::numeric AS cost,
    (0)::numeric AS paid,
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
            WHEN (o.id IS NULL) THEN f.ht
            ELSE (0)::numeric
        END AS committed,
    f.ht AS cost,
        CASE
            WHEN (f.credit_of IS NOT NULL) THEN COALESCE(( SELECT ((f.ht * g.paid) / g.net_to_pay)
               FROM facture_paid g
              WHERE ((g.facture_id = f.credit_of) AND (g.net_to_pay > (0)::numeric))), (0)::numeric)
            WHEN (b.net_to_pay > (0)::numeric) THEN ((f.ht * b.paid) / b.net_to_pay)
            ELSE (0)::numeric
        END AS paid,
    f.bc_id AS from1,
    po.replaces_id AS from2,
    NULL::text AS nature,
    false AS unpriced
   FROM (((invoice f
     JOIN facture_paid b ON ((b.facture_id = f.id)))
     LEFT JOIN purchase_order po ON ((po.id = f.bc_id)))
     LEFT JOIN orders o ON ((o.id = f.bc_id)))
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
   FROM ((cash_movement m
     CROSS JOIN LATERAL ( SELECT hydra_movement_own_cost(m.id, m.amount) AS own) a)
     LEFT JOIN project s ON (((s.org_id = m.org_id) AND (s.kind = 'SIEGE'::text))))
  WHERE ((m.status = 'POSTED'::text) AND (m.movement_type = 'OUT'::text) AND (m.money_kind = 'REAL'::text) AND (m.reverses_id IS NULL) AND (a.own > (0)::numeric) AND (COALESCE(m.nature, ''::text) <> ALL (ARRAY['ALIM_CAISSE'::text, 'ECART_CAISSE'::text])) AND (NOT (EXISTS ( SELECT 1
           FROM sub_contract c
          WHERE ((c.org_id = m.org_id) AND (c.party_id = m.party_id) AND (c.project_id = m.project_id) AND (c.archived_at IS NULL))))) AND (NOT (EXISTS ( SELECT 1
           FROM cash_movement r
          WHERE ((r.reverses_id = m.id) AND (r.status = 'POSTED'::text))))) AND (NOT (EXISTS ( SELECT 1
           FROM money_given_back b
          WHERE (b.id = m.id)))));
