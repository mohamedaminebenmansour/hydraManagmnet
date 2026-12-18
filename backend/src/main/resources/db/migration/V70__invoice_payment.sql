-- V70 — Money V1.3 (docs/modules/tresorerie.md, 39 R1 / R5 / R7, 46 D-IM1, D143): supplier invoice -> payment.
--   1. « Siège »: one permanent project per company for office costs, members = the people who keep the money;
--   2. facture: withheld amount, frozen once validated, no cancel while a payment exists;
--   3. payment_allocation: how much of a payment goes to an invoice, and what is left to pay (view);
--   4. cash_movement.no_invoice_reason: a supplier paid without an invoice, with the reason.

-- 1. Siège ----------------------------------------------------------------------------------------------------------
alter table project add column if not exists kind text not null default 'CHANTIER';
alter table project drop constraint if exists project_kind_check;
alter table project add constraint project_kind_check check (kind in ('CHANTIER', 'SIEGE'));
alter table project drop constraint if exists project_siege_open_check;
alter table project add constraint project_siege_open_check check (kind <> 'SIEGE' or status = 'ACTIF');
create unique index if not exists uq_project_org_siege on project (org_id) where kind = 'SIEGE';

-- Rent and salaries are not for every site manager: only the people who keep the money are members of the Siège.
-- Being members, they pass every existing check (lists, visas, documents) with no special case.
create or replace function hydra_keeps_money(p_user uuid) returns boolean language sql stable as $$
  select exists (select 1 from user_role ur
                   join role_permission rp on rp.role_id = ur.role_id and rp.permission_id = 'CASH_POST'
                  where ur.user_id = p_user)
$$;

create or replace function hydra_ensure_head_office(p_org uuid) returns uuid language plpgsql as $$
declare
  v_id uuid;
  v_by uuid;
begin
  select id into v_id from project where org_id = p_org and kind = 'SIEGE';
  if v_id is not null then return v_id; end if;
  select id into v_by from app_user where org_id = p_org order by is_owner desc, created_at, id limit 1;
  if v_by is null then return null; end if;
  insert into project (org_id, code, name, status, kind, created_by)
  values (p_org, case when exists (select 1 from project where org_id = p_org and code = 'SIEGE') then null
                      else 'SIEGE' end,               -- a chantier may already use this code
          'Siège', 'ACTIF', 'SIEGE', v_by) returning id into v_id;
  insert into project_member (project_id, user_id, project_role, can_upload, created_by)
  select v_id, u.id, 'ENGINEER', true, v_by from app_user u
   where u.org_id = p_org and hydra_keeps_money(u.id)
  on conflict (project_id, user_id) do nothing;
  return v_id;
exception when unique_violation then                  -- created by someone else at the same moment
  select id into v_id from project where org_id = p_org and kind = 'SIEGE';
  return v_id;
end $$;

-- A person who gets, or loses, a role that keeps the money joins, or leaves, the Siège.
create or replace function hydra_siege_members() returns trigger language plpgsql as $$
declare
  v_user uuid := case when tg_op = 'DELETE' then old.user_id else new.user_id end;
  v_siege uuid;
begin
  select p.id into v_siege from project p join app_user u on u.org_id = p.org_id
   where u.id = v_user and p.kind = 'SIEGE';
  if v_siege is null then return null; end if;
  if hydra_keeps_money(v_user) then
    insert into project_member (project_id, user_id, project_role, can_upload)
    values (v_siege, v_user, 'ENGINEER', true) on conflict (project_id, user_id) do nothing;
  else
    delete from project_member where project_id = v_siege and user_id = v_user;
  end if;
  return null;
end $$;
drop trigger if exists trg_siege_members on user_role;
create trigger trg_siege_members after insert or delete on user_role
  for each row execute function hydra_siege_members();

select hydra_ensure_head_office(id) from organization;

-- 2. Invoice --------------------------------------------------------------------------------------------------------
alter table facture add column if not exists withheld_amount numeric(18,3) not null default 0;
alter table facture drop constraint if exists facture_withheld_check;
alter table facture add constraint facture_withheld_check check (withheld_amount >= 0);

-- « F-0012 », « f 0012 » and « F/0012 » are the same invoice number.
create or replace function hydra_invoice_key(p_ref text) returns text language sql immutable as $$
  select upper(regexp_replace(coalesce(p_ref, ''), '[^[:alnum:]]', '', 'g'))
$$;
create index if not exists idx_fac_org_supplier_key on facture (org_id, supplier_party_id, hydra_invoice_key(reference))
  where status <> 'CANCELLED';
create index if not exists idx_fac_org_due on facture (org_id, due_date) where status = 'VALIDATED';

-- 3. Allocation -----------------------------------------------------------------------------------------------------
create table if not exists payment_allocation (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  facture_id   uuid not null references facture(id),
  movement_id  uuid not null references cash_movement(id) on delete cascade,   -- only a draft can be deleted
  amount       numeric(18,3) not null check (amount > 0),
  created_by   uuid references app_user(id),
  created_at   timestamptz not null default now(),
  unique (facture_id, movement_id)
);
create index if not exists idx_payment_allocation_movement on payment_allocation (movement_id);
create index if not exists idx_payment_allocation_org on payment_allocation (org_id);

-- Payments already linked to an invoice (V35 column), before row-level security is switched on.
insert into payment_allocation (org_id, facture_id, movement_id, amount, created_by, created_at)
select m.org_id, m.facture_id, m.id, m.amount, m.created_by, m.created_at
  from cash_movement m
 where m.facture_id is not null and m.movement_type = 'OUT' and m.reverses_id is null and m.amount > 0
on conflict (facture_id, movement_id) do nothing;

alter table payment_allocation enable row level security;
alter table payment_allocation force row level security;
drop policy if exists tenant_isolation on payment_allocation;
create policy tenant_isolation on payment_allocation for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('payment_allocation');

-- The share of a validated payment never changes: the payment is reversed, as in the ledger.
create or replace function hydra_allocation_guard() returns trigger language plpgsql as $$
declare v_status text;
begin
  select status into v_status from cash_movement where id = old.movement_id;
  if v_status is not null and v_status <> 'DRAFT' then
    raise exception 'HYDRA:CASH_LOCKED:Paiement validé : son lien avec la facture ne change plus. Utilisez « Contre-passer ».';
  end if;
  return case when tg_op = 'DELETE' then old else new end;
end $$;
drop trigger if exists trg_allocation_guard on payment_allocation;
create trigger trg_allocation_guard before update or delete on payment_allocation
  for each row execute function hydra_allocation_guard();

-- PAID: validated and not reversed. IN_PROGRESS: its visa is running. NONE: draft, refused, void or reversed, so the
-- amount is free again without any code to run.
create or replace view payment_allocation_state with (security_invoker = true) as
select a.org_id, a.facture_id, a.movement_id, a.amount,
       case when m.status = 'POSTED'
                 and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED') then 'PAID'
            when m.status = 'DRAFT'
                 and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING')
                 then 'IN_PROGRESS'
            else 'NONE' end as state
  from payment_allocation a join cash_movement m on m.id = a.movement_id;
grant select on payment_allocation_state to hydra_app;

create or replace view facture_balance with (security_invoker = true) as
select f.org_id, f.id as facture_id,
       f.amount_ttc - f.withheld_amount as net_to_pay,
       s.paid, s.in_progress,
       f.amount_ttc - f.withheld_amount - s.paid - s.in_progress as left_to_pay
  from facture f
  cross join lateral (
    select coalesce(sum(a.amount) filter (where a.state = 'PAID'), 0) as paid,
           coalesce(sum(a.amount) filter (where a.state = 'IN_PROGRESS'), 0) as in_progress
      from payment_allocation_state a where a.facture_id = f.id) s;
grant select on facture_balance to hydra_app;

-- Invoice lock (after the allocation table, which it reads) ------------------------------------------------------------
create or replace function hydra_facture_guard() returns trigger language plpgsql as $$
declare
  v_open text[] := array['status', 'document_id', 'notes', 'created_at', 'updated_at'];
begin
  if tg_op = 'DELETE' then
    if old.status <> 'DRAFT' then
      raise exception 'HYDRA:FACTURE_LOCKED:Une facture validée ne se supprime pas : annulez-la.';
    end if;
    return old;
  end if;
  if coalesce(current_setting('hydra.party_merge', true), '') = 'on'
     and new.supplier_party_id is distinct from old.supplier_party_id then
    return new;                                       -- F4 merge: same company, new party id only
  end if;
  if old.status <> 'DRAFT' then
    if to_jsonb(new) - v_open is distinct from to_jsonb(old) - v_open then
      raise exception 'HYDRA:FACTURE_LOCKED:Facture validée : elle ne se modifie plus. Annulez-la et saisissez-la à nouveau.';
    end if;
    if new.status is distinct from old.status and not (old.status = 'VALIDATED' and new.status = 'CANCELLED') then
      raise exception 'HYDRA:FACTURE_LOCKED:Changement d''état impossible pour cette facture.';
    end if;
  end if;
  if new.status = 'CANCELLED' and old.status <> 'CANCELLED'
     and exists (select 1 from payment_allocation_state a where a.facture_id = old.id and a.state <> 'NONE') then
    raise exception 'HYDRA:FACTURE_HAS_PAYMENT:Cette facture a un paiement validé ou en cours : contre-passez-le d''abord.';
  end if;
  return new;
end $$;
drop trigger if exists trg_facture_guard on facture;
create trigger trg_facture_guard before update or delete on facture
  for each row execute function hydra_facture_guard();

create or replace function hydra_facture_line_guard() returns trigger language plpgsql as $$
declare v_status text;
begin
  select status into v_status from facture
   where id = case when tg_op = 'DELETE' then old.facture_id else new.facture_id end;
  if v_status is not null and v_status <> 'DRAFT' then
    raise exception 'HYDRA:FACTURE_LOCKED:Les lignes d''une facture validée ne changent plus.';
  end if;
  return case when tg_op = 'DELETE' then old else new end;
end $$;
drop trigger if exists trg_facture_line_guard on facture_line;
create trigger trg_facture_line_guard before insert or update or delete on facture_line
  for each row execute function hydra_facture_line_guard();

-- 4. Supplier paid without an invoice ----------------------------------------------------------------------------------
alter table cash_movement add column if not exists no_invoice_reason text;
