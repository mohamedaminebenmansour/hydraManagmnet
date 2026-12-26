-- V185 — T229 (docs/modules/field/reunion.md, D315): « Réunion de chantier ». One meeting per chantier and per day: who was there, what was said, and what was decided.
-- A decision for somebody of the company becomes a task of « Signalements »: its state is read there, never kept twice. For somebody outside, HYDRA keeps « fait ».
create table site_meeting (
  id          uuid primary key,
  org_id      uuid not null references organization(id),
  project_id  uuid not null references project(id),
  held_on     date not null,
  present     text check (length(present) <= 1000),
  notes       text check (length(notes) <= 4000),
  version     integer not null default 0,
  created_by  uuid not null references app_user(id),
  updated_by  uuid references app_user(id),
  created_at  timestamptz not null default now(),
  updated_at  timestamptz,
  constraint uq_site_meeting_day unique (org_id, project_id, held_on)
);
comment on table site_meeting is 'One meeting of a chantier on one day.';

create table site_meeting_decision (
  id          uuid primary key,
  org_id      uuid not null references organization(id),
  project_id  uuid not null references project(id),
  meeting_id  uuid not null references site_meeting(id),
  what        text not null check (length(trim(what)) between 3 and 200),
  user_id     uuid references app_user(id),
  outside     text check (length(trim(outside)) between 2 and 120),       -- the client, the design office, a supplier: no account
  due_on      date,
  ticket_id   uuid references ticket(id),
  done_at     timestamptz,
  done_by     uuid references app_user(id),
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now(),
  constraint ck_site_meeting_decision_who check ((user_id is null) <> (outside is null) and (user_id is null) = (ticket_id is null)),
  constraint ck_site_meeting_decision_done check ((done_at is null) = (done_by is null) and (done_at is null or ticket_id is null))
);
comment on table site_meeting_decision is 'What a meeting decided: who, for when. With a task, its state is the state of the task.';
create index ix_site_meeting_decision_meeting on site_meeting_decision (meeting_id);
create index ix_site_meeting_decision_project on site_meeting_decision (org_id, project_id);
create index ix_site_meeting_decision_ticket on site_meeting_decision (ticket_id) where ticket_id is not null;

alter table site_meeting enable row level security;
alter table site_meeting force row level security;
create policy tenant_isolation on site_meeting for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on site_meeting to hydra_app;
alter table site_meeting_decision enable row level security;
alter table site_meeting_decision force row level security;
create policy tenant_isolation on site_meeting_decision for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on site_meeting_decision to hydra_app;
select hydra_enable_history('site_meeting', 'project_id');
select hydra_enable_history('site_meeting_decision', 'project_id');
