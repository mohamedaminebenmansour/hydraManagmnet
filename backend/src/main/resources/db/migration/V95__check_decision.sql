-- V95 — T38 S2 (docs/modules/check/spec.md DC5, D174): the settings of « Deux preuves » and the decisions of the persons.
-- The gaps themselves are calculated (tn.hydra.check): nothing here says « there is a gap ».

-- 1. What the company changed. No row = the default of the control.
create table if not exists check_setting (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  code        text not null check (length(code) between 2 and 30),
  active      boolean not null default true,
  limit_tnd   numeric(18,3) check (limit_tnd > 0),
  user_id     uuid references app_user(id),                  -- the responsible person; null = who validates payments
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now(),
  constraint uq_check_setting unique (org_id, code)
);

-- 2. « Accepté »: a new decision is a new line; the only change ever made to a line is its cancellation.
create table if not exists check_decision (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  code          text not null,
  line_key      text not null check (length(line_key) <= 200),
  gap           numeric(18,3) not null check (gap > 0),
  fingerprint   text not null,                               -- both proofs that day: another paper, and the gap comes back
  reason        text not null check (length(trim(reason)) between 3 and 300),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  cancelled_by  uuid references app_user(id),
  cancelled_at  timestamptz,
  constraint chk_check_decision_cancelled check ((cancelled_by is null) = (cancelled_at is null))
);
create unique index if not exists uq_check_decision_living on check_decision (org_id, code, line_key) where cancelled_at is null;

create or replace function hydra_check_decision_guard() returns trigger language plpgsql as $$
begin
  if tg_op = 'DELETE' or old.cancelled_at is not null
     or (new.org_id, new.code, new.line_key, new.gap, new.fingerprint, new.reason, new.created_by, new.created_at)
        is distinct from (old.org_id, old.code, old.line_key, old.gap, old.fingerprint, old.reason, old.created_by, old.created_at) then
    raise exception 'HYDRA:CHECK_DECISION_LOCKED:Une décision ne se modifie pas : annulez-la et prenez-en une autre.';
  end if;
  return new;
end $$;
drop trigger if exists trg_check_decision_guard on check_decision;
create trigger trg_check_decision_guard before update or delete on check_decision
  for each row execute function hydra_check_decision_guard();

do $$
declare t text;
begin
  foreach t in array array['check_setting', 'check_decision'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('drop policy if exists tenant_isolation on %I', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;
