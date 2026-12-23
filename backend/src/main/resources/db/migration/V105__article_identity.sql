-- V105 — T87 (docs/modules/project/identite-article.md, D210): one identity for an article of a chantier, shared by the bordereau, the client market,
-- the costs, the site entries and the subcontracts. A name or a number may change; the article stays the same.
--   1. project_article: the identity; bordereau_line.article_id points to it, one line per article and per version;
--   2. a priced line without identity takes the one of the identical line of another version (AR2), or a new one. HYDRA never guesses more (AR3);
--   3. article_key of the other modules becomes this id, with a foreign key; what cannot be found without doubt keeps its old text;
--   4. project_article_use: where an article is already used.

-- 1. The identity. -----------------------------------------------------------------------------------------------------------
create table if not exists project_article (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  project_id  uuid not null references project(id) on delete cascade,
  created_at  timestamptz not null default now()
);
create index if not exists ix_project_article_project on project_article (org_id, project_id);
alter table project_article enable row level security;
alter table project_article force row level security;
drop policy if exists tenant_isolation on project_article;
create policy tenant_isolation on project_article for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('project_article');

-- article_rule: how the line got its identity. NEW is what a person may still have to answer (AR4).
alter table bordereau_line
  add column if not exists article_id   uuid references project_article(id),
  add column if not exists article_rule text check (article_rule in ('NEW', 'IDENTICAL', 'COPIED', 'CONFIRMED', 'SEPARATE'));

-- 2. The identity of a line. -------------------------------------------------------------------------------------------------
-- Same section, same number, same name: capitals and spaces do not count, everything else does.
create or replace function hydra_article_text(p_section text[], p_no text, p_name text) returns text language sql immutable as $$
  select lower(trim(regexp_replace(array_to_string(p_section, '/') || '|' || trim(coalesce(p_no, '')) || '|' || trim(p_name), '\s+', ' ', 'g')))
$$;
grant execute on function hydra_article_text(text[], text, text) to hydra_app;
create index if not exists ix_bordereau_line_article_text on bordereau_line (org_id, hydra_article_text(section_path, article_no, designation));
create index if not exists ix_bordereau_line_article_id on bordereau_line (org_id, article_id);

create or replace function hydra_bordereau_line_article() returns trigger language plpgsql as $$
declare
  chantier uuid;
begin
  if new.article_id is not null or (new.quantity is null and new.unit_price is null) then return new; end if;    -- a title is not an article
  select v.project_id into chantier from bordereau_version v where v.id = new.version_id;
  select l.article_id into new.article_id
    from bordereau_line l join bordereau_version v on v.id = l.version_id and v.project_id = chantier
   where l.org_id = new.org_id and l.version_id <> new.version_id and l.article_id is not null
     and hydra_article_text(l.section_path, l.article_no, l.designation) = hydra_article_text(new.section_path, new.article_no, new.designation)
     and not exists (select 1 from bordereau_line x where x.version_id = new.version_id and x.article_id = l.article_id)
   order by v.status = 'DRAFT', v.version_no desc, l.sort_order limit 1;
  if new.article_id is not null then
    new.article_rule := 'IDENTICAL';
  else
    insert into project_article (org_id, project_id) values (new.org_id, chantier) returning id into new.article_id;
    new.article_rule := 'NEW';
  end if;
  return new;
end $$;

-- The lines that exist, version after version. For these only, the same number and name in another section is the same article too: the client
-- market already counted it that way (V91), so no cumul changes today.
alter table bordereau_line disable trigger user;
do $$
declare
  r record;
  found_id uuid;
  how text;
begin
  for r in select l.id, l.org_id, l.version_id, l.section_path, l.article_no, l.designation, v.project_id
             from bordereau_line l join bordereau_version v on v.id = l.version_id
            where l.article_id is null and (l.quantity is not null or l.unit_price is not null)
            order by v.project_id, v.version_no, l.sort_order, l.id loop
    how := 'IDENTICAL';
    select l.article_id into found_id
      from bordereau_line l join bordereau_version v on v.id = l.version_id and v.project_id = r.project_id
     where l.org_id = r.org_id and l.version_id <> r.version_id and l.article_id is not null
       and hydra_article_text('{}', l.article_no, l.designation) = hydra_article_text('{}', r.article_no, r.designation)
       and not exists (select 1 from bordereau_line x where x.version_id = r.version_id and x.article_id = l.article_id)
     order by hydra_article_text(l.section_path, '', '') = hydra_article_text(r.section_path, '', '') desc, v.version_no desc, l.sort_order limit 1;
    if found_id is null then
      insert into project_article (org_id, project_id) values (r.org_id, r.project_id) returning id into found_id;
      how := 'NEW';
    end if;
    update bordereau_line set article_id = found_id, article_rule = how where id = r.id;
  end loop;
end $$;
alter table bordereau_line enable trigger user;

drop trigger if exists trg_bordereau_line_article on bordereau_line;
create trigger trg_bordereau_line_article before insert or update on bordereau_line
  for each row execute function hydra_bordereau_line_article();
create unique index if not exists uq_bordereau_line_article on bordereau_line (version_id, article_id);
alter table bordereau_line drop constraint if exists chk_bordereau_line_article;
alter table bordereau_line add constraint chk_bordereau_line_article check (article_id is not null or (quantity is null and unit_price is null));

-- 3. The other modules. ------------------------------------------------------------------------------------------------------
-- The old key of the costs and the site: section + number (or name). With the written name it gives one article, or nothing.
create temporary table old_article_key on commit drop as
select v.org_id, v.project_id, v.version_no, l.sort_order, l.article_id,
       upper(regexp_replace(array_to_string(l.section_path, '/') || '|' || coalesce(nullif(trim(l.article_no), ''), l.designation), '\s+', ' ', 'g')) as old_key,
       concat_ws(' — ', nullif(trim(l.article_no), ''), l.designation) as label
  from bordereau_line l join bordereau_version v on v.id = l.version_id where l.article_id is not null;
create index on old_article_key (project_id, old_key);

create or replace function pg_temp.hydra_old_article(p_project uuid, p_key text, p_label text) returns text language sql stable as $$
  select coalesce(
    (select o.article_id::text from old_article_key o where o.project_id = p_project and o.old_key = p_key and o.label = p_label
      order by o.version_no desc, o.sort_order limit 1),
    (select min(o.article_id::text) from old_article_key o where o.project_id = p_project and o.old_key = p_key having count(distinct o.article_id) = 1))
$$;

alter table cost_key disable trigger user;
update cost_key k set article_key = x.id
  from (select c.id as row_id, pg_temp.hydra_old_article(c.project_id, c.article_key, c.article_label) as id from cost_key c where c.article_key is not null) x
 where x.row_id = k.id and x.id is not null;
alter table cost_key enable trigger user;

alter table site_entry disable trigger user;
update site_entry e set article_key = x.id
  from (select s.id as row_id, pg_temp.hydra_old_article(s.project_id, s.article_key, s.article_label) as id from site_entry s where s.article_key is not null) x
 where x.row_id = e.id and x.id is not null;
alter table site_entry enable trigger user;

alter table mkt_decompte_line disable trigger user;
update mkt_decompte_line d set article_key = l.article_id::text from bordereau_line l where l.id = d.bordereau_line_id and l.article_id is not null;
alter table mkt_decompte_line enable trigger user;

-- The id, read from the key: null for an old text that names no article for certain.
create or replace function hydra_article_uuid(p_key text) returns uuid language sql immutable as $$
  select case when p_key ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then p_key::uuid end
$$;
grant execute on function hydra_article_uuid(text) to hydra_app;
alter table cost_key add column if not exists article_id uuid generated always as (hydra_article_uuid(article_key)) stored references project_article(id);
alter table site_entry add column if not exists article_id uuid generated always as (hydra_article_uuid(article_key)) stored references project_article(id);
alter table mkt_decompte_line add column if not exists article_id uuid generated always as (hydra_article_uuid(article_key)) stored references project_article(id);
alter table sub_contract_line add column if not exists article_id uuid references project_article(id);
create index if not exists ix_cost_key_article on cost_key (org_id, article_id) where article_id is not null;
create index if not exists ix_site_entry_article on site_entry (org_id, article_id) where article_id is not null;
create index if not exists ix_mkt_decompte_line_article on mkt_decompte_line (org_id, article_id);
create index if not exists ix_sub_contract_line_article on sub_contract_line (org_id, article_id) where article_id is not null;

-- V76 + article_id, which follows article_key when the office decides.
create or replace function hydra_site_entry_guard() returns trigger language plpgsql as $$
declare
  decision text[] := array['status', 'decided_by', 'decided_at', 'refuse_reason', 'bl_id', 'movement_id', 'lot',
                           'article_key', 'article_id', 'article_label', 'done_quantity', 'done_uom'];
begin
  if tg_op = 'DELETE' then
    raise exception 'SITE_ENTRY_FROZEN: une saisie de terrain ne se supprime pas' using errcode = 'P0001';
  end if;
  if tg_table_name = 'site_media' or old.status <> 'PENDING' or (to_jsonb(new) - decision) <> (to_jsonb(old) - decision) then
    raise exception 'SITE_ENTRY_FROZEN: une saisie de terrain ne se modifie pas, une correction est une nouvelle saisie'
      using errcode = 'P0001';
  end if;
  return new;
end $$;

-- V76 with the identity as the key.
create or replace view bordereau_article with (security_invoker = true) as
select x.org_id, x.project_id, x.lot, x.article_id::text as article_key,
       concat_ws(' — ', nullif(trim(x.article_no), ''), x.designation) as article_label,
       x.sort_order, x.quantity * x.unit_price as amount, x.quantity, x.unit
  from (select l.org_id, v.project_id, l.article_id, l.section_path, l.article_no, l.designation, l.sort_order, l.quantity, l.unit_price, l.unit,
               coalesce(case when min(l.section_path[1]) over w is not distinct from max(l.section_path[1]) over w
                             then l.section_path[2] end, l.section_path[1], 'Sans titre') as lot
          from bordereau_version v join bordereau_line l on l.version_id = v.id
         where v.status = 'ACTIVE'
        window w as (partition by v.id)) x
 where x.unit_price is not null or x.quantity is not null;
grant select on bordereau_article to hydra_app;

-- 4. Where an article is used. The bordereau reads this view, never the tables of the other modules. -----------------------------
create or replace view project_article_use with (security_invoker = true) as
select a.org_id, a.project_id, a.id as article_id,
       (select coalesce(sum(l.quantity), 0) from mkt_decompte_line l join mkt_decompte d on d.id = l.decompte_id and d.archived_at is null
         where l.org_id = a.org_id and l.article_id = a.id) as billed,
       (select coalesce(sum(w.done_quantity), 0) from site_work_done w where w.org_id = a.org_id and w.project_id = a.project_id and w.article_key = a.id::text) as laid,
       (select count(distinct k.doc_id) from cost_key k where k.org_id = a.org_id and k.article_id = a.id) as expenses,
       (select count(distinct s.contract_id) from sub_contract_line s join sub_contract c on c.id = s.contract_id and c.archived_at is null
         where s.org_id = a.org_id and s.article_id = a.id) as contracts,
       exists (select 1 from mkt_decompte_line l join mkt_decompte d on d.id = l.decompte_id and d.archived_at is null where l.org_id = a.org_id and l.article_id = a.id)
       or exists (select 1 from site_entry e where e.org_id = a.org_id and e.article_id = a.id)
       or exists (select 1 from cost_key k where k.org_id = a.org_id and k.article_id = a.id)
       or exists (select 1 from sub_contract_line s join sub_contract c on c.id = s.contract_id and c.archived_at is null
                   where s.org_id = a.org_id and s.article_id = a.id) as used
  from project_article a;
grant select on project_article_use to hydra_app;
