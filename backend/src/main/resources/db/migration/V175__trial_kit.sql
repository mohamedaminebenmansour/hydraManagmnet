-- T189 (docs/modules/trial/spec.md, D303): « Un souci ? » and the limits of « L'essai ».
-- The sound of a souci is a line of answer_voice with the same id. page has no number and no filter: it never holds the id of a record (TR7).
create table trouble (
  id          uuid primary key,
  org_id      uuid not null references organization (id),
  page        text not null check (length(page) between 1 and 200 and page !~ '[0-9?=]'),
  page_name   text check (length(page_name) <= 80),
  width       int check (width between 1 and 20000),
  front       text check (length(front) <= 40),
  server      text not null,
  words       text check (length(trim(words)) between 1 and 1000),
  voice       boolean not null default false,
  created_by  uuid not null references app_user (id),
  created_at  timestamptz not null default now(),
  kind        text check (kind in ('STOPS', 'WRONG', 'SLOW', 'UNCLEAR', 'IDEA')),
  answer      text check (length(trim(answer)) between 1 and 500),
  done_by     uuid references app_user (id),
  done_at     timestamptz,
  check (words is not null or voice),
  check ((done_by is null) = (done_at is null))
);
create index ix_trouble_open on trouble (org_id, created_at desc);
create index ix_trouble_mine on trouble (created_by, created_at desc);

create table trial_setting (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null unique references organization (id),
  days_min     int not null default 80 check (days_min between 1 and 100),
  heard_min    int not null default 90 check (heard_min between 1 and 100),
  answered_min int not null default 90 check (answered_min between 1 and 100),
  decided_min  int not null default 90 check (decided_min between 1 and 100),
  refused_max  int not null default 10 check (refused_max between 0 and 99),
  arabic_by    uuid references app_user (id),
  arabic_at    timestamptz,
  check ((arabic_by is null) = (arabic_at is null))
);

do $$
declare t text;
begin
  foreach t in array array['trouble', 'trial_setting'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;
grant select, insert, update on trouble, trial_setting to hydra_app;

-- The last day to answer: the next working day. Sites work on Saturday, so only Sunday is off; public holidays are not known.
create function hydra_next_work_day(at timestamptz) returns date language sql stable
as $$ select (at at time zone 'Africa/Tunis')::date + case extract(isodow from at at time zone 'Africa/Tunis') when 6 then 2 else 1 end $$;
grant execute on function hydra_next_work_day(timestamptz) to hydra_app;
