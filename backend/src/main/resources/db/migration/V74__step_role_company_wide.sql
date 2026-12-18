-- V74 — who holds a role for an approval step on a chantier: a member of the chantier with this role, or anybody of the
-- same company whose role covers « Toute la société » (F5, D133: role.scope_type = 'ALL'). Before this, the treasurer had
-- to be added to each chantier, and nobody but the gérant could act on « Siège », which has no members.
create or replace function hydra_holds_role(p_project uuid, p_user uuid, p_role text)
  returns boolean
  language sql stable
as $$
  select p_project is not null and p_user is not null and p_role is not null and exists (
    select 1
      from project p
      join app_user u on u.id = p_user and u.org_id = p.org_id and coalesce(u.is_active, true)
      join user_role ur on ur.user_id = u.id
      join role r on r.id = ur.role_id and r.code = p_role
     where p.id = p_project
       and (r.scope_type = 'ALL'
            or exists (select 1 from project_member pm where pm.project_id = p.id and pm.user_id = u.id)))
$$;
grant execute on function hydra_holds_role(uuid, uuid, text) to hydra_app;
