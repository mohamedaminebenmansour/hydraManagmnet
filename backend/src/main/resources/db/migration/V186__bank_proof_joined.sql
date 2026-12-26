-- T212 (VI-9): the two accounts of a payment are joined once. Before, « is one of them a bank » read the whole list of accounts for each payment, and again for
-- each word that needs the proof: 2 million lines for 20,000 payments. Only the proof changes its writing; every line and every amount is the same as in V101.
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
                   and coalesce(m.nature, '') not in ('ECART_CAISSE', 'ALIM_CAISSE')
                   -- V88 (T25, CB5): a small ticket of a relevé de caisse names its bénéficiaire in words; no third party to create.
                   and not exists (select 1 from cash_batch_line bl where bl.movement_id = o.id) then 'PARTY' end,
         case when proof.state <> 'CANCELLED' and o.movement_type <> 'TRANSFER' and o.money_kind <> 'INTERNAL' and part.project_id is null then 'PROJECT' end
       ], null) as todo,
       -- V101 (T57, PS1 to PS3): what this part pays. Null: nothing to justify (receipt, transfer, money that must come back, cancelled payment).
       case when src.movement_id is null or proof.state = 'CANCELLED' then null when piece.facture_id is not null then 'INVOICE' else src.source end as source,
       case when proof.state <> 'CANCELLED' and piece.facture_id is null and src.source = 'REASON' then src.reason end as source_reason
  from cash_movement m
  join cash_movement o on o.id = coalesce(m.reverses_id, m.id)
  left join payment_source src on src.movement_id = o.id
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
  left join cash_pot bank_out on bank_out.id = m.from_pot_id
  left join cash_pot bank_in on bank_in.id = m.to_pot_id
 cross join lateral (select case
         when m.reverses_id is not null or exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED') then 'CANCELLED'
         when m.status = 'IN_TRANSIT' then 'ROAD'
         when bank_out.type = 'BANK' or bank_in.type = 'BANK' then
              case when (bank_out.type = 'BANK' and not exists (select 1 from bank_seen b where b.movement_id = m.id and b.pot_id = bank_out.id))
                     or (bank_in.type = 'BANK' and not exists (select 1 from bank_seen b where b.movement_id = m.id and b.pot_id = bank_in.id)) then 'NONE' else 'BANK' end
         when m.movement_type = 'TRANSFER' then 'PAPER'
         when exists (select 1 from payment_voucher v where v.movement_id = m.id and v.proof_document_id is not null)
              or exists (select 1 from cash_movement_document d where d.movement_id = m.id)
              or exists (select 1 from site_entry e join site_media x on x.entry_id = e.id where e.movement_id = m.id)
              -- A decided gap is proven by its decision and its counted sheet.
              or m.nature = 'ECART_CAISSE' then 'PAPER'
         else 'NONE' end as state) proof
 where m.status in ('POSTED', 'IN_TRANSIT')
   and not exists (select 1 from cash_gap g where g.arrival_movement_id = o.id);
