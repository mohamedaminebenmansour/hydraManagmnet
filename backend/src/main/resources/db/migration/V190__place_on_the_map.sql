-- V190 — T250, T251, T257 (docs/modules/place/README.md, D329, D330): where a chantier is, what the company chose for its map, and a message left on a place.
alter table project add column lat numeric(9,6) check (lat between -90 and 90);
alter table project add column lng numeric(9,6) check (lng between -180 and 180);
alter table project add constraint ck_project_position check (num_nonnulls(lat, lng) in (0, 2));
comment on column project.lat is 'Where the chantier is, said by a person. Null: the page proposes the place of its last photo.';

create table place_setting (
  org_id      uuid primary key references organization(id),
  background  boolean not null default false,                              -- streets drawn by OpenStreetMap: its servers then see which area is looked at
  stock_days  smallint not null default 5 check (stock_days between 1 and 60),
  changed_by  uuid not null references app_user(id),
  changed_at  timestamptz not null default now()
);
comment on table place_setting is 'Choices of the company for the map and the evening report. No row = the values of the first day.';

create table ticket_spot (
  ticket_id   uuid primary key references ticket(id) on delete cascade,
  org_id      uuid not null references organization(id),
  project_id  uuid not null references project(id),
  lat         numeric(9,6) not null check (lat between -90 and 90),
  lng         numeric(9,6) not null check (lng between -180 and 180),
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now()
);
comment on table ticket_spot is 'The place a message is about. The message itself is a ticket: one system, not two.';
create index ix_ticket_spot_project on ticket_spot (org_id, project_id);

do $$
declare t text;
begin
  foreach t in array array['place_setting', 'ticket_spot'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update, delete on %I to hydra_app', t);
  end loop;
end $$;
select hydra_enable_history('place_setting', 'org_id');
select hydra_enable_history('ticket_spot', 'ticket_id');
