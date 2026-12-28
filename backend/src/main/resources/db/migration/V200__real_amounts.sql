-- V200 — D354 (docs/modules/purchase/README.md, docs/modules/tresorerie.md): an approval looks at the real amount.

-- 1. What an order really costs: the ordered price, or the higher one known since from its delivery or its validated invoice. A line without any price counts 0.
create or replace function hydra_order_amount(p_order uuid) returns numeric
  language sql stable as $$
  select round(greatest(
    coalesce((select sum(greatest(l.qty_ordered * greatest(coalesce(l.unit_price, 0), coalesce(d.price, 0), coalesce(v.price, 0)), coalesce(v.amount, 0)))
                from purchase_order_line l
                left join lateral (select max(x.unit_price) as price from bon_livraison_line x join bon_livraison b on b.id = x.bon_livraison_id and b.status = 'POSTED'
                                    where x.bc_line_id = l.id) d on true
                left join lateral (select max(coalesce(x.unit_price, x.line_ht / nullif(x.qty, 0))) as price, sum(coalesce(x.line_ht, x.qty * x.unit_price)) as amount
                                     from facture_line x join facture f on f.id = x.facture_id and f.status = 'VALIDATED'
                                    where x.bc_line_id = l.id or x.bc_line_id is null and x.bl_line_id in (select y.id from bon_livraison_line y where y.bc_line_id = l.id)) v on true
               where l.purchase_order_id = p_order), 0),
    coalesce((select sum(coalesce(f.amount_ht, f.amount_ttc - f.amount_tva)) from facture f where f.bc_id = p_order and f.status = 'VALIDATED'), 0)), 3)
$$;
comment on function hydra_order_amount(uuid) is 'The real amount of an order (HT): ordered, or more when its delivery or its invoice says so (D354).';
grant execute on function hydra_order_amount(uuid) to hydra_app;

-- What the approver reads beside an order: it waits without a price, or its price is a new one.
create or replace function hydra_order_price_word(p_instance uuid) returns text
  language sql stable as $$
  select case when o.status in ('CONFIRMED', 'CLOSED') and i.status = 'RUNNING' then 'nouveau prix'
              when i.asked_amount is null and exists (select 1 from purchase_order_line l where l.purchase_order_id = o.id and l.unit_price is null) then 'sans prix' end
    from process_instance i join purchase_order o on o.id = i.subject_id where i.id = p_instance and i.subject_type = 'PURCHASE_ORDER'
$$;
grant execute on function hydra_order_price_word(uuid) to hydra_app;

comment on column process_instance.asked_amount is 'A payment: the amount approved, it does not leave with another one. An order: the amount approved, a higher one is asked again; null = its price was not known.';

-- 2. Money sent to the account of a partner or of a linked company: above this total of 30 days, the gérant posts it.
alter table company_profile add column if not exists partner_transfer_limit numeric(18,3) not null default 5000 check (partner_transfer_limit >= 0);
comment on column company_profile.partner_transfer_limit is 'Above this total of 30 days to one current account, only the gérant sends the money (D354).';

-- The transfer goes above the limit: this one, and all those to the same account since 30 days or to come. False for a bank or a box.
create or replace function hydra_partner_above(p_org uuid, p_to uuid, p_amount numeric) returns boolean
  language sql stable as $$
  select exists (select 1 from cash_pot c where c.id = p_to and c.org_id = p_org and c.type = 'CURRENT')
     and p_amount + (select coalesce(sum(m.amount), 0) from cash_movement m
                      where m.org_id = p_org and m.to_pot_id = p_to and m.movement_type = 'TRANSFER' and m.status in ('POSTED', 'IN_TRANSIT') and m.movement_date >= current_date - 30
                        and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED'))
         > coalesce((select cp.partner_transfer_limit from company_profile cp where cp.org_id = p_org), 5000)
$$;
grant execute on function hydra_partner_above(uuid, uuid, numeric) to hydra_app;
