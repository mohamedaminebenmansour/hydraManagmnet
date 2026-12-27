-- V184 — T228, T234, T235 (docs/modules/field/semaine.md, D314): « La semaine ». What a chantier promises for a week: the work, who does it, which days, what is
-- missing before it can start, and at the end done, partly done or not done with its cause. One paper of the Monday, not a planning software.
create table site_week_task (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  week         date not null check (extract(isodow from week) = 1),
  what         text not null check (length(trim(what)) between 3 and 200),
  article_id   uuid references project_article(id),
  team_id      uuid references site_team(id),
  contract_id  uuid references sub_contract(id),
  days         smallint not null check (days between 1 and 127),          -- one bit per day, Monday = 1
  quantity     numeric(18,4) check (quantity > 0),
  uom          text check (length(uom) <= 20),
  missing      text check (length(trim(missing)) between 3 and 200),
  missing_by   uuid references app_user(id),
  result       text check (result in ('DONE', 'PART', 'NOT')),
  cause        text check (length(trim(cause)) between 2 and 80),
  result_by    uuid references app_user(id),
  result_at    timestamptz,
  copied_from  uuid references site_week_task(id) on delete set null,
  version      integer not null default 0,
  created_by   uuid not null references app_user(id),
  updated_by   uuid references app_user(id),
  created_at   timestamptz not null default now(),
  updated_at   timestamptz,
  constraint ck_site_week_task_who check (team_id is null or contract_id is null),
  constraint ck_site_week_task_result check ((result is null) = (result_at is null) and (result in ('PART', 'NOT')) = (cause is not null) or (result is null and result_at is null and cause is null)),
  constraint uq_site_week_task_copy unique (org_id, copied_from)
);
comment on table site_week_task is 'One promise of the week of a chantier. The quantity really done is read from the entries of the site, never typed here.';
create index ix_site_week_task_week on site_week_task (org_id, project_id, week);
create index ix_site_week_task_team on site_week_task (team_id) where team_id is not null;
create index ix_site_week_task_contract on site_week_task (contract_id) where contract_id is not null;
alter table site_week_task enable row level security;
alter table site_week_task force row level security;
create policy tenant_isolation on site_week_task for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update, delete on site_week_task to hydra_app;
select hydra_enable_history('site_week_task', 'project_id');

-- The causes of a promise not kept are a short list of the company, like the others.
alter table company_list_item drop constraint company_list_item_list_check;
alter table company_list_item add constraint company_list_item_list_check check (list in ('TEST', 'CLAUSE', 'LOSS_CAUSE', 'EXTRA_CAUSE', 'BRAND_REASON', 'WEEK_CAUSE'));
