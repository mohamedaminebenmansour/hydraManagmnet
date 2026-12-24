-- V143 — T142 (docs/modules/user/connexion-telephone.md TP7 to TP10, D264): a phone signs in with a code shown by the office.
-- One use, a few minutes. code_hash: the print of the digits; token_hash: a print of the password, so a new password stops the code.
create table phone_code (
  id         uuid primary key,
  org_id     uuid not null references organization(id),
  user_id    uuid not null references app_user(id),
  code_hash  text not null unique,
  token_hash text not null,
  made_by    uuid not null references app_user(id),
  made_at    timestamptz not null default now(),
  expires_at timestamptz not null,
  used_at    timestamptz
);
create index ix_phone_code_user on phone_code (user_id) where used_at is null;

alter table phone_code enable row level security;
alter table phone_code force row level security;
create policy tenant_isolation on phone_code for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('phone_code');
grant select, insert, update on phone_code to hydra_app;

-- Read before the company is known, like hydra_phone_lookup (V136). No row for a code used, too old, or of a closed account.
create function hydra_phone_code_lookup(p_code_hash text)
  returns table (id uuid, user_id uuid, org_id uuid, email text)
  language sql stable security definer
  set search_path = public, pg_temp
as $$
  select c.id, c.user_id, c.org_id, u.email
    from phone_code c join app_user u on u.id = c.user_id and u.org_id = c.org_id
   where c.code_hash = p_code_hash and c.used_at is null and c.expires_at > now() and u.is_active
$$;

revoke all on function hydra_phone_code_lookup(text) from public;
do $$
declare r text;
begin
  foreach r in array array['anon', 'authenticated', 'service_role'] loop
    if exists (select 1 from pg_roles where rolname = r) then
      execute format('revoke all on function hydra_phone_code_lookup(text) from %I', r);
    end if;
  end loop;
end $$;
grant execute on function hydra_phone_code_lookup(text) to hydra_app;
