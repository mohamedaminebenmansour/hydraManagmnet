-- V116 — withholding tax (T100 to T102, docs/modules/cash/retenue-a-la-source.md, D226 to D228).
--   1. A tax of the company may start or stop at an amount; the list also carries the withholding rules.
--   2. A payment keeps the tax withheld: the third party is settled for the whole, the State is owed the difference.
--   3. What was paid to the State, and the certificates given and received.

-- 1. Rules (D226) ----------------------------------------------------------------------------------------------------------------------------------------------
alter table purchase_tax drop constraint purchase_tax_family_check;
alter table purchase_tax add constraint purchase_tax_family_check check (family in ('VAT', 'OTHER', 'WITHHOLDING'));
alter table purchase_tax add constraint chk_purchase_tax_withholding check (family <> 'WITHHOLDING' or (mode = 'PERCENT' and not in_vat_base));
alter table purchase_tax add column withheld_on boolean not null default true;
comment on column purchase_tax.withheld_on is 'RS5: the withholding is also calculated on this tax. False for the stamp duty.';
update purchase_tax set withheld_on = false where family = 'OTHER' and mode = 'AMOUNT';

alter table purchase_tax_value add column from_amount numeric(18,3) check (from_amount >= 0);
alter table purchase_tax_value add column below_amount numeric(18,3) check (below_amount > 0);
alter table purchase_tax_value add constraint chk_purchase_tax_value_amounts check (below_amount > coalesce(from_amount, 0));
comment on column purchase_tax_value.from_amount is 'RS2: applies from this total TTC, included. Empty: always.';

-- What HYDRA knows of a third party: a rule, « none » with its reason, or nothing yet (RS3).
alter table party add column withholding_tax_id uuid references purchase_tax(id);
alter table party add column withholding_none text check (length(trim(withholding_none)) between 3 and 200);
alter table party add constraint chk_party_withholding check (withholding_tax_id is null or withholding_none is null);

-- 2. The tax withheld on one payment (D227) ------------------------------------------------------------------------------------------------------------------------
create table payment_withholding (
  id               uuid primary key default gen_random_uuid(),
  org_id           uuid not null references organization(id),
  movement_id      uuid not null unique references cash_movement(id) on delete cascade,   -- only a draft can be deleted
  facture_id       uuid references facture(id),
  purchase_tax_id  uuid references purchase_tax(id),
  name             text not null,
  rate             numeric(5,2) not null check (rate between 0 and 100),
  settled          numeric(18,3) not null check (settled > 0),
  base             numeric(18,3) not null check (base >= 0),
  amount           numeric(18,3) not null check (amount >= 0),
  expected         numeric(18,3) not null check (expected >= 0),
  reason           text check (length(trim(reason)) between 3 and 300),
  certificate_id   uuid,
  created_by       uuid not null references app_user(id),
  created_at       timestamptz not null default now(),
  constraint chk_payment_withholding_less check (amount < settled),
  constraint chk_payment_withholding_reason check (amount = expected or reason is not null)
);
comment on column payment_withholding.settled is 'What the third party is settled for: the money that left + the tax withheld.';
create index ix_payment_withholding_facture on payment_withholding (facture_id);
create index ix_payment_withholding_org on payment_withholding (org_id);
create index ix_payment_withholding_certificate on payment_withholding (certificate_id);

-- 3. Paid to the State: a part of a payment, for one month (RS10). ---------------------------------------------------------------------------------------------------
create table withholding_settlement (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  month        date not null check (month = date_trunc('month', month)::date),
  movement_id  uuid not null references cash_movement(id),
  amount       numeric(18,3) not null check (amount > 0),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  cancelled_by uuid references app_user(id),
  cancelled_at timestamptz,
  constraint chk_withholding_settlement_cancel check ((cancelled_at is null) = (cancelled_by is null))
);
create index ix_withholding_settlement_month on withholding_settlement (org_id, month);
create index ix_withholding_settlement_movement on withholding_settlement (movement_id);

-- 4. Certificates (D228). GIVEN: to a supplier, for payments of one month. RECEIVED: from a client, for one décompte. --------------------------------------------------
create table withholding_certificate (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  direction     text not null check (direction in ('GIVEN', 'RECEIVED')),
  party_id      uuid not null references party(id),
  decompte_id   uuid references mkt_decompte(id),
  number        text not null check (length(trim(number)) between 1 and 60),
  issued_on     date not null,
  amount        numeric(18,3) not null check (amount >= 0),
  vat_amount    numeric(18,3) not null default 0 check (vat_amount >= 0),
  note          text check (length(note) <= 300),
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  cancelled_by  uuid references app_user(id),
  cancelled_at  timestamptz,
  cancel_reason text check (length(trim(cancel_reason)) between 3 and 300),
  constraint chk_withholding_certificate_cancel check ((cancelled_at is null) = (cancelled_by is null) and (cancelled_at is null) = (cancel_reason is null)),
  constraint chk_withholding_certificate_amount check (amount + vat_amount > 0),
  constraint chk_withholding_certificate_kind check ((direction = 'RECEIVED') = (decompte_id is not null))
);
create unique index uq_withholding_certificate on withholding_certificate (org_id, direction, party_id, upper(trim(number))) where cancelled_at is null;
create index ix_withholding_certificate_decompte on withholding_certificate (decompte_id);
create index ix_withholding_certificate_party on withholding_certificate (party_id);
alter table payment_withholding add constraint fk_payment_withholding_certificate foreign key (certificate_id) references withholding_certificate(id);

-- 5. What never changes -----------------------------------------------------------------------------------------------------------------------------------------------
create or replace function hydra_withholding_guard() returns trigger language plpgsql as $$
declare
  v_status text;
  v_free text[];
begin
  if tg_table_name = 'payment_withholding' then
    select status into v_status from cash_movement where id = case when tg_op = 'INSERT' then new.movement_id else old.movement_id end;
    if v_status is null or v_status = 'DRAFT' then return case when tg_op = 'DELETE' then old else new end; end if;
    -- validated: only its invoice, when it arrives later, and its certificate
    v_free := array['certificate_id'] || case when tg_op = 'UPDATE' and old.facture_id is null then array['facture_id'] else array[]::text[] end;
    if tg_op <> 'UPDATE' or to_jsonb(new) - v_free is distinct from to_jsonb(old) - v_free then
      raise exception 'HYDRA:WITHHOLDING_LOCKED:Paiement validé : sa retenue ne change plus. Contre-passez le paiement, puis refaites-le.';
    end if;
    return new;
  end if;
  v_free := array['cancelled_at', 'cancelled_by', 'cancel_reason'];
  if tg_op = 'DELETE' or old.cancelled_at is not null
     or ((to_jsonb(new) - v_free) is distinct from (to_jsonb(old) - v_free)
         and not (coalesce(current_setting('hydra.party_merge', true), '') = 'on' and (to_jsonb(new) - v_free - 'party_id') is not distinct from (to_jsonb(old) - v_free - 'party_id'))) then
    raise exception 'HYDRA:WITHHOLDING_LOCKED:Ce qui est enregistré ne se modifie pas : annulez-le, puis saisissez-le à nouveau.';
  end if;
  return new;
end $$;
create trigger trg_payment_withholding_guard before insert or update or delete on payment_withholding for each row execute function hydra_withholding_guard();
create trigger trg_withholding_settlement_guard before update or delete on withholding_settlement for each row execute function hydra_withholding_guard();
create trigger trg_withholding_certificate_guard before update or delete on withholding_certificate for each row execute function hydra_withholding_guard();

do $$
declare t text;
begin
  foreach t in array array['payment_withholding', 'withholding_settlement', 'withholding_certificate'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
select hydra_enable_history('payment_withholding', 'movement_id');
select hydra_enable_history('withholding_settlement', 'movement_id');
select hydra_enable_history('withholding_certificate');

-- 6. The third party is settled for the whole (RS7). Same states as payment_allocation_state (V70), so a cancelled payment frees everything alone. ------------------
create view payment_withholding_state with (security_invoker = true) as
select w.*, m.movement_date, m.party_id, m.project_id,
       case when m.status = 'POSTED'
                 and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED') then 'PAID'
            when m.status = 'DRAFT'
                 and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING') then 'IN_PROGRESS'
            else 'NONE' end as state
  from payment_withholding w join cash_movement m on m.id = w.movement_id;
grant select on payment_withholding_state to hydra_app;

create or replace function hydra_movement_withheld(p_movement uuid) returns numeric language sql stable as $$
  select coalesce((select amount from payment_withholding where movement_id = p_movement), 0)
$$;
grant execute on function hydra_movement_withheld(uuid) to hydra_app;

create or replace view facture_balance with (security_invoker = true) as
select f.org_id, f.id as facture_id,
       f.amount_ttc - f.withheld_amount as net_to_pay,
       s.paid + t.paid as paid, s.in_progress + t.in_progress as in_progress,
       f.amount_ttc - f.withheld_amount - s.paid - s.in_progress - t.paid - t.in_progress as left_to_pay,
       t.paid + t.in_progress as tax_withheld
  from facture f
  cross join lateral (
    select coalesce(sum(a.amount) filter (where a.state = 'PAID'), 0) as paid,
           coalesce(sum(a.amount) filter (where a.state = 'IN_PROGRESS'), 0) as in_progress
      from payment_allocation_state a where a.facture_id = f.id) s
  cross join lateral (
    select coalesce(sum(w.amount) filter (where w.state = 'PAID'), 0) as paid,
           coalesce(sum(w.amount) filter (where w.state = 'IN_PROGRESS'), 0) as in_progress
      from payment_withholding_state w where w.facture_id = f.id) t;

-- 7. Cost (RS8): the chantier costs the gross. The part of a payment that is a cost of its own = what no invoice explains, with the tax withheld,
--    and without what it pays to the State for others. -----------------------------------------------------------------------------------------------------------------
create or replace function hydra_movement_own_cost(p_movement uuid, p_amount numeric) returns numeric language sql stable as $$
  select p_amount + coalesce((select w.amount from payment_withholding w where w.movement_id = p_movement and w.facture_id is null), 0)
         - coalesce((select sum(a.amount) from payment_allocation a where a.movement_id = p_movement), 0)
         - coalesce((select sum(s.amount) from withholding_settlement s where s.movement_id = p_movement and s.cancelled_at is null), 0)
$$;
grant execute on function hydra_movement_own_cost(uuid, numeric) to hydra_app;

-- cost_document and cost_part: the text of V115, with the two functions above.
create or replace view cost_document with (security_invoker = true) as
with invoice as (
  select f.*, round(coalesce(f.amount_ht, f.amount_ttc - f.amount_tva,
                    (select nullif(sum(l.line_ht), 0) from facture_line l where l.facture_id = f.id), f.amount_ttc, 0), 3) as ht
    from facture f where f.status = 'VALIDATED'
     and not (f.bc_id is null and f.bl_id is null and exists (
           select 1 from sub_contract c where c.org_id = f.org_id and c.party_id = f.supplier_party_id and c.project_id = f.project_id and c.archived_at is null))
), orders as (
  select po.*, coalesce((select sum(l.qty_ordered * l.unit_price) from purchase_order_line l where l.purchase_order_id = po.id), 0) as ht,
         exists (select 1 from purchase_order_line l where l.purchase_order_id = po.id and l.unit_price is null) as unpriced
    from purchase_order po where po.status in ('CONFIRMED', 'CLOSED')
)
select po.org_id, po.project_id, 'BC'::text as kind, po.id, coalesce(po.number, po.reference) as reference,
       po.ordered_at as doc_date, po.supplier_party_id as party_id,
       greatest(po.ht, (select coalesce(sum(i.ht), 0) from invoice i where i.bc_id = po.id)) as committed,
       0::numeric as cost, 0::numeric as paid, po.replaces_id as from1, null::uuid as from2, null::text as nature, po.unpriced
  from orders po
union all
select f.org_id, f.project_id, 'FACTURE', f.id, f.reference, f.invoice_date, f.supplier_party_id,
       case when o.id is null then f.ht else 0 end, f.ht,
       case when b.net_to_pay > 0 then f.ht * b.paid / b.net_to_pay else 0 end,
       f.bc_id, po.replaces_id, null, false
  from invoice f
  join facture_balance b on b.facture_id = f.id
  left join purchase_order po on po.id = f.bc_id
  left join orders o on o.id = f.bc_id
union all
select m.org_id, coalesce(hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id), s.id), 'MOVEMENT', m.id,
       coalesce(m.number, m.label), m.movement_date, m.party_id, a.own, a.own, a.own,
       null, null, m.nature, false
  from cash_movement m
 cross join lateral (select hydra_movement_own_cost(m.id, m.amount) as own) a
  left join project s on s.org_id = m.org_id and s.kind = 'SIEGE'
 where m.status = 'POSTED' and m.movement_type = 'OUT' and m.money_kind = 'REAL' and m.reverses_id is null
   and a.own > 0 and coalesce(m.nature, '') not in ('ALIM_CAISSE', 'ECART_CAISSE')
   and not exists (select 1 from sub_contract c where c.org_id = m.org_id and c.party_id = m.party_id and c.project_id = m.project_id and c.archived_at is null)
   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED');

create or replace view cost_part with (security_invoker = true) as
select d.org_id, d.kind, d.id, d.reference, d.doc_date, d.party_id, d.unpriced,
       coalesce(k.project_id, d.project_id) as project_id,
       coalesce(k.place, case when d.nature is null then 'TODO'
                              when p.kind = 'SIEGE' then 'COMPANY'
                              when exists (select 1 from bordereau_version v where v.project_id = p.id and v.status = 'ACTIVE') then 'TODO'
                              else 'OUT' end) as place,
       k.lot, k.article_key, k.article_label, coalesce(k.nature, d.nature) as nature,
       coalesce(k.percent, 100) as percent, k.doc_id is not null and k.doc_id <> d.id as inherited,
       d.committed * coalesce(k.percent, 100) / 100 as committed,
       d.cost * coalesce(k.percent, 100) / 100 as cost,
       d.paid * coalesce(k.percent, 100) / 100 as paid
  from cost_document d
  join project p on p.id = d.project_id
  left join lateral (select x.doc_id from cost_key x where x.org_id = d.org_id and x.doc_id in (d.id, d.from1, d.from2)
                      order by case x.doc_id when d.id then 1 when d.from1 then 2 else 3 end limit 1) o on true
  left join cost_key k on k.org_id = d.org_id and k.doc_id = o.doc_id
union all
select s.org_id, 'SUBCONTRACT', s.contract_id, s.reference, s.doc_date, s.party_id, false, s.project_id,
       case when b.lot is not null then 'LOT' when s.taken_off then 'SITE'
            when exists (select 1 from bordereau_version v where v.project_id = s.project_id and v.status = 'ACTIVE') then 'TODO' else 'OUT' end,
       b.lot, b.article_key, b.article_label, 'SOUS_TRAITANCE', 100::numeric, false, s.ht, s.ht, s.ht * coalesce(y.share, 0)
  from sub_cost s
  left join (select distinct on (org_id, project_id, article_key) org_id, project_id, article_key, lot, article_label
               from bordereau_article where article_key is not null order by org_id, project_id, article_key, sort_order) b
    on b.org_id = s.org_id and b.project_id = s.project_id and b.article_key = s.article_id::text
  left join (select t.org_id, t.project_id, t.contract_id, case when t.due > 0 then least(1, greatest(0, t.before + t.paid) / t.due) end as share
               from (select x.org_id, x.project_id, x.contract_id, sum(x.ttc) as due,
                            (select coalesce(sum(a.opening_paid), 0) from sub_attachment a
                              where a.contract_id = x.contract_id and a.opening and a.archived_at is null) as before,
                            (select coalesce(sum(m.amount + hydra_movement_withheld(m.id)), 0) from cash_movement m
                              where m.org_id = x.org_id and m.party_id = x.party_id and m.project_id = x.project_id and m.status = 'POSTED'
                                and m.movement_type = 'OUT' and m.reverses_id is null
                                and not hydra_sub_covered(x.contract_id, m.movement_date, coalesce(m.posted_at, m.created_at))
                                and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')) as paid
                       from sub_cost x group by x.org_id, x.project_id, x.contract_id, x.party_id) t) y
    on y.org_id = s.org_id and y.project_id = s.project_id and y.contract_id = s.contract_id;
