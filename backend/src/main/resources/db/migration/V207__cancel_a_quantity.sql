-- T292 (docs/modules/saisies-terrain.md R8): « Annuler cette quantité ». An accepted quantity said by mistake (a duplicate, the wrong chantier) could only become
-- a tiny false one. The cancellation is a new entry of zero that names the first and says why; nothing is erased, and a signed paper does not change:
-- the next one takes the quantity back, as for a correction.
alter table site_entry add column cancels boolean not null default false;
comment on column site_entry.cancels is 'This entry takes back the quantity of corrects_id. Its note is the reason.';

alter table site_entry drop constraint site_entry_done_quantity_check;
alter table site_entry add constraint site_entry_done_quantity_check check (done_quantity > 0 or cancels and done_quantity = 0);
alter table site_entry add constraint chk_site_entry_cancels check (
  not cancels or kind = 'WORK' and status = 'ACCEPTED' and corrects_id is not null and done_quantity = 0 and trim(coalesce(note, '')) <> '');

-- The view of V105 and V126: a cancellation is no work.
create or replace view site_work_done with (security_invoker = true) as
select e.org_id, e.project_id, e.id as entry_id, e.captured_at, e.lot, e.article_key, e.article_label, e.done_quantity, e.done_uom,
       e.article_id, e.contract_id
  from site_entry e
 where e.kind = 'WORK' and e.status = 'ACCEPTED' and not e.cancels
   and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status = 'ACCEPTED');

-- Is the last decision of this chain a cancellation? A quantity cancelled, then said again, counts again.
create function hydra_entry_cancelled(p_entry uuid) returns boolean language sql stable as $$
  with recursive chain as (
    select e.id, e.cancels, 1 as n from site_entry e where e.corrects_id = p_entry and e.status = 'ACCEPTED'
    union all select e.id, e.cancels, c.n + 1 from chain c join site_entry e on e.corrects_id = c.id and e.status = 'ACCEPTED')
  select coalesce((select cancels from chain order by n desc limit 1), false)
$$;
