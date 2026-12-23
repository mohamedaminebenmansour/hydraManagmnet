-- V103 — T81 (docs/modules/platform/mail-du-matin.md MM1–MM10, D208): one e-mail each morning with what waits for each person.
-- Without a row in notice_setting nothing is sent: the company turns it on.

-- 1. The choice of the company.
create table if not exists notice_setting (
  org_id     uuid primary key references organization(id),
  daily_on   boolean not null default false,
  daily_at   time not null default '07:00' check (daily_at between '05:00' and '12:00'),
  updated_by uuid references app_user(id),
  updated_at timestamptz not null default now()
);
alter table notice_setting enable row level security;
alter table notice_setting force row level security;
drop policy if exists tenant_isolation on notice_setting;
create policy tenant_isolation on notice_setting for all using (org_id = (select hydra_current_org()))
  with check (org_id = (select hydra_current_org()));
select hydra_enable_history('notice_setting');

-- 2. MM7: who does not want it. A row = no.
create table if not exists notice_refusal (
  id         uuid primary key default gen_random_uuid(),
  org_id     uuid not null references organization(id),
  user_id    uuid not null references app_user(id),
  kind       text not null check (kind in ('DAILY')),
  created_at timestamptz not null default now(),
  unique (org_id, user_id, kind)
);
create index if not exists ix_notice_refusal_user on notice_refusal (user_id);
alter table notice_refusal enable row level security;
alter table notice_refusal force row level security;
drop policy if exists tenant_isolation on notice_refusal;
create policy tenant_isolation on notice_refusal for all using (org_id = (select hydra_current_org()))
  with check (org_id = (select hydra_current_org()));
select hydra_enable_history('notice_refusal');

-- 3. MM2: one line per person, kind and day, written BEFORE the e-mail leaves. Two servers, or a restart, never send twice. NOTHING: nothing waited.
create table if not exists notice_sent (
  id       uuid primary key default gen_random_uuid(),
  org_id   uuid not null references organization(id),
  user_id  uuid not null references app_user(id),
  kind     text not null check (kind in ('DAILY')),
  day      date not null,
  state    text not null check (state in ('SENDING', 'SENT', 'FAILED', 'NOTHING')),
  tries    int not null default 1 check (tries between 1 and 3),
  last_try timestamptz not null default now(),
  unique (org_id, kind, day, user_id)
);
create index if not exists ix_notice_sent_user on notice_sent (user_id);
alter table notice_sent enable row level security;
alter table notice_sent force row level security;
drop policy if exists tenant_isolation on notice_sent;
create policy tenant_isolation on notice_sent for all using (org_id = (select hydra_current_org()))
  with check (org_id = (select hydra_current_org()));
select hydra_enable_history('notice_sent');

grant select, insert, update, delete on notice_setting, notice_refusal, notice_sent to hydra_app;
