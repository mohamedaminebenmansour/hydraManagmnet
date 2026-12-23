-- V104 — T61 (docs/modules/platform/mail-du-matin.md §4, MR1–MR6, D209): the Monday report leaves by itself, to the persons the gérant names.

alter table notice_setting add column if not exists monday_on boolean not null default false;

alter table notice_sent drop constraint if exists notice_sent_kind_check;
alter table notice_sent add constraint notice_sent_kind_check check (kind in ('DAILY', 'MONDAY'));

-- MR2: the report has amounts, so nobody receives it without being named here. The right is checked again at each sending.
create table if not exists notice_reader (
  id         uuid primary key default gen_random_uuid(),
  org_id     uuid not null references organization(id),
  user_id    uuid not null references app_user(id),
  created_by uuid references app_user(id),
  created_at timestamptz not null default now(),
  unique (org_id, user_id)
);
create index if not exists ix_notice_reader_user on notice_reader (user_id);
alter table notice_reader enable row level security;
alter table notice_reader force row level security;
drop policy if exists tenant_isolation on notice_reader;
create policy tenant_isolation on notice_reader for all using (org_id = (select hydra_current_org()))
  with check (org_id = (select hydra_current_org()));
select hydra_enable_history('notice_reader');
grant select, insert, update, delete on notice_reader to hydra_app;
