-- V114 — T93 (docs/modules/purchase/taxes-achat.md, D225): the taxes of a purchase are a list of the company; each value has a first day; an invoice keeps its own.

-- 1. The list (PX1, PX4, PX5). ----------------------------------------------------------------------------------------------------------------------------------
create table purchase_tax (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  name           text not null check (length(trim(name)) between 2 and 60),
  family         text not null check (family in ('VAT', 'OTHER')),
  mode           text not null check (mode in ('PERCENT', 'AMOUNT')),
  in_vat_base    boolean not null default false,
  follows_vat    boolean not null default false,
  sort_order     integer not null default 100,
  stopped_from   date,
  stopped_by     uuid references app_user(id),
  created_by     uuid references app_user(id),
  created_at     timestamptz not null default now(),
  constraint chk_purchase_tax_vat check (family <> 'VAT' or (mode = 'PERCENT' and not in_vat_base)),
  constraint chk_purchase_tax_follows check (not follows_vat or family = 'VAT')
);
comment on column purchase_tax.follows_vat is 'PX5: its value is the general TVA of the company (tax_rate), typed once.';
comment on column purchase_tax.stopped_from is 'PX4: from this day it is no longer proposed.';
create unique index uq_purchase_tax_name on purchase_tax (org_id, lower(name));

-- 2. Its values (PX2). created_by is empty for the values of the first day. ---------------------------------------------------------------------------------------
create table purchase_tax_value (
  id               uuid primary key default gen_random_uuid(),
  org_id           uuid not null references organization(id),
  purchase_tax_id  uuid not null references purchase_tax(id),
  value            numeric(12,3) not null check (value >= 0),
  valid_from       date not null,
  reason           text not null check (length(trim(reason)) between 3 and 300),
  created_by       uuid references app_user(id),
  created_at       timestamptz not null default now(),
  cancelled_by     uuid references app_user(id),
  cancelled_at     timestamptz,
  constraint chk_purchase_tax_value_cancel check ((cancelled_at is null) = (cancelled_by is null))
);
create unique index uq_purchase_tax_value on purchase_tax_value (purchase_tax_id, valid_from) where cancelled_at is null;
create index ix_purchase_tax_value_org on purchase_tax_value (org_id, purchase_tax_id);

-- 3. What one invoice carries (PX3). purchase_tax_id is empty for a tax written by hand (PX9). ----------------------------------------------------------------------
create table facture_tax (
  id               uuid primary key default gen_random_uuid(),
  org_id           uuid not null references organization(id),
  facture_id       uuid not null references facture(id) on delete cascade,
  purchase_tax_id  uuid references purchase_tax(id),
  name             text not null check (length(trim(name)) between 2 and 60),
  family           text not null check (family in ('VAT', 'OTHER')),
  mode             text not null check (mode in ('PERCENT', 'AMOUNT')),
  value            numeric(12,3) check (value >= 0),
  base             numeric(18,3) check (base >= 0),
  amount           numeric(18,3) not null check (amount >= 0),
  sort_order       integer not null default 0,
  created_by       uuid not null references app_user(id),
  created_at       timestamptz not null default now()
);
create index ix_facture_tax_facture on facture_tax (facture_id);
create index ix_facture_tax_org on facture_tax (org_id, purchase_tax_id);

-- 4. PX2, PX3: a value is only cancelled; the taxes of an invoice stop moving once it is validated. ------------------------------------------------------------------
create or replace function hydra_purchase_tax_guard() returns trigger language plpgsql as $$
declare v_status text;
begin
  if tg_table_name = 'purchase_tax_value' then
    if tg_op = 'DELETE' or old.cancelled_at is not null
       or (to_jsonb(new) - array['cancelled_at', 'cancelled_by']) <> (to_jsonb(old) - array['cancelled_at', 'cancelled_by']) then
      raise exception 'HYDRA:PURCHASE_TAX_LOCKED:Une valeur enregistrée ne se modifie pas : annulez-la, ou saisissez la nouvelle avec sa date.';
    end if;
    return new;
  end if;
  -- the invoice itself is gone in a cascade: nothing to protect
  select status into v_status from facture where id = case when tg_op = 'DELETE' then old.facture_id else new.facture_id end;
  if v_status is not null and v_status <> 'DRAFT' then
    raise exception 'HYDRA:FACTURE_TAX_LOCKED:Cette facture n''est plus un brouillon : ses taxes ne changent plus.';
  end if;
  return case when tg_op = 'DELETE' then old else new end;
end $$;
create trigger trg_purchase_tax_value_guard before update or delete on purchase_tax_value for each row execute function hydra_purchase_tax_guard();
create trigger trg_facture_tax_guard before insert or update or delete on facture_tax for each row execute function hydra_purchase_tax_guard();

-- 5. Row security and history (DB-01). --------------------------------------------------------------------------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['purchase_tax', 'purchase_tax_value', 'facture_tax'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
select hydra_enable_history('purchase_tax');
select hydra_enable_history('purchase_tax_value', 'purchase_tax_id');
select hydra_enable_history('facture_tax', 'facture_id');
