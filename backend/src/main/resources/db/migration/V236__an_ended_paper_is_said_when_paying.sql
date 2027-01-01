-- V236 — T410 (docs/modules/letter/papiers.md DP9, DP10): the papers that end and the payments know each other. The link follows a party that changes its name; the name stays what a person wrote.
alter table dated_paper add column party_id uuid references party(id);
comment on column dated_paper.party_id is 'T410: the supplier or the subcontractor of this paper, found by its exact name; null = our company, a machine, or a name that several parties have.';
create index ix_dated_paper_party on dated_paper (party_id) where party_id is not null and closed_at is null;

create function hydra_same_name(p_name text) returns text language sql immutable as $$ select lower(regexp_replace(trim(p_name), '\s+', ' ', 'g')) $$;

-- One party alone with this name, else nothing: HYDRA never chooses between two.
create function hydra_party_named(p_org uuid, p_name text) returns uuid language sql stable as $$
  select case when count(*) = 1 then (array_agg(p.id))[1] end from party p
   where p.org_id = p_org and p.merged_into is null and (p.type in ('SUB', 'SUPPLIER') or p.is_sub or p.is_supplier) and hydra_same_name(p.name) = hydra_same_name(p_name)
$$;
grant execute on function hydra_same_name(text), hydra_party_named(uuid, text) to hydra_app;

update dated_paper d set party_id = hydra_party_named(d.org_id, d.who) where d.closed_at is null and hydra_party_named(d.org_id, d.who) is not null;

insert into module_part (module, kind, code) values ('LETTER', 'CONTROL', 'PAY_ENDED_PAPER');
