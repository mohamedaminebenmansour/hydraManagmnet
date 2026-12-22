-- V91 — T27 (docs/modules/market/spec.md, D167): the client market of a chantier and its décomptes, short version.
-- Prices are the lines of the chantier's active bordereau (read-only once active). Only what a person types is stored, plus the figures of an
-- issued décompte: a document sent to the client never changes (MK5, FIELD-LESSONS A14).

-- 1. The market: one per chantier (MK6). --------------------------------------------------------------------------------------
create table if not exists mkt_market (
  id                     uuid primary key default gen_random_uuid(),
  org_id                 uuid not null references organization(id),
  project_id             uuid not null references project(id),
  party_id               uuid not null references party(id),
  reference              text not null check (length(trim(reference)) between 1 and 60),
  signed_on              date,
  vat_rate               numeric(5,2) not null default 19 check (vat_rate between 0 and 30),
  retention_rate         numeric(5,2) not null default 10 check (retention_rate between 0 and 20),
  retention_base         text not null default 'TTC' check (retention_base in ('HT', 'TTC')),
  rs_rate                numeric(5,2) not null default 1.5 check (rs_rate between 0 and 15),
  vat_withholding_rate   numeric(5,2) not null default 25 check (vat_withholding_rate between 0 and 100),
  advance_amount         numeric(18,3) not null default 0 check (advance_amount >= 0),
  advance_recovery_rate  numeric(5,2) not null default 0 check (advance_recovery_rate between 0 and 100),
  note                   text check (note is null or length(note) <= 1000),
  version                integer not null default 0,
  archived_at            timestamptz,
  created_by             uuid not null references app_user(id),
  created_at             timestamptz not null default now(),
  updated_by             uuid references app_user(id),
  updated_at             timestamptz
);
create unique index if not exists uq_mkt_market_project on mkt_market (org_id, project_id) where archived_at is null;
create index if not exists idx_mkt_market_party on mkt_market (org_id, party_id);

-- 2. Décomptes: the quantity of the period is typed, the cumul is calculated (MK4); the figures are frozen at issue (MK5). ---------
create table if not exists mkt_decompte (
  id              uuid primary key default gen_random_uuid(),
  org_id          uuid not null references organization(id),
  market_id       uuid not null references mkt_market(id),
  number          integer not null check (number > 0),
  client_ref      text check (client_ref is null or length(client_ref) <= 40),
  period_end      date not null,
  status          text not null default 'DRAFT' check (status in ('DRAFT', 'ISSUED')),
  note            text check (note is null or length(note) <= 1000),
  works_ht        numeric(18,3),
  previous_ht     numeric(18,3),
  period_ht       numeric(18,3),
  vat             numeric(18,3),
  retention       numeric(18,3),
  advance_repaid  numeric(18,3),
  rs              numeric(18,3),
  vat_withheld    numeric(18,3),
  net             numeric(18,3),
  issued_by       uuid references app_user(id),
  issued_at       timestamptz,
  version         integer not null default 0,
  archived_at     timestamptz,
  created_by      uuid not null references app_user(id),
  created_at      timestamptz not null default now(),
  updated_by      uuid references app_user(id),
  updated_at      timestamptz,
  constraint chk_mkt_decompte_issued check ((status = 'ISSUED') = (issued_at is not null and issued_by is not null and net is not null))
);
create unique index if not exists uq_mkt_decompte_number on mkt_decompte (org_id, market_id, number) where archived_at is null;
create unique index if not exists uq_mkt_decompte_draft on mkt_decompte (org_id, market_id) where status = 'DRAFT' and archived_at is null;

create table if not exists mkt_decompte_line (
  id                  uuid primary key default gen_random_uuid(),
  org_id              uuid not null references organization(id),
  decompte_id         uuid not null references mkt_decompte(id),
  bordereau_line_id   uuid not null references bordereau_line(id),
  article_key         text not null check (length(article_key) between 1 and 400),
  quantity            numeric(18,4) not null,
  constraint uq_mkt_decompte_line unique (decompte_id, article_key)
);
create index if not exists idx_mkt_decompte_line_dec on mkt_decompte_line (org_id, decompte_id);

-- 3. An issued décompte is frozen, with its lines; the rates of a market with an issued décompte do not change (MK5, MK6). -------
create or replace function hydra_mkt_guard() returns trigger language plpgsql as $$
begin
  if tg_table_name = 'mkt_decompte' then
    if tg_op = 'DELETE' then
      raise exception 'HYDRA:MKT_DECOMPTE_LOCKED:Un décompte ne se supprime pas : abandonnez le brouillon.';
    end if;
    if old.status = 'ISSUED' then
      raise exception 'HYDRA:MKT_DECOMPTE_LOCKED:Un décompte émis ne se modifie pas : corrigez avec le décompte suivant.';
    end if;
    return new;
  end if;
  if tg_table_name = 'mkt_decompte_line' then
    if exists (select 1 from mkt_decompte d where d.id in (new.decompte_id, old.decompte_id) and d.status = 'ISSUED') then
      raise exception 'HYDRA:MKT_DECOMPTE_LOCKED:Un décompte émis ne se modifie pas : corrigez avec le décompte suivant.';
    end if;
    return coalesce(new, old);
  end if;
  -- mkt_market: once a décompte is issued, the rates and the chantier stay as they were.
  if exists (select 1 from mkt_decompte d where d.market_id = old.id and d.status = 'ISSUED')
     and (tg_op = 'DELETE' or new.project_id is distinct from old.project_id or new.party_id is distinct from old.party_id
          or new.vat_rate is distinct from old.vat_rate or new.retention_rate is distinct from old.retention_rate
          or new.retention_base is distinct from old.retention_base or new.rs_rate is distinct from old.rs_rate
          or new.vat_withholding_rate is distinct from old.vat_withholding_rate or new.advance_amount is distinct from old.advance_amount
          or new.advance_recovery_rate is distinct from old.advance_recovery_rate or new.archived_at is distinct from old.archived_at) then
    raise exception 'HYDRA:MKT_MARKET_LOCKED:Un décompte est déjà émis : les taux, le client et l''avance de ce marché ne changent plus.';
  end if;
  return coalesce(new, old);
end $$;

drop trigger if exists trg_mkt_decompte_guard on mkt_decompte;
create trigger trg_mkt_decompte_guard before update or delete on mkt_decompte for each row execute function hydra_mkt_guard();
drop trigger if exists trg_mkt_decompte_line_guard on mkt_decompte_line;
create trigger trg_mkt_decompte_line_guard before insert or update or delete on mkt_decompte_line for each row execute function hydra_mkt_guard();
drop trigger if exists trg_mkt_market_guard on mkt_market;
create trigger trg_mkt_market_guard before update or delete on mkt_market for each row execute function hydra_mkt_guard();

-- 4. Row security and history, like every business table (DB-01). ----------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['mkt_market', 'mkt_decompte', 'mkt_decompte_line'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('drop policy if exists tenant_isolation on %I', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;

-- 5. Permissions (spec §3). -------------------------------------------------------------------------------------------------
insert into permission (id, description) values
 ('MARKET_READ',  'Voir les marchés clients, leurs décomptes et ce que le client doit'),
 ('MARKET_WRITE', 'Créer un marché client, préparer un décompte'),
 ('MARKET_ISSUE', 'Émettre un décompte (il ne change plus ensuite)')
on conflict (id) do nothing;

insert into role_permission (role_id, permission_id)
select r.id, g.perm
  from (values
    ('OWNER','MARKET_READ'), ('OWNER','MARKET_WRITE'), ('OWNER','MARKET_ISSUE'),
    ('DIRECTION','MARKET_READ'), ('FINANCE','MARKET_READ'), ('COMPTABLE_EXT','MARKET_READ'),
    ('CHEF_PROJET','MARKET_READ'), ('CHEF_PROJET','MARKET_WRITE'), ('CHEF_PROJET','MARKET_ISSUE'),
    ('CONDUCTEUR','MARKET_READ'), ('CONDUCTEUR','MARKET_WRITE')) as g(code, perm)
  join role r on r.code = g.code and (r.org_id is null or r.code = 'OWNER')
on conflict (role_id, permission_id) do nothing;
