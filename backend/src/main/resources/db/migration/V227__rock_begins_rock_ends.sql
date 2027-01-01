-- V227 — T398 (docs/modules/place/rocher.md RC1 to RC6): « le rocher commence ici », « le rocher finit ici », said at two moments. Two places on a line, never a quantity:
-- once both are said, the stretch is written in lin_ground on lin_seen like the others, and it alone has metres.
create table lin_rock_mark (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  line_id      uuid not null references lin_line(id),
  side         text not null check (side in ('BEGIN', 'END')),
  pk           numeric(12,2) not null,
  marked_at    timestamptz not null,
  entry_id     uuid references site_entry(id),
  found        boolean not null default false,
  accuracy_m   numeric(8,1),
  names        uuid,
  begin_id     uuid references lin_rock_mark(id),
  seen_id      uuid references lin_seen(id),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  cancelled_by uuid references app_user(id),
  cancelled_at timestamptz,
  constraint ck_lin_rock_mark_end check (side = 'END' or (begin_id is null and seen_id is null)),
  constraint ck_lin_rock_mark_cancelled check ((cancelled_by is null) = (cancelled_at is null))
);
comment on table lin_rock_mark is 'T398: the place where the rock begins or ends. found: the phone found it on the line, a person confirmed it. names: the beginning that a phone said it closes, which may arrive later; begin_id: the one that it closes; seen_id: the stretch written then.';
create unique index ux_lin_rock_mark_closed on lin_rock_mark (begin_id) where begin_id is not null and cancelled_at is null;
create index ix_lin_rock_mark_line on lin_rock_mark (org_id, project_id, line_id) where cancelled_at is null;
create index ix_lin_rock_mark_seen on lin_rock_mark (seen_id) where seen_id is not null;
alter table lin_rock_mark enable row level security;
alter table lin_rock_mark force row level security;
create policy tenant_isolation on lin_rock_mark for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on lin_rock_mark to hydra_app;
select hydra_enable_history('lin_rock_mark');
