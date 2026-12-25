-- T168 (docs/modules/field/feuille-du-jour.md FJ17, docs/modules/subcontract/qui-apporte-quoi.md QA-8 to QA-11): ours, lent to a subcontractor.
-- contract_id of a line says « these are HIS people » (FJ14). Lent says « ours, working for him »: its own column, never both.
alter table site_day_line add column lent_contract_id uuid references sub_contract (id);
alter table site_day_line add constraint chk_site_day_line_lent check (lent_contract_id is null or contract_id is null);
create index ix_site_day_line_lent on site_day_line (org_id, lent_contract_id) where lent_contract_id is not null;

-- The deduction keeps its own copy of what the sheet said: a sheet changed later never changes money already on an account (QA-10).
alter table sub_charge add column lent_ref uuid,
                       add column lent_day date,
                       add column lent_name text check (length(lent_name) <= 80),
                       add column lent_author uuid references app_user (id),
                       add column quantity numeric(18, 4) check (quantity > 0),
                       add column unit text check (unit in ('h', 'L'));
alter table sub_charge drop constraint sub_charge_source_check;
alter table sub_charge drop constraint chk_sub_charge_source;
alter table sub_charge add constraint sub_charge_source_check check (source in ('STOCK', 'PAYMENT', 'LENT'));
-- Lent and given free, or not decided yet, may have no price; a deduction always has one.
alter table sub_charge add constraint chk_sub_charge_source check (
     (source = 'STOCK' and stock_move_id is not null and movement_id is null and lent_ref is null and unit_price is not null)
  or (source = 'PAYMENT' and movement_id is not null and stock_move_id is null and lent_ref is null and unit_price is null)
  or (source = 'LENT' and lent_ref is not null and lent_day is not null and lent_name is not null and quantity is not null and unit is not null
      and stock_move_id is null and movement_id is null and (unit_price is not null or decision <> 'DEDUCT')));
create unique index uq_sub_charge_lent on sub_charge (org_id, lent_ref) where lent_ref is not null and archived_at is null;

-- What the sheets of the day say was lent: one row per day, contract, person or machine, and thing (hours, litres). ref never changes when the sheet is written again.
create view sub_lent with (security_invoker = true) as
select l.org_id, l.lent_contract_id as contract_id, md5(concat_ws('|', d.id, l.lent_contract_id, r.id, v.unit))::uuid as ref,
       d.id as day_id, d.project_id, d.day, d.created_by, d.created_at, r.id as resource_id, r.kind, r.name, r.supplier_id, v.unit, sum(v.quantity) as quantity
  from site_day_line l
  join site_day d on d.id = l.day_id
  join site_resource r on r.id = l.resource_id
 cross join lateral (values ('h', l.quantity * l.hours), ('L', l.fuel_litres)) v (unit, quantity)
 where l.lent_contract_id is not null and v.quantity > 0
 group by l.org_id, l.lent_contract_id, d.id, r.id, v.unit;
grant select on sub_lent to hydra_app;

-- Lent and not on his account yet, outside the starting position (SD3).
create view sub_lent_open with (security_invoker = true) as
select s.* from sub_lent s
 where not hydra_sub_covered(s.contract_id, s.day, s.created_at)
   and not exists (select 1 from sub_charge c where c.org_id = s.org_id and c.lent_ref = s.ref and c.archived_at is null);
grant select on sub_lent_open to hydra_app;

-- The view of V115 and the function of V158, with the third source.
create or replace view sub_cost with (security_invoker = true) as
select w.org_id, w.project_id, w.contract_id, w.party_id, w.reference || ' — attachement ' || w.number as reference, w.doc_date, w.article_id, false as taken_off,
       case when w.price_basis = 'HT' then w.amount else round(w.amount / (1 + w.vat / 100), 3) end as ht,
       case when w.price_basis = 'HT' then w.amount * (1 + w.vat / 100) else w.amount end as ttc
  from (select c.org_id, c.project_id, c.id as contract_id, c.party_id, c.reference, a.number, a.period_end as doc_date, l.article_id, c.price_basis,
               hydra_sub_vat(c.id, c.vat_rate, a.period_end) as vat,
               -- the cumul is rounded, as in the account: the parts always add up to it
               round(sum(al.quantity) over cumul * l.unit_price, 3) - round((sum(al.quantity) over cumul - al.quantity) * l.unit_price, 3) as amount
          from sub_contract c
          join sub_attachment a on a.org_id = c.org_id and a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null
          join sub_attachment_line al on al.org_id = c.org_id and al.attachment_id = a.id
          join sub_contract_line l on l.id = al.contract_line_id
         where c.archived_at is null
        window cumul as (partition by c.org_id, c.project_id, al.contract_line_id order by a.number)) w
 where w.amount <> 0
union all
select c.org_id, c.project_id, c.id, c.party_id, c.reference || case x.source when 'STOCK' then ' — fourniture déduite' when 'LENT' then ' — prêt déduit' else ' — paiement déduit' end,
       coalesce(sm.move_date, m.movement_date, x.lent_day), null, true, -v.amount, -v.amount
  from sub_contract c
  join sub_charge x on x.org_id = c.org_id and x.contract_id = c.id and x.archived_at is null and x.decision = 'DEDUCT'
  left join stock_move sm on sm.id = x.stock_move_id
  left join cash_movement m on m.id = x.movement_id
 cross join lateral (select case x.source when 'STOCK' then round(sm.qty * x.unit_price, 3) when 'LENT' then round(x.quantity * x.unit_price, 3) else m.amount end as amount) v
 where c.archived_at is null and v.amount <> 0
   and (x.source in ('STOCK', 'LENT') or (m.status = 'POSTED' and m.reverses_id is null
                               and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')))
union all
select c.org_id, c.project_id, c.id, c.party_id, c.reference || ' — déduit avant HYDRA', a.period_end, null, true,
       -(a.opening_supplied + a.opening_paid_for), -(a.opening_supplied + a.opening_paid_for)
  from sub_contract c
  join sub_attachment a on a.org_id = c.org_id and a.contract_id = c.id and a.opening and a.status = 'VALIDATED' and a.archived_at is null
 where c.archived_at is null and a.opening_supplied + a.opening_paid_for > 0;

create or replace function hydra_sub_left(p_contract uuid, p_except uuid) returns numeric language sql stable as $$
  select w.ttc - w.kept
         - coalesce((select sum(case x.source when 'STOCK' then round(sm.qty * x.unit_price, 3) when 'LENT' then round(x.quantity * x.unit_price, 3) else m.amount end)
                       from sub_charge x left join stock_move sm on sm.id = x.stock_move_id left join cash_movement m on m.id = x.movement_id
                      where x.contract_id = c.id and x.archived_at is null and x.decision = 'DEDUCT'
                        and (x.source in ('STOCK', 'LENT') or (m.status = 'POSTED' and m.reverses_id is null
                                                    and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')))), 0)
         - coalesce((select sum(a.opening_paid + a.opening_supplied + a.opening_paid_for) from sub_attachment a
                      where a.contract_id = c.id and a.opening and a.archived_at is null), 0)
         - coalesce((select sum(hydra_sub_counted(m.id, m.amount)) from cash_movement m
                      where m.org_id = c.org_id and m.party_id = c.party_id and m.project_id = c.project_id and m.movement_type = 'OUT'
                        and m.id is distinct from p_except
                        and (m.status = 'POSTED' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                               and not hydra_sub_covered(c.id, m.movement_date, coalesce(m.posted_at, m.created_at))
                             or m.status = 'DRAFT' and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))), 0)
         + case when c.advance_way = 'ONCE' then 0 else coalesce((select v.open from hydra_sub_advance(c.id, p_except) v where v.number is null), 0) end
    from sub_contract c cross join lateral hydra_sub_work(c.id, null) w where c.id = p_contract
$$;
