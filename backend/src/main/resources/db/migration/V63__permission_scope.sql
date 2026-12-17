-- F5 (S3, doc 36 §P2 SEC-02 / SEC-03): permissions by tool and scope. Decision D133 (FOUNDATION-STEPS F5).
-- * The role's scope decides who sees a chantier: a role with scope_type 'ALL' (Toute la société) gives its
--   permissions on every chantier of the company; a role with 'ASSIGNED' (Chantiers affectés) only on the
--   chantiers where the person is a member. The company owner sees everything.
-- * Two permissions replace the checks by role name (BE-12): PROCESS_ADMIN, PARTY_ADMIN.
-- * Direction sees all chantiers (ROLES-AND-ACCESS.md §3). New role template « Comptable externe ».

-- 1. One rule for « can this person see this chantier for this permission » --------------
-- Invoker rights: RLS still keeps every company to its own rows.
create or replace function hydra_sees_project(p_project uuid, p_user uuid, p_perm text)
  returns boolean
  language sql stable
as $$
  select p_project is not null and p_user is not null and (
       exists (select 1 from app_user u where u.id = p_user and u.is_owner)
    or exists (select 1
                 from user_role ur
                 join role r on r.id = ur.role_id and r.scope_type = 'ALL'
                 join role_permission rp on rp.role_id = r.id and rp.permission_id = p_perm
                where ur.user_id = p_user)
    or exists (select 1 from project_member pm where pm.project_id = p_project and pm.user_id = p_user))
$$;
grant execute on function hydra_sees_project(uuid, uuid, text) to hydra_app;

-- 2. Permissions that replace « hasRole('OWNER') » ------------------------------------------
insert into permission (id, description) values
 ('PROCESS_ADMIN', 'Configurer les circuits d''approbation et les rôles par chantier'),
 ('PARTY_ADMIN',   'Voir les doublons de tiers et les fusionner')
on conflict (id) do nothing;

-- Given to every OWNER role (system and company copies): today only the owner can do these.
insert into role_permission (role_id, permission_id)
select r.id, p.id
  from role r cross join permission p
 where r.code = 'OWNER' and p.id in ('PROCESS_ADMIN', 'PARTY_ADMIN')
on conflict (role_id, permission_id) do nothing;

-- 3. Direction sees all chantiers ---------------------------------------------------------
update role set scope_type = 'ALL' where code = 'DIRECTION';

-- 4. Role template « Comptable externe »: read and download only, every chantier ------------
insert into role (org_id, code, label, scope_type)
select null::uuid, 'COMPTABLE_EXT', 'Comptable externe (lecture seule)', 'ALL'
 where not exists (select 1 from role r where r.org_id is null and r.code = 'COMPTABLE_EXT');

insert into role_permission (role_id, permission_id)
select r.id, p.id
  from role r join permission p on p.id in ('PROJECT_READ', 'CASH_READ', 'STOCK_VIEW', 'TICKET_READ',
                                            'DOCUMENT_READ', 'DOCUMENT_DOWNLOAD', 'CTL_READ', 'AUDIT_VIEW')
 where r.org_id is null and r.code = 'COMPTABLE_EXT'
on conflict (role_id, permission_id) do nothing;
