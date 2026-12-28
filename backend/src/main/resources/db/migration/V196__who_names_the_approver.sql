-- V196 — D351 (docs/modules/process/README.md, « Qui nomme la personne qui valide »).
-- The step of the gérant goes to the gérant or to a person the gérant named. Nobody names themselves. An approval belongs to one payment: amount, person, chantier.

-- 1. Who named the person of a role on a chantier. stopped_at: this name no longer counts, it waits for the gérant. The row stays readable.
alter table project_role_assignee add column if not exists named_by uuid references app_user(id);
alter table project_role_assignee add column if not exists stopped_at timestamptz;
comment on column project_role_assignee.named_by is 'Who named this person (null: before V196 and not found in the journal).';
comment on column project_role_assignee.stopped_at is 'Since when this name no longer counts: the gérant has to confirm it or to choose somebody. Null: it counts.';

-- The only place to read who is named: every reader uses this view, never the table.
create or replace view project_role_named with (security_invoker = true) as
  select id, project_id, role_code, user_id, substitute_user_id from project_role_assignee where stopped_at is null;
comment on view project_role_named is 'The persons and replacements that count for the circuits (V196).';
grant select on project_role_named to hydra_app;

-- 2. What was asked, kept with the approval: the payment made is the one asked, or it does not leave.
alter table process_instance add column if not exists asked_amount numeric(18,3);
alter table process_instance add column if not exists asked_party_id uuid references party(id);
comment on column process_instance.asked_amount is 'A payment: the amount approved. The payment does not leave with another one.';
comment on column process_instance.asked_party_id is 'A payment: the person approved. Null: a payment without a name.';

-- 3. What is already there.
update project_role_assignee a set named_by = e.user_id
  from (select distinct on (entity_id, upper(details ->> 'roleCode')) entity_id, upper(details ->> 'roleCode') as role_code, user_id
          from event_log where action = 'PROJECT_ROLE_ASSIGNED' and entity_type = 'project_role_assignee' and user_id is not null
         order by entity_id, upper(details ->> 'roleCode'), id desc) e
 where a.named_by is null and e.entity_id = a.project_id and e.role_code = upper(a.role_code);

update project_role_assignee a set stopped_at = now()
  from project p
 where p.id = a.project_id and a.stopped_at is null
   and not exists (select 1 from app_user g where g.id = a.named_by and g.is_owner)
   and (upper(a.role_code) = 'OWNER' and exists (select 1 from app_user u where u.id in (a.user_id, a.substitute_user_id) and not u.is_owner)
        or a.named_by in (a.user_id, a.substitute_user_id));

-- A running step held by somebody who has neither the role nor a name that counts goes back to the gérant. Only when it is the step of the gérant,
-- or when the journal or a stopped name says where the person comes from.
with held as (
  select s.id, i.org_id, (select g.id from app_user g where g.org_id = i.org_id and g.is_owner and g.is_active order by g.email limit 1) as gerant
    from process_step_instance s join process_instance i on i.id = s.instance_id and i.status = 'RUNNING'
    join app_user u on u.id = s.assignee_user_id and not u.is_owner
    left join lateral (select g.is_owner from event_log e left join app_user g on g.id = e.user_id
                        where e.action = 'PROCESS_STEP_REASSIGNED' and e.entity_id = s.id and e.details ->> 'toUserId' = s.assignee_user_id::text order by e.id desc limit 1) given on true
   where s.status = 'PENDING' and not coalesce(given.is_owner, false) and not hydra_holds_role(i.project_id, u.id, s.assignee_role)
     and not exists (select 1 from project_role_named n where n.project_id = i.project_id and upper(n.role_code) = upper(s.assignee_role) and u.id in (n.user_id, n.substitute_user_id))
     and (upper(s.assignee_role) = 'OWNER' or given.is_owner is not null
          or exists (select 1 from project_role_assignee n where n.stopped_at is not null and n.project_id = i.project_id and upper(n.role_code) = upper(s.assignee_role) and u.id in (n.user_id, n.substitute_user_id)))
), back as (
  update process_step_instance s set assignee_user_id = h.gerant, note = concat_ws(' ', 'Revenu au gérant : c''est lui qui nomme la personne de cette étape.', s.note)
    from held h where h.id = s.id and h.gerant is not null returning s.id, h.org_id
)
insert into event_log (org_id, user_id, action, entity_type, entity_id, details) select org_id, null, 'STEP_BACK_TO_GERANT', 'process_step_instance', id, '{"why":"V196"}'::jsonb from back;

update process_instance i set asked_amount = m.amount, asked_party_id = m.party_id
  from cash_movement m
 where i.subject_type = 'CASH_MOVEMENT' and i.status = 'RUNNING' and i.asked_amount is null and m.id = i.subject_id and m.process_instance_id = i.id;

create index if not exists idx_process_instance_asked_party on process_instance (asked_party_id) where asked_party_id is not null;
create index if not exists idx_project_role_assignee_named_by on project_role_assignee (named_by) where named_by is not null;
