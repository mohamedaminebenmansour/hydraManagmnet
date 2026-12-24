-- V144 — T135 (docs/modules/purchase/devis.md, D258): the quotes of the suppliers, what the chantier needs a price for, and the names each supplier gives.
-- Nothing here is a price paid: orders and invoices keep their own tables, and KnownPriceQuery does not read these.

-- 1. What needs a price ------------------------------------------------------------------------------------------------------
create table price_request (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  project_id    uuid not null references project(id),
  object        text not null check (length(trim(object)) between 3 and 120),
  needed_on     date,
  cancelled_at  timestamptz,
  version       int not null default 0,
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  updated_by    uuid references app_user(id),
  updated_at    timestamptz
);
create index ix_price_request_list on price_request (org_id, project_id, created_at desc);
create index ix_price_request_project on price_request (project_id);

create table price_request_line (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  request_id  uuid not null references price_request(id) on delete cascade,
  item_id     uuid not null references stock_item(id),
  quantity    numeric(18,4) not null check (quantity > 0),
  position    int not null
);
create unique index uq_price_request_line on price_request_line (request_id, item_id);
create index ix_price_request_line_org on price_request_line (org_id, request_id);
create index ix_price_request_line_item on price_request_line (item_id);
comment on column price_request_line.quantity is 'DV7: our quantity, in the unit of the item. The quotes are compared on it, never on the quantity of the supplier.';

-- 2. The paper of the supplier -----------------------------------------------------------------------------------------------
create table supplier_quote (
  id               uuid primary key default gen_random_uuid(),
  org_id           uuid not null references organization(id),
  project_id       uuid not null references project(id),
  supplier_id      uuid not null references party(id),
  request_id       uuid references price_request(id),
  number           text check (length(number) <= 60),
  quoted_on        date,
  valid_until      date,
  discount_pct     numeric(6,3) not null default 0 check (discount_pct >= 0 and discount_pct < 100),
  transport        text not null default 'UNKNOWN' check (transport in ('INCLUDED', 'EXTRA', 'UNKNOWN')),
  transport_amount numeric(18,3) check (transport_amount >= 0),
  delivery_days    int check (delivery_days between 0 and 730),
  payment_days     int check (payment_days between 0 and 365),
  printed_total    numeric(18,3) check (printed_total >= 0),
  total_ht         numeric(18,3),
  note             text check (length(note) <= 1000),
  document_id      uuid references document(id),
  read_by          text not null default 'TYPED' check (read_by in ('TYPED', 'EXCEL', 'TEXT_PDF', 'AI')),
  state            text not null default 'DRAFT' check (state in ('DRAFT', 'CHECKED', 'REPLACED', 'CANCELLED')),
  gap_reason       text check (length(trim(gap_reason)) between 3 and 300),
  cancel_reason    text check (length(trim(cancel_reason)) between 3 and 300),
  replaces_id      uuid references supplier_quote(id),
  checked_by       uuid references app_user(id),
  checked_at       timestamptz,
  version          int not null default 0,
  created_by       uuid not null references app_user(id),
  created_at       timestamptz not null default now(),
  updated_by       uuid references app_user(id),
  updated_at       timestamptz,
  constraint chk_supplier_quote_transport check (transport = 'EXTRA' or transport_amount is null),
  constraint chk_supplier_quote_checked check (state not in ('CHECKED', 'REPLACED') or (checked_at is not null and checked_by is not null and quoted_on is not null)),
  constraint chk_supplier_quote_cancel check ((state = 'CANCELLED') = (cancel_reason is not null))
);
create index ix_supplier_quote_list on supplier_quote (org_id, state, quoted_on desc);
create index ix_supplier_quote_project on supplier_quote (project_id);
create index ix_supplier_quote_supplier on supplier_quote (supplier_id);
create index ix_supplier_quote_request on supplier_quote (request_id) where request_id is not null;
create index ix_supplier_quote_document on supplier_quote (document_id) where document_id is not null;
create unique index uq_supplier_quote_correction on supplier_quote (replaces_id) where replaces_id is not null and state <> 'CANCELLED';
comment on column supplier_quote.total_ht is 'Lines less the discount, without transport; written by HYDRA (QuoteRules). Null while a quantity or a price is missing.';
comment on column supplier_quote.read_by is 'DV2: who read the paper. Whatever read it, a person confirms it before it is CHECKED.';

create table supplier_quote_line (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  quote_id      uuid not null references supplier_quote(id) on delete cascade,
  position      int not null,
  reference     text check (length(reference) <= 60),
  words         text check (length(words) <= 300),
  item_id       uuid references stock_item(id),
  factor        numeric(18,6) check (factor > 0),
  quantity      numeric(18,4) check (quantity > 0),
  unit          text check (length(unit) <= 20),
  unit_price    numeric(18,3) check (unit_price >= 0),
  discount_pct  numeric(6,3) not null default 0 check (discount_pct >= 0 and discount_pct <= 100),
  vat_rate      numeric(6,3) check (vat_rate between 0 and 100),
  printed_total numeric(18,3) check (printed_total >= 0),
  as_read       jsonb,
  constraint chk_supplier_quote_line_factor check (item_id is not null or factor is null)
);
create index ix_supplier_quote_line on supplier_quote_line (org_id, quote_id);
create index ix_supplier_quote_line_quote on supplier_quote_line (quote_id);
create index ix_supplier_quote_line_item on supplier_quote_line (item_id) where item_id is not null;
comment on column supplier_quote_line.factor is 'DV6: how many of our units are in one unit of the supplier (a bar of 6 m = 6). Null = nobody said it, so the line is not compared.';
comment on column supplier_quote_line.as_read is 'What a reader of files found, never changed: it stays beside what the person confirmed. Null when typed.';

-- 3. The names a supplier gives ----------------------------------------------------------------------------------------------
create table supplier_item_name (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  supplier_id  uuid not null references party(id),
  name_key     text not null,
  unit_key     text not null,
  item_id      uuid not null references stock_item(id),
  factor       numeric(18,6) not null check (factor > 0),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  updated_by   uuid references app_user(id),
  updated_at   timestamptz
);
create unique index uq_supplier_item_name on supplier_item_name (org_id, supplier_id, name_key, unit_key);
create index ix_supplier_item_name_supplier on supplier_item_name (supplier_id);
create index ix_supplier_item_name_item on supplier_item_name (item_id);
comment on table supplier_item_name is 'DV4: a person said once which material this reference AND these words are (one reference is printed on several materials). Used alone afterwards, for this supplier only.';

do $$
declare t text;
begin
  foreach t in array array['price_request', 'price_request_line', 'supplier_quote', 'supplier_quote_line', 'supplier_item_name'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update on %I to hydra_app', t);
    execute format('revoke delete on %I from hydra_app', t);
  end loop;
end $$;
grant delete on price_request_line, supplier_quote_line to hydra_app;
select hydra_enable_history('price_request');
select hydra_enable_history('price_request_line', 'request_id');
select hydra_enable_history('supplier_quote');
select hydra_enable_history('supplier_quote_line', 'quote_id');
select hydra_enable_history('supplier_item_name', 'supplier_id');
