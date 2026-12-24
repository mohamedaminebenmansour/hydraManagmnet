-- V135 — T123 (docs/modules/market/essais-chantier.md, D252): a test noted on the site with the phone, its measures and photos; the result that comes later;
-- another person checks it, then it becomes a test report of V119. Before that it covers nothing.

-- 1. The rules of the company -----------------------------------------------------------------------------------------------
create table site_test_setting (
  org_id      uuid primary key references organization(id),
  need_photo  boolean not null default true,
  need_check  boolean not null default true,
  updated_by  uuid references app_user(id),
  updated_at  timestamptz not null default now()
);
comment on column site_test_setting.need_check is 'true = a test noted by the site waits for a person who checks the quality or the market. false = it is a report at once.';

create table site_test_rule (
  test_id     uuid primary key references company_list_item(id),
  org_id      uuid not null references organization(id),
  result_days int not null default 0 check (result_days between 0 and 365),
  updated_by  uuid references app_user(id),
  updated_at  timestamptz not null default now()
);
create index ix_site_test_rule_org on site_test_rule (org_id);
comment on column site_test_rule.result_days is 'Days before the result of the laboratory. 0 = known on the site.';

create table site_test_measure (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  test_id     uuid not null references company_list_item(id),
  label       text not null check (length(trim(label)) between 2 and 60),
  unit        text check (length(unit) <= 15),
  min_value   numeric(14,3),
  max_value   numeric(14,3),
  sort_order  int not null default 0,
  stopped_at  timestamptz,
  created_by  uuid references app_user(id),
  created_at  timestamptz not null default now(),
  constraint chk_site_test_measure_limits check (min_value is null or max_value is null or min_value <= max_value)
);
create unique index uq_site_test_measure on site_test_measure (test_id, lower(trim(label)));
create index ix_site_test_measure_org on site_test_measure (org_id, test_id);
comment on table site_test_measure is 'What is written during a test, for example the pressure. The limits are those of the company: HYDRA gives none.';

-- 2. The test ---------------------------------------------------------------------------------------------------------------
create table site_test (
  id            uuid primary key,
  org_id        uuid not null references organization(id),
  project_id    uuid not null references project(id),
  article_id    uuid not null references project_article(id),
  test_id       uuid not null references company_list_item(id),
  day           date not null,
  place         text check (length(place) <= 120),
  quantity      numeric(18,3) check (quantity > 0),
  conform       boolean,
  due_on        date,
  reference     text check (length(reference) <= 80),
  witness       text check (length(witness) <= 80),
  note          text check (length(note) <= 500),
  back_reason   text check (length(trim(back_reason)) between 3 and 300),
  report_id     uuid unique references quality_test(id),
  cancelled_at  timestamptz,
  cancel_reason text check (length(trim(cancel_reason)) between 3 and 300),
  version       int not null default 0,
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  updated_by    uuid references app_user(id),
  updated_at    timestamptz,
  constraint chk_site_test_result check ((conform is null) = (due_on is not null)),
  constraint chk_site_test_report check (report_id is null or (conform is not null and cancelled_at is null)),
  constraint chk_site_test_cancel check ((cancelled_at is null) = (cancel_reason is null))
);
create index ix_site_test_list on site_test (org_id, project_id, day desc);
create index ix_site_test_article on site_test (article_id);
create index ix_site_test_kind on site_test (test_id);
comment on column site_test.due_on is 'Only while the result is awaited: the day the laboratory should answer.';
comment on column site_test.witness is 'Who was there for the client or the laboratory.';

create table site_test_value (
  site_test_id uuid not null references site_test(id),
  measure_id   uuid not null references site_test_measure(id),
  org_id       uuid not null references organization(id),
  value        numeric(14,3) not null,
  primary key (site_test_id, measure_id)
);
create index ix_site_test_value_org on site_test_value (org_id);
create index ix_site_test_value_measure on site_test_value (measure_id);

create table site_test_file (
  document_id  uuid primary key references document(id),
  site_test_id uuid not null references site_test(id),
  org_id       uuid not null references organization(id),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now()
);
create index ix_site_test_file on site_test_file (org_id, site_test_id);
create index ix_site_test_file_test on site_test_file (site_test_id);

do $$
declare t text;
begin
  foreach t in array array['site_test_setting', 'site_test_rule', 'site_test_measure', 'site_test', 'site_test_value', 'site_test_file'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update on %I to hydra_app', t);
    execute format('revoke delete on %I from hydra_app', t);
  end loop;
end $$;
grant delete on site_test_value to hydra_app;
select hydra_enable_history('site_test_setting');
select hydra_enable_history('site_test_rule');
select hydra_enable_history('site_test_measure');
select hydra_enable_history('site_test');
select hydra_enable_history('site_test_value', 'site_test_id');
select hydra_enable_history('site_test_file', 'site_test_id');

-- 3. The right of the site: the site jobs, and who writes the reports of quality -----------------------------------------------
insert into permission (id, description) values ('TEST_NOTE', 'Noter un essai sur le chantier, avec sa photo') on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, 'TEST_NOTE' from role r
 where (r.org_id is null or r.code = 'OWNER') and (r.code in ('OWNER', 'CHEF_PROJET', 'CONDUCTEUR', 'CHEF_CHANTIER', 'INGENIEUR', 'METREUR', 'QA')
        or exists (select 1 from role_permission p where p.role_id = r.id and p.permission_id = 'QUALITY_WRITE'))
on conflict (role_id, permission_id) do nothing;
