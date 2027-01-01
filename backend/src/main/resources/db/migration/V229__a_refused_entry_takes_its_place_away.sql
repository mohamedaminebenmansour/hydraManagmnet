-- V229 — T406 (docs/modules/place/rocher.md RC16, lignes.md): what the office refused is no longer on the line, until somebody corrects it. Nothing is erased or written at the refusal: it is read here.

-- Refused, and nobody corrected it since. Null or unknown: false.
create function hydra_entry_away(p_entry uuid) returns boolean language sql stable as $$
  with recursive down as (
    select e.id, e.status from site_entry e where e.corrects_id = p_entry
    union all select e.id, e.status from down d join site_entry e on e.corrects_id = d.id)
  select exists (select 1 from site_entry e where e.id = p_entry and e.status = 'REFUSED') and not exists (select 1 from down where status <> 'REFUSED')
$$;

-- The stretches of a company that no longer count for this reason: the entry itself, the beginning of a rock that it ends, and what HYDRA deduced from it.
create function hydra_seen_away(p_org uuid) returns setof uuid language sql stable as $$
  with away as (
    select s.id from site_entry e join lin_seen s on s.entry_id = e.id or s.id = e.id                 -- a stretch said on a phone without a photo has the id of its entry
     where e.org_id = p_org and e.status = 'REFUSED' and s.cancelled_at is null and hydra_entry_away(e.id)
    union select k.seen_id from site_entry e join lin_rock_mark b on b.entry_id = e.id join lin_rock_mark k on k.begin_id = b.id
     where e.org_id = p_org and e.status = 'REFUSED' and k.seen_id is not null and k.cancelled_at is null and hydra_entry_away(e.id))
  select a.id from away a
  union select i.id from lin_seen i join away a on i.implied_by = a.id where i.cancelled_at is null
$$;
comment on function hydra_seen_away(uuid) is 'T406: every list of lin_seen that counts metres leaves these out.';
