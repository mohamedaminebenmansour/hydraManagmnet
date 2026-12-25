-- V152 — T163 (docs/modules/process/circuit-par-taille.md, D277): a circuit that fits each company.
--   1. the way of a circuit, and up to which amount a level decides alone;
--   2. a version keeps both: a request that has started keeps its circuit (D244);
--   3. a step says why it was opened or passed over, and how long nobody answered;
--   4. the size the company chose. Null: nothing chosen, everything works as before.

-- 1. The way ---------------------------------------------------------------------------------------------------------------
-- Null: every step in its order, as before. MANUAL: every level that somebody holds signs. HYBRID: it stops at the first who may decide.
-- AUTOMATIC: without doubt and under the limit nobody is asked. Never for what spends money (VA1).
alter table process_template
  add column way text check (way in ('AUTOMATIC', 'HYBRID', 'MANUAL')),
  add constraint ck_process_template_money_way check (way is distinct from 'AUTOMATIC' or coalesce(subject_type, '') not in ('CASH_PAYMENT', 'CASH_MOVEMENT', 'PURCHASE_ORDER'));
alter table process_template_step add column decide_upto numeric(18,3) check (decide_upto > 0);

-- 2. The version -----------------------------------------------------------------------------------------------------------
alter table process_version add column way text;
alter table process_version_step add column decide_upto numeric(18,3);

-- A circuit without a way and without a limit gives the same hash as in V128, so its version of before is found again.
create or replace function hydra_circuit_version(p_org uuid, p_template uuid) returns uuid language plpgsql as $$
declare
  steps   jsonb;
  hash    text;
  version uuid;
  mode    text;
begin
  select t.way into mode from process_template t where t.id = p_template;
  select coalesce(jsonb_agg(jsonb_build_object('step_order', s.step_order, 'step_key', s.step_key, 'name', s.name, 'assignee_role', s.assignee_role,
           'requires_attachment', s.requires_attachment, 'approval_mode', coalesce(s.approval_mode, 'ANY'), 'due_days', s.due_days)
           || case when s.decide_upto is null then '{}'::jsonb else jsonb_build_object('decide_upto', s.decide_upto) end order by s.step_order), '[]')
    into steps from process_template_step s where s.template_id = p_template;
  hash := md5(steps::text || coalesce('|' || mode, ''));
  insert into process_version (org_id, template_id, steps_hash, way) values (p_org, p_template, hash, mode) on conflict (org_id, template_id, steps_hash) do nothing returning id into version;
  if version is null then
    select v.id into version from process_version v where v.org_id = p_org and v.template_id = p_template and v.steps_hash = hash;
    return version;
  end if;
  insert into process_version_step (org_id, version_id, step_order, step_key, name, assignee_role, requires_attachment, approval_mode, due_days, decide_upto)
  select p_org, version, x.step_order, x.step_key, x.name, x.assignee_role, x.requires_attachment, x.approval_mode, x.due_days, x.decide_upto
    from jsonb_to_recordset(steps) as x(step_order integer, step_key text, name text, assignee_role text, requires_attachment boolean, approval_mode text, due_days integer, decide_upto numeric);
  return version;
end $$;

-- 3. The step --------------------------------------------------------------------------------------------------------------
-- late_stage: 0 nothing, 1 reminded, 2 given to the replacement, 3 sent to the level above. Silence is never a yes.
alter table process_step_instance
  add column note text,
  add column late_stage smallint not null default 0 check (late_stage between 0 and 3),
  add column late_at timestamptz;

-- The ready payment circuits (V149) sign at every level: money is never decided by a delay or a limit of this page.
update process_template set way = 'MANUAL' where key like 'PAY\_%' and org_id is not null;

-- 4. The company -----------------------------------------------------------------------------------------------------------
alter table company_profile add column company_size text check (company_size in ('PETITE', 'MOYENNE', 'STRUCTUREE'));
