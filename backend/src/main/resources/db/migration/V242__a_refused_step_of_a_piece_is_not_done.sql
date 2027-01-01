-- V242 — T414 (docs/modules/place/pieces.md PC10): a step of a piece that the office refused is not done any more, until somebody corrects it. The same rule as V229 for the lines: nothing is erased or written at the refusal, it is read here.

-- The steps of a company that no longer count: the entry that says it (a step said on a phone without a photo has the id of its entry) or that shows it by its photo is refused and not corrected; « fini » goes with the concrete it stands on.
create function hydra_step_away(p_org uuid) returns setof uuid language sql stable as $$
  with refused as (select e.id from site_entry e where e.org_id = p_org and e.status = 'REFUSED'),
  away as (
    select s.id, s.piece_id, s.step from refused r join pce_step s on s.id = r.id where s.cancelled_at is null and hydra_entry_away(r.id)
    union select s.id, s.piece_id, s.step from refused r join pce_step s on s.entry_id = r.id where s.cancelled_at is null and hydra_entry_away(r.id))
  select a.id from away a
  union select d.id from away a join pce_step d on d.piece_id = a.piece_id and d.step = 'DONE' and d.cancelled_at is null where a.step = 'POUR'
  union select d.id from pce_step d where d.org_id = p_org and d.step = 'DONE' and d.cancelled_at is null
     and not exists (select 1 from pce_step p where p.piece_id = d.piece_id and p.step = 'POUR' and p.cancelled_at is null)
$$;
comment on function hydra_step_away(uuid) is 'T414: every list of pce_step that says what is done leaves these out.';
