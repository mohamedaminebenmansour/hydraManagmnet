-- V151 — T162 (docs/modules/field/equipe.md, D276): the chef d'équipe exists.
--   1. the ready role TEAM_LEAD, and the right name of CHEF_CHANTIER;
--   2. site_team and site_team_line: a name, who leads it, who replaces them, trades with numbers;
--   3. a sheet of the day belongs to a team, or to the whole chantier (team_id null, as before).

-- The code is not the slug of a French label: a company may already have its own role « Chef équipe », and a code is said once.
-- 1. Role ---------------------------------------------------------------------------------------------------------------
insert into role (org_id, code, label, scope_type)
select null::uuid, 'TEAM_LEAD', 'Chef d''équipe', 'ASSIGNED' where not exists (select 1 from role where org_id is null and code = 'TEAM_LEAD');
insert into role_permission (role_id, permission_id)
select r.id, p.id from role r cross join (values ('PROJECT_READ'), ('SITE_DAY_READ'), ('FIELD_CREATE'), ('PAPER_SEND'), ('TICKET_READ'), ('TICKET_WRITE')) as p(id)
 where r.org_id is null and r.code = 'TEAM_LEAD'
on conflict (role_id, permission_id) do nothing;
update role set label = 'Chef de chantier' where org_id is null and code = 'CHEF_CHANTIER';

-- 2. Teams ---------------------------------------------------------------------------------------------------------------
create table site_team (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  name         text not null check (length(trim(name)) between 2 and 60),
  chief_id     uuid references app_user(id),
  deputy_id    uuid references app_user(id),
  archived_at  timestamptz,
  version      integer not null default 0,
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  updated_by   uuid references app_user(id),
  updated_at   timestamptz,
  constraint chk_site_team_deputy check (deputy_id is null or deputy_id is distinct from chief_id)
);
comment on column site_team.chief_id is 'Who leads the team and writes its sheet of the day. Empty = nobody yet.';
create unique index uq_site_team_name on site_team (org_id, project_id, lower(name)) where archived_at is null;
create index ix_site_team_chief on site_team (org_id, chief_id) where chief_id is not null and archived_at is null;
create index ix_site_team_deputy on site_team (org_id, deputy_id) where deputy_id is not null and archived_at is null;

create table site_team_line (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  team_id      uuid not null references site_team(id),
  position     smallint not null check (position between 1 and 100),
  resource_id  uuid not null references site_resource(id),
  quantity     numeric(18,4) not null check (quantity > 0 and quantity <= 500)
);
comment on table site_team_line is 'A trade and a number, never the name of a person (OM1).';
create index ix_site_team_line_team on site_team_line (org_id, team_id, position);
create index ix_site_team_line_resource on site_team_line (org_id, resource_id);

do $$
declare t text;
begin
  foreach t in array array['site_team', 'site_team_line'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
grant select, insert, update on site_team to hydra_app;
grant select, insert, delete on site_team_line to hydra_app;
select hydra_enable_history('site_team');
select hydra_enable_history('site_team_line', 'team_id');

-- 3. The sheet of a team ---------------------------------------------------------------------------------------------------
alter table site_day add column team_id uuid references site_team(id);
comment on column site_day.team_id is 'The team this sheet is for. Empty = the whole chantier.';
drop index uq_site_day;
create unique index uq_site_day on site_day (org_id, project_id, day, coalesce(team_id, '00000000-0000-0000-0000-000000000000'::uuid));
create index ix_site_day_team on site_day (org_id, team_id, day desc) where team_id is not null;
