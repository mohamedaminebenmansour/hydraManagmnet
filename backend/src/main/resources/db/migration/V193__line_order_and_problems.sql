-- V193 — T265 to T275 (docs/modules/place/suite.md, problemes.md, D335 to D339): the order of the steps, the jumps, the difficult places, and what a problem cost and what solved it.

-- The nature of a step (LINE_STEP): null = read from its name on the first day (« Essai… » proves, « Remblai… » covers).
alter table company_list_item add column nature text check (nature in ('WORK', 'PROOF', 'COVER'));
alter table company_list_item drop constraint company_list_item_list_check;
alter table company_list_item add constraint company_list_item_list_check
  check (list in ('TEST', 'CLAUSE', 'LOSS_CAUSE', 'EXTRA_CAUSE', 'BRAND_REASON', 'WEEK_CAUSE', 'LINE_STEP', 'JUMP_REASON', 'PROBLEM_KIND', 'SPECIAL_KIND'));

alter table lin_seen add column implied_by uuid references lin_seen(id);
alter table lin_seen add column why text check (length(why) <= 300);
comment on column lin_seen.implied_by is 'Deduced: « pose » was said here, so the trench was dug. A test is never deduced. Taken back with the part that made it.';
comment on column lin_seen.why is 'Why a piece was left behind, or why it was covered without a test or a photo.';
create index ix_lin_seen_implied on lin_seen (implied_by) where implied_by is not null;

alter table place_setting add column cover_rule  text     not null default 'WARN' check (cover_rule in ('OFF', 'WARN', 'REASON'));
alter table place_setting add column hole_days   smallint not null default 10  check (hole_days between 1 and 90);
alter table place_setting add column warn_days   smallint not null default 7   check (warn_days between 1 and 60);
alter table place_setting add column warn_metres smallint not null default 200 check (warn_metres between 10 and 5000);

create table lin_special (
  id           uuid primary key,                       -- made by the sender: sent twice = one
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  line_id      uuid not null references lin_line(id),
  kind         text not null check (length(kind) between 2 and 80),
  from_pk      numeric(12,2) not null,
  to_pk        numeric(12,2) not null,
  note         text check (length(note) <= 300),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  archived_by  uuid references app_user(id),
  archived_at  timestamptz,
  constraint ck_lin_special_length check (to_pk >= from_pk),
  constraint ck_lin_special_archived check (num_nonnulls(archived_by, archived_at) in (0, 2))
);
comment on table lin_special is 'A difficult place of a line, planned: road, river, rock, network, connection. HYDRA warns before the work arrives.';
create index ix_lin_special_line on lin_special (org_id, line_id);
create index ix_lin_special_project on lin_special (org_id, project_id);

create table lin_special_need (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  special_id  uuid not null references lin_special(id),
  position    smallint not null,
  label       text not null check (length(label) between 2 and 120),
  ready_by    uuid references app_user(id),
  ready_at    timestamptz,
  constraint ck_lin_special_need_ready check (num_nonnulls(ready_by, ready_at) in (0, 2))
);
comment on table lin_special_need is 'What must be ready before the work reaches a difficult place.';
create index ix_lin_special_need_special on lin_special_need (org_id, special_id);

create table plc_problem (
  ticket_id    uuid primary key references ticket(id) on delete cascade,
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  kind         text not null check (length(kind) between 2 and 80),
  line_id      uuid references lin_line(id),
  step         text check (length(step) <= 80),
  from_pk      numeric(12,2),
  to_pk        numeric(12,2),
  party_id     uuid references party(id),
  happened_at  timestamptz not null,
  solved_at    timestamptz,
  lost_hours   numeric(9,1) check (lost_hours >= 0),
  cost         numeric(14,3) check (cost >= 0),
  counted_by   uuid references app_user(id),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  constraint ck_plc_problem_place check (num_nonnulls(line_id, from_pk, to_pk) in (0, 3)),
  constraint ck_plc_problem_length check (to_pk is null or to_pk >= from_pk),
  constraint ck_plc_problem_solved check (solved_at is null or solved_at >= happened_at)
);
comment on table plc_problem is 'A problem is a ticket (PROBLEME). Here only its kind, its place, its times and its numbers.';
comment on column plc_problem.cost is 'Estimated by a person. In no account, no margin, no décompte.';
create index ix_plc_problem_project on plc_problem (org_id, project_id);
create index ix_plc_problem_line on plc_problem (line_id) where line_id is not null;
create index ix_plc_problem_party on plc_problem (party_id) where party_id is not null;

do $$
declare t text;
begin
  foreach t in array array['lin_special', 'lin_special_need', 'plc_problem'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update on %I to hydra_app', t);
  end loop;
end $$;
select hydra_enable_history('lin_special', 'project_id');
select hydra_enable_history('lin_special_need', 'special_id');
select hydra_enable_history('plc_problem', 'ticket_id');
