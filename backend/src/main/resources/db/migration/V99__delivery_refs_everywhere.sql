-- V99 — T37 A4, second part (docs/modules/cash/bon-de-livraison.md BL7–BL9, D182): the number of the delivery note also on a ticket
-- of a relevé de caisse and on a payment created from a bank line.

alter table cash_batch_line add column if not exists delivery_refs text[];
alter table cash_batch_line drop constraint if exists chk_cash_batch_line_delivery_refs;
alter table cash_batch_line add constraint chk_cash_batch_line_delivery_refs check (delivery_refs is null or cardinality(delivery_refs) between 1 and 20);

-- A proposal waits for a second person with everything it says (D141).
alter table bank_line add column if not exists proposed_delivery_refs text[];

-- BL8: a ticket has a name written by hand, not a chosen supplier. The same rule as everywhere (F4, hydra_party_name_key), and only when
-- exactly one third party has this name: two homonyms, or none, give null. Never a guess.
create or replace function hydra_party_by_name(p_org uuid, p_name text) returns uuid language sql stable as $$
  select (array_agg(p.id))[1] from party p
   where p.org_id = p_org and p.merged_into is null and p.name_key = nullif(hydra_party_name_key(p_name), '')
  having count(*) = 1
$$;

-- Who delivered, for a payment that carries numbers: the payee, except for a ticket, where the movement has no payee (box) or the person who
-- held the advance.
create or replace function hydra_delivery_party(p_movement uuid, p_party uuid) returns uuid language sql stable as $$
  select case when l.id is null then p_party else hydra_party_by_name(l.org_id, l.party_name) end
    from (select 1) one left join cash_batch_line l on l.movement_id = p_movement limit 1
$$;
