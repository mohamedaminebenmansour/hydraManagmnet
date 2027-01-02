-- T439 (ROAD-15 step 19): in a company with 100 000 records « À payer », « Tiers » and the dashboard needed 4 to 7 seconds. « payable » calculated the same rest of each contract three times.
-- The rule does not move: same views, same columns, same figures (docs/modules/subcontract). Each rest is now calculated once and read by the three parts.

-- hydra_sub_lefts, when the rest of the contract is already known.
create function hydra_sub_lefts_of(p_contract uuid, p_left numeric) returns table (facture_id uuid, left_to_pay numeric)
language sql stable cost 50000 rows 10 set search_path = public as $$
  with f as (select x.id, x.amount_ttc - x.withheld_amount as net from facture x where x.sub_contract_id = p_contract),
  s as (select l.facture_id, a.number from f join facture_situation l on l.facture_id = f.id
          join sub_attachment a on a.id = l.attachment_id and a.archived_at is null and a.status = 'VALIDATED'),
  o as materialized (select greatest(p_left, 0) as owed),
  w as materialized (select x.upto, x.ttc - x.kept as payable from o cross join lateral hydra_sub_works(p_contract,
                       (select array_agg(n.number) || null::integer from (select number from s union select number - 1 from s) n)) x where o.owed > 0),
  part as (select s.facture_id, greatest(u.payable - b.payable, 0) as due, t.payable - u.payable as newer, o.owed
             from s cross join o join w t on t.upto is null join w u on u.upto = s.number join w b on b.upto = s.number - 1),
  sums as (select p.facture_id, sum(p.due) as due, sum(greatest(least(p.due, p.owed - p.newer), 0)) as owed from part p group by p.facture_id)
  select f.id, greatest(least(coalesce(m.owed, 0), f.net - (coalesce(m.due, 0) - coalesce(m.owed, 0))), 0) from f left join sums m on m.facture_id = f.id
$$;
create or replace function hydra_sub_lefts(p_contract uuid, p_except uuid) returns table (facture_id uuid, left_to_pay numeric)
language sql stable cost 50000 rows 10 set search_path = public as $$
  select x.facture_id, x.left_to_pay from hydra_sub_lefts_of(p_contract, hydra_sub_left(p_contract, p_except)) x
$$;
grant execute on function hydra_sub_lefts_of(uuid, numeric) to hydra_app;

-- What was paid on an invoice, without asking what is left on its contract.
create view facture_paid with (security_invoker = true) as
select f.org_id, f.id as facture_id, f.amount_ttc - f.withheld_amount as net_to_pay,
       s.paid + t.paid as paid, s.in_progress + t.in_progress as in_progress, t.paid + t.in_progress as tax_withheld
  from facture f
  cross join lateral (
    select coalesce(sum(a.amount) filter (where a.state = 'PAID'), 0) as paid, coalesce(sum(a.amount) filter (where a.state = 'IN_PROGRESS'), 0) as in_progress
      from payment_allocation_state a where a.facture_id = f.id) s
  cross join lateral (
    select coalesce(sum(w.amount) filter (where w.state = 'PAID'), 0) as paid, coalesce(sum(w.amount) filter (where w.state = 'IN_PROGRESS'), 0) as in_progress
      from payment_withholding_state w where w.facture_id = f.id) t;
grant select on facture_paid to hydra_app;

-- The invoices without a contract, then contract by contract: its rest once, his invoices, and the work whose invoice has not come. The company is asked on the contract, so the others are not read.
create or replace view payable with (security_invoker = true) as
select f.org_id, 'INVOICE'::text as kind, f.id, f.project_id, f.supplier_party_id as party_id, f.reference, f.invoice_date as doc_date, f.due_date,
       b.net_to_pay, b.paid, b.in_progress, b.net_to_pay - b.paid - b.in_progress as left_to_pay
  from facture f join facture_paid b on b.facture_id = f.id
 where f.status = 'VALIDATED' and f.sub_contract_id is null and b.net_to_pay - b.paid - b.in_progress > 0
union all
select c.org_id, case when r.facture_id is null then 'SUBCONTRACT' else 'INVOICE' end, coalesce(r.facture_id, c.id), case when r.facture_id is null then c.project_id else f.project_id end,
       case when r.facture_id is null then c.party_id else f.supplier_party_id end, case when r.facture_id is null then c.reference else f.reference end,
       case when r.facture_id is null then w.last_on else f.invoice_date end, f.due_date, b.net_to_pay, b.paid, b.in_progress, r.left_to_pay
  from sub_contract c
  cross join lateral (select max(a.period_end) as last_on from sub_attachment a where a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null) w
  cross join lateral (select hydra_sub_left(c.id, null) as owed offset 0) o
  cross join lateral (
    with his as materialized (select x.facture_id, x.left_to_pay from hydra_sub_lefts_of(c.id, o.owed) x join facture i on i.id = x.facture_id and i.status = 'VALIDATED')
    select his.facture_id, his.left_to_pay from his
    union all
    select null, o.owed - coalesce((select sum(his.left_to_pay) from his), 0)
           - coalesce((select sum(greatest(p.net_to_pay - p.paid - p.in_progress, 0)) from facture i join facture_paid p on p.facture_id = i.id
                        where i.org_id = c.org_id and i.status = 'VALIDATED' and i.sub_contract_id is null and not i.sub_other and i.bc_id is null and i.bl_id is null
                          and i.supplier_party_id = c.party_id and i.project_id = c.project_id), 0)) r
  left join facture f on f.id = r.facture_id
  left join facture_paid b on b.facture_id = r.facture_id
 where r.left_to_pay > 0 and (r.facture_id is not null or c.archived_at is null and w.last_on is not null);
