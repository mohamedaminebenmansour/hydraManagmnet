-- T177 (D301, docs/modules/subcontract/contrat-faits.md): the facts of a contract, typed beside the signed paper. An empty fact does nothing.
create table sub_contract_fact (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization (id),
  contract_id  uuid not null references sub_contract (id),
  kind         text not null check (kind in ('PRICE', 'START', 'DAYS', 'DAYS_OFF', 'LATE', 'LATE_CAP', 'NOTICE', 'OUR_LATE', 'PAY', 'ACCEPTS', 'PAPERS', 'LOSSES', 'MEASURES')),
  answer       text not null check (answer in ('VALUE', 'NOTHING')),
  day          date,
  number       numeric(12, 3) check (number >= 0),
  share        numeric(5, 2) check (share > 0 and share <= 100),
  choice       text check (length(choice) <= 60),
  levels       text check (length(levels) <= 200),
  page         text check (length(page) <= 20),
  source       text not null default 'FIRST' check (source in ('FIRST', 'CORRECTION', 'AMENDMENT')),
  corrects_id  uuid references sub_contract_fact (id),
  amendment_id uuid references sub_amendment (id),
  from_on      date,
  reason       text check (length(btrim(reason)) between 3 and 300),
  typed_by     uuid not null references app_user (id),
  typed_at     timestamptz not null default now(),
  read_by      uuid references app_user (id),
  read_at      timestamptz,
  constraint chk_sub_fact_nothing check (answer = 'VALUE' or (day is null and number is null and share is null and choice is null and levels is null)),
  constraint chk_sub_fact_read check ((read_by is null) = (read_at is null)),
  constraint chk_sub_fact_source check (
       (source = 'FIRST' and corrects_id is null and amendment_id is null and from_on is null)
    or (source = 'CORRECTION' and corrects_id is not null and reason is not null)
    or (source = 'AMENDMENT' and amendment_id is not null and from_on is not null and corrects_id is null))
);
comment on table sub_contract_fact is 'What the signed paper says, one row per answer (CF1). The row that counts: not corrected, latest from_on that has come.';
create unique index uq_sub_fact_first on sub_contract_fact (contract_id, kind) where source = 'FIRST';
create unique index uq_sub_fact_corrects on sub_contract_fact (corrects_id) where corrects_id is not null;
create index ix_sub_fact_org on sub_contract_fact (org_id, contract_id);
create index ix_sub_fact_amendment on sub_contract_fact (amendment_id) where amendment_id is not null;
create index ix_sub_fact_typed on sub_contract_fact (typed_by);
create index ix_sub_fact_read on sub_contract_fact (read_by) where read_by is not null;

-- CF5: signed = frozen. A fact nobody answered may be copied from the paper; the rest is a correction with its reason, or an avenant.
create function hydra_sub_fact_guard() returns trigger language plpgsql as $$
declare v_signed boolean := exists (select 1 from sub_contract_check k where k.contract_id = coalesce(new.contract_id, old.contract_id) and k.signed_at is not null);
begin
  if tg_op = 'INSERT' then
    if v_signed and new.source = 'FIRST' and exists (select 1 from sub_contract_fact f where f.contract_id = new.contract_id and f.kind = new.kind) then
      raise exception 'HYDRA:SUBCONTRACT_FACT_FROZEN:Ce contrat est signé : corrigez d''après le papier, avec un motif, ou enregistrez un avenant.';
    end if;
    return new;
  end if;
  if v_signed and (tg_op = 'DELETE' or (to_jsonb(new) - 'read_by' - 'read_at') is distinct from (to_jsonb(old) - 'read_by' - 'read_at') or old.read_at is not null) then
    raise exception 'HYDRA:SUBCONTRACT_FACT_FROZEN:Ce contrat est signé : corrigez d''après le papier, avec un motif, ou enregistrez un avenant.';
  end if;
  return case when tg_op = 'DELETE' then old else new end;
end $$;
create trigger trg_sub_fact_guard before insert or update or delete on sub_contract_fact for each row execute function hydra_sub_fact_guard();

-- CF9: days that a person adds to the end. A day counts once, whatever the number of reasons.
create table sub_day_added (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization (id),
  contract_id uuid not null references sub_contract (id),
  first_day   date not null,
  last_day    date not null,
  cause       text not null check (cause in ('WEATHER', 'OUR_LATE', 'OTHER')),
  note        text not null check (length(btrim(note)) between 3 and 300),
  status      text not null default 'ASKED' check (status in ('ASKED', 'ACCEPTED', 'REFUSED')),
  decision    text check (length(btrim(decision)) between 3 and 300),
  decided_by  uuid references app_user (id),
  decided_at  timestamptz,
  created_by  uuid not null references app_user (id),
  created_at  timestamptz not null default now(),
  constraint chk_sub_day_added_range check (last_day >= first_day and last_day - first_day < 366),
  constraint chk_sub_day_added_decided check ((status = 'ASKED') = (decided_at is null) and (decided_at is null) = (decided_by is null))
);
create index ix_sub_day_added on sub_day_added (org_id, contract_id);
create index ix_sub_day_added_by on sub_day_added (created_by);
create index ix_sub_day_added_decided on sub_day_added (decided_by) where decided_by is not null;

do $$
declare t text;
begin
  foreach t in array array['sub_contract_fact', 'sub_day_added'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t, 'contract_id');
  end loop;
end $$;
grant select, insert, update, delete on sub_contract_fact to hydra_app;
grant select, insert, update on sub_day_added to hydra_app;

alter table sub_contract_check add column start_order_on date;
comment on column sub_contract_check.start_order_on is 'The day of « ordre de commencer », when the contract starts with it.';

-- The avenant has its own paper. Nothing else of it moves, as before (V89).
alter table sub_amendment add column document_id uuid references document (id);
create index ix_sub_amendment_document on sub_amendment (document_id) where document_id is not null;
create or replace function hydra_sub_amendment_guard() returns trigger language plpgsql as $$
begin
  if tg_op = 'UPDATE' and tg_table_name = 'sub_amendment' and (to_jsonb(new) - 'document_id') = (to_jsonb(old) - 'document_id') then return new; end if;
  raise exception 'HYDRA:SUB_AMENDMENT_LOCKED:Un avenant enregistré ne se modifie pas : corrigez par un nouvel avenant.';
end $$;

-- CF10: the late amount that a person proposed. unit_price is the amount; lent_name its calculation in words; one per contract.
alter table sub_charge drop constraint sub_charge_source_check;
alter table sub_charge drop constraint chk_sub_charge_source;
alter table sub_charge drop constraint sub_charge_lent_name_check;
alter table sub_charge add constraint sub_charge_lent_name_check check (length(lent_name) <= 200);
alter table sub_charge add constraint sub_charge_source_check check (source in ('STOCK', 'PAYMENT', 'LENT', 'LATE'));
alter table sub_charge add constraint chk_sub_charge_source check (
     (source = 'STOCK' and stock_move_id is not null and movement_id is null and lent_ref is null and unit_price is not null)
  or (source = 'PAYMENT' and movement_id is not null and stock_move_id is null and lent_ref is null and unit_price is null)
  or (source = 'LENT' and lent_ref is not null and lent_day is not null and lent_name is not null and quantity is not null and unit is not null
      and stock_move_id is null and movement_id is null and (unit_price is not null or decision <> 'DEDUCT'))
  or (source = 'LATE' and lent_ref = contract_id and lent_day is not null and lent_name is not null and unit_price > 0 and quantity is null and unit is null
      and stock_move_id is null and movement_id is null));

-- The same sums as V161 and V162, with the late amount that a person decided to deduct.
create or replace function hydra_sub_due(p_contract uuid) returns numeric language sql stable as $$
  select w.ttc - w.kept
         - coalesce((select sum(case x.source when 'STOCK' then round(hydra_handed_qty(sm.id) * x.unit_price, 3) when 'LENT' then round(x.quantity * x.unit_price, 3) when 'LATE' then x.unit_price else m.amount end)
                       from sub_charge x left join stock_move sm on sm.id = x.stock_move_id left join cash_movement m on m.id = x.movement_id
                      where x.contract_id = c.id and x.archived_at is null and x.decision = 'DEDUCT'
                        and (x.source in ('STOCK', 'LENT', 'LATE') or (m.status = 'POSTED' and m.reverses_id is null
                                                    and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')))), 0)
         - coalesce((select sum(a.opening_supplied + a.opening_paid_for) from sub_attachment a
                      where a.contract_id = c.id and a.opening and a.archived_at is null), 0)
    from sub_contract c cross join lateral hydra_sub_work(c.id, null) w where c.id = p_contract
$$;

create or replace view sub_cost with (security_invoker = true) as
select w.org_id, w.project_id, w.contract_id, w.party_id, w.reference || ' — attachement ' || w.number as reference, w.doc_date, w.article_id, false as taken_off,
       case when w.price_basis = 'HT' then w.amount else round(w.amount / (1 + w.vat / 100), 3) end as ht,
       case when w.price_basis = 'HT' then w.amount * (1 + w.vat / 100) else w.amount end as ttc
  from (select c.org_id, c.project_id, c.id as contract_id, c.party_id, c.reference, a.number, a.period_end as doc_date, l.article_id, c.price_basis,
               hydra_sub_vat(c.id, c.vat_rate, a.period_end) as vat,
               -- the cumul is rounded, as in the account: the parts always add up to it
               round(sum(al.quantity) over cumul * l.unit_price, 3) - round((sum(al.quantity) over cumul - al.quantity) * l.unit_price, 3) as amount
          from sub_contract c
          join sub_attachment a on a.org_id = c.org_id and a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null
          join sub_attachment_line al on al.org_id = c.org_id and al.attachment_id = a.id
          join sub_contract_line l on l.id = al.contract_line_id
         where c.archived_at is null
        window cumul as (partition by c.org_id, c.project_id, al.contract_line_id order by a.number)) w
 where w.amount <> 0
union all
select c.org_id, c.project_id, c.id, c.party_id, c.reference || case x.source when 'STOCK' then ' — fourniture déduite' when 'LENT' then ' — prêt déduit' when 'LATE' then ' — retard déduit' else ' — paiement déduit' end,
       coalesce(sm.move_date, m.movement_date, x.lent_day), null, true, -v.amount, -v.amount
  from sub_contract c
  join sub_charge x on x.org_id = c.org_id and x.contract_id = c.id and x.archived_at is null and x.decision = 'DEDUCT'
  left join stock_move sm on sm.id = x.stock_move_id
  left join cash_movement m on m.id = x.movement_id
 cross join lateral (select case x.source when 'STOCK' then round(hydra_handed_qty(sm.id) * x.unit_price, 3) when 'LENT' then round(x.quantity * x.unit_price, 3) when 'LATE' then x.unit_price else m.amount end as amount) v
 where c.archived_at is null and v.amount <> 0
   and (x.source in ('STOCK', 'LENT', 'LATE') or (m.status = 'POSTED' and m.reverses_id is null
                               and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')))
union all
select c.org_id, c.project_id, c.id, c.party_id, c.reference || ' — déduit avant HYDRA', a.period_end, null, true,
       -(a.opening_supplied + a.opening_paid_for), -(a.opening_supplied + a.opening_paid_for)
  from sub_contract c
  join sub_attachment a on a.org_id = c.org_id and a.contract_id = c.id and a.opening and a.status = 'VALIDATED' and a.archived_at is null
 where c.archived_at is null and a.opening_supplied + a.opening_paid_for > 0;
