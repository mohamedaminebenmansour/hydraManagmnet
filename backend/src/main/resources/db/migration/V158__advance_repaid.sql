-- V158 — T167 (docs/modules/subcontract/avance-reprise.md, D283): the advance of a subcontractor, repaid at once, by a share of each situation, or by a fixed amount.
-- ONCE is the rule of before: no contract and no figure changes until somebody says another way.

alter table sub_contract
  add column if not exists advance_way   text not null default 'ONCE' check (advance_way in ('ONCE', 'SHARE', 'FIXED')),
  add column if not exists advance_share numeric(5,2) check (advance_share > 0 and advance_share <= 100),
  add column if not exists advance_fixed numeric(18,3) check (advance_fixed > 0),
  add column if not exists advance_reason text check (length(trim(advance_reason)) between 3 and 300);
alter table sub_contract drop constraint if exists chk_sub_contract_advance_way;
alter table sub_contract add constraint chk_sub_contract_advance_way
  check ((advance_way = 'SHARE') = (advance_share is not null) and (advance_way = 'FIXED') = (advance_fixed is not null));

-- The part of « déjà payé avant HYDRA » that is an advance still to repay on that day (T55 stays true: 0 changes nothing).
alter table sub_attachment add column if not exists opening_advance numeric(18,3) not null default 0;
alter table sub_attachment drop constraint if exists chk_sub_attachment_opening_advance;
alter table sub_attachment add constraint chk_sub_attachment_opening_advance
  check (opening_advance >= 0 and (opening_advance = 0 or opening and opening_advance <= opening_paid));

-- AS5: a person changes the amount that HYDRA proposes for one situation, with a reason. No row: the proposal counts.
create table if not exists sub_advance_word (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  contract_id    uuid not null references sub_contract(id),
  attachment_id  uuid not null references sub_attachment(id),
  amount         numeric(18,3) not null check (amount >= 0),
  reason         text not null check (length(trim(reason)) between 3 and 300),
  said_by        uuid not null references app_user(id),
  said_at        timestamptz not null default now(),
  constraint uq_sub_advance_word unique (attachment_id)
);
create index if not exists ix_sub_advance_word_contract on sub_advance_word (org_id, contract_id);
alter table sub_advance_word enable row level security;
alter table sub_advance_word force row level security;
drop policy if exists tenant_isolation on sub_advance_word;
create policy tenant_isolation on sub_advance_word for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update, delete on sub_advance_word to hydra_app;
select hydra_enable_history('sub_advance_word', 'contract_id');

-- The advances that count on his account: same movements as hydra_sub_left, marked « Avance ».
create or replace function hydra_sub_advances(p_contract uuid, p_except uuid) returns table (id uuid, day date, amount numeric) language sql stable set search_path = public as $$
  select m.id, m.movement_date, hydra_sub_counted(m.id, m.amount) from sub_contract c join cash_movement m on m.org_id = c.org_id and m.party_id = c.party_id
         and m.project_id = c.project_id and m.movement_type = 'OUT' and m.money_kind = 'ADVANCE'
   where c.id = p_contract and m.id is distinct from p_except
     and (m.status = 'POSTED' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
            and not hydra_sub_covered(c.id, m.movement_date, coalesce(m.posted_at, m.created_at))
          or m.status = 'DRAFT' and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))
$$;

-- The one calculation of the repayment: a line per situation, then a last line without number, the total. Empty when the advance is repaid at once.
-- AV2: a situation repays the advances paid up to its last day. AV4: at the end nothing stays open beyond the work that is left to do.
create or replace function hydra_sub_advance(p_contract uuid, p_except uuid)
returns table (attachment_id uuid, number integer, period_end date, proposed numeric, said numeric, reason text, taken numeric, open numeric, given numeric)
language plpgsql stable set search_path = public as $$
#variable_conflict use_column
declare
  c sub_contract; s record; v_before numeric; v_start numeric; v_repaid numeric := 0; v_given numeric; v_rest numeric; v_rate numeric;
begin
  select * into c from sub_contract x where x.id = p_contract;
  if c.id is null or c.advance_way = 'ONCE' then return; end if;
  v_start := coalesce((select sum(a.opening_advance) from sub_attachment a where a.contract_id = c.id and a.opening and a.archived_at is null), 0);
  v_before := coalesce((select w.ttc from sub_attachment a cross join lateral hydra_sub_work(c.id, a.number) w
                         where a.contract_id = c.id and a.opening and a.archived_at is null), 0);
  for s in
    with sit as (select a.id, a.number, a.period_end from sub_attachment a
                  where a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null and not a.opening)
    select sit.*, w.ttc, k.amount as said, k.reason,
           coalesce((select sum(p.amount) from hydra_sub_advances(c.id, p_except) p where p.day <= sit.period_end), 0) as advanced
      from sit join hydra_sub_works(c.id, (select array_agg(n.number) from sit n)) w on w.upto = sit.number
      left join sub_advance_word k on k.attachment_id = sit.id
     order by sit.number
  loop
    attachment_id := s.id; number := s.number; period_end := s.period_end; said := s.said; reason := s.reason;
    given := v_start + s.advanced;
    proposed := case when c.advance_way = 'SHARE' then round((s.ttc - v_before) * c.advance_share / 100, 3) else c.advance_fixed end;
    proposed := greatest(least(proposed, given - v_repaid), -v_repaid);
    taken := greatest(least(coalesce(said, proposed), given - v_repaid), -v_repaid);
    v_repaid := v_repaid + taken;
    open := given - v_repaid;
    v_before := s.ttc;
    return next;
  end loop;
  v_given := v_start + coalesce((select sum(p.amount) from hydra_sub_advances(c.id, p_except) p), 0);
  select coalesce((select r.rate from tax_rate_use u join tax_rate r on r.id = u.tax_rate_id and r.cancelled_at is null and r.kind = 'VAT'
                    where u.contract_id = c.id order by u.valid_from desc, r.created_at desc limit 1), c.vat_rate) into v_rate;
  select greatest(coalesce(sum(round((l.quantity + coalesce(am.delta, 0)) * l.unit_price, 3) - round(coalesce(d.done, 0) * l.unit_price, 3)), 0), 0) into v_rest
    from sub_contract_line l
    left join lateral (select sum(x.quantity_delta) as delta from sub_amendment_line x where x.contract_line_id = l.id) am on true
    left join lateral (select sum(al.quantity) as done from sub_attachment_line al join sub_attachment a on a.id = al.attachment_id
                        where al.contract_line_id = l.id and a.status = 'VALIDATED' and a.archived_at is null) d on true
   where l.contract_id = c.id;
  if c.price_basis = 'HT' then v_rest := v_rest * (1 + v_rate / 100); end if;
  v_rest := case when c.received_on is not null then 0 else round(v_rest * (1 - c.retention_rate / 100), 3) end;
  attachment_id := null; number := null; period_end := null; proposed := null; said := null; reason := null;
  given := v_given;
  open := greatest(least(v_given - v_repaid, v_rest), 0);
  taken := v_given - open;
  return next;
end $$;

-- What is still due to him: the text of V148, and the part of the advance that the contract repays later.
create or replace function hydra_sub_left(p_contract uuid, p_except uuid) returns numeric language sql stable as $$
  select w.ttc - w.kept
         - coalesce((select sum(case when x.source = 'STOCK' then round(sm.qty * x.unit_price, 3) else m.amount end)
                       from sub_charge x left join stock_move sm on sm.id = x.stock_move_id left join cash_movement m on m.id = x.movement_id
                      where x.contract_id = c.id and x.archived_at is null and x.decision = 'DEDUCT'
                        and (x.source = 'STOCK' or (m.status = 'POSTED' and m.reverses_id is null
                                                    and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')))), 0)
         - coalesce((select sum(a.opening_paid + a.opening_supplied + a.opening_paid_for) from sub_attachment a
                      where a.contract_id = c.id and a.opening and a.archived_at is null), 0)
         - coalesce((select sum(hydra_sub_counted(m.id, m.amount)) from cash_movement m
                      where m.org_id = c.org_id and m.party_id = c.party_id and m.project_id = c.project_id and m.movement_type = 'OUT'
                        and m.id is distinct from p_except
                        and (m.status = 'POSTED' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                               and not hydra_sub_covered(c.id, m.movement_date, coalesce(m.posted_at, m.created_at))
                             or m.status = 'DRAFT' and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))), 0)
         + case when c.advance_way = 'ONCE' then 0 else coalesce((select v.open from hydra_sub_advance(c.id, p_except) v where v.number is null), 0) end
    from sub_contract c cross join lateral hydra_sub_work(c.id, null) w where c.id = p_contract
$$;
grant execute on function hydra_sub_advance(uuid, uuid), hydra_sub_advances(uuid, uuid), hydra_sub_left(uuid, uuid) to hydra_app;
