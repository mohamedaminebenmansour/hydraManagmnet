-- V219 — T369 (docs/modules/place/lignes.md LI16): earth, rock and sand, said by stretch, in metres.
-- A row hangs on what was said of the line (lin_seen): the line, the step and the person are there, never here a second time. Taken back there, it no longer counts.
create table lin_ground (
  id         uuid primary key default gen_random_uuid(),
  org_id     uuid not null references organization(id),
  seen_id    uuid not null references lin_seen(id),
  kind       text not null check (kind in ('EARTH', 'ROCK', 'SAND')),
  from_pk    numeric(12,2) not null,
  to_pk      numeric(12,2) not null,
  created_at timestamptz not null default now(),
  constraint ck_lin_ground_forward check (to_pk > from_pk)
);
comment on table lin_ground is 'T369: EARTH or ROCK of a trench, SAND put in it. Metres only, no volume and no amount.';
create index ix_lin_ground_seen on lin_ground (org_id, seen_id);
alter table lin_ground enable row level security;
alter table lin_ground force row level security;
create policy tenant_isolation on lin_ground for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on lin_ground to hydra_app;
select hydra_enable_history('lin_ground', 'seen_id');
