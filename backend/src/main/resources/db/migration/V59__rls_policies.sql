-- F1 (core 1b): the database itself keeps companies apart.
-- * Role hydra_app (no login, no password here: the owner enables login in F2, see docs/core/DB-ROLES.md).
-- * One policy per table: rows are visible and writable only for hydra_current_org().
-- * Child tables without org_id follow their parent row (decision D129, FOUNDATION-STEPS F1).
-- Effect today: none for the live app, which connects as the table owner (BYPASSRLS on Supabase,
-- superuser on CI). It applies to hydra_app, which the app uses from F2 on.
-- TenantIsolationTest fails if a new table has no policy or is not in its decided list.

-- 1. The application role -----------------------------------------------------------------
do $$
begin
  if not exists (select 1 from pg_roles where rolname = 'hydra_app') then
    create role hydra_app nologin nosuperuser nobypassrls nocreatedb nocreaterole noinherit;
  end if;
end $$;

grant usage on schema public to hydra_app;
grant select, insert, update, delete on all tables in schema public to hydra_app;
grant usage, select on all sequences in schema public to hydra_app;
alter default privileges in schema public grant select, insert, update, delete on tables to hydra_app;
alter default privileges in schema public grant usage, select on sequences to hydra_app;

grant execute on function hydra_current_org()      to hydra_app;
grant execute on function hydra_current_user()     to hydra_app;
grant execute on function hydra_login_lookup(text) to hydra_app;

-- Reference and system tables: read-only or no access.
revoke all on flyway_schema_history from hydra_app;
revoke insert, update, delete on permission, incompatible_role_pair from hydra_app;

-- 2. Tables with org_id NOT NULL: strict isolation -----------------------------------------
do $$
declare t text;
begin
  for t in
    select c.table_name
      from information_schema.columns c
      join information_schema.tables tb
        on tb.table_schema = c.table_schema and tb.table_name = c.table_name and tb.table_type = 'BASE TABLE'
     where c.table_schema = 'public' and c.column_name = 'org_id' and c.is_nullable = 'NO'
     order by 1
  loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('drop policy if exists tenant_isolation on %I', t);
    execute format('create policy tenant_isolation on %I for all '
                   'using (org_id = (select hydra_current_org())) '
                   'with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;

-- 3. Tables with nullable org_id ------------------------------------------------------------
-- role, doc_folder_template, process_template: rows with org_id null are built-in and shared:
-- everyone reads them, nobody changes them through hydra_app.
do $$
declare t text;
begin
  foreach t in array array['role', 'doc_folder_template', 'process_template'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_read on %I for select '
                   'using (org_id is null or org_id = (select hydra_current_org()))', t);
    execute format('create policy tenant_write on %I for all '
                   'using (org_id = (select hydra_current_org())) '
                   'with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;

-- event_log: rows without org (system events) are never visible to a company.
alter table event_log enable row level security;
alter table event_log force row level security;
create policy tenant_isolation on event_log for all
  using (org_id = (select hydra_current_org()))
  with check (org_id = (select hydra_current_org()));

-- 4. organization: each company sees and updates only its own record ---------------------
-- Creating or deleting a company is a system action (system DataSource), never hydra_app.
alter table organization enable row level security;
alter table organization force row level security;
create policy tenant_read on organization for select using (id = (select hydra_current_org()));
create policy tenant_update on organization for update
  using (id = (select hydra_current_org())) with check (id = (select hydra_current_org()));

-- 5. Child tables without org_id: visible and writable when the parent row is ---------------
-- The parent's own policy applies inside the EXISTS, so the rule follows the parent.
create or replace function pg_temp.hydra_child_policy(p_child text, p_col text, p_parent text)
  returns void language plpgsql as $$
declare cond text := format('exists (select 1 from %I p where p.id = %I.%I)', p_parent, p_child, p_col);
begin
  execute format('alter table %I enable row level security', p_child);
  execute format('alter table %I force row level security', p_child);
  execute format('create policy tenant_isolation on %I for all using (%s) with check (%s)',
                 p_child, cond, cond);
end $$;

select pg_temp.hydra_child_policy('cash_movement_document',   'movement_id',      'cash_movement');
select pg_temp.hydra_child_policy('doc_folder',               'project_id',       'project');
select pg_temp.hydra_child_policy('document_revision',        'document_id',      'document');
select pg_temp.hydra_child_policy('document_tag',             'document_id',      'document');
select pg_temp.hydra_child_policy('folder_access',            'folder_id',        'doc_folder');
select pg_temp.hydra_child_policy('process_step_instance',    'instance_id',      'process_instance');
select pg_temp.hydra_child_policy('process_step_document',    'step_instance_id', 'process_step_instance');
select pg_temp.hydra_child_policy('project_member',           'project_id',       'project');
select pg_temp.hydra_child_policy('project_process_template', 'project_id',       'project');
select pg_temp.hydra_child_policy('project_role_assignee',    'project_id',       'project');
select pg_temp.hydra_child_policy('user_role',                'user_id',          'app_user');

-- Children of shared parents: read follows the parent (built-in rows included),
-- writes only under the company's own parent rows.
alter table process_template_step enable row level security;
alter table process_template_step force row level security;
create policy tenant_read on process_template_step for select
  using (exists (select 1 from process_template p where p.id = process_template_step.template_id));
create policy tenant_write on process_template_step for all
  using (exists (select 1 from process_template p where p.id = process_template_step.template_id
                   and p.org_id = (select hydra_current_org())))
  with check (exists (select 1 from process_template p where p.id = process_template_step.template_id
                        and p.org_id = (select hydra_current_org())));

alter table role_permission enable row level security;
alter table role_permission force row level security;
create policy tenant_read on role_permission for select
  using (exists (select 1 from role p where p.id = role_permission.role_id));
create policy tenant_write on role_permission for all
  using (exists (select 1 from role p where p.id = role_permission.role_id
                   and p.org_id = (select hydra_current_org())))
  with check (exists (select 1 from role p where p.id = role_permission.role_id
                        and p.org_id = (select hydra_current_org())));

-- 6. Views run with the caller's rights, so the policies above apply to them ---------------
do $$
declare v text;
begin
  for v in select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace
            where n.nspname = 'public' and c.relkind = 'v'
  loop
    execute format('alter view %I set (security_invoker = true)', v);
  end loop;
end $$;

-- Not covered on purpose (TenantIsolationTest keeps this list):
-- permission, incompatible_role_pair (reference, read-only), flyway_schema_history (no access),
-- spring_session, spring_session_attributes (read before login, see DB-ROLES.md).
