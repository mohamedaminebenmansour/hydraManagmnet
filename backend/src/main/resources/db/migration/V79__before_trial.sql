-- V1.10 / T17 (D154): what must be true before the trial month (docs/modules/cash/QUI-FAIT-FOI.md §4).
--   1. one bank line may be explained by several payments already entered (a grouped transfer);
--   2. a transfer between two of our banks is on both statements: one link per account, not one in all;
--   3. « did the bank see it? » has one answer, the view bank_seen.

-- 1. Grouped bank line -------------------------------------------------------------------------------------------
-- The line is EXPLAINED (allowed since V67) and its movements are here. No amount is copied: it is read on the movement.
create table if not exists bank_line_part (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  bank_line_id  uuid not null references bank_line(id) on delete cascade,
  movement_id   uuid not null references cash_movement(id),
  pot_id        uuid not null references cash_pot(id),
  created_by    uuid references app_user(id),
  created_at    timestamptz not null default now()
);
create unique index if not exists uq_bank_line_part_movement on bank_line_part (movement_id, pot_id);
create index if not exists idx_bank_line_part_line on bank_line_part (org_id, bank_line_id);
create index if not exists idx_bank_line_part_fk on bank_line_part (bank_line_id);
create index if not exists idx_bank_line_part_pot on bank_line_part (pot_id);

alter table bank_line_part enable row level security;
alter table bank_line_part force row level security;
drop policy if exists tenant_isolation on bank_line_part;
create policy tenant_isolation on bank_line_part for all using (org_id = (select hydra_current_org()))
  with check (org_id = (select hydra_current_org()));
select hydra_enable_history('bank_line_part');

-- 2. One link per movement and per account -----------------------------------------------------------------------
drop index if exists uq_bank_line_movement;
create unique index if not exists uq_bank_line_movement_pot on bank_line (movement_id, pot_id) where movement_id is not null;

-- A movement is linked alone or in a group, never both, even when two people click at the same moment.
create or replace function hydra_bank_link_guard() returns trigger language plpgsql as $$
begin
  if new.movement_id is null then return new; end if;
  perform pg_advisory_xact_lock(hashtextextended(new.movement_id::text || new.pot_id::text, 0));
  if tg_table_name = 'bank_line' and exists (select 1 from bank_line_part x
       where x.movement_id = new.movement_id and x.pot_id = new.pot_id)
     or tg_table_name = 'bank_line_part' and exists (select 1 from bank_line b
       where b.movement_id = new.movement_id and b.pot_id = new.pot_id) then
    raise exception 'HYDRA:MOVEMENT_ALREADY_MATCHED:Cette opération est déjà rapprochée d''une autre ligne.';
  end if;
  return new;
end $$;
drop trigger if exists trg_bank_link_guard on bank_line;
create trigger trg_bank_link_guard before insert or update of movement_id on bank_line
  for each row execute function hydra_bank_link_guard();
drop trigger if exists trg_bank_link_guard on bank_line_part;
create trigger trg_bank_link_guard before insert on bank_line_part
  for each row execute function hydra_bank_link_guard();

-- 3. Seen at the bank --------------------------------------------------------------------------------------------
create or replace view bank_seen with (security_invoker = true) as
select l.org_id, l.movement_id, l.pot_id, l.id as bank_line_id, l.op_date as seen_on
  from bank_line l where l.movement_id is not null
union all
select x.org_id, x.movement_id, x.pot_id, x.bank_line_id, l.op_date
  from bank_line_part x join bank_line l on l.id = x.bank_line_id;
grant select on bank_seen to hydra_app;

-- Same view as V77; only the proof by the bank now counts a grouped line too.
create or replace view payment_voucher_state with (security_invoker = true) as
select v.org_id, v.id as voucher_id, v.movement_id, v.number, v.mode_label, v.proof, v.details,
       v.document_id, v.proof_document_id, v.proof_at, s.state,
       case when s.state <> 'PAID' then '{}'::text[] else array_remove(array[
         case when v.proof <> 'NONE' and v.proof_document_id is null
                   and not exists (select 1 from bank_seen b where b.movement_id = m.id)
                   -- A voucher photographed on site (V1.8) is already a proof.
                   and not exists (select 1 from site_entry e join site_media p on p.entry_id = e.id where e.movement_id = m.id)
              then v.proof end,
         case when exists (select 1 from party y where y.id = m.party_id and y.type = 'SUPPLIER')
                   and m.amount > (select coalesce(sum(a.amount), 0) from payment_allocation a where a.movement_id = m.id)
              then 'INVOICE' end], null) end as missing
  from payment_voucher v
  join cash_movement m on m.id = v.movement_id
 cross join lateral (select case
         when m.status = 'VOID' or exists (select 1 from cash_movement r where r.reverses_id = m.id) then 'CANCELLED'
         when m.status = 'POSTED' then 'PAID'
         when exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING') then 'PENDING'
         else 'REFUSED' end as state) s;
grant select on payment_voucher_state to hydra_app;
