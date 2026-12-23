-- V109 — T85 (docs/modules/platform/taux-dates.md, D216): a legal rate has a first day; old papers keep theirs.

-- 1. The rate. ------------------------------------------------------------------------------------------------------------------------------------------------
create table tax_rate (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  kind          text not null check (kind in ('VAT', 'CLIENT_RS', 'CLIENT_VAT')),
  rate          numeric(5,2) not null check (rate between 0 and 100),
  valid_from    date not null,
  general       boolean not null default true,
  reason        text not null check (length(trim(reason)) between 3 and 300),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  cancelled_by  uuid references app_user(id),
  cancelled_at  timestamptz,
  constraint chk_tax_rate_cancel check ((cancelled_at is null) = (cancelled_by is null)),
  constraint chk_tax_rate_bounds check (rate <= case kind when 'VAT' then 30 when 'CLIENT_RS' then 15 else 100 end)
);
comment on column tax_rate.kind is 'VAT: TVA; CLIENT_RS: retenue à la source kept by the client; CLIENT_VAT: share of the TVA kept by the client.';
comment on column tax_rate.general is 'Also proposed on the next market or contract. false: only for what it was applied to.';
create index ix_tax_rate_org on tax_rate (org_id, kind, valid_from);

-- 2. Where it applies. valid_from: later than the rate when a paper already existed (TX2). ----------------------------------------------------------------------
create table tax_rate_use (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  tax_rate_id  uuid not null references tax_rate(id),
  market_id    uuid references mkt_market(id),
  contract_id  uuid references sub_contract(id),
  valid_from   date not null,
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  constraint chk_tax_rate_use_one check (num_nonnulls(market_id, contract_id) = 1)
);
create unique index uq_tax_rate_use on tax_rate_use (tax_rate_id, coalesce(market_id, contract_id));
create index ix_tax_rate_use_market on tax_rate_use (org_id, market_id) where market_id is not null;
create index ix_tax_rate_use_contract on tax_rate_use (org_id, contract_id) where contract_id is not null;

-- 3. TX2, TX7: a use never touches an issued paper, neither when it comes nor when it goes. -------------------------------------------------------------------
create or replace function hydra_tax_paper_after(p_market uuid, p_contract uuid, p_day date) returns boolean language sql stable as $$
  select exists (select 1 from mkt_decompte d where d.market_id = p_market and d.status = 'ISSUED' and d.archived_at is null and d.period_end >= p_day)
      or exists (select 1 from sub_attachment a where a.contract_id = p_contract and a.status = 'VALIDATED' and a.archived_at is null and a.period_end >= p_day)
$$;
grant execute on function hydra_tax_paper_after(uuid, uuid, date) to hydra_app;

create or replace function hydra_tax_rate_guard() returns trigger language plpgsql as $$
begin
  if tg_table_name = 'tax_rate_use' then
    if tg_op <> 'INSERT' then raise exception 'HYDRA:TAX_RATE_LOCKED:Un taux appliqué ne se modifie pas : annulez-le, ou saisissez le nouveau taux avec sa date.'; end if;
    if hydra_tax_paper_after(new.market_id, new.contract_id, new.valid_from) then
      raise exception 'HYDRA:TAX_RATE_PAPER:Un décompte ou un attachement existe déjà après cette date : il garde son taux. Rechargez la page.';
    end if;
    return new;
  end if;
  if tg_op = 'DELETE' or old.cancelled_at is not null
     or (to_jsonb(new) - array['cancelled_at', 'cancelled_by']) <> (to_jsonb(old) - array['cancelled_at', 'cancelled_by']) then
    raise exception 'HYDRA:TAX_RATE_LOCKED:Un taux enregistré ne se modifie pas : annulez-le, ou saisissez le nouveau taux avec sa date.';
  end if;
  if exists (select 1 from tax_rate_use u where u.tax_rate_id = old.id and hydra_tax_paper_after(u.market_id, u.contract_id, u.valid_from)) then
    raise exception 'HYDRA:TAX_RATE_USED:Un décompte ou un attachement a déjà utilisé ce taux : il ne s''annule plus. Saisissez le bon taux avec sa date de départ.';
  end if;
  return new;
end $$;
create trigger trg_tax_rate_guard before update or delete on tax_rate for each row execute function hydra_tax_rate_guard();
create trigger trg_tax_rate_use_guard before insert or update or delete on tax_rate_use for each row execute function hydra_tax_rate_guard();

-- 4. Row security and history (DB-01). ------------------------------------------------------------------------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['tax_rate', 'tax_rate_use'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
select hydra_enable_history('tax_rate');
select hydra_enable_history('tax_rate_use', 'tax_rate_id');
