-- V128 — T106 step 1 (docs/modules/process/circuits-configurables.md §2, CV1, D244): a request keeps the circuit it started with, to its end.
--   1. process_version, process_version_step: the steps of a circuit as they were on a day. Never changed. Same steps = same version;
--   2. every new request takes the version of its circuit, whoever starts it;
--   3. the requests that exist take today's steps: nobody kept the older ones.

-- 1. A version ------------------------------------------------------------------------------------------------------------
create table process_version (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  template_id uuid not null references process_template(id),
  steps_hash  text not null,
  created_at  timestamptz not null default now(),
  constraint uq_process_version unique (org_id, template_id, steps_hash)
);
create index ix_process_version_template on process_version (template_id);
comment on table process_version is 'A circuit as it was when a request started. The circuit in the settings may change; a version never does.';

create table process_version_step (
  id                  uuid primary key default gen_random_uuid(),
  org_id              uuid not null references organization(id),
  version_id          uuid not null references process_version(id),
  step_order          integer not null,
  step_key            text not null,
  name                text not null,
  assignee_role       text not null,
  requires_attachment boolean not null,
  approval_mode       text not null,
  due_days            integer,
  constraint uq_process_version_step unique (version_id, step_order)
);
create index ix_process_version_step_org on process_version_step (org_id, version_id);

do $$
declare t text;
begin
  foreach t in array array['process_version', 'process_version_step'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('revoke update, delete on %I from hydra_app', t);
    perform hydra_enable_history(t, case when t = 'process_version_step' then 'version_id' else 'template_id' end);
  end loop;
end $$;

-- 2. The version of a circuit now -----------------------------------------------------------------------------------------
-- The steps are read once, so a change made in the same second cannot mix two circuits.
create or replace function hydra_circuit_version(p_org uuid, p_template uuid) returns uuid language plpgsql as $$
declare
  steps   jsonb;
  hash    text;
  version uuid;
begin
  select coalesce(jsonb_agg(jsonb_build_object('step_order', s.step_order, 'step_key', s.step_key, 'name', s.name, 'assignee_role', s.assignee_role,
           'requires_attachment', s.requires_attachment, 'approval_mode', coalesce(s.approval_mode, 'ANY'), 'due_days', s.due_days) order by s.step_order), '[]')
    into steps from process_template_step s where s.template_id = p_template;
  hash := md5(steps::text);
  insert into process_version (org_id, template_id, steps_hash) values (p_org, p_template, hash) on conflict (org_id, template_id, steps_hash) do nothing returning id into version;
  if version is null then
    select v.id into version from process_version v where v.org_id = p_org and v.template_id = p_template and v.steps_hash = hash;
    return version;
  end if;
  insert into process_version_step (org_id, version_id, step_order, step_key, name, assignee_role, requires_attachment, approval_mode, due_days)
  select p_org, version, x.step_order, x.step_key, x.name, x.assignee_role, x.requires_attachment, x.approval_mode, x.due_days
    from jsonb_to_recordset(steps) as x(step_order integer, step_key text, name text, assignee_role text, requires_attachment boolean, approval_mode text, due_days integer);
  return version;
end $$;
grant execute on function hydra_circuit_version(uuid, uuid) to hydra_app;

alter table process_instance add column version_id uuid references process_version(id);

create or replace function hydra_request_circuit() returns trigger language plpgsql as $$
begin
  if tg_op = 'INSERT' then
    new.version_id := hydra_circuit_version(new.org_id, new.template_id);
  elsif new.version_id is distinct from old.version_id or new.template_id is distinct from old.template_id then
    raise exception 'REQUEST_CIRCUIT_FROZEN: une demande garde le circuit avec lequel elle a commencé' using errcode = 'P0001';
  end if;
  return new;
end $$;

-- 3. The requests that exist ----------------------------------------------------------------------------------------------
alter table process_instance disable trigger user;
update process_instance i set version_id = v.id
  from (select x.org_id, x.template_id, hydra_circuit_version(x.org_id, x.template_id) as id from (select distinct org_id, template_id from process_instance) x) v
 where v.org_id = i.org_id and v.template_id = i.template_id;
alter table process_instance enable trigger user;
alter table process_instance alter column version_id set not null;
create index ix_process_instance_version on process_instance (org_id, version_id);
create trigger process_instance_circuit before insert or update of version_id, template_id on process_instance for each row execute function hydra_request_circuit();
