-- T174: « À payer », « Accueil », « Tiers » and « Prévision » took more than 50 seconds with 200 contracts and 2 000 invoices: the account of a contract was calculated
-- again for each of its invoices, several times. Same rule (FS2, FS6, V148), calculated once per contract. No figure changes.

-- The work done up to each of these situations (null: up to today), with its tax and its retention: the one calculation, for one situation or for all of them.
create or replace function hydra_sub_works(p_contract uuid, p_numbers integer[]) returns table (upto integer, ttc numeric, kept numeric)
language sql stable cost 5000 rows 10 set search_path = public as $$
  with c as (select * from sub_contract where id = p_contract),
  n as (select distinct coalesce(x, 2147483647) as number from unnest(p_numbers) x),
  line as (
    select n.number, l.id, l.unit_price, a.period_end, al.quantity from n
      join sub_attachment a on a.contract_id = p_contract and a.status = 'VALIDATED' and a.archived_at is null and a.number <= n.number
      join sub_attachment_line al on al.attachment_id = a.id join sub_contract_line l on l.id = al.contract_line_id),
  w as (select x.number, sum(x.amount) as works from (select number, round(sum(quantity) * unit_price, 3) as amount from line group by number, id, unit_price) x group by x.number),
  step as (
    select u.valid_from, r.rate - lag(r.rate, 1, c.vat_rate) over (order by u.valid_from, r.created_at) as more
      from c join tax_rate_use u on u.contract_id = c.id join tax_rate r on r.id = u.tax_rate_id and r.cancelled_at is null and r.kind = 'VAT'
     where c.price_basis = 'HT'),
  later as (
    select n.number, sum(round(coalesce((select sum(y.amount) from (select round(sum(quantity) * unit_price, 3) as amount from line
                                                                    where line.number = n.number and period_end >= s.valid_from group by id, unit_price) y), 0) * s.more / 100, 3)) as vat
      from n cross join step s group by n.number),
  t as (select n.number, coalesce(w.works, 0) + case when c.price_basis = 'HT' then round(round(coalesce(w.works, 0) * c.vat_rate / 100, 6), 3) + coalesce(later.vat, 0) else 0 end as ttc
          from c cross join n left join w on w.number = n.number left join later on later.number = n.number)
  select nullif(t.number, 2147483647), t.ttc, case when c.received_on is not null then 0 else round(round(t.ttc * c.retention_rate / 100, 6), 3) end from c, t
$$;

create or replace function hydra_sub_work(p_contract uuid, p_upto integer, out ttc numeric, out kept numeric) language sql stable as $$
  select w.ttc, w.kept from hydra_sub_works(p_contract, array[p_upto]) w
$$;

-- What is left on each invoice of a contract. p_except: a payment being written, not counted. The search_path keeps it a function of its own: once per contract, never per row.
create or replace function hydra_sub_lefts(p_contract uuid, p_except uuid) returns table (facture_id uuid, left_to_pay numeric)
language sql stable cost 50000 rows 10 set search_path = public as $$
  with f as (select x.id, x.amount_ttc - x.withheld_amount as net from facture x where x.sub_contract_id = p_contract),
  s as (select l.facture_id, a.number from f join facture_situation l on l.facture_id = f.id
          join sub_attachment a on a.id = l.attachment_id and a.archived_at is null and a.status = 'VALIDATED'),
  o as materialized (select greatest(hydra_sub_left(p_contract, p_except), 0) as owed),
  w as materialized (select x.upto, x.ttc - x.kept as payable from o cross join lateral hydra_sub_works(p_contract,
                       (select array_agg(n.number) || null::integer from (select number from s union select number - 1 from s) n)) x where o.owed > 0),
  part as (select s.facture_id, greatest(u.payable - b.payable, 0) as due, t.payable - u.payable as newer, o.owed
             from s cross join o join w t on t.upto is null join w u on u.upto = s.number join w b on b.upto = s.number - 1),
  sums as (select p.facture_id, sum(p.due) as due, sum(greatest(least(p.due, p.owed - p.newer), 0)) as owed from part p group by p.facture_id)
  select f.id, greatest(least(coalesce(m.owed, 0), f.net - (coalesce(m.due, 0) - coalesce(m.owed, 0))), 0) from f left join sums m on m.facture_id = f.id
$$;

create or replace function hydra_sub_invoice_left(p_facture uuid, p_except uuid) returns numeric language sql stable as $$
  select x.left_to_pay from facture f cross join lateral hydra_sub_lefts(f.sub_contract_id, p_except) x where f.id = p_facture and x.facture_id = p_facture
$$;
grant execute on function hydra_sub_works(uuid, integer[]), hydra_sub_work(uuid, integer), hydra_sub_lefts(uuid, uuid), hydra_sub_invoice_left(uuid, uuid) to hydra_app;

create or replace view facture_balance with (security_invoker = true) as
select f.org_id, f.id as facture_id,
       f.amount_ttc - f.withheld_amount as net_to_pay,
       s.paid + t.paid as paid, s.in_progress + t.in_progress as in_progress,
       case when f.sub_contract_id is not null then o.left_to_pay
            else f.amount_ttc - f.withheld_amount - s.paid - s.in_progress - t.paid - t.in_progress end as left_to_pay,
       t.paid + t.in_progress as tax_withheld
  from facture f
  left join (select c.id as contract_id, x.facture_id, x.left_to_pay from sub_contract c cross join lateral hydra_sub_lefts(c.id, null) x) o
    on o.contract_id = f.sub_contract_id and o.facture_id = f.id
  cross join lateral (
    select coalesce(sum(a.amount) filter (where a.state = 'PAID'), 0) as paid,
           coalesce(sum(a.amount) filter (where a.state = 'IN_PROGRESS'), 0) as in_progress
      from payment_allocation_state a where a.facture_id = f.id) s
  cross join lateral (
    select coalesce(sum(w.amount) filter (where w.state = 'PAID'), 0) as paid,
           coalesce(sum(w.amount) filter (where w.state = 'IN_PROGRESS'), 0) as in_progress
      from payment_withholding_state w where w.facture_id = f.id) t;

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
    select hydra_sub_left(c.id, null)
           - coalesce((select sum(l.left_to_pay) from hydra_sub_lefts(c.id, null) l join facture f on f.id = l.facture_id and f.status = 'VALIDATED'), 0)
           - coalesce((select sum(greatest(b.left_to_pay, 0)) from facture f join facture_balance b on b.facture_id = f.id
                        where f.org_id = c.org_id and f.status = 'VALIDATED' and f.sub_contract_id is null and not f.sub_other and f.bc_id is null and f.bl_id is null
                          and f.supplier_party_id = c.party_id and f.project_id = c.project_id), 0) as left_to_pay offset 0) x
 where c.archived_at is null and w.last_on is not null and x.left_to_pay > 0;
