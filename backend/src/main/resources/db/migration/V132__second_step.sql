-- V132 — T120 (docs/modules/user/connexion-deux-etapes.md, D248): sign in in two steps, the password then a code of the phone.
-- Without a row in second_step_setting nobody is obliged; each person may turn it on for himself.

-- 1. The history never holds a secret, and a sign-in is not a change of the record. The rest is V106, unchanged.
create or replace function hydra_record_change()
  returns trigger
  language plpgsql
  security definer
  set search_path = public, pg_temp
as $$
declare
  ignored  constant text[] := array['updated_at', 'version', 'last_login_at', 'first_login_at', 'last_step'];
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

-- 2. The choice of the company: who must (nobody, the people with a money or administration right, everybody), and how long a known device is not asked.
create table second_step_setting (
  org_id      uuid primary key references organization(id),
  who         text not null default 'NOBODY' check (who in ('NOBODY', 'SENSITIVE', 'ALL')),
  device_days int not null default 30 check (device_days between 0 and 90),
  updated_by  uuid references app_user(id),
  updated_at  timestamptz not null default now()
);

-- 3. The phone of a person. confirmed_at is empty until a first good code. last_step: a code is used once.
create table second_step (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  user_id      uuid not null unique references app_user(id),
  secret_box   text not null,
  confirmed_at timestamptz,
  last_step    bigint not null default 0,
  created_at   timestamptz not null default now()
);

-- 4. The codes on paper, for a lost phone: each works once.
create table second_step_code (
  id        uuid primary key default gen_random_uuid(),
  org_id    uuid not null references organization(id),
  user_id   uuid not null references app_user(id),
  code_hash text not null,
  used_at   timestamptz,
  unique (user_id, code_hash)
);

-- 5. The devices where the person asked not to be asked again.
create table known_device (
  id         uuid primary key default gen_random_uuid(),
  org_id     uuid not null references organization(id),
  user_id    uuid not null references app_user(id),
  token_hash text not null unique,
  expires_at timestamptz not null,
  created_at timestamptz not null default now()
);
create index ix_known_device_user on known_device (user_id);

do $$
declare t text;
begin
  foreach t in array array['second_step_setting', 'second_step', 'second_step_code', 'known_device'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;

grant select, insert, update, delete on second_step_setting, second_step, second_step_code, known_device to hydra_app;
