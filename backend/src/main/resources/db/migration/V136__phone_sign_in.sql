-- V136 — T128 (docs/modules/user/connexion-telephone.md, D255): a phone of the site stays signed in, and the office can stop it.
-- Without a row in mobile_setting a phone stays signed in 30 days after its last contact.

-- 1. « Last seen » is not a change of the record. The rest is V133, unchanged.
create or replace function hydra_record_change()
  returns trigger
  language plpgsql
  security definer
  set search_path = public, pg_temp
as $$
declare
  ignored  constant text[] := array['updated_at', 'version', 'last_login_at', 'first_login_at', 'last_step', 'last_seen_at'];
  masked   constant text[] := array['password_hash', 'token_hash', 'secret_box', 'code_hash'];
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

-- 2. The choice of the company.
create table mobile_setting (
  org_id         uuid primary key references organization(id),
  signed_in_days int not null default 30 check (signed_in_days between 1 and 90),
  updated_by     uuid references app_user(id),
  updated_at     timestamptz not null default now()
);

-- 3. One row for each phone where a person signed in. token_hash: a print that also holds the password, so a new password stops the phone.
create table mobile_phone (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  user_id      uuid not null references app_user(id),
  name         text not null check (length(name) between 1 and 80),
  token_hash   text not null,
  created_at   timestamptz not null default now(),
  last_seen_at timestamptz not null default now(),
  revoked_at   timestamptz,
  revoked_by   uuid references app_user(id)
);
create index ix_mobile_phone_user on mobile_phone (user_id);
create index ix_mobile_phone_org on mobile_phone (org_id, last_seen_at desc);

do $$
declare t text;
begin
  foreach t in array array['mobile_setting', 'mobile_phone'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;

grant select, insert, update on mobile_setting, mobile_phone to hydra_app;

-- 4. Read before the company is known, like hydra_login_lookup (V58). No row for a phone stopped or silent for too long.
create function hydra_phone_lookup(p_phone uuid)
  returns table (user_id uuid, org_id uuid, email text, password_hash text, token_hash text, seen_long_ago boolean)
  language sql stable security definer
  set search_path = public, pg_temp
as $$
  select u.id, u.org_id, u.email, u.password_hash, m.token_hash, m.last_seen_at < now() - interval '1 hour'
    from mobile_phone m
    join app_user u on u.id = m.user_id and u.org_id = m.org_id
    left join mobile_setting s on s.org_id = m.org_id
   where m.id = p_phone and m.revoked_at is null and u.is_active
     and m.last_seen_at > now() - make_interval(days => coalesce(s.signed_in_days, 30))
$$;

revoke all on function hydra_phone_lookup(uuid) from public;
do $$
declare r text;
begin
  foreach r in array array['anon', 'authenticated', 'service_role'] loop
    if exists (select 1 from pg_roles where rolname = r) then
      execute format('revoke all on function hydra_phone_lookup(uuid) from %I', r);
    end if;
  end loop;
end $$;
grant execute on function hydra_phone_lookup(uuid) to hydra_app;
