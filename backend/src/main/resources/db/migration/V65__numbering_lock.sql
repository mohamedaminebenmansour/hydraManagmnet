-- F8 (doc 36 P11 + P12, EX-S9.4, BR-X-16 LOCKED_PERIOD). Decision D136.
-- * Legal numbering per company × document type × year, given at validation, without gap: the counter row is
--   locked by the validating transaction, so parallel validations wait their turn and a rollback gives the number back.
-- * A BC that has left DRAFT is frozen (number, chantier, supplier, date, lines). Correction = a new BC (replaces_id).
-- * Month closing per company or per chantier; F8 applies it to BCs, caisse joins in V1 (same function).
-- The service checks first with a French message; these triggers are the safety net. Their messages start with
-- « HYDRA:<code>: » and the API turns them into a 409 (GlobalExceptionHandler).

-- 1. Number series ------------------------------------------------------------------------------------------------
create table if not exists doc_number_series (
  org_id      uuid    not null references organization(id),
  doc_type    text    not null,
  year        int     not null check (year between 2000 and 2999),
  prefix      text    not null,
  last_value  int     not null default 0 check (last_value >= 0),
  updated_at  timestamptz not null default now(),
  primary key (org_id, doc_type, year)
);
alter table doc_number_series enable row level security;
alter table doc_number_series force row level security;
drop policy if exists tenant_isolation on doc_number_series;
create policy tenant_isolation on doc_number_series for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
-- History (F3): every number taken leaves a dated trace in change_log — the proof that the series has no gap.
select hydra_enable_history('doc_number_series');

-- Next number of a series (1, 2, …). Invoker rights: runs under the caller's RLS.
create or replace function hydra_next_number(p_org uuid, p_type text, p_year int, p_prefix text)
returns int language sql volatile as $$
  insert into doc_number_series as s (org_id, doc_type, year, prefix, last_value)
  values (p_org, p_type, p_year, p_prefix, 1)
  on conflict (org_id, doc_type, year)
  do update set last_value = s.last_value + 1, updated_at = now()
  returning last_value;
$$;
grant execute on function hydra_next_number(uuid, text, int, text) to hydra_app;

-- 2. BC number and correction link -------------------------------------------------------------------------------
alter table purchase_order add column if not exists number text;
alter table purchase_order add column if not exists replaces_id uuid references purchase_order(id);
create unique index if not exists uq_po_org_number on purchase_order (org_id, number) where number is not null;
create index if not exists idx_po_org_replaces on purchase_order (org_id, replaces_id) where replaces_id is not null;

-- 3. Closed months ------------------------------------------------------------------------------------------------
create table if not exists period_close (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  project_id     uuid references project(id),            -- null = the whole company
  month          date not null check (month = date_trunc('month', month)::date),
  closed_by      uuid not null references app_user(id),
  closed_at      timestamptz not null default now(),
  reopened_by    uuid references app_user(id),
  reopened_at    timestamptz,
  reopen_reason  text,
  check ((reopened_at is null) = (reopened_by is null)),
  check (reopened_at is null or length(trim(coalesce(reopen_reason, ''))) > 0)
);
-- One active close per company / chantier and month (a re-opened row stays as history).
create unique index if not exists uq_period_close_active
  on period_close (org_id, coalesce(project_id, '00000000-0000-0000-0000-000000000000'::uuid), month)
  where reopened_at is null;
create index if not exists idx_period_close_org_month on period_close (org_id, month);
alter table period_close enable row level security;
alter table period_close force row level security;
drop policy if exists tenant_isolation on period_close;
create policy tenant_isolation on period_close for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('period_close');

-- True when the month of p_day is closed for the whole company or for this chantier.
create or replace function hydra_month_closed(p_org uuid, p_project uuid, p_day date)
returns boolean language sql stable as $$
  select p_day is not null and exists (
    select 1 from period_close c
     where c.org_id = p_org and c.reopened_at is null
       and c.month = date_trunc('month', p_day)::date
       and (c.project_id is null or c.project_id = p_project));
$$;
grant execute on function hydra_month_closed(uuid, uuid, date) to hydra_app;

-- 4. BC lock ------------------------------------------------------------------------------------------------------
create or replace function hydra_po_guard() returns trigger language plpgsql as $$
begin
  if tg_op = 'DELETE' then
    if old.status <> 'DRAFT' then
      raise exception 'HYDRA:BC_LOCKED:Un bon de commande validé ne peut pas être supprimé ; annulez-le.';
    end if;
    return old;
  end if;

  if tg_op = 'UPDATE' and old.status <> 'DRAFT' then
    if (old.number is not null and new.number is distinct from old.number)
       or new.project_id is distinct from old.project_id
       or new.supplier_party_id is distinct from old.supplier_party_id
       or new.ordered_at is distinct from old.ordered_at
       or new.reference is distinct from old.reference
       or new.replaces_id is distinct from old.replaces_id
       or new.org_id is distinct from old.org_id then
      raise exception 'HYDRA:BC_LOCKED:Ce bon de commande n''est plus en brouillon : il ne peut plus être modifié. Utilisez « Corriger ».';
    end if;
  end if;

  -- Closed month (BR-X-16).
  --  * new BC, or a draft moved to another date, or a draft sent to visa / validated: checked on its date;
  --  * a BC already out of draft: frozen, except CONFIRMED → CLOSED (reception) and a refusal back to DRAFT.
  if tg_op = 'INSERT'
     or (old.status = 'DRAFT' and (new.status <> 'DRAFT' or new.ordered_at is distinct from old.ordered_at)) then
    if hydra_month_closed(new.org_id, new.project_id, new.ordered_at) then
      raise exception 'HYDRA:PERIOD_CLOSED:Le mois du % est clôturé : choisissez une date dans un mois ouvert.',
        to_char(new.ordered_at, 'DD/MM/YYYY');
    end if;
  elsif old.status <> 'DRAFT'
        and not (old.status = 'CONFIRMED' and new.status = 'CLOSED')
        and not (old.status = 'PENDING_APPROVAL' and new.status = 'DRAFT')
        and hydra_month_closed(new.org_id, new.project_id, new.ordered_at) then
    raise exception 'HYDRA:PERIOD_CLOSED:Le mois du % est clôturé : ce bon de commande est figé.',
      to_char(new.ordered_at, 'DD/MM/YYYY');
  end if;
  return new;
end $$;

drop trigger if exists trg_po_guard on purchase_order;
create trigger trg_po_guard before insert or update or delete on purchase_order
  for each row execute function hydra_po_guard();

create or replace function hydra_po_line_guard() returns trigger language plpgsql as $$
declare
  v_status text;
begin
  select status into v_status from purchase_order
   where id = case when tg_op = 'DELETE' then old.purchase_order_id else new.purchase_order_id end;
  if v_status is not null and v_status <> 'DRAFT' then
    raise exception 'HYDRA:BC_LOCKED:Les lignes d''un bon de commande qui n''est plus en brouillon ne changent plus.';
  end if;
  return case when tg_op = 'DELETE' then old else new end;
end $$;

drop trigger if exists trg_po_line_guard on purchase_order_line;
create trigger trg_po_line_guard before insert or update or delete on purchase_order_line
  for each row execute function hydra_po_line_guard();

-- 5. Permissions --------------------------------------------------------------------------------------------------
insert into permission (id, description) values
 ('PERIOD_CLOSE',  'Clôturer un mois (société ou chantier)'),
 ('PERIOD_REOPEN', 'Rouvrir un mois clôturé (motif obligatoire)')
on conflict (id) do nothing;

insert into role_permission (role_id, permission_id)
select r.id, p.id
  from role r join permission p on p.id in ('PERIOD_CLOSE', 'PERIOD_REOPEN')
 where r.code = 'OWNER'
on conflict (role_id, permission_id) do nothing;

insert into role_permission (role_id, permission_id)
select r.id, 'PERIOD_CLOSE' from role r where r.code = 'DIRECTION'
on conflict (role_id, permission_id) do nothing;
