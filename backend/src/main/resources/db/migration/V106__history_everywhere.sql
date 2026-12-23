-- V106 — T83 (docs/modules/platform/historique.md, D211): « Historique » on every page.
-- The changes were already recorded (V61). Here each line learns the record it belongs to, so its page can show it, also once the line is deleted.

-- 1. A row without an id of its own (a member of a chantier) is named by the column given as second argument. The rest is V61, unchanged.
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
          coalesce(any_row ->> 'id', case when tg_nargs > 1 then any_row ->> tg_argv[1] end),
          case when parent_col is not null then any_row ->> parent_col end,
          tg_op,
          v_before,
          v_after,
          hydra_current_user(),
          nullif(current_setting('app.reason', true), ''),
          case when v_origin in ('API', 'IMPORT', 'SYSTEM') then v_origin else 'SQL' end);
  return null;
end $$;

drop trigger if exists hydra_history on project_member;
create trigger hydra_history after insert or update or delete on project_member
  for each row execute function hydra_record_change('project_id', 'user_id');

-- 2. The parent of each line: for the next changes, and for those already recorded. No old value is touched, only the link.
do $$
declare
  link  text[];
  links constant text[][] := array[
    ['cash_movement_document', 'movement_id'], ['payment_allocation', 'movement_id'], ['payment_voucher', 'movement_id'], ['cost_key', 'movement_id'],
    ['party_rib', 'party_id'], ['item_alias', 'item_id'], ['role_permission', 'role_id'], ['site_media', 'entry_id'],
    ['cash_batch_line', 'batch_id'], ['cash_batch_document', 'batch_id'],
    ['sub_contract_line', 'contract_id'], ['sub_amendment', 'contract_id'], ['sub_attachment', 'contract_id'], ['sub_charge', 'contract_id'],
    ['sub_amendment_line', 'amendment_id'], ['sub_attachment_line', 'attachment_id'],
    ['mkt_decompte', 'market_id'], ['mkt_decompte_line', 'decompte_id']];
begin
  foreach link slice 1 in array links loop
    perform hydra_enable_history(link[1], link[2]);
    -- a creation or a deletion holds the whole row
    update change_log l set parent_id = coalesce(l.after, l.before) ->> link[2]
     where l.table_name = link[1] and l.parent_id is null and l.op <> 'UPDATE';
  end loop;
end $$;

-- A change holds the changed columns only: its parent is the one of the creation or deletion of the same row.
update change_log l set parent_id = w.parent_id
  from (select table_name, row_id, max(parent_id) as parent_id from change_log
         where op <> 'UPDATE' and parent_id is not null and row_id is not null group by table_name, row_id) w
 where l.op = 'UPDATE' and l.parent_id is null and w.table_name = l.table_name and w.row_id = l.row_id;

update change_log set row_id = coalesce(after, before) ->> 'user_id' where table_name = 'project_member' and row_id is null and op <> 'UPDATE';
