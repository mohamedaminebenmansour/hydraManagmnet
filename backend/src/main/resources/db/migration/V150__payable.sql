-- T149 (D275, MP-05): what the company owes, one row per document, one view for « À payer », « Tiers », « Prévision » and « Accueil ».
--   INVOICE      a validated invoice with something left (facture_balance).
--   SUBCONTRACT  validated work of a subcontractor whose invoice has not come: his account, less what his invoices already say. An invoice nobody has joined yet
--                (T155) is taken off too: the same debt is never there twice, whatever is still to be answered.
create or replace view payable with (security_invoker = true) as
select f.org_id, 'INVOICE'::text as kind, f.id, f.project_id, f.supplier_party_id as party_id, f.reference, f.invoice_date as doc_date, f.due_date,
       b.net_to_pay, b.paid, b.in_progress, b.left_to_pay
  from facture f join facture_balance b on b.facture_id = f.id
 where f.status = 'VALIDATED' and b.left_to_pay > 0
union all
select c.org_id, 'SUBCONTRACT', c.id, c.project_id, c.party_id, c.reference, w.last_on, null::date, null::numeric, null::numeric, null::numeric, x.left_to_pay
  from sub_contract c
  cross join lateral (select max(a.period_end) as last_on from sub_attachment a where a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null) w
  cross join lateral (
    select hydra_sub_left(c.id, null) - coalesce((
             select sum(greatest(b.left_to_pay, 0)) from facture f join facture_balance b on b.facture_id = f.id
              where f.org_id = c.org_id and f.status = 'VALIDATED'
                and (f.sub_contract_id = c.id
                     or f.sub_contract_id is null and not f.sub_other and f.bc_id is null and f.bl_id is null and f.supplier_party_id = c.party_id and f.project_id = c.project_id)), 0)
             as left_to_pay) x
 where c.archived_at is null and w.last_on is not null and x.left_to_pay > 0;
grant select on payable to hydra_app;
