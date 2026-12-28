-- V197 — T335 (docs/modules/field/besoin.md, BE-8): an order is not the end of a request of the chantier, its delivery is.
-- state keeps its codes: SERVE until it is given, delivered or answered. stage says what an accepted request waits for once it is ordered:
--   ORDER_VISA: the order waits for its visa; ORDERED: the order left, nothing is complete yet; null: somebody of HYDRA still has to serve it.
-- served: what was given, sent or ordered, so that nobody orders it twice. An order closed before everything came serves only what was received.
create or replace view site_request_now with (security_invoker = true) as
select r.*, a.served, a.draft_id,
       case when r.status = 'PENDING' then 'DECIDE'
            when r.status in ('REFUSED', 'CANCELLED') then r.status
            when a.said or (case when r.quantity is null or r.item_id is null then a.any_here and not a.any_coming else a.here >= r.quantity end) then 'DONE'
            else 'SERVE' end as state,
       case r.status when 'PENDING' then coalesce(r.needed_on < current_date, false) or r.created_at < now() - case when r.urgent then interval '4 hours' else interval '1 day' end
                     when 'ACCEPTED' then case when g.stage is not null then coalesce(coalesce(a.expected_at, r.needed_on) < current_date, false)
                                               else r.urgent or coalesce(r.needed_on <= current_date, false) or r.accepted_at < now() - interval '2 days' end
                     else false end as waits_long,
       g.stage, a.delivered_on
  from site_request r
  cross join lateral (
    select coalesce(sum(x.covers), 0) as served, coalesce(sum(x.covers) filter (where not x.coming), 0) as here,
           coalesce(bool_or(x.live and not x.coming), false) as any_here, coalesce(bool_or(x.live and x.coming), false) as any_coming,
           coalesce(bool_or(x.order_status = 'PENDING_APPROVAL'), false) as at_visa,
           coalesce(bool_or(x.kind in ('DAY', 'WORD')), false) as said,
           (array_agg(x.order_id order by x.created_at desc) filter (where x.order_status = 'DRAFT'))[1] as draft_id,
           max(x.expected_at) filter (where x.coming) as expected_at, max(x.last_day) as delivered_on
      from (select t.kind, t.order_id, t.created_at, o.status::text as order_status, o.expected_at, d.last_day, l.live,
                   l.live and t.kind = 'ORDER' and (o.status::text = 'PENDING_APPROVAL' or o.status::text = 'CONFIRMED' and not d.complete) as coming,
                   case when not l.live then 0 when o.status::text = 'CLOSED' and not d.complete and d.of_item is not null then least(t.quantity, d.of_item) else t.quantity end as covers
              from site_request_act t
              left join purchase_order o on t.kind = 'ORDER' and o.id = t.order_id
              -- complete: something came, and nothing ordered is missing. of_item: how much of what was asked, null when the order does not name this item.
              left join lateral (select max(b.last_day) as last_day, max(b.last_day) is not null and not exists (
                                          select 1 from purchase_order_line w where w.purchase_order_id = o.id and w.qty_ordered > (
                                            select coalesce(sum(y.qty_received), 0) from bon_livraison_line y join bon_livraison z on z.id = y.bon_livraison_id and z.status = 'POSTED' where y.bc_line_id = w.id)) as complete,
                                        (select sum((select coalesce(sum(y.qty_received), 0) from bon_livraison_line y join bon_livraison z on z.id = y.bon_livraison_id and z.status = 'POSTED' where y.bc_line_id = w.id))
                                           from purchase_order_line w where w.purchase_order_id = o.id and w.item_id = r.item_id) as of_item
                                   from (select max(coalesce(z.delivered_on, (z.received_at at time zone 'Africa/Tunis')::date, (z.created_at at time zone 'Africa/Tunis')::date)) as last_day
                                           from bon_livraison z where z.org_id = r.org_id and z.bc_id = o.id and z.status = 'POSTED') b) d on o.id is not null
              cross join lateral (select case t.kind when 'ORDER' then o.status::text in ('PENDING_APPROVAL', 'CONFIRMED') or o.status::text = 'CLOSED' and d.last_day is not null
                                                     when 'EXIT' then not exists (select 1 from stock_move b where b.reverses_id = t.move_id)
                                                     when 'TRANSFER' then not exists (select 1 from stock_move b where b.reverses_id = t.move_id) else false end as live) l
             where t.request_id = r.id) x) a
  cross join lateral (select case when r.status = 'ACCEPTED' and not a.said and a.any_coming and (r.quantity is null or r.item_id is null or a.served >= r.quantity)
                                  then case when a.at_visa then 'ORDER_VISA' else 'ORDERED' end end as stage) g;
comment on column site_request_now.stage is 'T335: ORDER_VISA or ORDERED while the delivery is awaited; null when somebody still has to serve it.';
