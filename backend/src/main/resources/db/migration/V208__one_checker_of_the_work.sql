-- T315 (docs/modules/saisies-terrain.md R12): the work of the site waits for one person with a name. Before, it waited for all those who may check it, up to nine:
-- work that waits for nine people waits for nobody, and each of them read another number. The others may still check; nothing is taken from them.
-- The person is chosen like the others of the chantier (project_role_assignee, code WORK_CHECK, with a replacement). Nobody chosen, or he is away or may not
-- check: HYDRA takes who follows the works, the oldest member of the chantier first; the gérant only when there is nobody else. The gérant still reads all of it,
-- as he reads all the approvals (D155), but it does not wait for him.
create function hydra_work_turn(p_project uuid) returns uuid language sql stable as $$
  select u.id
    from project p join app_user u on u.org_id = p.org_id and u.is_active and (u.absent_until is null or u.absent_until < current_date)
    left join project_role_named n on n.project_id = p.id and n.role_code = 'WORK_CHECK'
    left join project_member m on m.project_id = p.id and m.user_id = u.id
   where p.id = p_project and hydra_can_check_entry(p.id, 'WORK', u.id)
   order by case when u.id = n.user_id then 0 when u.id = n.substitute_user_id then 1 when u.is_owner then 9
                 when hydra_holds_role(p.id, u.id, 'CONDUCTEUR') then 2 when hydra_holds_role(p.id, u.id, 'METREUR') then 3
                 when hydra_holds_role(p.id, u.id, 'CHEF_PROJET') then 4 else 5 end,
            m.user_id is null, m.created_at, u.created_at, u.id
   limit 1
$$;
comment on function hydra_work_turn(uuid) is 'The one person who checks the work of this chantier today (T315).';
