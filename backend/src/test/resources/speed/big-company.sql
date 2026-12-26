-- T187: makes one company big. Every record it has is copied with its links, so a page reads the same kind of work, many times more of it.
-- select big_company(<company>, <times the work>, <times the chantiers>, <times the articles>). Test databases only: it needs the owner of the database.
-- money: how many times the invoices and the payments (T211), as the work when not said. days: over how long the copies go back.
-- Work = requests, orders, deliveries, days, payments, bank lines... Its copies go back one day each, over a year.
create or replace function big_company(org uuid, work int, sites int, items int, money int default null, days int default 360) returns table (tab text, rows bigint) language plpgsql as $$
declare
  t record; c record; cols text; vals text; times int; made bigint; mine text;
  -- No company written in these: they belong to the record above them.
  child jsonb := '{"doc_folder":"project_id","project_member":"project_id","project_role_assignee":"project_id","project_process_template":"project_id","process_step_instance":"instance_id",
    "document_revision":"document_id","document_tag":"document_id","cash_movement_document":"movement_id","process_step_document":"step_instance_id"}';
  kept text[] := array['organization','app_user','user_role','known_device','permission','spring_session','spring_session_attributes','flyway_schema_history',
    'cash_pot','change_log','event_log','domain_event','notice_reader','notice_refusal','notice_sent','mobile_phone','phone_code','password_token','period_close','check_month','check_decision',
    'month_compare','company_list_item','company_profile','company_start_mark','control_pass','control_rule','cost_key','doc_number_series','item_code_counter',
    'item_family','item_trait','incompatible_role_pair','toxic_pair_override','money_alert_setting','money_alert_snooze','number_format','payment_mode_def',
    'process_template','process_template_step','process_version','process_version_step','doc_folder_template','folder_access','folder_access_default','purchase_tax','purchase_tax_value',
    'second_step','second_step_code','site_condition','site_test_measure','site_test_rule','starting_check','sub_advance_word','sub_wage_word','tag','tax_rate','tax_rate_use','tax_calendar_item',
    'withholding_settlement','bank_import_profile','article_test_need','let_model','sub_model','sub_model_version','sub_text_setting','mkt_interest_rate','mkt_stop_cause','role','role_permission','cash_count','cash_gap'];
  per_site text[] := array['project','ouvrage','bordereau_version','bordereau_line','project_member','project_role_assignee','project_article','project_start_skip','doc_folder','party','party_rib',
    'sub_contract','sub_contract_line','sub_contract_clause','sub_contract_check','sub_amendment','sub_amendment_line','sub_supply_term','sub_guarantee','mkt_market','mkt_caution','mkt_contract_card',
    'mkt_receipt_place','mkt_service_order','mkt_signed','mkt_signed_line','mkt_expected_date','mkt_retention_back','groupement','groupement_member','site_team','site_team_line','site_resource',
    'site_resource_rate','stock_location','project_process_template','machine_paper'];
  per_money text[] := array['cash_movement','payment_allocation','payment_withholding','payment_reason','payment_voucher','facture','facture_line','facture_tax','facture_situation','bank_line','bank_line_part'];
  per_item text[] := array['stock_item','item_alias','item_old_code','supplier_item_name'];
begin
  perform set_config('session_replication_role', 'replica', true);
  create temp table copied (id uuid primary key, times int not null) on commit drop;
  for t in select r.oid, r.relname::text as name from pg_class r where r.relkind = 'r' and r.relnamespace = 'public'::regnamespace
      and r.relname <> all (kept) and r.relname !~ '(_setting|^ctl_.*)$'
      and (child ? r.relname::text or exists (select 1 from pg_attribute a where a.attrelid = r.oid and a.attname = 'org_id')) order by child ? r.relname::text, r.relname loop
    times := case when t.name = any (per_site) then sites when t.name = any (per_item) then items when t.name = any (per_money) then coalesce(money, work) else work end;
    mine := case when child ? t.name then format('r.%I in (select id from copied)', child ->> t.name) else format('r.org_id = %L', org) end;
    if exists (select 1 from pg_attribute a where a.attrelid = t.oid and a.attname = 'id' and a.atttypid = 'uuid'::regtype) then
      execute format('insert into copied select id, %s from %I r where %s on conflict do nothing', times, t.name, mine);
    end if;
  end loop;
  create index on copied (id) include (times);
  create or replace function pg_temp.of(x uuid, k int) returns uuid language sql stable as
    'select coalesce((select md5(x::text || ((k - 1) % c.times + 1))::uuid from copied c where c.id = x), x)';

  for t in select r.oid, r.relname::text as name from pg_class r where r.relkind = 'r' and r.relnamespace = 'public'::regnamespace
      and r.relname <> all (kept) and r.relname !~ '(_setting|^ctl_.*)$'
      and (child ? r.relname::text or exists (select 1 from pg_attribute a where a.attrelid = r.oid and a.attname = 'org_id')) order by child ? r.relname::text, r.relname loop
    times := case when t.name = any (per_site) then sites when t.name = any (per_item) then items when t.name = any (per_money) then coalesce(money, work) else work end;
    mine := case when child ? t.name then format('r.%I in (select id from copied)', child ->> t.name) else format('r.org_id = %L', org) end;
    cols := null; vals := null;
    for c in
      select a.attname::text as name, a.atttypid::regtype::text as type, a.attidentity <> '' or coalesce(pg_get_expr(d.adbin, d.adrelid), '') like 'nextval%' as counted,
             exists (select 1 from pg_index i where i.indrelid = t.oid and i.indisunique and pg_get_indexdef(i.indexrelid) ~ ('[(, ]' || a.attname || '[), :]')) as single,
             exists (select 1 from pg_constraint k where k.conrelid = t.oid and k.contype = 'c' and a.attnum = any (k.conkey) and pg_get_constraintdef(k.oid) ~ 'ARRAY|~') as chosen
      from pg_attribute a left join pg_attrdef d on d.adrelid = a.attrelid and d.adnum = a.attnum
      where a.attrelid = t.oid and a.attnum > 0 and not a.attisdropped and a.attgenerated = '' order by a.attnum loop
      continue when c.counted;
      cols := concat_ws(', ', cols, quote_ident(c.name));
      vals := concat_ws(', ', vals, case
        when c.name = 'org_id' then 'r.org_id'
        when c.type = 'uuid' then format('pg_temp.of(r.%I, k)', c.name)
        when c.type = 'text' and c.single and not c.chosen and c.name !~ '(type|kind|status|currency)$' then format('r.%I || ''-'' || k', c.name)
        when c.type in ('integer', 'bigint') and c.single and times in (sites, items) then format('r.%I', c.name)
        when c.name = 'month' and times not in (sites, items) then 'r.month - (k % 12) * interval ''1 month'''
        when c.type in ('date', 'timestamp with time zone') and times not in (sites, items) then format('r.%I - (k %% %s) * interval ''1 day''', c.name, days)
        else format('r.%I', c.name) end);
    end loop;
    execute format('insert into %1$I (%2$s) select %3$s from %1$I r cross join generate_series(1, %4$s) k where %5$s on conflict do nothing', t.name, cols, vals, times, mine);
    get diagnostics made = row_count;
    if made > 0 then tab := t.name; rows := made; return next; end if;
  end loop;
  perform set_config('session_replication_role', 'origin', true);
end $$;
