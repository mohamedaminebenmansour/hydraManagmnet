-- T136 (docs/modules/stock/catalogue.md, D259): what a material is (family and characteristics) and our code. Every list below belongs to the company and is
-- edited on « Articles → Réglages »; nothing is deleted, only stopped. An article of before keeps its name and code and has no family until somebody gives it one.

-- 1. Families and their characteristics -------------------------------------------------------------------------------------
create table item_family (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  prefix      text not null check (prefix ~ '^[A-Z]{2,5}$'),
  name        text not null check (length(name) between 2 and 60),
  unit        text not null check (length(unit) between 1 and 20),
  named       boolean not null default true,
  sort_order  integer not null default 0,
  stopped_at  timestamptz,
  version     integer not null default 0,
  created_by  uuid references app_user(id),
  created_at  timestamptz not null default now(),
  updated_by  uuid references app_user(id),
  updated_at  timestamptz
);
create unique index uq_item_family_prefix on item_family (org_id, prefix);
create unique index uq_item_family_name on item_family (org_id, lower(name));
comment on column item_family.named is 'The generated name starts with the name of the family. False when the characteristics already say it (« Divers »).';

create table item_trait (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  family_id    uuid not null references item_family(id),
  label        text not null check (length(label) between 1 and 60),
  kind         text not null check (kind in ('NUMBER', 'CHOICE', 'TEXT')),
  before_text  text not null default '' check (length(before_text) <= 20),
  after_text   text not null default '' check (length(after_text) <= 20),
  choices      jsonb not null default '[]',
  required     boolean not null default false,
  identity     boolean not null default false,
  main_size    boolean not null default false,
  in_name      boolean not null default true,
  sort_order   integer not null default 0,
  stopped_at   timestamptz,
  created_by   uuid references app_user(id),
  created_at   timestamptz not null default now(),
  updated_by   uuid references app_user(id),
  updated_at   timestamptz
);
create index ix_item_trait_family on item_trait (org_id, family_id, sort_order);
create index ix_item_trait_family_only on item_trait (family_id);
comment on column item_trait.identity is 'CA1: when this one differs, it is another article. The others are kept and shown.';
comment on column item_trait.main_size is 'The size written in our code (RVA-100-01).';
comment on column item_trait.choices is 'CHOICE: [{"key","label","stopped"}]. An article keeps the key, so a choice is renamed everywhere at once.';

-- 2. Our codes: a number given is never given again ---------------------------------------------------------------------------
create table item_code_counter (
  org_id   uuid not null references organization(id),
  prefix   text not null,
  size     text not null,
  last_no  integer not null,
  primary key (org_id, prefix, size)
);

create table item_old_code (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  item_id     uuid not null references stock_item(id),
  code        text not null,
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now()
);
create unique index uq_item_old_code on item_old_code (org_id, lower(code));
create index ix_item_old_code_item on item_old_code (item_id);
comment on table item_old_code is 'A code corrected by hand or by a change of family: it still finds the article, and no other article gets it.';

-- 3. The article -----------------------------------------------------------------------------------------------------------
alter table stock_item
  add column family_id        uuid references item_family(id),
  add column traits           jsonb not null default '{}',
  add column identity_key     text,
  add column main_size        text,
  add column to_complete      boolean not null default false,
  add column version          integer not null default 0,
  add column brand            text check (length(brand) between 1 and 60),
  add column brand_reason_id  uuid references company_list_item(id),
  add constraint chk_stock_item_family check ((family_id is null) = (identity_key is null)),
  add constraint chk_stock_item_brand check ((brand is null) = (brand_reason_id is null));
create unique index uq_stock_item_identity on stock_item (org_id, identity_key) where active and identity_key is not null;
create index ix_stock_item_family on stock_item (org_id, family_id) where family_id is not null;
create index ix_stock_item_family_only on stock_item (family_id) where family_id is not null;
create index ix_stock_item_brand_reason on stock_item (brand_reason_id) where brand_reason_id is not null;
comment on column stock_item.traits is '{"<item_trait.id>": "value"}; a choice is its key, a number has no useless zero.';
comment on column stock_item.identity_key is 'CA1, CA2: fingerprint of the family and of the characteristics that make another article, missing ones included. Written by the server.';
comment on column stock_item.brand is 'CA12: only when the brand is imposed; then it makes another article.';

alter table company_list_item drop constraint company_list_item_list_check;
alter table company_list_item add constraint company_list_item_list_check check (list in ('TEST', 'CLAUSE', 'LOSS_CAUSE', 'EXTRA_CAUSE', 'BRAND_REASON'));

do $$
declare t text;
begin
  foreach t in array array['item_family', 'item_trait', 'item_code_counter', 'item_old_code'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update on %I to hydra_app', t);
    execute format('revoke delete on %I from hydra_app', t);
  end loop;
end $$;
select hydra_enable_history('item_family');
select hydra_enable_history('item_trait', 'family_id');
select hydra_enable_history('item_old_code', 'item_id');
select hydra_enable_history('item_code_counter');

-- 4. Who creates an article: the owner and the buyer; the storekeeper chooses from the list and keeps places and moves ---------
insert into permission (id, description) values ('ITEM_WRITE', 'Créer et corriger les articles') on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, 'ITEM_WRITE' from role r
 where r.code = 'OWNER' or (r.org_id is null and r.code = 'ACHAT')
    or (r.org_id is not null and exists (select 1 from role_permission p where p.role_id = r.id and p.permission_id = 'STOCK_ADMIN'))
on conflict (role_id, permission_id) do nothing;
delete from spring_session;   -- the rights are read at login
