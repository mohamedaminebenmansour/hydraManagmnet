-- V233 — T379 (docs/modules/line/verifier.md): one decision for a stretch said by the site, with all its articles. Each article is an ordinary entry of the site, so what counts stays in site_entry.

-- The same work, another article: written by the office when it accepts the first one. Its photos, its place and its author are those of the entry beside it.
alter table site_entry add column beside_id uuid references site_entry(id);
create index ix_site_entry_beside_id on site_entry (beside_id) where beside_id is not null;
comment on column site_entry.beside_id is 'T379: another article of the stretch said by this entry. Written by the office, not sent by the site.';

create table lin_check (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  line_id      uuid not null references lin_line(id),
  entry_id     uuid not null unique references site_entry(id),
  step         text not null check (length(trim(step)) between 2 and 80),
  said_from    numeric(10,2) not null,
  said_to      numeric(10,2) not null,
  from_pk      numeric(10,2) not null check (from_pk >= 0),
  to_pk        numeric(10,2) not null,
  contract_id  uuid references sub_contract(id),
  sizes        jsonb not null,
  measures     jsonb not null,
  reason       text check (length(reason) <= 500),
  decided_by   uuid not null references app_user(id),
  decided_at   timestamptz not null default now(),
  constraint ck_lin_check_said check (said_to > said_from),
  constraint ck_lin_check_length check (to_pk > from_pk)
);
comment on table lin_check is 'T379: a stretch accepted by the office. said_from, said_to: what the site said; from_pk, to_pk: what was accepted. sizes and measures: the calculation as it was that day; it never changes after.';
create index ix_lin_check_line_id on lin_check (org_id, line_id, decided_at);
create index ix_lin_check_project_id on lin_check (project_id);
create index ix_lin_check_contract_id on lin_check (contract_id);
create index ix_lin_check_decided_by on lin_check (decided_by);

create table lin_check_article (
  entry_id     uuid primary key references site_entry(id),
  org_id       uuid not null references organization(id),
  check_id     uuid not null references lin_check(id),
  article_id   uuid not null references project_article(id),
  measure      text not null check (measure in ('TRENCH', 'DIG', 'ROCK', 'PIPE', 'SAND', 'FILL')),
  said         numeric(18,3),
  planned      numeric(18,3),
  quantity     numeric(18,3) not null check (quantity > 0),
  unit         text
);
comment on table lin_check_article is 'T379: the quantity of each article of a stretch. said: by the site; planned: from the plan; quantity: accepted. Null: nobody said it, or the plan does not give it. What counts today is in site_entry.';
comment on column lin_check_article.measure is 'What this article pays: all the trench, ordinary ground, rock, the length, the sand or the backfill.';
create index ix_lin_check_article_check_id on lin_check_article (check_id);
create index ix_lin_check_article_article_id on lin_check_article (article_id);

do $$
declare t text;
begin
  foreach t in array array['lin_check', 'lin_check_article'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert on %I to hydra_app', t);
    perform hydra_enable_history(t);
  end loop;
end $$;
