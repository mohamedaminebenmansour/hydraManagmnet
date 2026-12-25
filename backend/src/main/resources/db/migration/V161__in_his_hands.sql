-- T144 (docs/modules/stock/entre-ses-mains.md EM1 to EM9, D286): what a subcontractor has in his hands: given, returned, explained, laid. Nothing calculated is stored.

-- 1. A person answers for a part of it -----------------------------------------------------------------------------------------
-- One act = one move of the ledger. Taken back with the reversal of its move, never erased.
create table holder_act (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  location_id  uuid not null references stock_location(id),
  item_id      uuid not null references stock_item(id),
  kind         text not null check (kind in ('RETURN', 'OFFCUT', 'LOSS', 'OWED')),
  quantity     numeric(18,3) not null check (quantity > 0),
  act_date     date not null,
  reason       text check (length(reason) <= 300),
  document_id  uuid references document(id),
  move_id      uuid not null references stock_move(id),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  constraint uq_holder_act_move unique (move_id),
  constraint chk_holder_act_reason check (kind = 'RETURN' or length(trim(reason)) >= 3)
);
comment on table holder_act is 'RETURN: back to a store. OFFCUT: pieces that cannot be used. LOSS: lost or broken, for us. OWED: he owes it, a person then decides on his account.';
create index ix_holder_act_place on holder_act (org_id, location_id, item_id);
create index ix_holder_act_item on holder_act (item_id);
create index ix_holder_act_document on holder_act (document_id) where document_id is not null;
alter table holder_act enable row level security;
alter table holder_act force row level security;
create policy tenant_isolation on holder_act for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on holder_act to hydra_app;
select hydra_enable_history('holder_act', 'location_id');

-- 2. His account, one row per material -----------------------------------------------------------------------------------------
-- laid: his validated quantities x the need written for 1 unit of the article. Null: nobody wrote how much one unit needs, so nothing is compared.
-- The starting position is left out: that work was done with material HYDRA never saw.
create view sub_hands with (security_invoker = true) as
select h.*, w.laid, w.laid_until, h.received - h.returned - h.explained - w.laid as to_explain
  from (select l.org_id, l.project_id, l.party_id, l.id as location_id, m.item_id,
               coalesce(sum(m.qty) filter (where m.to_location_id = l.id), 0) as received,
               coalesce(sum(m.qty) filter (where m.from_location_id = l.id and m.move_type = 'TRANSFER'), 0) as returned,
               coalesce(sum(case m.move_type when 'ADJUST' then -m.qty else m.qty end) filter (where m.from_location_id = l.id and m.move_type <> 'TRANSFER'), 0) as explained
          from stock_location l join stock_move m on m.org_id = l.org_id and l.id in (m.to_location_id, m.from_location_id)
         where l.type = 'HOLDER' and m.reverses_id is null and not exists (select 1 from stock_move r where r.reverses_id = m.id)
         group by l.org_id, l.project_id, l.party_id, l.id, m.item_id) h
  left join lateral (
        select case when count(n.id) > 0 then round(coalesce(sum(al.quantity * n.per_unit) filter (where t.id is not null), 0), 3) end as laid,
               max(t.period_end) as laid_until
          from sub_contract c
          join sub_contract_line cl on cl.contract_id = c.id
          join item_need n on n.org_id = c.org_id and n.project_id = c.project_id and n.article_id = cl.article_id and n.item_id = h.item_id
          left join sub_attachment_line al on al.contract_line_id = cl.id
          left join sub_attachment t on t.id = al.attachment_id and t.status = 'VALIDATED' and t.archived_at is null and not t.opening
         where c.org_id = h.org_id and c.project_id = h.project_id and c.party_id = h.party_id and c.archived_at is null) w on true;
grant select on sub_hands to hydra_app;

-- 3. The same facts for the money -----------------------------------------------------------------------------------------------
-- What a move counts for on his account: back = less, cancelled = nothing. A deduction made on an exit that was cancelled afterwards stayed until now.
create function hydra_handed_qty(p_move uuid) returns numeric language sql stable as $$
  select case when exists (select 1 from stock_move r where r.reverses_id = m.id) then 0
              when m.move_type = 'TRANSFER' and f.type = 'HOLDER' then -m.qty else m.qty end
    from stock_move m left join stock_location f on f.id = m.from_location_id where m.id = p_move
$$;

-- What was given to a subcontractor: an exit in his name, or an entry in his hands; and what came back.
create view sub_handed with (security_invoker = true) as
select m.org_id, m.project_id, case when m.move_type in ('OUT', 'DIRECT_USE') then m.party_id when t.type = 'HOLDER' then t.party_id else f.party_id end as party_id,
       m.id as move_id, m.item_id, m.move_date, m.created_at,
       case when f.type = 'HOLDER' and m.move_type in ('OUT', 'DIRECT_USE') then 'OWED' when f.type = 'HOLDER' and t.type <> 'HOLDER' then 'RETURNED' else 'GIVEN' end as kind
  from stock_move m left join stock_location f on f.id = m.from_location_id left join stock_location t on t.id = m.to_location_id
 where m.reverses_id is null and not exists (select 1 from stock_move r where r.reverses_id = m.id)
   and (m.move_type in ('OUT', 'DIRECT_USE') and m.party_id is not null
     or m.move_type in ('IN', 'TRANSFER') and (t.type = 'HOLDER' or f.type = 'HOLDER'));
grant select on sub_handed to hydra_app;

-- The total of the company is what is in its stores: what is in his hands may be laid already.
create or replace view stock_balance_org as
select b.org_id, b.item_id, sum(b.balance_qty) as total_qty
  from stock_balance b join stock_location l on l.id = b.location_id and l.type <> 'HOLDER'
 group by b.org_id, b.item_id;

-- The view and the function of V159: a return takes off, a cancelled exit counts for nothing.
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
 cross join lateral (select case x.source when 'STOCK' then round(hydra_handed_qty(sm.id) * x.unit_price, 3) when 'LENT' then round(x.quantity * x.unit_price, 3) else m.amount end as amount) v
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
         - coalesce((select sum(case x.source when 'STOCK' then round(hydra_handed_qty(sm.id) * x.unit_price, 3) when 'LENT' then round(x.quantity * x.unit_price, 3) else m.amount end)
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
