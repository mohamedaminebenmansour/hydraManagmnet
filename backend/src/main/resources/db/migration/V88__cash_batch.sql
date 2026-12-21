-- V88 — T25 (docs/modules/cash/caisse-chantier.md, D164): the tickets of a cash box checked as one batch (« relevé de caisse »),
-- the refill of the same amount, and the justification of an advance by tickets.
-- The money itself is written by the existing services (cash_movement); these tables only say which tickets went together.

-- 1. The relevé. kind BOX: the tickets of a box, refilled after. kind ADVANCE: the tickets that justify the advance of a person.
create table if not exists cash_batch (
  id                  uuid primary key default gen_random_uuid(),
  org_id              uuid not null references organization(id),
  kind                text not null check (kind in ('BOX', 'ADVANCE')),
  pot_id              uuid not null references cash_pot(id),        -- the box that paid, or the box an advance passes through
  project_id          uuid not null references project(id),         -- the chantier of the expenses
  party_id            uuid references party(id),                    -- the person of an advance
  status              text not null default 'DRAFT' check (status in ('DRAFT', 'VALIDATED', 'CANCELLED')),
  number              text,                                         -- RC-2026-0001, given at validation (F8)
  note                text check (note is null or length(note) <= 500),
  created_by          uuid not null references app_user(id),
  created_at          timestamptz not null default now(),
  validated_by        uuid references app_user(id),
  validated_at        timestamptz,
  own_check           boolean not null default false,                -- the gérant validated tickets of his own box or typed by himself
  refill_from_pot_id  uuid references cash_pot(id),
  refill_movement_id  uuid references cash_movement(id),
  refill_skipped      boolean not null default false,
  cancelled_by        uuid references app_user(id),
  cancelled_at        timestamptz,
  constraint chk_cash_batch_party check ((kind = 'ADVANCE') = (party_id is not null)),
  constraint chk_cash_batch_state check (
       status = 'DRAFT' and number is null and validated_by is null and refill_movement_id is null
    or status = 'VALIDATED' and number is not null and validated_by is not null and validated_at is not null
    or status = 'CANCELLED' and number is null and cancelled_by is not null),
  constraint chk_cash_batch_refill check (kind = 'BOX' or (refill_movement_id is null and refill_from_pot_id is null))
);
create unique index if not exists uq_cash_batch_number on cash_batch (org_id, number) where number is not null;
-- CB1: one relevé being prepared per box, and per person for an advance.
create unique index if not exists uq_cash_batch_box_draft on cash_batch (pot_id) where status = 'DRAFT' and kind = 'BOX';
create unique index if not exists uq_cash_batch_party_draft on cash_batch (party_id) where status = 'DRAFT' and kind = 'ADVANCE';
create index if not exists ix_cash_batch_list on cash_batch (org_id, status, created_at desc);

-- 2. Its tickets: a « bon de caisse » of the terrain (entry_id), or a ticket typed from paper (typed_by).
create table if not exists cash_batch_line (
  id                uuid primary key default gen_random_uuid(),
  org_id            uuid not null references organization(id),
  batch_id          uuid not null references cash_batch(id),
  entry_id          uuid references site_entry(id),
  typed_by          uuid references app_user(id),
  ticket_date       date not null,
  label             text not null check (length(trim(label)) between 1 and 200),
  party_name        text check (party_name is null or length(party_name) <= 120),
  nature            text,
  amount            numeric(18,3) check (amount is null or amount > 0), -- what the ticket says; null: to read on the photo
  retained          boolean not null default true,
  retained_amount   numeric(18,3) check (retained_amount is null or retained_amount > 0),  -- null = the amount of the ticket
  reason            text check (reason is null or length(reason) <= 300),
  movement_id       uuid references cash_movement(id),                 -- the payment written at validation
  back_movement_id  uuid references cash_movement(id),                 -- ADVANCE: the amount the person brought back as tickets
  created_at        timestamptz not null default now(),
  constraint chk_cash_batch_line_source check (num_nonnulls(entry_id, typed_by) = 1),
  constraint chk_cash_batch_line_amount check (retained_amount is null or amount is null or retained_amount <= amount)
);
-- CB11: one ticket of the terrain is in one relevé only (lines of an abandoned draft are deleted).
create unique index if not exists uq_cash_batch_line_entry on cash_batch_line (entry_id) where entry_id is not null;
create index if not exists ix_cash_batch_line_batch on cash_batch_line (batch_id);
create index if not exists ix_cash_batch_line_movement on cash_batch_line (movement_id) where movement_id is not null;
create index if not exists ix_cash_batch_line_back on cash_batch_line (back_movement_id) where back_movement_id is not null;

-- 3. The photos of the tickets typed from paper (one photo of the stack is enough).
create table if not exists cash_batch_document (
  batch_id     uuid not null references cash_batch(id),
  document_id  uuid not null references document(id),
  org_id       uuid not null references organization(id),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  primary key (batch_id, document_id)
);

do $$
declare t text;
begin
  foreach t in array array['cash_batch', 'cash_batch_line', 'cash_batch_document'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('drop policy if exists tenant_isolation on %I', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;

-- 4. CB12: a validated or abandoned relevé never changes; only the refill that waited may be sent afterwards.
create or replace function hydra_cash_batch_frozen() returns trigger language plpgsql as $$
begin
  if tg_table_name = 'cash_batch' then
    if old.status <> 'DRAFT' and (new.status, new.number, new.pot_id, new.project_id, new.party_id, new.validated_by, new.validated_at,
                                  new.refill_skipped, new.kind)
                                 is distinct from (old.status, old.number, old.pot_id, old.project_id, old.party_id, old.validated_by,
                                  old.validated_at, old.refill_skipped, old.kind)
       or old.refill_movement_id is not null and new.refill_movement_id is distinct from old.refill_movement_id then
      raise exception 'CASH_BATCH_FROZEN: a validated relevé does not change' using errcode = 'P0001';
    end if;
    return new;
  end if;
  if exists (select 1 from cash_batch b where b.id = old.batch_id and b.status <> 'DRAFT') then
    raise exception 'CASH_BATCH_FROZEN: the tickets of a validated relevé do not change' using errcode = 'P0001';
  end if;
  return case when tg_op = 'DELETE' then old else new end;
end $$;

drop trigger if exists trg_cash_batch_frozen on cash_batch;
create trigger trg_cash_batch_frozen before update on cash_batch for each row execute function hydra_cash_batch_frozen();
drop trigger if exists trg_cash_batch_line_frozen on cash_batch_line;
create trigger trg_cash_batch_line_frozen before update or delete on cash_batch_line for each row execute function hydra_cash_batch_frozen();

-- 5. CB4: the cap of one ticket in a relevé (default 500 TND); above it, a « bon pour paiement ».
alter table company_profile
  add column if not exists cash_ticket_cap numeric(18,3) not null default 500 check (cash_ticket_cap >= 0);

-- 6. « Où va l'argent » (V82, MT8): a ticket of a relevé is not « tiers à compléter ». Same view, one condition more.
create or replace view money_flow with (security_invoker = true) as
select m.org_id, m.id as movement_id, m.number, m.movement_date, m.label, m.status, m.created_by,
       o.movement_type as branch,
       case when o.movement_type = 'TRANSFER' then 'TRANSFER' when o.money_kind in ('REAL', 'INTERNAL') then o.money_kind else 'BACK' end as grp,
       o.money_kind, o.from_pot_id, o.to_pot_id, m.party_id, piece.facture_id,
       part.project_id, part.nature,
       case when m.reverses_id is null then part.amount else -part.amount end as amount,
       -- Whose money it is, for hydra_sees_money: the chantier of the invoice, else the one written on the movement.
       coalesce(f.project_id, m.project_id) as right_project_id,
       proof.state as proof,
       array_remove(array[
         case when proof.state = 'NONE' then 'PROOF' end,
         case when proof.state <> 'CANCELLED' and o.movement_type = 'OUT' and o.money_kind = 'REAL' and part.nature is null then 'NATURE' end,
         case when proof.state <> 'CANCELLED' and o.movement_type <> 'TRANSFER' and o.money_kind <> 'INTERNAL' and m.party_id is null
                   and coalesce(m.nature, '') not in ('ECART_CAISSE', 'ALIM_CAISSE')
                   -- V88 (T25, CB5): a small ticket of a relevé de caisse names its bénéficiaire in words; no third party to create.
                   and not exists (select 1 from cash_batch_line bl where bl.movement_id = o.id) then 'PARTY' end,
         case when proof.state <> 'CANCELLED' and o.movement_type <> 'TRANSFER' and o.money_kind <> 'INTERNAL' and part.project_id is null then 'PROJECT' end
       ], null) as todo
  from cash_movement m
  join cash_movement o on o.id = coalesce(m.reverses_id, m.id)
  -- 1. By invoice; the rest of the payment is a part of its own.
 cross join lateral (
       select a.facture_id, a.amount from payment_allocation a where a.movement_id = o.id and o.movement_type = 'OUT'
        union all
       select null, m.amount - linked.total
         from (select coalesce(sum(a.amount), 0) as total from payment_allocation a
                where a.movement_id = o.id and o.movement_type = 'OUT') linked
        where m.amount <> linked.total or m.amount = 0) piece
  left join facture f on f.id = piece.facture_id
  left join purchase_order po on po.id = f.bc_id
  -- 2. By cost key: the one of the invoice, else of its order, else of the order it replaces (same rule as cost_part).
  left join lateral (select x.doc_id from cost_key x
                      where x.org_id = m.org_id and o.movement_type = 'OUT' and o.money_kind = 'REAL'
                        and x.doc_id in (coalesce(f.id, o.id), f.bc_id, po.replaces_id)
                      order by case x.doc_id when coalesce(f.id, o.id) then 1 when f.bc_id then 2 else 3 end limit 1) chosen on true
 cross join lateral (
       select s.project_id, s.nature,
              case when s.place = 1 then piece.amount - (s.total - s.amount) else s.amount end as amount
         from (select g.project_id, g.nature, g.amount, sum(g.amount) over () as total,
                      row_number() over (order by g.amount desc, g.nature, g.project_id) as place
                 from (select k.project_id, k.nature, round(piece.amount * sum(k.percent) / 100, 3) as amount
                         from cost_key k where k.org_id = m.org_id and k.doc_id = chosen.doc_id group by k.project_id, k.nature) g) s
        union all
       select case when o.movement_type = 'TRANSFER' then null
                   else coalesce(f.project_id, hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id),
                                 case when o.movement_type = 'OUT'
                                      then (select z.id from project z where z.org_id = m.org_id and z.kind = 'SIEGE') end) end,
              m.nature, piece.amount
        where chosen.doc_id is null) part
  -- 3. Proof (MT7).
 cross join lateral (select case
         when m.reverses_id is not null or exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED') then 'CANCELLED'
         when m.status = 'IN_TRANSIT' then 'ROAD'
         when exists (select 1 from cash_pot p where p.id in (m.from_pot_id, m.to_pot_id) and p.type = 'BANK') then
              case when exists (select 1 from cash_pot p where p.id in (m.from_pot_id, m.to_pot_id) and p.type = 'BANK'
                                   and not exists (select 1 from bank_seen b where b.movement_id = m.id and b.pot_id = p.id)) then 'NONE' else 'BANK' end
         when m.movement_type = 'TRANSFER' then 'PAPER'
         when exists (select 1 from payment_voucher v where v.movement_id = m.id and v.proof_document_id is not null)
              or exists (select 1 from cash_movement_document d where d.movement_id = m.id)
              or exists (select 1 from site_entry e join site_media x on x.entry_id = e.id where e.movement_id = m.id)
              -- A decided gap is proven by its decision and its counted sheet.
              or m.nature = 'ECART_CAISSE' then 'PAPER'
         else 'NONE' end as state) proof
 where m.status in ('POSTED', 'IN_TRANSIT')
   and not exists (select 1 from cash_gap g where g.arrival_movement_id = o.id);
grant select on money_flow to hydra_app;
