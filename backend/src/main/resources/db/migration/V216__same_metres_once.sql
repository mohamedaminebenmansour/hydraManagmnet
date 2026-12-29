-- T360 (docs/modules/place/lignes.md LI8 to LI11, D363): the stretch (line, step, from, to) owns the quantity. The sheet of the day, « Jusqu'où ? » and « Mesurer »
-- write the same table, lin_measure, and what is counted is read here only.
comment on table lin_measure is 'Where the quantity of an entry is: said on the sheet of the day, on « Mesurer » or when the entry is accepted. The metres, the article and the decision are in site_entry, the only place that counts.';

-- What counts today for this entry: itself, or its last accepted correction. Null: nothing counts (waiting, refused, cancelled).
create function hydra_entry_counts(p_entry uuid) returns uuid language sql stable as $$
  with recursive chain as (
    select e.id, e.status, e.cancels, 1 as n from site_entry e where e.id = p_entry
    union all select e.id, e.status, e.cancels, c.n + 1 from chain c join site_entry e on e.corrects_id = c.id)
  select case when cancels then null else id end from chain where status = 'ACCEPTED' order by n desc limit 1
$$;

-- The entry that says where: itself, or the nearest one that it corrects. Null: nobody said where.
create function hydra_entry_stretch(p_entry uuid) returns uuid language sql stable as $$
  with recursive up as (
    select e.id, e.corrects_id, 1 as n from site_entry e where e.id = p_entry
    union all select e.id, e.corrects_id, u.n + 1 from up u join site_entry e on e.id = u.corrects_id)
  select u.id from up u where exists (select 1 from lin_measure m where m.entry_id = u.id) order by n limit 1
$$;
