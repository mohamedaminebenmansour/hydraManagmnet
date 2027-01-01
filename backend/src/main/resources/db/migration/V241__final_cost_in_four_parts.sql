-- V241 — T413 (docs/modules/cost/cout-a-la-fin.md): the cost at the end of a chantier, in four parts.
--   1. final_cost_word: what a person says is still to buy, once a month, with the copy of the four parts of that day;
--   2. order_left: what an order still has to cost: ordered and not invoiced.

-- 1. ----------------------------------------------------------------------------------------------------------------------
create table final_cost_word (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  month        date not null check (extract(day from month) = 1),
  left_to_buy  numeric(18,3) not null check (left_to_buy >= 0),
  note         text check (length(trim(note)) between 1 and 300),
  why          text check (length(trim(why)) between 3 and 300),
  spent        numeric(18,3) not null,
  ordered      numeric(18,3) not null check (ordered >= 0),
  extra        numeric(18,3) not null check (extra >= 0),
  works        numeric(18,3),
  rule_cost    numeric(18,3),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default clock_timestamp()
);
comment on table final_cost_word is 'T413: « reste à acheter », said by a person for a chantier and a month; the last one of a month counts. spent, ordered, extra, works, rule_cost: the other figures as they were at that moment, never changed after. why: why the sum moved since the month before.';
create index ix_final_cost_word on final_cost_word (org_id, project_id, month, created_at);
create index ix_final_cost_word_project on final_cost_word (project_id);
create index ix_final_cost_word_by on final_cost_word (created_by);

alter table final_cost_word enable row level security;
alter table final_cost_word force row level security;
create policy tenant_isolation on final_cost_word for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('final_cost_word');
grant select, insert on final_cost_word to hydra_app;

-- 2. ----------------------------------------------------------------------------------------------------------------------
-- asked: the amount of the order (as in cost_document), or what was received when it is closed. ahead: paid on it, without an invoice (already a cost).
create view order_left with (security_invoker = true) as
select o.org_id, o.id, o.project_id, o.supplier_party_id as party_id, coalesce(o.number, o.reference) as reference, o.ordered_at, o.expected_at,
       a.unpriced, a.asked, i.invoiced, m.ahead, greatest(a.asked - i.invoiced, 0) as to_invoice, greatest(a.asked - i.invoiced - m.ahead, 0) as left_ht
  from purchase_order o
 cross join lateral (select coalesce(sum(case when o.status = 'CLOSED' then hydra_line_received(l.id) else l.qty_ordered + hydra_line_surplus(l.id, 'KEEP') end * l.unit_price), 0) as asked,
                            coalesce(bool_or(l.unit_price is null), false) as unpriced
                       from purchase_order_line l where l.purchase_order_id = o.id) a
 cross join lateral (select coalesce(sum(round(coalesce(f.amount_ht, f.amount_ttc - f.amount_tva, (select nullif(sum(x.line_ht), 0) from facture_line x where x.facture_id = f.id), f.amount_ttc, 0), 3)), 0) as invoiced
                       from facture f where f.status = 'VALIDATED' and (f.bc_id = o.id or f.bc_id is null and f.bl_id in (select b.id from bon_livraison b where b.bc_id = o.id))) i
 cross join lateral (select coalesce(sum(greatest(hydra_movement_own_cost(c.id, c.amount), 0)), 0) as ahead
                       from cash_movement c where c.bc_id = o.id and c.status = 'POSTED' and c.movement_type = 'OUT' and c.money_kind = 'REAL' and c.reverses_id is null
                        and not exists (select 1 from cash_movement r where r.reverses_id = c.id and r.status = 'POSTED')) m
 where o.status in ('CONFIRMED', 'CLOSED');
comment on view order_left is 'T413: what a confirmed order still has to cost, HT: ordered, not invoiced, and not paid before its invoice.';
grant select on order_left to hydra_app;
