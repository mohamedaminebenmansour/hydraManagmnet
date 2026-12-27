-- V192 — T255, T256 (docs/modules/place/pieces.md, D333, D334): a structure cut into pieces. The quantities come from the plan, calculated once; the site only says which step of which piece is finished.
create table pce_plan (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  ouvrage_id   uuid not null references ouvrage(id) on delete cascade,
  shape        text not null check (shape in ('ROUND', 'SQUARE', 'FREE')),
  version      integer not null default 0,
  created_by   uuid not null references app_user(id),
  updated_by   uuid references app_user(id),
  created_at   timestamptz not null default now(),
  updated_at   timestamptz,
  constraint uq_pce_plan_ouvrage unique (ouvrage_id)
);
create index ix_pce_plan_project on pce_plan (org_id, project_id);

create table pce_piece (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  plan_id      uuid not null references pce_plan(id) on delete cascade,
  position     smallint not null check (position between 1 and 60),
  label        text not null check (length(trim(label)) between 1 and 60),
  kind         text not null check (kind in ('BASE', 'WALL', 'ROOF', 'OTHER')),
  level        smallint not null check (level between 0 and 20),            -- a piece waits for the ones of the level under it
  steel_kg     numeric(12,1) check (steel_kg >= 0),
  form_m2      numeric(12,2) check (form_m2 >= 0),
  concrete_m3  numeric(12,3) check (concrete_m3 >= 0)
);
create index ix_pce_piece_plan on pce_piece (plan_id, position);
create index ix_pce_piece_org on pce_piece (org_id);

create table pce_step (
  id            uuid primary key,                                           -- made by the sender: sent twice = once
  org_id        uuid not null references organization(id),
  piece_id      uuid not null references pce_piece(id) on delete cascade,
  step          text not null check (step in ('STEEL', 'FORM', 'POUR', 'DONE')),
  done_on       date not null,
  document_id   uuid references document(id),
  why           text check (length(trim(why)) between 3 and 200),           -- said when the steel has no photo, or the level under it is not poured
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  cancelled_by  uuid references app_user(id),
  cancelled_at  timestamptz,
  constraint ck_pce_step_cancelled check (num_nonnulls(cancelled_by, cancelled_at) in (0, 2))
);
comment on table pce_step is 'One step finished on one piece. « Coulé » is not « accepté »: no amount reads this table.';
create unique index uq_pce_step_once on pce_step (piece_id, step) where cancelled_at is null;
create index ix_pce_step_day on pce_step (org_id, done_on);
create index ix_pce_step_document on pce_step (document_id) where document_id is not null;

do $$
declare t text;
begin
  foreach t in array array['pce_plan', 'pce_piece', 'pce_step'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update, delete on %I to hydra_app', t);
  end loop;
end $$;
revoke delete on pce_step from hydra_app;
select hydra_enable_history('pce_plan', 'project_id');
select hydra_enable_history('pce_piece', 'plan_id');
select hydra_enable_history('pce_step', 'piece_id');
