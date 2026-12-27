-- V191 — T252, T253, T254 (docs/modules/place/lignes.md, D331, D332): a line of work (a pipe, a road), its points, how far the work was SEEN, and what was MEASURED.
-- Seen is « environ » and never makes a quantity. Measured is an entry of the site like any other: a person checks it, and only then it counts.
create table lin_line (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  name         text not null check (length(trim(name)) between 1 and 80),
  version      integer not null default 0,
  archived_at  timestamptz,
  created_by   uuid not null references app_user(id),
  updated_by   uuid references app_user(id),
  created_at   timestamptz not null default now(),
  updated_at   timestamptz
);
create unique index uq_lin_line_name on lin_line (project_id, lower(name)) where archived_at is null;
create index ix_lin_line_project on lin_line (org_id, project_id);

create table lin_point (
  line_id   uuid not null references lin_line(id) on delete cascade,
  org_id    uuid not null references organization(id),
  position  smallint not null check (position between 0 and 1999),
  label     text not null check (length(trim(label)) between 1 and 30),    -- unique inside its line only: every branch has a point 1
  pk        numeric(10,2) not null check (pk >= 0),                        -- metres from the start
  lat       numeric(9,6) check (lat between -90 and 90),
  lng       numeric(9,6) check (lng between -180 and 180),
  primary key (line_id, position),
  constraint ck_lin_point_position check (num_nonnulls(lat, lng) in (0, 2))
);
create unique index uq_lin_point_label on lin_point (line_id, lower(label));
create index ix_lin_point_org on lin_point (org_id);

create table lin_seen (
  id            uuid primary key,                                          -- made by the sender: sent twice = once
  org_id        uuid not null references organization(id),
  project_id    uuid not null references project(id),
  line_id       uuid not null references lin_line(id),
  step          text not null check (length(trim(step)) between 2 and 80),
  from_pk       numeric(10,2) not null check (from_pk >= 0),
  to_pk         numeric(10,2) not null,
  seen_on       date not null,
  document_id   uuid references document(id),
  entry_id      uuid references site_entry(id),
  lat           numeric(9,6) check (lat between -90 and 90),
  lng           numeric(9,6) check (lng between -180 and 180),
  accuracy_m    numeric(8,1) check (accuracy_m >= 0),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  cancelled_by  uuid references app_user(id),
  cancelled_at  timestamptz,
  constraint ck_lin_seen_length check (to_pk > from_pk),
  constraint ck_lin_seen_position check (num_nonnulls(lat, lng) in (0, 2)),
  constraint ck_lin_seen_cancelled check (num_nonnulls(cancelled_by, cancelled_at) in (0, 2))
);
comment on table lin_seen is 'How far a step was seen on a day: « environ ». No amount, no quantity and no paper reads this table.';
create index ix_lin_seen_line on lin_seen (org_id, line_id);
create index ix_lin_seen_day on lin_seen (org_id, project_id, seen_on);
create index ix_lin_seen_entry on lin_seen (entry_id) where entry_id is not null;
create index ix_lin_seen_document on lin_seen (document_id) where document_id is not null;

create table lin_measure (
  entry_id    uuid primary key references site_entry(id),
  org_id      uuid not null references organization(id),
  line_id     uuid not null references lin_line(id),
  step        text not null check (length(trim(step)) between 2 and 80),
  from_pk     numeric(10,2) not null check (from_pk >= 0),
  to_pk       numeric(10,2) not null,
  created_at  timestamptz not null default now(),
  constraint ck_lin_measure_length check (to_pk > from_pk)
);
comment on table lin_measure is 'Where a measured quantity is. The metres, the article and the decision are in site_entry, the only place that counts.';
create index ix_lin_measure_line on lin_measure (org_id, line_id);

do $$
declare t text;
begin
  foreach t in array array['lin_line', 'lin_point', 'lin_seen', 'lin_measure'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update, delete on %I to hydra_app', t);
  end loop;
end $$;
revoke update, delete on lin_measure from hydra_app;
revoke delete on lin_seen from hydra_app;
select hydra_enable_history('lin_line', 'project_id');
select hydra_enable_history('lin_point', 'line_id');
select hydra_enable_history('lin_seen', 'project_id');
select hydra_enable_history('lin_measure', 'line_id');

-- The steps of a line are a short list of the company, like the others.
alter table company_list_item drop constraint company_list_item_list_check;
alter table company_list_item add constraint company_list_item_list_check check (list in ('TEST', 'CLAUSE', 'LOSS_CAUSE', 'EXTRA_CAUSE', 'BRAND_REASON', 'WEEK_CAUSE', 'LINE_STEP'));
