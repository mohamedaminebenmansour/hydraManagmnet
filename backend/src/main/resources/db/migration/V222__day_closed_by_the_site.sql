-- T374 (docs/modules/field/fin-de-journee.md FD1 to FD6): « Fin de journée ». A person of the chantier read what HYDRA received and said « c'est ça ».
-- Who and when, nothing else: what was received and what is missing are read each time, never copied here. It locks nothing.
create table site_day_close (
  id          uuid primary key,                                   -- made by the phone: sending ten times = one
  org_id      uuid not null references organization(id),
  project_id  uuid not null references project(id),
  day         date not null,
  closed_by   uuid not null references app_user(id),
  closed_at   timestamptz not null,
  received_at timestamptz not null default now(),
  phone_id    uuid references mobile_phone(id)
);
comment on table site_day_close is 'T374: a person said that the day of a chantier is finished. No quantity, no list: they are read from the day itself.';
create unique index uq_site_day_close on site_day_close (org_id, project_id, day, closed_by);
create index ix_site_day_close_project on site_day_close (project_id);
create index ix_site_day_close_closed_by on site_day_close (closed_by);
create index ix_site_day_close_phone_id on site_day_close (phone_id);
alter table site_day_close enable row level security;
alter table site_day_close force row level security;
create policy tenant_isolation on site_day_close for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on site_day_close to hydra_app;
select hydra_enable_history('site_day_close', 'project_id');
