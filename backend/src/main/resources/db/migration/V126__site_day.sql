-- V126 — T114 and T59 (docs/modules/field/feuille-du-jour.md): the quantity accepted on site is typed once, and the one-minute sheet of the day.
--   1. site_entry: the article said on site, and the subcontractor who did the work (said by the person who accepts);
--   2. site_resource: the trades and the machines of the company; site_resource_rate: the cost of one hour, from a day;
--   3. site_day and site_day_line: who and what worked that day, on which article;
--   4. project_article_use: an article named in a sheet is used.

-- 1. Who did the work ---------------------------------------------------------------------------------------------------
alter table site_entry add column asked_article_id uuid references project_article(id);
alter table site_entry add column contract_id uuid references sub_contract(id);
alter table site_entry add constraint chk_site_entry_contract check (contract_id is null or (kind = 'WORK' and status = 'ACCEPTED'));
create index ix_site_entry_contract on site_entry (org_id, contract_id) where contract_id is not null;
create index ix_site_entry_asked on site_entry (org_id, asked_article_id) where asked_article_id is not null;
comment on column site_entry.asked_article_id is 'The article said on site. The office sees it first and may take another one.';
comment on column site_entry.contract_id is 'The subcontract whose company did the work. Empty = our own team, or nobody said.';

-- The function of V105 with the new column of the decision.
create or replace function hydra_site_entry_guard() returns trigger language plpgsql as $$
declare
  decision text[] := array['status', 'decided_by', 'decided_at', 'refuse_reason', 'bl_id', 'movement_id', 'lot',
                           'article_key', 'article_id', 'article_label', 'done_quantity', 'done_uom', 'contract_id'];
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

create or replace view site_work_done with (security_invoker = true) as
select e.org_id, e.project_id, e.id as entry_id, e.captured_at, e.lot, e.article_key, e.article_label, e.done_quantity, e.done_uom,
       e.article_id, e.contract_id
  from site_entry e
 where e.kind = 'WORK' and e.status = 'ACCEPTED'
   and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status = 'ACCEPTED');

-- 2. Trades and machines ------------------------------------------------------------------------------------------------
create table site_resource (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  kind         text not null check (kind in ('PEOPLE', 'MACHINE')),
  name         text not null check (length(trim(name)) between 2 and 60),
  archived_at  timestamptz,
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  updated_by   uuid references app_user(id),
  updated_at   timestamptz
);
create unique index uq_site_resource_name on site_resource (org_id, kind, lower(name)) where archived_at is null;

-- What one hour costs, from a day: a new rate never changes the hours of last month (same idea as T85). Before the first rate, the first rate counts.
create table site_resource_rate (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  resource_id  uuid not null references site_resource(id),
  starts_on    date not null,
  hour_cost    numeric(18,3) check (hour_cost >= 0),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  constraint uq_site_resource_rate unique (org_id, resource_id, starts_on)
);
comment on column site_resource_rate.hour_cost is 'What one hour costs the company, for one person or one machine. Empty = not known from this day: hours are counted, no amount is said.';
create or replace function hydra_hour_cost(p_org uuid, p_resource uuid, p_day date) returns numeric language sql stable as $$
  select r.hour_cost from site_resource_rate r where r.org_id = p_org and r.resource_id = p_resource
   order by (r.starts_on <= p_day) desc, case when r.starts_on <= p_day then r.starts_on end desc, r.starts_on limit 1
$$;

-- 3. The sheet of the day -----------------------------------------------------------------------------------------------
create table site_day (
  id          uuid primary key,                      -- made by the sender: sending ten times = one sheet
  org_id      uuid not null references organization(id),
  project_id  uuid not null references project(id),
  day         date not null,
  note        text check (length(note) <= 1000),
  version     integer not null default 0,
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now(),
  updated_by  uuid references app_user(id),
  updated_at  timestamptz
);
create unique index uq_site_day on site_day (org_id, project_id, day);
create index ix_site_day_list on site_day (org_id, day desc);

create table site_day_line (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  day_id       uuid not null references site_day(id),
  position     smallint not null check (position between 1 and 100),
  resource_id  uuid not null references site_resource(id),
  quantity     numeric(18,4) not null check (quantity > 0 and quantity <= 500),
  hours        numeric(18,4) not null check (hours >= 0 and hours <= 24),
  idle_reason  text check (idle_reason in ('BREAKDOWN', 'WAITING', 'RAIN')),
  article_id   uuid references project_article(id),
  constraint chk_site_day_line_idle check (hours > 0 or idle_reason is not null)
);
comment on column site_day_line.hours is 'Hours of one person or one machine. The hours of the line = quantity × hours.';
create index ix_site_day_line_day on site_day_line (org_id, day_id, position);
create index ix_site_day_line_resource on site_day_line (org_id, resource_id);
create index ix_site_day_line_article on site_day_line (org_id, article_id) where article_id is not null;

do $$
declare t text;
begin
  foreach t in array array['site_resource', 'site_resource_rate', 'site_day', 'site_day_line'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
grant select, insert, update on site_resource, site_resource_rate, site_day to hydra_app;
grant select, insert, delete on site_day_line to hydra_app;
select hydra_enable_history('site_resource');
select hydra_enable_history('site_resource_rate', 'resource_id');
select hydra_enable_history('site_day');
select hydra_enable_history('site_day_line', 'day_id');

-- Reading the sheets is its own right (FJ9): who writes or checks on site has it, and who follows the sites without writing on them.
insert into permission (id, description) values ('SITE_DAY_READ', 'Voir les fiches du jour de ses chantiers : personnes, engins, heures') on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select distinct r.id, 'SITE_DAY_READ' from role r
 where exists (select 1 from role_permission rp where rp.role_id = r.id and rp.permission_id in ('FIELD_CREATE', 'FIELD_CHECK'))
    or (r.org_id is null and r.code in ('DIRECTION', 'HSE', 'QA')) or r.code = 'OWNER'
on conflict (role_id, permission_id) do nothing;
delete from spring_session;

-- 4. An article named in a sheet, or on site, is used -------------------------------------------------------------------
create or replace view project_article_use with (security_invoker = true) as
select a.org_id, a.project_id, a.id as article_id,
       (select coalesce(sum(l.quantity), 0) from mkt_decompte_line l join mkt_decompte d on d.id = l.decompte_id and d.archived_at is null
         where l.org_id = a.org_id and l.article_id = a.id) as billed,
       (select coalesce(sum(w.done_quantity), 0) from site_work_done w where w.org_id = a.org_id and w.project_id = a.project_id and w.article_key = a.id::text) as laid,
       (select count(distinct k.doc_id) from cost_key k where k.org_id = a.org_id and k.article_id = a.id) as expenses,
       (select count(distinct s.contract_id) from sub_contract_line s join sub_contract c on c.id = s.contract_id and c.archived_at is null
         where s.org_id = a.org_id and s.article_id = a.id) as contracts,
       exists (select 1 from mkt_decompte_line l join mkt_decompte d on d.id = l.decompte_id and d.archived_at is null where l.org_id = a.org_id and l.article_id = a.id)
       or exists (select 1 from site_entry e where e.org_id = a.org_id and (e.article_id = a.id or e.asked_article_id = a.id))
       or exists (select 1 from cost_key k where k.org_id = a.org_id and k.article_id = a.id)
       or exists (select 1 from sub_contract_line s join sub_contract c on c.id = s.contract_id and c.archived_at is null
                   where s.org_id = a.org_id and s.article_id = a.id)
       or exists (select 1 from site_day_line d where d.org_id = a.org_id and d.article_id = a.id) as used
  from project_article a;
