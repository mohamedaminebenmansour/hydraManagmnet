-- V82 — T28 (docs/modules/cash/ou-va-argent.md, D153, D158): « Où va l'argent ».
-- One row per part of a validated movement. The tree, the flat list and the Excel file read this view and nothing else.
-- It stores nothing: no second truth.

-- Amounts are positive in their branch (IN, OUT, TRANSFER). A reversal is negative in the branch of the original (MT5).
-- The arrival that closes a transit gap is not an entry from outside: it is left out here, and taken off « en route » (MT6).
create or replace view money_flow with (security_invoker = true) as
select m.org_id, m.id as movement_id, m.number, m.movement_date, m.label, m.status, m.created_by,
       o.movement_type as branch,
       case when o.movement_type = 'TRANSFER' then 'TRANSFER' when o.money_kind in ('REAL', 'INTERNAL') then o.money_kind else 'BACK' end as grp,
       o.money_kind, o.from_pot_id, o.to_pot_id, m.party_id, piece.facture_id,
       part.project_id, part.nature,
       case when m.reverses_id is null then part.amount else -part.amount end as amount,
       -- Whose money it is, for hydra_sees_money: the chantier of the invoice, else the one written on the movement.
       coalesce(f.project_id, m.project_id) as right_project_id,
       proof.state as proof,
       array_remove(array[
         case when proof.state = 'NONE' then 'PROOF' end,
         case when proof.state <> 'CANCELLED' and o.movement_type = 'OUT' and o.money_kind = 'REAL' and part.nature is null then 'NATURE' end,
         case when proof.state <> 'CANCELLED' and o.movement_type <> 'TRANSFER' and o.money_kind <> 'INTERNAL' and m.party_id is null
                   and coalesce(m.nature, '') not in ('ECART_CAISSE', 'ALIM_CAISSE') then 'PARTY' end,
         case when proof.state <> 'CANCELLED' and o.movement_type <> 'TRANSFER' and o.money_kind <> 'INTERNAL' and part.project_id is null then 'PROJECT' end
       ], null) as todo
  from cash_movement m
  join cash_movement o on o.id = coalesce(m.reverses_id, m.id)
  -- 1. By invoice; the rest of the payment is a part of its own.
 cross join lateral (
       select a.facture_id, a.amount from payment_allocation a where a.movement_id = o.id and o.movement_type = 'OUT'
        union all
       select null, m.amount - linked.total
         from (select coalesce(sum(a.amount), 0) as total from payment_allocation a
                where a.movement_id = o.id and o.movement_type = 'OUT') linked
        where m.amount <> linked.total or m.amount = 0) piece
  left join facture f on f.id = piece.facture_id
  left join purchase_order po on po.id = f.bc_id
  -- 2. By cost key: the one of the invoice, else of its order, else of the order it replaces (same rule as cost_part).
  left join lateral (select x.doc_id from cost_key x
                      where x.org_id = m.org_id and o.movement_type = 'OUT' and o.money_kind = 'REAL'
                        and x.doc_id in (coalesce(f.id, o.id), f.bc_id, po.replaces_id)
                      order by case x.doc_id when coalesce(f.id, o.id) then 1 when f.bc_id then 2 else 3 end limit 1) chosen on true
 cross join lateral (
       select s.project_id, s.nature,
              case when s.place = 1 then piece.amount - (s.total - s.amount) else s.amount end as amount
         from (select g.project_id, g.nature, g.amount, sum(g.amount) over () as total,
                      row_number() over (order by g.amount desc, g.nature, g.project_id) as place
                 from (select k.project_id, k.nature, round(piece.amount * sum(k.percent) / 100, 3) as amount
                         from cost_key k where k.org_id = m.org_id and k.doc_id = chosen.doc_id group by k.project_id, k.nature) g) s
        union all
       select case when o.movement_type = 'TRANSFER' then null
                   else coalesce(f.project_id, hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id),
                                 case when o.movement_type = 'OUT'
                                      then (select z.id from project z where z.org_id = m.org_id and z.kind = 'SIEGE') end) end,
              m.nature, piece.amount
        where chosen.doc_id is null) part
  -- 3. Proof (MT7).
 cross join lateral (select case
         when m.reverses_id is not null or exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED') then 'CANCELLED'
         when m.status = 'IN_TRANSIT' then 'ROAD'
         when exists (select 1 from cash_pot p where p.id in (m.from_pot_id, m.to_pot_id) and p.type = 'BANK') then
              case when exists (select 1 from cash_pot p where p.id in (m.from_pot_id, m.to_pot_id) and p.type = 'BANK'
                                   and not exists (select 1 from bank_seen b where b.movement_id = m.id and b.pot_id = p.id)) then 'NONE' else 'BANK' end
         when m.movement_type = 'TRANSFER' then 'PAPER'
         when exists (select 1 from payment_voucher v where v.movement_id = m.id and v.proof_document_id is not null)
              or exists (select 1 from cash_movement_document d where d.movement_id = m.id)
              or exists (select 1 from site_entry e join site_media x on x.entry_id = e.id where e.movement_id = m.id)
              -- A decided gap is proven by its decision and its counted sheet.
              or m.nature = 'ECART_CAISSE' then 'PAPER'
         else 'NONE' end as state) proof
 where m.status in ('POSTED', 'IN_TRANSIT')
   and not exists (select 1 from cash_gap g where g.arrival_movement_id = o.id);
grant select on money_flow to hydra_app;

-- Money that left a pocket and reached none: transfers on the road, and what is missing in a partial receipt until it is decided.
create or replace view money_road with (security_invoker = true) as
select m.org_id, m.id as movement_id, m.movement_date,
       m.amount - case when m.status = 'POSTED' then coalesce(m.received_amount, m.amount) else 0 end as amount
  from cash_movement m
 where m.movement_type = 'TRANSFER' and (m.status = 'IN_TRANSIT' or m.status = 'POSTED' and m.received_amount < m.amount)
union all
select m.org_id, m.id, m.movement_date, case when m.reverses_id is null then -m.amount else m.amount end
  from cash_movement m
  join cash_gap g on g.arrival_movement_id = coalesce(m.reverses_id, m.id)
 where m.status = 'POSTED';
grant select on money_road to hydra_app;

create index if not exists ix_cash_movement_org_date on cash_movement (org_id, movement_date desc) where status in ('POSTED', 'IN_TRANSIT');
create index if not exists ix_cash_gap_arrival on cash_gap (arrival_movement_id) where arrival_movement_id is not null;
