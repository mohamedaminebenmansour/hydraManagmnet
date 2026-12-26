-- T211: a company made by big_company.sql, as if it had worked. In a copy every invoice is a draft, no payment has a nature and no receipt a chantier: the costs are then nearly free to count.
-- 200 suppliers, invoices with and without an order (5 % of the subcontractors), 10 % drafts; payments that settle a whole invoice, a part of it, or nothing; two accounts. Invented data only.
create or replace function lived(org uuid) returns void language plpgsql as $$
declare supplier uuid[]; site uuid[]; orders uuid[]; contract record; pots uuid[]; person uuid;
begin
  perform set_config('session_replication_role', 'replica', true);
  select array_agg(id order by id) into site from project where org_id = org and kind = 'CHANTIER';
  select array_agg(id order by type, id) into pots from cash_pot where org_id = org and type in ('BANK', 'PROJECT');
  select id into person from app_user where org_id = org and is_owner;
  with s as (insert into party (org_id, type, name, name_key, is_supplier) select org, 'SUPPLIER', 'FOURNISSEUR ' || k, 'fournisseur ' || k, true from generate_series(1, 200) k returning id)
  select array_agg(id order by id) into supplier from s;

  update purchase_order_line l set unit_price = 40 + abs(hashtext(l.id::text)) % 400 where l.org_id = org;
  update purchase_order o set status = 'CONFIRMED', project_id = site[1 + x.k % cardinality(site)], supplier_party_id = supplier[1 + x.k % 200]
    from (select id, row_number() over (order by id) as k from purchase_order where org_id = org) x where x.id = o.id and x.k % 10 > 0;
  select array_agg(id order by id) into orders from purchase_order where org_id = org and status = 'CONFIRMED';

  update facture f set project_id = coalesce(o.project_id, site[1 + x.k % cardinality(site)]), supplier_party_id = coalesce(o.supplier_party_id, supplier[1 + x.k % 200]), bc_id = o.id,
         status = case when x.k % 10 = 0 then 'DRAFT' else 'VALIDATED' end, amount_ht = 100 + x.k % 900, amount_tva = round((100 + x.k % 900) * 0.19, 3), amount_ttc = round((100 + x.k % 900) * 1.19, 3),
         due_date = f.invoice_date + 30
    from (select id, row_number() over (order by id) as k from facture where org_id = org) x left join purchase_order o on x.k % 3 = 0 and o.id = orders[1 + x.k % cardinality(orders)]
   where x.id = f.id;
  -- What the subcontractors send: joined to their contract, without an order.
  update facture f set project_id = c.project_id, supplier_party_id = c.party_id, sub_contract_id = c.id, bc_id = null
    from (select id, row_number() over (order by id) as k from facture where org_id = org) x, (select id, project_id, party_id, row_number() over (order by id) as k, count(*) over () as n from sub_contract where org_id = org) c
   where x.id = f.id and x.k % 20 = 1 and c.k = 1 + (x.k / 20) % c.n;

  -- A third of the payments names no invoice.
  delete from payment_withholding w using cash_movement m where m.id = w.movement_id and m.org_id = org and abs(hashtext(m.id::text)) % 3 = 0;
  delete from payment_allocation a using cash_movement m where m.id = a.movement_id and m.org_id = org and abs(hashtext(m.id::text)) % 3 = 0;
  update payment_withholding w set base = f.amount_ttc, settled = f.amount_ttc, rate = 1, amount = round(f.amount_ttc / 100, 3), expected = round(f.amount_ttc / 100, 3)
    from payment_allocation a join facture f on f.id = a.facture_id where a.movement_id = w.movement_id and w.org_id = org;
  update payment_allocation a set amount = case when abs(hashtext(a.id::text)) % 4 = 0 then round(f.amount_ttc / 2, 3) else f.amount_ttc - coalesce((select w.amount from payment_withholding w where w.movement_id = a.movement_id), 0) end
    from facture f where f.id = a.facture_id and a.org_id = org;
  update cash_movement m set amount = coalesce(x.paid, 50 + x.k % 700), project_id = coalesce(x.project_id, site[1 + x.k % cardinality(site)]), party_id = coalesce(x.supplier_party_id, supplier[1 + x.k % 200]),
         nature = (array['MATERIEL', 'TRANSPORT', 'CARBURANT', 'LOCATION', 'MAIN_OEUVRE', 'DIVERS'])[1 + x.k % 6], from_pot_id = pots[1 + x.k % cardinality(pots)]
    from (select p.id, a.amount as paid, f.project_id, f.supplier_party_id, row_number() over (order by p.id) as k
            from cash_movement p left join payment_allocation a on a.movement_id = p.id left join facture f on f.id = a.facture_id where p.org_id = org and p.movement_type = 'OUT') x where x.id = m.id;
  update cash_movement m set amount = 1500 + x.k % 5000, project_id = site[1 + x.k % cardinality(site)], to_pot_id = pots[1 + x.k % cardinality(pots)]
    from (select id, row_number() over (order by id) as k from cash_movement where org_id = org and movement_type = 'IN') x where x.id = m.id;
  perform set_config('session_replication_role', 'origin', true);
end $$;
