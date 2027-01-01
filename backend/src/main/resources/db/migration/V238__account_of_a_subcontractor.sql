-- V238 — T381 (docs/modules/subcontract/compte-du-sous-traitant.md): a subcontractor signs in on his phone, and sees only his own contracts.
-- He is not a person of the company: no row in app_user, no role, no right. So no page of the office can know him, and a new page is closed to him without thinking of it.

-- 1. Closed by default: no row = closed.
create table sub_door (
  org_id     uuid primary key references organization(id),
  open       boolean not null default false,
  updated_by uuid references app_user(id),
  updated_at timestamptz not null default now()
);

-- 2. One person of one subcontractor. opened_for: the firm on the day it was opened. When two firms are joined, party_id moves and opened_for does not: the account stays closed until somebody opens it again.
create table sub_person (
  id         uuid primary key,
  org_id     uuid not null references organization(id),
  party_id   uuid not null references party(id),
  opened_for uuid not null,
  name       text not null check (length(name) between 1 and 80),
  opened_by  uuid not null references app_user(id),
  opened_at  timestamptz not null default now(),
  closed_by  uuid references app_user(id),
  closed_at  timestamptz
);
create index ix_sub_person_org on sub_person (org_id, party_id);

-- 3. His code, used once, and his phones. Only prints are kept.
create table sub_code (
  id         uuid primary key,
  org_id     uuid not null references organization(id),
  person_id  uuid not null references sub_person(id),
  code_hash  text not null unique,
  made_by    uuid not null references app_user(id),
  made_at    timestamptz not null default now(),
  expires_at timestamptz not null,
  used_at    timestamptz
);
create index ix_sub_code_person on sub_code (person_id) where used_at is null;

create table sub_phone (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  person_id    uuid not null references sub_person(id),
  name         text not null check (length(name) between 1 and 80),
  token_hash   text not null,
  created_at   timestamptz not null default now(),
  last_seen_at timestamptz not null default now(),
  revoked_at   timestamptz
);
create index ix_sub_phone_person on sub_phone (person_id);

do $$
declare t text;
begin
  foreach t in array array['sub_door', 'sub_person', 'sub_code', 'sub_phone'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;
grant select, insert, update on sub_door, sub_person, sub_code, sub_phone to hydra_app;

-- 4. The one place that says who may still enter: the company is open, the person is not closed, the firm is the one of the first day and still active.
create function hydra_sub_may_enter(p_person uuid)
  returns table (person_id uuid, org_id uuid, party_id uuid)
  language sql stable security definer
  set search_path = public, pg_temp
as $$
  select s.id, s.org_id, s.party_id
    from sub_person s join sub_door d on d.org_id = s.org_id and d.open
    join party t on t.id = s.party_id and t.org_id = s.org_id and t.active and t.merged_into is null
   where s.id = p_person and s.closed_at is null and s.opened_for = s.party_id
$$;

-- Read before the company is known, like hydra_phone_lookup (V136). As long signed in as the phones of the company.
create function hydra_sub_phone_lookup(p_phone uuid)
  returns table (person_id uuid, org_id uuid, party_id uuid, token_hash text, seen_long_ago boolean)
  language sql stable security definer
  set search_path = public, pg_temp
as $$
  select e.person_id, e.org_id, e.party_id, h.token_hash, h.last_seen_at < now() - interval '1 hour'
    from sub_phone h cross join lateral hydra_sub_may_enter(h.person_id) e left join mobile_setting s on s.org_id = h.org_id
   where h.id = p_phone and h.org_id = e.org_id and h.revoked_at is null and h.last_seen_at > now() - make_interval(days => coalesce(s.signed_in_days, 30))
$$;

create function hydra_sub_code_lookup(p_code_hash text)
  returns table (id uuid, person_id uuid, org_id uuid, party_id uuid)
  language sql stable security definer
  set search_path = public, pg_temp
as $$
  select c.id, e.person_id, e.org_id, e.party_id
    from sub_code c cross join lateral hydra_sub_may_enter(c.person_id) e
   where c.code_hash = p_code_hash and c.org_id = e.org_id and c.used_at is null and c.expires_at > now()
$$;

do $$
declare r text; f text;
begin
  foreach f in array array['hydra_sub_may_enter(uuid)', 'hydra_sub_phone_lookup(uuid)', 'hydra_sub_code_lookup(text)'] loop
    execute 'revoke all on function ' || f || ' from public';
    foreach r in array array['anon', 'authenticated', 'service_role'] loop
      if exists (select 1 from pg_roles where rolname = r) then execute format('revoke all on function %s from %I', f, r); end if;
    end loop;
  end loop;
end $$;
grant execute on function hydra_sub_phone_lookup(uuid), hydra_sub_code_lookup(text) to hydra_app;
