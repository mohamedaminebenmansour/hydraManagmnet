-- V203 — T295 (docs/modules/cash/argent-rendu.md, D357): money given back is counted once, everywhere the account of a client or of a subcontractor is read.
-- No new table: the money is already in cash_movement. One view says which movements are money given back; the functions and views below read it.

-- AR1, AR2. CLIENT: we give money back to the client of a market of this chantier. SUB: a subcontractor gives money back on the chantier of his contract.
-- Never a guarantee or a loan. An invoice, an order, a nature or a cost place says that the money paid something: then it is an expense, as before.
create or replace view money_given_back with (security_invoker = true) as
select m.org_id, m.id, 'CLIENT'::text as side, m.party_id, m.project_id, m.movement_date as day, coalesce(m.posted_at, m.created_at) as known_at, m.amount, m.money_kind, m.number, m.label, m.created_at
  from cash_movement m
 where m.movement_type = 'OUT' and m.status = 'POSTED' and m.reverses_id is null and m.money_kind in ('REAL', 'ADVANCE')
   and nullif(trim(m.nature), '') is null and m.bc_id is null and m.facture_id is null and m.for_party_id is null
   and exists (select 1 from mkt_market k where k.org_id = m.org_id and k.party_id = m.party_id and k.project_id = m.project_id and k.archived_at is null)
   and not exists (select 1 from sub_contract c where c.org_id = m.org_id and c.party_id = m.party_id and c.project_id = m.project_id and c.archived_at is null)
   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
   and not exists (select 1 from payment_allocation a where a.movement_id = m.id)
   and not exists (select 1 from withholding_settlement w where w.movement_id = m.id)
   and not exists (select 1 from cost_key k where k.org_id = m.org_id and k.doc_id = m.id)
union all
select m.org_id, m.id, 'SUB', m.party_id, m.project_id, m.movement_date, coalesce(m.posted_at, m.created_at), m.amount, m.money_kind, m.number, m.label, m.created_at
  from cash_movement m
 where m.movement_type = 'IN' and m.status = 'POSTED' and m.reverses_id is null and m.money_kind in ('REAL', 'ADVANCE')
   and exists (select 1 from sub_contract c where c.org_id = m.org_id and c.party_id = m.party_id and c.project_id = m.project_id and c.archived_at is null)
   and not exists (select 1 from mkt_market k where k.org_id = m.org_id and k.party_id = m.party_id and k.project_id = m.project_id and k.archived_at is null)
   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED');
grant select on money_given_back to hydra_app;

-- What this subcontractor gave back on his contract, without what the starting position already holds (SD3).
create or replace function hydra_sub_given_back(p_contract uuid) returns numeric language sql stable as $$
  select coalesce(sum(b.amount), 0) from sub_contract c join money_given_back b on b.org_id = c.org_id and b.party_id = c.party_id and b.project_id = c.project_id and b.side = 'SUB'
   where c.id = p_contract and not hydra_sub_covered(c.id, b.day, b.known_at)
$$;
grant execute on function hydra_sub_given_back(uuid) to hydra_app;

-- AR3: an advance given back is no longer an advance to repay by his work. The text of V158, and the money given back as a minus.
create or replace function hydra_sub_advances(p_contract uuid, p_except uuid) returns table (id uuid, day date, amount numeric) language sql stable set search_path = public as $$
  select m.id, m.movement_date, hydra_sub_counted(m.id, m.amount) from sub_contract c join cash_movement m on m.org_id = c.org_id and m.party_id = c.party_id
         and m.project_id = c.project_id and m.movement_type = 'OUT' and m.money_kind = 'ADVANCE'
   where c.id = p_contract and m.id is distinct from p_except
     and (m.status = 'POSTED' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
            and not hydra_sub_covered(c.id, m.movement_date, coalesce(m.posted_at, m.created_at))
          or m.status = 'DRAFT' and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))
  union all
  select b.id, b.day, -b.amount from sub_contract c join money_given_back b on b.org_id = c.org_id and b.party_id = c.party_id and b.project_id = c.project_id
         and b.side = 'SUB' and b.money_kind = 'ADVANCE'
   where c.id = p_contract and not hydra_sub_covered(c.id, b.day, b.known_at)
$$;

-- The text of V158; what was given is never below zero when he gave back more than his advance.
create or replace function hydra_sub_advance(p_contract uuid, p_except uuid)
returns table (attachment_id uuid, number integer, period_end date, proposed numeric, said numeric, reason text, taken numeric, open numeric, given numeric)
language plpgsql stable set search_path = public as $$
#variable_conflict use_column
declare
  c sub_contract; s record; v_before numeric; v_start numeric; v_repaid numeric := 0; v_given numeric; v_rest numeric; v_rate numeric;
begin
  select * into c from sub_contract x where x.id = p_contract;
  if c.id is null or c.advance_way = 'ONCE' then return; end if;
  v_start := coalesce((select sum(a.opening_advance) from sub_attachment a where a.contract_id = c.id and a.opening and a.archived_at is null), 0);
  v_before := coalesce((select w.ttc from sub_attachment a cross join lateral hydra_sub_work(c.id, a.number) w
                         where a.contract_id = c.id and a.opening and a.archived_at is null), 0);
  for s in
    with sit as (select a.id, a.number, a.period_end from sub_attachment a
                  where a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null and not a.opening)
    select sit.*, w.ttc, k.amount as said, k.reason,
           coalesce((select sum(p.amount) from hydra_sub_advances(c.id, p_except) p where p.day <= sit.period_end), 0) as advanced
      from sit join hydra_sub_works(c.id, (select array_agg(n.number) from sit n)) w on w.upto = sit.number
      left join sub_advance_word k on k.attachment_id = sit.id
     order by sit.number
  loop
    attachment_id := s.id; number := s.number; period_end := s.period_end; said := s.said; reason := s.reason;
    given := greatest(v_start + s.advanced, 0);
    proposed := case when c.advance_way = 'SHARE' then round((s.ttc - v_before) * c.advance_share / 100, 3) else c.advance_fixed end;
    proposed := greatest(least(proposed, given - v_repaid), -v_repaid);
    taken := greatest(least(coalesce(said, proposed), given - v_repaid), -v_repaid);
    v_repaid := v_repaid + taken;
    open := given - v_repaid;
    v_before := s.ttc;
    return next;
  end loop;
  v_given := greatest(v_start + coalesce((select sum(p.amount) from hydra_sub_advances(c.id, p_except) p), 0), 0);
  select coalesce((select r.rate from tax_rate_use u join tax_rate r on r.id = u.tax_rate_id and r.cancelled_at is null and r.kind = 'VAT'
                    where u.contract_id = c.id order by u.valid_from desc, r.created_at desc limit 1), c.vat_rate) into v_rate;
  select greatest(coalesce(sum(round((l.quantity + coalesce(am.delta, 0)) * l.unit_price, 3) - round(coalesce(d.done, 0) * l.unit_price, 3)), 0), 0) into v_rest
    from sub_contract_line l
    left join lateral (select sum(x.quantity_delta) as delta from sub_amendment_line x where x.contract_line_id = l.id) am on true
    left join lateral (select sum(al.quantity) as done from sub_attachment_line al join sub_attachment a on a.id = al.attachment_id
                        where al.contract_line_id = l.id and a.status = 'VALIDATED' and a.archived_at is null) d on true
   where l.contract_id = c.id;
  if c.price_basis = 'HT' then v_rest := v_rest * (1 + v_rate / 100); end if;
  v_rest := case when c.received_on is not null then 0 else round(v_rest * (1 - c.retention_rate / 100), 3) end;
  attachment_id := null; number := null; period_end := null; proposed := null; said := null; reason := null;
  given := v_given;
  open := greatest(least(v_given - v_repaid, v_rest), 0);
  taken := v_given - open;
  return next;
end $$;

-- The text of V162, and the money given back.
create or replace function hydra_sub_left(p_contract uuid, p_except uuid) returns numeric language sql stable as $$
  select hydra_sub_due(c.id)
         - coalesce((select sum(a.opening_paid) from sub_attachment a
                      where a.contract_id = c.id and a.opening and a.archived_at is null), 0)
         - coalesce((select sum(hydra_sub_counted(m.id, m.amount)) from cash_movement m
                      where m.org_id = c.org_id and m.party_id = c.party_id and m.project_id = c.project_id and m.movement_type = 'OUT'
                        and m.id is distinct from p_except
                        and (m.status = 'POSTED' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                               and not hydra_sub_covered(c.id, m.movement_date, coalesce(m.posted_at, m.created_at))
                             or m.status = 'DRAFT' and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))), 0)
         + hydra_sub_given_back(c.id)
         + case when c.advance_way = 'ONCE' then 0 else coalesce((select v.open from hydra_sub_advance(c.id, p_except) v where v.number is null), 0) end
    from sub_contract c where c.id = p_contract
$$;

-- AR2: money given back to a client is not a cost of the chantier. The text of V148 and one condition.
create or replace view cost_document with (security_invoker = true) as
with invoice as (
  select f.*, round(coalesce(f.amount_ht, f.amount_ttc - f.amount_tva,
                    (select nullif(sum(l.line_ht), 0) from facture_line l where l.facture_id = f.id), f.amount_ttc, 0), 3) as ht
    from facture f where f.status = 'VALIDATED'
     and not (f.bc_id is null and f.bl_id is null and not f.sub_other and exists (
           select 1 from sub_contract c where c.org_id = f.org_id and c.party_id = f.supplier_party_id and c.project_id = f.project_id and c.archived_at is null))
), orders as (
  select po.*, coalesce((select sum(l.qty_ordered * l.unit_price) from purchase_order_line l where l.purchase_order_id = po.id), 0) as ht,
         exists (select 1 from purchase_order_line l where l.purchase_order_id = po.id and l.unit_price is null) as unpriced
    from purchase_order po where po.status in ('CONFIRMED', 'CLOSED')
)
select po.org_id, po.project_id, 'BC'::text as kind, po.id, coalesce(po.number, po.reference) as reference,
       po.ordered_at as doc_date, po.supplier_party_id as party_id,
       greatest(po.ht, (select coalesce(sum(i.ht), 0) from invoice i where i.bc_id = po.id)) as committed,
       0::numeric as cost, 0::numeric as paid, po.replaces_id as from1, null::uuid as from2, null::text as nature, po.unpriced
  from orders po
union all
select f.org_id, f.project_id, 'FACTURE', f.id, f.reference, f.invoice_date, f.supplier_party_id,
       case when o.id is null then f.ht else 0 end, f.ht,
       case when b.net_to_pay > 0 then f.ht * b.paid / b.net_to_pay else 0 end,
       f.bc_id, po.replaces_id, null, false
  from invoice f
  join facture_balance b on b.facture_id = f.id
  left join purchase_order po on po.id = f.bc_id
  left join orders o on o.id = f.bc_id
union all
select m.org_id, coalesce(hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id), s.id), 'MOVEMENT', m.id,
       coalesce(m.number, m.label), m.movement_date, m.party_id, a.own, a.own, a.own,
       null, null, m.nature, false
  from cash_movement m
 cross join lateral (select hydra_movement_own_cost(m.id, m.amount) as own) a
  left join project s on s.org_id = m.org_id and s.kind = 'SIEGE'
 where m.status = 'POSTED' and m.movement_type = 'OUT' and m.money_kind = 'REAL' and m.reverses_id is null
   and a.own > 0 and coalesce(m.nature, '') not in ('ALIM_CAISSE', 'ECART_CAISSE')
   and not exists (select 1 from sub_contract c where c.org_id = m.org_id and c.party_id = m.party_id and c.project_id = m.project_id and c.archived_at is null)
   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
   and not exists (select 1 from money_given_back b where b.id = m.id);

-- The text of V170, with the tax withheld counted as in V148, and less what the subcontractor gave back.
create or replace view cost_part with (security_invoker = true) as
select d.org_id, d.kind, d.id, d.reference, d.doc_date, d.party_id, d.unpriced,
       coalesce(k.project_id, d.project_id) as project_id,
       coalesce(k.place, case when d.nature is null then 'TODO'
                              when (select p.kind from project p where p.id = d.project_id) = 'SIEGE' then 'COMPANY'
                              when exists (select 1 from bordereau_version v where v.project_id = d.project_id and v.status = 'ACTIVE') then 'TODO'
                              else 'OUT' end) as place,
       k.lot, k.article_key, k.article_label, coalesce(k.nature, d.nature) as nature,
       coalesce(k.percent, 100) as percent, k.doc_id is not null and k.doc_id <> d.id as inherited,
       d.committed * coalesce(k.percent, 100) / 100 as committed,
       d.cost * coalesce(k.percent, 100) / 100 as cost,
       d.paid * coalesce(k.percent, 100) / 100 as paid
  from cost_document d
  left join lateral (select x.doc_id from cost_key x where x.org_id = d.org_id and x.doc_id in (d.id, d.from1, d.from2)
                      order by case x.doc_id when d.id then 1 when d.from1 then 2 else 3 end limit 1) o on true
  left join cost_key k on k.org_id = d.org_id and k.doc_id = o.doc_id
 where d.project_id is not null
union all
select s.org_id, 'SUBCONTRACT', s.contract_id, s.reference, s.doc_date, s.party_id, false, s.project_id,
       case when b.lot is not null then 'LOT' when s.taken_off then 'SITE'
            when exists (select 1 from bordereau_version v where v.project_id = s.project_id and v.status = 'ACTIVE') then 'TODO' else 'OUT' end,
       b.lot, b.article_key, b.article_label, 'SOUS_TRAITANCE', 100::numeric, false, s.ht, s.ht, s.ht * coalesce(y.share, 0)
  from sub_cost s
  left join (select distinct on (org_id, project_id, article_key) org_id, project_id, article_key, lot, article_label
               from bordereau_article where article_key is not null order by org_id, project_id, article_key, sort_order) b
    on b.org_id = s.org_id and b.project_id = s.project_id and b.article_key = s.article_id::text
  left join (select t.org_id, t.project_id, t.contract_id, case when t.due > 0 then least(1, greatest(0, t.before + t.paid) / t.due) end as share
               from (select x.org_id, x.project_id, x.contract_id, sum(x.ttc) as due,
                            (select coalesce(sum(a.opening_paid), 0) from sub_attachment a
                              where a.contract_id = x.contract_id and a.opening and a.archived_at is null) as before,
                            (select coalesce(sum(hydra_sub_counted(m.id, m.amount)), 0) from cash_movement m
                              where m.org_id = x.org_id and m.party_id = x.party_id and m.project_id = x.project_id and m.status = 'POSTED'
                                and m.movement_type = 'OUT' and m.reverses_id is null
                                and not hydra_sub_covered(x.contract_id, m.movement_date, coalesce(m.posted_at, m.created_at))
                                and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED'))
                              - hydra_sub_given_back(x.contract_id) as paid
                       from sub_cost x group by x.org_id, x.project_id, x.contract_id, x.party_id) t) y
    on y.org_id = s.org_id and y.project_id = s.project_id and y.contract_id = s.contract_id;
