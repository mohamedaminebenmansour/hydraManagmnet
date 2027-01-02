-- V253: T451 (docs/product/CASH-FAULTS.md CF1 to CF6).
-- CF2: what a count expects is the balance less the tickets sent and not yet checked. The part is kept, so an old count still explains itself.
alter table cash_count add column waiting_amount numeric(18,3) not null default 0 check (waiting_amount >= 0);
comment on column cash_count.waiting_amount is 'T451: tickets of the holder sent and not yet checked on the day of the count; already taken off expected_amount.';
create function hydra_box_waiting(p_pot uuid) returns numeric language sql stable set search_path = public as $$
  select coalesce(sum(coalesce(m.amount, e.amount)), 0) from cash_pot p
    join site_entry e on e.org_id = p.org_id and e.author_id = p.holder_id and e.kind = 'CASH'
    left join cash_movement m on m.id = e.movement_id
   where p.id = p_pot and (e.status = 'PENDING' and e.project_id = p.project_id or e.status = 'ACCEPTED' and m.status = 'DRAFT' and m.from_pot_id = p.id)
$$;
grant execute on function hydra_box_waiting(uuid) to hydra_app;

-- CF3: a credit note names the invoice it lowers. Its own amounts are negative: the cost of the chantier goes down with them.
alter table facture add column credit_of uuid references facture(id);
alter table facture add constraint chk_facture_credit check (credit_of is null or credit_of <> id and amount_ttc < 0 and sub_contract_id is null and withheld_amount = 0);
create index ix_facture_credit_of on facture (credit_of) where credit_of is not null;
comment on column facture.credit_of is 'T451: this paper is a credit note (avoir); what is left on that invoice is lower by its amount.';

create or replace view facture_paid with (security_invoker = true) as
 SELECT f.org_id,
    f.id AS facture_id,
    (CASE WHEN f.credit_of IS NOT NULL THEN (0)::numeric ELSE f.amount_ttc - f.withheld_amount - c.amount END) AS net_to_pay,
    (s.paid + t.paid) AS paid,
    (s.in_progress + t.in_progress) AS in_progress,
    (t.paid + t.in_progress) AS tax_withheld
   FROM ((facture f
     CROSS JOIN LATERAL ( SELECT COALESCE(sum(a.amount) FILTER (WHERE (a.state = 'PAID'::text)), (0)::numeric) AS paid,
            COALESCE(sum(a.amount) FILTER (WHERE (a.state = 'IN_PROGRESS'::text)), (0)::numeric) AS in_progress
           FROM payment_allocation_state a
          WHERE (a.facture_id = f.id)) s)
     CROSS JOIN LATERAL ( SELECT COALESCE(sum(w.amount) FILTER (WHERE (w.state = 'PAID'::text)), (0)::numeric) AS paid,
            COALESCE(sum(w.amount) FILTER (WHERE (w.state = 'IN_PROGRESS'::text)), (0)::numeric) AS in_progress
           FROM payment_withholding_state w
          WHERE (w.facture_id = f.id)) t)
     CROSS JOIN LATERAL ( SELECT COALESCE(sum(- n.amount_ttc), (0)::numeric) AS amount
           FROM facture n
          WHERE ((n.credit_of = f.id) AND (n.status = 'VALIDATED'::text))) c;

create or replace view facture_balance with (security_invoker = true) as
 SELECT f.org_id,
    f.id AS facture_id,
    (CASE WHEN f.credit_of IS NOT NULL THEN (0)::numeric ELSE f.amount_ttc - f.withheld_amount - c.amount END) AS net_to_pay,
    (s.paid + t.paid) AS paid,
    (s.in_progress + t.in_progress) AS in_progress,
        CASE
            WHEN (f.sub_contract_id IS NOT NULL) THEN o.left_to_pay
            ELSE (((((CASE WHEN f.credit_of IS NOT NULL THEN (0)::numeric ELSE f.amount_ttc - f.withheld_amount - c.amount END) - s.paid) - s.in_progress) - t.paid) - t.in_progress)
        END AS left_to_pay,
    (t.paid + t.in_progress) AS tax_withheld
   FROM (((facture f
     LEFT JOIN ( SELECT c.id AS contract_id,
            x.facture_id,
            x.left_to_pay
           FROM (sub_contract c
             CROSS JOIN LATERAL hydra_sub_lefts(c.id, NULL::uuid) x(facture_id, left_to_pay))) o ON (((o.contract_id = f.sub_contract_id) AND (o.facture_id = f.id))))
     CROSS JOIN LATERAL ( SELECT COALESCE(sum(a.amount) FILTER (WHERE (a.state = 'PAID'::text)), (0)::numeric) AS paid,
            COALESCE(sum(a.amount) FILTER (WHERE (a.state = 'IN_PROGRESS'::text)), (0)::numeric) AS in_progress
           FROM payment_allocation_state a
          WHERE (a.facture_id = f.id)) s)
     CROSS JOIN LATERAL ( SELECT COALESCE(sum(w.amount) FILTER (WHERE (w.state = 'PAID'::text)), (0)::numeric) AS paid,
            COALESCE(sum(w.amount) FILTER (WHERE (w.state = 'IN_PROGRESS'::text)), (0)::numeric) AS in_progress
           FROM payment_withholding_state w
          WHERE (w.facture_id = f.id)) t)
     CROSS JOIN LATERAL ( SELECT COALESCE(sum(- n.amount_ttc), (0)::numeric) AS amount
           FROM facture n
          WHERE ((n.credit_of = f.id) AND (n.status = 'VALIDATED'::text))) c;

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
               FROM facture_balance g
              WHERE ((g.facture_id = f.credit_of) AND (g.net_to_pay > (0)::numeric))), (0)::numeric)
            WHEN (b.net_to_pay > (0)::numeric) THEN ((f.ht * b.paid) / b.net_to_pay)
            ELSE (0)::numeric
        END AS paid,
    f.bc_id AS from1,
    po.replaces_id AS from2,
    NULL::text AS nature,
    false AS unpriced
   FROM (((invoice f
     JOIN facture_balance b ON ((b.facture_id = f.id)))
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

-- CF6: why the client paid less than the décompte. Said like a step, with its day and its person; it does not change where the paper is.
alter table mkt_bill_step drop constraint mkt_bill_step_kind_check;
alter table mkt_bill_step add constraint mkt_bill_step_kind_check check (kind in ('FILED', 'RETURNED', 'ACCEPTED', 'SENT', 'SHORT'));
alter table mkt_bill_step drop constraint chk_mkt_bill_step_note;
alter table mkt_bill_step add constraint chk_mkt_bill_step_note check (kind not in ('RETURNED', 'SHORT') or length(trim(coalesce(note, ''))) >= 3);
CREATE OR REPLACE FUNCTION public.hydra_bill_waits(p_decompte uuid)
 RETURNS text
 LANGUAGE sql
 STABLE
AS $function$
  select case when d.opening or d.archived_at is not null then null
              when d.status = 'DRAFT' then case when exists (select 1 from mkt_decompte_line l where l.decompte_id = d.id and l.quantity <> 0) then 'ISSUE' end
              when d.net <= 0 or coalesce(s.kind, 'RETURNED') <> 'RETURNED' or hydra_bill_open(d.id) <= 1 then null
              when s.kind is not null then 'AGAIN'
              when exists (select 1 from mkt_decompte n join mkt_bill_step t on t.decompte_id = n.id and t.cancelled_at is null and t.kind <> 'SHORT' where n.market_id = d.market_id and n.number > d.number and n.archived_at is null) then null
              else 'FILE' end
    from mkt_decompte d
    left join lateral (select x.kind from mkt_bill_step x where x.decompte_id = d.id and x.cancelled_at is null and x.kind <> 'SHORT' order by x.created_at desc, x.id desc limit 1) s on true
   where d.id = p_decompte
$function$;
