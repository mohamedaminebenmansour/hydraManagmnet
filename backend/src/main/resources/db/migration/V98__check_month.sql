-- V98 — T38 S3 (docs/modules/check/spec.md DC7, D174, D181): the picture of « Deux preuves » when the company closes a month.
-- The only stored result of a control: a closed month must not change its story.

create table if not exists check_month (
  id         uuid primary key default gen_random_uuid(),
  org_id     uuid not null references organization(id),
  close_id   uuid not null references period_close(id),       -- a month closed again has a second picture, the first one stays
  month      date not null check (month = date_trunc('month', month)::date),
  code       text not null check (length(code) between 2 and 30),
  question   text not null,                                   -- the words of that day: a control may change or disappear
  lines      int not null check (lines >= 0),
  open       int not null check (open >= 0),
  accepted   int not null check (accepted >= 0),
  total_gap  numeric(18,3) not null check (total_gap >= 0),   -- of the open gaps
  created_at timestamptz not null default now(),
  constraint uq_check_month unique (close_id, code)
);
create index if not exists ix_check_month_org on check_month (org_id, month);

create or replace function hydra_check_month_guard() returns trigger language plpgsql as $$
begin
  raise exception 'HYDRA:CHECK_MONTH_LOCKED:La photo d''un mois clôturé ne se modifie pas.';
end $$;
drop trigger if exists trg_check_month_guard on check_month;
create trigger trg_check_month_guard before update or delete on check_month
  for each row execute function hydra_check_month_guard();

alter table check_month enable row level security;
alter table check_month force row level security;
drop policy if exists tenant_isolation on check_month;
create policy tenant_isolation on check_month for all using (org_id = (select hydra_current_org()))
  with check (org_id = (select hydra_current_org()));
select hydra_enable_history('check_month');

-- A company may decide that an open gap of this control stops the close (the gérant goes on with a reason, as for the others).
alter table check_setting add column if not exists blocks_month boolean not null default false;
