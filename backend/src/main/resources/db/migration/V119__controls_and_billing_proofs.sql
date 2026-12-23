-- V119 — T96 (docs/modules/platform/controles.md, docs/modules/market/preuves-avant-facturation.md, D229): what is checked before an action is a setting
-- of the company; the tests of an article and the signed attachement are recorded before the bill.

-- 1. The controls (CT1, CT2). No row = the value written in tn.hydra.guard.Control. -----------------------------------------------------------------------------
create table control_rule (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  code         text not null check (length(code) between 3 and 40),
  mode         text not null check (mode in ('OFF', 'WARN', 'REASON', 'BLOCK')),
  from_amount  numeric(18,3) not null default 0 check (from_amount >= 0),
  limit_value  numeric(9,3) check (limit_value >= 0),
  updated_by   uuid references app_user(id),
  updated_at   timestamptz not null default now(),
  constraint uq_control_rule unique (org_id, code)
);
comment on column control_rule.from_amount is 'CT2: below this amount in TND the control says nothing.';
comment on column control_rule.limit_value is 'Percent or days, as the control says.';

-- 2. Who went on although a control had something to say (CT4). Never changed. -----------------------------------------------------------------------------------
create table control_pass (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  code          text not null,
  mode          text not null check (mode in ('WARN', 'REASON')),
  subject_type  text not null,
  subject_id    uuid not null,
  project_id    uuid references project(id),
  message       text not null,
  reason        text check (length(reason) <= 500),
  passed_by     uuid not null references app_user(id),
  passed_at     timestamptz not null default now()
);
create index ix_control_pass_org on control_pass (org_id, passed_at desc);
create index ix_control_pass_project on control_pass (project_id);

-- 3. The short lists of the company (CT5): kinds of test, clauses of a subcontract. An item is stopped, never deleted. --------------------------------------------
create table company_list_item (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  list        text not null check (list in ('TEST', 'CLAUSE')),
  label       text not null check (length(trim(label)) between 2 and 80),
  words       text check (length(words) <= 300),
  sort_order  integer not null default 100,
  stopped_at  timestamptz,
  created_by  uuid references app_user(id),
  created_at  timestamptz not null default now()
);
comment on column company_list_item.words is 'TEST: words of an article that make HYDRA propose this test, separated by commas. A person confirms.';
create unique index uq_company_list_item on company_list_item (org_id, list, lower(label));

-- 4. The tests an article needs (PF1): said by a person. needed = false: « no », so the proposal does not come back. ----------------------------------------------
create table article_test_need (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  project_id  uuid not null references project(id),
  article_id  uuid not null references project_article(id),
  test_id     uuid not null references company_list_item(id),
  needed      boolean not null,
  updated_by  uuid references app_user(id),
  updated_at  timestamptz not null default now(),
  constraint uq_article_test_need unique (article_id, test_id)
);
create index ix_article_test_need_org on article_test_need (org_id, project_id);
create index ix_article_test_need_test on article_test_need (test_id);

-- 5. The test report, « PV d'essai » (PF2). quantity empty = it covers everything done so far on the article. -----------------------------------------------------
create table quality_test (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  project_id     uuid not null references project(id),
  article_id     uuid not null references project_article(id),
  test_id        uuid not null references company_list_item(id),
  tested_on      date not null,
  conform        boolean not null,
  quantity       numeric(18,4) check (quantity > 0),
  reference      text check (length(reference) <= 80),
  note           text check (length(note) <= 500),
  document_id    uuid references document(id),
  created_by     uuid not null references app_user(id),
  created_at     timestamptz not null default now(),
  cancelled_by   uuid references app_user(id),
  cancelled_at   timestamptz,
  cancel_reason  text check (length(cancel_reason) <= 300),
  constraint chk_quality_test_cancel check ((cancelled_at is null) = (cancelled_by is null) and (cancelled_at is null) = (cancel_reason is null))
);
create index ix_quality_test_org on quality_test (org_id, project_id);
create index ix_quality_test_article on quality_test (article_id, test_id);
create index ix_quality_test_kind on quality_test (test_id);

-- 6. The signed attachement of a décompte (PF3): the cumul of each article as the client signed it. ---------------------------------------------------------------
create table mkt_signed (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  decompte_id    uuid not null references mkt_decompte(id),
  signed_on      date not null,
  signatory      text not null check (length(trim(signatory)) between 2 and 120),
  in_name_of     text check (length(in_name_of) <= 200),
  reference      text check (length(reference) <= 80),
  document_id    uuid references document(id),
  created_by     uuid not null references app_user(id),
  created_at     timestamptz not null default now(),
  cancelled_by   uuid references app_user(id),
  cancelled_at   timestamptz,
  cancel_reason  text check (length(cancel_reason) <= 300),
  constraint chk_mkt_signed_cancel check ((cancelled_at is null) = (cancelled_by is null) and (cancelled_at is null) = (cancel_reason is null))
);
comment on column mkt_signed.in_name_of is 'The company or groupement written above our signature.';
create unique index uq_mkt_signed_decompte on mkt_signed (decompte_id) where cancelled_at is null;
create index ix_mkt_signed_org on mkt_signed (org_id, decompte_id);

create table mkt_signed_line (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  signed_id    uuid not null references mkt_signed(id),
  article_key  text not null,
  quantity     numeric(18,4) not null check (quantity >= 0),
  constraint uq_mkt_signed_line unique (signed_id, article_key)
);
create index ix_mkt_signed_line_org on mkt_signed_line (org_id, signed_id);

-- 7. A paper that was signed does not change: it is cancelled with a reason, or gets its scan once. ----------------------------------------------------------------
create or replace function hydra_signed_paper_guard() returns trigger language plpgsql as $$
declare
  scan  text[] := array['document_id'];
  stops text[] := array['cancelled_by', 'cancelled_at', 'cancel_reason'];
begin
  if tg_op = 'UPDATE' and tg_table_name in ('mkt_signed', 'quality_test') then
    if old.cancelled_at is null and new.cancelled_at is not null and (to_jsonb(new) - stops) = (to_jsonb(old) - stops) then return new; end if;
    if old.cancelled_at is null and old.document_id is null and (to_jsonb(new) - scan) = (to_jsonb(old) - scan) then return new; end if;
  end if;
  raise exception 'HYDRA:SIGNED_PAPER_LOCKED:Un papier signé ne se modifie pas : annulez-le avec un motif, puis saisissez le bon.';
end $$;
create trigger trg_mkt_signed_guard before update or delete on mkt_signed for each row execute function hydra_signed_paper_guard();
create trigger trg_mkt_signed_line_guard before update or delete on mkt_signed_line for each row execute function hydra_signed_paper_guard();
create trigger trg_quality_test_guard before update or delete on quality_test for each row execute function hydra_signed_paper_guard();
create trigger trg_control_pass_guard before update or delete on control_pass for each row execute function hydra_signed_paper_guard();

-- 8. Row security and history (DB-01). ------------------------------------------------------------------------------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['control_rule', 'control_pass', 'company_list_item', 'article_test_need', 'quality_test', 'mkt_signed', 'mkt_signed_line'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
select hydra_enable_history('control_rule');
select hydra_enable_history('company_list_item');
select hydra_enable_history('article_test_need', 'project_id');
select hydra_enable_history('quality_test', 'project_id');
select hydra_enable_history('mkt_signed', 'decompte_id');
select hydra_enable_history('mkt_signed_line', 'signed_id');
select hydra_enable_history('control_pass', 'project_id');
