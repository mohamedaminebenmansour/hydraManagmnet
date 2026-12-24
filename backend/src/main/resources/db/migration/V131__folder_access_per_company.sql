-- V131 — T119 (docs/modules/document/acces-dossiers.md, D247): each company says who opens which folder.
--   1. folder_access_default: the choice of the company, for its chantiers of today and of tomorrow. No row = the values of HYDRA;
--   2. the folder « Bordereaux et DQE » of each chantier follows the right « Voir les prix du client ».

-- 1. The choice of the company --------------------------------------------------------------------------------------------
create table folder_access_default (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  folder_code  text not null,
  role_code    text not null,
  can_read     boolean not null default true check (can_read),
  can_upload   boolean not null default false,
  can_download boolean not null default false,
  can_approve  boolean not null default false,
  can_delete   boolean not null default false,
  updated_by   uuid references app_user(id),
  updated_at   timestamptz not null default now(),
  constraint uq_folder_access_default unique (org_id, folder_code, role_code)
);
comment on table folder_access_default is 'Who opens a folder, by role, for the whole company. A role without a row does not open it. A folder code without a row keeps the values of HYDRA (FolderDefaults).';

alter table folder_access_default enable row level security;
alter table folder_access_default force row level security;
create policy tenant_isolation on folder_access_default for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update, delete on folder_access_default to hydra_app;
select hydra_enable_history('folder_access_default');

-- 2. Folders that exist already -------------------------------------------------------------------------------------------
-- Who opened 02_TECH and sees the prices of the client keeps the folder, with the same rights. A folder that has its own rows is left alone.
create temporary table price_folder on commit drop as
select f.id, f.parent_id, p.org_id
  from doc_folder f join project p on p.id = f.project_id
 where f.code = '02_TECH.BORDEREAUX'
   and not exists (select 1 from folder_access a where a.folder_id = f.id)
   and exists (select 1 from folder_access a where a.folder_id = f.parent_id);

insert into folder_access (folder_id, role_code, user_id, can_read, can_upload, can_download, can_approve, can_delete, granted_by)
select f.id, a.role_code, a.user_id, a.can_read, a.can_upload, a.can_download, a.can_approve, a.can_delete, a.granted_by
  from price_folder f join folder_access a on a.folder_id = f.parent_id
 where a.role_code = 'OWNER'
    or exists (select 1 from role r join role_permission rp on rp.role_id = r.id
                where r.code = a.role_code and (r.org_id is null or r.org_id = f.org_id) and rp.permission_id = 'CLIENT_PRICE_READ')
    or exists (select 1 from user_role ur join role_permission rp on rp.role_id = ur.role_id
                where ur.user_id = a.user_id and rp.permission_id = 'CLIENT_PRICE_READ');

insert into folder_access (folder_id, role_code, can_read, can_upload, can_download, can_approve, can_delete)
select f.id, 'OWNER', true, true, true, true, true from price_folder f
 where not exists (select 1 from folder_access a where a.folder_id = f.id and a.role_code = 'OWNER');
