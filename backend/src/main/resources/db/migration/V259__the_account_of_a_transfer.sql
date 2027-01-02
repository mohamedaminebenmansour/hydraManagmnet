-- V259 — T461 (docs/modules/cash/compte-bancaire.md CB-1 to CB-9): a transfer to an account that nobody else validated, or that has just changed, waits for a second person.
-- payment_account_check: who looked at the account of one payment, how, and which account it was. A RIB changed after that asks again, because the line names the RIB.

create table payment_account_check (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  movement_id    uuid not null references cash_movement(id),
  doubt          text not null check (doubt in ('NONE', 'WAITING', 'OWN', 'CHANGED')),
  rib_id         uuid references party_rib(id),          -- the account the money goes to; null: HYDRA knows none
  waiting_rib_id uuid references party_rib(id),          -- a new one was waiting for its validation
  checked_how    text check (checked_how in ('PHONE', 'DOCUMENT', 'IN_PERSON')),
  reason         text check (length(reason) between 3 and 500),
  alone          boolean not null default false,         -- the gérant passed alone: a reason is needed
  checked_by     uuid not null references app_user(id),
  checked_at     timestamptz not null default now(),
  constraint ck_payment_account_check_words check (reason is not null or checked_how is not null and not alone)
);
comment on table payment_account_check is 'T461: a person looked at the account of this transfer before the money left. Never changed, never deleted.';
create index ix_payment_account_check_movement on payment_account_check (movement_id, checked_at desc);
create index ix_payment_account_check_org on payment_account_check (org_id);
create index ix_payment_account_check_rib on payment_account_check (rib_id);
create index ix_payment_account_check_waiting on payment_account_check (waiting_rib_id);
create index ix_payment_account_check_by on payment_account_check (checked_by);
alter table payment_account_check enable row level security;
alter table payment_account_check force row level security;
create policy tenant_isolation on payment_account_check for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on payment_account_check to hydra_app;
select hydra_enable_history('payment_account_check', 'movement_id');
create trigger trg_payment_account_check_guard before update or delete on payment_account_check for each row execute function hydra_signed_paper_guard();

-- CB-2: what is not sure about the account of this third party. Null: nothing. One place, read by the payment, its page and « À faire ».
create or replace function hydra_account_doubt(p_party uuid, p_days numeric) returns text language plpgsql stable cost 1000 as $$
declare
  v_active party_rib;
begin
  if p_party is null then return null; end if;
  if exists (select 1 from party_rib w where w.party_id = p_party and w.status = 'PROPOSED') then return 'WAITING'; end if;
  select * into v_active from party_rib r where r.party_id = p_party and r.status = 'ACTIVE';
  if v_active.id is null then
    return (select 'NONE' from party p where p.id = p_party and (p.is_supplier or p.is_sub));
  end if;
  if v_active.own_approval and v_active.decision_note is null then return 'OWN'; end if;
  if v_active.decided_at > now() - p_days * interval '1 day' and exists (select 1 from party_rib o where o.party_id = p_party and o.status = 'REPLACED') then return 'CHANGED'; end if;
  return null;
end $$;

-- CB-7: the transfers that wait for somebody to look at the account. The setting of the company is read like ControlRules does: no row = the first day (AccountCheckTest keeps both equal).
create or replace view payment_account_waits with (security_invoker = true) as
select m.id as movement_id, m.org_id, m.project_id, m.from_pot_id, m.party_id, m.amount, m.created_by, m.process_instance_id, m.created_at, a.id as rib_id, w.id as waiting_rib_id,
       a.proposed_by as rib_by, w.proposed_by as waiting_by
  from cash_movement m
  left join control_rule c on c.org_id = m.org_id and c.code = 'PAY_ACCOUNT'
  left join party_rib a on a.party_id = m.party_id and a.status = 'ACTIVE'
  left join party_rib w on w.party_id = m.party_id and w.status = 'PROPOSED'
 where m.status = 'DRAFT' and m.movement_type = 'OUT' and m.payment_mode = 'VIREMENT' and m.party_id is not null and m.process_instance_id is not null
   and coalesce(c.mode, 'SECOND') = 'SECOND' and m.amount >= coalesce(c.from_amount, 0)
   and hydra_account_doubt(m.party_id, coalesce(c.limit_value, 15)) is not null
   and not exists (select 1 from payment_account_check k where k.movement_id = m.id and k.rib_id is not distinct from a.id and k.waiting_rib_id is not distinct from w.id);
grant select on payment_account_waits to hydra_app;
insert into module_part (module, kind, code) values ('CASH', 'ACTION', 'PAY_ACCOUNT');

-- A company that chose the ready set « Petite entreprise » keeps its way: a reason, not a second person (CT8).
insert into control_rule (org_id, code, mode, from_amount, limit_value, updated_by)
select e.org_id, 'PAY_ACCOUNT', 'REASON', 0, 15, e.actor from (
  select distinct on (l.org_id) l.org_id, l.details ->> 'set' as chosen, l.user_id as actor from event_log l where l.action = 'CONTROL_SET_CHOSEN' order by l.org_id, l.created_at desc) e
 where e.chosen = 'PETITE' and e.actor is not null
on conflict (org_id, code) do nothing;
