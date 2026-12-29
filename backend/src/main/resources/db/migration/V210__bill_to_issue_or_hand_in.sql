-- V210 — T314 (docs/modules/market/vie-du-decompte.md, CB11): what a bill of the client waits for from us. No new table: a question asked to the bills, their steps and the money received.

-- CB4 in one figure: what the client still owes once everything up to this bill is counted (the advance first, then the bills by number). Not above 1 TND = paid.
create or replace function hydra_bill_open(p_decompte uuid) returns numeric language sql stable as $$
  select k.advance_amount
         + (select coalesce(sum(x.net), 0) from mkt_decompte x where x.market_id = k.id and x.status = 'ISSUED' and x.archived_at is null and (x.opening or x.number <= d.number))
         - coalesce((select x.opening_received from mkt_decompte x where x.market_id = k.id and x.opening and x.archived_at is null), 0)
         - (select coalesce(sum(m.amount), 0) from cash_movement m
             where m.org_id = k.org_id and m.party_id = k.party_id and m.project_id = k.project_id and m.movement_type = 'IN' and m.status = 'POSTED' and m.reverses_id is null
               and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
               and not exists (select 1 from mkt_retention_back b where b.movement_id = m.id)
               and not hydra_mkt_covered(k.id, m.movement_date, coalesce(m.posted_at, m.created_at)))
         + (select coalesce(sum(b.amount), 0) from money_given_back b
             where b.side = 'CLIENT' and b.org_id = k.org_id and b.party_id = k.party_id and b.project_id = k.project_id and not hydra_mkt_covered(k.id, b.day, b.known_at))
    from mkt_decompte d join mkt_market k on k.id = d.market_id where d.id = p_decompte
$$;
grant execute on function hydra_bill_open(uuid) to hydra_app;

-- ISSUE: a draft with quantities (its period is over: a later date is refused when it is written). FILE: issued, never handed in. AGAIN: sent back by the client. Null: nothing waits.
-- Not asked when the money came, when the bill asks for nothing (net of zero or less), or when a later bill is already with the client: the date was only not written.
create or replace function hydra_bill_waits(p_decompte uuid) returns text language sql stable as $$
  select case when d.opening or d.archived_at is not null then null
              when d.status = 'DRAFT' then case when exists (select 1 from mkt_decompte_line l where l.decompte_id = d.id and l.quantity <> 0) then 'ISSUE' end
              when d.net <= 0 or coalesce(s.kind, 'RETURNED') <> 'RETURNED' or hydra_bill_open(d.id) <= 1 then null
              when s.kind is not null then 'AGAIN'
              when exists (select 1 from mkt_decompte n join mkt_bill_step t on t.decompte_id = n.id and t.cancelled_at is null where n.market_id = d.market_id and n.number > d.number and n.archived_at is null) then null
              else 'FILE' end
    from mkt_decompte d
    left join lateral (select x.kind from mkt_bill_step x where x.decompte_id = d.id and x.cancelled_at is null order by x.created_at desc, x.id desc limit 1) s on true
   where d.id = p_decompte
$$;
grant execute on function hydra_bill_waits(uuid) to hydra_app;
