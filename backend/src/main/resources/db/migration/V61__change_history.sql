-- F3 (S1, doc 36 §P3): the history of every change, written by the database itself.
-- * change_log: one row per inserted, updated or deleted row (before -> after, changed columns only).
-- * Who, why and where from are read from the connection context (TRA-01):
--     app.user_id  (set by TenantAwareDataSource for the logged-in user),
--     app.origin   ('API' or 'SYSTEM' set by TenantAwareDataSource, 'IMPORT' set by ChangeContext
--                   inside an import transaction; nothing set = 'SQL', a direct database change),
--     app.reason   (optional, ChangeContext.reason inside the transaction).
-- * Append-only (TRA-03): hydra_app may only read its company's rows; only the trigger writes.
-- * Every table in schema public records its changes, except the list in hydra_history_excluded().
--   HistoryCoverageTest fails if a new table has no history trigger and is not in that list.
-- Decision D131 (FOUNDATION-STEPS F3).

-- 1. The table ----------------------------------------------------------------------------
create table change_log (
    id          bigserial primary key,
    org_id      uuid,                                  -- null: change without company context (direct SQL)
    occurred_at timestamptz not null default now(),
    table_name  text not null,
    row_id      text,                                  -- the row's id (uuid or number), null for composite keys
    parent_id   text,                                  -- e.g. the purchase order of a purchase-order line
    op          text not null check (op in ('INSERT', 'UPDATE', 'DELETE')),
    before      jsonb,                                 -- UPDATE: old values of the changed columns only
    after       jsonb,                                 -- UPDATE: new values of the changed columns only
    user_id     uuid,
    reason      text,
    origin      text not null check (origin in ('API', 'IMPORT', 'SYSTEM', 'SQL')),
    db_user     text not null default session_user,
    tx_id       bigint not null default txid_current()
);
create index idx_change_log_row    on change_log (org_id, table_name, row_id);
create index idx_change_log_parent on change_log (org_id, table_name, parent_id);

-- 2. Rights: read-only for hydra_app, its own company only -----------------------------------
revoke all on change_log from public;
revoke insert, update, delete, truncate, references, trigger on change_log from hydra_app;
grant select on change_log to hydra_app;
revoke all on sequence change_log_id_seq from hydra_app;

alter table change_log enable row level security;
alter table change_log force row level security;
create policy tenant_read on change_log for select using (org_id = (select hydra_current_org()));
-- Only the trigger function (owned by the migration role) inserts; hydra_app has no insert right.
create policy trigger_insert on change_log for insert with check (true);

-- 3. The trigger function -------------------------------------------------------------------
-- Columns never compared (they change on every save or every login, and say nothing).
-- Columns masked (their value never goes into the history, only the fact that they changed).
create or replace function hydra_record_change()
  returns trigger
  language plpgsql
  security definer
  set search_path = public, pg_temp
as $$
declare
  ignored  constant text[] := array['updated_at', 'version', 'last_login_at', 'first_login_at'];
  masked   constant text[] := array['password_hash', 'token_hash'];
  parent_col text := nullif(tg_argv[0], '');
  old_row  jsonb := case when tg_op in ('UPDATE', 'DELETE') then to_jsonb(old) end;
  new_row  jsonb := case when tg_op in ('INSERT', 'UPDATE') then to_jsonb(new) end;
  any_row  jsonb := coalesce(new_row, old_row);
  v_before jsonb;
  v_after  jsonb;
  k        text;
  v_origin text := nullif(current_setting('app.origin', true), '');
begin
  if tg_op = 'UPDATE' then
    v_before := '{}'::jsonb;
    v_after  := '{}'::jsonb;
    for k in select jsonb_object_keys(new_row) loop
      if k = any(ignored) or (old_row -> k) is not distinct from (new_row -> k) then
        continue;
      end if;
      if k = any(masked) then
        v_before := v_before || jsonb_build_object(k, '***');
        v_after  := v_after  || jsonb_build_object(k, '***');
      else
        v_before := v_before || jsonb_build_object(k, old_row -> k);
        v_after  := v_after  || jsonb_build_object(k, new_row -> k);
      end if;
    end loop;
    if v_after = '{}'::jsonb then
      return null;                                     -- nothing really changed: no history row
    end if;
  else
    v_before := old_row;
    v_after  := new_row;
    foreach k in array masked loop
      if v_before ? k then v_before := jsonb_set(v_before, array[k], '"***"'); end if;
      if v_after  ? k then v_after  := jsonb_set(v_after,  array[k], '"***"'); end if;
    end loop;
  end if;

  insert into change_log (org_id, table_name, row_id, parent_id, op, before, after,
                          user_id, reason, origin)
  values (coalesce(case when tg_table_name = 'organization' then (any_row ->> 'id')::uuid end,
                   (any_row ->> 'org_id')::uuid,
                   hydra_current_org()),
          tg_table_name,
          any_row ->> 'id',
          case when parent_col is not null then any_row ->> parent_col end,
          tg_op,
          v_before,
          v_after,
          hydra_current_user(),
          nullif(current_setting('app.reason', true), ''),
          case when v_origin in ('API', 'IMPORT', 'SYSTEM') then v_origin else 'SQL' end);
  return null;
end $$;

-- No revoke needed: a trigger function cannot be called directly.

-- 4. Which tables record their changes ------------------------------------------------------
-- Excluded, each for a stated reason (keep in step with HistoryCoverageTest):
create or replace function hydra_history_excluded() returns text[]
  language sql immutable
as $$ select array[
  'change_log',                   -- the history itself
  'event_log', 'domain_event',    -- already append-only journals
  'flyway_schema_history',        -- migrations
  'spring_session', 'spring_session_attributes',   -- HTTP sessions, change on every request
  'password_token',               -- one-time secrets
  'ctl_account', 'ctl_line', 'ctl_st_account', 'ctl_st_line', 'ctl_recap'
                                  -- Contrôle Excel archive: rebuilt in bulk at each import (ctl_import records the import)
] $$;

-- Parent column for tables whose rows belong to a parent record (shown in the parent's history).
create or replace function pg_temp.hydra_parent_col(p_table text) returns text
  language sql immutable
as $$ select case p_table
  when 'purchase_order_line'    then 'purchase_order_id'
  when 'bon_livraison_line'     then 'bon_livraison_id'
  when 'facture_line'           then 'facture_id'
  when 'bordereau_line'         then 'version_id'
  when 'document_revision'      then 'document_id'
  when 'ticket_comment'         then 'ticket_id'
  when 'ticket_attachment'      then 'ticket_id'
  when 'groupement_member'      then 'groupement_id'
  when 'process_step_instance'  then 'instance_id'
  when 'project_member'         then 'project_id'
  when 'project_role_assignee'  then 'project_id'
  when 'user_role'              then 'user_id'
end $$;

-- A new table in a later migration records its history with one line:
--   select hydra_enable_history('my_table');                 or, for a child table,
--   select hydra_enable_history('my_line', 'my_parent_id');
create or replace function hydra_enable_history(p_table text, p_parent text default null)
  returns void
  language plpgsql
as $$
begin
  if p_parent is not null and not exists (select 1 from information_schema.columns
                                           where table_schema = 'public' and table_name = p_table
                                             and column_name = p_parent) then
    raise exception 'hydra_enable_history: %.% does not exist', p_table, p_parent;
  end if;
  execute format('drop trigger if exists hydra_history on %I', p_table);
  if p_parent is null then
    execute format('create trigger hydra_history after insert or update or delete on %I '
                   'for each row execute function hydra_record_change()', p_table);
  else
    execute format('create trigger hydra_history after insert or update or delete on %I '
                   'for each row execute function hydra_record_change(%L)', p_table, p_parent);
  end if;
end $$;
revoke all on function hydra_enable_history(text, text) from public;

do $$
declare t text; p text;
begin
  for t in select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace
            where n.nspname = 'public' and c.relkind = 'r'
              and c.relname <> all (hydra_history_excluded())
            order by 1
  loop
    p := pg_temp.hydra_parent_col(t);
    -- the parent column must really exist, otherwise record no parent
    if p is not null and not exists (select 1 from information_schema.columns
                                      where table_schema = 'public' and table_name = t and column_name = p) then
      p := null;
    end if;
    perform hydra_enable_history(t, p);
  end loop;
end $$;
