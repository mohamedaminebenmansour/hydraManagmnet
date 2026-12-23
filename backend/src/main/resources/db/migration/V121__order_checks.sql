-- V121 — T103 (docs/modules/purchase/controles-commande.md, D231): the look of the BC number is a setting; what a chantier needs of each item.

create table number_format (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  doc_type    text not null check (doc_type in ('BC')),
  pattern     text not null check (length(pattern) between 10 and 60 and pattern like '%{ANNEE}%' and pattern like '%{NUMERO}%'),
  updated_by  uuid references app_user(id),
  updated_at  timestamptz not null default now(),
  constraint uq_number_format unique (org_id, doc_type)
);
comment on column number_format.pattern is 'OC1: words around {ANNEE}, {NUMERO} and, if wanted, {CHANTIER}. The counter stays one per company and year.';

create table item_need (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  project_id  uuid not null references project(id),
  item_id     uuid not null references stock_item(id),
  article_id  uuid references project_article(id),
  per_unit    numeric(18,6) check (per_unit > 0),
  quantity    numeric(18,4) check (quantity > 0),
  created_by  uuid references app_user(id),
  created_at  timestamptz not null default now(),
  constraint chk_item_need check ((article_id is null and per_unit is null and quantity is not null) or (article_id is not null and per_unit is not null and quantity is null))
);
comment on table item_need is 'OC4: what the chantier needs of an item, in the unit of the item: a quantity, or so much per unit of an article of the marché.';
create unique index uq_item_need on item_need (project_id, item_id, coalesce(article_id, '00000000-0000-0000-0000-000000000000'::uuid));
create index ix_item_need_org on item_need (org_id, project_id, item_id);
create index ix_item_need_item on item_need (item_id);
create index ix_item_need_article on item_need (article_id);

do $$
declare t text;
begin
  foreach t in array array['number_format', 'item_need'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
select hydra_enable_history('number_format');
select hydra_enable_history('item_need', 'project_id');
