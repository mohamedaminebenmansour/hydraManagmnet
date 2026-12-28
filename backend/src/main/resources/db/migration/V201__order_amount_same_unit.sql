-- V201 — D354 (docs/modules/purchase/README.md): the price of an invoice in another unit is not the price of the unit ordered.
-- Same function as V200. A roll at 200 for metres ordered at 2: its price is not multiplied by the metres; what is invoiced in money still counts.
create or replace function hydra_order_amount(p_order uuid) returns numeric
  language sql stable as $$
  select round(greatest(
    coalesce((select sum(greatest(l.qty_ordered * greatest(coalesce(l.unit_price, 0), coalesce(d.price, 0), coalesce(v.price, 0)), coalesce(v.amount, 0)))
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
