-- V234 — T401 (docs/modules/line/prix-du-rocher.md): what each contract says about the rock. The client pays us, we pay the subcontractor: two rows that never meet (RP1). No row: HYDRA calculates nothing (RP2).
-- No amount here: the price is the one of the article, in the bordereau or in the contract.
create table lin_rock_price (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  market_id      uuid references mkt_market(id) on delete cascade,
  contract_id    uuid references sub_contract(id) on delete cascade,
  article_id     uuid not null references project_article(id),
  dig_article_id uuid references project_article(id),
  unit           text not null check (unit in ('M', 'M3')),
  way            text not null check (way in ('FULL', 'SUPPLEMENT')),
  said_by        uuid not null references app_user(id),
  said_at        timestamptz not null default now(),
  constraint ck_lin_rock_price_one check (num_nonnulls(market_id, contract_id) = 1),
  constraint ck_lin_rock_price_dig check (dig_article_id is distinct from article_id and (way = 'SUPPLEMENT' or dig_article_id is not null))
);
comment on column lin_rock_price.way is 'FULL: the whole price of the trench in rock, it replaces the ordinary trench on these metres. SUPPLEMENT: added to the ordinary trench.';
comment on column lin_rock_price.dig_article_id is 'The ordinary trench of the same contract: with FULL, the metres in rock are taken off it.';
create unique index uq_lin_rock_price on lin_rock_price (org_id, coalesce(market_id, contract_id));
create index ix_lin_rock_price_market_id on lin_rock_price (market_id);
create index ix_lin_rock_price_contract_id on lin_rock_price (contract_id);
create index ix_lin_rock_price_article_id on lin_rock_price (article_id);
create index ix_lin_rock_price_dig_article_id on lin_rock_price (dig_article_id);
create index ix_lin_rock_price_said_by on lin_rock_price (said_by);
alter table lin_rock_price enable row level security;
alter table lin_rock_price force row level security;
create policy tenant_isolation on lin_rock_price for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update, delete on lin_rock_price to hydra_app;
select hydra_enable_history('lin_rock_price');

-- The rock behind an issued paper: its answer no longer changes (RP5). Free again when the paper is taken back.
create table lin_rock_paper (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  seen_id       uuid not null references lin_seen(id),
  decompte_id   uuid references mkt_decompte(id) on delete cascade,
  attachment_id uuid references sub_attachment(id) on delete cascade,
  released_at   timestamptz,
  created_at    timestamptz not null default now(),
  constraint ck_lin_rock_paper_one check (num_nonnulls(decompte_id, attachment_id) = 1)
);
comment on table lin_rock_paper is 'T401: seen_id is a rock measured by the office and answered by the client.';
create index ix_lin_rock_paper_seen_id on lin_rock_paper (seen_id) where released_at is null;
create index ix_lin_rock_paper_decompte_id on lin_rock_paper (decompte_id);
create index ix_lin_rock_paper_attachment_id on lin_rock_paper (attachment_id);
alter table lin_rock_paper enable row level security;
alter table lin_rock_paper force row level security;
create policy tenant_isolation on lin_rock_paper for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update (released_at) on lin_rock_paper to hydra_app;
select hydra_enable_history('lin_rock_paper');
