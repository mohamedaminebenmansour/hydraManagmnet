-- V76 — V1.8 (docs/modules/saisies-terrain.md, `35` §11 SAI-01…06, `37` OFF-01…07, D148): what was seen on site, checked
-- by the office before it changes anything.
--   1. site_entry: the fact (never edited, never deleted) and, once, the decision of the office;
--   2. site_media: its photos, with their fingerprint;
--   3. hydra_can_check_entry: who may decide (same rule for the list, « Mes actions » and the decision);
--   4. site_work_done: the quantities accepted;
--   5. permissions FIELD_CREATE and FIELD_CHECK.
-- The phone will send to the same tables (SAI-05): its columns (clock, position) exist from the start.

-- 1. The entry ----------------------------------------------------------------------------------------------------------
create table if not exists site_entry (
  id               uuid primary key,                       -- made by the sender: sending ten times = one entry (OFF-01)
  org_id           uuid not null references organization(id),
  project_id       uuid not null references project(id),
  kind             text not null check (kind in ('RECEPTION', 'WORK', 'CASH')),
  source           text not null check (source in ('web', 'mobile')),
  author_id        uuid not null references app_user(id),
  reported_by      text,                                   -- who was on site, when the office types for them (SAI-04)
  captured_at      timestamptz not null,
  received_at      timestamptz not null default now(),
  clock_gap_seconds integer,                               -- phone clock minus server clock (OFF-05)
  lat              numeric(9,6) check (lat between -90 and 90),
  lng              numeric(9,6) check (lng between -180 and 180),
  accuracy_m       numeric(8,1) check (accuracy_m >= 0),
  position_at      timestamptz,
  position_mocked  boolean not null default false,
  note             text,
  party_name       text,                                   -- supplier or payee, as written on the paper
  paper_ref        text,                                   -- number of the delivery note or of the voucher
  quantity         numeric(18,3) check (quantity > 0),
  uom              text,
  amount           numeric(18,3) check (amount > 0),
  corrects_id      uuid references site_entry(id),         -- a correction is a new entry (OFF-02)
  -- the decision, written once
  status           text not null default 'PENDING' check (status in ('PENDING', 'ACCEPTED', 'REFUSED')),
  decided_by       uuid references app_user(id),
  decided_at       timestamptz,
  refuse_reason    text,
  bl_id            uuid references bon_livraison(id),
  movement_id      uuid references cash_movement(id),
  lot              text,
  article_key      text,
  article_label    text,
  done_quantity    numeric(18,3) check (done_quantity > 0),
  done_uom         text,
  constraint chk_site_entry_position check (num_nonnulls(lat, lng) in (0, 2)),
  constraint chk_site_entry_decision check (
       status = 'PENDING' and num_nonnulls(decided_by, decided_at, refuse_reason, bl_id, movement_id, done_quantity) = 0
    or status = 'REFUSED' and num_nonnulls(decided_by, decided_at, refuse_reason) = 3 and num_nonnulls(bl_id, movement_id, done_quantity) = 0
    or status = 'ACCEPTED' and num_nonnulls(decided_by, decided_at) = 2 and refuse_reason is null
       and (kind = 'RECEPTION') = (bl_id is not null) and (kind = 'CASH') = (movement_id is not null)
       and (kind = 'WORK') = (done_quantity is not null))
);
create index if not exists ix_site_entry_list on site_entry (org_id, status, received_at desc);
create index if not exists ix_site_entry_project on site_entry (org_id, project_id, received_at desc);
create index if not exists ix_site_entry_author on site_entry (author_id);
create index if not exists ix_site_entry_corrects on site_entry (corrects_id) where corrects_id is not null;
create index if not exists ix_site_entry_bl on site_entry (bl_id) where bl_id is not null;
create index if not exists ix_site_entry_movement on site_entry (movement_id) where movement_id is not null;

alter table site_entry enable row level security;
alter table site_entry force row level security;
drop policy if exists tenant_isolation on site_entry;
create policy tenant_isolation on site_entry for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('site_entry');

-- 2. Photos -------------------------------------------------------------------------------------------------------------
create table if not exists site_media (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  entry_id     uuid not null references site_entry(id),
  document_id  uuid not null references document(id),
  imported     boolean not null,                           -- true: never shown as « Prise sur place » (CAP-06)
  sha256       text not null,
  created_at   timestamptz not null default now()
);
create index if not exists ix_site_media_entry on site_media (org_id, entry_id);
create index if not exists ix_site_media_sha on site_media (org_id, sha256);
create index if not exists ix_site_media_document on site_media (document_id);

alter table site_media enable row level security;
alter table site_media force row level security;
drop policy if exists tenant_isolation on site_media;
create policy tenant_isolation on site_media for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('site_media');

-- The fact never changes; the decision is written once.
create or replace function hydra_site_entry_guard() returns trigger language plpgsql as $$
declare
  decision text[] := array['status', 'decided_by', 'decided_at', 'refuse_reason', 'bl_id', 'movement_id', 'lot',
                           'article_key', 'article_label', 'done_quantity', 'done_uom'];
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
drop trigger if exists site_entry_guard on site_entry;
create trigger site_entry_guard before update or delete on site_entry for each row execute function hydra_site_entry_guard();
drop trigger if exists site_media_guard on site_media;
create trigger site_media_guard before update or delete on site_media for each row execute function hydra_site_entry_guard();

-- 3. Who decides --------------------------------------------------------------------------------------------------------
-- FIELD_CHECK, plus the right to create what the entry becomes: a receipt (STOCK_MOVE, member of the chantier, as on
-- « Réceptions ») or a payment (CASH_SUBMIT).
create or replace function hydra_can_check_entry(p_project uuid, p_kind text, p_user uuid) returns boolean
  language sql stable as $$
  select exists (select 1 from app_user u where u.id = p_user and u.is_owner)
      or (hydra_sees_project(p_project, p_user, 'FIELD_CHECK')
          and (select count(distinct rp.permission_id) from user_role ur join role_permission rp on rp.role_id = ur.role_id
                where ur.user_id = p_user
                  and rp.permission_id in ('FIELD_CHECK', case p_kind when 'RECEPTION' then 'STOCK_MOVE'
                                                                     when 'CASH' then 'CASH_SUBMIT' else 'FIELD_CHECK' end))
              = case when p_kind = 'WORK' then 1 else 2 end
          and (p_kind <> 'RECEPTION'
               or exists (select 1 from project_member pm where pm.project_id = p_project and pm.user_id = p_user)))
$$;
grant execute on function hydra_can_check_entry(uuid, text, uuid) to hydra_app;

-- 4. Quantities done ----------------------------------------------------------------------------------------------------
-- The quantity and the unit of the bordereau are added at the end of the V75 view.
create or replace view bordereau_article with (security_invoker = true) as
select x.org_id, x.project_id, x.lot,
       upper(regexp_replace(array_to_string(x.section_path, '/') || '|' || coalesce(nullif(trim(x.article_no), ''), x.designation),
                            '\s+', ' ', 'g')) as article_key,
       concat_ws(' — ', nullif(trim(x.article_no), ''), x.designation) as article_label,
       x.sort_order, x.quantity * x.unit_price as amount, x.quantity, x.unit
  from (select l.org_id, v.project_id, l.section_path, l.article_no, l.designation, l.sort_order, l.quantity, l.unit_price, l.unit,
               coalesce(case when min(l.section_path[1]) over w is not distinct from max(l.section_path[1]) over w
                             then l.section_path[2] end, l.section_path[1], 'Sans titre') as lot
          from bordereau_version v join bordereau_line l on l.version_id = v.id
         where v.status = 'ACTIVE'
        window w as (partition by v.id)) x
 where x.unit_price is not null or x.quantity is not null;
grant select on bordereau_article to hydra_app;

-- An accepted quantity, unless an accepted correction replaces it.
create or replace view site_work_done with (security_invoker = true) as
select e.org_id, e.project_id, e.id as entry_id, e.captured_at, e.lot, e.article_key, e.article_label, e.done_quantity, e.done_uom
  from site_entry e
 where e.kind = 'WORK' and e.status = 'ACCEPTED'
   and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status = 'ACCEPTED');
grant select on site_work_done to hydra_app;

-- 5. Permissions ----------------------------------------------------------------------------------------------------------
insert into permission (id, description) values
 ('FIELD_CREATE', 'Enregistrer une saisie de terrain (réception, travaux, bon de caisse)'),
 ('FIELD_CHECK', 'Vérifier les saisies de terrain (accepter ou refuser)')
on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, p.id from role r cross join permission p
 where (p.id = 'FIELD_CREATE' and r.code in ('OWNER', 'BUREAU', 'FINANCE', 'ACHAT', 'CHEF_PROJET', 'CONDUCTEUR', 'INGENIEUR', 'CHEF_CHANTIER'))
    or (p.id = 'FIELD_CHECK' and r.code in ('OWNER', 'FINANCE', 'ACHAT', 'CHEF_PROJET', 'CONDUCTEUR'))
on conflict (role_id, permission_id) do nothing;
