-- V83 — T29 (docs/modules/cash/etat-comptes-alertes.md, D159): limits of the money alerts, and alerts postponed.
-- The alerts themselves are calculated (tn.hydra.cash.alert): nothing here says « there is an alert ».

-- 1. What the company changed. No row = the default value of AlertKind. pot_id: a minimum of one account (code LOW).
create table if not exists money_alert_setting (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  code        text not null check (code in ('GAP', 'NEGATIVE', 'LOW', 'STATEMENT', 'UNSEEN', 'NOT_COUNTED', 'NO_PAPER', 'ADVANCE', 'CASH_LIMIT')),
  pot_id      uuid references cash_pot(id),
  active      boolean not null default true,
  threshold   numeric(18,3) check (threshold >= 0),
  user_id     uuid references app_user(id),                 -- the responsible person; null = the usual rule (AL3)
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now(),
  check (pot_id is null or code = 'LOW' and threshold is not null)
);
create unique index if not exists uq_money_alert_setting on money_alert_setting (org_id, code, coalesce(pot_id, '00000000-0000-0000-0000-000000000000'));

-- 2. Postponed: one row per alert, the last decision. subject_id: the account, or the third party.
create table if not exists money_alert_snooze (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  code        text not null,
  subject_id  uuid not null,
  until_date  date not null,
  reason      text not null check (length(trim(reason)) >= 3),
  amount      numeric(18,3),                                 -- the amount that day: worse than this, the alert comes back
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now()
);
create unique index if not exists uq_money_alert_snooze on money_alert_snooze (org_id, code, subject_id);

do $$
declare t text;
begin
  foreach t in array array['money_alert_setting', 'money_alert_snooze'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('drop policy if exists tenant_isolation on %I', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;
