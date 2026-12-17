-- F7 (doc 36 P10 + P4): purchase orders (BC) go through the same visa engine as payments. Decision D135.
-- * New BC status PENDING_APPROVAL (« En visa »): a BC from 5 000 TND waits for its visas before it is CONFIRMED.
-- * System rule PURCHASE_ORDER_APPROVAL: from 5 000 TND, visa by the chef de projet, then by Direction.
--   Below the threshold no rule matches and the BC is confirmed directly, as before.
--   The threshold can be changed per chantier (project_process_template.amount_threshold_override) and per
--   company (copy of the template in the process builder, lower priority wins).

-- 1. BC status ---------------------------------------------------------------------------
-- The V32 check was declared inline; drop it whatever name it got.
do $$
declare c text;
begin
  for c in select conname from pg_constraint
            where conrelid = 'purchase_order'::regclass and contype = 'c'
              and pg_get_constraintdef(oid) like '%status%'
  loop
    execute format('alter table purchase_order drop constraint %I', c);
  end loop;
end $$;
alter table purchase_order add constraint purchase_order_status_check
  check (status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED', 'CANCELLED', 'CLOSED'));

-- 2. The BC visa rule (system template, shared by every company) ------------------------
insert into process_template (key, name, org_id, active, subject_type, conditions, priority, description)
select 'PURCHASE_ORDER_APPROVAL', 'Visa des bons de commande', null, true, 'PURCHASE_ORDER',
       '{"amount_min": 5000}'::jsonb, 1000,
       'Bon de commande à partir de 5 000 TND : visa du chef de projet, puis de la Direction.'
 where not exists (select 1 from process_template where key = 'PURCHASE_ORDER_APPROVAL' and org_id is null);

insert into process_template_step (template_id, step_order, step_key, name, assignee_role, requires_attachment)
select t.id, s.step_order, s.step_key, s.name, s.assignee_role, false
  from (values
      (1, 'VISA_CHEF_PROJET', 'Visa chef de projet', 'CHEF_PROJET'),
      (2, 'VISA_DIRECTION',   'Visa Direction',      'DIRECTION')
  ) as s(step_order, step_key, name, assignee_role)
  cross join process_template t
 where t.key = 'PURCHASE_ORDER_APPROVAL' and t.org_id is null
on conflict (template_id, step_order) do nothing;
