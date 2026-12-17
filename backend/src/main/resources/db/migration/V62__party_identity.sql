-- F4 (S2, doc 36 §P1 CEN-01…06): one record per real third party (supplier, sub-contractor).
-- * tax_id   : matricule fiscal, normalised (TunisianIds.normalizeMf: upper case, no / . - spaces).
--              Unique per company among records that are not merged: the same tax id twice is refused.
-- * name_key : the name without case, accents, punctuation or legal forms (« STE BEN SALAH SARL » and
--              « Sté Ben Salah » both give « ben salah »). Always set by the database (trigger below), whoever
--              writes the row. Java has the same rule (PartyIdentity.nameKey) to compare what the user types;
--              PartyDuplicateTest checks that both give the same key.
-- * merged_into / merge_reason : a merged record is never deleted (TRA-04); it stays as an alias of the
--              record it was merged into (CEN-01), inactive.
-- Decision D132 (FOUNDATION-STEPS F4).

alter table party add column tax_id       text;
alter table party add column name_key     text;
alter table party add column merged_into  uuid references party(id);
alter table party add column merge_reason text;

create or replace function hydra_party_name_key(p_name text) returns text
  language sql immutable
as $$
  with base as (
    select trim(regexp_replace(
             -- accents removed for both cases, so the result does not depend on the database locale
             translate(replace(replace(replace(replace(lower(coalesce(p_name, '')),
                                                       'Œ', 'oe'), 'œ', 'oe'), 'Æ', 'ae'), 'æ', 'ae'),
                       'àâäáãåçéèêëíìîïñóòôöõúùûüýÿÀÂÄÁÃÅÇÉÈÊËÍÌÎÏÑÓÒÔÖÕÚÙÛÜÝŸ',
                       'aaaaaaceeeeiiiinooooouuuuyyaaaaaaceeeeiiiinooooouuuuyy'),
             '[^a-z0-9]+', ' ', 'g')) as b
  )
  select coalesce(
           (select string_agg(w, ' ' order by i)
              from unnest(string_to_array(base.b, ' ')) with ordinality as t(w, i)
             where w <> '' and w <> all (array[
               'ste', 'societe', 'sarl', 'suarl', 'sa', 'sas', 'ets', 'etablissement', 'etablissements',
               'entreprise', 'ent', 'cie', 'compagnie', 'et', 'fils', 'freres',
               'de', 'des', 'du', 'la', 'le', 'les', 'd', 'l'])),
           base.b)
    from base
$$;

create or replace function hydra_party_set_name_key() returns trigger
  language plpgsql
as $$
begin
  new.name_key := hydra_party_name_key(new.name);
  return new;
end $$;

create trigger party_name_key before insert or update of name on party
  for each row execute function hydra_party_set_name_key();

update party set name_key = hydra_party_name_key(name);

create unique index ux_party_org_tax_id on party (org_id, tax_id)
  where tax_id is not null and merged_into is null;
create index idx_party_org_name_key on party (org_id, name_key);
create index idx_party_merged_into  on party (merged_into) where merged_into is not null;
